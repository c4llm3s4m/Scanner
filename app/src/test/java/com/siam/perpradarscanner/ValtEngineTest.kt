package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.ValtEngine
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.ValtMoveMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ValtEngineTest {

    private fun candle(
        open: Double,
        high: Double,
        low: Double,
        close: Double,
        index: Int = 0
    ): KlineCandle = KlineCandle(
        openTime = index * 300_000L,
        open = open,
        high = high,
        low = low,
        close = close,
        volume = 1_000.0,
        closeTime = (index + 1) * 300_000L - 1,
        quoteVolume = 100_000.0,
        trades = 100L,
        takerBuyBaseVolume = 550.0,
        takerBuyQuoteVolume = 55_000.0
    )

    private fun candleWithBodyPct(bodyPct: Double, wickPct: Double = bodyPct, index: Int = 0): KlineCandle {
        val close = 100.0
        val open = close - bodyPct
        val high = close + (wickPct - bodyPct) / 2.0
        val low = open - (wickPct - bodyPct) / 2.0
        return candle(open = open, high = high, low = low, close = close, index = index)
    }

    @Test
    fun defaultSpecForTimeframe_matchesAll7TimeframesAndCaseInsensitivity() {
        val s1m = ValtEngine.defaultSpecForTimeframe("1m")
        assertEquals(1.0, s1m.minTargetVolPct, 1e-9)
        assertEquals(1.5, s1m.highIntensityPct, 1e-9)

        val s5m = ValtEngine.defaultSpecForTimeframe("5m")
        assertEquals(1.5, s5m.minTargetVolPct, 1e-9)
        assertEquals(4.0, s5m.highIntensityPct, 1e-9)

        val s15m = ValtEngine.defaultSpecForTimeframe("15m")
        assertEquals(4.0, s15m.minTargetVolPct, 1e-9)
        assertEquals(7.5, s15m.highIntensityPct, 1e-9)

        val s30m = ValtEngine.defaultSpecForTimeframe("30m")
        assertEquals(6.0, s30m.minTargetVolPct, 1e-9)
        assertEquals(10.5, s30m.highIntensityPct, 1e-9)

        val s1h = ValtEngine.defaultSpecForTimeframe("1h")
        assertEquals(8.5, s1h.minTargetVolPct, 1e-9)
        assertEquals(14.0, s1h.highIntensityPct, 1e-9)

        val s4h = ValtEngine.defaultSpecForTimeframe("4h")
        assertEquals(15.0, s4h.minTargetVolPct, 1e-9)
        assertEquals(25.0, s4h.highIntensityPct, 1e-9)

        val s1d = ValtEngine.defaultSpecForTimeframe("1d")
        assertEquals(30.0, s1d.minTargetVolPct, 1e-9)
        assertEquals(50.0, s1d.highIntensityPct, 1e-9)

        val s1dUpper = ValtEngine.defaultSpecForTimeframe("1D")
        assertEquals(s1d, s1dUpper)
    }

    @Test
    fun rawMovePct_bodyOnlyAndFullCandle_matchExactFormula() {
        val bull = candle(open = 100.0, high = 105.0, low = 98.0, close = 102.0)
        assertEquals((2.0 / 102.0) * 100.0, ValtEngine.rawMovePct(bull, ValtMoveMode.BODY_ONLY), 1e-9)
        assertEquals((7.0 / 102.0) * 100.0, ValtEngine.rawMovePct(bull, ValtMoveMode.FULL_CANDLE), 1e-9)

        val bear = candle(open = 102.0, high = 103.0, low = 99.0, close = 100.0)
        assertEquals(2.0, ValtEngine.rawMovePct(bear, ValtMoveMode.BODY_ONLY), 1e-9)
        assertEquals(4.0, ValtEngine.rawMovePct(bear, ValtMoveMode.FULL_CANDLE), 1e-9)

        val invalid = candle(open = 10.0, high = 12.0, low = 9.0, close = 0.0)
        assertEquals(0.0, ValtEngine.rawMovePct(invalid, ValtMoveMode.BODY_ONLY), 1e-9)
        assertEquals(0.0, ValtEngine.rawMovePct(invalid, ValtMoveMode.FULL_CANDLE), 1e-9)
    }

    @Test
    fun evaluateKlines_usesLast20ClosedCandlesAndExcludesLiveCandleWhenSizeAtLeast20() {
        val klines = buildList {
            repeat(5) { add(candleWithBodyPct(5.0, wickPct = 6.0, index = it)) }
            repeat(20) { add(candleWithBodyPct(2.0, wickPct = 4.5, index = it + 5)) }
            add(candleWithBodyPct(10.0, wickPct = 12.0, index = 25))
        }

        val session = SymbolSession("BTCUSDT").apply {
            this.klines = klines
        }

        val state = ValtEngine.evaluate(session, timeframe = "5m", targetVolPct = 1.5, moveMode = ValtMoveMode.BODY_ONLY)
        assertEquals(2.0, state.rawIntensityYardstick, 1e-6)
        assertEquals(1.0, state.volScaleFactor, 1e-6)
        assertEquals(4.0, state.highIntensityPct, 1e-6)
        assertEquals(10.0, state.latestRawMovePct, 1e-6)
        assertEquals(5.0, state.intensityRatio, 1e-6)
        assertFalse(state.isDeadMarket)
        assertFalse(state.isHighIntensity) // 2.0% is in 5m Active Range (1.5%..4.0%), not High Intensity (>= 4.0%)

        val fullCandleState = ValtEngine.evaluate(session, timeframe = "5m", targetVolPct = 1.5, moveMode = ValtMoveMode.FULL_CANDLE)
        assertEquals(4.5, fullCandleState.rawIntensityYardstick, 1e-6)
        assertEquals(12.0, fullCandleState.latestRawMovePct, 1e-6)
        assertTrue(fullCandleState.isHighIntensity) // 4.5% >= 4.0% on 5m
    }

    @Test
    fun evaluateKlines_fallsBackToAllCandlesWhenSizeUnder20() {
        val klines = buildList {
            repeat(9) { add(candleWithBodyPct(1.0, index = it)) }
            add(candleWithBodyPct(3.0, index = 9))
        }

        val state = ValtEngine.evaluateKlines(klines, timeframe = "5m", targetVolPct = 1.5, moveMode = ValtMoveMode.BODY_ONLY)
        assertEquals(1.2, state.rawIntensityYardstick, 1e-6)
        assertEquals(0.8, state.volScaleFactor, 1e-6)
        assertEquals(3.0, state.latestRawMovePct, 1e-6)
        assertEquals(2.5, state.intensityRatio, 1e-6)
        assertTrue(state.isDeadMarket)
        assertFalse(state.isHighIntensity)
    }

    @Test
    fun evaluateKlines_higherTimeframeDefaultsNotClampedAndScaleCorrectly() {
        // 4h default is 15.0% minTargetVolPct, 25.0% highIntensityPct (must not clamp down to 10% or 20%)
        val klines4hDead = List(21) { candleWithBodyPct(12.0, index = it) }
        val state4hDead = ValtEngine.evaluateKlines(klines4hDead, timeframe = "4h")
        assertEquals(15.0, state4hDead.targetVolPct, 1e-6)
        assertEquals(25.0, state4hDead.highIntensityPct, 1e-6)
        assertEquals(12.0 / 15.0, state4hDead.volScaleFactor, 1e-6)
        assertTrue(state4hDead.isDeadMarket)
        assertFalse(state4hDead.isHighIntensity)

        val klines4hActive = List(21) { candleWithBodyPct(18.0, index = it) }
        val state4hActive = ValtEngine.evaluateKlines(klines4hActive, timeframe = "4h")
        assertEquals(15.0, state4hActive.targetVolPct, 1e-6)
        assertEquals(1.0, state4hActive.volScaleFactor, 1e-6)
        assertFalse(state4hActive.isDeadMarket)
        assertFalse(state4hActive.isHighIntensity)

        // 1D default is 30.0% minTargetVolPct, 50.0% highIntensityPct
        val klines1dActive = List(21) { candleWithBodyPct(32.0, index = it) }
        val state1dActive = ValtEngine.evaluateKlines(klines1dActive, timeframe = "1d")
        assertEquals(30.0, state1dActive.targetVolPct, 1e-6)
        assertEquals(50.0, state1dActive.highIntensityPct, 1e-6)
        assertEquals(1.0, state1dActive.volScaleFactor, 1e-6)
        assertFalse(state1dActive.isDeadMarket)
        assertFalse(state1dActive.isHighIntensity)

        val klines1dHigh = List(21) { candleWithBodyPct(52.0, index = it) }
        val state1dHigh = ValtEngine.evaluateKlines(klines1dHigh, timeframe = "1D")
        assertEquals(30.0, state1dHigh.targetVolPct, 1e-6)
        assertEquals(1.0, state1dHigh.volScaleFactor, 1e-6)
        assertFalse(state1dHigh.isDeadMarket)
        assertTrue(state1dHigh.isHighIntensity)
    }

    @Test
    fun evaluateKlines_emptyListReturnsDeadZeroState() {
        val state = ValtEngine.evaluateKlines(emptyList(), timeframe = "15m")
        assertEquals(4.0, state.targetVolPct, 1e-9)
        assertEquals(7.5, state.highIntensityPct, 1e-9)
        assertEquals(0.0, state.rawIntensityYardstick, 1e-9)
        assertEquals(0.0, state.volScaleFactor, 1e-9)
        assertTrue(state.isDeadMarket)
        assertFalse(state.isHighIntensity)
    }

    @Test
    fun quickPresetsFor1m_includes140AndFormatsTwoDecimalsWithoutTruncation() {
        val presets1m = ValtEngine.quickPresetsForTimeframe("1m")
        assertEquals(listOf(0.75, 1.0, 1.4, 1.5), presets1m)
        assertEquals(
            listOf("0.75%", "1.0%", "1.4%", "1.5%"),
            presets1m.map { com.siam.perpradarscanner.ui.components.formatPresetPct(it) }
        )
    }
}
