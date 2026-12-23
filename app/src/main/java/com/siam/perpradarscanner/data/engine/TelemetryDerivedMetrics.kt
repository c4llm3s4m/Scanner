package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import java.util.Locale

object TelemetryDerivedMetrics {

    const val DEFAULT_MIN_ELAPSED_RATIO: Double = 0.15
    const val CLOSE_SETTLE_MARGIN_MS: Long = 2_000L
    const val STEP_5M_MS: Long = 300_000L
    const val STEP_5M_TOL_MS: Long = 1_000L
    const val ASOF_OI_TOLERANCE_5M_MS: Long = 600_000L
    private const val BASELINE_WINDOW_BARS: Int = 20

    fun boundedNetDeltaPct(buyVol: Double, sellVol: Double): Double {
        if (!buyVol.isFinite() || !sellVol.isFinite()) return 0.0
        val total = buyVol + sellVol
        if (!total.isFinite() || total <= 0.0) return 0.0
        val pct = ((buyVol - sellVol) / total) * 100.0
        return if (pct.isFinite()) pct.coerceIn(-100.0, 100.0) else 0.0
    }

    fun buySharePct(netDeltaPct: Double): Double {
        if (!netDeltaPct.isFinite()) return 50.0
        return ((100.0 + netDeltaPct.coerceIn(-100.0, 100.0)) / 2.0).coerceIn(0.0, 100.0)
    }

    fun sellSharePct(netDeltaPct: Double): Double {
        if (!netDeltaPct.isFinite()) return 50.0
        return ((100.0 - netDeltaPct.coerceIn(-100.0, 100.0)) / 2.0).coerceIn(0.0, 100.0)
    }

    fun closedDeltaPct(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        if (klines.isEmpty()) return null
        val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
        val latestClosed = klines.lastOrNull { it.closeTime <= cutoffMs } ?: return null
        return boundedNetDeltaPct(
            buyVol = latestClosed.takerBuyBaseVolume,
            sellVol = latestClosed.takerSellBaseVolume
        )
    }

    fun barElapsedRatio(
        openTimeMs: Long?,
        closeTimeMs: Long?,
        capturedAtMs: Long,
        fallbackTfDurationMs: Long?
    ): Double? {
        if (openTimeMs == null || openTimeMs < 0L) return null
        val derivedDurationMs = if (closeTimeMs != null && closeTimeMs >= openTimeMs) {
            closeTimeMs - openTimeMs + 1L
        } else {
            null
        }
        val barDurationMs = when {
            derivedDurationMs != null && derivedDurationMs > 0L -> derivedDurationMs
            fallbackTfDurationMs != null && fallbackTfDurationMs > 0L -> fallbackTfDurationMs
            else -> return null
        }
        if (capturedAtMs < openTimeMs) return null
        if (closeTimeMs != null && closeTimeMs >= openTimeMs && capturedAtMs >= closeTimeMs) return 1.0
        if (closeTimeMs == null && capturedAtMs - openTimeMs >= barDurationMs) return 1.0
        return ((capturedAtMs - openTimeMs).toDouble() / barDurationMs.toDouble()).coerceIn(0.0, 1.0)
    }

    fun effortPace(
        effortRatio: Double?,
        barElapsedRatio: Double?,
        minElapsedRatio: Double = DEFAULT_MIN_ELAPSED_RATIO
    ): Double? {
        if (effortRatio == null || !effortRatio.isFinite()) return null
        if (!minElapsedRatio.isFinite()) return null
        if (barElapsedRatio == null || !barElapsedRatio.isFinite() || barElapsedRatio < minElapsedRatio || barElapsedRatio <= 0.0) {
            return null
        }
        val pace = effortRatio / barElapsedRatio
        return if (pace.isFinite()) pace else null
    }

    fun closedEffortRatio(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = 0L
    ): Double? {
        if (klines.isEmpty()) return null
        val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
        val closed = klines.filter { it.closeTime <= cutoffMs }
        if (closed.size < 2) return null

        val latestClosed = closed.last()
        val preceding = closed.dropLast(1).takeLast(BASELINE_WINDOW_BARS)
        if (preceding.isEmpty()) return null

        val totalVol = latestClosed.takerBuyBaseVolume + latestClosed.takerSellBaseVolume
        if (!totalVol.isFinite()) return null

        var sumVol = 0.0
        for (bar in preceding) {
            if (!bar.volume.isFinite()) return null
            sumVol += bar.volume
        }
        val avgVol = sumVol / preceding.size.toDouble()
        if (!avgVol.isFinite() || avgVol <= 0.0) return null

        val ratio = totalVol / avgVol
        return if (ratio.isFinite()) ratio else null
    }

    fun maxClosedEffortRatio20(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        if (klines.isEmpty()) return null
        val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
        val closed = klines.filter { it.closeTime <= cutoffMs }
        if (closed.size < 2) return null

        val startIdx = (closed.size - BASELINE_WINDOW_BARS).coerceAtLeast(1)
        var maxRatio: Double? = null
        for (idx in startIdx until closed.size) {
            val bar = closed[idx]
            val totalVol = bar.takerBuyBaseVolume + bar.takerSellBaseVolume
            if (!totalVol.isFinite()) continue

            val baselineStart = (idx - BASELINE_WINDOW_BARS).coerceAtLeast(0)
            val precedingCount = idx - baselineStart
            if (precedingCount <= 0) continue

            var sumVol = 0.0
            var allFinite = true
            for (j in baselineStart until idx) {
                val vol = closed[j].volume
                if (!vol.isFinite()) {
                    allFinite = false
                    break
                }
                sumVol += vol
            }
            if (!allFinite) continue

            val avgVol = sumVol / precedingCount.toDouble()
            if (!avgVol.isFinite() || avgVol <= 0.0) continue

            val ratio = totalVol / avgVol
            if (ratio.isFinite()) {
                maxRatio = if (maxRatio == null) ratio else maxOf(maxRatio, ratio)
            }
        }
        return maxRatio
    }

    fun srRangePos50(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? = srRangePos(
        klines = klines,
        windowBars = 50,
        capturedAtMs = capturedAtMs,
        closeSettleMarginMs = closeSettleMarginMs
    )

    fun srRangePos20(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? = srRangePos(
        klines = klines,
        windowBars = 20,
        capturedAtMs = capturedAtMs,
        closeSettleMarginMs = closeSettleMarginMs
    )

    fun srRangePos(
        klines: List<KlineCandle>,
        windowBars: Int,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        if (windowBars <= 0 || klines.isEmpty()) return null
        val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
        val closed = klines.filter { it.closeTime <= cutoffMs }
        if (closed.size < windowBars) return null

        val window = closed.takeLast(windowBars)
        val close = window.last().close
        if (!close.isFinite()) return null

        var minLow = Double.POSITIVE_INFINITY
        var maxHigh = Double.NEGATIVE_INFINITY
        for (bar in window) {
            if (!bar.low.isFinite() || !bar.high.isFinite()) return null
            if (bar.low < minLow) minLow = bar.low
            if (bar.high > maxHigh) maxHigh = bar.high
        }
        if (!minLow.isFinite() || !maxHigh.isFinite() || maxHigh <= minLow) return null

        val rangePos = (close - minLow) / (maxHigh - minLow)
        return if (rangePos.isFinite()) rangePos else null
    }

    fun srDistToLow20Pct(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? = srDistToLowPct(
        klines = klines,
        windowBars = 20,
        capturedAtMs = capturedAtMs,
        closeSettleMarginMs = closeSettleMarginMs
    )

    fun srDistToLowPct(
        klines: List<KlineCandle>,
        windowBars: Int,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        if (windowBars <= 0 || klines.isEmpty()) return null
        val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
        val closed = klines.filter { it.closeTime <= cutoffMs }
        if (closed.size < windowBars) return null

        val window = closed.takeLast(windowBars)
        val close = window.last().close
        if (!close.isFinite()) return null

        var minLow = Double.POSITIVE_INFINITY
        for (bar in window) {
            if (!bar.low.isFinite()) return null
            if (bar.low < minLow) minLow = bar.low
        }
        if (!minLow.isFinite() || minLow <= 0.0) return null

        val distPct = ((close - minLow) / minLow) * 100.0
        return if (distPct.isFinite()) distPct else null
    }

    /**
     * Strictly causal contiguous closed-5m geometry features (`closeTime <= capturedAtMs - settleMargin`,
     * `abs(dt - 300_000L) <= 1_000L` across the required lookback window).
     */
    fun closed5mSrRangePos50(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        val window = trailingContiguousClosed5m(klines, capturedAtMs, requiredBars = 50, closeSettleMarginMs = closeSettleMarginMs)
            ?: return null
        val close = window.last().close
        if (!close.isFinite()) return null

        var minLow = Double.POSITIVE_INFINITY
        var maxHigh = Double.NEGATIVE_INFINITY
        for (bar in window) {
            if (bar.low < minLow) minLow = bar.low
            if (bar.high > maxHigh) maxHigh = bar.high
        }
        val denom = maxHigh - minLow
        if (!minLow.isFinite() || !maxHigh.isFinite() || !denom.isFinite() || denom <= 0.0) return null

        val value = (close - minLow) / denom
        return if (value.isFinite()) value else null
    }

    fun closed5mSrDistToLow20Pct(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        val window = trailingContiguousClosed5m(klines, capturedAtMs, requiredBars = 20, closeSettleMarginMs = closeSettleMarginMs)
            ?: return null
        val close = window.last().close
        if (!close.isFinite() || close <= 0.0) return null

        var minLow = Double.POSITIVE_INFINITY
        for (bar in window) {
            if (bar.low < minLow) minLow = bar.low
        }
        if (!minLow.isFinite()) return null

        val value = ((close - minLow) / close) * 100.0
        return if (value.isFinite()) value else null
    }

    fun closed5mRangeWidth20Pct(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        val window = trailingContiguousClosed5m(klines, capturedAtMs, requiredBars = 20, closeSettleMarginMs = closeSettleMarginMs)
            ?: return null
        val close = window.last().close
        if (!close.isFinite() || close <= 0.0) return null

        var minLow = Double.POSITIVE_INFINITY
        var maxHigh = Double.NEGATIVE_INFINITY
        for (bar in window) {
            if (bar.low < minLow) minLow = bar.low
            if (bar.high > maxHigh) maxHigh = bar.high
        }
        val width = maxHigh - minLow
        if (!minLow.isFinite() || !maxHigh.isFinite() || !width.isFinite()) return null

        val value = (width / close) * 100.0
        return if (value.isFinite()) value else null
    }

    fun closed5mRet1Pct(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        val window = trailingContiguousClosed5m(klines, capturedAtMs, requiredBars = 2, closeSettleMarginMs = closeSettleMarginMs)
            ?: return null
        val prevClose = window[0].close
        val curClose = window[1].close
        if (!prevClose.isFinite() || !curClose.isFinite() || prevClose <= 0.0) return null

        val value = ((curClose / prevClose) - 1.0) * 100.0
        return if (value.isFinite()) value else null
    }

    /**
     * Strictly causal contiguous closed-5m OI deltas aligned backward-asof to each closed bar's
     * `closeTime` (`timestamp <= bar.closeTime`, ignoring future OI timestamps and `<= 0` / non-finite values).
     */
    fun closed5mOiDeltaPct(
        klines: List<KlineCandle>,
        oiHist: List<OpenInterestHistResponse>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS,
        maxAgeMs: Long = ASOF_OI_TOLERANCE_5M_MS
    ): Double? {
        val window = trailingContiguousClosed5m(klines, capturedAtMs, requiredBars = 2, closeSettleMarginMs = closeSettleMarginMs)
            ?: return null
        val sortedOi = prepareValidOiSeries(oiHist)
        if (sortedOi.isEmpty()) return null
        val oiCur = asofBackwardOi(sortedOi, window[1].closeTime, maxAgeMs) ?: return null
        val oiPrev1 = asofBackwardOi(sortedOi, window[0].closeTime, maxAgeMs) ?: return null
        if (oiPrev1 <= 0.0) return null
        val value = ((oiCur / oiPrev1) - 1.0) * 100.0
        return if (value.isFinite()) value else null
    }

    fun closed5mOiDelta20Pct(
        klines: List<KlineCandle>,
        oiHist: List<OpenInterestHistResponse>,
        capturedAtMs: Long,
        closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS,
        maxAgeMs: Long = ASOF_OI_TOLERANCE_5M_MS
    ): Double? {
        val window = trailingContiguousClosed5m(klines, capturedAtMs, requiredBars = 21, closeSettleMarginMs = closeSettleMarginMs)
            ?: return null
        val sortedOi = prepareValidOiSeries(oiHist)
        if (sortedOi.isEmpty()) return null
        val oiCur = asofBackwardOi(sortedOi, window[20].closeTime, maxAgeMs) ?: return null
        val oiPrev20 = asofBackwardOi(sortedOi, window[0].closeTime, maxAgeMs) ?: return null
        if (oiPrev20 <= 0.0) return null
        val value = ((oiCur / oiPrev20) - 1.0) * 100.0
        return if (value.isFinite()) value else null
    }

    private data class TimedOi(val timestampMs: Long, val sumOpenInterest: Double?)

    private fun prepareValidOiSeries(raw: List<OpenInterestHistResponse>): List<TimedOi> {
        if (raw.isEmpty()) return emptyList()
        val dedup = LinkedHashMap<Long, Double?>()
        for (item in raw) {
            if (item.timestamp <= 0L) continue
            val oi = item.sumOpenInterest.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            dedup[item.timestamp] = oi
        }
        if (dedup.isEmpty()) return emptyList()
        return dedup.entries
            .map { TimedOi(it.key, it.value) }
            .sortedBy { it.timestampMs }
    }

    private fun asofBackwardOi(
        sorted: List<TimedOi>,
        targetCloseTimeMs: Long,
        maxAgeMs: Long
    ): Double? {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].timestampMs <= targetCloseTimeMs) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        val idx = lo - 1
        if (idx < 0) return null
        val candidate = sorted[idx]
        if (maxAgeMs >= 0L && (targetCloseTimeMs - candidate.timestampMs) > maxAgeMs) return null
        return candidate.sumOpenInterest
    }

    private fun trailingContiguousClosed5m(
        klines: List<KlineCandle>,
        capturedAtMs: Long,
        requiredBars: Int,
        closeSettleMarginMs: Long
    ): List<KlineCandle>? {
        if (requiredBars <= 0 || klines.isEmpty()) return null
        val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
        if (cutoffMs <= 0L) return null

        val deduped = LinkedHashMap<Long, KlineCandle>()
        for (k in klines) {
            if (k.closeTime in 1L..cutoffMs) {
                deduped[k.closeTime] = k
            }
        }
        if (deduped.size < requiredBars) return null

        val closed = deduped.values.sortedBy { it.closeTime }
        val startIdx = closed.size - requiredBars
        val window = closed.subList(startIdx, closed.size)
        for (i in window.indices) {
            val bar = window[i]
            if (!bar.high.isFinite() || !bar.low.isFinite() || !bar.close.isFinite() || bar.close <= 0.0) {
                return null
            }
            if (i > 0) {
                val dt = bar.closeTime - window[i - 1].closeTime
                if (kotlin.math.abs(dt - STEP_5M_MS) > STEP_5M_TOL_MS) {
                    return null
                }
            }
        }
        return window
    }
}

class OiDeltaStreakTracker {
    private val streaks = HashMap<String, Int>()

    @Synchronized
    fun updateAndGet(symbol: String, timeframe: String, oiDeltaPct: Double?): Int {
        val key = keyFor(symbol, timeframe)
        if (oiDeltaPct == null || !oiDeltaPct.isFinite() || oiDeltaPct == 0.0) {
            streaks[key] = 0
            return 0
        }
        val prev = streaks[key] ?: 0
        val next = if (oiDeltaPct > 0.0) {
            if (prev > 0) prev + 1 else 1
        } else {
            if (prev < 0) prev - 1 else -1
        }
        streaks[key] = next
        return next
    }

    @Synchronized
    fun get(symbol: String, timeframe: String): Int = streaks[keyFor(symbol, timeframe)] ?: 0

    @Synchronized
    fun clear() {
        streaks.clear()
    }

    private fun keyFor(symbol: String, timeframe: String): String =
        "${symbol.trim().uppercase(Locale.US)}|${timeframe.trim().lowercase(Locale.US)}"
}
