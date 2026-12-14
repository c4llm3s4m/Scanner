package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.data.network.ExchangeInfoCache
import com.siam.perpradarscanner.data.network.SymbolTradingRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@Serializable
enum class ExitReason {
    TAKE_PROFIT,
    STOP_LOSS,
    MANUAL_CLOSE,
    SIGNAL_INVALIDATED,
    RULE_EXIT,
    LIQUIDATION
}

@Serializable
data class EntryThesis(
    val stage: String? = null,
    val flowRegime: String? = null,
    val warningFlags: Set<WarningFlag> = emptySet(),
    val leveragedStandoff: Boolean = false,
    val aPlusLong: Boolean = false,
    val aPlusShort: Boolean = false
)

@Serializable
data class PaperBotPosition(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val side: String,
    val leverage: Int,
    val isolatedMarginOnly: Boolean = true,
    val marginUsd: Double,
    val notionalUsd: Double,
    val entryPrice: Double,
    val currentPrice: Double,
    val stopLossPct: Double,
    val takeProfitPct: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val unrealizedPnlPct: Double,
    val unrealizedPnlUsd: Double,
    val openedAtMs: Long,
    val closedAtMs: Long? = null,
    val exitPrice: Double? = null,
    val exitReason: String? = null,
    val realizedPnlPct: Double? = null,
    val realizedPnlUsd: Double? = null,
    val isOpen: Boolean = true,
    val entryThesis: EntryThesis = EntryThesis(),
    val contradictionScore: Int = 0,
    val contradictionStreak: Int = 0,
    val exitOnContradictoryFlags: Boolean = true,
    val exitConditions: ConditionGroup? = null,
    val invalidationThreshold: Int = PaperBotAction.DEFAULT_INVALIDATION_THRESHOLD,
    val invalidationConfirmationScans: Int = PaperBotAction.DEFAULT_INVALIDATION_CONFIRMATION_SCANS,
    @SerialName("maxAdverseExcursionPct")
    val maxAdverseExcursionPct: Double = 0.0,
    @SerialName("maxFavorableExcursionPct")
    val maxFavorableExcursionPct: Double = 0.0,
    @SerialName("entryCount")
    val entryCount: Int = 1,
    @SerialName("maxDcaEntries")
    val maxDcaEntries: Int = PaperBotAction.DEFAULT_MAX_DCA_ENTRIES,
    @SerialName("minDcaStepPct")
    val minDcaStepPct: Double = PaperBotAction.DEFAULT_MIN_DCA_STEP_PCT,
    @SerialName("takerFeeRatePct")
    val takerFeeRatePct: Double = PaperBotEngine.DEFAULT_TAKER_FEE_RATE_PCT,
    @SerialName("feesPaidUsd")
    val feesPaidUsd: Double = 0.0,
    @SerialName("fundingPaidUsd")
    val fundingPaidUsd: Double = 0.0,
    @SerialName("lastFundingSettledAtMs")
    val lastFundingSettledAtMs: Long = 0L,
    @SerialName("netRealizedPnlUsd")
    val netRealizedPnlUsd: Double? = null,
    @SerialName("netRealizedPnlPct")
    val netRealizedPnlPct: Double? = null
)

@Serializable
private data class PaperBotArchive(
    val virtualEquityUsd: Double = PaperBotEngine.INITIAL_EQUITY_USD,
    val openPositions: List<PaperBotPosition> = emptyList(),
    val closedPositions: List<PaperBotPosition> = emptyList()
)

class PaperBotEngine(
    private val storageFile: File,
    private val exchangeInfoCache: ExchangeInfoCache = ExchangeInfoCache()
) {

    constructor(
        context: Context,
        exchangeInfoCache: ExchangeInfoCache = ExchangeInfoCache()
    ) : this(File(context.filesDir, FILE_NAME), exchangeInfoCache)

    private val lock = Any()
    private val idCounter = AtomicLong(1L)
    private val openSymbols = ConcurrentHashMap.newKeySet<String>()

    private val _virtualEquityUsd = MutableStateFlow(INITIAL_EQUITY_USD)
    val virtualEquityUsd: StateFlow<Double> = _virtualEquityUsd.asStateFlow()

    private val _openPositions = MutableStateFlow<List<PaperBotPosition>>(emptyList())
    val openPositions: StateFlow<List<PaperBotPosition>> = _openPositions.asStateFlow()

    private val _closedPositions = MutableStateFlow<List<PaperBotPosition>>(emptyList())
    val closedPositions: StateFlow<List<PaperBotPosition>> = _closedPositions.asStateFlow()

    private val _lastSkipReason = MutableStateFlow<String?>(null)
    val lastSkipReason: StateFlow<String?> = _lastSkipReason.asStateFlow()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() = synchronized(lock) {
        if (!storageFile.exists()) return@synchronized
        val archive = runCatching {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) null else RuleJson.json.decodeFromString<PaperBotArchive>(raw)
        }.getOrNull() ?: return@synchronized

        val safeEquity = archive.virtualEquityUsd.takeIf { it.isFinite() && it >= 0.0 } ?: INITIAL_EQUITY_USD
        val safeOpen = archive.openPositions
            .take(MAX_OPEN_POSITIONS)
            .map { pos -> sanitizePosition(pos, isOpenFlag = true) }
        val safeClosed = archive.closedPositions
            .take(MAX_CLOSED_POSITIONS)
            .map { pos -> sanitizePosition(pos, isOpenFlag = false) }

        _virtualEquityUsd.value = safeEquity
        _openPositions.value = safeOpen
        _closedPositions.value = safeClosed
        rebuildOpenSymbolIndex(safeOpen)
    }

    private fun sanitizePosition(pos: PaperBotPosition, isOpenFlag: Boolean): PaperBotPosition {
        val safeTakerFee = pos.takerFeeRatePct
            .takeIf { it.isFinite() && it >= 0.0 }
            ?: DEFAULT_TAKER_FEE_RATE_PCT
        val safeFeesPaid = pos.feesPaidUsd
            .takeIf { it.isFinite() && it >= 0.0 }
            ?: 0.0
        val safeFundingPaid = pos.fundingPaidUsd
            .takeIf { it.isFinite() }
            ?: 0.0
        val safeNetUsd = pos.netRealizedPnlUsd?.takeIf { it.isFinite() }
        val safeNetPct = pos.netRealizedPnlPct?.takeIf { it.isFinite() }
        return pos.copy(
            leverage = pos.leverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE),
            isolatedMarginOnly = true,
            isOpen = isOpenFlag,
            contradictionScore = pos.contradictionScore.coerceAtLeast(0),
            contradictionStreak = pos.contradictionStreak.coerceAtLeast(0),
            invalidationThreshold = pos.invalidationThreshold.coerceAtLeast(1),
            invalidationConfirmationScans = pos.invalidationConfirmationScans.coerceAtLeast(1),
            maxAdverseExcursionPct = pos.maxAdverseExcursionPct
                .takeIf { it.isFinite() }?.coerceAtMost(0.0) ?: 0.0,
            maxFavorableExcursionPct = pos.maxFavorableExcursionPct
                .takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0,
            entryCount = pos.entryCount.coerceAtLeast(1),
            maxDcaEntries = pos.maxDcaEntries.coerceIn(
                PaperBotAction.MIN_DCA_ENTRIES,
                PaperBotAction.MAX_DCA_ENTRIES
            ),
            minDcaStepPct = (pos.minDcaStepPct.takeIf { it.isFinite() }
                ?: PaperBotAction.DEFAULT_MIN_DCA_STEP_PCT)
                .coerceIn(PaperBotAction.MIN_DCA_STEP_PCT, PaperBotAction.MAX_DCA_STEP_PCT),
            takerFeeRatePct = safeTakerFee,
            feesPaidUsd = safeFeesPaid,
            fundingPaidUsd = safeFundingPaid,
            lastFundingSettledAtMs = pos.lastFundingSettledAtMs.coerceAtLeast(0L),
            netRealizedPnlUsd = safeNetUsd,
            netRealizedPnlPct = safeNetPct
        )
    }

    private fun rebuildOpenSymbolIndex(positions: List<PaperBotPosition>) {
        openSymbols.clear()
        for (pos in positions) {
            if (pos.isOpen) {
                openSymbols.add(pos.symbol)
            }
        }
    }

    fun hasOpenPosition(symbol: String): Boolean = symbol in openSymbols

    fun openPosition(
        rule: TelemetryRule,
        action: PaperBotAction,
        currentRow: ScannerRowState
    ): PaperBotPosition? = synchronized(lock) {
        val rawEntryPrice = currentRow.livePrice
        if (!rawEntryPrice.isFinite() || rawEntryPrice <= 0.0) return@synchronized null

        val safeSide = action.side.trim().uppercase()
        if (safeSide != SIDE_LONG && safeSide != SIDE_SHORT) return@synchronized null

        val rules = exchangeInfoCache.getRulesOrDefault(currentRow.symbol)
        if (!rules.status.equals(SymbolTradingRules.STATUS_TRADING, ignoreCase = true)) {
            _lastSkipReason.value = "${currentRow.symbol}: contract status ${rules.status} is not TRADING"
            return@synchronized null
        }

        val entryPrice = ExchangeInfoCache.roundPriceToTick(rawEntryPrice, rules.tickSize)
            .takeIf { it.isFinite() && it > 0.0 } ?: rawEntryPrice

        val currentOpen = _openPositions.value

        // Global (symbol, timeframe) exclusivity with controlled DCA scale-in
        val existing = currentOpen.firstOrNull {
            it.symbol == currentRow.symbol &&
                it.timeframe == currentRow.timeframe
        }
        if (existing != null) {
            if (existing.side != safeSide) return@synchronized null
            val effectiveMaxDcaEntries = minOf(existing.maxDcaEntries, action.maxDcaEntries)
                .coerceIn(PaperBotAction.MIN_DCA_ENTRIES, PaperBotAction.MAX_DCA_ENTRIES)
            if (existing.entryCount >= effectiveMaxDcaEntries) {
                return@synchronized null
            }
            if (existing.entryPrice <= 0.0) return@synchronized null

            val adverseMovePct = if (safeSide == SIDE_LONG) {
                ((existing.entryPrice - entryPrice) / existing.entryPrice) * 100.0
            } else {
                ((entryPrice - existing.entryPrice) / existing.entryPrice) * 100.0
            }
            val requiredStepPct = maxOf(existing.minDcaStepPct, action.minDcaStepPct)
            if (!adverseMovePct.isFinite() || adverseMovePct < requiredStepPct) {
                return@synchronized null
            }

            val availableFreeEquity = _virtualEquityUsd.value
            if (!availableFreeEquity.isFinite() || availableFreeEquity <= 0.0) return@synchronized null
            val openEquity = currentOpen.sumOf { (it.marginUsd + it.unrealizedPnlUsd).coerceAtLeast(0.0) }
            val totalAccountEquity = availableFreeEquity + openEquity
            if (!totalAccountEquity.isFinite() || totalAccountEquity <= 0.0) return@synchronized null

            val safeDcaRiskPct = action.dcaRiskPct.coerceIn(
                PaperBotAction.MIN_POSITION_RISK_PCT,
                PaperBotAction.MAX_POSITION_RISK_PCT
            )
            val addRiskUsd = totalAccountEquity * (safeDcaRiskPct / 100.0)
            val rawAddMargin = addRiskUsd / (existing.stopLossPct / 100.0)
            val perTrancheMaxMargin = (totalAccountEquity * MAX_SINGLE_MARGIN_FRACTION) / effectiveMaxDcaEntries
            val maxSinglePositionMargin = (totalAccountEquity * MAX_SINGLE_MARGIN_FRACTION - existing.marginUsd)
                .coerceAtLeast(0.0)
            val addMarginUsd = rawAddMargin
                .coerceAtMost(perTrancheMaxMargin)
                .coerceAtMost(maxSinglePositionMargin)
                .coerceAtMost(availableFreeEquity)
            if (!addMarginUsd.isFinite() || addMarginUsd <= 0.0) return@synchronized null

            val dcaSizing = ExchangeInfoCache.validateOrderSizing(
                marginUsd = addMarginUsd,
                leverage = existing.leverage,
                entryPrice = entryPrice,
                rules = rules
            )
            if (!dcaSizing.isValid) {
                _lastSkipReason.value = "${currentRow.symbol} DCA: ${dcaSizing.reason ?: "Order sizing invalid"}"
                return@synchronized null
            }

            val addNotionalUsd = addMarginUsd * existing.leverage
            val oldQty = existing.notionalUsd / existing.entryPrice
            val addQty = addNotionalUsd / entryPrice
            val totalQty = oldQty + addQty
            if (!totalQty.isFinite() || totalQty <= 0.0) return@synchronized null

            val newNotionalUsd = existing.notionalUsd + addNotionalUsd
            val newMarginUsd = existing.marginUsd + addMarginUsd
            val newAvgEntry = newNotionalUsd / totalQty
            val (newStopLossPrice, newTakeProfitPrice) = snapTargetsToTick(
                anchorPrice = newAvgEntry,
                side = safeSide,
                slPct = existing.stopLossPct,
                tpPct = existing.takeProfitPct,
                tickSize = rules.tickSize
            )
            val addFeeUsd = addNotionalUsd * (existing.takerFeeRatePct / 100.0)

            val mergedDraft = existing.copy(
                marginUsd = newMarginUsd,
                notionalUsd = newNotionalUsd,
                entryPrice = newAvgEntry,
                currentPrice = entryPrice,
                stopLossPrice = newStopLossPrice,
                takeProfitPrice = newTakeProfitPrice,
                entryCount = existing.entryCount + 1,
                contradictionStreak = 0,
                feesPaidUsd = existing.feesPaidUsd + addFeeUsd
            )
            val (roePct, pnlUsd) = computeIsolatedPnl(mergedDraft, entryPrice)
            val mergedPosition = mergedDraft.copy(
                unrealizedPnlPct = roePct,
                unrealizedPnlUsd = pnlUsd,
                maxAdverseExcursionPct = minOf(existing.maxAdverseExcursionPct, roePct),
                maxFavorableExcursionPct = maxOf(existing.maxFavorableExcursionPct, roePct)
            )

            _virtualEquityUsd.value = (availableFreeEquity - addMarginUsd).coerceAtLeast(0.0)
            _lastSkipReason.value = null
            val updatedOpen = currentOpen.map { if (it.id == existing.id) mergedPosition else it }
            _openPositions.value = updatedOpen
            rebuildOpenSymbolIndex(updatedOpen)
            persistAtomically()
            return@synchronized mergedPosition
        }

        if (currentOpen.size >= MAX_OPEN_POSITIONS) return@synchronized null

        val availableFreeEquity = _virtualEquityUsd.value
        if (!availableFreeEquity.isFinite() || availableFreeEquity <= 0.0) return@synchronized null
        val openEquity = currentOpen.sumOf { (it.marginUsd + it.unrealizedPnlUsd).coerceAtLeast(0.0) }
        val totalAccountEquity = availableFreeEquity + openEquity
        if (!totalAccountEquity.isFinite() || totalAccountEquity <= 0.0) return@synchronized null

        val safeLeverage = action.maxLeverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE)
        val safeSlPct = action.stopLossPct.coerceIn(PaperBotAction.MIN_SL_PCT, PaperBotAction.MAX_SL_PCT)
        val safeTpPct = action.takeProfitPct.coerceAtLeast(PaperBotAction.MIN_TP_PCT)
        val effectiveMaxDcaEntries = action.maxDcaEntries.coerceIn(
            PaperBotAction.MIN_DCA_ENTRIES,
            PaperBotAction.MAX_DCA_ENTRIES
        )
        val rawRiskPct = if (effectiveMaxDcaEntries > 1) action.dcaRiskPct else action.positionRiskPct
        val safeRiskPct = rawRiskPct.coerceIn(
            PaperBotAction.MIN_POSITION_RISK_PCT,
            PaperBotAction.MAX_POSITION_RISK_PCT
        )

        val riskUsd = availableFreeEquity * (safeRiskPct / 100.0)
        val rawMargin = riskUsd / (safeSlPct / 100.0)
        val perTrancheMaxMargin = (totalAccountEquity * MAX_SINGLE_MARGIN_FRACTION) / effectiveMaxDcaEntries
        val marginUsd = rawMargin
            .coerceAtMost(perTrancheMaxMargin)
            .coerceAtMost(availableFreeEquity)
        if (!marginUsd.isFinite() || marginUsd <= 0.0) return@synchronized null

        val sizingCheck = ExchangeInfoCache.validateOrderSizing(
            marginUsd = marginUsd,
            leverage = safeLeverage,
            entryPrice = entryPrice,
            rules = rules
        )
        if (!sizingCheck.isValid) {
            _lastSkipReason.value = "${currentRow.symbol}: ${sizingCheck.reason ?: "Order sizing invalid"}"
            return@synchronized null
        }

        val notionalUsd = marginUsd * safeLeverage
        val (stopLossPrice, takeProfitPrice) = snapTargetsToTick(
            anchorPrice = entryPrice,
            side = safeSide,
            slPct = safeSlPct,
            tpPct = safeTpPct,
            tickSize = rules.tickSize
        )
        val entryFeeUsd = notionalUsd * (DEFAULT_TAKER_FEE_RATE_PCT / 100.0)

        val entryThesis = EntryThesis(
            stage = currentRow.confirmedStage,
            flowRegime = currentRow.card7.activeRegime,
            warningFlags = currentRow.warningFlags.toSet(),
            leveragedStandoff = currentRow.card8.isLeveragedStandoff,
            aPlusLong = currentRow.isAPlusLongSignal,
            aPlusShort = currentRow.isAPlusShortSignal
        )

        val openedAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
        val position = PaperBotPosition(
            id = "bot_${openedAt}_${idCounter.getAndIncrement()}",
            ruleId = rule.id,
            ruleName = rule.name,
            symbol = currentRow.symbol,
            timeframe = currentRow.timeframe,
            side = safeSide,
            leverage = safeLeverage,
            isolatedMarginOnly = true,
            marginUsd = marginUsd,
            notionalUsd = notionalUsd,
            entryPrice = entryPrice,
            currentPrice = entryPrice,
            stopLossPct = safeSlPct,
            takeProfitPct = safeTpPct,
            stopLossPrice = stopLossPrice,
            takeProfitPrice = takeProfitPrice,
            unrealizedPnlPct = 0.0,
            unrealizedPnlUsd = 0.0,
            openedAtMs = openedAt,
            isOpen = true,
            entryThesis = entryThesis,
            contradictionScore = 0,
            contradictionStreak = 0,
            exitOnContradictoryFlags = action.exitOnContradictoryFlags,
            exitConditions = action.exitConditions,
            invalidationThreshold = action.invalidationThreshold.coerceAtLeast(1),
            invalidationConfirmationScans = action.invalidationConfirmationScans.coerceAtLeast(1),
            entryCount = 1,
            maxDcaEntries = action.maxDcaEntries,
            minDcaStepPct = action.minDcaStepPct,
            takerFeeRatePct = DEFAULT_TAKER_FEE_RATE_PCT,
            feesPaidUsd = entryFeeUsd,
            fundingPaidUsd = 0.0,
            lastFundingSettledAtMs = openedAt
        )

        _virtualEquityUsd.value = (availableFreeEquity - marginUsd).coerceAtLeast(0.0)
        _lastSkipReason.value = null
        val updatedOpen = (listOf(position) + currentOpen).take(MAX_OPEN_POSITIONS)
        _openPositions.value = updatedOpen
        rebuildOpenSymbolIndex(updatedOpen)
        persistAtomically()
        position
    }

    fun computeContradictionScore(position: PaperBotPosition, row: ScannerRowState): Int {
        val thesis = position.entryThesis
        val currentStage = row.confirmedStage
        val currentFlow = row.card7.activeRegime
        val currentFlags = row.warningFlags
        val standoffNow = row.card8.isLeveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in currentFlags
        val standoffAtEntry = thesis.leveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in thesis.warningFlags

        var score = 0
        if (position.side == SIDE_LONG) {
            // Strong thesis reversals
            if (row.isAPlusShortSignal && !thesis.aPlusShort) {
                score += 50
            }
            if (currentStage in BEAR_CONTRADICTION_STAGES && thesis.stage != currentStage) {
                score += 50
            }
            // Structural deterioration
            if (currentStage == "DISTRIBUTION" && thesis.stage != "DISTRIBUTION") {
                score += 30
            }
            if (currentStage == "BULL EXHAUSTION" && thesis.stage != "BULL EXHAUSTION") {
                score += 30
            }
            if (standoffNow && !standoffAtEntry) {
                score += 25
            }
            // Bearish flow
            if (currentFlow == "LONG TRAP" && thesis.flowRegime != "LONG TRAP") {
                score += 25
            }
            if (currentFlow == "EXPANSIVE SELLING" && thesis.flowRegime != "EXPANSIVE SELLING") {
                score += 20
            }
            if (currentFlow == "THIN-BID DROP" && thesis.flowRegime != "THIN-BID DROP") {
                score += 20
            }
            // Bearish warnings (WarningFlag enum constants in codebase)
            if (WarningFlag.LONG_TRAP in currentFlags && WarningFlag.LONG_TRAP !in thesis.warningFlags) {
                score += 20
            }
        } else if (position.side == SIDE_SHORT) {
            // Strong thesis reversals
            if (row.isAPlusLongSignal && !thesis.aPlusLong) {
                score += 50
            }
            if (currentStage in BULL_CONTRADICTION_STAGES && thesis.stage != currentStage) {
                score += 50
            }
            // Structural deterioration
            if (WarningFlag.SQUEEZE_RISK in currentFlags && WarningFlag.SQUEEZE_RISK !in thesis.warningFlags) {
                score += 25
            }
            if (standoffNow && !standoffAtEntry) {
                score += 25
            }
            // Bullish flow
            if (currentFlow == "SHORT TRAP" && thesis.flowRegime != "SHORT TRAP") {
                score += 25
            }
            if (currentFlow == "EXPANSIVE BUYING" && thesis.flowRegime != "EXPANSIVE BUYING") {
                score += 20
            }
            if (currentFlow == "ASK ABSORPTION" && thesis.flowRegime != "ASK ABSORPTION") {
                score += 20
            }
        }
        return score
    }

    fun evaluateScanCycleForRow(
        row: ScannerRowState,
        historySnapshots: List<ScannerRowState> = listOf(row),
        rules: List<TelemetryRule> = emptyList(),
        ruleEvaluator: RuleEvaluator = RuleEvaluator(),
        nowMs: Long = if (row.updatedAtMs > 0L) row.updatedAtMs else System.currentTimeMillis(),
        lastFundingRate: Double? = null,
        nextFundingTimeMs: Long? = null
    ): Int = synchronized(lock) {
        val currentOpen = _openPositions.value
        if (currentOpen.none { it.symbol == row.symbol && it.timeframe == row.timeframe }) {
            return@synchronized 0
        }

        val effectiveHistory = if (historySnapshots.isNotEmpty()) historySnapshots else listOf(row)
        val rulesById = rules.associateBy { it.id }

        val remainingOpen = ArrayList<PaperBotPosition>(currentOpen.size)
        val newlyClosed = ArrayList<PaperBotPosition>()
        var equityDelta = 0.0
        var anyStateChanged = false

        for (pos in currentOpen) {
            if (pos.symbol != row.symbol || pos.timeframe != row.timeframe) {
                remainingOpen.add(pos)
                continue
            }

            val (settledPos, fundingSettled) = settleFundingIfDue(
                pos = pos,
                nowMs = nowMs,
                lastFundingRate = lastFundingRate,
                nextFundingTimeMs = nextFundingTimeMs
            )
            if (fundingSettled) anyStateChanged = true

            val ruleActions = rulesById[settledPos.ruleId]?.actions?.filterIsInstance<PaperBotAction>().orEmpty()
            val matchingAction = ruleActions.firstOrNull { it.side == settledPos.side } ?: ruleActions.firstOrNull()

            val exitConditions = matchingAction?.exitConditions ?: settledPos.exitConditions
            val exitOnContradictoryFlags = matchingAction?.exitOnContradictoryFlags ?: settledPos.exitOnContradictoryFlags
            val threshold = (matchingAction?.invalidationThreshold ?: settledPos.invalidationThreshold).coerceAtLeast(1)
            val confirmationScans = (matchingAction?.invalidationConfirmationScans ?: settledPos.invalidationConfirmationScans)
                .coerceAtLeast(1)

            val exitPrice = row.livePrice.takeIf { it.isFinite() && it > 0.0 }
                ?: settledPos.currentPrice.takeIf { it.isFinite() && it > 0.0 }
                ?: settledPos.entryPrice
            val (roePct, pnlUsd) = computeIsolatedPnl(settledPos, exitPrice)
            val updatedMae = minOf(settledPos.maxAdverseExcursionPct, roePct)
            val updatedMfe = maxOf(settledPos.maxFavorableExcursionPct, roePct)

            val hasExitConditions = exitConditions != null &&
                (exitConditions.all.isNotEmpty() || exitConditions.any.isNotEmpty())

            if (hasExitConditions && ruleEvaluator.evaluateConditions(exitConditions, effectiveHistory)) {
                val closedPos = buildClosedPosition(
                    pos = settledPos,
                    exitPrice = exitPrice,
                    exitReason = REASON_RULE_EXIT,
                    closedAtMs = nowMs,
                    grossRoePct = roePct,
                    grossPnlUsd = pnlUsd,
                    updatedMae = updatedMae,
                    updatedMfe = updatedMfe
                )
                newlyClosed.add(closedPos)
                equityDelta += (settledPos.marginUsd + pnlUsd).coerceAtLeast(0.0)
                anyStateChanged = true
            } else if (exitOnContradictoryFlags) {
                val score = computeContradictionScore(settledPos, row)
                val nextStreak = if (score >= threshold) settledPos.contradictionStreak + 1 else 0

                if (nextStreak >= confirmationScans) {
                    val closedPos = buildClosedPosition(
                        pos = settledPos,
                        exitPrice = exitPrice,
                        exitReason = REASON_SIGNAL_INVALIDATED,
                        closedAtMs = nowMs,
                        grossRoePct = roePct,
                        grossPnlUsd = pnlUsd,
                        updatedMae = updatedMae,
                        updatedMfe = updatedMfe,
                        contradictionScore = score,
                        contradictionStreak = nextStreak
                    )
                    newlyClosed.add(closedPos)
                    equityDelta += (settledPos.marginUsd + pnlUsd).coerceAtLeast(0.0)
                    anyStateChanged = true
                } else {
                    if (settledPos.contradictionScore != score ||
                        settledPos.contradictionStreak != nextStreak ||
                        settledPos.currentPrice != exitPrice ||
                        updatedMae != settledPos.maxAdverseExcursionPct ||
                        updatedMfe != settledPos.maxFavorableExcursionPct
                    ) {
                        anyStateChanged = true
                    }
                    remainingOpen.add(
                        settledPos.copy(
                            currentPrice = exitPrice,
                            unrealizedPnlPct = roePct,
                            unrealizedPnlUsd = pnlUsd,
                            contradictionScore = score,
                            contradictionStreak = nextStreak,
                            maxAdverseExcursionPct = updatedMae,
                            maxFavorableExcursionPct = updatedMfe
                        )
                    )
                }
            } else {
                if (settledPos.contradictionScore != 0 ||
                    settledPos.contradictionStreak != 0 ||
                    settledPos.currentPrice != exitPrice ||
                    updatedMae != settledPos.maxAdverseExcursionPct ||
                    updatedMfe != settledPos.maxFavorableExcursionPct
                ) {
                    anyStateChanged = true
                }
                remainingOpen.add(
                    settledPos.copy(
                        currentPrice = exitPrice,
                        unrealizedPnlPct = roePct,
                        unrealizedPnlUsd = pnlUsd,
                        contradictionScore = 0,
                        contradictionStreak = 0,
                        maxAdverseExcursionPct = updatedMae,
                        maxFavorableExcursionPct = updatedMfe
                    )
                )
            }
        }

        if (newlyClosed.isNotEmpty()) {
            _virtualEquityUsd.value = (_virtualEquityUsd.value + equityDelta).coerceAtLeast(0.0)
            _openPositions.value = remainingOpen
            _closedPositions.value = (newlyClosed + _closedPositions.value).take(MAX_CLOSED_POSITIONS)
            rebuildOpenSymbolIndex(remainingOpen)
            persistAtomically()
        } else if (anyStateChanged) {
            _openPositions.value = remainingOpen
            persistAtomically()
        }

        newlyClosed.size
    }

    fun onLivePriceTick(
        symbol: String,
        livePrice: Double,
        nowMs: Long = System.currentTimeMillis(),
        lastFundingRate: Double? = null,
        nextFundingTimeMs: Long? = null
    ): Int {
        if (!livePrice.isFinite() || livePrice <= 0.0 || !hasOpenPosition(symbol)) return 0

        return synchronized(lock) {
            if (!hasOpenPosition(symbol)) return@synchronized 0

            val currentOpen = _openPositions.value
            val remainingOpen = ArrayList<PaperBotPosition>(currentOpen.size)
            val newlyClosed = ArrayList<PaperBotPosition>()
            var equityDelta = 0.0
            var anyPriceChanged = false
            var anyFundingChanged = false

            for (pos in currentOpen) {
                if (pos.symbol != symbol) {
                    remainingOpen.add(pos)
                    continue
                }

                val (settledPos, fundingSettled) = settleFundingIfDue(
                    pos = pos,
                    nowMs = nowMs,
                    lastFundingRate = lastFundingRate,
                    nextFundingTimeMs = nextFundingTimeMs
                )
                if (fundingSettled) anyFundingChanged = true

                val (roePct, pnlUsd) = computeIsolatedPnl(settledPos, livePrice)
                val updatedMae = minOf(settledPos.maxAdverseExcursionPct, roePct)
                val updatedMfe = maxOf(settledPos.maxFavorableExcursionPct, roePct)
                val triggerReason = evaluateTriggerReason(settledPos, livePrice)
                if (triggerReason != null) {
                    val closedPos = buildClosedPosition(
                        pos = settledPos,
                        exitPrice = livePrice,
                        exitReason = triggerReason,
                        closedAtMs = nowMs,
                        grossRoePct = roePct,
                        grossPnlUsd = pnlUsd,
                        updatedMae = updatedMae,
                        updatedMfe = updatedMfe
                    )
                    newlyClosed.add(closedPos)
                    equityDelta += (settledPos.marginUsd + pnlUsd).coerceAtLeast(0.0)
                    anyPriceChanged = true
                } else {
                    if (settledPos.currentPrice != livePrice ||
                        updatedMae != settledPos.maxAdverseExcursionPct ||
                        updatedMfe != settledPos.maxFavorableExcursionPct
                    ) {
                        anyPriceChanged = true
                    }
                    remainingOpen.add(
                        settledPos.copy(
                            currentPrice = livePrice,
                            unrealizedPnlPct = roePct,
                            unrealizedPnlUsd = pnlUsd,
                            maxAdverseExcursionPct = updatedMae,
                            maxFavorableExcursionPct = updatedMfe
                        )
                    )
                }
            }

            if (newlyClosed.isNotEmpty()) {
                _virtualEquityUsd.value = (_virtualEquityUsd.value + equityDelta).coerceAtLeast(0.0)
                _openPositions.value = remainingOpen
                _closedPositions.value = (newlyClosed + _closedPositions.value).take(MAX_CLOSED_POSITIONS)
                rebuildOpenSymbolIndex(remainingOpen)
                persistAtomically()
            } else if (anyFundingChanged) {
                _openPositions.value = remainingOpen
                persistAtomically()
            } else if (anyPriceChanged) {
                _openPositions.value = remainingOpen
            }

            newlyClosed.size
        }
    }

    fun closePositionManually(
        positionId: String,
        nowMs: Long = System.currentTimeMillis(),
        lastFundingRate: Double? = null,
        nextFundingTimeMs: Long? = null
    ): PaperBotPosition? = synchronized(lock) {
        val currentOpen = _openPositions.value
        val target = currentOpen.firstOrNull { it.id == positionId } ?: return@synchronized null

        val (settledTarget, _) = settleFundingIfDue(
            pos = target,
            nowMs = nowMs,
            lastFundingRate = lastFundingRate,
            nextFundingTimeMs = nextFundingTimeMs
        )
        val exitPrice = settledTarget.currentPrice.takeIf { it.isFinite() && it > 0.0 } ?: settledTarget.entryPrice
        val (roePct, pnlUsd) = computeIsolatedPnl(settledTarget, exitPrice)
        val updatedMae = minOf(settledTarget.maxAdverseExcursionPct, roePct)
        val updatedMfe = maxOf(settledTarget.maxFavorableExcursionPct, roePct)
        val closed = buildClosedPosition(
            pos = settledTarget,
            exitPrice = exitPrice,
            exitReason = REASON_MANUAL_CLOSE,
            closedAtMs = nowMs,
            grossRoePct = roePct,
            grossPnlUsd = pnlUsd,
            updatedMae = updatedMae,
            updatedMfe = updatedMfe
        )

        val remainingOpen = currentOpen.filterNot { it.id == positionId }
        _virtualEquityUsd.value = (_virtualEquityUsd.value + (settledTarget.marginUsd + pnlUsd).coerceAtLeast(0.0))
            .coerceAtLeast(0.0)
        _openPositions.value = remainingOpen
        _closedPositions.value = (listOf(closed) + _closedPositions.value).take(MAX_CLOSED_POSITIONS)
        rebuildOpenSymbolIndex(remainingOpen)
        persistAtomically()
        closed
    }

    fun exportClosedPositionsCsv(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine(
            "id,ruleId,ruleName,symbol,timeframe,side,leverage,marginUsd,entryPrice,exitPrice," +
                "exitReason,realizedPnlPct,realizedPnlUsd,maxAdverseExcursionPct,maxFavorableExcursionPct," +
                "contradictionScore,contradictionStreak,invalidationThreshold,invalidationConfirmationScans," +
                "openedAtMs,closedAtMs,entryCount,feesPaidUsd,fundingPaidUsd,netRealizedPnlPct"
        )
        for (pos in _closedPositions.value) {
            val computedNetPct = pos.netRealizedPnlPct ?: pos.realizedPnlUsd?.let { gross ->
                if (pos.marginUsd > 0.0) {
                    (((gross - pos.feesPaidUsd - pos.fundingPaidUsd).coerceAtLeast(-pos.marginUsd)) / pos.marginUsd) * 100.0
                } else {
                    0.0
                }
            }
            sb.append(csvCell(pos.id)).append(',')
            sb.append(csvCell(pos.ruleId)).append(',')
            sb.append(csvCell(pos.ruleName)).append(',')
            sb.append(csvCell(pos.symbol)).append(',')
            sb.append(csvCell(pos.timeframe)).append(',')
            sb.append(csvCell(pos.side)).append(',')
            sb.append(pos.leverage).append(',')
            sb.append("%.4f".format(Locale.US, pos.marginUsd)).append(',')
            sb.append(formatNum(pos.entryPrice)).append(',')
            sb.append(pos.exitPrice?.let { formatNum(it) } ?: "").append(',')
            sb.append(csvCell(pos.exitReason ?: "")).append(',')
            sb.append(pos.realizedPnlPct?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
            sb.append(pos.realizedPnlUsd?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
            sb.append("%.4f".format(Locale.US, pos.maxAdverseExcursionPct)).append(',')
            sb.append("%.4f".format(Locale.US, pos.maxFavorableExcursionPct)).append(',')
            sb.append(pos.contradictionScore).append(',')
            sb.append(pos.contradictionStreak).append(',')
            sb.append(pos.invalidationThreshold).append(',')
            sb.append(pos.invalidationConfirmationScans).append(',')
            sb.append(pos.openedAtMs).append(',')
            sb.append(pos.closedAtMs?.toString() ?: "").append(',')
            sb.append(pos.entryCount).append(',')
            sb.append("%.4f".format(Locale.US, pos.feesPaidUsd)).append(',')
            sb.append("%.4f".format(Locale.US, pos.fundingPaidUsd)).append(',')
            sb.append(computedNetPct?.let { "%.4f".format(Locale.US, it) } ?: "")
            sb.appendLine()
        }
        sb.toString()
    }

    fun resetPaperAccount() = synchronized(lock) {
        _virtualEquityUsd.value = INITIAL_EQUITY_USD
        _openPositions.value = emptyList()
        _closedPositions.value = emptyList()
        _lastSkipReason.value = null
        openSymbols.clear()
        persistAtomically()
    }

    private fun snapTargetsToTick(
        anchorPrice: Double,
        side: String,
        slPct: Double,
        tpPct: Double,
        tickSize: Double
    ): Pair<Double, Double> {
        val rawSl = if (side == SIDE_LONG) {
            anchorPrice * (1.0 - slPct / 100.0)
        } else {
            anchorPrice * (1.0 + slPct / 100.0)
        }
        val rawTp = if (side == SIDE_LONG) {
            anchorPrice * (1.0 + tpPct / 100.0)
        } else {
            anchorPrice * (1.0 - tpPct / 100.0)
        }
        var sl = ExchangeInfoCache.roundPriceToTick(rawSl, tickSize)
        var tp = ExchangeInfoCache.roundPriceToTick(rawTp, tickSize)
        if (tickSize.isFinite() && tickSize > 0.0) {
            val bdAnchor = BigDecimal.valueOf(anchorPrice)
            val bdTick = BigDecimal.valueOf(tickSize)
            if (side == SIDE_LONG) {
                if (sl >= anchorPrice) {
                    sl = bdAnchor.subtract(bdTick).toDouble().coerceAtLeast(tickSize)
                }
                if (tp <= anchorPrice) {
                    tp = bdAnchor.add(bdTick).toDouble()
                }
            } else {
                if (sl <= anchorPrice) {
                    sl = bdAnchor.add(bdTick).toDouble()
                }
                if (tp >= anchorPrice) {
                    tp = bdAnchor.subtract(bdTick).toDouble().coerceAtLeast(tickSize)
                }
            }
        }
        return sl to tp
    }

    private fun settleFundingIfDue(
        pos: PaperBotPosition,
        nowMs: Long,
        lastFundingRate: Double?,
        nextFundingTimeMs: Long?
    ): Pair<PaperBotPosition, Boolean> {
        if (lastFundingRate == null || !lastFundingRate.isFinite() || pos.notionalUsd <= 0.0) {
            return pos to false
        }
        val lastSettled = pos.lastFundingSettledAtMs.coerceAtLeast(pos.openedAtMs)
        val validNextFunding = nextFundingTimeMs?.takeIf { it > 0L }
        val dueByNextTime = validNextFunding != null &&
            nowMs >= validNextFunding &&
            lastSettled < validNextFunding
        val prevFundingTime = validNextFunding?.minus(FUNDING_INTERVAL_MS)
        val dueByRolledInterval = prevFundingTime != null &&
            prevFundingTime > 0L &&
            nowMs >= prevFundingTime &&
            lastSettled < prevFundingTime
        val dueByClockBoundary = validNextFunding == null &&
            (nowMs / FUNDING_INTERVAL_MS) > (lastSettled / FUNDING_INTERVAL_MS)

        if (!dueByNextTime && !dueByRolledInterval && !dueByClockBoundary) {
            return pos to false
        }

        // Positive funding rate -> LONGS pay, SHORTS receive rebate (negative cost)
        val fundingDeltaUsd = if (pos.side == SIDE_LONG) {
            pos.notionalUsd * lastFundingRate
        } else {
            -pos.notionalUsd * lastFundingRate
        }
        val settledMarker = if (dueByNextTime) {
            maxOf(validNextFunding, nowMs)
        } else {
            nowMs
        }
        return pos.copy(
            fundingPaidUsd = pos.fundingPaidUsd + fundingDeltaUsd,
            lastFundingSettledAtMs = settledMarker
        ) to true
    }

    private fun buildClosedPosition(
        pos: PaperBotPosition,
        exitPrice: Double,
        exitReason: String,
        closedAtMs: Long,
        grossRoePct: Double,
        grossPnlUsd: Double,
        updatedMae: Double,
        updatedMfe: Double,
        contradictionScore: Int = pos.contradictionScore,
        contradictionStreak: Int = pos.contradictionStreak
    ): PaperBotPosition {
        val rules = exchangeInfoCache.getRulesOrDefault(pos.symbol)
        val exitNotionalUsd = pos.marginUsd * pos.leverage
        val exitFeeUsd = exitNotionalUsd * (pos.takerFeeRatePct / 100.0)
        val isLiquidated = grossRoePct <= -100.0 || exitReason == REASON_LIQUIDATION
        val liquidationFeeUsd = if (isLiquidated) {
            exitNotionalUsd * (rules.liquidationFeePct / 100.0)
        } else {
            0.0
        }
        val totalFeesPaidUsd = pos.feesPaidUsd + exitFeeUsd + liquidationFeeUsd
        val netPnlUsd = if (pos.marginUsd > 0.0) {
            (grossPnlUsd - totalFeesPaidUsd - pos.fundingPaidUsd).coerceAtLeast(-pos.marginUsd)
        } else {
            0.0
        }
        val netPnlPct = if (pos.marginUsd > 0.0) {
            (netPnlUsd / pos.marginUsd) * 100.0
        } else {
            0.0
        }
        return pos.copy(
            currentPrice = exitPrice,
            unrealizedPnlPct = grossRoePct,
            unrealizedPnlUsd = grossPnlUsd,
            closedAtMs = closedAtMs,
            exitPrice = exitPrice,
            exitReason = exitReason,
            realizedPnlPct = grossRoePct,
            realizedPnlUsd = grossPnlUsd,
            isOpen = false,
            contradictionScore = contradictionScore,
            contradictionStreak = contradictionStreak,
            maxAdverseExcursionPct = updatedMae,
            maxFavorableExcursionPct = updatedMfe,
            feesPaidUsd = totalFeesPaidUsd,
            netRealizedPnlUsd = netPnlUsd,
            netRealizedPnlPct = netPnlPct
        )
    }

    private fun evaluateTriggerReason(pos: PaperBotPosition, livePrice: Double): String? =
        if (pos.side == SIDE_LONG) {
            when {
                livePrice <= pos.stopLossPrice -> REASON_STOP_LOSS
                livePrice >= pos.takeProfitPrice -> REASON_TAKE_PROFIT
                else -> null
            }
        } else {
            when {
                livePrice >= pos.stopLossPrice -> REASON_STOP_LOSS
                livePrice <= pos.takeProfitPrice -> REASON_TAKE_PROFIT
                else -> null
            }
        }

    private fun computeIsolatedPnl(pos: PaperBotPosition, price: Double): Pair<Double, Double> {
        if (pos.entryPrice <= 0.0 || price <= 0.0) return 0.0 to 0.0
        val rawReturnPct = if (pos.side == SIDE_LONG) {
            ((price - pos.entryPrice) / pos.entryPrice) * 100.0
        } else {
            ((pos.entryPrice - price) / pos.entryPrice) * 100.0
        }
        val roePct = (rawReturnPct * pos.leverage).coerceAtLeast(-100.0)
        val pnlUsd = (pos.marginUsd * (roePct / 100.0)).coerceAtLeast(-pos.marginUsd)
        return roePct to pnlUsd
    }

    private fun persistAtomically() {
        runCatching {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val payload = RuleJson.json.encodeToString(
                PaperBotArchive(
                    virtualEquityUsd = _virtualEquityUsd.value,
                    openPositions = _openPositions.value,
                    closedPositions = _closedPositions.value
                )
            )
            val tmpFile = File(parent, "${storageFile.name}.tmp")
            tmpFile.writeText(payload, Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    private fun csvCell(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        return if (needsQuotes) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }

    private fun formatNum(value: Double): String {
        if (value == 0.0) return "0"
        return "%.8f".format(Locale.US, value).trimEnd('0').trimEnd('.')
    }

    companion object {
        const val FILE_NAME = "paper_bot_positions.json"
        const val INITIAL_EQUITY_USD = 1000.0
        const val MAX_SINGLE_MARGIN_FRACTION = 0.25
        const val MAX_OPEN_POSITIONS = 100
        const val MAX_CLOSED_POSITIONS = 1000
        const val DEFAULT_TAKER_FEE_RATE_PCT = 0.05
        const val FUNDING_INTERVAL_MS = 28_800_000L

        const val SIDE_LONG = "LONG"
        const val SIDE_SHORT = "SHORT"
        val REASON_TAKE_PROFIT = ExitReason.TAKE_PROFIT.name
        val REASON_STOP_LOSS = ExitReason.STOP_LOSS.name
        val REASON_MANUAL_CLOSE = ExitReason.MANUAL_CLOSE.name
        val REASON_SIGNAL_INVALIDATED = ExitReason.SIGNAL_INVALIDATED.name
        val REASON_RULE_EXIT = ExitReason.RULE_EXIT.name
        val REASON_LIQUIDATION = ExitReason.LIQUIDATION.name

        private val BEAR_CONTRADICTION_STAGES = setOf(
            "EARLY / ESTABLISHED BEAR",
            "LATE-STAGE BEAR / SQUEEZE RISK"
        )

        private val BULL_CONTRADICTION_STAGES = setOf(
            "EARLY BULL",
            "ESTABLISHED BULL",
            "LATE-STAGE BULL"
        )

        internal fun readClosedPositionsCsvPayload(positionsFile: File): ByteArray {
            val csv = PaperBotEngine(positionsFile).exportClosedPositionsCsv()
            return csv.toByteArray(Charsets.UTF_8)
        }
    }
}
