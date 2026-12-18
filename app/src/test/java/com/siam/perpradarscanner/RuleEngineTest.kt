package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanField
import com.siam.perpradarscanner.data.rule.BooleanOp
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumField
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.RuleSkipReason
import com.siam.perpradarscanner.data.rule.RuleSkipTracker
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryExtractor
import com.siam.perpradarscanner.data.rule.TelemetryHistoryBuffer
import com.siam.perpradarscanner.data.rule.TelemetryRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    private fun sampleRow(
        symbol: String = "BTCUSDT",
        timeframe: String = "5m",
        livePrice: Double = 65000.0,
        struct: Int = 78,
        tact: Int = 72,
        inv: Int = 74,
        crowd: Int = 25,
        trade: Int = 82,
        oiDeltaPct: Double = 1.2,
        oi20bPct: Double = 2.4,
        smpeRatio: Double = 1.45,
        deltaPct: Double = 15.0,
        effortRatio: Double = 1.6,
        volScale: Double = 1.0,
        rawIntensity: Double = 1.8,
        latestMovePct: Double = 1.1,
        isDeadMarket: Boolean = false,
        change24hPct: Double = 4.2,
        quoteVol24h: Double = 1_500_000_000.0,
        confirmedStage: String = "EARLY BULL",
        bearSubStage: BearSubStage = BearSubStage.NONE,
        oiRegime: String = "NEW LONGS",
        oi20bRegime: String = "NEW LONG EXPANSION",
        flowRegime: String = "EXPANSIVE BUYING",
        consensus: String = "STRONG BULLISH CONTINUATION",
        intent: String = "AGGRESSIVE ACCUMULATION",
        tradeabilityTier: String = "PREMIUM",
        isCleanBull: Boolean = true,
        isCleanBear: Boolean = false,
        isAPlusLong: Boolean = false,
        isAPlusShort: Boolean = false,
        isNearEarlyBull: Boolean = false,
        isChoppy: Boolean = false,
        isLeveragedStandoff: Boolean = false,
        warningFlags: List<WarningFlag> = emptyList(),
        updatedAtMs: Long = 1_000L
    ): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = timeframe,
        livePrice = livePrice,
        activeCandleOpen = livePrice * 0.99,
        priceChange24hPct = change24hPct,
        quoteVolume24h = quoteVol24h,
        isPinned = false,
        card3 = Card3SmpeState(capitalRatio = smpeRatio),
        card6 = Card6OiFlowRegimeState(
            activeRegime = oiRegime,
            oiDeltaPercent = oiDeltaPct,
            oiDelta20Pct = oi20bPct,
            oiRegime20 = oi20bRegime
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = flowRegime,
            deltaPct = deltaPct,
            debugState = WyckoffDebugState(effortRatio = effortRatio)
        ),
        card8 = Card8FlowConsensusState(
            structuralDirectionScore = struct,
            tacticalDirectionScore = tact,
            inventoryScore = inv,
            crowdingRiskScore = crowd,
            tradeabilityScore = trade,
            tradeabilityTier = tradeabilityTier,
            campaignStage = confirmedStage,
            intentState = intent,
            consensusState = consensus,
            isLeveragedStandoff = isLeveragedStandoff
        ),
        valtState = ValtVolatilityState(
            volScaleFactor = volScale,
            rawIntensityYardstick = rawIntensity,
            latestRawMovePct = latestMovePct,
            isDeadMarket = isDeadMarket
        ),
        confirmedStage = confirmedStage,
        confirmedBearSubStage = bearSubStage,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = warningFlags,
        isChoppy = isChoppy,
        cleanBullChecklist = CleanGateChecklist(isClean = isCleanBull),
        cleanBearChecklist = CleanGateChecklist(isClean = isCleanBear),
        isAPlusLongSignal = isAPlusLong,
        isAPlusShortSignal = isAPlusShort,
        isNearEarlyBull = isNearEarlyBull,
        updatedAtMs = updatedAtMs
    )

    @Test
    fun telemetryExtractor_readsAllCatalogFieldsAccurately() {
        val row = sampleRow(
            flowRegime = "SHORT TRAP",
            bearSubStage = BearSubStage.EARLY_BEAR,
            isAPlusLong = true,
            isLeveragedStandoff = true,
            warningFlags = listOf(WarningFlag.LONG_TRAP, WarningFlag.SQUEEZE_RISK)
        )

        assertEquals(65000.0, TelemetryExtractor.readNumeric(row, NumericField.LIVE_PRICE), 1e-9)
        assertEquals(78.0, TelemetryExtractor.readNumeric(row, NumericField.STRUCT), 1e-9)
        assertEquals(72.0, TelemetryExtractor.readNumeric(row, NumericField.TACT), 1e-9)
        assertEquals(74.0, TelemetryExtractor.readNumeric(row, NumericField.INV), 1e-9)
        assertEquals(25.0, TelemetryExtractor.readNumeric(row, NumericField.CROWD), 1e-9)
        assertEquals(82.0, TelemetryExtractor.readNumeric(row, NumericField.TRADE), 1e-9)
        assertEquals(1.2, TelemetryExtractor.readNumeric(row, NumericField.OI_DELTA_PCT), 1e-9)
        assertEquals(2.4, TelemetryExtractor.readNumeric(row, NumericField.OI_20B_PCT), 1e-9)
        assertEquals(1.45, TelemetryExtractor.readNumeric(row, NumericField.SMPE_RATIO), 1e-9)
        assertEquals(15.0, TelemetryExtractor.readNumeric(row, NumericField.DELTA_PCT), 1e-9)
        assertEquals(1.6, TelemetryExtractor.readNumeric(row, NumericField.EFFORT_RATIO), 1e-9)
        assertEquals(1.0, TelemetryExtractor.readNumeric(row, NumericField.VOL_SCALE), 1e-9)
        assertEquals(1.8, TelemetryExtractor.readNumeric(row, NumericField.RAW_INTENSITY), 1e-9)
        assertEquals(1.1, TelemetryExtractor.readNumeric(row, NumericField.LATEST_MOVE_PCT), 1e-9)
        assertEquals(4.2, TelemetryExtractor.readNumeric(row, NumericField.CHANGE_24H_PCT), 1e-9)
        assertEquals(1_500_000_000.0, TelemetryExtractor.readNumeric(row, NumericField.QUOTE_VOL_24H), 1e-9)

        assertEquals("EARLY BULL", TelemetryExtractor.readEnum(row, EnumField.CONFIRMED_STAGE))
        assertEquals("EARLY_BEAR", TelemetryExtractor.readEnum(row, EnumField.BEAR_SUB_STAGE))
        assertEquals("NEW LONGS", TelemetryExtractor.readEnum(row, EnumField.OI_REGIME))
        assertEquals("NEW LONG EXPANSION", TelemetryExtractor.readEnum(row, EnumField.OI_20B_REGIME))
        assertEquals("SHORT TRAP", TelemetryExtractor.readEnum(row, EnumField.FLOW_REGIME))
        assertEquals("STRONG BULLISH CONTINUATION", TelemetryExtractor.readEnum(row, EnumField.CONSENSUS))
        assertEquals("AGGRESSIVE ACCUMULATION", TelemetryExtractor.readEnum(row, EnumField.INTENT))
        assertEquals("PREMIUM", TelemetryExtractor.readEnum(row, EnumField.TRADEABILITY_TIER))

        assertTrue(TelemetryExtractor.readBoolean(row, BooleanField.IS_CLEAN_BULL))
        assertFalse(TelemetryExtractor.readBoolean(row, BooleanField.IS_CLEAN_BEAR))
        assertTrue(TelemetryExtractor.readBoolean(row, BooleanField.IS_A_PLUS_LONG))
        assertFalse(TelemetryExtractor.readBoolean(row, BooleanField.IS_A_PLUS_SHORT))
        assertFalse(TelemetryExtractor.readBoolean(row, BooleanField.IS_NEAR_EARLY_BULL))
        assertFalse(TelemetryExtractor.readBoolean(row, BooleanField.IS_CHOPPY))
        assertFalse(TelemetryExtractor.readBoolean(row, BooleanField.IS_DEAD_MARKET))
        assertTrue(TelemetryExtractor.readBoolean(row, BooleanField.LONG_TRAP))
        assertTrue(TelemetryExtractor.readBoolean(row, BooleanField.SHORT_TRAP))
        assertTrue(TelemetryExtractor.readBoolean(row, BooleanField.LEVERAGED_STANDOFF))
        assertTrue(TelemetryExtractor.readBoolean(row, BooleanField.SQUEEZE_RISK))
    }

    @Test
    fun historyBuffer_keepsMax10SnapshotsChronologically_andSupportsLookback() {
        val buffer = TelemetryHistoryBuffer()

        for (i in 1..12) {
            buffer.record(sampleRow(symbol = "ETHUSDT", timeframe = "15m", livePrice = 3000.0 + i, updatedAtMs = i * 1000L))
        }
        buffer.record(sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 2999.0))

        val eth15mHistory = buffer.history("ETHUSDT", "15m")
        assertEquals(TelemetryHistoryBuffer.MAX_HISTORY_SCANS, eth15mHistory.size)
        assertEquals(3003.0, eth15mHistory.first().livePrice, 1e-9)
        assertEquals(3012.0, eth15mHistory.last().livePrice, 1e-9)

        assertEquals(3012.0, buffer.latest("ETHUSDT", "15m")?.livePrice ?: 0.0, 1e-9)
        assertEquals(3012.0, buffer.scansAgo("ETHUSDT", "15m", 0)?.livePrice ?: 0.0, 1e-9)
        assertEquals(3011.0, buffer.scansAgo("ETHUSDT", "15m", 1)?.livePrice ?: 0.0, 1e-9)
        assertEquals(3003.0, buffer.scansAgo("ETHUSDT", "15m", 9)?.livePrice ?: 0.0, 1e-9)
        assertNull(buffer.scansAgo("ETHUSDT", "15m", 10))
        assertNull(buffer.scansAgo("ETHUSDT", "15m", -1))

        assertEquals(1, buffer.history("ETHUSDT", "5m").size)

        buffer.clear()
        assertTrue(buffer.history("ETHUSDT", "15m").isEmpty())
    }

    @Test
    fun ruleEvaluator_evaluatesNumericThresholdsAndDeltaLookbacks() {
        val evaluator = RuleEvaluator()
        val s0 = sampleRow(struct = 60, oi20bPct = 0.5, trade = 80, updatedAtMs = 1000L)
        val s1 = sampleRow(struct = 68, oi20bPct = 1.2, trade = 80, updatedAtMs = 2000L)
        val s2 = sampleRow(struct = 76, oi20bPct = 2.1, trade = 80, updatedAtMs = 3000L)

        val rule = TelemetryRule(
            id = "delta-oi-rule",
            name = "Struct & OI Surge",
            cooldownScans = 0,
            conditions = ConditionGroup(
                all = listOf(
                    NumericCondition(NumericField.STRUCT, NumericOp.DELTA_GTE, 15.0, lookbackScans = 2),
                    NumericCondition(NumericField.OI_20B_PCT, NumericOp.GTE, 2.0),
                    NumericCondition(NumericField.TRADE, NumericOp.EQ, 80.0),
                    NumericCondition(NumericField.CROWD, NumericOp.LT, 30.0)
                )
            ),
            actions = listOf(
                AlertAction(title = "Struct & OI Surge", priority = "HIGH"),
                RecordEventAction(tag = "SURGE", includeHistoryScans = 5)
            )
        )

        // Insufficient history for lookback=2
        assertFalse(evaluator.evaluate(rule, listOf(s1, s2)).matched)

        // Full 3-snapshot history passes (+16 struct over 2 scans)
        val result = evaluator.evaluate(rule, listOf(s0, s1, s2))
        assertTrue(result.matched)
        assertFalse(result.suppressedByCooldown)
        assertEquals(2, result.actionsToTrigger.size)

        // DELTA_LTE negative delta check
        val coolingRule = TelemetryRule(
            id = "crowd-drop",
            name = "Crowding Cooling",
            conditions = ConditionGroup(
                all = listOf(
                    NumericCondition(NumericField.CROWD, NumericOp.DELTA_LTE, -10.0, lookbackScans = 1)
                )
            ),
            actions = listOf(TagEventAction(tag = "COOLING"))
        )
        val highCrowd = sampleRow(crowd = 45)
        val lowCrowd = sampleRow(crowd = 32)
        assertTrue(evaluator.evaluate(coolingRule, listOf(highCrowd, lowCrowd)).matched)
        assertFalse(evaluator.evaluate(coolingRule, listOf(lowCrowd, highCrowd)).matched)
    }

    @Test
    fun ruleEvaluator_evaluatesEnumAndBooleanTransitions_andAllAnyGroups() {
        val evaluator = RuleEvaluator()
        val prev = sampleRow(
            confirmedStage = "RANGEBOUND / ROTATION",
            oiRegime = "NEUTRAL",
            isCleanBull = false,
            isAPlusLong = false,
            crowd = 42
        )
        val curr = sampleRow(
            confirmedStage = "EARLY BULL",
            oiRegime = "NEW LONGS",
            isCleanBull = true,
            isAPlusLong = true,
            crowd = 28
        )

        val transitionRule = TelemetryRule(
            id = "early-bull-transition",
            name = "Clean Bull Breakout",
            timeframeFilter = "5m",
            conditions = ConditionGroup(
                all = listOf(
                    EnumCondition(
                        field = EnumField.CONFIRMED_STAGE,
                        op = EnumOp.CHANGED_FROM_TO,
                        fromValue = "RANGEBOUND / ROTATION",
                        value = "EARLY BULL",
                        lookbackScans = 1
                    ),
                    EnumCondition(
                        field = EnumField.OI_REGIME,
                        op = EnumOp.BECAME,
                        value = "NEW LONGS",
                        lookbackScans = 1
                    ),
                    BooleanCondition(
                        field = BooleanField.IS_CLEAN_BULL,
                        op = BooleanOp.BECAME,
                        value = true,
                        lookbackScans = 1
                    )
                ),
                any = listOf(
                    BooleanCondition(BooleanField.IS_A_PLUS_LONG, BooleanOp.IS, true),
                    NumericCondition(NumericField.TRADE, NumericOp.GTE, 90.0)
                )
            ),
            actions = listOf(AlertAction("Clean Bull Breakout"))
        )

        val matched = evaluator.evaluate(transitionRule, listOf(prev, curr))
        assertTrue(matched.matched)
        assertEquals(4, matched.matchedConditionsSummary.size)

        // Timeframe filter mismatch skips rule
        val wrongTf = curr.copy(timeframe = "1h")
        assertFalse(evaluator.evaluate(transitionRule, listOf(prev, wrongTf)).matched)

        // Disabled rule never matches
        assertFalse(evaluator.evaluate(transitionRule.copy(enabled = false), listOf(prev, curr)).matched)

        // Any-group fails when neither branch holds
        val nonAPlusCurr = curr.copy(isAPlusLongSignal = false)
        assertFalse(evaluator.evaluate(transitionRule, listOf(prev, nonAPlusCurr)).matched)
    }

    @Test
    fun ruleEvaluator_enforcesPerRuleSymbolTimeframeCooldown() {
        val evaluator = RuleEvaluator()
        val rule = TelemetryRule(
            id = "clean-bull-alert",
            name = "Clean Bull",
            cooldownScans = 3,
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_CLEAN_BULL, BooleanOp.IS, true))
            ),
            actions = listOf(AlertAction("Clean Bull"))
        )
        val btc5m = listOf(sampleRow(symbol = "BTCUSDT", timeframe = "5m", isCleanBull = true))
        val eth5m = listOf(sampleRow(symbol = "ETHUSDT", timeframe = "5m", isCleanBull = true))

        // Scan 1 fires
        val r1 = evaluator.evaluate(rule, btc5m)
        assertTrue(r1.matched)
        assertFalse(r1.suppressedByCooldown)
        assertEquals(1, r1.actionsToTrigger.size)

        // Different symbol is NOT affected by BTCUSDT cooldown
        val eth1 = evaluator.evaluate(rule, eth5m)
        assertTrue(eth1.matched)
        assertFalse(eth1.suppressedByCooldown)
        assertEquals(1, eth1.actionsToTrigger.size)

        // Scans 2, 3, 4 on BTCUSDT 5m are suppressed
        repeat(3) {
            val suppressed = evaluator.evaluate(rule, btc5m)
            assertTrue(suppressed.matched)
            assertTrue(suppressed.suppressedByCooldown)
            assertTrue(suppressed.actionsToTrigger.isEmpty())
        }

        // Scan 5 fires again once 3-scan cooldown completes
        val r5 = evaluator.evaluate(rule, btc5m)
        assertTrue(r5.matched)
        assertFalse(r5.suppressedByCooldown)
        assertEquals(1, r5.actionsToTrigger.size)

        evaluator.clearCooldowns()
        val afterClear = evaluator.evaluate(rule, btc5m)
        assertFalse(afterClear.suppressedByCooldown)
    }

    @Test
    fun paperBotAction_enforcesHardLeverageSlPositionRiskAndIsolatedMarginLimits() {
        val unsafeHigh = PaperBotAction(
            side = " long ",
            maxLeverage = 25,
            stopLossPct = 0.1,
            takeProfitPct = 4.0,
            positionRiskPct = 5.0
        )
        assertEquals("LONG", unsafeHigh.side)
        assertEquals(PaperBotAction.MAX_LEVERAGE, unsafeHigh.maxLeverage)
        assertEquals(PaperBotAction.MIN_SL_PCT, unsafeHigh.stopLossPct, 1e-9)
        assertEquals(PaperBotAction.MAX_POSITION_RISK_PCT, unsafeHigh.positionRiskPct, 1e-9)
        assertTrue(unsafeHigh.isolatedMarginOnly)

        val excessiveSl = unsafeHigh.copy(
            side = "short",
            maxLeverage = 0,
            stopLossPct = 50.0,
            positionRiskPct = 0.01
        )
        assertEquals("SHORT", excessiveSl.side)
        assertEquals(1, excessiveSl.maxLeverage)
        assertEquals(PaperBotAction.MAX_SL_PCT, excessiveSl.stopLossPct, 1e-9)
        assertEquals(PaperBotAction.MIN_POSITION_RISK_PCT, excessiveSl.positionRiskPct, 1e-9)
        assertTrue(excessiveSl.isolatedMarginOnly)
    }

    @Test
    fun historyBuffer_retains30ScanExtendedContext_andComputesBatchMarketContext() {
        val buffer = TelemetryHistoryBuffer()
        for (i in 1..35) {
            buffer.record(
                sampleRow(
                    symbol = "ETHUSDT",
                    timeframe = "15m",
                    livePrice = 3000.0 + i,
                    updatedAtMs = i * 60_000L
                )
            )
        }

        // Rule evaluation window remains strictly capped at 10
        assertEquals(TelemetryHistoryBuffer.MAX_HISTORY_SCANS, buffer.history("ETHUSDT", "15m").size)
        assertNull(buffer.scansAgo("ETHUSDT", "15m", 10))

        // Extended pattern context retains up to 30 chronological scans
        val ext = buffer.extendedHistory("ETHUSDT", "15m")
        assertEquals(TelemetryHistoryBuffer.EXTENDED_HISTORY_SCANS, ext.size)
        assertEquals(3006.0, ext.first().livePrice, 1e-9)
        assertEquals(3035.0, ext.last().livePrice, 1e-9)
        assertEquals(15, buffer.extendedHistory("ETHUSDT", "15m", maxScans = 15).size)

        val btc = sampleRow(
            symbol = "BTCUSDT",
            timeframe = "15m",
            livePrice = 67000.0,
            trade = 85,
            crowd = 22,
            volScale = 1.25,
            change24hPct = 3.5,
            confirmedStage = "EARLY BULL",
            oiRegime = "NEW LONGS",
            flowRegime = "EXPANSIVE BUYING",
            isAPlusLong = true,
            updatedAtMs = 2_000_000L
        ).let {
            it.copy(card6 = it.card6.copy(fundingRatePct = 0.012))
        }
        val sol = sampleRow(
            symbol = "SOLUSDT",
            timeframe = "15m",
            livePrice = 150.0,
            trade = 45,
            crowd = 60,
            volScale = 0.75,
            isDeadMarket = true,
            change24hPct = -2.0,
            confirmedStage = "DISTRIBUTION",
            warningFlags = listOf(WarningFlag.SQUEEZE_RISK, WarningFlag.DEAD_MARKET),
            updatedAtMs = 2_000_000L
        )
        val xrp = sampleRow(
            symbol = "XRPUSDT",
            timeframe = "15m",
            livePrice = 0.65,
            trade = 65,
            crowd = 38,
            volScale = 1.0,
            change24hPct = 1.0,
            confirmedStage = "RANGEBOUND / ROTATION",
            isChoppy = true,
            isLeveragedStandoff = true,
            updatedAtMs = 2_000_000L
        )

        val byTf = buffer.recordBatchMarketContext(listOf(btc, sol, xrp))
        val ctx = byTf["15m"]!!
        assertEquals(ctx, buffer.latestMarketContext("15m"))
        assertEquals(3, ctx.universeSize)
        assertEquals(1, ctx.deadMarketCount)
        assertEquals(1, ctx.choppyCount)
        assertEquals(1, ctx.bullStageCount)
        assertEquals(1, ctx.bearStageCount)
        assertEquals(1, ctx.rotationStageCount)
        assertEquals(1, ctx.aPlusLongCount)
        assertEquals(0, ctx.aPlusShortCount)
        assertEquals(1, ctx.squeezeRiskCount)
        assertEquals(1, ctx.leveragedStandoffCount)
        assertEquals(65, ctx.medianTradeability)
        assertEquals(38, ctx.medianCrowding)
        assertEquals(1.0, ctx.medianVolScale, 1e-9)
        assertEquals(67000.0, ctx.btcLivePrice ?: 0.0, 1e-9)
        assertEquals("EARLY BULL", ctx.btcConfirmedStage)
        assertEquals("EXPANSIVE BUYING", ctx.btcFlowRegime)
        assertEquals("NEW LONGS", ctx.btcOiRegime)
        assertEquals(0.012, ctx.btcFundingRatePct ?: 0.0, 1e-9)
    }

    @Test
    fun ruleEvaluator_andSkipTracker_distinguishTimeframeMismatchVsConditionSkips() {
        val evaluator = RuleEvaluator()
        val tracker = RuleSkipTracker()

        val rule1m = TelemetryRule(
            id = "probe_1m",
            name = "Probe 1m",
            enabled = true,
            timeframeFilter = "1m",
            cooldownScans = 2,
            conditions = ConditionGroup(
                all = listOf(NumericCondition(NumericField.TRADE, NumericOp.GTE, 80.0))
            ),
            actions = listOf(TagEventAction(tag = "PROBE_1M", trackOutcomeMinutes = 30))
        )

        val row5mMatch = sampleRow(symbol = "BTCUSDT", timeframe = "5m", trade = 90)
        val tfMismatch = evaluator.evaluate(rule1m, listOf(row5mMatch))
        assertFalse(tfMismatch.matched)
        assertEquals(RuleSkipReason.TIMEFRAME_MISMATCH, tfMismatch.skipReason)
        tracker.record(tfMismatch)

        val row1mLowTrade = sampleRow(symbol = "BTCUSDT", timeframe = "1m", trade = 40)
        val condSkip = evaluator.evaluate(rule1m, listOf(row1mLowTrade))
        assertFalse(condSkip.matched)
        assertEquals(RuleSkipReason.CONDITIONS_NOT_MET, condSkip.skipReason)
        tracker.record(condSkip)

        val row1mHighTrade = sampleRow(symbol = "BTCUSDT", timeframe = "1m", trade = 90)
        val matched = evaluator.evaluate(rule1m, listOf(row1mHighTrade))
        assertTrue(matched.matched)
        assertEquals(RuleSkipReason.NONE, matched.skipReason)
        tracker.record(matched)

        val cooldownSuppressed = evaluator.evaluate(rule1m, listOf(row1mHighTrade))
        assertTrue(cooldownSuppressed.matched)
        assertTrue(cooldownSuppressed.suppressedByCooldown)
        assertEquals(RuleSkipReason.COOLDOWN_ACTIVE, cooldownSuppressed.skipReason)
        tracker.record(cooldownSuppressed)

        val stats = tracker.snapshot().getValue("probe_1m")
        assertEquals(1L, stats.skippedByTimeframe)
        assertEquals(1L, stats.skippedByCondition)

        tracker.removeRule("probe_1m")
        assertTrue(tracker.snapshot().isEmpty())
    }
}
