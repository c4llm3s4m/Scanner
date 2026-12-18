package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.FlowConsensusEngine
import com.siam.perpradarscanner.data.engine.OiFlowRegimeEngine
import com.siam.perpradarscanner.data.engine.OrderFlowWyckoffEngine
import com.siam.perpradarscanner.data.engine.SmpeEngine
import com.siam.perpradarscanner.data.model.GlobalLongShortRatioResponse
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.SymbolWindowHistory
import com.siam.perpradarscanner.data.model.TopTraderLongShortRatioResponse
import com.siam.perpradarscanner.data.network.BinanceFuturesClient
import com.siam.perpradarscanner.data.network.ScanCycleTelemetryCache
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.MultiTimeframeScheduler
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotPosition
import com.siam.perpradarscanner.data.rule.RecordedScanPoint
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class MultiTimeframeSchedulerTest {

    private fun sampleRule(
        id: String,
        enabled: Boolean = true,
        timeframeFilter: String? = null
    ): TelemetryRule = TelemetryRule(
        id = id,
        name = id,
        enabled = enabled,
        timeframeFilter = timeframeFilter,
        cooldownScans = 2,
        conditions = ConditionGroup(
            all = listOf(NumericCondition(NumericField.TRADE, NumericOp.GTE, 60.0))
        ),
        actions = listOf(TagEventAction(tag = "TEST", trackOutcomeMinutes = 15))
    )

    private fun samplePosition(
        id: String,
        symbol: String = "BTCUSDT",
        timeframe: String = "30m",
        isOpen: Boolean = true
    ): PaperBotPosition = PaperBotPosition(
        id = id,
        ruleId = "r1",
        ruleName = "R1",
        symbol = symbol,
        timeframe = timeframe,
        side = "SHORT",
        leverage = 2,
        marginUsd = 100.0,
        notionalUsd = 200.0,
        entryPrice = 65000.0,
        currentPrice = 65000.0,
        stopLossPct = 2.0,
        takeProfitPct = 4.0,
        stopLossPrice = 66300.0,
        takeProfitPrice = 62400.0,
        unrealizedPnlPct = 0.0,
        unrealizedPnlUsd = 0.0,
        openedAtMs = 1_000L,
        isOpen = isOpen
    )

    private fun sampleOutcome(
        id: String,
        symbol: String = "ETHUSDT",
        timeframe: String = "1h",
        isResolved: Boolean = false
    ): TrackedOutcomeEvent = TrackedOutcomeEvent(
        id = id,
        ruleId = "r1",
        ruleName = "R1",
        tag = "TAG",
        symbol = symbol,
        timeframe = timeframe,
        triggeredAtMs = 1_000L,
        entryPrice = 3000.0,
        trackOutcomeMinutes = 15,
        targetAtMs = 901_000L,
        triggerFeatures = RecordedScanPoint(
            timestampMs = 1_000L,
            livePrice = 3000.0,
            struct = 50,
            tact = 50,
            inv = 50,
            crowd = 20,
            trade = 70,
            oiDeltaPct = 0.5,
            oi20bPct = 1.0,
            effortRatio = 1.2,
            volScale = 1.0,
            change24hPct = 2.0,
            confirmedStage = "EARLY BULL",
            oiRegime = "NEW LONGS",
            flowRegime = "EXPANSIVE BUYING"
        ),
        isResolved = isResolved
    )

    @Test
    fun computeActiveTimeframes_unionsUiRulesOpenPositionsAndUnresolvedOutcomes() {
        val rules = listOf(
            sampleRule("r_any", enabled = true, timeframeFilter = null),
            sampleRule("r_5m", enabled = true, timeframeFilter = "5M"),
            sampleRule("r_disabled_4h", enabled = false, timeframeFilter = "4h"),
            sampleRule("r_1d", enabled = true, timeframeFilter = "1D")
        )
        val positions = listOf(
            samplePosition("p_open_30m", timeframe = "30m", isOpen = true),
            samplePosition("p_closed_15m", timeframe = "15m", isOpen = false)
        )
        val outcomes = listOf(
            sampleOutcome("o_pending_1h", timeframe = "1h", isResolved = false),
            sampleOutcome("o_done_15m", timeframe = "15m", isResolved = true)
        )

        val active = MultiTimeframeScheduler.computeActiveTimeframes(
            uiTimeframe = "1m",
            rules = rules,
            openPositions = positions,
            trackedOutcomes = outcomes
        )

        assertEquals(listOf("1m", "5m", "30m", "1h", "1d"), active)
    }

    @Test
    fun isBackgroundTimeframeDue_respectsMinimumIntervalsAndCandleClose() {
        // Never fetched -> due immediately
        assertTrue(MultiTimeframeScheduler.isBackgroundTimeframeDue("30m", 0L, 100_000L))

        // Within 150s interval and same 30m bucket -> not due
        val lastAt = 1_800_000L + 10_000L // 10s into 30m candle #1
        assertFalse(MultiTimeframeScheduler.isBackgroundTimeframeDue("30m", lastAt, lastAt + 90_000L))

        // Elapsed >= 150s -> due
        assertTrue(MultiTimeframeScheduler.isBackgroundTimeframeDue("30m", lastAt, lastAt + 150_000L))

        // Crossed 30m candle boundary with >= 30s elapsed -> due even before 150s
        val nearBoundary = 3_600_000L - 20_000L // 20s before candle #2
        assertFalse(MultiTimeframeScheduler.isBackgroundTimeframeDue("30m", nearBoundary, nearBoundary + 25_000L))
        assertTrue(MultiTimeframeScheduler.isBackgroundTimeframeDue("30m", nearBoundary, nearBoundary + 35_000L))
    }

    @Test
    fun selectRulesForBatch_scopesNullTfToUiOnlyAndPinnedTfStrictly() {
        val ruleAny = sampleRule("r_any", enabled = true, timeframeFilter = null)
        val rule5m = sampleRule("r_5m", enabled = true, timeframeFilter = "5m")
        val rule30m = sampleRule("r_30m", enabled = true, timeframeFilter = "30m")
        val ruleDisabled = sampleRule("r_dis", enabled = false, timeframeFilter = "5m")
        val allRules = listOf(ruleAny, rule5m, rule30m, ruleDisabled)

        // When UI is on 1m:
        val ui1mSelected = MultiTimeframeScheduler.selectRulesForBatch("1m", "1m", allRules).map { it.id }
        val bg5mSelected = MultiTimeframeScheduler.selectRulesForBatch("5m", "1m", allRules).map { it.id }
        val bg30mSelected = MultiTimeframeScheduler.selectRulesForBatch("30m", "1m", allRules).map { it.id }

        assertEquals(listOf("r_any"), ui1mSelected)
        assertEquals(listOf("r_5m"), bg5mSelected)
        assertEquals(listOf("r_30m"), bg30mSelected)

        // When UI is switched to 5m: both r_any and r_5m evaluate on 5m
        val ui5mSelected = MultiTimeframeScheduler.selectRulesForBatch("5m", "5m", allRules).map { it.id }
        assertEquals(listOf("r_any", "r_5m"), ui5mSelected)
    }

    @Test
    fun buildTimeframeScanQueue_retainsRotatedOutOpenPositionsAndPendingOutcomes() {
        val baseQueue = listOf("BTCUSDT", "ETHUSDT")
        val validSymbols = setOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "XRPUSDT")
        val positions = listOf(
            samplePosition("p1", symbol = "SOLUSDT", timeframe = "30m", isOpen = true),
            samplePosition("p2", symbol = "DELISTED", timeframe = "30m", isOpen = true)
        )
        val outcomes = listOf(
            sampleOutcome("o1", symbol = "XRPUSDT", timeframe = "30m", isResolved = false),
            sampleOutcome("o2", symbol = "ADAUSDT", timeframe = "5m", isResolved = false)
        )

        val queue30m = MultiTimeframeScheduler.buildTimeframeScanQueue(
            baseQueue = baseQueue,
            timeframe = "30m",
            validSymbolSet = validSymbols,
            openPositions = positions,
            trackedOutcomes = outcomes
        )

        assertEquals(listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "XRPUSDT"), queue30m)
    }

    @Test
    fun symbolSessionIsolation_preservesSeparateTfStateWhileSharing5mWindowSnapshots() {
        val sharedWindowHistory = SymbolWindowHistory()
        val session5m = SymbolSession("BTCUSDT", sharedWindowHistory)
        val session1m = SymbolSession("BTCUSDT", sharedWindowHistory)

        // Closed 5m candle with strong bearish counter-flow so it populates 5m window buffer
        val closed5m = KlineCandle(
            openTime = 300_000L,
            open = 100.0,
            high = 101.0,
            low = 95.0,
            close = 96.0,
            volume = 1_000.0,
            closeTime = 600_000L,
            quoteVolume = 96_000.0,
            trades = 500L,
            takerBuyBaseVolume = 200.0,
            takerBuyQuoteVolume = 19_200.0
        )
        val active5m = closed5m.copy(openTime = 600_000L, closeTime = 900_000L, open = 96.0, close = 96.5)

        val oiHist = listOf(
            OpenInterestHistResponse("BTCUSDT", "1000", "100000", 300_000L),
            OpenInterestHistResponse("BTCUSDT", "1050", "105000", 600_000L)
        )
        val gls = listOf(GlobalLongShortRatioResponse("BTCUSDT", "1.1", "0.52", "0.48", 600_000L))
        val top = listOf(TopTraderLongShortRatioResponse("BTCUSDT", "1.5", null, null, "0.60", "0.40", 600_000L))
        val prem = PremiumIndexResponse("BTCUSDT", "96.5", "96.4", "0.0001", 900_000L)

        session5m.updateTelemetry(
            timeframe = "5m",
            livePrice = 96.5,
            quoteVolume24h = 500_000_000.0,
            priceChange24hPct = -2.0,
            premiumIndex = prem,
            openInterestHist = oiHist,
            globalLongShort = gls,
            topTraderPosition = top,
            klines = listOf(closed5m, active5m),
            nowMs = 650_000L
        )
        val smpe5 = SmpeEngine.evaluate(session5m, 650_000L)
        val of5 = OrderFlowWyckoffEngine.evaluate(session5m, "5m")
        OiFlowRegimeEngine.seedAndAppendLiveSnapshot(session5m, liveOi = 1060.0, nowMs = 650_000L)
        val oi5 = OiFlowRegimeEngine.evaluate(session5m, "5m", smpe5, of5, 650_000L)

        // Now populate isolated 1m session with 1m klines
        val closed1m = closed5m.copy(openTime = 540_000L, closeTime = 600_000L, open = 97.0, close = 98.0, takerBuyBaseVolume = 750.0)
        val active1m = closed5m.copy(openTime = 600_000L, closeTime = 660_000L, open = 98.0, close = 99.0, takerBuyBaseVolume = 700.0)
        session1m.updateTelemetry(
            timeframe = "1m",
            livePrice = 99.0,
            quoteVolume24h = 500_000_000.0,
            priceChange24hPct = 1.0,
            premiumIndex = prem.copy(markPrice = "99.0"),
            openInterestHist = oiHist,
            globalLongShort = gls,
            topTraderPosition = top,
            klines = listOf(closed1m, active1m),
            nowMs = 650_000L
        )
        val smpe1 = SmpeEngine.evaluate(session1m, 650_000L)
        val of1 = OrderFlowWyckoffEngine.evaluate(session1m, "1m")
        OiFlowRegimeEngine.seedAndAppendLiveSnapshot(session1m, liveOi = 1065.0, nowMs = 650_000L)
        val oi1 = OiFlowRegimeEngine.evaluate(session1m, "1m", smpe1, of1, 650_000L)

        // 5m klines, activeCandleOpen, and timeframe remain isolated from 1m updates
        assertEquals("5m", session5m.activeTimeframe)
        assertEquals(96.0, session5m.activeCandleOpen, 1e-6)
        assertEquals("1m", session1m.activeTimeframe)
        assertEquals(98.0, session1m.activeCandleOpen, 1e-6)

        // Yet 1m FlowConsensusEngine can access the shared 5m closed window snapshots!
        assertTrue(session1m.getTfWindowSnapshots("5m").isNotEmpty())
        val card8 = FlowConsensusEngine.evaluate(session1m, smpe1, oi1, of1, "1m")
        assertTrue(card8.structuralDirectionScore in 0..100)
        assertTrue(oi5.activeRegime.isNotEmpty())
    }

    @Test
    fun cycleTelemetryCache_sharesTfIndependentAndMatchingFuturesDataPeriodRequests() = runBlocking {
        val countsByPath = ConcurrentHashMap<String, AtomicInteger>()
        val mockOkHttp = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath + "?" + req.url.encodedQuery.orEmpty()
                    val endpointKey = when {
                        req.url.encodedPath.endsWith("/premiumIndex") -> "premiumIndex"
                        req.url.encodedPath.endsWith("/openInterest") -> "openInterest"
                        req.url.encodedPath.endsWith("/openInterestHist") ->
                            "openInterestHist:${req.url.queryParameter("period")}"
                        req.url.encodedPath.endsWith("/globalLongShortAccountRatio") ->
                            "globalLs:${req.url.queryParameter("period")}"
                        req.url.encodedPath.endsWith("/topLongShortPositionRatio") ->
                            "topPos:${req.url.queryParameter("period")}"
                        req.url.encodedPath.endsWith("/klines") ->
                            "klines:${req.url.queryParameter("interval")}"
                        else -> path
                    }
                    countsByPath.getOrPut(endpointKey) { AtomicInteger(0) }.incrementAndGet()

                    val jsonBody = when {
                        req.url.encodedPath.endsWith("/premiumIndex") ->
                            """{"symbol":"BTCUSDT","markPrice":"65000","indexPrice":"64990","lastFundingRate":"0.0001","nextFundingTime":1700000000000}"""
                        req.url.encodedPath.endsWith("/openInterest") ->
                            """{"symbol":"BTCUSDT","openInterest":"10000","time":1700000000000}"""
                        req.url.encodedPath.endsWith("/openInterestHist") ->
                            """[{"symbol":"BTCUSDT","sumOpenInterest":"10000","sumOpenInterestValue":"650000000","timestamp":1700000000000}]"""
                        req.url.encodedPath.endsWith("/globalLongShortAccountRatio") ->
                            """[{"symbol":"BTCUSDT","longShortRatio":"1.2","longAccount":"0.55","shortAccount":"0.45","timestamp":1700000000000}]"""
                        req.url.encodedPath.endsWith("/topLongShortPositionRatio") ->
                            """[{"symbol":"BTCUSDT","longShortRatio":"1.4","longPosition":"0.58","shortPosition":"0.42","timestamp":1700000000000}]"""
                        req.url.encodedPath.endsWith("/klines") ->
                            """[[1700000000000,"64900","65100","64800","65000","100",1700000060000,"6500000",50,"60","3900000","0"]]"""
                        else -> "{}"
                    }

                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(jsonBody.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            )
            .build()

        val client = BinanceFuturesClient(baseUrl = "https://mock.binance.local", okHttpClient = mockOkHttp)
        val cycleCache = ScanCycleTelemetryCache()

        // 1m UI scan + 5m BG scan + 30m BG scan in the same cycle
        client.fetchSymbolTelemetry("BTCUSDT", "1m", cycleCache)
        client.fetchSymbolTelemetry("BTCUSDT", "5m", cycleCache)
        client.fetchSymbolTelemetry("BTCUSDT", "30m", cycleCache)

        // TF-independent endpoints called only ONCE across all 3 timeframes
        assertEquals(1, countsByPath["premiumIndex"]?.get())
        assertEquals(1, countsByPath["openInterest"]?.get())

        // 1m and 5m share period="5m" for /futures/data/*
        assertEquals(1, countsByPath["openInterestHist:5m"]?.get())
        assertEquals(1, countsByPath["globalLs:5m"]?.get())
        assertEquals(1, countsByPath["topPos:5m"]?.get())

        // 30m fetches its own period="30m" /futures/data/*
        assertEquals(1, countsByPath["openInterestHist:30m"]?.get())
        assertEquals(1, countsByPath["globalLs:30m"]?.get())
        assertEquals(1, countsByPath["topPos:30m"]?.get())

        // Klines fetched once per distinct TF interval
        assertEquals(1, countsByPath["klines:1m"]?.get())
        assertEquals(1, countsByPath["klines:5m"]?.get())
        assertEquals(1, countsByPath["klines:30m"]?.get())
    }
}
