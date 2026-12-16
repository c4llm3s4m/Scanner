package com.siam.perpradarscanner.data.rule

import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.WarningFlag

class TelemetryHistoryBuffer {
    private val buffers = HashMap<Pair<String, String>, ArrayDeque<ScannerRowState>>()
    private val extendedBuffers = HashMap<Pair<String, String>, ArrayDeque<ScannerRowState>>()
    private val latestMarketContexts = HashMap<String, MarketContextSnapshot>()

    @Synchronized
    fun record(row: ScannerRowState) {
        val key = row.symbol to row.timeframe
        val deque = buffers.getOrPut(key) { ArrayDeque(MAX_HISTORY_SCANS + 1) }
        deque.addLast(row)
        while (deque.size > MAX_HISTORY_SCANS) {
            deque.removeFirst()
        }

        val extDeque = extendedBuffers.getOrPut(key) { ArrayDeque(EXTENDED_HISTORY_SCANS + 1) }
        extDeque.addLast(row)
        while (extDeque.size > EXTENDED_HISTORY_SCANS) {
            extDeque.removeFirst()
        }
    }

    @Synchronized
    fun latest(symbol: String, timeframe: String): ScannerRowState? =
        buffers[symbol to timeframe]?.lastOrNull()

    @Synchronized
    fun scansAgo(symbol: String, timeframe: String, scansBack: Int): ScannerRowState? {
        if (scansBack < 0) return null
        val deque = buffers[symbol to timeframe] ?: return null
        val targetIndex = deque.size - 1 - scansBack
        if (targetIndex < 0 || targetIndex >= deque.size) return null
        return deque[targetIndex]
    }

    @Synchronized
    fun history(symbol: String, timeframe: String): List<ScannerRowState> =
        buffers[symbol to timeframe]?.toList() ?: emptyList()

    @Synchronized
    fun extendedHistory(
        symbol: String,
        timeframe: String,
        maxScans: Int = EXTENDED_HISTORY_SCANS
    ): List<ScannerRowState> {
        val limit = maxScans.coerceIn(1, EXTENDED_HISTORY_SCANS)
        val list = extendedBuffers[symbol to timeframe]?.toList() ?: return emptyList()
        return if (list.size <= limit) list else list.takeLast(limit)
    }

    @Synchronized
    fun recordBatchMarketContext(rows: List<ScannerRowState>): Map<String, MarketContextSnapshot> {
        if (rows.isEmpty()) return emptyMap()
        val grouped = rows.groupBy { it.timeframe }
        val result = LinkedHashMap<String, MarketContextSnapshot>(grouped.size)
        for ((timeframe, tfRows) in grouped) {
            val snapshot = computeMarketContextSnapshot(timeframe, tfRows)
            latestMarketContexts[timeframe] = snapshot
            result[timeframe] = snapshot
        }
        return result
    }

    @Synchronized
    fun latestMarketContext(timeframe: String): MarketContextSnapshot? =
        latestMarketContexts[timeframe]

    @Synchronized
    fun clear() {
        buffers.clear()
        extendedBuffers.clear()
        latestMarketContexts.clear()
    }

    companion object {
        const val MAX_HISTORY_SCANS = 10
        const val EXTENDED_HISTORY_SCANS = 30

        private val BULL_STAGES = setOf(
            "EARLY BULL",
            "ESTABLISHED BULL",
            "LATE-STAGE BULL"
        )

        private val BEAR_STAGES = setOf(
            "EARLY / ESTABLISHED BEAR",
            "LATE-STAGE BEAR / SQUEEZE RISK",
            "DISTRIBUTION",
            "BULL EXHAUSTION"
        )

        fun computeMarketContextSnapshot(
            timeframe: String,
            rows: List<ScannerRowState>
        ): MarketContextSnapshot {
            val capturedAtMs = rows.maxOfOrNull { it.updatedAtMs }?.takeIf { it > 0L }
                ?: System.currentTimeMillis()
            if (rows.isEmpty()) {
                return MarketContextSnapshot(
                    timeframe = timeframe,
                    capturedAtMs = capturedAtMs,
                    universeSize = 0
                )
            }

            var deadCount = 0
            var choppyCount = 0
            var bullCount = 0
            var bearCount = 0
            var rotationCount = 0
            var aPlusLongCount = 0
            var aPlusShortCount = 0
            var cleanBullCount = 0
            var cleanBearCount = 0
            var squeezeRiskCount = 0
            var longTrapCount = 0
            var standoffCount = 0

            val tradeScores = ArrayList<Int>(rows.size)
            val crowdScores = ArrayList<Int>(rows.size)
            val volScales = ArrayList<Double>(rows.size)
            val changes24h = ArrayList<Double>(rows.size)
            var btcRow: ScannerRowState? = null

            for (row in rows) {
                if (row.symbol == "BTCUSDT") btcRow = row
                if (row.valtState.isDeadMarket) deadCount++
                if (row.isChoppy) choppyCount++
                when (row.confirmedStage) {
                    in BULL_STAGES -> bullCount++
                    in BEAR_STAGES -> bearCount++
                    else -> rotationCount++
                }
                if (row.isAPlusLongSignal) aPlusLongCount++
                if (row.isAPlusShortSignal) aPlusShortCount++
                if (row.cleanBullChecklist.isClean) cleanBullCount++
                if (row.cleanBearChecklist.isClean) cleanBearCount++
                if (WarningFlag.SQUEEZE_RISK in row.warningFlags) squeezeRiskCount++
                if (WarningFlag.LONG_TRAP in row.warningFlags) longTrapCount++
                if (row.card8.isLeveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in row.warningFlags) {
                    standoffCount++
                }

                tradeScores.add(row.card8.tradeabilityScore)
                crowdScores.add(row.card8.crowdingRiskScore)
                if (row.valtState.volScaleFactor.isFinite()) volScales.add(row.valtState.volScaleFactor)
                if (row.priceChange24hPct.isFinite()) changes24h.add(row.priceChange24hPct)
            }

            return MarketContextSnapshot(
                timeframe = timeframe,
                capturedAtMs = capturedAtMs,
                universeSize = rows.size,
                deadMarketCount = deadCount,
                choppyCount = choppyCount,
                bullStageCount = bullCount,
                bearStageCount = bearCount,
                rotationStageCount = rotationCount,
                aPlusLongCount = aPlusLongCount,
                aPlusShortCount = aPlusShortCount,
                cleanBullCount = cleanBullCount,
                cleanBearCount = cleanBearCount,
                squeezeRiskCount = squeezeRiskCount,
                longTrapCount = longTrapCount,
                leveragedStandoffCount = standoffCount,
                medianTradeability = medianInt(tradeScores),
                medianCrowding = medianInt(crowdScores),
                medianVolScale = medianDouble(volScales),
                medianChange24hPct = medianDouble(changes24h),
                btcLivePrice = btcRow?.livePrice?.takeIf { it > 0.0 },
                btcConfirmedStage = btcRow?.confirmedStage,
                btcFlowRegime = btcRow?.card7?.activeRegime,
                btcOiRegime = btcRow?.card6?.activeRegime,
                btcChange24hPct = btcRow?.priceChange24hPct?.takeIf { it.isFinite() },
                btcFundingRatePct = btcRow?.card6?.fundingRatePct?.takeIf { it.isFinite() }
            )
        }

        private fun medianInt(values: List<Int>): Int {
            if (values.isEmpty()) return 0
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) {
                sorted[mid]
            } else {
                (sorted[mid - 1] + sorted[mid]) / 2
            }
        }

        private fun medianDouble(values: List<Double>): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) {
                sorted[mid]
            } else {
                (sorted[mid - 1] + sorted[mid]) / 2.0
            }
        }
    }
}
