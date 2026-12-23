package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.OiDeltaStreakTracker
import com.siam.perpradarscanner.data.engine.OiFlowRegimeEngine
import com.siam.perpradarscanner.data.engine.OrderFlowWyckoffEngine
import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.SymbolWindowHistory
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanField
import com.siam.perpradarscanner.data.rule.BooleanOp
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryExtractor
import com.siam.perpradarscanner.data.rule.TelemetryRule
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryDerivedMetricsTest {

    private fun candle(
        openTime: Long,
        closeTime: Long,
        volume: Double = 100.0,
        takerBuyBaseVolume: Double = 60.0
    ): KlineCandle = KlineCandle(
        openTime = openTime,
        open = 100.0,
        high = 101.0,
        low = 99.0,
        close = 100.5,
        volume = volume,
        closeTime = closeTime,
        quoteVolume = volume * 100.0,
        trades = 100L,
        takerBuyBaseVolume = takerBuyBaseVolume,
        takerBuyQuoteVolume = takerBuyBaseVolume * 100.0
    )

    private fun sampleRow(
        symbol: String = "BTCUSDT",
        timeframe: String = "5m",
        barElapsedRatio: Double? = 0.5,
        effortPace: Double? = 2.4,
        closedEffortRatio: Double? = 1.35,
        maxClosedEffortRatio20: Double? = 2.45,
        oiDeltaStreakScans: Int = 3,
        markIndexBasisPct: Double = 0.3970,
        fundingRatePct: Double = 0.0335,
        updatedAtMs: Long = 1_000L
    ): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = timeframe,
        livePrice = 65_000.0,
        activeCandleOpen = 64_900.0,
        priceChange24hPct = 1.5,
        quoteVolume24h = 500_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(),
        card6 = Card6OiFlowRegimeState(
            markIndexBasisPct = markIndexBasisPct,
            fundingRatePct = fundingRatePct
        ),
        card7 = Card7OrderFlowRegimeState(
            debugState = WyckoffDebugState(effortRatio = 1.2)
        ),
        card8 = Card8FlowConsensusState(),
        valtState = ValtVolatilityState(),
        confirmedStage = "EARLY BULL",
        confirmedBearSubStage = BearSubStage.NONE,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = emptyList(),
        isChoppy = false,
        cleanBullChecklist = CleanGateChecklist(),
        cleanBearChecklist = CleanGateChecklist(),
        isAPlusLongSignal = false,
        isAPlusShortSignal = false,
        isNearEarlyBull = false,
        updatedAtMs = updatedAtMs,
        barElapsedRatio = barElapsedRatio,
        effortPace = effortPace,
        closedEffortRatio = closedEffortRatio,
        maxClosedEffortRatio20 = maxClosedEffortRatio20,
        oiDeltaStreakScans = oiDeltaStreakScans
    )

    @Test
    fun barElapsedRatio_handlesMidBarBoundariesAndFallbacks() {
        val open5m = 1_700_000_100_000L
        val close5m = open5m + 299_999L
        assertEquals(
            0.5,
            TelemetryDerivedMetrics.barElapsedRatio(open5m, close5m, open5m + 150_000L, 300_000L)!!,
            1e-9
        )
        assertNull(TelemetryDerivedMetrics.barElapsedRatio(open5m, close5m, open5m - 1L, 300_000L))
        assertEquals(
            1.0,
            TelemetryDerivedMetrics.barElapsedRatio(open5m, close5m, close5m, 300_000L)!!,
            1e-9
        )
        assertEquals(
            1.0,
            TelemetryDerivedMetrics.barElapsedRatio(open5m, close5m, close5m + 5_000L, 300_000L)!!,
            1e-9
        )

        val open1m = 1_700_000_000_000L
        val close1m = open1m + 59_999L
        assertEquals(
            0.25,
            TelemetryDerivedMetrics.barElapsedRatio(open1m, close1m, open1m + 15_000L, 60_000L)!!,
            1e-9
        )

        val open30m = 1_700_000_000_000L
        val close30m = open30m + 1_799_999L
        assertEquals(
            0.75,
            TelemetryDerivedMetrics.barElapsedRatio(open30m, close30m, open30m + 1_350_000L, 1_800_000L)!!,
            1e-9
        )

        // Fallback when closeTimeMs is null, and null when both duration sources missing
        assertEquals(
            0.5,
            TelemetryDerivedMetrics.barElapsedRatio(open5m, null, open5m + 150_000L, 300_000L)!!,
            1e-9
        )
        assertNull(TelemetryDerivedMetrics.barElapsedRatio(null, close5m, open5m + 10_000L, 300_000L))
        assertNull(TelemetryDerivedMetrics.barElapsedRatio(open5m, null, open5m + 10_000L, 0L))
    }

    @Test
    fun effortPace_gatesBelowMinElapsedRatio_andHandlesZeroOrNonFinite() {
        assertNull(TelemetryDerivedMetrics.effortPace(effortRatio = 1.2, barElapsedRatio = 0.1499))
        assertNull(TelemetryDerivedMetrics.effortPace(effortRatio = 1.2, barElapsedRatio = 0.0))
        assertEquals(
            8.0,
            TelemetryDerivedMetrics.effortPace(effortRatio = 1.2, barElapsedRatio = 0.15)!!,
            1e-9
        )
        assertEquals(
            3.0,
            TelemetryDerivedMetrics.effortPace(effortRatio = 1.5, barElapsedRatio = 0.5)!!,
            1e-9
        )
        assertEquals(
            0.0,
            TelemetryDerivedMetrics.effortPace(effortRatio = 0.0, barElapsedRatio = 0.5)!!,
            1e-9
        )
        assertNull(TelemetryDerivedMetrics.effortPace(effortRatio = Double.NaN, barElapsedRatio = 0.5))
        assertNull(TelemetryDerivedMetrics.effortPace(effortRatio = Double.POSITIVE_INFINITY, barElapsedRatio = 0.5))
        assertNull(TelemetryDerivedMetrics.effortPace(effortRatio = 1.2, barElapsedRatio = Double.NaN))
        assertNull(TelemetryDerivedMetrics.effortPace(effortRatio = null, barElapsedRatio = 0.5))
    }

    @Test
    fun closedEffortRatio_matchesOrderFlowWyckoffEngineFormula_andIgnoresOpenCandle() {
        val tfMs = Timeframe.TF_5M.durationMs
        val baseOpen = 1_700_000_000_000L
        val closedHistory = (0 until 21).map { idx ->
            val open = baseOpen + idx * tfMs
            val vol = if (idx == 20) 250.0 else 100.0 + (idx % 5) * 10.0
            candle(
                openTime = open,
                closeTime = open + tfMs - 1L,
                volume = vol,
                takerBuyBaseVolume = vol * 0.65
            )
        }
        val formingOpen = baseOpen + 21 * tfMs
        val formingCandle = candle(
            openTime = formingOpen,
            closeTime = formingOpen + tfMs - 1L,
            volume = 9_999.0,
            takerBuyBaseVolume = 9_000.0
        )
        val capturedAtMs = formingOpen + 30_000L

        val computed = TelemetryDerivedMetrics.closedEffortRatio(
            klines = closedHistory + formingCandle,
            capturedAtMs = capturedAtMs
        )
        assertNotNull(computed)

        // Verify exact equivalence against OrderFlowWyckoffEngine evaluated on closedHistory alone
        val session = SymbolSession("SOLUSDT", SymbolWindowHistory())
        session.updateTelemetry(
            timeframe = "5m",
            livePrice = 100.5,
            quoteVolume24h = 10_000_000.0,
            priceChange24hPct = 1.0,
            premiumIndex = null,
            openInterestHist = emptyList(),
            globalLongShort = emptyList(),
            topTraderPosition = emptyList(),
            klines = closedHistory,
            nowMs = capturedAtMs
        )
        val engineState = OrderFlowWyckoffEngine.evaluate(session, "5m")
        assertEquals(engineState.debugState.effortRatio, computed!!, 1e-9)

        // Insufficient closed bars or zero denominator -> null
        assertNull(TelemetryDerivedMetrics.closedEffortRatio(emptyList(), capturedAtMs))
        assertNull(TelemetryDerivedMetrics.closedEffortRatio(listOf(closedHistory.first(), formingCandle), capturedAtMs))

        val zeroDenom = listOf(
            candle(baseOpen, baseOpen + tfMs - 1L, volume = 0.0, takerBuyBaseVolume = 0.0),
            candle(baseOpen + tfMs, baseOpen + 2 * tfMs - 1L, volume = 100.0, takerBuyBaseVolume = 60.0)
        )
        assertNull(TelemetryDerivedMetrics.closedEffortRatio(zeroDenom, baseOpen + 2 * tfMs + 1_000L))
    }

    @Test
    fun maxClosedEffortRatio20_excludesOpenCandle_preservesEarlierSpike_andHandlesInsufficientHistory() {
        val tfMs = Timeframe.TF_5M.durationMs
        val baseOpen = 1_700_000_000_000L
        // 25 closed bars: baseline volume = 100, earlier spike at idx=12 (vol=320 -> 3.2x), latest closed idx=24 (vol=40 -> 0.4x)
        val closedHistory = (0 until 25).map { idx ->
            val open = baseOpen + idx * tfMs
            val vol = when (idx) {
                12 -> 320.0
                24 -> 40.0
                else -> 100.0
            }
            candle(
                openTime = open,
                closeTime = open + tfMs - 1L,
                volume = vol,
                takerBuyBaseVolume = vol * 0.6
            )
        }
        // Huge open forming candle must be completely excluded
        val formingOpen = baseOpen + 25 * tfMs
        val formingCandle = candle(
            openTime = formingOpen,
            closeTime = formingOpen + tfMs - 1L,
            volume = 9_999.0,
            takerBuyBaseVolume = 8_000.0
        )
        val capturedAtMs = formingOpen + 30_000L

        val latestClosedRatio = TelemetryDerivedMetrics.closedEffortRatio(
            klines = closedHistory + formingCandle,
            capturedAtMs = capturedAtMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )!!
        val maxRatio = TelemetryDerivedMetrics.maxClosedEffortRatio20(
            klines = closedHistory + formingCandle,
            capturedAtMs = capturedAtMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )!!
        // Latest closed bar is quiet (40 / avg(preceding 20)), while idx=12 spike (320 / 100 = 3.2) is preserved
        assertTrue(latestClosedRatio < 0.5)
        assertEquals(3.2, maxRatio, 1e-9)

        // Bar inside the 2_000ms settle margin must also be excluded
        val latestClosed = closedHistory.last()
        val maxWithinSettleMargin = TelemetryDerivedMetrics.maxClosedEffortRatio20(
            klines = listOf(closedHistory.first(), candle(latestClosed.openTime, latestClosed.closeTime, volume = 5_000.0, takerBuyBaseVolume = 3_000.0)),
            capturedAtMs = latestClosed.closeTime + 1_000L,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        assertNull(maxWithinSettleMargin)

        // Insufficient closed bars -> null
        assertNull(TelemetryDerivedMetrics.maxClosedEffortRatio20(emptyList(), capturedAtMs))
        assertNull(TelemetryDerivedMetrics.maxClosedEffortRatio20(listOf(closedHistory.first()), capturedAtMs))
        assertNull(TelemetryDerivedMetrics.maxClosedEffortRatio20(listOf(closedHistory.first(), formingCandle), capturedAtMs))

        // Zero denominator on all evaluated bars -> null
        val zeroDenom = listOf(
            candle(baseOpen, baseOpen + tfMs - 1L, volume = 0.0, takerBuyBaseVolume = 0.0),
            candle(baseOpen + tfMs, baseOpen + 2 * tfMs - 1L, volume = 100.0, takerBuyBaseVolume = 60.0)
        )
        assertNull(TelemetryDerivedMetrics.maxClosedEffortRatio20(zeroDenom, baseOpen + 2 * tfMs + 5_000L))

        // Rule DSL exposure + null/NaN safety
        val ruleRow = sampleRow(maxClosedEffortRatio20 = maxRatio)
        assertEquals(3.2, TelemetryExtractor.readNumeric(ruleRow, NumericField.MAX_CLOSED_EFFORT_RATIO_20), 1e-9)
        val evaluator = RuleEvaluator()
        val rule = TelemetryRule(
            id = "max-closed-eff-20",
            name = "Max Closed Effort 20",
            conditions = ConditionGroup(
                all = listOf(NumericCondition(NumericField.MAX_CLOSED_EFFORT_RATIO_20, NumericOp.GTE, 3.0))
            ),
            actions = listOf(TagEventAction(tag = "EFF_SPIKE"))
        )
        assertTrue(evaluator.evaluate(rule, listOf(ruleRow)).matched)
        assertFalse(evaluator.evaluate(rule, listOf(ruleRow.copy(maxClosedEffortRatio20 = null))).matched)
        assertFalse(evaluator.evaluate(rule, listOf(ruleRow.copy(maxClosedEffortRatio20 = Double.NaN))).matched)
    }

    @Test
    fun oiDeltaStreakTracker_tracksPositiveNegativeFlipsResetsAndTimeframeIsolation() {
        val tracker = OiDeltaStreakTracker()

        assertEquals(1, tracker.updateAndGet("BTCUSDT", "5m", 0.45))
        assertEquals(2, tracker.updateAndGet("BTCUSDT", "5m", 0.12))

        // Negative streak down to -19
        var streak = 0
        for (i in 1..19) {
            streak = tracker.updateAndGet("BTCUSDT", "5m", -0.1 * i)
        }
        assertEquals(-19, streak)

        // Flip back to positive resets to +1
        assertEquals(1, tracker.updateAndGet("BTCUSDT", "5m", 0.05))
        // Flip back to negative resets to -1
        assertEquals(-1, tracker.updateAndGet("BTCUSDT", "5m", -0.05))

        // Zero, null, NaN, Infinity reset to 0
        assertEquals(0, tracker.updateAndGet("BTCUSDT", "5m", 0.0))
        assertEquals(1, tracker.updateAndGet("BTCUSDT", "5m", 0.2))
        assertEquals(0, tracker.updateAndGet("BTCUSDT", "5m", null))
        assertEquals(1, tracker.updateAndGet("BTCUSDT", "5m", 0.2))
        assertEquals(0, tracker.updateAndGet("BTCUSDT", "5m", Double.NaN))
        assertEquals(1, tracker.updateAndGet("BTCUSDT", "5m", 0.2))
        assertEquals(0, tracker.updateAndGet("BTCUSDT", "5m", Double.POSITIVE_INFINITY))

        // Isolation across (symbol, timeframe)
        assertEquals(1, tracker.updateAndGet("BTCUSDT", "30m", 0.3))
        assertEquals(2, tracker.updateAndGet("BTCUSDT", "30m", 0.4))
        assertEquals(-1, tracker.updateAndGet("ETHUSDT", "5m", -0.2))
        assertEquals(0, tracker.get("BTCUSDT", "5m"))
        assertEquals(2, tracker.get("btcusdt", "30M"))
        assertEquals(-1, tracker.get("ETHUSDT", "5m"))
    }

    @Test
    fun catalogAndRuleEvaluator_exposeAllSixFields_preservePercentUnits_andFailNullOrNaNSafely() {
        val row = sampleRow(
            barElapsedRatio = 0.5,
            effortPace = 2.4,
            closedEffortRatio = 1.35,
            oiDeltaStreakScans = -4,
            markIndexBasisPct = 0.3970,
            fundingRatePct = 0.0335
        )
        assertEquals(0.5, TelemetryExtractor.readNumeric(row, NumericField.BAR_ELAPSED_RATIO), 1e-9)
        assertEquals(2.4, TelemetryExtractor.readNumeric(row, NumericField.EFFORT_PACE), 1e-9)
        assertEquals(1.35, TelemetryExtractor.readNumeric(row, NumericField.CLOSED_EFFORT_RATIO), 1e-9)
        assertEquals(-4.0, TelemetryExtractor.readNumeric(row, NumericField.OI_DELTA_STREAK_SCANS), 1e-9)
        assertEquals(0.3970, TelemetryExtractor.readNumeric(row, NumericField.MARK_INDEX_BASIS), 1e-9)
        assertEquals(0.0335, TelemetryExtractor.readNumeric(row, NumericField.FUNDING_RATE), 1e-9)

        val evaluator = RuleEvaluator()
        val prevRow = sampleRow(
            barElapsedRatio = 0.25,
            effortPace = 1.2,
            closedEffortRatio = 1.0,
            oiDeltaStreakScans = -2,
            markIndexBasisPct = 0.10,
            fundingRatePct = 0.010,
            updatedAtMs = 500L
        )

        val passingRule = TelemetryRule(
            id = "six-fields-pass",
            name = "Six Fields Pass",
            conditions = ConditionGroup(
                all = listOf(
                    NumericCondition(NumericField.BAR_ELAPSED_RATIO, NumericOp.GTE, 0.5),
                    NumericCondition(NumericField.EFFORT_PACE, NumericOp.GT, 2.0),
                    NumericCondition(NumericField.CLOSED_EFFORT_RATIO, NumericOp.GTE, 1.3),
                    NumericCondition(NumericField.OI_DELTA_STREAK_SCANS, NumericOp.LTE, -4.0),
                    NumericCondition(NumericField.MARK_INDEX_BASIS, NumericOp.GTE, 0.35),
                    NumericCondition(NumericField.FUNDING_RATE, NumericOp.LTE, 0.05),
                    NumericCondition(NumericField.EFFORT_PACE, NumericOp.DELTA_GTE, 1.0, lookbackScans = 1)
                )
            ),
            actions = listOf(TagEventAction(tag = "PACE_TEST"))
        )
        assertTrue(evaluator.evaluate(passingRule, listOf(prevRow, row)).matched)

        // Ensure null and NaN/Infinity evaluate false across EVERY numeric operator (never coerced to 0.0)
        val nullPaceRow = sampleRow(barElapsedRatio = null, effortPace = null, closedEffortRatio = null, updatedAtMs = 2_000L)
        val nanRow = sampleRow(
            barElapsedRatio = Double.NaN,
            effortPace = Double.POSITIVE_INFINITY,
            closedEffortRatio = Double.NEGATIVE_INFINITY,
            markIndexBasisPct = Double.NaN,
            fundingRatePct = Double.NaN,
            updatedAtMs = 3_000L
        )
        val fieldsToTest = listOf(
            NumericField.BAR_ELAPSED_RATIO,
            NumericField.EFFORT_PACE,
            NumericField.CLOSED_EFFORT_RATIO
        )
        val allOps = listOf(
            NumericOp.GT,
            NumericOp.GTE,
            NumericOp.LT,
            NumericOp.LTE,
            NumericOp.EQ,
            NumericOp.DELTA_GTE,
            NumericOp.DELTA_LTE
        )
        for (field in fieldsToTest) {
            for (op in allOps) {
                val lookback = if (op == NumericOp.DELTA_GTE || op == NumericOp.DELTA_LTE) 1 else 0
                val rule = TelemetryRule(
                    id = "null-check-${field.name}-${op.name}",
                    name = "Null Check",
                    conditions = ConditionGroup(
                        all = listOf(NumericCondition(field, op, 0.0, lookbackScans = lookback))
                    ),
                    actions = listOf(TagEventAction(tag = "NULL_TEST"))
                )
                assertFalse(
                    "Expected null $field with $op 0.0 to evaluate false",
                    evaluator.evaluate(rule, listOf(prevRow, nullPaceRow)).matched
                )
                assertFalse(
                    "Expected NaN/Inf $field with $op 0.0 to evaluate false",
                    evaluator.evaluate(rule, listOf(prevRow, nanRow)).matched
                )
                if (op == NumericOp.DELTA_GTE || op == NumericOp.DELTA_LTE) {
                    assertFalse(
                        "Expected delta with null past $field ($op) to evaluate false",
                        evaluator.evaluate(rule, listOf(nullPaceRow, row)).matched
                    )
                }
            }
        }
        assertNull(TelemetryExtractor.readNumericOrNull(nanRow, NumericField.MARK_INDEX_BASIS))
        assertNull(TelemetryExtractor.readNumericOrNull(nanRow, NumericField.FUNDING_RATE))
    }

    @Test
    fun srGeometryMetrics_computeExactRanges_excludeOpenCandle_andHandleEdgeCases() {
        val tfMs = Timeframe.TF_5M.durationMs
        val baseOpen = 1_700_000_000_000L

        fun srCandle(idx: Int, low: Double, high: Double, close: Double): KlineCandle {
            val open = baseOpen + idx * tfMs
            return KlineCandle(
                openTime = open,
                open = close,
                high = high,
                low = low,
                close = close,
                volume = 100.0,
                closeTime = open + tfMs - 1L,
                quoteVolume = 10_000.0,
                trades = 50L,
                takerBuyBaseVolume = 50.0,
                takerBuyQuoteVolume = 5_000.0
            )
        }

        // Build 50 closed bars:
        // - idx 0..29 (older 30 bars): range [80.0, 120.0] -> 50b range = [80.0, 120.0]
        // - idx 30..48 (first 19 bars of last 20): range [100.0, 110.0] -> 20b range = [100.0, 110.0]
        fun build50(lastClose: Double): List<KlineCandle> = (0 until 50).map { idx ->
            when {
                idx == 5 -> srCandle(idx, low = 80.0, high = 100.0, close = 95.0)
                idx == 15 -> srCandle(idx, low = 95.0, high = 120.0, close = 105.0)
                idx == 35 -> srCandle(idx, low = 100.0, high = 106.0, close = 104.0)
                idx == 40 -> srCandle(idx, low = 102.0, high = 110.0, close = 105.0)
                idx == 49 -> srCandle(idx, low = 100.0, high = 110.0, close = lastClose)
                idx < 30 -> srCandle(idx, low = 90.0, high = 105.0, close = 100.0)
                else -> srCandle(idx, low = 102.0, high = 108.0, close = 105.0)
            }
        }

        // Open forming candle with extreme high/low/close MUST be excluded
        val formingCandle = srCandle(50, low = 1.0, high = 999.0, close = 500.0)
        val capturedAtMs = formingCandle.openTime + 15_000L

        // Midpoint of 20b range (105 in [100, 110] -> 0.50; in [80, 120] -> 0.625; dist to 100 -> 5.0%)
        val mid50 = build50(lastClose = 105.0) + formingCandle
        assertEquals(0.625, TelemetryDerivedMetrics.srRangePos50(mid50, capturedAtMs)!!, 1e-9)
        assertEquals(0.5, TelemetryDerivedMetrics.srRangePos20(mid50, capturedAtMs)!!, 1e-9)
        assertEquals(5.0, TelemetryDerivedMetrics.srDistToLow20Pct(mid50, capturedAtMs)!!, 1e-9)

        // At the high of 20b range (110 -> 20b=1.0, 50b=0.75, dist=10.0%)
        val high20 = build50(lastClose = 110.0) + formingCandle
        assertEquals(1.0, TelemetryDerivedMetrics.srRangePos20(high20, capturedAtMs)!!, 1e-9)
        assertEquals(0.75, TelemetryDerivedMetrics.srRangePos50(high20, capturedAtMs)!!, 1e-9)
        assertEquals(10.0, TelemetryDerivedMetrics.srDistToLow20Pct(high20, capturedAtMs)!!, 1e-9)

        // At the low of 20b range (100 -> 20b=0.0, 50b=0.5, dist=0.0%)
        val low20 = build50(lastClose = 100.0) + formingCandle
        assertEquals(0.0, TelemetryDerivedMetrics.srRangePos20(low20, capturedAtMs)!!, 1e-9)
        assertEquals(0.5, TelemetryDerivedMetrics.srRangePos50(low20, capturedAtMs)!!, 1e-9)
        assertEquals(0.0, TelemetryDerivedMetrics.srDistToLow20Pct(low20, capturedAtMs)!!, 1e-9)

        // At the global 50b high / low
        val high50 = build50(lastClose = 120.0).dropLast(1) + srCandle(49, low = 100.0, high = 120.0, close = 120.0) + formingCandle
        assertEquals(1.0, TelemetryDerivedMetrics.srRangePos50(high50, capturedAtMs)!!, 1e-9)
        val low50 = build50(lastClose = 80.0).dropLast(1) + srCandle(49, low = 80.0, high = 110.0, close = 80.0) + formingCandle
        assertEquals(0.0, TelemetryDerivedMetrics.srRangePos50(low50, capturedAtMs)!!, 1e-9)

        // Settle margin: bar 49 within 2_000ms of close is excluded -> only 49 closed bars
        val barelyAfterClose = mid50[49].closeTime + 1_000L
        assertNull(TelemetryDerivedMetrics.srRangePos50(mid50, barelyAfterClose))
        assertNotNull(TelemetryDerivedMetrics.srRangePos20(mid50, barelyAfterClose))

        // < 20 closed bars -> all null
        val short19 = build50(105.0).take(19) + formingCandle
        assertNull(TelemetryDerivedMetrics.srRangePos50(short19, capturedAtMs))
        assertNull(TelemetryDerivedMetrics.srRangePos20(short19, capturedAtMs))
        assertNull(TelemetryDerivedMetrics.srDistToLow20Pct(short19, capturedAtMs))

        // 49 closed bars + 1 open -> 20b populates, 50b returns null
        val bars49 = build50(105.0).drop(1) + formingCandle
        assertNull(TelemetryDerivedMetrics.srRangePos50(bars49, capturedAtMs))
        assertNotNull(TelemetryDerivedMetrics.srRangePos20(bars49, capturedAtMs))
        assertNotNull(TelemetryDerivedMetrics.srDistToLow20Pct(bars49, capturedAtMs))

        // Flat range (high == low) -> range pos returns null; low == 0 -> dist returns null
        val flat50 = (0 until 50).map { idx -> srCandle(idx, low = 100.0, high = 100.0, close = 100.0) }
        val flatCaptureMs = flat50.last().closeTime + 5_000L
        assertNull(TelemetryDerivedMetrics.srRangePos50(flat50, flatCaptureMs))
        assertNull(TelemetryDerivedMetrics.srRangePos20(flat50, flatCaptureMs))
        assertEquals(0.0, TelemetryDerivedMetrics.srDistToLow20Pct(flat50, flatCaptureMs)!!, 1e-9)

        val zeroLow20 = (0 until 20).map { idx -> srCandle(idx, low = 0.0, high = 10.0, close = 5.0) }
        assertNull(TelemetryDerivedMetrics.srDistToLow20Pct(zeroLow20, zeroLow20.last().closeTime + 5_000L))

        // RuleJson deserialization + RuleEvaluator null safety for all 3 new NumericFields
        val rulesJson = """
            [
              {
                "id": "sr_pullback_support",
                "name": "S/R Pullback Support",
                "enabled": true,
                "timeframeFilter": "5m",
                "cooldownScans": 3,
                "conditions": {
                  "all": [
                    { "type": "numeric", "field": "SR_RANGE_POS_50", "op": "GTE", "value": 0.5 },
                    { "type": "numeric", "field": "SR_RANGE_POS_20", "op": "LTE", "value": 0.6 },
                    { "type": "numeric", "field": "SR_DIST_TO_LOW_20_PCT", "op": "LT", "value": 6.0 },
                    { "type": "numeric", "field": "SR_DIST_TO_LOW_20_PCT", "op": "GT", "value": 1.0 }
                  ]
                },
                "actions": [
                  { "type": "tag_event", "tag": "SR_SUPPORT", "trackOutcomeMinutes": 30 }
                ]
              }
            ]
        """.trimIndent()
        val parsedRule = RuleJson.decodeRules(rulesJson).single()
        val evaluator = RuleEvaluator()
        val matchRow = sampleRow().copy(
            srRangePos50 = 0.625,
            srRangePos20 = 0.5,
            srDistToLow20Pct = 5.0
        )
        assertTrue(evaluator.evaluate(parsedRule, listOf(matchRow)).matched)

        // Null values never crash and never coerce to 0.0 (even for LTE / LT positive thresholds)
        val nullSrRow = sampleRow().copy(
            srRangePos50 = null,
            srRangePos20 = null,
            srDistToLow20Pct = null
        )
        val nanSrRow = sampleRow().copy(
            srRangePos50 = Double.NaN,
            srRangePos20 = Double.POSITIVE_INFINITY,
            srDistToLow20Pct = Double.NEGATIVE_INFINITY
        )
        assertFalse(evaluator.evaluate(parsedRule, listOf(nullSrRow)).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(nanSrRow)).matched)
        for (field in listOf(
            NumericField.SR_RANGE_POS_50,
            NumericField.SR_RANGE_POS_20,
            NumericField.SR_DIST_TO_LOW_20_PCT
        )) {
            for (op in listOf(NumericOp.GT, NumericOp.GTE, NumericOp.LT, NumericOp.LTE)) {
                val r = TelemetryRule(
                    id = "null-${field.name}-${op.name}",
                    name = "Null check",
                    conditions = ConditionGroup(all = listOf(NumericCondition(field, op, 100.0))),
                    actions = listOf(TagEventAction(tag = "X"))
                )
                assertFalse(evaluator.evaluate(r, listOf(nullSrRow)).matched)
                assertFalse(evaluator.evaluate(r, listOf(nanSrRow)).matched)
            }
        }
    }

    @Test
    fun boundedBuySellMath_andClosedDeltaPct_enforceBoundsAndZeroVolGuards() {
        // Exact UI example: 144.57K buy, 307.98K sell
        val buy = 144_570.0
        val sell = 307_980.0
        val netDeltaPct = TelemetryDerivedMetrics.boundedNetDeltaPct(buy, sell)
        val buyShare = TelemetryDerivedMetrics.buySharePct(netDeltaPct)
        val sellShare = TelemetryDerivedMetrics.sellSharePct(netDeltaPct)
        assertEquals(-36.1087, netDeltaPct, 1e-3)
        assertEquals(31.9456, buyShare, 1e-3)
        assertEquals(68.0543, sellShare, 1e-3)
        assertEquals(100.0, buyShare + sellShare, 1e-9)

        // Zero-volume & non-finite guards
        assertEquals(0.0, TelemetryDerivedMetrics.boundedNetDeltaPct(0.0, 0.0), 0.0)
        assertEquals(0.0, TelemetryDerivedMetrics.boundedNetDeltaPct(-5.0, 0.0), 0.0)
        assertEquals(0.0, TelemetryDerivedMetrics.boundedNetDeltaPct(Double.NaN, 10.0), 0.0)
        assertEquals(0.0, TelemetryDerivedMetrics.boundedNetDeltaPct(Double.POSITIVE_INFINITY, 10.0), 0.0)
        assertEquals(50.0, TelemetryDerivedMetrics.buySharePct(0.0), 0.0)
        assertEquals(50.0, TelemetryDerivedMetrics.sellSharePct(0.0), 0.0)
        assertEquals(50.0, TelemetryDerivedMetrics.buySharePct(Double.NaN), 0.0)
        assertEquals(50.0, TelemetryDerivedMetrics.sellSharePct(Double.NEGATIVE_INFINITY), 0.0)

        // Clamping extremes to [-100, +100] and [0, 100]
        assertEquals(100.0, TelemetryDerivedMetrics.boundedNetDeltaPct(100.0, 0.0), 0.0)
        assertEquals(-100.0, TelemetryDerivedMetrics.boundedNetDeltaPct(0.0, 100.0), 0.0)
        assertEquals(100.0, TelemetryDerivedMetrics.buySharePct(250.0), 0.0)
        assertEquals(0.0, TelemetryDerivedMetrics.sellSharePct(250.0), 0.0)
        assertEquals(0.0, TelemetryDerivedMetrics.buySharePct(-250.0), 0.0)
        assertEquals(100.0, TelemetryDerivedMetrics.sellSharePct(-250.0), 0.0)

        // closedDeltaPct strictly excludes open/forming bar & respects settle margin
        val t0 = 1_700_000_000_000L
        val closedBar = candle(openTime = t0, closeTime = t0 + 299_999L, volume = 100.0, takerBuyBaseVolume = 70.0) // +40%
        val openBar = candle(openTime = t0 + 300_000L, closeTime = t0 + 599_999L, volume = 500.0, takerBuyBaseVolume = 0.0) // -100%
        assertEquals(40.0, TelemetryDerivedMetrics.closedDeltaPct(listOf(closedBar, openBar), closedBar.closeTime + 2_500L)!!, 1e-9)
        assertNull(TelemetryDerivedMetrics.closedDeltaPct(listOf(closedBar, openBar), closedBar.closeTime + 1_000L))
        assertNull(TelemetryDerivedMetrics.closedDeltaPct(emptyList(), t0 + 600_000L))

        val zeroVolClosed = candle(openTime = t0, closeTime = t0 + 299_999L, volume = 0.0, takerBuyBaseVolume = 0.0)
        assertEquals(0.0, TelemetryDerivedMetrics.closedDeltaPct(listOf(zeroVolClosed), zeroVolClosed.closeTime + 5_000L)!!, 0.0)

        // RuleJson + RuleEvaluator support CLOSED_DELTA_PCT with null/NaN safety
        val ruleJson = """
            [
              {
                "id": "closed_delta_test",
                "name": "Closed Delta Rule",
                "enabled": true,
                "timeframeFilter": "5m",
                "conditions": {
                  "all": [
                    { "type": "numeric", "field": "CLOSED_DELTA_PCT", "op": "LTE", "value": -20.0 }
                  ]
                },
                "actions": [
                  { "type": "tag_event", "tag": "SELL_PRESSURE" }
                ]
              }
            ]
        """.trimIndent()
        val parsed = RuleJson.decodeRules(ruleJson).single()
        val evaluator = RuleEvaluator()
        assertEquals("Closed Order Flow Δ%", NumericField.CLOSED_DELTA_PCT.label)
        assertTrue(evaluator.evaluate(parsed, listOf(sampleRow().copy(closedDeltaPct = -36.1))).matched)
        assertFalse(evaluator.evaluate(parsed, listOf(sampleRow().copy(closedDeltaPct = null))).matched)
        assertFalse(evaluator.evaluate(parsed, listOf(sampleRow().copy(closedDeltaPct = Double.NaN))).matched)
    }

    @Test
    fun closed5mContiguousGeometryFields_exactMath_gapNull_flatNull_andRuleNullSafety() {
        val baseOpen = 1_700_000_000_000L
        val step = TelemetryDerivedMetrics.STEP_5M_MS

        fun bar(idx: Int, open: Double, high: Double, low: Double, close: Double, shiftMs: Long = 0L): KlineCandle {
            val openTime = baseOpen + idx * step + shiftMs
            return KlineCandle(
                openTime = openTime,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = 100.0,
                closeTime = openTime + step - 1L,
                quoteVolume = 10_000.0,
                trades = 100L,
                takerBuyBaseVolume = 50.0,
                takerBuyQuoteVolume = 5_000.0
            )
        }

        // 50 contiguous closed 5m bars + 1 spiked open forming bar (must be excluded)
        val closed50 = (0 until 50).map { idx ->
            when (idx) {
                5 -> bar(idx, open = 100.0, high = 120.0, low = 80.0, close = 100.0)   // sets 50b high=120, low=80
                35 -> bar(idx, open = 100.0, high = 115.0, low = 90.0, close = 100.0)  // sets 20b high=115, low=90
                48 -> bar(idx, open = 99.0, high = 102.0, low = 98.0, close = 100.0)   // close[t-1] = 100
                49 -> bar(idx, open = 102.0, high = 106.0, low = 101.0, close = 105.0) // close[t] = 105 (open=102 to distinguish close-to-close!)
                else -> bar(idx, open = 100.0, high = 103.0, low = 97.0, close = 100.0)
            }
        }
        val formingBar = bar(50, open = 105.0, high = 999.0, low = 1.0, close = 500.0)
        val klines = closed50 + formingBar
        val capturedAtMs = closed50.last().closeTime + 5_000L

        // Exact math checks
        val srPos50 = TelemetryDerivedMetrics.closed5mSrRangePos50(klines, capturedAtMs)!!
        val distLow20 = TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(klines, capturedAtMs)!!
        val width20 = TelemetryDerivedMetrics.closed5mRangeWidth20Pct(klines, capturedAtMs)!!
        val ret1 = TelemetryDerivedMetrics.closed5mRet1Pct(klines, capturedAtMs)!!

        // (105 - 80) / (120 - 80) = 25 / 40 = 0.625
        assertEquals(0.625, srPos50, 1e-12)
        // ((105 - 90) / 105) * 100 = 14.2857142857... (divides by close[t], NOT minLow20!)
        assertEquals(((105.0 - 90.0) / 105.0) * 100.0, distLow20, 1e-12)
        // ((115 - 90) / 105) * 100 = 23.8095238095...
        assertEquals(((115.0 - 90.0) / 105.0) * 100.0, width20, 1e-12)
        // ((105 / 100) - 1) * 100 = 5.0 (close-to-close, NOT (105 - 102) / 102 = 2.941%)
        assertEquals(5.0, ret1, 1e-12)

        // Within tolerance (1_000ms) stays valid
        val slightJitter = closed50.dropLast(1) + bar(49, open = 102.0, high = 106.0, low = 101.0, close = 105.0, shiftMs = 1_000L)
        assertNotNull(TelemetryDerivedMetrics.closed5mRet1Pct(slightJitter, slightJitter.last().closeTime + 5_000L))

        // Timestamp gap between bars 10 and 11 (shift by +2_000ms -> dt > 300_000 + 1_000)
        // 50b returns null, while 20b and ret1 still compute cleanly
        val gapIn50 = closed50.mapIndexed { idx, k ->
            if (idx >= 11) k.copy(openTime = k.openTime + 2_000L, closeTime = k.closeTime + 2_000L) else k
        }
        val gap50Capture = gapIn50.last().closeTime + 5_000L
        assertNull(TelemetryDerivedMetrics.closed5mSrRangePos50(gapIn50, gap50Capture))
        assertNotNull(TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(gapIn50, gap50Capture))
        assertNotNull(TelemetryDerivedMetrics.closed5mRangeWidth20Pct(gapIn50, gap50Capture))
        assertNotNull(TelemetryDerivedMetrics.closed5mRet1Pct(gapIn50, gap50Capture))

        // Gap inside last 20 bars (between 40 and 41): 50b & 20b return null, ret1 still computes
        val gapIn20 = closed50.mapIndexed { idx, k ->
            if (idx >= 41) k.copy(openTime = k.openTime + 5_000L, closeTime = k.closeTime + 5_000L) else k
        }
        val gap20Capture = gapIn20.last().closeTime + 5_000L
        assertNull(TelemetryDerivedMetrics.closed5mSrRangePos50(gapIn20, gap20Capture))
        assertNull(TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(gapIn20, gap20Capture))
        assertNull(TelemetryDerivedMetrics.closed5mRangeWidth20Pct(gapIn20, gap20Capture))
        assertNotNull(TelemetryDerivedMetrics.closed5mRet1Pct(gapIn20, gap20Capture))

        // Gap between t-1 and t (missing 1 bar): ALL 4 return null
        val gapAtTail = closed50.dropLast(1) + bar(50, open = 102.0, high = 106.0, low = 101.0, close = 105.0)
        val gapTailCapture = gapAtTail.last().closeTime + 5_000L
        assertNull(TelemetryDerivedMetrics.closed5mSrRangePos50(gapAtTail, gapTailCapture))
        assertNull(TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(gapAtTail, gapTailCapture))
        assertNull(TelemetryDerivedMetrics.closed5mRangeWidth20Pct(gapAtTail, gapTailCapture))
        assertNull(TelemetryDerivedMetrics.closed5mRet1Pct(gapAtTail, gapTailCapture))

        // Flat range (max_high_50 == min_low_50) -> srRangePos50 returns null
        val flat50 = (0 until 50).map { idx -> bar(idx, open = 100.0, high = 100.0, low = 100.0, close = 100.0) }
        val flatCapture = flat50.last().closeTime + 5_000L
        assertNull(TelemetryDerivedMetrics.closed5mSrRangePos50(flat50, flatCapture))
        assertEquals(0.0, TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(flat50, flatCapture)!!, 1e-12)
        assertEquals(0.0, TelemetryDerivedMetrics.closed5mRangeWidth20Pct(flat50, flatCapture)!!, 1e-12)
        assertEquals(0.0, TelemetryDerivedMetrics.closed5mRet1Pct(flat50, flatCapture)!!, 1e-12)

        // Rule DSL JSON parsing & null/NaN -> false evaluation
        val rulesJson = """
            [
              {
                "id": "s2_lite_long_v1_5m",
                "name": "S2 Lite Long (5m)",
                "enabled": true,
                "timeframeFilter": "5m",
                "conditions": {
                  "all": [
                    { "type": "numeric", "field": "CLOSED_5M_SR_RANGE_POS_50", "op": "GTE", "value": 0.5 },
                    { "type": "numeric", "field": "CLOSED_5M_SR_DIST_TO_LOW_20_PCT", "op": "LTE", "value": 20.0 },
                    { "type": "numeric", "field": "RANGE_WIDTH_20_PCT", "op": "GTE", "value": 10.0 },
                    { "type": "numeric", "field": "RET_1_PCT", "op": "GT", "value": 0.0 }
                  ]
                },
                "actions": [
                  { "type": "tag_event", "tag": "S2_LITE_LONG", "trackOutcomeMinutes": 120 }
                ]
              }
            ]
        """.trimIndent()
        val parsedRule = RuleJson.decodeRules(rulesJson).single()
        val evaluator = RuleEvaluator()

        val matchingRow = sampleRow().copy(
            closed5mSrRangePos50 = srPos50,
            closed5mSrDistToLow20Pct = distLow20,
            rangeWidth20Pct = width20,
            ret1Pct = ret1
        )
        assertTrue(evaluator.evaluate(parsedRule, listOf(matchingRow)).matched)

        // Each single field null or NaN forces match = false
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(closed5mSrRangePos50 = null))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(closed5mSrDistToLow20Pct = null))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(rangeWidth20Pct = null))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(ret1Pct = null))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(closed5mSrRangePos50 = Double.NaN))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(closed5mSrDistToLow20Pct = Double.NaN))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(rangeWidth20Pct = Double.POSITIVE_INFINITY))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(matchingRow.copy(ret1Pct = Double.NEGATIVE_INFINITY))).matched)
    }

    @Test
    fun s2LiteLongRuleJson_reportsKindDiscriminatorFailure_andRoundTripsWithType() {
        val userPayloadWithKind = """
            [
              {
                "id": "s2_lite_long_v1_5m",
                "name": "S2-Lite Calm Highs + OI20 Expansion (5m)",
                "enabled": false,
                "timeframeFilter": "5m",
                "cooldownScans": 24,
                "conditions": {
                  "all": [
                    { "kind": "boolean", "field": "IS_DEAD_MARKET", "op": "IS", "value": false },
                    { "kind": "numeric", "field": "CLOSED_5M_SR_RANGE_POS_50", "op": "GT", "value": 0.9266 },
                    { "kind": "numeric", "field": "RET_1_PCT", "op": "GTE", "value": -2.892 },
                    { "kind": "numeric", "field": "RET_1_PCT", "op": "LTE", "value": 2.892 },
                    { "kind": "numeric", "field": "CLOSED_5M_SR_DIST_TO_LOW_20_PCT", "op": "GT", "value": 2.85 },
                    { "kind": "numeric", "field": "CLOSED_5M_SR_DIST_TO_LOW_20_PCT", "op": "LTE", "value": 9.777 },
                    { "kind": "numeric", "field": "RANGE_WIDTH_20_PCT", "op": "GT", "value": 3.05 },
                    { "kind": "numeric", "field": "OI_DELTA_PCT", "op": "GT", "value": 0.0 },
                    { "kind": "numeric", "field": "OI_20B_PCT", "op": "GT", "value": 0.20 }
                  ],
                  "any": []
                },
                "actions": [
                  {
                    "type": "paper_bot",
                    "side": "LONG",
                    "maxLeverage": 3,
                    "stopLossPct": 2.0,
                    "takeProfitPct": 20.0,
                    "positionRiskPct": 0.5,
                    "isolatedMarginOnly": true,
                    "exitOnContradictoryFlags": false,
                    "exitConditions": null,
                    "invalidationThreshold": 75,
                    "invalidationConfirmationScans": 2,
                    "maxDcaEntries": 1,
                    "minDcaStepPct": 0.8,
                    "dcaRiskPct": 0.5,
                    "maxHoldMinutes": 120
                  }
                ]
              }
            ]
        """.trimIndent()

        // 1) Exact payload using "kind" fails because RuleJson.classDiscriminator == "type"
        var kindError: Throwable? = null
        try {
            RuleJson.decodeRules(userPayloadWithKind)
        } catch (t: SerializationException) {
            kindError = t
        }
        assertNotNull("Expected SerializationException for 'kind' discriminator", kindError)
        println("KIND_ERROR: ${kindError!!.message}")

        // 2) Same payload with "kind" -> "type" decodes cleanly and survives full round-trip
        val validPayload = userPayloadWithKind.replace("\"kind\":", "\"type\":")
        val decoded = RuleJson.decodeRules(validPayload)
        val reencoded = RuleJson.encodeRules(decoded)
        val roundTripped = RuleJson.decodeRules(reencoded).single()

        assertEquals("s2_lite_long_v1_5m", roundTripped.id)
        assertEquals("S2-Lite Calm Highs + OI20 Expansion (5m)", roundTripped.name)
        assertFalse(roundTripped.enabled)
        assertEquals("5m", roundTripped.timeframeFilter)
        assertEquals(24, roundTripped.cooldownScans)
        assertTrue(roundTripped.conditions.any.isEmpty())
        assertEquals(9, roundTripped.conditions.all.size)

        val expectedAll = listOf(
            BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false),
            NumericCondition(NumericField.CLOSED_5M_SR_RANGE_POS_50, NumericOp.GT, 0.9266),
            NumericCondition(NumericField.RET_1_PCT, NumericOp.GTE, -2.892),
            NumericCondition(NumericField.RET_1_PCT, NumericOp.LTE, 2.892),
            NumericCondition(NumericField.CLOSED_5M_SR_DIST_TO_LOW_20_PCT, NumericOp.GT, 2.85),
            NumericCondition(NumericField.CLOSED_5M_SR_DIST_TO_LOW_20_PCT, NumericOp.LTE, 9.777),
            NumericCondition(NumericField.RANGE_WIDTH_20_PCT, NumericOp.GT, 3.05),
            NumericCondition(NumericField.OI_DELTA_PCT, NumericOp.GT, 0.0),
            NumericCondition(NumericField.OI_20B_PCT, NumericOp.GT, 0.20)
        )
        assertEquals(expectedAll, roundTripped.conditions.all)

        val bot = roundTripped.actions.single() as PaperBotAction
        assertEquals("LONG", bot.side)
        assertEquals(3, bot.maxLeverage)
        assertEquals(2.0, bot.stopLossPct, 0.0)
        assertEquals(20.0, bot.takeProfitPct, 0.0)
        assertEquals(0.5, bot.positionRiskPct, 0.0)
        assertTrue(bot.isolatedMarginOnly)
        assertFalse(bot.exitOnContradictoryFlags)
        assertNull(bot.exitConditions)
        assertEquals(75, bot.invalidationThreshold)
        assertEquals(2, bot.invalidationConfirmationScans)
        assertEquals(1, bot.maxDcaEntries)
        assertEquals(0.8, bot.minDcaStepPct, 0.0)
        assertEquals(0.5, bot.dcaRiskPct, 0.0)
        assertEquals(120, bot.maxHoldMinutes)
    }

    @Test
    fun printClosed5mParitySnapshot_forPerpRadarMlDiff() {
        val symbol = "SOLUSDT"
        val step = TelemetryDerivedMetrics.STEP_5M_MS
        // Exact UTC 5m boundary: 2026-12-22T12:00:00Z
        val startOpenMs = 1_797_940_800_000L
        val barCount = 55 // 54 strictly closed bars + 1 open forming bar

        val klines = (0 until barCount).map { idx ->
            val openTime = startOpenMs + idx * step
            val closeTime = openTime + step - 1L
            val drift = idx * 0.25 + ((idx % 7) - 3) * 0.40
            val open = 150.0 + drift
            val close = open + if (idx == 53) 1.15 else ((idx % 5) - 2) * 0.35
            val high = maxOf(open, close) + 0.80 + (idx % 4) * 0.25
            val low = minOf(open, close) - 0.70 - (idx % 3) * 0.30
            val vol = 10_000.0 + (idx % 6) * 1_500.0
            KlineCandle(
                openTime = openTime,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = vol,
                closeTime = closeTime,
                quoteVolume = vol * close,
                trades = 500L,
                takerBuyBaseVolume = vol * 0.56,
                takerBuyQuoteVolume = vol * 0.56 * close
            )
        }
        val targetClosedBar = klines[53]
        val capturedAtMs = targetClosedBar.closeTime + 5_000L // bar[54] is still open/forming

        val oiHist = klines.mapIndexed { idx, k ->
            val oi = 1_000_000.0 + idx * 2_500.0 + (idx % 5) * 400.0
            OpenInterestHistResponse(
                symbol = symbol,
                sumOpenInterest = "%.4f".format(java.util.Locale.US, oi),
                sumOpenInterestValue = "%.4f".format(java.util.Locale.US, oi * k.close),
                timestamp = k.openTime
            )
        }

        // Compute new strictly causal closed-5m geometry fields
        val c5mSrPos50 = TelemetryDerivedMetrics.closed5mSrRangePos50(klines, capturedAtMs)
        val c5mDistLow20 = TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(klines, capturedAtMs)
        val rangeWidth20 = TelemetryDerivedMetrics.closed5mRangeWidth20Pct(klines, capturedAtMs)
        val ret1 = TelemetryDerivedMetrics.closed5mRet1Pct(klines, capturedAtMs)

        // Legacy Phase 1 fields (for side-by-side comparison)
        val legacySrPos50 = TelemetryDerivedMetrics.srRangePos50(klines, capturedAtMs)
        val legacyDistLow20 = TelemetryDerivedMetrics.srDistToLow20Pct(klines, capturedAtMs)

        // Live OiFlowRegimeEngine fields (OI_DELTA_PCT, OI_20B_PCT)
        val session = SymbolSession(symbol)
        session.updateTelemetry(
            timeframe = "5m",
            livePrice = klines.last().close,
            quoteVolume24h = 250_000_000.0,
            priceChange24hPct = 2.4,
            premiumIndex = null,
            openInterestHist = oiHist,
            globalLongShort = emptyList(),
            topTraderPosition = emptyList(),
            klines = klines,
            nowMs = capturedAtMs
        )
        OiFlowRegimeEngine.seedAndAppendLiveSnapshot(
            session = session,
            liveOi = oiHist.last().oiContractsDouble,
            nowMs = capturedAtMs
        )
        val card6 = OiFlowRegimeEngine.evaluate(
            session = session,
            timeframe = "5m",
            smpeState = Card3SmpeState(),
            ofState = Card7OrderFlowRegimeState(),
            nowMs = capturedAtMs
        )

        // Reference build_causal_panel() OI formulas aligned to closed bar[53]
        val oiT = oiHist[53].oiContractsDouble
        val oiTm1 = oiHist[52].oiContractsDouble
        val oiTm20 = oiHist[33].oiContractsDouble
        val refOiDeltaPct = ((oiT / oiTm1) - 1.0) * 100.0
        val refOiDelta20Pct = ((oiT / oiTm20) - 1.0) * 100.0

        val c5mOiDeltaPct = TelemetryDerivedMetrics.closed5mOiDeltaPct(klines, oiHist, capturedAtMs)
        val c5mOiDelta20Pct = TelemetryDerivedMetrics.closed5mOiDelta20Pct(klines, oiHist, capturedAtMs)

        assertNotNull(c5mSrPos50)
        assertNotNull(c5mDistLow20)
        assertNotNull(rangeWidth20)
        assertNotNull(ret1)
        assertNotNull(c5mOiDeltaPct)
        assertNotNull(c5mOiDelta20Pct)
        assertEquals(refOiDeltaPct, c5mOiDeltaPct!!, 1e-12)
        assertEquals(refOiDelta20Pct, c5mOiDelta20Pct!!, 1e-12)

        fun fmt(v: Double?): String = v?.let { "%.8f".format(java.util.Locale.US, it) } ?: "null"

        println("=== CLOSED-5M PARITY SNAPSHOT (PerpRadarScanner vs build_causal_panel) ===")
        println("symbol=$symbol | barCloseTimeMs=${targetClosedBar.closeTime} | capturedAtMs=$capturedAtMs")
        println("  CLOSED_5M_SR_RANGE_POS_50       = ${fmt(c5mSrPos50)}   (legacy SR_RANGE_POS_50       = ${fmt(legacySrPos50)})")
        println("  CLOSED_5M_SR_DIST_TO_LOW_20_PCT = ${fmt(c5mDistLow20)}   (legacy SR_DIST_TO_LOW_20_PCT = ${fmt(legacyDistLow20)})")
        println("  RANGE_WIDTH_20_PCT              = ${fmt(rangeWidth20)}")
        println("  RET_1_PCT                       = ${fmt(ret1)}")
        println("  CLOSED_5M_OI_DELTA_PCT          = ${fmt(c5mOiDeltaPct)}   (closed-bar [t]/[t-1]-1 ref   = ${fmt(refOiDeltaPct)} | engine live = ${fmt(card6.oiDeltaPercent)})")
        println("  CLOSED_5M_OI_20B_PCT            = ${fmt(c5mOiDelta20Pct)}   (closed-bar [t]/[t-20]-1 ref  = ${fmt(refOiDelta20Pct)} | engine 19-int = ${fmt(card6.oiDelta20Pct)})")
        println(
            "CSV: symbol,barCloseTimeMs,sr_range_pos_50,sr_dist_to_low_20_pct,range_width_20_pct,ret_1_pct,oi_delta_pct,oi_delta_20_pct"
        )
        println(
            "ROW: $symbol,${targetClosedBar.closeTime},${fmt(c5mSrPos50)},${fmt(c5mDistLow20)},${fmt(rangeWidth20)},${fmt(ret1)},${fmt(c5mOiDeltaPct)},${fmt(c5mOiDelta20Pct)}"
        )
    }

    @Test
    fun closed5mOiDeltas_exact20Interval_backwardAsof_gapNull_andRuleNullSafety() {
        val baseOpen = 1_700_000_000_000L
        val step = TelemetryDerivedMetrics.STEP_5M_MS
        val klines = (0 until 22).map { idx ->
            val openTime = baseOpen + idx * step
            candle(openTime = openTime, closeTime = openTime + step - 1L)
        }
        // 21 strictly closed bars [0..20] + 1 open forming bar [21]
        val capturedAtMs = klines[20].closeTime + 5_000L

        val oiHist = (0 until 22).map { idx ->
            val oi = when (idx) {
                0 -> 100.0   // t-20
                1 -> 125.0   // t-19 (must NOT be used for 20-interval span!)
                19 -> 200.0  // t-1
                20 -> 210.0  // t
                21 -> 999.0  // future OI after bar[20].closeTime (must be ignored!)
                else -> 150.0
            }
            OpenInterestHistResponse(
                symbol = "BTCUSDT",
                sumOpenInterest = oi.toString(),
                timestamp = klines[idx].openTime
            )
        }

        // Exact 1-interval: ((210 / 200) - 1) * 100 = 5.0
        assertEquals(5.0, TelemetryDerivedMetrics.closed5mOiDeltaPct(klines, oiHist, capturedAtMs)!!, 1e-12)
        // Exact 20-interval: ((210 / 100) - 1) * 100 = 110.0 (NOT ((210 / 125) - 1) * 100 = 68.0!)
        assertEquals(110.0, TelemetryDerivedMetrics.closed5mOiDelta20Pct(klines, oiHist, capturedAtMs)!!, 1e-12)

        // Future OI timestamp strictly after bar[20].closeTime (even 1ms after) must be ignored
        val withFutureSpike = oiHist + OpenInterestHistResponse(
            symbol = "BTCUSDT",
            sumOpenInterest = "999999.0",
            timestamp = klines[20].closeTime + 1L
        )
        assertEquals(5.0, TelemetryDerivedMetrics.closed5mOiDeltaPct(klines, withFutureSpike, capturedAtMs)!!, 1e-12)
        assertEquals(110.0, TelemetryDerivedMetrics.closed5mOiDelta20Pct(klines, withFutureSpike, capturedAtMs)!!, 1e-12)

        // Insufficient bars: 20 closed bars -> 1-interval valid, 20-interval returns null
        assertNotNull(TelemetryDerivedMetrics.closed5mOiDeltaPct(klines.take(20), oiHist, klines[19].closeTime + 5_000L))
        assertNull(TelemetryDerivedMetrics.closed5mOiDelta20Pct(klines.take(20), oiHist, klines[19].closeTime + 5_000L))
        assertNull(TelemetryDerivedMetrics.closed5mOiDeltaPct(klines.take(1), oiHist, klines[0].closeTime + 5_000L))

        // Timestamp gap inside last 20 intervals -> 20b returns null while 1-interval stays valid
        val gappedIn20 = klines.mapIndexed { idx, k ->
            if (idx >= 5) k.copy(openTime = k.openTime + 2_000L, closeTime = k.closeTime + 2_000L) else k
        }
        val gappedCapture = gappedIn20[20].closeTime + 5_000L
        assertNull(TelemetryDerivedMetrics.closed5mOiDelta20Pct(gappedIn20, oiHist, gappedCapture))
        assertNotNull(TelemetryDerivedMetrics.closed5mOiDeltaPct(gappedIn20, oiHist, gappedCapture))

        // Missing or <= 0 / NaN OI -> returns null (never coerced to 0.0)
        assertNull(TelemetryDerivedMetrics.closed5mOiDeltaPct(klines, emptyList(), capturedAtMs))
        val badPrevOi = oiHist.map { p ->
            when (p.timestamp) {
                klines[19].openTime -> p.copy(sumOpenInterest = "0.0")
                klines[0].openTime -> p.copy(sumOpenInterest = "NaN")
                else -> p
            }
        }
        assertNull(TelemetryDerivedMetrics.closed5mOiDeltaPct(klines, badPrevOi, capturedAtMs))
        assertNull(TelemetryDerivedMetrics.closed5mOiDelta20Pct(klines, badPrevOi, capturedAtMs))

        // RuleJson + RuleEvaluator null/NaN safety for both fields
        val rulesJson = """
            [
              {
                "id": "closed_5m_oi_test",
                "name": "Closed 5m OI Rule",
                "enabled": true,
                "timeframeFilter": "5m",
                "conditions": {
                  "all": [
                    { "type": "numeric", "field": "CLOSED_5M_OI_DELTA_PCT", "op": "GT", "value": 0.0 },
                    { "type": "numeric", "field": "CLOSED_5M_OI_20B_PCT", "op": "GT", "value": 0.2 }
                  ]
                },
                "actions": [
                  { "type": "tag_event", "tag": "OI_5M" }
                ]
              }
            ]
        """.trimIndent()
        val parsed = RuleJson.decodeRules(rulesJson).single()
        val evaluator = RuleEvaluator()
        val okRow = sampleRow().copy(closed5mOiDeltaPct = 0.256, closed5mOiDelta20Pct = 4.614)
        assertTrue(evaluator.evaluate(parsed, listOf(okRow)).matched)
        assertFalse(evaluator.evaluate(parsed, listOf(okRow.copy(closed5mOiDeltaPct = null))).matched)
        assertFalse(evaluator.evaluate(parsed, listOf(okRow.copy(closed5mOiDelta20Pct = null))).matched)
        assertFalse(evaluator.evaluate(parsed, listOf(okRow.copy(closed5mOiDeltaPct = Double.NaN))).matched)
        assertFalse(evaluator.evaluate(parsed, listOf(okRow.copy(closed5mOiDelta20Pct = Double.POSITIVE_INFINITY))).matched)
    }
}
