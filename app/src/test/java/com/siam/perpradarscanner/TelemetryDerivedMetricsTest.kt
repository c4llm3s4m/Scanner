package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.OiDeltaStreakTracker
import com.siam.perpradarscanner.data.engine.OrderFlowWyckoffEngine
import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.SymbolWindowHistory
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryExtractor
import com.siam.perpradarscanner.data.rule.TelemetryRule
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
}
