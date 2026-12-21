package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.KlineCandle
import java.util.Locale

object TelemetryDerivedMetrics {

    const val DEFAULT_MIN_ELAPSED_RATIO: Double = 0.15
    const val CLOSE_SETTLE_MARGIN_MS: Long = 2_000L
    private const val BASELINE_WINDOW_BARS: Int = 20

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
