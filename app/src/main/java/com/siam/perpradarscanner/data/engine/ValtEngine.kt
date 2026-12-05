package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import kotlin.math.abs

object ValtEngine {

    const val VALT_PERIOD = 20
    const val DEFAULT_TARGET_VOL_PCT = 1.5
    const val HIGH_INTENSITY_MIN_PCT = 1.5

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
        targetVolPct: Double = DEFAULT_TARGET_VOL_PCT,
        moveMode: ValtMoveMode = ValtMoveMode.BODY_ONLY
    ): ValtVolatilityState = evaluateKlines(
        klines = session.klines,
        targetVolPct = targetVolPct,
        moveMode = moveMode
    )

    fun evaluateKlines(
        klines: List<KlineCandle>,
        targetVolPct: Double = DEFAULT_TARGET_VOL_PCT,
        moveMode: ValtMoveMode = ValtMoveMode.BODY_ONLY
    ): ValtVolatilityState {
        val safeTarget = targetVolPct.coerceIn(0.1, 20.0)
        if (klines.isEmpty()) {
            return ValtVolatilityState(
                moveMode = moveMode,
                valtPeriod = VALT_PERIOD,
                targetVolPct = safeTarget,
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
        val isHighIntensity = rawIntensityYardstick >= HIGH_INTENSITY_MIN_PCT

        return ValtVolatilityState(
            moveMode = moveMode,
            valtPeriod = VALT_PERIOD,
            targetVolPct = safeTarget,
            rawIntensityYardstick = rawIntensityYardstick,
            volScaleFactor = volScaleFactor,
            latestRawMovePct = latestRawMovePct,
            intensityRatio = intensityRatio,
            isDeadMarket = isDeadMarket,
            isHighIntensity = isHighIntensity
        )
    }
}
