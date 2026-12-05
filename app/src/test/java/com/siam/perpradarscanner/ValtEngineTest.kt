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
        // Choose close = 100.0 so abs(close - open) / close * 100 == bodyPct and (high - low) / close * 100 == wickPct
        val close = 100.0
        val open = close - bodyPct
        val high = close + (wickPct - bodyPct) / 2.0
        val low = open - (wickPct - bodyPct) / 2.0
        return candle(open = open, high = high, low = low, close = close, index = index)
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
        // 5 older candles (5.0%), 20 recent closed candles (2.0%), 1 live candle (10.0%)
        val klines = buildList {
            repeat(5) { add(candleWithBodyPct(5.0, wickPct = 6.0, index = it)) }
            repeat(20) { add(candleWithBodyPct(2.0, wickPct = 3.0, index = it + 5)) }
            add(candleWithBodyPct(10.0, wickPct = 12.0, index = 25))
        }

        val session = SymbolSession("BTCUSDT").apply {
            this.klines = klines
        }

        val state = ValtEngine.evaluate(session, targetVolPct = 1.5, moveMode = ValtMoveMode.BODY_ONLY)
        assertEquals(2.0, state.rawIntensityYardstick, 1e-6)
        assertEquals(1.0, state.volScaleFactor, 1e-6)
        assertEquals(10.0, state.latestRawMovePct, 1e-6)
        assertEquals(5.0, state.intensityRatio, 1e-6)
        assertFalse(state.isDeadMarket)
        assertTrue(state.isHighIntensity)

        val fullCandleState = ValtEngine.evaluate(session, targetVolPct = 1.5, moveMode = ValtMoveMode.FULL_CANDLE)
        assertEquals(3.0, fullCandleState.rawIntensityYardstick, 1e-6)
        assertEquals(12.0, fullCandleState.latestRawMovePct, 1e-6)
        assertEquals(4.0, fullCandleState.intensityRatio, 1e-6)
    }

    @Test
    fun evaluateKlines_fallsBackToAllCandlesWhenSizeUnder20() {
        // 9 candles at 1.0% + last candle at 3.0% => average across all 10 = 1.2%
        val klines = buildList {
            repeat(9) { add(candleWithBodyPct(1.0, index = it)) }
            add(candleWithBodyPct(3.0, index = 9))
        }

        val state = ValtEngine.evaluateKlines(klines, targetVolPct = 1.5, moveMode = ValtMoveMode.BODY_ONLY)
        assertEquals(1.2, state.rawIntensityYardstick, 1e-6)
        assertEquals(0.8, state.volScaleFactor, 1e-6)
        assertEquals(3.0, state.latestRawMovePct, 1e-6)
        assertEquals(2.5, state.intensityRatio, 1e-6)
        assertTrue(state.isDeadMarket)
        assertFalse(state.isHighIntensity)
    }

    @Test
    fun evaluateKlines_honorsConfigurableTargetVolPctAndClampsScaleFactor() {
        val klines = List(21) { candleWithBodyPct(1.2, index = it) }

        val defaultTarget = ValtEngine.evaluateKlines(klines, targetVolPct = 1.5)
        assertEquals(0.8, defaultTarget.volScaleFactor, 1e-6)
        assertTrue(defaultTarget.isDeadMarket)
        assertFalse(defaultTarget.isHighIntensity)

        val loweredTarget = ValtEngine.evaluateKlines(klines, targetVolPct = 1.0)
        assertEquals(1.0, loweredTarget.volScaleFactor, 1e-6)
        assertFalse(loweredTarget.isDeadMarket)
        assertFalse(loweredTarget.isHighIntensity)

        val highRawKlines = List(21) { candleWithBodyPct(1.6, index = it) }
        val raisedTarget = ValtEngine.evaluateKlines(highRawKlines, targetVolPct = 2.0)
        assertEquals(0.8, raisedTarget.volScaleFactor, 1e-6)
        assertTrue(raisedTarget.isDeadMarket)
        assertTrue(raisedTarget.isHighIntensity)
    }

    @Test
    fun evaluateKlines_emptyListReturnsDeadZeroState() {
        val state = ValtEngine.evaluateKlines(emptyList(), targetVolPct = 1.5)
        assertEquals(0.0, state.rawIntensityYardstick, 1e-9)
        assertEquals(0.0, state.volScaleFactor, 1e-9)
        assertEquals(0.0, state.latestRawMovePct, 1e-9)
        assertEquals(0.0, state.intensityRatio, 1e-9)
        assertTrue(state.isDeadMarket)
        assertFalse(state.isHighIntensity)
    }
}
