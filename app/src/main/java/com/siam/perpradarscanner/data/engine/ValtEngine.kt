package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import java.util.Locale
import kotlin.math.abs

data class ValtTimeframeSpec(
    val minTargetVolPct: Double,
    val highIntensityPct: Double
)

object ValtEngine {

    const val VALT_PERIOD = 20
    const val DEFAULT_TARGET_VOL_PCT = 1.5
    const val MIN_TARGET_VOL_PCT = 0.25
    const val MAX_TARGET_VOL_PCT = 100.0

    fun defaultSpecForTimeframe(timeframe: String): ValtTimeframeSpec =
        when (timeframe.trim().lowercase(Locale.US)) {
            "1m" -> ValtTimeframeSpec(minTargetVolPct = 1.0, highIntensityPct = 1.5)
            "5m" -> ValtTimeframeSpec(minTargetVolPct = 1.5, highIntensityPct = 4.0)
            "15m" -> ValtTimeframeSpec(minTargetVolPct = 4.0, highIntensityPct = 7.5)
            "30m" -> ValtTimeframeSpec(minTargetVolPct = 6.0, highIntensityPct = 10.5)
            "1h" -> ValtTimeframeSpec(minTargetVolPct = 8.5, highIntensityPct = 14.0)
            "4h" -> ValtTimeframeSpec(minTargetVolPct = 15.0, highIntensityPct = 25.0)
            "1d" -> ValtTimeframeSpec(minTargetVolPct = 30.0, highIntensityPct = 50.0)
            else -> ValtTimeframeSpec(minTargetVolPct = 1.5, highIntensityPct = 4.0)
        }

    fun quickPresetsForTimeframe(timeframe: String): List<Double> =
        when (timeframe.trim().lowercase(Locale.US)) {
            "1m" -> listOf(0.75, 1.0, 1.5, 2.0)
            "5m" -> listOf(1.0, 1.5, 2.5, 4.0)
            "15m" -> listOf(3.0, 4.0, 5.5, 7.5)
            "30m" -> listOf(4.5, 6.0, 8.0, 10.5)
            "1h" -> listOf(6.0, 8.5, 11.0, 14.0)
            "4h" -> listOf(10.0, 15.0, 20.0, 25.0)
            "1d" -> listOf(20.0, 30.0, 40.0, 50.0)
            else -> listOf(1.0, 1.5, 2.5, 4.0)
        }

    fun rawMovePct(
        candle: KlineCandle,
        mode: ValtMoveMode = ValtMoveMode.BODY_ONLY
    ): Double {
        if (candle.close <= 0.0) return 0.0
        return when (mode) {
            ValtMoveMode.BODY_ONLY -> (abs(candle.close - candle.open) / candle.close) * 100.0
            ValtMoveMode.FULL_CANDLE -> ((candle.high - candle.low) / candle.close) * 100.0
        }.coerceAtLeast(0.0)
    }

    fun evaluate(
        session: SymbolSession,
        timeframe: String = "5m",
        targetVolPct: Double = defaultSpecForTimeframe(timeframe).minTargetVolPct,
        moveMode: ValtMoveMode = ValtMoveMode.BODY_ONLY
    ): ValtVolatilityState = evaluateKlines(
        klines = session.klines,
        timeframe = timeframe,
        targetVolPct = targetVolPct,
        moveMode = moveMode
    )

    fun evaluateKlines(
        klines: List<KlineCandle>,
        timeframe: String = "5m",
        targetVolPct: Double = defaultSpecForTimeframe(timeframe).minTargetVolPct,
        moveMode: ValtMoveMode = ValtMoveMode.BODY_ONLY
    ): ValtVolatilityState {
        val spec = defaultSpecForTimeframe(timeframe)
        val safeTarget = targetVolPct.coerceIn(MIN_TARGET_VOL_PCT, MAX_TARGET_VOL_PCT)
        if (klines.isEmpty()) {
            return ValtVolatilityState(
                moveMode = moveMode,
                valtPeriod = VALT_PERIOD,
                targetVolPct = safeTarget,
                highIntensityPct = spec.highIntensityPct,
                rawIntensityYardstick = 0.0,
                volScaleFactor = 0.0,
                latestRawMovePct = 0.0,
                intensityRatio = 0.0,
                isDeadMarket = true,
                isHighIntensity = false
            )
        }

        val closedKlines = if (klines.size < VALT_PERIOD) klines else klines.dropLast(1)
        val rollingWindow = closedKlines.takeLast(VALT_PERIOD)
        val rawIntensityYardstick = if (rollingWindow.isEmpty()) {
            0.0
        } else {
            rollingWindow.map { rawMovePct(it, moveMode) }.average()
        }

        val volScaleFactor = (rawIntensityYardstick / safeTarget).coerceIn(0.0, 1.0)
        val latestRawMovePct = rawMovePct(klines.last(), moveMode)
        val intensityRatio = if (rawIntensityYardstick > 0.0) {
            latestRawMovePct / rawIntensityYardstick
        } else {
            0.0
        }

        val isDeadMarket = volScaleFactor < 1.0
        val isHighIntensity = rawIntensityYardstick >= spec.highIntensityPct

        return ValtVolatilityState(
            moveMode = moveMode,
            valtPeriod = VALT_PERIOD,
            targetVolPct = safeTarget,
            highIntensityPct = spec.highIntensityPct,
            rawIntensityYardstick = rawIntensityYardstick,
            volScaleFactor = volScaleFactor,
            latestRawMovePct = latestRawMovePct,
            intensityRatio = intensityRatio,
            isDeadMarket = isDeadMarket,
            isHighIntensity = isHighIntensity
        )
    }
}
