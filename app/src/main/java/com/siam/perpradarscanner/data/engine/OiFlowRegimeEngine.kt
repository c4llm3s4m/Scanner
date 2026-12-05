package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.ExitClassificationState
import com.siam.perpradarscanner.data.model.FlowSnapshot
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.Timeframe
import kotlin.math.abs
import kotlin.math.max

object OiFlowRegimeEngine {

    fun seedAndAppendLiveSnapshot(
        session: SymbolSession,
        liveOi: Double?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val oiHist = session.openInterestHist
        val klines = session.klines

        if (!session.hasValidOpenInterestSnapshots() && oiHist.isNotEmpty() && klines.isNotEmpty()) {
            val sortedOi = oiHist.sortedBy { it.timestamp }
            var runningCvd = 0.0
            for (oi in sortedOi) {
                val matchK = klines.minByOrNull { abs(it.closeTime - oi.timestamp) } ?: continue
                runningCvd += matchK.volumeDelta
                session.appendFlowSnapshot(
                    FlowSnapshot(
                        timestampMs = oi.timestamp,
                        price = matchK.close,
                        openInterest = oi.oiContractsDouble,
                        cumulativeVolumeDelta = runningCvd
                    )
                )
            }
            session.markCvdBaselineFromLatestKline()
        }

        if (liveOi != null && liveOi > 0.0 && session.livePrice > 0.0) {
            val nextCvd = session.computeNextLiveCvd()
            session.appendFlowSnapshot(
                FlowSnapshot(
                    timestampMs = nowMs,
                    price = session.livePrice,
                    openInterest = liveOi,
                    cumulativeVolumeDelta = nextCvd
                )
            )
        }
    }

    fun getTimeframeDurationMs(timeframe: String): Long =
        Timeframe.durationMsFor(timeframe)

    fun evaluate(
        session: SymbolSession,
        timeframe: String,
        smpeState: Card3SmpeState,
        ofState: Card7OrderFlowRegimeState,
        nowMs: Long = System.currentTimeMillis()
    ): Card6OiFlowRegimeState {
        // Fallback auto-seed if caller didn't pre-seed
        if (!session.hasValidOpenInterestSnapshots() &&
            session.openInterestHist.isNotEmpty() &&
            session.klines.isNotEmpty()
        ) {
            seedAndAppendLiveSnapshot(session, liveOi = null, nowMs = nowMs)
        }

        val validSnapshots = session.getSnapshots().filter { it.openInterest > 0.0 && it.price > 0.0 }
        if (validSnapshots.isEmpty()) {
            return Card6OiFlowRegimeState()
        }

        val windowMs = getTimeframeDurationMs(timeframe)
        val currentSnap = validSnapshots.last()
        val targetTs = nowMs - windowMs
        val anchorSnap = validSnapshots.findLast { it.timestampMs <= targetTs } ?: validSnapshots.first()
        val anchorAgeMs = nowMs - anchorSnap.timestampMs

        val priceDelta = currentSnap.price - anchorSnap.price
        val priceDeltaPct = if (anchorSnap.price > 0.0) (priceDelta / anchorSnap.price) * 100.0 else 0.0
        val oiDelta = currentSnap.openInterest - anchorSnap.openInterest
        val oiDeltaPct = if (anchorSnap.openInterest > 0.0) (oiDelta / anchorSnap.openInterest) * 100.0 else 0.0
        val cvdDelta = currentSnap.cumulativeVolumeDelta - anchorSnap.cumulativeVolumeDelta

        val hasSufficientWindow = anchorAgeMs >= (windowMs / 2)
        val isAnchorFresh = anchorAgeMs <= (windowMs * 2.5).toLong()
        val passesFilter = hasSufficientWindow && isAnchorFresh &&
            abs(priceDeltaPct) >= 0.15 && abs(oiDeltaPct) >= 0.25

        val (activeRegime, activeRegimeColorHex) = when {
            !passesFilter -> "NEUTRAL" to 0xFF9CA3AF
            oiDelta > 0.0 && priceDelta > 0.0 -> "NEW LONGS" to 0xFF10B981
            oiDelta > 0.0 && priceDelta < 0.0 -> "NEW SHORTS" to 0xFFEF4444
            oiDelta < 0.0 && priceDelta > 0.0 -> "SHORT EXIT" to 0xFF38BDF8
            oiDelta < 0.0 && priceDelta < 0.0 -> "LONG EXIT" to 0xFFF59E0B
            else -> "NEUTRAL" to 0xFF9CA3AF
        }

        val strengthLevel = when {
            !passesFilter -> "LOW"
            abs(oiDeltaPct) >= 1.0 -> "HIGH"
            else -> "MEDIUM"
        }

        val cvdConfirmation = when {
            (activeRegime == "NEW LONGS" && cvdDelta > 0.0) ||
                (activeRegime == "NEW SHORTS" && cvdDelta < 0.0) -> "CVD CONFIRMED"
            (activeRegime == "NEW LONGS" && cvdDelta < 0.0) ||
                (activeRegime == "NEW SHORTS" && cvdDelta > 0.0) -> "DIVERGENCE"
            else -> "NEUTRAL"
        }

        // 20-Bar OI Trajectory
        val oiHist = session.openInterestHist
        val anchor20 = if (oiHist.size >= 20) oiHist[oiHist.size - 20] else oiHist.firstOrNull()
        val latestOi = oiHist.lastOrNull()
        val oiDelta20Pct = if (anchor20 != null && latestOi != null && anchor20.oiContractsDouble > 0.0) {
            ((latestOi.oiContractsDouble - anchor20.oiContractsDouble) / anchor20.oiContractsDouble) * 100.0
        } else {
            0.0
        }

        val klines = session.klines
        val anchor20Candle = if (klines.size >= 20) klines[klines.size - 20] else klines.firstOrNull()
        val latestCandle = klines.lastOrNull()
        val priceDelta20Pct = if (anchor20Candle != null && latestCandle != null && anchor20Candle.open > 0.0) {
            ((latestCandle.close - anchor20Candle.open) / anchor20Candle.open) * 100.0
        } else {
            0.0
        }

        val (oiRegime20, oiRegime20ColorHex) = when {
            priceDelta20Pct > 0.0 && oiDelta20Pct < -0.25 -> "SHORT COVERING RALLY" to 0xFFEAB308
            priceDelta20Pct > 0.0 && oiDelta20Pct > 0.25 -> "NEW LONG EXPANSION" to 0xFF10B981
            priceDelta20Pct < 0.0 && oiDelta20Pct > 0.25 -> "NEW SHORT EXPANSION" to 0xFFEF4444
            priceDelta20Pct < 0.0 && oiDelta20Pct < -0.25 -> "LONG LIQUIDATION CASCADE" to 0xFFF97316
            else -> "BALANCED OI TRAJECTORY" to 0xFF9CA3AF
        }

        // Leverage Environment (0..100)
        val oiValues = oiHist.takeLast(50).map { it.oiContractsDouble }
        val min50 = oiValues.minOrNull() ?: 0.0
        val max50 = oiValues.maxOrNull() ?: 0.0
        val currentOi = currentSnap.openInterest
        val oiPercentile50 = if (max50 > min50) {
            (((currentOi - min50) / (max50 - min50)) * 100.0).coerceIn(0.0, 100.0)
        } else {
            50.0
        }

        val prem = session.premiumIndex
        val fundingRatePct = (prem?.fundingRateDouble ?: 0.0) * 100.0
        val absFunding = abs(fundingRatePct)
        val fundingPts = when {
            absFunding >= 0.20 -> 45
            absFunding >= 0.10 -> 35
            absFunding >= 0.03 -> 25
            absFunding > 0.01 -> 12
            else -> 0
        }

        val oiPts = when {
            oiPercentile50 >= 90.0 -> 35
            oiPercentile50 >= 75.0 -> 25
            oiPercentile50 >= 50.0 -> 15
            else -> 5
        }

        val mark = prem?.markPriceDouble ?: 0.0
        val index = prem?.indexPriceDouble ?: 0.0
        val markIndexBasisPct = if (index > 0.0) ((mark - index) / index) * 100.0 else 0.0
        val absBasis = abs(markIndexBasisPct)
        val basisPts = when {
            absBasis >= 0.30 -> 20
            absBasis >= 0.15 -> 12
            absBasis >= 0.05 -> 6
            else -> 0
        }

        val leverageScore = (fundingPts + oiPts + basisPts).coerceIn(0, 100)
        val leverageEnvironment = when {
            leverageScore < 20 -> "LOW"
            leverageScore < 40 -> "NORMAL"
            leverageScore < 60 -> "ELEVATED"
            leverageScore < 80 -> "CROWDED"
            else -> "MANIA"
        }

        // Layer 2 Violence-Scored Exit Classification (runs ONLY when activeRegime in ["LONG EXIT", "SHORT EXIT"])
        val exitClassification = if (activeRegime == "LONG EXIT" || activeRegime == "SHORT EXIT") {
            val tfMult = maxOf(OrderFlowWyckoffEngine.getThresholds(timeframe).scaleFactor / 2.2, 0.75)
            val absP = abs(priceDeltaPct) / tfMult
            val absOi = abs(oiDeltaPct) / tfMult

            val lastCandleVol = latestCandle?.volume ?: 0.0
            val avg20Vol = ofState.debugState.avg20Vol.takeIf { it > 0.0 } ?: max(lastCandleVol, 1.0)
            val effortRatio = if (avg20Vol > 0.0) lastCandleVol / avg20Vol else 1.0
            val deltaPct = if (latestCandle != null && latestCandle.volume > 0.0) {
                (latestCandle.volumeDelta / latestCandle.volume) * 100.0
            } else {
                0.0
            }

            val priceSeverity = when {
                absP >= 4.5 -> 25
                absP >= 2.0 -> 18
                absP >= 0.8 -> 10
                else -> 3
            }

            val oiSeverity = when {
                absOi >= 5.0 -> 25
                absOi >= 2.5 -> 18
                absOi >= 1.2 -> 10
                else -> 4
            }

            val effortSeverity = when {
                effortRatio >= 3.0 -> 25
                effortRatio >= 1.8 -> 18
                effortRatio >= 1.3 -> 10
                else -> 0
            }

            val deltaSeverity = if (activeRegime == "LONG EXIT") {
                when {
                    deltaPct <= -14.0 -> 15
                    abs(deltaPct) >= 7.0 -> 8
                    else -> 0
                }
            } else {
                when {
                    deltaPct >= 14.0 -> 15
                    abs(deltaPct) >= 7.0 -> 8
                    else -> 0
                }
            }

            val leverageBonus = when (leverageEnvironment) {
                "MANIA" -> 15
                "CROWDED" -> 10
                "ELEVATED" -> 5
                else -> 0
            }

            val smpeMitigation = if (activeRegime == "LONG EXIT") {
                val d = smpeState.longCapitalDeltaPct
                when {
                    d > 0.05 -> -10
                    d >= -0.05 -> -5
                    d <= -0.25 -> 10
                    else -> 0
                }
            } else {
                val d = smpeState.shortCapitalDeltaPct
                when {
                    d > 0.05 -> -10
                    d >= -0.05 -> -5
                    d <= -0.25 -> 10
                    else -> 0
                }
            }

            val violenceScore = (priceSeverity + oiSeverity + effortSeverity + deltaSeverity + leverageBonus + smpeMitigation)
                .coerceIn(0, 100)

            val classification = when {
                absP >= 4.5 && absOi >= 5.0 && effortRatio >= 3.0 &&
                    leverageEnvironment in listOf("CROWDED", "MANIA") && violenceScore >= 80 ->
                    "CAPITULATION"
                violenceScore >= 55 && effortRatio >= 1.5 ->
                    if (activeRegime == "LONG EXIT") "LIQUIDATION CASCADE" else "SHORT SQUEEZE"
                violenceScore >= 30 ->
                    "DELEVERAGING"
                else ->
                    "PROFIT TAKING"
            }

            val confidencePct = when (classification) {
                "CAPITULATION" -> (80 + ((violenceScore - 80) * 0.8)).toInt().coerceIn(80, 98)
                "LIQUIDATION CASCADE", "SHORT SQUEEZE" -> (62 + ((violenceScore - 55) * 0.75)).toInt().coerceIn(60, 95)
                "DELEVERAGING" -> (86 - (abs(violenceScore - 42) * 1.8)).toInt().coerceIn(55, 90)
                else -> (92 - (violenceScore * 1.1)).toInt().coerceIn(58, 95)
            }

            ExitClassificationState(
                isApplicable = true,
                classification = classification,
                confidencePct = confidencePct,
                violenceScore = violenceScore,
                priceSeverity = priceSeverity,
                oiSeverity = oiSeverity,
                effortSeverity = effortSeverity,
                deltaSeverity = deltaSeverity,
                leverageBonus = leverageBonus,
                smpeMitigation = smpeMitigation
            )
        } else {
            ExitClassificationState(isApplicable = false)
        }

        return Card6OiFlowRegimeState(
            activeRegime = activeRegime,
            activeRegimeColorHex = activeRegimeColorHex,
            strengthLevel = strengthLevel,
            priceDelta = priceDelta,
            priceDeltaPct = priceDeltaPct,
            oiDelta = oiDelta,
            oiDeltaPercent = oiDeltaPct,
            cvdDelta = cvdDelta,
            cvdConfirmation = cvdConfirmation,
            passesFilter = passesFilter,
            anchorAgeMs = anchorAgeMs,
            oiDelta20Pct = oiDelta20Pct,
            priceDelta20Pct = priceDelta20Pct,
            oiRegime20 = oiRegime20,
            oiRegime20ColorHex = oiRegime20ColorHex,
            oiPercentile50 = oiPercentile50,
            fundingRatePct = fundingRatePct,
            markIndexBasisPct = markIndexBasisPct,
            leverageScore = leverageScore,
            leverageEnvironment = leverageEnvironment,
            exitClassification = exitClassification
        )
    }
}
