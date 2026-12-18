package com.siam.perpradarscanner.data.rule

import com.siam.perpradarscanner.data.ml.MlHarvestConfig
import com.siam.perpradarscanner.data.model.Timeframe

/**
 * Coordinates simultaneous multi-timeframe rule evaluation without removing the single-timeframe UI view.
 *
 * - Primary UI timeframe (`uiTimeframe`) always runs on the user's configured scan cadence.
 * - Secondary timeframes required by enabled rules, open PaperBot positions, unresolved tracked outcomes,
 *   or enabled ML harvest timeframes are scheduled in background according to per-timeframe minimum
 *   refresh intervals and candle closes.
 */
object MultiTimeframeScheduler {

    private const val MIN_CANDLE_CLOSE_RETRIGGER_MS = 30_000L

    fun normalizeTimeframeOrNull(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return Timeframe.entries.firstOrNull {
            it.apiValue.equals(trimmed, ignoreCase = true) ||
                it.label.equals(trimmed, ignoreCase = true)
        }?.apiValue
    }

    fun computeHarvestTimeframes(config: MlHarvestConfig): Set<String> {
        if (!config.enabled) return emptySet()
        return buildSet {
            if (config.harvest5m) add(Timeframe.TF_5M.apiValue)
            if (config.harvest30m) add(Timeframe.TF_30M.apiValue)
        }
    }

    /**
     * Computes the active timeframe set:
     * `{ uiTimeframe } union { enabled rule.timeframeFilter } union { open PaperBotPosition.timeframe } union { unresolved trackedOutcome.timeframe } union { enabled ML harvest TFs }`
     * Returns `uiTimeframe` first, followed by secondary timeframes in canonical [Timeframe] order.
     */
    fun computeActiveTimeframes(
        uiTimeframe: String,
        rules: List<TelemetryRule>,
        openPositions: List<PaperBotPosition>,
        trackedOutcomes: List<TrackedOutcomeEvent>,
        harvestTimeframes: Set<String> = emptySet()
    ): List<String> {
        val canonicalUi = normalizeTimeframeOrNull(uiTimeframe) ?: Timeframe.fromApi(uiTimeframe).apiValue
        val secondarySet = LinkedHashSet<String>()

        for (rule in rules) {
            if (!rule.enabled) continue
            val tf = normalizeTimeframeOrNull(rule.timeframeFilter) ?: continue
            if (!tf.equals(canonicalUi, ignoreCase = true)) {
                secondarySet.add(tf)
            }
        }
        for (pos in openPositions) {
            if (!pos.isOpen) continue
            val tf = normalizeTimeframeOrNull(pos.timeframe) ?: continue
            if (!tf.equals(canonicalUi, ignoreCase = true)) {
                secondarySet.add(tf)
            }
        }
        for (outcome in trackedOutcomes) {
            if (outcome.isResolved) continue
            val tf = normalizeTimeframeOrNull(outcome.timeframe) ?: continue
            if (!tf.equals(canonicalUi, ignoreCase = true)) {
                secondarySet.add(tf)
            }
        }
        for (rawHarvestTf in harvestTimeframes) {
            val tf = normalizeTimeframeOrNull(rawHarvestTf) ?: continue
            if (!tf.equals(canonicalUi, ignoreCase = true)) {
                secondarySet.add(tf)
            }
        }

        val orderedSecondary = Timeframe.entries
            .map { it.apiValue }
            .filter { it in secondarySet }

        return listOf(canonicalUi) + orderedSecondary
    }

    /**
     * Minimum background refresh interval per timeframe to keep multi-TF polling respectful of Binance REST budgets.
     */
    fun minBackgroundRefreshIntervalMs(timeframe: String): Long =
        when (normalizeTimeframeOrNull(timeframe) ?: Timeframe.TF_5M.apiValue) {
            Timeframe.TF_1M.apiValue -> 45_000L
            Timeframe.TF_5M.apiValue -> 45_000L
            Timeframe.TF_15M.apiValue -> 90_000L
            Timeframe.TF_30M.apiValue -> 150_000L
            Timeframe.TF_1H.apiValue -> 180_000L
            Timeframe.TF_4H.apiValue -> 300_000L
            Timeframe.TF_1D.apiValue -> 300_000L
            else -> 90_000L
        }

    /**
     * Returns true when a secondary background timeframe is due for refresh.
     * Fires immediately on first run (`lastCompletedAtMs <= 0L`), after its minimum refresh interval elapses,
     * or right after a candle close (provided at least 30s elapsed since the last completion).
     */
    fun isBackgroundTimeframeDue(
        timeframe: String,
        lastCompletedAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (lastCompletedAtMs <= 0L) return true
        val elapsed = (nowMs - lastCompletedAtMs).coerceAtLeast(0L)
        if (elapsed >= minBackgroundRefreshIntervalMs(timeframe)) {
            return true
        }
        val durationMs = Timeframe.durationMsFor(timeframe)
        if (durationMs > 0L && elapsed >= MIN_CANDLE_CLOSE_RETRIGGER_MS) {
            val currentBucket = nowMs / durationMs
            val previousBucket = lastCompletedAtMs / durationMs
            if (currentBucket > previousBucket) {
                return true
            }
        }
        return false
    }

    /**
     * Routes rules strictly by timeframe:
     * - Pinned rules (`timeframeFilter != null`) evaluate ONLY against batches matching their `timeframeFilter`.
     * - `ALL TF` rules (`timeframeFilter == null`) evaluate ONLY against `uiTimeframe` batches so they never
     *   duplicate triggers across background timeframes.
     */
    fun selectRulesForBatch(
        batchTimeframe: String,
        uiTimeframe: String,
        rules: List<TelemetryRule>
    ): List<TelemetryRule> {
        val canonicalBatch = normalizeTimeframeOrNull(batchTimeframe) ?: Timeframe.fromApi(batchTimeframe).apiValue
        val canonicalUi = normalizeTimeframeOrNull(uiTimeframe) ?: Timeframe.fromApi(uiTimeframe).apiValue
        val isUiBatch = canonicalBatch.equals(canonicalUi, ignoreCase = true)

        return rules.filter { rule ->
            if (!rule.enabled) return@filter false
            val pinnedTf = normalizeTimeframeOrNull(rule.timeframeFilter)
            if (pinnedTf != null) {
                pinnedTf.equals(canonicalBatch, ignoreCase = true)
            } else {
                isUiBatch
            }
        }
    }

    /**
     * Returns stale session eviction threshold scaled for slower background timeframes.
     */
    fun staleCutoffForTimeframeMs(timeframe: String, defaultStaleMs: Long): Long =
        maxOf(defaultStaleMs, minBackgroundRefreshIntervalMs(timeframe) * 3L)

    /**
     * Collects extra symbols (not already in `baseQueue`) that hold an open PaperBot position or
     * unresolved tracked outcome on [timeframe] and are still tradable in [validSymbolSet].
     */
    fun buildTimeframeScanQueue(
        baseQueue: List<String>,
        timeframe: String,
        validSymbolSet: Set<String>,
        openPositions: List<PaperBotPosition>,
        trackedOutcomes: List<TrackedOutcomeEvent>
    ): List<String> {
        val canonicalTf = normalizeTimeframeOrNull(timeframe) ?: Timeframe.fromApi(timeframe).apiValue
        val seen = HashSet<String>(baseQueue.size + 8)
        val result = ArrayList<String>(baseQueue.size + 8)
        for (sym in baseQueue) {
            if (seen.add(sym)) {
                result.add(sym)
            }
        }
        for (pos in openPositions) {
            if (!pos.isOpen) continue
            val posTf = normalizeTimeframeOrNull(pos.timeframe) ?: continue
            if (posTf.equals(canonicalTf, ignoreCase = true) &&
                pos.symbol in validSymbolSet &&
                seen.add(pos.symbol)
            ) {
                result.add(pos.symbol)
            }
        }
        for (outcome in trackedOutcomes) {
            if (outcome.isResolved) continue
            val outTf = normalizeTimeframeOrNull(outcome.timeframe) ?: continue
            if (outTf.equals(canonicalTf, ignoreCase = true) &&
                outcome.symbol in validSymbolSet &&
                seen.add(outcome.symbol)
            ) {
                result.add(outcome.symbol)
            }
        }
        return result
    }
}
