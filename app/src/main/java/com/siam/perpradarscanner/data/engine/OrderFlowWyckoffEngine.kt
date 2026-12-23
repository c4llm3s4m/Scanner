package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.OrderFlowSnapshot
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class WyckoffThresholds(
    val absMax: Double,
    val vacMin: Double,
    val trigger: Double,
    val scaleFactor: Double
)

object OrderFlowWyckoffEngine {

    private val bullRegimes = setOf(
        "EXPANSIVE BUYING",
        "ASK ABSORPTION",
        "SHORT TRAP",
        "THIN-ASK DRIFT"
    )

    private val bearRegimes = setOf(
        "EXPANSIVE SELLING",
        "BID ABSORPTION",
        "LONG TRAP",
        "THIN-BID DROP"
    )

    fun getThresholds(timeframe: String): WyckoffThresholds =
        when (timeframe.trim().lowercase(Locale.US)) {
            "1m" -> WyckoffThresholds(absMax = 0.03, vacMin = 0.20, trigger = 15.0, scaleFactor = 1.0)
            "5m" -> WyckoffThresholds(absMax = 0.07, vacMin = 0.45, trigger = 14.0, scaleFactor = 2.2)
            "15m" -> WyckoffThresholds(absMax = 0.12, vacMin = 0.75, trigger = 12.0, scaleFactor = 3.8)
            "30m" -> WyckoffThresholds(absMax = 0.17, vacMin = 1.05, trigger = 11.0, scaleFactor = 5.4)
            "1h" -> WyckoffThresholds(absMax = 0.22, vacMin = 1.50, trigger = 10.0, scaleFactor = 7.5)
            "4h" -> WyckoffThresholds(absMax = 0.45, vacMin = 3.00, trigger = 8.5, scaleFactor = 15.0)
            "1d" -> WyckoffThresholds(absMax = 1.10, vacMin = 7.00, trigger = 7.0, scaleFactor = 36.0)
            else -> WyckoffThresholds(absMax = 0.07, vacMin = 0.45, trigger = 14.0, scaleFactor = 2.2)
        }

    fun classifyRegime(
        deltaPct: Double,
        priceDeltaPct: Double,
        thresholds: WyckoffThresholds
    ): Pair<String, Long> = when {
        deltaPct >= thresholds.trigger && priceDeltaPct <= -thresholds.absMax ->
            "LONG TRAP" to 0xFFFF5252
        deltaPct <= -thresholds.trigger && priceDeltaPct >= thresholds.absMax ->
            "SHORT TRAP" to 0xFF00C853
        deltaPct >= thresholds.trigger && priceDeltaPct <= thresholds.absMax ->
            "ASK ABSORPTION" to 0xFFFF9100
        deltaPct <= -thresholds.trigger && priceDeltaPct >= -thresholds.absMax ->
            "BID ABSORPTION" to 0xFF00E5FF
        deltaPct >= thresholds.trigger && priceDeltaPct > thresholds.absMax ->
            "EXPANSIVE BUYING" to 0xFF00C853
        deltaPct <= -thresholds.trigger && priceDeltaPct < -thresholds.absMax ->
            "EXPANSIVE SELLING" to 0xFFFF5252
        abs(deltaPct) < thresholds.trigger && priceDeltaPct >= thresholds.vacMin ->
            "THIN-ASK DRIFT" to 0xFF66BB6A
        abs(deltaPct) < thresholds.trigger && priceDeltaPct <= -thresholds.vacMin ->
            "THIN-BID DROP" to 0xFFEF5350
        else ->
            "BALANCED FLOW" to 0xFF9CA3AF
    }

    fun evaluate(session: SymbolSession, timeframe: String): Card7OrderFlowRegimeState {
        val klines = session.klines
        val activeCandle = klines.lastOrNull() ?: return Card7OrderFlowRegimeState()
        val tfThresholds = getThresholds(timeframe)

        val closedCandles = if (klines.size > 1) klines.dropLast(1) else emptyList()
        session.seedVolumeHistoryIfNeeded(closedCandles)

        val volHistForClosed = session.getVolumeHistory()
        val avgClosedVol = if (volHistForClosed.isNotEmpty()) {
            volHistForClosed.average()
        } else {
            max(activeCandle.volume, 1.0)
        }

        // Seed/update tfWindowBuffers[timeframe] and dirEffBuffers[timeframe] from closed candles
        val lastProcessedClose = session.getLastProcessedTfCloseTime(timeframe)
        for (candle in closedCandles) {
            if (candle.closeTime > lastProcessedClose) {
                val cBuy = candle.takerBuyBaseVolume
                val cSell = candle.takerSellBaseVolume
                val cTotal = cBuy + cSell
                val cNet = cBuy - cSell
                val cDeltaPct = TelemetryDerivedMetrics.boundedNetDeltaPct(cBuy, cSell)
                val cPriceDeltaPct = if (candle.open > 0.0) ((candle.close - candle.open) / candle.open) * 100.0 else 0.0
                val cNormPrice = abs(cPriceDeltaPct) / tfThresholds.scaleFactor
                val cFlowEff = cNormPrice / max(abs(cDeltaPct), 1.0)
                val cSign = if (cNet >= 0.0) 1.0 else -1.0
                val cDirEff = (cPriceDeltaPct * cSign) / (tfThresholds.scaleFactor * max(abs(cDeltaPct), 1.0))
                val cEffortRatio = if (avgClosedVol > 0.0) cTotal / avgClosedVol else 1.0
                val (cRegime, _) = classifyRegime(cDeltaPct, cPriceDeltaPct, tfThresholds)
                session.appendTfWindowSnapshot(
                    tf = timeframe,
                    snapshot = OrderFlowSnapshot(
                        timestampMs = candle.closeTime,
                        deltaPct = cDeltaPct,
                        priceDeltaPct = cPriceDeltaPct,
                        regimeStr = cRegime,
                        effortRatio = cEffortRatio,
                        flowEfficiency = cFlowEff,
                        directionalEfficiency = cDirEff
                    ),
                    dirEff = cDirEff
                )
            }
        }

        val buyVol = activeCandle.takerBuyBaseVolume
        val sellVol = activeCandle.takerSellBaseVolume
        val anchorPrice = activeCandle.open
        val lastPrice = if (session.livePrice > 0.0) session.livePrice else activeCandle.close

        val totalVol = buyVol + sellVol
        val netDelta = buyVol - sellVol
        val deltaPct = TelemetryDerivedMetrics.boundedNetDeltaPct(buyVol, sellVol)
        val buySharePct = TelemetryDerivedMetrics.buySharePct(deltaPct)
        val sellSharePct = TelemetryDerivedMetrics.sellSharePct(deltaPct)
        val priceDeltaPct = if (anchorPrice > 0.0) ((lastPrice - anchorPrice) / anchorPrice) * 100.0 else 0.0

        val volHist = session.getVolumeHistory()
        val avg20Vol = if (volHist.isNotEmpty()) volHist.average() else max(totalVol, 1.0)
        val effortRatio = if (avg20Vol > 0.0) totalVol / avg20Vol else 1.0

        val normalizedPriceDelta = abs(priceDeltaPct) / tfThresholds.scaleFactor
        val flowEfficiency = normalizedPriceDelta / max(abs(deltaPct), 1.0)
        val deltaSign = if (netDelta >= 0.0) 1.0 else -1.0
        val directionalEfficiency = (priceDeltaPct * deltaSign) / (tfThresholds.scaleFactor * max(abs(deltaPct), 1.0))

        val (activeRegime, activeRegimeColorHex) = classifyRegime(deltaPct, priceDeltaPct, tfThresholds)

        val flowEffLabel = when {
            flowEfficiency < 0.02 -> "ABSORPTION"
            flowEfficiency <= 0.06 -> "NORMAL_AUCTION"
            flowEfficiency <= 0.12 -> "INITIATIVE_MOVE"
            else -> "LIQUIDITY_VACUUM"
        }

        val effortVsResult = when {
            effortRatio >= 1.3 && flowEffLabel in listOf("INITIATIVE_MOVE", "LIQUIDITY_VACUUM") ->
                "HIGH EFFORT / EXPANSIVE RESULT (Ratio: ${"%.2f".format(Locale.US, effortRatio)}x)"
            effortRatio >= 1.3 && flowEffLabel == "ABSORPTION" ->
                "HIGH EFFORT / ABSORPTION RESULT"
            else ->
                "NORMAL EFFORT / AUCTION"
        }

        val tfBuffer = session.getTfWindowSnapshots(timeframe)
        val dirEffHist = session.getDirEffHistory(timeframe)

        val effSlope = if (dirEffHist.size >= 4) {
            dirEffHist.last() - dirEffHist[dirEffHist.size - 4]
        } else {
            0.0
        }

        val volSlope = if (volHist.size >= 4) {
            (volHist.last() - volHist[volHist.size - 4]) / max(volHist.average(), 1.0)
        } else {
            0.0
        }

        val persistenceCount = tfBuffer.takeLast(6)
            .count { it.regimeStr == activeRegime }
            .coerceAtLeast(1)

        val momentumLabel = when {
            persistenceCount >= 6 && effSlope < -0.005 -> "EXHAUSTING ⚠"
            effSlope > 0.005 || (effSlope >= -0.005 && volSlope > 0.10) -> "STRENGTHENING ↑"
            effSlope < -0.005 && volSlope <= 0.0 -> "WEAKENING ↓"
            else -> "STABLE →"
        }

        val directionalEfficiencyBias = when {
            directionalEfficiency > 0.0 && netDelta >= 0.0 -> "BULLISH ALIGNED"
            directionalEfficiency > 0.0 && netDelta < 0.0 -> "BEARISH ALIGNED"
            directionalEfficiency < 0.0 -> "DIVERGENT / ABSORBED"
            else -> "NEUTRAL"
        }

        val isBull = activeRegime in bullRegimes
        val isBear = activeRegime in bearRegimes
        var trailingSideBars = 0
        if (isBull || isBear) {
            for (snap in tfBuffer.asReversed()) {
                val matchesSide = if (isBull) snap.regimeStr in bullRegimes else snap.regimeStr in bearRegimes
                if (matchesSide) {
                    trailingSideBars++
                } else {
                    break
                }
            }
        }
        val currentRegimeAgeBars = trailingSideBars.coerceAtLeast(1)
        val persistenceLabel = if (currentRegimeAgeBars >= 4) {
            "ESTABLISHED (${currentRegimeAgeBars}w)"
        } else {
            "INITIAL (${currentRegimeAgeBars}w)"
        }

        val last20 = tfBuffer.takeLast(20)
        var rawWeightSum = 0.0
        var absWeightSum = 0.0
        var neutralCount = 0
        for (snap in last20) {
            val w = when (snap.regimeStr) {
                "EXPANSIVE BUYING" -> 3.0
                "THIN-ASK DRIFT" -> 1.0
                "THIN-BID DROP" -> -1.0
                "EXPANSIVE SELLING" -> -3.0
                else -> 0.0
            }
            if (w == 0.0) {
                neutralCount++
            } else {
                rawWeightSum += w
                absWeightSum += abs(w)
            }
        }
        val activeCap = (absWeightSum + 0.5 * neutralCount).coerceAtLeast(1.0)
        val convictionBullPct = (((rawWeightSum / activeCap) + 1.0) / 2.0 * 100.0)
            .roundToInt()
            .coerceIn(0, 100)

        return Card7OrderFlowRegimeState(
            activeRegime = activeRegime,
            activeRegimeColorHex = activeRegimeColorHex,
            netDelta = netDelta,
            deltaPct = deltaPct,
            buySharePct = buySharePct,
            sellSharePct = sellSharePct,
            priceDeltaPct = priceDeltaPct,
            effortVsResult = effortVsResult,
            momentumLabel = momentumLabel,
            directionalEfficiencyBias = directionalEfficiencyBias,
            persistenceLabel = persistenceLabel,
            convictionBullPct = convictionBullPct,
            debugState = WyckoffDebugState(
                buyVol = buyVol,
                sellVol = sellVol,
                totalVol = totalVol,
                avg20Vol = avg20Vol,
                effortRatio = effortRatio,
                flowEfficiency = flowEfficiency,
                flowEffLabel = flowEffLabel,
                directionalEfficiency = directionalEfficiency,
                effSlope = effSlope,
                volSlope = volSlope,
                persistenceCount = persistenceCount,
                currentRegimeAgeBars = currentRegimeAgeBars
            )
        )
    }
}
