package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.SmartMoneySnapshot
import com.siam.perpradarscanner.data.model.SymbolSession
import kotlin.math.abs

object SmpeEngine {

    fun evaluate(session: SymbolSession, nowMs: Long = System.currentTimeMillis()): Card3SmpeState {
        val topPosList = session.topTraderPosition
        val topPos = topPosList.lastOrNull() ?: return Card3SmpeState()

        val oiHist = session.openInterestHist
        val latestOI = oiHist.lastOrNull()
        val currentPrice = session.livePrice.takeIf { it > 0.0 }
            ?: session.klines.lastOrNull()?.close
            ?: 0.0

        val longAccountPct = topPos.effectiveLong
        val shortAccountPct = topPos.effectiveShort

        val totalNotionalOI = if ((latestOI?.oiNotionalDouble ?: 0.0) > 0.0) {
            latestOI!!.oiNotionalDouble
        } else {
            (latestOI?.oiContractsDouble ?: 0.0) * currentPrice
        }

        val longCapital = totalNotionalOI * longAccountPct
        val shortCapital = totalNotionalOI * shortAccountPct
        val capitalRatio = if (shortCapital > 0.0) longCapital / shortCapital else 0.0
        val netInventory = longCapital - shortCapital

        // Seed smartMoneySnapshotBuffer from topPosList if empty
        if (session.getSmartMoneySnapshots().isEmpty() && topPosList.isNotEmpty()) {
            val sortedTop = topPosList.sortedBy { it.timestamp }
            for (tp in sortedTop) {
                val nearestOi = if (oiHist.isNotEmpty()) {
                    oiHist.minByOrNull { abs(it.timestamp - tp.timestamp) }
                } else {
                    null
                }
                val snapNotional = if ((nearestOi?.oiNotionalDouble ?: 0.0) > 0.0) {
                    nearestOi!!.oiNotionalDouble
                } else {
                    (nearestOi?.oiContractsDouble ?: 0.0) * currentPrice
                }
                session.appendSmartMoneySnapshot(
                    SmartMoneySnapshot(
                        timestampMs = tp.timestamp,
                        longPositionPct = tp.effectiveLong,
                        shortPositionPct = tp.effectiveShort,
                        price = currentPrice,
                        totalNotionalOI = snapNotional
                    )
                )
            }
        }

        val snapshots = session.getSmartMoneySnapshots()
        val baseline = snapshots.lastOrNull { snap ->
            snap.longPositionPct != longAccountPct || snap.shortPositionPct != shortAccountPct
        } ?: snapshots.firstOrNull() ?: SmartMoneySnapshot(
            timestampMs = nowMs,
            longPositionPct = longAccountPct,
            shortPositionPct = shortAccountPct,
            price = currentPrice,
            totalNotionalOI = totalNotionalOI
        )

        val baselineLongCapital = baseline.totalNotionalOI * baseline.longPositionPct
        val baselineShortCapital = baseline.totalNotionalOI * baseline.shortPositionPct

        val longCapitalDeltaPct = if (baselineLongCapital > 0.0) {
            ((longCapital - baselineLongCapital) / baselineLongCapital) * 100.0
        } else {
            0.0
        }
        val shortCapitalDeltaPct = if (baselineShortCapital > 0.0) {
            ((shortCapital - baselineShortCapital) / baselineShortCapital) * 100.0
        } else {
            0.0
        }

        val inventoryMomentum = longCapitalDeltaPct - shortCapitalDeltaPct
        val positioningSpread = (longAccountPct * 100.0) - (shortAccountPct * 100.0)
        val smpePriceDeltaPct = if (baseline.price > 0.0) {
            ((currentPrice - baseline.price) / baseline.price) * 100.0
        } else {
            0.0
        }

        val (dominanceLabel, dominanceColorHex) = when {
            capitalRatio < 0.70 -> "BEAR DOMINANCE" to 0xFFEF4444
            capitalRatio <= 1.30 -> "BALANCED" to 0xFF9CA3AF
            capitalRatio <= 3.00 -> "BULL DOMINANCE" to 0xFF10B981
            capitalRatio <= 5.00 -> "STRONG BULL DOMINANCE" to 0xFF00C853
            capitalRatio <= 10.00 -> "SPONSORED RALLY" to 0xFF22C55E
            else -> "EXTREME SPONSORSHIP" to 0xFF00E676
        }

        val (regimeLabel, regimeColorHex) = when {
            longCapitalDeltaPct >= 0.20 && shortCapitalDeltaPct <= -0.10 && smpePriceDeltaPct > 0.10 ->
                "SPONSORED_RALLY" to 0xFF10B981
            longCapitalDeltaPct >= 0.20 && smpePriceDeltaPct in -0.25..0.75 ->
                "ACCUMULATION" to 0xFF3B82F6
            longCapitalDeltaPct <= -0.60 && (shortCapitalDeltaPct >= 0.20 || smpePriceDeltaPct < -0.20) ->
                "ABANDONMENT" to 0xFFEF4444
            longCapitalDeltaPct <= -0.20 && smpePriceDeltaPct in -0.25..0.50 ->
                "DISTRIBUTION" to 0xFFF97316
            else ->
                "NEUTRAL" to 0xFF9CA3AF
        }

        // Append current snapshot after computing if empty or changed (or >= 60s elapsed)
        session.appendSmartMoneySnapshot(
            SmartMoneySnapshot(
                timestampMs = nowMs,
                longPositionPct = longAccountPct,
                shortPositionPct = shortAccountPct,
                price = currentPrice,
                totalNotionalOI = totalNotionalOI
            )
        )

        return Card3SmpeState(
            longAccountPct = longAccountPct,
            shortAccountPct = shortAccountPct,
            totalNotionalOI = totalNotionalOI,
            longCapital = longCapital,
            shortCapital = shortCapital,
            capitalRatio = capitalRatio,
            netInventory = netInventory,
            longCapitalDeltaPct = longCapitalDeltaPct,
            shortCapitalDeltaPct = shortCapitalDeltaPct,
            inventoryMomentum = inventoryMomentum,
            positioningSpread = positioningSpread,
            smpePriceDeltaPct = smpePriceDeltaPct,
            dominanceLabel = dominanceLabel,
            dominanceColorHex = dominanceColorHex,
            regimeLabel = regimeLabel,
            regimeColorHex = regimeColorHex
        )
    }
}
