package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.OiFlowRegimeEngine
import com.siam.perpradarscanner.data.engine.OrderFlowWyckoffEngine
import com.siam.perpradarscanner.data.engine.SmpeEngine
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.FlowSnapshot
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.TopTraderLongShortRatioResponse
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.network.BinanceFuturesClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpstreamEnginesTest {

    @Test
    fun timeframeMapping_supportsAll7TimeframesAndCaseInsensitiveApiStrings() {
        assertEquals(7, Timeframe.entries.size)
        assertEquals(60_000L, Timeframe.durationMsFor("1m"))
        assertEquals(300_000L, Timeframe.durationMsFor("5m"))
        assertEquals(900_000L, Timeframe.durationMsFor("15m"))
        assertEquals(1_800_000L, Timeframe.durationMsFor("30m"))
        assertEquals(3_600_000L, Timeframe.durationMsFor("1h"))
        assertEquals(14_400_000L, Timeframe.durationMsFor("4h"))
        assertEquals(86_400_000L, Timeframe.durationMsFor("1d"))
        assertEquals(86_400_000L, Timeframe.durationMsFor("1D"))

        assertEquals(Timeframe.TF_1D, Timeframe.fromApi("1d"))
        assertEquals(Timeframe.TF_1D, Timeframe.fromApi("1D"))
        assertEquals("1D", Timeframe.TF_1D.label)

        assertEquals(1_800_000L, OiFlowRegimeEngine.getTimeframeDurationMs("30m"))
        assertEquals(14_400_000L, OiFlowRegimeEngine.getTimeframeDurationMs("4h"))
        assertEquals(86_400_000L, OiFlowRegimeEngine.getTimeframeDurationMs("1D"))
    }

    @Test
    fun binanceFuturesDataPeriod_maps1mTo5mAndPassesOther6Through() {
        assertEquals("5m", BinanceFuturesClient.futuresDataPeriodFor("1m"))
        assertEquals("5m", BinanceFuturesClient.futuresDataPeriodFor("1M"))
        assertEquals("5m", BinanceFuturesClient.futuresDataPeriodFor("5m"))
        assertEquals("15m", BinanceFuturesClient.futuresDataPeriodFor("15m"))
        assertEquals("30m", BinanceFuturesClient.futuresDataPeriodFor("30m"))
        assertEquals("1h", BinanceFuturesClient.futuresDataPeriodFor("1h"))
        assertEquals("4h", BinanceFuturesClient.futuresDataPeriodFor("4h"))
        assertEquals("1d", BinanceFuturesClient.futuresDataPeriodFor("1d"))
        assertEquals("1d", BinanceFuturesClient.futuresDataPeriodFor("1D"))
    }

    @Test
    fun wyckoffThresholds_calibratedForAll7Timeframes() {
        val t1m = OrderFlowWyckoffEngine.getThresholds("1m")
        assertEquals(0.03, t1m.absMax, 1e-9)
        assertEquals(0.20, t1m.vacMin, 1e-9)
        assertEquals(15.0, t1m.trigger, 1e-9)
        assertEquals(1.0, t1m.scaleFactor, 1e-9)

        val t30m = OrderFlowWyckoffEngine.getThresholds("30m")
        assertEquals(0.17, t30m.absMax, 1e-9)
        assertEquals(1.05, t30m.vacMin, 1e-9)
        assertEquals(11.0, t30m.trigger, 1e-9)
        assertEquals(5.4, t30m.scaleFactor, 1e-9)

        val t4h = OrderFlowWyckoffEngine.getThresholds("4h")
        assertEquals(0.45, t4h.absMax, 1e-9)
        assertEquals(3.00, t4h.vacMin, 1e-9)
        assertEquals(8.5, t4h.trigger, 1e-9)
        assertEquals(15.0, t4h.scaleFactor, 1e-9)

        val t1d = OrderFlowWyckoffEngine.getThresholds("1D")
        assertEquals(1.10, t1d.absMax, 1e-9)
        assertEquals(7.00, t1d.vacMin, 1e-9)
        assertEquals(7.0, t1d.trigger, 1e-9)
        assertEquals(36.0, t1d.scaleFactor, 1e-9)
    }

    @Test
    fun wyckoffEngine_precedenceAndEffort_exact() {
        val session = SymbolSession("ETHUSDT")
        session.livePrice = 3010.0

        val candles = mutableListOf<KlineCandle>()
        for (i in 0 until 21) {
            val openT = i * 300_000L
            val isLast = i == 20
            val open = 3000.0
            val close = if (isLast) 3010.0 else 3001.0 // +0.333% on last (> 0.07 absMax)
            val vol = if (isLast) 200.0 else 100.0 // 2.0x effort
            val buy = if (isLast) 140.0 else 55.0 // +40% deltaPct (>= 14 trigger)
            candles.add(
                KlineCandle(
                    openTime = openT,
                    open = open,
                    high = close + 2.0,
                    low = open - 2.0,
                    close = close,
                    volume = vol,
                    closeTime = openT + 299_999L,
                    quoteVolume = vol * 3000.0,
                    trades = 500L,
                    takerBuyBaseVolume = buy,
                    takerBuyQuoteVolume = buy * 3000.0
                )
            )
        }
        session.klines = candles

        val state = OrderFlowWyckoffEngine.evaluate(session, "5m")
        assertEquals("EXPANSIVE BUYING", state.activeRegime)
        assertEquals(40.0, state.deltaPct, 0.01)
        assertEquals(70.0, state.buySharePct, 0.01)
        assertEquals(30.0, state.sellSharePct, 0.01)
        assertEquals(2.0, state.debugState.effortRatio, 0.01)
        assertEquals("BULLISH ALIGNED", state.directionalEfficiencyBias)
    }

    @Test
    fun oiFlowEngine_newLongsAndExitClassification() {
        val session = SymbolSession("SOLUSDT")
        val now = 1_000_000L
        session.livePrice = 205.0
        session.premiumIndex = PremiumIndexResponse(
            symbol = "SOLUSDT",
            markPrice = "205.0",
            indexPrice = "204.5",
            lastFundingRate = "0.0012",
            nextFundingTime = 0L
        )
        session.openInterestHist = listOf(
            OpenInterestHistResponse("SOLUSDT", "100000", "20000000", now - 600_000L),
            OpenInterestHistResponse("SOLUSDT", "105000", "21525000", now - 300_000L)
        )
        session.klines = listOf(
            KlineCandle(now - 600_000L, 200.0, 202.0, 199.0, 201.0, 100.0, now - 300_001L, 20000.0, 100, 55.0, 11000.0),
            KlineCandle(now - 300_000L, 201.0, 206.0, 200.5, 205.0, 150.0, now - 1L, 30000.0, 150, 95.0, 19000.0)
        )
        session.appendFlowSnapshot(FlowSnapshot(now - 350_000L, 200.0, 100_000.0, 10.0))
        session.appendFlowSnapshot(FlowSnapshot(now, 205.0, 105_000.0, 50.0))

        val smpe = Card3SmpeState()
        val of = Card7OrderFlowRegimeState(debugState = WyckoffDebugState(avg20Vol = 100.0))
        val oiState = OiFlowRegimeEngine.evaluate(session, "5m", smpe, of, now)

        assertTrue(oiState.passesFilter)
        assertEquals("NEW LONGS", oiState.activeRegime)
        assertEquals("HIGH", oiState.strengthLevel)
        assertEquals("CVD CONFIRMED", oiState.cvdConfirmation)
        assertEquals("NEW LONG EXPANSION", oiState.oiRegime20)
    }

    @Test
    fun smpeEngine_computesDominanceAndRegime() {
        val session = SymbolSession("BTCUSDT")
        session.livePrice = 100_000.0
        session.openInterestHist = listOf(
            OpenInterestHistResponse("BTCUSDT", "1000", "100000000", 1_000L),
            OpenInterestHistResponse("BTCUSDT", "1020", "102000000", 301_000L)
        )
        session.topTraderPosition = listOf(
            TopTraderLongShortRatioResponse("BTCUSDT", "2.0", longPosition = "0.66", shortPosition = "0.34", timestamp = 1_000L),
            TopTraderLongShortRatioResponse("BTCUSDT", "3.0", longPosition = "0.75", shortPosition = "0.25", timestamp = 301_000L)
        )

        val smpe = SmpeEngine.evaluate(session, nowMs = 302_000L)
        assertEquals(3.0, smpe.capitalRatio, 0.01)
        assertEquals("BULL DOMINANCE", smpe.dominanceLabel)
        assertEquals("ACCUMULATION", smpe.regimeLabel)
    }
}
