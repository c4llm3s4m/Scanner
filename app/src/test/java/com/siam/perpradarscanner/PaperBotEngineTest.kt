package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.data.network.ExchangeInfoCache
import com.siam.perpradarscanner.data.network.SymbolTradingRules
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanField
import com.siam.perpradarscanner.data.rule.BooleanOp
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumField
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.ExitReason
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.RuleStore
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PaperBotEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleRow(
        symbol: String = "ETHUSDT",
        timeframe: String = "5m",
        livePrice: Double = 100.0,
        stage: String = "DISTRIBUTION",
        oiRegime: String = "LONG EXIT",
        flowRegime: String = "EXPANSIVE SELLING",
        tradeability: Int = 65,
        crowd: Int = 55,
        change24hPct: Double = 22.0,
        isDeadMarket: Boolean = false,
        warningFlags: List<WarningFlag> = emptyList(),
        isLeveragedStandoff: Boolean = false,
        isAPlusLongSignal: Boolean = false,
        isAPlusShortSignal: Boolean = false,
        updatedAtMs: Long = 1_000_000L
    ): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = timeframe,
        livePrice = livePrice,
        activeCandleOpen = livePrice * 0.99,
        priceChange24hPct = change24hPct,
        quoteVolume24h = 250_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(capitalRatio = 1.2),
        card6 = Card6OiFlowRegimeState(
            activeRegime = oiRegime,
            oiDeltaPercent = -0.8,
            oiDelta20Pct = -1.5,
            oiRegime20 = "LONG EXIT"
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = flowRegime,
            deltaPct = -8.0,
            debugState = WyckoffDebugState(effortRatio = 1.3)
        ),
        card8 = Card8FlowConsensusState(
            isLeveragedStandoff = isLeveragedStandoff,
            structuralDirectionScore = 42,
            tacticalDirectionScore = 38,
            inventoryScore = 44,
            crowdingRiskScore = crowd,
            tradeabilityScore = tradeability,
            tradeabilityTier = "GOOD",
            campaignStage = stage
        ),
        valtState = ValtVolatilityState(
            volScaleFactor = if (isDeadMarket) 0.5 else 1.0,
            rawIntensityYardstick = 1.4,
            latestRawMovePct = 0.9,
            isDeadMarket = isDeadMarket
        ),
        confirmedStage = stage,
        confirmedBearSubStage = BearSubStage.NONE,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = warningFlags,
        isChoppy = false,
        cleanBullChecklist = CleanGateChecklist(isClean = false),
        cleanBearChecklist = CleanGateChecklist(isClean = false),
        isAPlusLongSignal = isAPlusLongSignal,
        isAPlusShortSignal = isAPlusShortSignal,
        isNearEarlyBull = false,
        updatedAtMs = updatedAtMs
    )

    @Test
    fun openPosition_enforcesIsolatedSizingCap_andHardLeverageClamping() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        assertEquals(PaperBotEngine.INITIAL_EQUITY_USD, engine.virtualEquityUsd.value, 1e-9)

        // Malicious JSON attempting 25x leverage, 0.1% SL, 10% risk, cross margin
        val maliciousRuleJson = """
            [
              {
                "id": "rule_clamped",
                "name": "Clamped Bot Rule",
                "enabled": true,
                "conditions": {
                  "all": [{"type": "boolean", "field": "IS_DEAD_MARKET", "op": "IS", "value": false}]
                },
                "actions": [
                  {
                    "type": "paper_bot",
                    "side": "long",
                    "maxLeverage": 25,
                    "stopLossPct": 0.1,
                    "takeProfitPct": 4.0,
                    "positionRiskPct": 10.0,
                    "isolatedMarginOnly": false
                  }
                ]
              }
            ]
        """.trimIndent()
        val rule = RuleJson.decodeRules(maliciousRuleJson).first()
        val action = rule.actions.first() as PaperBotAction

        val pos = engine.openPosition(rule, action, sampleRow(symbol = "BTCUSDT", livePrice = 100.0))
        assertNotNull(pos)
        requireNotNull(pos)

        assertEquals("LONG", pos.side)
        assertEquals(PaperBotAction.MAX_LEVERAGE, pos.leverage) // 5x hard cap
        assertTrue(pos.isolatedMarginOnly)
        assertEquals(PaperBotAction.MIN_SL_PCT, pos.stopLossPct, 1e-9) // 0.5% min SL
        // Default disableDca = true -> effectiveMaxDcaEntries = 1 -> perTrancheMaxMargin = 1000 * 25% / 1 = $250
        assertEquals(1, pos.maxDcaEntries)
        assertEquals(250.0, pos.marginUsd, 1e-9)
        assertEquals(1250.0, pos.notionalUsd, 1e-9)
        assertEquals(99.5, pos.stopLossPrice, 1e-9)
        assertEquals(104.0, pos.takeProfitPrice, 1e-9)
        assertEquals(750.0, engine.virtualEquityUsd.value, 1e-9)

        // Duplicate (ruleId, symbol, timeframe) at same price must be blocked
        val duplicate = engine.openPosition(rule, action, sampleRow(symbol = "BTCUSDT", livePrice = 100.0))
        assertNull(duplicate)

        // Uncapped smaller margin case uses totalAccountEquity ($750 free + $250 open = $1,000):
        // $1,000 * 0.5% / 5% = $100 (< $250 cap)
        val smallerAction = PaperBotAction(
            side = "SHORT",
            maxLeverage = 2,
            stopLossPct = 5.0,
            takeProfitPct = 10.0,
            positionRiskPct = 0.5
        )
        val pos2 = engine.openPosition(rule, smallerAction, sampleRow(symbol = "SOLUSDT", livePrice = 200.0))
        assertNotNull(pos2)
        requireNotNull(pos2)
        assertEquals(100.0, pos2.marginUsd, 1e-9)
        assertEquals(200.0, pos2.notionalUsd, 1e-9)
        assertEquals(210.0, pos2.stopLossPrice, 1e-9)
        assertEquals(180.0, pos2.takeProfitPrice, 1e-9)
        assertEquals(650.0, engine.virtualEquityUsd.value, 1e-9)
    }

    @Test
    fun longPosition_triggersTakeProfitAndStopLoss_andCreditsEquity() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "long_rule",
            name = "Long Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 4,
                    stopLossPct = 2.0,
                    takeProfitPct = 5.0,
                    positionRiskPct = 1.0,
                    maxDcaEntries = 1
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val opened = engine.openPosition(rule, action, sampleRow(symbol = "ADAUSDT", livePrice = 100.0))
        assertNotNull(opened)
        requireNotNull(opened)
        // margin = 250, equity = 750
        assertEquals(250.0, opened.marginUsd, 1e-9)
        assertEquals(98.0, opened.stopLossPrice, 1e-9)
        assertEquals(105.0, opened.takeProfitPrice, 1e-9)

        // Intermediate tick (+2.5% move -> +10% ROE at 4x -> +$25 unrealized PnL)
        assertEquals(0, engine.onLivePriceTick("ADAUSDT", 102.5, nowMs = 2_000_000L))
        val liveOpen = engine.openPositions.value.first()
        assertEquals(10.0, liveOpen.unrealizedPnlPct, 1e-6)
        assertEquals(25.0, liveOpen.unrealizedPnlUsd, 1e-6)

        // Gapped TP fill at 106.0 (+6% * 4x = +24% ROE = +$60 gross PnL; fees = $0.50 entry + $0.53 exit = $1.03 -> +$58.97 net)
        assertEquals(1, engine.onLivePriceTick("ADAUSDT", 106.0, nowMs = 3_000_000L))
        assertTrue(engine.openPositions.value.isEmpty())
        assertEquals(1, engine.closedPositions.value.size)
        val closedTp = engine.closedPositions.value.first()
        assertEquals(PaperBotEngine.REASON_TAKE_PROFIT, closedTp.exitReason)
        assertEquals(106.0, closedTp.exitPrice ?: 0.0, 1e-9)
        assertEquals(24.0, closedTp.realizedPnlPct ?: 0.0, 1e-6)
        assertEquals(60.0, closedTp.realizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(58.97, closedTp.netRealizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(1058.97, engine.virtualEquityUsd.value, 1e-6)

        // Open second LONG and hit gapped SL beyond liquidation (-30% drop at 4x -> clamped to -100% isolated floor)
        val opened2 = engine.openPosition(rule, action, sampleRow(symbol = "AVAXUSDT", livePrice = 100.0))
        assertNotNull(opened2)
        // margin = 1058.97 * 0.25 = 264.7425, remaining free equity = 794.2275
        assertEquals(794.2275, engine.virtualEquityUsd.value, 1e-6)
        assertEquals(1, engine.onLivePriceTick("AVAXUSDT", 70.0, nowMs = 4_000_000L))
        val closedSl = engine.closedPositions.value.first()
        assertEquals(PaperBotEngine.REASON_STOP_LOSS, closedSl.exitReason)
        assertEquals(-100.0, closedSl.realizedPnlPct ?: 0.0, 1e-6)
        assertEquals(-264.7425, closedSl.realizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(-264.7425, closedSl.netRealizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(794.2275, engine.virtualEquityUsd.value, 1e-6)
    }

    @Test
    fun shortPosition_triggersTakeProfitAndStopLoss_manualClose_andPersistsRoundTrip() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val sniperRule = RuleStore.defaultPresets().first { it.id == "preset_distribution_fade_sniper" }
        val sniperAction = sniperRule.actions.filterIsInstance<PaperBotAction>().first()

        // Open SHORT at 100.0 (3x, SL 2% = 102.0, TP 3% = 97.0, disableDca = true -> effectiveMaxDcaEntries = 1 -> margin = 250)
        val p1 = engine.openPosition(sniperRule, sniperAction, sampleRow(symbol = "DOGEUSDT", livePrice = 100.0))
        assertNotNull(p1)
        requireNotNull(p1)
        assertEquals("SHORT", p1.side)
        assertEquals(250.0, p1.marginUsd, 1e-9)
        assertEquals(102.0, p1.stopLossPrice, 1e-9)
        assertEquals(97.0, p1.takeProfitPrice, 1e-9)

        // Hit TP at 97.0 (+3% * 3x = +9% gross ROE = +$22.50; fees = $0.375 entry + $0.36375 exit = $0.73875 -> +$21.76125 net)
        assertEquals(1, engine.onLivePriceTick("DOGEUSDT", 97.0, nowMs = 5_000_000L))
        assertEquals(1021.76125, engine.virtualEquityUsd.value, 1e-6)
        assertEquals(PaperBotEngine.REASON_TAKE_PROFIT, engine.closedPositions.value.first().exitReason)

        // Open second SHORT and hit SL at 102.0 (-2% * 3x = -6% gross ROE - 0.15% entryFee - 0.153% exitFee = -6.303% net)
        val p2 = engine.openPosition(sniperRule, sniperAction, sampleRow(symbol = "XRPUSDT", livePrice = 100.0))
        assertNotNull(p2)
        requireNotNull(p2)
        val p2Margin = p2.marginUsd // 1021.76125 * 0.25 = 255.4403125
        assertEquals(1, engine.onLivePriceTick("XRPUSDT", 102.0, nowMs = 6_000_000L))
        assertEquals(PaperBotEngine.REASON_STOP_LOSS, engine.closedPositions.value.first().exitReason)
        val expectedAfterSl = 1021.76125 - p2Margin * 0.06303
        assertEquals(expectedAfterSl, engine.virtualEquityUsd.value, 1e-6)

        // Open third SHORT, tick to 99.0 (+3% ROE), then manual close & reload from disk
        val p3 = engine.openPosition(sniperRule, sniperAction, sampleRow(symbol = "LINKUSDT", livePrice = 100.0))
        assertNotNull(p3)
        requireNotNull(p3)
        assertEquals(0, engine.onLivePriceTick("LINKUSDT", 99.0, nowMs = 6_500_000L))
        val manualClosed = engine.closePositionManually(p3.id, nowMs = 6_600_000L)
        assertNotNull(manualClosed)
        assertEquals(PaperBotEngine.REASON_MANUAL_CLOSE, manualClosed?.exitReason)
        assertEquals(3.0, manualClosed?.realizedPnlPct ?: 0.0, 1e-6)

        val reloaded = PaperBotEngine(file)
        assertEquals(engine.virtualEquityUsd.value, reloaded.virtualEquityUsd.value, 1e-6)
        assertEquals(0, reloaded.openPositions.value.size)
        assertEquals(3, reloaded.closedPositions.value.size)

        // Reset account restores $1,000 baseline
        reloaded.resetPaperAccount()
        assertEquals(PaperBotEngine.INITIAL_EQUITY_USD, reloaded.virtualEquityUsd.value, 1e-9)
        assertTrue(reloaded.openPositions.value.isEmpty())
        assertTrue(reloaded.closedPositions.value.isEmpty())
    }

    @Test
    fun distributionFadeSniperPreset_isSeededDisabled_andTriggersWhenEnabledOnDistributionLongExit() {
        val presets = RuleStore.defaultPresets()
        assertEquals(7, presets.size)

        val sniper = presets.first { it.id == "preset_distribution_fade_sniper" }
        assertFalse(sniper.enabled)
        assertEquals(4, sniper.cooldownScans)
        assertEquals(6, sniper.conditions.all.size)
        val botAction = sniper.actions.filterIsInstance<PaperBotAction>().single()
        val tagAction = sniper.actions.filterIsInstance<TagEventAction>().single()
        assertEquals("SHORT", botAction.side)
        assertEquals(3, botAction.maxLeverage)
        assertEquals(2.0, botAction.stopLossPct, 1e-9)
        assertEquals(3.0, botAction.takeProfitPct, 1e-9)
        assertEquals(1.0, botAction.positionRiskPct, 1e-9)
        assertEquals("DIST_FADE_SNIPER", tagAction.tag)
        assertEquals(30, tagAction.trackOutcomeMinutes)

        val evaluator = RuleEvaluator()
        val prev = sampleRow(
            symbol = "PEPEUSDT",
            stage = "DISTRIBUTION",
            oiRegime = "NEW LONGS",
            tradeability = 40,
            crowd = 52,
            change24hPct = 24.0,
            updatedAtMs = 1_000_000L
        )
        val curr = sampleRow(
            symbol = "PEPEUSDT",
            stage = "DISTRIBUTION",
            oiRegime = "LONG EXIT",
            tradeability = 40,
            crowd = 52,
            change24hPct = 24.0,
            updatedAtMs = 1_045_000L
        )

        val enabledSniper = sniper.copy(enabled = true)
        val noMatchFirstScan = evaluator.evaluate(enabledSniper, listOf(prev))
        assertFalse(noMatchFirstScan.matched)

        val matchedOnTransition = evaluator.evaluate(enabledSniper, listOf(prev, curr))
        assertTrue(matchedOnTransition.matched)
        assertFalse(matchedOnTransition.suppressedByCooldown)
        assertEquals(2, matchedOnTransition.actionsToTrigger.size)
    }

    @Test
    fun longInvalidation_distributionPlusExpansiveSelling_closesAfterTwoConsecutiveScans() {
        val file = File(tempFolder.root, "paper_bot_long_invalidation.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "long_bot",
            name = "Long Bull Bot",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 3,
                    stopLossPct = 2.0,
                    takeProfitPct = 6.0,
                    invalidationThreshold = 50,
                    invalidationConfirmationScans = 2
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val entryRow = sampleRow(
            symbol = "BTCUSDT",
            timeframe = "5m",
            livePrice = 100.0,
            stage = "EARLY BULL",
            flowRegime = "EXPANSIVE BUYING",
            isAPlusLongSignal = true
        )
        val opened = engine.openPosition(rule, action, entryRow)
        assertNotNull(opened)

        // Scan 1: DISTRIBUTION (+30) + EXPANSIVE SELLING (+20) = 50 -> streak = 1, stays open
        val scan1 = sampleRow(
            symbol = "BTCUSDT",
            timeframe = "5m",
            livePrice = 101.0,
            stage = "DISTRIBUTION",
            flowRegime = "EXPANSIVE SELLING",
            updatedAtMs = 2_000_000L
        )
        assertEquals(50, engine.computeContradictionScore(opened!!, scan1))
        assertEquals(0, engine.evaluateScanCycleForRow(scan1, rules = listOf(rule)))
        assertEquals(1, engine.openPositions.value.size)
        assertEquals(50, engine.openPositions.value.first().contradictionScore)
        assertEquals(1, engine.openPositions.value.first().contradictionStreak)

        // Scan 2: sustained score = 50 -> streak = 2 -> closes with SIGNAL_INVALIDATED
        val scan2 = scan1.copy(livePrice = 101.5, updatedAtMs = 2_045_000L)
        assertEquals(1, engine.evaluateScanCycleForRow(scan2, rules = listOf(rule)))
        assertTrue(engine.openPositions.value.isEmpty())
        assertEquals(1, engine.closedPositions.value.size)
        val closed = engine.closedPositions.value.first()
        assertEquals(ExitReason.SIGNAL_INVALIDATED.name, closed.exitReason)
        assertEquals(101.5, closed.exitPrice ?: 0.0, 1e-9)
        assertEquals(50, closed.contradictionScore)
        assertEquals(2, closed.contradictionStreak)
    }

    @Test
    fun shortInvalidation_lateStageBullOrEarlyBull_closesAfterTwoConsecutiveScans() {
        val file = File(tempFolder.root, "paper_bot_short_invalidation.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "short_bot",
            name = "Short Fade Bot",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 3,
                    stopLossPct = 3.0,
                    takeProfitPct = 5.0
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val entryRow = sampleRow(
            symbol = "SOLUSDT",
            timeframe = "15m",
            livePrice = 100.0,
            stage = "DISTRIBUTION",
            flowRegime = "EXPANSIVE SELLING"
        )
        assertNotNull(engine.openPosition(rule, action, entryRow))

        // Scan 1: LATE-STAGE BULL (+50) -> streak 1, stays open
        val scan1 = sampleRow(
            symbol = "SOLUSDT",
            timeframe = "15m",
            livePrice = 101.0,
            stage = "LATE-STAGE BULL",
            flowRegime = "BALANCED FLOW",
            updatedAtMs = 2_000_000L
        )
        assertEquals(0, engine.evaluateScanCycleForRow(scan1, rules = listOf(rule)))
        assertEquals(1, engine.openPositions.value.first().contradictionStreak)

        // Scan 2: EARLY BULL (+50) -> streak 2 -> SIGNAL_INVALIDATED
        val scan2 = scan1.copy(
            confirmedStage = "EARLY BULL",
            livePrice = 101.2,
            updatedAtMs = 2_060_000L
        )
        assertEquals(1, engine.evaluateScanCycleForRow(scan2, rules = listOf(rule)))
        assertTrue(engine.openPositions.value.isEmpty())
        assertEquals(ExitReason.SIGNAL_INVALIDATED.name, engine.closedPositions.value.first().exitReason)
    }

    @Test
    fun antiSelfCancellation_squeezeRiskAtEntry_keepsScoreZeroWhilePersisting() {
        val file = File(tempFolder.root, "paper_bot_anti_self_cancel.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "squeeze_fade_short",
            name = "Squeeze Fade Short",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.HAS_SQUEEZE_RISK, BooleanOp.IS, true))
            ),
            actions = listOf(PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 2.5, takeProfitPct = 4.0))
        )
        val action = rule.actions.first() as PaperBotAction

        val entryRow = sampleRow(
            symbol = "PEPEUSDT",
            timeframe = "5m",
            livePrice = 100.0,
            stage = "BULL EXHAUSTION",
            flowRegime = "ASK ABSORPTION",
            warningFlags = listOf(WarningFlag.SQUEEZE_RISK),
            isLeveragedStandoff = true
        )
        val pos = engine.openPosition(rule, action, entryRow)
        assertNotNull(pos)

        // Subsequent scans with exact same pre-existing Squeeze Risk, Ask Absorption, and Standoff score 0
        val persistRow1 = entryRow.copy(livePrice = 99.5, updatedAtMs = 2_000_000L)
        val persistRow2 = entryRow.copy(livePrice = 99.0, updatedAtMs = 2_045_000L)
        assertEquals(0, engine.computeContradictionScore(pos!!, persistRow1))
        assertEquals(0, engine.evaluateScanCycleForRow(persistRow1, rules = listOf(rule)))
        assertEquals(0, engine.evaluateScanCycleForRow(persistRow2, rules = listOf(rule)))
        assertEquals(1, engine.openPositions.value.size)
        assertEquals(0, engine.openPositions.value.first().contradictionScore)
        assertEquals(0, engine.openPositions.value.first().contradictionStreak)
    }

    @Test
    fun invalidationStreakResets_whenContradictionDropsBelowThreshold() {
        val file = File(tempFolder.root, "paper_bot_streak_reset.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "long_streak_rule",
            name = "Long Streak Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 3,
                    stopLossPct = 2.0,
                    takeProfitPct = 5.0,
                    invalidationThreshold = 50,
                    invalidationConfirmationScans = 2
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val entryRow = sampleRow(
            symbol = "AVAXUSDT",
            timeframe = "5m",
            livePrice = 100.0,
            stage = "EARLY BULL",
            flowRegime = "EXPANSIVE BUYING"
        )
        assertNotNull(engine.openPosition(rule, action, entryRow))

        // Scan 1: score = 50 -> streak = 1, stays open
        val scan1 = sampleRow(
            symbol = "AVAXUSDT",
            timeframe = "5m",
            livePrice = 99.5,
            stage = "DISTRIBUTION",
            flowRegime = "EXPANSIVE SELLING",
            updatedAtMs = 2_000_000L
        )
        assertEquals(0, engine.evaluateScanCycleForRow(scan1, rules = listOf(rule)))
        assertEquals(1, engine.openPositions.value.first().contradictionStreak)

        // Scan 2: score = 20 (EARLY BULL + EXPANSIVE SELLING) -> streak resets to 0, stays open
        val scan2 = sampleRow(
            symbol = "AVAXUSDT",
            timeframe = "5m",
            livePrice = 99.8,
            stage = "EARLY BULL",
            flowRegime = "EXPANSIVE SELLING",
            updatedAtMs = 2_045_000L
        )
        assertEquals(0, engine.evaluateScanCycleForRow(scan2, rules = listOf(rule)))
        assertEquals(1, engine.openPositions.value.size)
        assertEquals(20, engine.openPositions.value.first().contradictionScore)
        assertEquals(0, engine.openPositions.value.first().contradictionStreak)
    }

    @Test
    fun globalSymbolTimeframeExclusivity_rejectsCrossRuleSamePair_allowsDifferentTimeframe() {
        val file = File(tempFolder.root, "paper_bot_global_exclusivity.json")
        val engine = PaperBotEngine(file)
        val ruleA = TelemetryRule(
            id = "rule_a",
            name = "Rule A Short",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 2.0, takeProfitPct = 3.0))
        )
        val ruleBShort = TelemetryRule(
            id = "rule_b_short",
            name = "Rule B Short",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(PaperBotAction(side = "SHORT", maxLeverage = 2, stopLossPct = 2.0, takeProfitPct = 4.0))
        )
        val ruleBLong = TelemetryRule(
            id = "rule_b_long",
            name = "Rule B Long",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(PaperBotAction(side = "LONG", maxLeverage = 2, stopLossPct = 2.0, takeProfitPct = 4.0))
        )

        val row1m = sampleRow(symbol = "TNSRUSDT", timeframe = "1m", livePrice = 1.0)
        assertNotNull(engine.openPosition(ruleA, ruleA.actions.first() as PaperBotAction, row1m))

        // Different rule attempting SHORT or LONG on same (TNSRUSDT, 1m) must be rejected
        assertNull(engine.openPosition(ruleBShort, ruleBShort.actions.first() as PaperBotAction, row1m))
        assertNull(engine.openPosition(ruleBLong, ruleBLong.actions.first() as PaperBotAction, row1m))

        // Different timeframe (5m) on TNSRUSDT is allowed
        val row5m = sampleRow(symbol = "TNSRUSDT", timeframe = "5m", livePrice = 1.0)
        assertNotNull(engine.openPosition(ruleBLong, ruleBLong.actions.first() as PaperBotAction, row5m))
        assertEquals(2, engine.openPositions.value.size)
    }

    @Test
    fun customExitConditions_closesImmediatelyWithRuleExit() {
        val file = File(tempFolder.root, "paper_bot_custom_exit.json")
        val engine = PaperBotEngine(file)
        val evaluator = RuleEvaluator()
        val exitConds = ConditionGroup(
            all = listOf(
                EnumCondition(EnumField.OI_REGIME, EnumOp.EQ, "NEW SHORTS"),
                NumericCondition(NumericField.TRADE, NumericOp.LTE, 35.0)
            )
        )
        val rule = TelemetryRule(
            id = "custom_exit_rule",
            name = "Custom Exit Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 3,
                    stopLossPct = 2.0,
                    takeProfitPct = 5.0,
                    exitOnContradictoryFlags = false,
                    exitConditions = exitConds
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val entryRow = sampleRow(
            symbol = "SUIUSDT",
            timeframe = "5m",
            livePrice = 2.0,
            stage = "EARLY BULL",
            oiRegime = "NEW LONGS",
            flowRegime = "EXPANSIVE BUYING",
            tradeability = 75
        )
        assertNotNull(engine.openPosition(rule, action, entryRow))

        // Non-matching scan keeps position open
        val neutralScan = entryRow.copy(livePrice = 2.05, updatedAtMs = 2_000_000L)
        assertEquals(0, engine.evaluateScanCycleForRow(neutralScan, listOf(entryRow, neutralScan), listOf(rule), evaluator))
        assertEquals(1, engine.openPositions.value.size)

        // Exit condition satisfied -> immediate close with RULE_EXIT
        val exitScan = sampleRow(
            symbol = "SUIUSDT",
            timeframe = "5m",
            livePrice = 2.02,
            stage = "EARLY BULL",
            oiRegime = "NEW SHORTS",
            flowRegime = "BALANCED FLOW",
            tradeability = 30,
            updatedAtMs = 2_045_000L
        )
        assertEquals(1, engine.evaluateScanCycleForRow(exitScan, listOf(entryRow, neutralScan, exitScan), listOf(rule), evaluator))
        assertTrue(engine.openPositions.value.isEmpty())
        val closed = engine.closedPositions.value.first()
        assertEquals(ExitReason.RULE_EXIT.name, closed.exitReason)
        assertEquals(2.02, closed.exitPrice ?: 0.0, 1e-9)
    }

    @Test
    fun legacyPaperBotPositionsArchive_deserializesWithDefaultEntryThesisAndInvalidationFields() {
        val file = File(tempFolder.root, "legacy_paper_positions.json")
        file.writeText(
            """
            {
              "virtualEquityUsd": 750.0,
              "openPositions": [
                {
                  "id": "bot_1000_1",
                  "ruleId": "preset_distribution_fade_sniper",
                  "ruleName": "Distribution Fade Sniper",
                  "symbol": "ETHUSDT",
                  "timeframe": "5m",
                  "side": "SHORT",
                  "leverage": 3,
                  "isolatedMarginOnly": true,
                  "marginUsd": 250.0,
                  "notionalUsd": 750.0,
                  "entryPrice": 2000.0,
                  "currentPrice": 1990.0,
                  "stopLossPct": 2.0,
                  "takeProfitPct": 3.0,
                  "stopLossPrice": 2040.0,
                  "takeProfitPrice": 1940.0,
                  "unrealizedPnlPct": 1.5,
                  "unrealizedPnlUsd": 3.75,
                  "openedAtMs": 1000000,
                  "isOpen": true
                }
              ],
              "closedPositions": []
            }
            """.trimIndent(),
            Charsets.UTF_8
        )

        val engine = PaperBotEngine(file)
        assertEquals(1, engine.openPositions.value.size)
        val pos = engine.openPositions.value.first()
        assertEquals(0, pos.contradictionScore)
        assertEquals(0, pos.contradictionStreak)
        assertTrue(pos.exitOnContradictoryFlags)
        assertEquals(50, pos.invalidationThreshold)
        assertEquals(2, pos.invalidationConfirmationScans)
        assertNull(pos.entryThesis.stage)
        assertEquals(0.0, pos.maxAdverseExcursionPct, 1e-9)
        assertEquals(0.0, pos.maxFavorableExcursionPct, 1e-9)
        assertEquals(1, pos.entryCount)
        assertEquals(2, pos.maxDcaEntries)
        assertEquals(0.8, pos.minDcaStepPct, 1e-9)
        assertEquals(PaperBotEngine.DEFAULT_TAKER_FEE_RATE_PCT, pos.takerFeeRatePct, 1e-9)
        assertEquals(0.0, pos.feesPaidUsd, 1e-9)
        assertEquals(0.0, pos.fundingPaidUsd, 1e-9)
        assertEquals(0L, pos.lastFundingSettledAtMs)
        assertNull(pos.netRealizedPnlUsd)
        assertNull(pos.netRealizedPnlPct)
    }

    @Test
    fun maeAndMfeTracking_andExportClosedPositionsCsv_capsAt1000() {
        assertEquals(1000, PaperBotEngine.MAX_CLOSED_POSITIONS)

        val file = File(tempFolder.root, "paper_bot_mae_mfe.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "mae_mfe_rule",
            name = "MAE MFE, Bot",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 4,
                    stopLossPct = 3.0,
                    takeProfitPct = 4.0,
                    invalidationThreshold = 50,
                    invalidationConfirmationScans = 2,
                    maxDcaEntries = 1
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val entryRow = sampleRow(
            symbol = "BTCUSDT",
            timeframe = "5m",
            livePrice = 100.0,
            stage = "EARLY BULL",
            flowRegime = "EXPANSIVE BUYING",
            updatedAtMs = 1_000_000L
        )
        val opened = engine.openPosition(rule, action, entryRow)
        assertNotNull(opened)

        // Tick 1: favorable +2% raw -> +8% ROE at 4x (MFE = +8.0, MAE = 0.0)
        assertEquals(0, engine.onLivePriceTick("BTCUSDT", 102.0, nowMs = 1_010_000L))
        var live = engine.openPositions.value.first()
        assertEquals(0.0, live.maxAdverseExcursionPct, 1e-6)
        assertEquals(8.0, live.maxFavorableExcursionPct, 1e-6)

        // Tick 2: adverse -1.5% raw -> -6% ROE at 4x (MFE = +8.0, MAE = -6.0)
        assertEquals(0, engine.onLivePriceTick("BTCUSDT", 98.5, nowMs = 1_020_000L))
        live = engine.openPositions.value.first()
        assertEquals(-6.0, live.maxAdverseExcursionPct, 1e-6)
        assertEquals(8.0, live.maxFavorableExcursionPct, 1e-6)

        // Scan-cycle update at 98.0 (-2% raw -> -8% ROE) updates MAE further to -8.0
        val scan1 = sampleRow(
            symbol = "BTCUSDT",
            timeframe = "5m",
            livePrice = 98.0,
            stage = "DISTRIBUTION",
            flowRegime = "EXPANSIVE SELLING",
            updatedAtMs = 1_030_000L
        )
        assertEquals(0, engine.evaluateScanCycleForRow(scan1, rules = listOf(rule)))
        live = engine.openPositions.value.first()
        assertEquals(-8.0, live.maxAdverseExcursionPct, 1e-6)
        assertEquals(8.0, live.maxFavorableExcursionPct, 1e-6)

        // Closing TP tick at 104.5 (+4.5% raw -> +18% ROE at 4x) updates MFE on closing tick
        assertEquals(1, engine.onLivePriceTick("BTCUSDT", 104.5, nowMs = 1_040_000L))
        val closed = engine.closedPositions.value.single()
        assertEquals(PaperBotEngine.REASON_TAKE_PROFIT, closed.exitReason)
        assertEquals(18.0, closed.realizedPnlPct ?: 0.0, 1e-6)
        assertEquals(-8.0, closed.maxAdverseExcursionPct, 1e-6)
        assertEquals(18.0, closed.maxFavorableExcursionPct, 1e-6)

        // Verify persistence and 37-column paperbot_trades_v2 CSV export
        val reloaded = PaperBotEngine(file)
        val csv = reloaded.exportClosedPositionsCsv()
        val lines = csv.trimEnd().lines()
        assertEquals(2, lines.size)
        assertEquals(
            "id,ruleId,ruleName,symbol,timeframe,side,leverage,marginUsd,entryPrice,exitPrice," +
                "exitReason,realizedPnlPct,realizedPnlUsd,maxAdverseExcursionPct,maxFavorableExcursionPct," +
                "contradictionScore,contradictionStreak,invalidationThreshold,invalidationConfirmationScans," +
                "openedAtMs,closedAtMs,entryCount,feesPaidUsd,fundingPaidUsd,netRealizedPnlPct," +
                "finalNotionalUsd,netRealizedPnlUsd,dcaEventsJson,accountingMethodologyVersion," +
                "accountEpochId,triggerObservationId,signalTimestampMs,triggerStage," +
                "triggerOiRegime,triggerFlowRegime,paperBotConfigVersion,exportSchemaVersion",
            lines[0]
        )
        assertTrue(lines[1].contains("\"MAE MFE, Bot\""))
        assertTrue(
            lines[1].contains(
                ",BTCUSDT,5m,LONG,4,250.0000,100,104.5,TAKE_PROFIT,18.0000,45.0000,-8.0000,18.0000,50,1,50,2,1000000,1040000,1,1.0225,0.0000,17.5910,1000.0000,43.9775,,paperbot_net_v2,"
            )
        )
        assertTrue(lines[1].endsWith(",1000000,EARLY BULL,LONG EXIT,EXPANSIVE BUYING,paperbot_cfg_v2,paperbot_trades_v2"))
    }

    @Test
    fun dca_rejectsSamePriceOrInsufficientStep_andRejectsOppositeSide() {
        val file = File(tempFolder.root, "paper_bot_dca_gates.json")
        val engine = PaperBotEngine(file).apply { disableDca = false }
        val rule = TelemetryRule(
            id = "dca_gate_rule",
            name = "DCA Gate Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 2,
                    stopLossPct = 5.0,
                    takeProfitPct = 6.0,
                    maxDcaEntries = 2,
                    minDcaStepPct = 0.8,
                    dcaRiskPct = 0.5
                )
            )
        )
        val longAction = rule.actions.first() as PaperBotAction
        val shortRule = rule.copy(
            id = "dca_gate_short",
            name = "DCA Gate Short",
            actions = listOf(longAction.copy(side = "SHORT"))
        )
        val shortAction = shortRule.actions.first() as PaperBotAction

        val entryRow = sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 100.0)
        val p1 = engine.openPosition(rule, longAction, entryRow)
        assertNotNull(p1)
        assertEquals(1, p1!!.entryCount)
        assertEquals(100.0, p1.marginUsd, 1e-9)

        // Same-price duplicate must be rejected (0.0% adverse move < 0.8%)
        assertNull(engine.openPosition(rule, longAction, entryRow.copy(livePrice = 100.0)))
        // Favorable move must be rejected (-1.0% adverse move < 0.8%)
        assertNull(engine.openPosition(rule, longAction, entryRow.copy(livePrice = 101.0)))
        // Insufficient adverse step (0.5% < 0.8%) must be rejected
        assertNull(engine.openPosition(rule, longAction, entryRow.copy(livePrice = 99.5)))
        // Opposite-side hedge on same (symbol, timeframe) must be rejected even at large price move
        assertNull(engine.openPosition(shortRule, shortAction, entryRow.copy(livePrice = 105.0)))
        assertNull(engine.openPosition(shortRule, shortAction, entryRow.copy(livePrice = 95.0)))

        assertEquals(1, engine.openPositions.value.size)
        assertEquals(1, engine.openPositions.value.first().entryCount)
    }

    @Test
    fun dca_mergesQuantityWeightedTranches_recalculatesStops_exportsEntryCount_andCapsEntries() {
        val file = File(tempFolder.root, "paper_bot_dca_merge.json")
        val engine = PaperBotEngine(file).apply { disableDca = false }
        val longRule = TelemetryRule(
            id = "dca_long_rule",
            name = "DCA Long Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 2,
                    stopLossPct = 5.0,
                    takeProfitPct = 6.0,
                    maxDcaEntries = 2,
                    minDcaStepPct = 1.0,
                    dcaRiskPct = 0.5
                )
            )
        )
        val longAction = longRule.actions.first() as PaperBotAction
        val entryRow = sampleRow(
            symbol = "SOLUSDT",
            timeframe = "5m",
            livePrice = 100.0,
            stage = "EARLY BULL",
            flowRegime = "EXPANSIVE BUYING",
            updatedAtMs = 1_000_000L
        )

        // Tranche 1: equity = 1000, dcaRisk = 0.5% -> $5 risk / 5% SL = $100 margin, $200 notional, qty = 2.0
        val tranche1 = engine.openPosition(longRule, longAction, entryRow)
        assertNotNull(tranche1)
        requireNotNull(tranche1)
        assertEquals(1, tranche1.entryCount)
        assertEquals(100.0, tranche1.marginUsd, 1e-9)
        assertEquals(200.0, tranche1.notionalUsd, 1e-9)
        assertEquals(900.0, engine.virtualEquityUsd.value, 1e-9)

        // Trigger a 1-scan contradiction streak at 98.0 (-2% move -> -4% ROE = -$4 unrealized)
        val warningScan = sampleRow(
            symbol = "SOLUSDT",
            timeframe = "5m",
            livePrice = 98.0,
            stage = "DISTRIBUTION",
            flowRegime = "EXPANSIVE SELLING",
            updatedAtMs = 1_030_000L
        )
        assertEquals(0, engine.evaluateScanCycleForRow(warningScan, rules = listOf(longRule)))
        assertEquals(1, engine.openPositions.value.first().contradictionStreak)

        // Tranche 2 at 98.0 (adverseMovePct = 2.0% >= 1.0%):
        // availableFreeEquity = 900.0, openEquity = 100.0 - 4.0 = 96.0 -> totalAccountEquity = 996.0
        // addMargin = (996 * 0.005) / 0.05 = 99.6, addNotional = 199.2
        // oldQty = 200.0 / 100.0 = 2.0, addQty = 199.2 / 98.0 = 2.03265306...
        // newAvgEntry = 399.2 / (2.0 + 199.2 / 98.0)
        val tranche2 = engine.openPosition(longRule, longAction, warningScan)
        assertNotNull(tranche2)
        requireNotNull(tranche2)

        val expectedAddMargin = (996.0 * 0.005) / 0.05
        val expectedAddNotional = expectedAddMargin * 2
        val expectedNewNotional = 200.0 + expectedAddNotional
        val expectedTotalQty = 2.0 + expectedAddNotional / 98.0
        val expectedAvgEntry = expectedNewNotional / expectedTotalQty

        assertEquals(2, tranche2.entryCount)
        assertEquals(0, tranche2.contradictionStreak)
        assertEquals(100.0 + expectedAddMargin, tranche2.marginUsd, 1e-6)
        assertEquals(expectedNewNotional, tranche2.notionalUsd, 1e-6)
        assertEquals(expectedAvgEntry, tranche2.entryPrice, 1e-6)
        assertEquals(
            ExchangeInfoCache.roundPriceToTick(expectedAvgEntry * 0.95, SymbolTradingRules.DEFAULT_TICK_SIZE),
            tranche2.stopLossPrice,
            1e-6
        )
        assertEquals(
            ExchangeInfoCache.roundPriceToTick(expectedAvgEntry * 1.06, SymbolTradingRules.DEFAULT_TICK_SIZE),
            tranche2.takeProfitPrice,
            1e-6
        )
        assertEquals(900.0 - expectedAddMargin, engine.virtualEquityUsd.value, 1e-6)

        // 3rd tranche at 95.0 must be rejected since entryCount == maxDcaEntries (2)
        assertNull(engine.openPosition(longRule, longAction, warningScan.copy(livePrice = 95.0)))

        // Take-profit hit above newTakeProfitPrice closes and exports entryCount = 2 in CSV
        assertEquals(1, engine.onLivePriceTick("SOLUSDT", tranche2.takeProfitPrice + 0.5, nowMs = 1_060_000L))
        val closedLong = engine.closedPositions.value.first()
        assertEquals(2, closedLong.entryCount)
        val csvLines = engine.exportClosedPositionsCsv().trimEnd().lines()
        assertEquals(2, csvLines.size)
        assertTrue(csvLines[1].contains(",1000000,1060000,2,"))

        // Verify SHORT DCA weighted entry and stops as well
        val shortRule = longRule.copy(
            id = "dca_short_rule",
            name = "DCA Short Rule",
            actions = listOf(longAction.copy(side = "SHORT"))
        )
        val shortAction = shortRule.actions.first() as PaperBotAction
        val shortStart = sampleRow(symbol = "AVAXUSDT", timeframe = "15m", livePrice = 100.0, updatedAtMs = 2_000_000L)
        val s1 = engine.openPosition(shortRule, shortAction, shortStart)
        assertNotNull(s1)
        val s2 = engine.openPosition(shortRule, shortAction, shortStart.copy(livePrice = 102.0, updatedAtMs = 2_030_000L))
        assertNotNull(s2)
        requireNotNull(s2)
        assertEquals(2, s2.entryCount)
        assertTrue(s2.entryPrice > 100.0 && s2.entryPrice < 102.0)
        assertEquals(
            ExchangeInfoCache.roundPriceToTick(s2.entryPrice * 1.05, SymbolTradingRules.DEFAULT_TICK_SIZE),
            s2.stopLossPrice,
            1e-6
        )
        assertEquals(
            ExchangeInfoCache.roundPriceToTick(s2.entryPrice * 0.94, SymbolTradingRules.DEFAULT_TICK_SIZE),
            s2.takeProfitPrice,
            1e-6
        )
    }

    @Test
    fun dca_defaultTwoTrancheCap_allocates125Plus125ToFull250OnAdverseMove() {
        val file = File(tempFolder.root, "paper_bot_dca_default_125_250.json")
        val engine = PaperBotEngine(file).apply { disableDca = false }
        val rule = TelemetryRule(
            id = "dca_default_rule",
            name = "DCA Default 2x Tranche Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                // Defaults: dcaRiskPct = 0.5%, maxDcaEntries = 2, minDcaStepPct = 0.8%
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 3,
                    stopLossPct = 2.0,
                    takeProfitPct = 4.0
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val row = sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 100.0, updatedAtMs = 1_000_000L)

        // Tranche 1: rawMargin = 1000 * 0.5% / 2.0% = $250, capped at perTrancheMaxMargin = $125.00 (12.5%)
        val p1 = engine.openPosition(rule, action, row)
        assertNotNull(p1)
        requireNotNull(p1)
        assertEquals(1, p1.entryCount)
        assertEquals(125.0, p1.marginUsd, 1e-6)
        assertEquals(875.0, engine.virtualEquityUsd.value, 1e-6)

        // Tranche 2 after 1.0% adverse move (>= 0.8% minDcaStepPct): merges with $125.00 -> $250.00 (25.0%)
        val p2 = engine.openPosition(rule, action, row.copy(livePrice = 99.0, updatedAtMs = 1_020_000L))
        assertNotNull(p2)
        requireNotNull(p2)
        assertEquals(2, p2.entryCount)
        assertEquals(250.0, p2.marginUsd, 1e-6)
        assertEquals(750.0, engine.virtualEquityUsd.value, 1e-6)

        // Tranche 3 rejected at maxDcaEntries == 2
        assertNull(engine.openPosition(rule, action, row.copy(livePrice = 97.5, updatedAtMs = 1_040_000L)))
    }

    @Test
    fun dca_respectsPerTrancheAnd25PercentSingleMarginCapAcrossTranches() {
        val file = File(tempFolder.root, "paper_bot_dca_margin_cap.json")
        val engine = PaperBotEngine(file).apply { disableDca = false }
        val rule = TelemetryRule(
            id = "dca_cap_rule",
            name = "DCA Cap Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 2,
                    stopLossPct = 5.0,
                    takeProfitPct = 6.0,
                    maxDcaEntries = 3,
                    minDcaStepPct = 1.0,
                    dcaRiskPct = 0.5
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val row = sampleRow(symbol = "BTCUSDT", timeframe = "5m", livePrice = 100.0, updatedAtMs = 1_000_000L)

        // Tranche 1: rawMargin = 1000 * 0.5% / 5.0% = $100, capped at perTrancheMaxMargin = 1000 * 25% / 3 = $83.3333...
        val p1 = engine.openPosition(rule, action, row)
        assertNotNull(p1)
        val expectedTranche1Margin = 1000.0 * 0.25 / 3.0
        assertEquals(expectedTranche1Margin, p1!!.marginUsd, 1e-6)

        // Price moves to 98.0 (-2% move -> -4% ROE at 2x)
        assertEquals(0, engine.onLivePriceTick("BTCUSDT", 98.0, nowMs = 1_010_000L))
        val eqBefore2 = engine.virtualEquityUsd.value + p1.marginUsd + engine.openPositions.value.first().unrealizedPnlUsd

        // Tranche 2 at 98.0: capped at eqBefore2 * 25% / 3
        val p2 = engine.openPosition(rule, action, row.copy(livePrice = 98.0, updatedAtMs = 1_020_000L))
        assertNotNull(p2)
        assertEquals(2, p2!!.entryCount)
        assertEquals(p1.marginUsd + eqBefore2 * 0.25 / 3.0, p2.marginUsd, 1e-6)

        // Tranche 3 at 96.0 (-3% adverse from merged entryPrice ~99.0): total combined margin stays <= 25% of equity
        assertEquals(0, engine.onLivePriceTick("BTCUSDT", 96.0, nowMs = 1_030_000L))
        val eqBefore3 = engine.virtualEquityUsd.value + p2.marginUsd + engine.openPositions.value.first().unrealizedPnlUsd
        val p3 = engine.openPosition(rule, action, row.copy(livePrice = 96.0, updatedAtMs = 1_040_000L))
        assertNotNull(p3)
        assertEquals(3, p3!!.entryCount)
        assertTrue(p3.marginUsd <= eqBefore3 * 0.25 + 1e-6)

        // Tranche 4 at 94.5 rejected at maxDcaEntries == 3
        assertNull(engine.openPosition(rule, action, row.copy(livePrice = 94.5, updatedAtMs = 1_060_000L)))
    }

    @Test
    fun exchangeFilterGate_rejectsBelowMinNotionalAndNonTradingStatus_withoutMutatingEquity() {
        val file = File(tempFolder.root, "paper_bot_filter_gate.json")
        val cache = ExchangeInfoCache()
        cache.updateFromJson(
            """
            {
              "symbols": [
                {
                  "symbol": "TINYUSDT",
                  "contractType": "PERPETUAL",
                  "status": "TRADING",
                  "quoteAsset": "USDT",
                  "liquidationFee": "0.015",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "5.0"}
                  ]
                },
                {
                  "symbol": "HALTUSDT",
                  "contractType": "PERPETUAL",
                  "status": "SETTLING",
                  "quoteAsset": "USDT",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "5.0"}
                  ]
                }
              ]
            }
            """.trimIndent(),
            nowMs = 1_000_000L
        )
        val engine = PaperBotEngine(file, cache)

        val smallRule = TelemetryRule(
            id = "tiny_rule",
            name = "Tiny Size Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                // $1,000 * 0.1% risk / 10% SL = $10 -> Wait: let's force $1.0 margin by using custom equity or 0.1% risk on $100?
                // Wait: initial equity is $1,000 -> 0.1% / 10% = $10 -> at 1x or wait: even better, open a $900 position? No, single cap is 25%.
                // Open 9 positions or test with HALTUSDT first, and for TINYUSDT set minNotional = 50.0 or leverage = 1 with $10 margin!
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 1,
                    stopLossPct = 10.0,
                    takeProfitPct = 10.0,
                    positionRiskPct = 0.1,
                    maxDcaEntries = 1
                )
            )
        )
        val smallAction = smallRule.actions.first() as PaperBotAction

        // Non-TRADING contract rejected without mutating equity
        assertNull(engine.openPosition(smallRule, smallAction, sampleRow(symbol = "HALTUSDT", livePrice = 100.0)))
        assertEquals(PaperBotEngine.INITIAL_EQUITY_USD, engine.virtualEquityUsd.value, 1e-9)
        assertTrue(engine.lastSkipReason.value?.contains("not TRADING") == true)

        // Update TINYUSDT minNotional to 25.0 -> $10 margin * 1x = $10 notional < $25 -> rejected
        cache.updateFromJson(
            """
            {
              "symbols": [
                {
                  "symbol": "TINYUSDT",
                  "contractType": "PERPETUAL",
                  "status": "TRADING",
                  "quoteAsset": "USDT",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "25.0"}
                  ]
                }
              ]
            }
            """.trimIndent(),
            nowMs = 1_001_000L
        )
        assertNull(engine.openPosition(smallRule, smallAction, sampleRow(symbol = "TINYUSDT", livePrice = 100.0)))
        assertEquals(PaperBotEngine.INITIAL_EQUITY_USD, engine.virtualEquityUsd.value, 1e-9)
        assertTrue(engine.lastSkipReason.value?.contains("minNotional") == true)
    }

    @Test
    fun takerFeesAndNetPnl_deductEntryAndExitFeesFromNetRealizedPnl() {
        val file = File(tempFolder.root, "paper_bot_taker_fees.json")
        val engine = PaperBotEngine(file)
        // $1,000 * 0.1% risk / 10% SL = $10.00 margin; 3x leverage -> $30.00 notional
        val rule = TelemetryRule(
            id = "fee_rule",
            name = "Fee Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 3,
                    stopLossPct = 10.0,
                    takeProfitPct = 3.0,
                    positionRiskPct = 0.1,
                    maxDcaEntries = 1
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val opened = engine.openPosition(rule, action, sampleRow(symbol = "ETHUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L))
        assertNotNull(opened)
        requireNotNull(opened)
        assertEquals(10.0, opened.marginUsd, 1e-9)
        assertEquals(30.0, opened.notionalUsd, 1e-9)
        // Entry fee: $30 * 0.05% = $0.015
        assertEquals(0.015, opened.feesPaidUsd, 1e-9)

        // TP hit at 97.0 (+3% raw * 3x = +9.0% gross ROE = +$0.90)
        assertEquals(1, engine.onLivePriceTick("ETHUSDT", 97.0, nowMs = 1_050_000L))
        val closed = engine.closedPositions.value.single()
        // Exit fee uses exitNotional: qty=0.3 * 97.0 = $29.10 * 0.05% = $0.01455 -> total fees = $0.02955
        assertEquals(0.02955, closed.feesPaidUsd, 1e-9)
        assertEquals(0.0, closed.fundingPaidUsd, 1e-9)
        assertEquals(9.0, closed.realizedPnlPct ?: 0.0, 1e-6)
        assertEquals(0.90, closed.realizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(0.87045, closed.netRealizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(8.7045, closed.netRealizedPnlPct ?: 0.0, 1e-6)
    }

    @Test
    fun fundingSettlement_appliesRebateToShort_isIdempotentInSameWindow_andSkipsWhenRateNull() {
        val file = File(tempFolder.root, "paper_bot_funding.json")
        val engine = PaperBotEngine(file)
        val rule = TelemetryRule(
            id = "funding_rule",
            name = "Funding Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 3,
                    stopLossPct = 10.0,
                    takeProfitPct = 3.0,
                    positionRiskPct = 0.1,
                    maxDcaEntries = 1
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        // $10 margin, 3x -> $30 notional
        val opened = engine.openPosition(rule, action, sampleRow(symbol = "BTCUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L))
        assertNotNull(opened)

        // Tick at boundary with null funding rate -> skipped safely (fundingPaidUsd stays 0.0)
        assertEquals(
            0,
            engine.onLivePriceTick(
                symbol = "BTCUSDT",
                livePrice = 99.5,
                nowMs = 1_500_000L,
                lastFundingRate = null,
                nextFundingTimeMs = 1_500_000L
            )
        )
        assertEquals(0.0, engine.openPositions.value.single().fundingPaidUsd, 1e-9)

        // Tick settling window at nextFundingTimeMs = 1_500_000L with +0.0005 (+0.05%) funding rate -> SHORT receives -$0.015 rebate
        assertEquals(
            0,
            engine.onLivePriceTick(
                symbol = "BTCUSDT",
                livePrice = 99.0,
                nowMs = 1_500_000L,
                lastFundingRate = 0.0005,
                nextFundingTimeMs = 1_500_000L
            )
        )
        assertEquals(-0.015, engine.openPositions.value.single().fundingPaidUsd, 1e-9)

        // Follow-up ticks in same window (both unrolled and rolled nextFundingTimeMs) must NOT double settle
        assertEquals(
            0,
            engine.onLivePriceTick(
                symbol = "BTCUSDT",
                livePrice = 98.8,
                nowMs = 1_505_000L,
                lastFundingRate = 0.0005,
                nextFundingTimeMs = 1_500_000L
            )
        )
        assertEquals(
            0,
            engine.onLivePriceTick(
                symbol = "BTCUSDT",
                livePrice = 98.5,
                nowMs = 1_510_000L,
                lastFundingRate = 0.0005,
                nextFundingTimeMs = 1_500_000L + PaperBotEngine.FUNDING_INTERVAL_MS
            )
        )
        assertEquals(-0.015, engine.openPositions.value.single().fundingPaidUsd, 1e-9)

        // Close at TP 97.0 (+$0.90 gross - $0.02955 fees - (-$0.015 rebate) = +$0.88545 net = +8.8545%)
        assertEquals(1, engine.onLivePriceTick("BTCUSDT", 97.0, nowMs = 1_600_000L))
        val closed = engine.closedPositions.value.single()
        assertEquals(-0.015, closed.fundingPaidUsd, 1e-9)
        assertEquals(0.88545, closed.netRealizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(8.8545, closed.netRealizedPnlPct ?: 0.0, 1e-6)
    }

    @Test
    fun liquidationFee_chargesExtraLiquidationFeeOn100PctLoss_whileClampingIsolatedLossFloor() {
        val file = File(tempFolder.root, "paper_bot_liq_fee.json")
        val cache = ExchangeInfoCache()
        cache.updateFromJson(
            """
            {
              "symbols": [
                {
                  "symbol": "AVAXUSDT",
                  "contractType": "PERPETUAL",
                  "status": "TRADING",
                  "quoteAsset": "USDT",
                  "liquidationFee": "0.015",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "5.0"}
                  ]
                }
              ]
            }
            """.trimIndent(),
            nowMs = 1_000_000L
        )
        val engine = PaperBotEngine(file, cache)
        val rule = TelemetryRule(
            id = "liq_rule",
            name = "Liq Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                // $1,000 * 1.0% risk / 5% SL = $200 margin; 5x leverage -> $1,000 notional
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 5,
                    stopLossPct = 5.0,
                    takeProfitPct = 10.0,
                    positionRiskPct = 1.0,
                    maxDcaEntries = 1
                )
            )
        )
        val action = rule.actions.first() as PaperBotAction
        val opened = engine.openPosition(rule, action, sampleRow(symbol = "AVAXUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L))
        assertNotNull(opened)
        assertEquals(200.0, opened!!.marginUsd, 1e-9)
        assertEquals(1000.0, opened.notionalUsd, 1e-9)

        // Gapped -25% drop at 5x (-125% raw -> clamped to -100% ROE liquidation)
        assertEquals(1, engine.onLivePriceTick("AVAXUSDT", 75.0, nowMs = 1_200_000L))
        val closed = engine.closedPositions.value.single()
        // Exit notional = 10 qty * $75 = $750 -> Fees = $0.50 open + $0.375 close + $11.25 (1.5% * $750 liq fee) = $12.125
        assertEquals(12.125, closed.feesPaidUsd, 1e-6)
        assertEquals(-100.0, closed.realizedPnlPct ?: 0.0, 1e-6)
        assertEquals(-200.0, closed.realizedPnlUsd ?: 0.0, 1e-6)
        // Net PnL cannot go below isolated margin (-$200 / -100%)
        assertEquals(-200.0, closed.netRealizedPnlUsd ?: 0.0, 1e-6)
        assertEquals(-100.0, closed.netRealizedPnlPct ?: 0.0, 1e-6)
    }

    @Test
    fun disableDcaDefault_forcesEffectiveMaxDcaEntriesOne_usesPositionRiskPctAndSkipsDcaTranche() {
        val file = File(tempFolder.root, "paper_bot_disable_dca_default.json")
        val engine = PaperBotEngine(file)
        assertTrue(engine.disableDca)
        assertEquals(6, engine.maxConcurrentPositions)
        assertEquals(2, engine.maxOpenPositionsPerRule)

        val rule = TelemetryRule(
            id = "disable_dca_sizing_rule",
            name = "Disable DCA Sizing Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                // positionRiskPct = 0.4% (vs dcaRiskPct = 0.1%), maxDcaEntries = 3 -> disableDca=true forces effective=1 & positionRiskPct
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 3,
                    stopLossPct = 2.0,
                    takeProfitPct = 6.0,
                    positionRiskPct = 0.4,
                    maxDcaEntries = 3,
                    minDcaStepPct = 1.0,
                    dcaRiskPct = 0.1
                )
            )
        )
        val action = rule.actions.single() as PaperBotAction
        val row = sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 100.0, updatedAtMs = 1_000_000L)
        val pos = engine.openPosition(rule, action, row)
        assertNotNull(pos)
        requireNotNull(pos)

        // Initial sizing uses effectiveMaxDcaEntries = 1 -> rawMargin = 1000 * 0.4% / 2.0% = $200.0 (NOT $50 from dcaRiskPct or $83.33 from /3)
        assertEquals(1, pos.maxDcaEntries)
        assertEquals(200.0, pos.marginUsd, 1e-6)
        assertEquals(600.0, pos.notionalUsd, 1e-6)

        // Adverse move must NOT add DCA tranche while disableDca = true
        assertNull(engine.openPosition(rule, action, row.copy(livePrice = 98.5, updatedAtMs = 1_030_000L)))
        assertEquals(1, engine.openPositions.value.single().entryCount)
    }

    @Test
    fun insufficientFreeCash_skipsOpenAndDcaTrancheCleanlyWithoutShrinking() {
        val file = File(tempFolder.root, "paper_bot_no_shrink.json")
        val engine = PaperBotEngine(file).apply {
            disableDca = false
            maxConcurrentPositions = 10
            maxOpenPositionsPerRule = 10
        }
        val fillRule = TelemetryRule(
            id = "fill_cash_rule",
            name = "Fill Cash Rule",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 2,
                    stopLossPct = 2.0,
                    takeProfitPct = 6.0,
                    positionRiskPct = 1.0,
                    maxDcaEntries = 1
                )
            )
        )
        val fillAction = fillRule.actions.single() as PaperBotAction
        // Lock $250 * 3 = $750 across 3 coins -> free cash = $250
        assertNotNull(engine.openPosition(fillRule, fillAction, sampleRow("BTCUSDT", livePrice = 100.0)))
        assertNotNull(engine.openPosition(fillRule, fillAction, sampleRow("ETHUSDT", livePrice = 100.0)))
        assertNotNull(engine.openPosition(fillRule, fillAction, sampleRow("SOLUSDT", livePrice = 100.0)))
        assertEquals(250.0, engine.virtualEquityUsd.value, 1e-6)

        // Open AVAX with 2-tranche DCA: tranche 1 wants 1000 * 0.5% / 2.5% = $200 (<= $250/2? No, 250/2=$125!).
        // Use SL=2.5%, dcaRisk=0.5%, maxDca=2 -> desired initial = min($200, $125) = $125, leaving $125 free cash.
        // Wait: to leave < $125 free cash before DCA tranche 2, first consume $150 via risk=0.3%, SL=2.0% ($150) -> free = $100, then open $125 -> impossible.
        // Instead, open a $150 position on ADAUSDT (risk=0.3%, SL=2.0%, maxDca=1) -> free = $100.
        val adaAction = PaperBotAction(side = "LONG", maxLeverage = 2, stopLossPct = 2.0, takeProfitPct = 6.0, positionRiskPct = 0.3, maxDcaEntries = 1)
        val ada = engine.openPosition(fillRule, adaAction, sampleRow("ADAUSDT", livePrice = 100.0))
        assertNotNull(ada)
        assertEquals(150.0, ada!!.marginUsd, 1e-6)
        assertEquals(100.0, engine.virtualEquityUsd.value, 1e-6)

        // Attempting to open XRP requiring $250 full tranche with only $100 free cash MUST skip cleanly without shrinking to $100
        assertNull(engine.openPosition(fillRule, fillAction, sampleRow("XRPUSDT", livePrice = 100.0)))
        assertEquals(100.0, engine.virtualEquityUsd.value, 1e-6)
        assertTrue(engine.lastSkipReason.value?.contains("insufficient free cash") == true)

        // Now test DCA tranche 2 skipping cleanly when free cash is short:
        // Free cash is $100. Open LINK with dcaRiskPct=0.5%, SL=5.0%, maxDca=2 -> tranche 1 margin = $100 (uses all $100 -> free = $0).
        // Wait: leave $50 free by resetting or closing/using a fresh engine:
        val dcaFile = File(tempFolder.root, "paper_bot_dca_no_shrink.json")
        val dcaEngine = PaperBotEngine(dcaFile).apply {
            disableDca = false
            maxConcurrentPositions = 10
            maxOpenPositionsPerRule = 10
        }
        // Open 3 positions of $250 each ($750 locked, $250 free), then $100 on ADA ($150 free), then $100 on SOL tranche 1 ($50 free)
        assertNotNull(dcaEngine.openPosition(fillRule, fillAction, sampleRow("BTCUSDT", livePrice = 100.0)))
        assertNotNull(dcaEngine.openPosition(fillRule, fillAction, sampleRow("ETHUSDT", livePrice = 100.0)))
        assertNotNull(dcaEngine.openPosition(fillRule, fillAction, sampleRow("AVAXUSDT", livePrice = 100.0)))
        val lock100 = PaperBotAction(side = "LONG", maxLeverage = 2, stopLossPct = 5.0, takeProfitPct = 10.0, positionRiskPct = 0.5, maxDcaEntries = 1)
        assertNotNull(dcaEngine.openPosition(fillRule, lock100, sampleRow("ADAUSDT", livePrice = 100.0)))
        assertEquals(150.0, dcaEngine.virtualEquityUsd.value, 1e-6)

        val dcaRule = TelemetryRule(
            id = "dca_cash_rule",
            name = "DCA Cash Rule",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 2,
                    stopLossPct = 5.0,
                    takeProfitPct = 10.0,
                    maxDcaEntries = 2,
                    minDcaStepPct = 1.0,
                    dcaRiskPct = 0.5
                )
            )
        )
        val dcaAction = dcaRule.actions.single() as PaperBotAction
        val solRow = sampleRow("SOLUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L)
        val sol1 = dcaEngine.openPosition(dcaRule, dcaAction, solRow)
        assertNotNull(sol1)
        assertEquals(100.0, sol1!!.marginUsd, 1e-6)
        assertEquals(50.0, dcaEngine.virtualEquityUsd.value, 1e-6)

        // Adverse move to 98.0 wants ~$99.60 DCA tranche 2, but free cash is only $50.00 -> must skip cleanly without shrinking
        assertNull(dcaEngine.openPosition(dcaRule, dcaAction, solRow.copy(livePrice = 98.0, updatedAtMs = 1_030_000L)))
        assertEquals(1, dcaEngine.openPositions.value.first { it.symbol == "SOLUSDT" }.entryCount)
        assertEquals(50.0, dcaEngine.virtualEquityUsd.value, 1e-6)
        assertTrue(dcaEngine.lastSkipReason.value?.contains("DCA: insufficient free cash") == true)
    }

    @Test
    fun concurrencyCaps_enforceMaxConcurrentAndPerRule_withoutBlockingExistingDca() {
        val file = File(tempFolder.root, "paper_bot_concurrency_caps.json")
        val engine = PaperBotEngine(file).apply {
            disableDca = false
            maxConcurrentPositions = 6
            maxOpenPositionsPerRule = 2
        }
        fun makeRule(id: String) = TelemetryRule(
            id = id,
            name = "Rule $id",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 2,
                    stopLossPct = 5.0,
                    takeProfitPct = 10.0,
                    positionRiskPct = 0.25,
                    maxDcaEntries = 2,
                    minDcaStepPct = 1.0,
                    dcaRiskPct = 0.25
                )
            )
        )
        val r1 = makeRule("r1")
        val r2 = makeRule("r2")
        val r3 = makeRule("r3")
        val r4 = makeRule("r4")
        val a1 = r1.actions.single() as PaperBotAction
        val a2 = r2.actions.single() as PaperBotAction
        val a3 = r3.actions.single() as PaperBotAction
        val a4 = r4.actions.single() as PaperBotAction

        // Rule 1 opens 2 positions; 3rd open for Rule 1 is blocked by per-rule cap = 2
        assertNotNull(engine.openPosition(r1, a1, sampleRow("BTCUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L)))
        assertNotNull(engine.openPosition(r1, a1, sampleRow("ETHUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L)))
        assertNull(engine.openPosition(r1, a1, sampleRow("SOLUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L)))
        assertTrue(engine.lastSkipReason.value?.contains("max 2 open positions") == true)

        // Fill up to maxConcurrentPositions = 6 across r2 and r3; 7th position by r4 is blocked by global cap = 6
        assertNotNull(engine.openPosition(r2, a2, sampleRow("SOLUSDT", livePrice = 100.0)))
        assertNotNull(engine.openPosition(r2, a2, sampleRow("AVAXUSDT", livePrice = 100.0)))
        assertNotNull(engine.openPosition(r3, a3, sampleRow("ADAUSDT", livePrice = 100.0)))
        assertNotNull(engine.openPosition(r3, a3, sampleRow("LINKUSDT", livePrice = 100.0)))
        assertEquals(6, engine.openPositions.value.size)

        assertNull(engine.openPosition(r4, a4, sampleRow("XRPUSDT", livePrice = 100.0)))
        assertTrue(engine.lastSkipReason.value?.contains("max concurrent positions reached (6)") == true)

        // Even while global (6/6) and per-rule (2/2) caps are saturated, DCA on existing same-ruleId BTCUSDT succeeds!
        val btcDca = engine.openPosition(r1, a1, sampleRow("BTCUSDT", livePrice = 98.0, updatedAtMs = 1_030_000L))
        assertNotNull(btcDca)
        assertEquals(2, btcDca!!.entryCount)
        assertEquals(6, engine.openPositions.value.size)
    }

    @Test
    fun crossRuleDca_rejectsSameSymbolTimeframeSideWithDifferentRuleId() {
        val file = File(tempFolder.root, "paper_bot_cross_rule_dca.json")
        val engine = PaperBotEngine(file).apply { disableDca = false }
        val action = PaperBotAction(
            side = "LONG",
            maxLeverage = 2,
            stopLossPct = 5.0,
            takeProfitPct = 10.0,
            maxDcaEntries = 2,
            minDcaStepPct = 1.0,
            dcaRiskPct = 0.5
        )
        val ruleA = TelemetryRule(
            id = "rule_a_dca",
            name = "Rule Alpha",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(action)
        )
        val ruleB = TelemetryRule(
            id = "rule_b_dca",
            name = "Rule Beta",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(action)
        )

        val row = sampleRow(symbol = "BTCUSDT", timeframe = "5m", livePrice = 100.0, updatedAtMs = 1_000_000L)
        val openedA = engine.openPosition(ruleA, action, row)
        assertNotNull(openedA)
        assertEquals(1, openedA!!.entryCount)

        // Same (BTCUSDT, 5m, LONG) on qualifying adverse step (-2%) by different ruleId MUST be rejected
        assertNull(engine.openPosition(ruleB, action, row.copy(livePrice = 98.0, updatedAtMs = 1_030_000L)))
        assertTrue(engine.lastSkipReason.value?.contains("open position owned by Rule Alpha") == true)
        assertEquals(1, engine.openPositions.value.single().entryCount)
        assertEquals("rule_a_dca", engine.openPositions.value.single().ruleId)
    }

    @Test
    fun fundingSettlement_4hRollover_isIdempotentWithinWindow_andHandlesPositiveNegativeForBothSides() {
        val file = File(tempFolder.root, "paper_bot_funding_4h.json")
        val engine = PaperBotEngine(file).apply {
            maxConcurrentPositions = 6
            maxOpenPositionsPerRule = 2
        }
        val shortRule = TelemetryRule(
            id = "fund_4h_short",
            name = "4h Short",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 10.0, takeProfitPct = 10.0, positionRiskPct = 0.1))
        )
        val longRule = TelemetryRule(
            id = "fund_4h_long",
            name = "4h Long",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(PaperBotAction(side = "LONG", maxLeverage = 3, stopLossPct = 10.0, takeProfitPct = 10.0, positionRiskPct = 0.1))
        )
        val t04 = 14_400_000L // 04:00 UTC boundary
        val t08 = 28_800_000L // 08:00 UTC boundary (4h later)

        val openedShort = engine.openPosition(
            shortRule,
            shortRule.actions.single() as PaperBotAction,
            sampleRow(symbol = "RIVERUSDT", livePrice = 100.0, updatedAtMs = t04 - 1_800_000L)
        )!!
        val openedLong = engine.openPosition(
            longRule,
            longRule.actions.single() as PaperBotAction,
            sampleRow(symbol = "DOGEUSDT", livePrice = 100.0, updatedAtMs = t04 - 1_800_000L)
        )!!
        // Both have $10 margin * 3x = $30 notional
        assertEquals(30.0, openedShort.notionalUsd, 1e-9)
        assertEquals(30.0, openedLong.notionalUsd, 1e-9)

        // Pre-boundary tick at 03:50 records scheduledFundingTimeMs = t04 without settling
        assertEquals(0, engine.onLivePriceTick("RIVERUSDT", 100.0, nowMs = t04 - 600_000L, lastFundingRate = 0.001, nextFundingTimeMs = t04))
        assertEquals(0, engine.onLivePriceTick("DOGEUSDT", 100.0, nowMs = t04 - 600_000L, lastFundingRate = 0.001, nextFundingTimeMs = t04))
        assertEquals(0.0, engine.openPositions.value.first { it.symbol == "RIVERUSDT" }.fundingPaidUsd, 1e-9)
        assertEquals(0.0, engine.openPositions.value.first { it.symbol == "DOGEUSDT" }.fundingPaidUsd, 1e-9)

        // At 04:01 (after Binance already rolled nextFundingTimeMs to 08:00): MUST still settle 04:00 (+0.001 -> SHORT receives -$0.03, LONG pays +$0.03)
        assertEquals(0, engine.onLivePriceTick("RIVERUSDT", 100.0, nowMs = t04 + 60_000L, lastFundingRate = 0.001, nextFundingTimeMs = t08))
        assertEquals(0, engine.onLivePriceTick("DOGEUSDT", 100.0, nowMs = t04 + 60_000L, lastFundingRate = 0.001, nextFundingTimeMs = t08))
        assertEquals(-0.03, engine.openPositions.value.first { it.symbol == "RIVERUSDT" }.fundingPaidUsd, 1e-9)
        assertEquals(0.03, engine.openPositions.value.first { it.symbol == "DOGEUSDT" }.fundingPaidUsd, 1e-9)

        // Additional tick inside [04:00, 08:00) window MUST remain idempotent (no double charge)
        assertEquals(0, engine.onLivePriceTick("RIVERUSDT", 100.0, nowMs = t04 + 3_600_000L, lastFundingRate = 0.001, nextFundingTimeMs = t08))
        assertEquals(0, engine.onLivePriceTick("DOGEUSDT", 100.0, nowMs = t04 + 3_600_000L, lastFundingRate = 0.001, nextFundingTimeMs = t08))
        assertEquals(-0.03, engine.openPositions.value.first { it.symbol == "RIVERUSDT" }.fundingPaidUsd, 1e-9)
        assertEquals(0.03, engine.openPositions.value.first { it.symbol == "DOGEUSDT" }.fundingPaidUsd, 1e-9)

        // At 08:01 with NEGATIVE funding rate (-0.0005): SHORT pays +$0.015 (total -0.015), LONG receives -$0.015 (total +0.015)
        val t12 = 43_200_000L
        assertEquals(0, engine.onLivePriceTick("RIVERUSDT", 100.0, nowMs = t08 + 60_000L, lastFundingRate = -0.0005, nextFundingTimeMs = t12))
        assertEquals(0, engine.onLivePriceTick("DOGEUSDT", 100.0, nowMs = t08 + 60_000L, lastFundingRate = -0.0005, nextFundingTimeMs = t12))
        assertEquals(-0.015, engine.openPositions.value.first { it.symbol == "RIVERUSDT" }.fundingPaidUsd, 1e-9)
        assertEquals(0.015, engine.openPositions.value.first { it.symbol == "DOGEUSDT" }.fundingPaidUsd, 1e-9)
    }

    @Test
    fun maxHoldMinutes_closesWithMaxHold_andDoesNotDoubleCloseOnSameTickSlOrTp() {
        val file = File(tempFolder.root, "paper_bot_max_hold.json")
        val engine = PaperBotEngine(file)
        val maxHoldRule = TelemetryRule(
            id = "max_hold_rule",
            name = "Max Hold Rule",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(
                PaperBotAction(
                    side = "LONG",
                    maxLeverage = 4,
                    stopLossPct = 5.0,
                    takeProfitPct = 10.0,
                    positionRiskPct = 1.0,
                    maxHoldMinutes = 15
                )
            )
        )
        val action = maxHoldRule.actions.single() as PaperBotAction
        val openedAt = 1_000_000L
        val pos1 = engine.openPosition(maxHoldRule, action, sampleRow("BTCUSDT", livePrice = 100.0, updatedAtMs = openedAt))
        assertNotNull(pos1)
        assertEquals(15, pos1!!.maxHoldMinutes)

        // Before 15m -> stays open
        assertEquals(0, engine.onLivePriceTick("BTCUSDT", 102.0, nowMs = openedAt + 14 * 60_000L + 59_000L))
        assertEquals(1, engine.openPositions.value.size)

        // At 15m -> closes cleanly with MAX_HOLD
        assertEquals(1, engine.onLivePriceTick("BTCUSDT", 103.0, nowMs = openedAt + 15 * 60_000L))
        assertTrue(engine.openPositions.value.isEmpty())
        assertEquals(1, engine.closedPositions.value.size)
        assertEquals(PaperBotEngine.REASON_MAX_HOLD, engine.closedPositions.value.first().exitReason)

        // Same-tick TP + maxHold collision: SL/TP takes priority and closes ONCE (no double-close)
        val opened2At = 5_000_000L
        val pos2 = engine.openPosition(maxHoldRule, action, sampleRow("ETHUSDT", livePrice = 100.0, updatedAtMs = opened2At))
        assertNotNull(pos2)
        // Tick after maxHold (16m) where TP (+10% -> 110.0) also triggers simultaneously
        assertEquals(1, engine.onLivePriceTick("ETHUSDT", 112.0, nowMs = opened2At + 16 * 60_000L))
        assertTrue(engine.openPositions.value.isEmpty())
        assertEquals(2, engine.closedPositions.value.size)
        assertEquals(PaperBotEngine.REASON_TAKE_PROFIT, engine.closedPositions.value.first().exitReason)

        // Same-tick SL + maxHold collision via evaluateScanCycleForRow: closes ONCE as STOP_LOSS
        val opened3At = 9_000_000L
        val pos3 = engine.openPosition(maxHoldRule, action, sampleRow("SOLUSDT", livePrice = 100.0, updatedAtMs = opened3At))
        assertNotNull(pos3)
        val slAndMaxHoldRow = sampleRow("SOLUSDT", livePrice = 94.0, updatedAtMs = opened3At + 16 * 60_000L)
        assertEquals(1, engine.evaluateScanCycleForRow(slAndMaxHoldRow, rules = listOf(maxHoldRule)))
        assertTrue(engine.openPositions.value.isEmpty())
        assertEquals(3, engine.closedPositions.value.size)
        assertEquals(PaperBotEngine.REASON_STOP_LOSS, engine.closedPositions.value.first().exitReason)
    }

    @Test
    fun skipLog_persistsAcrossReloadAndTradeOpens_withoutAlteringBotArchiveOrTradesSchemas() {
        val file = File(tempFolder.root, "paper_bot_skip_log_test.json")
        val cache = ExchangeInfoCache()
        cache.updateFromJson(
            """
            {
              "symbols": [
                {
                  "symbol": "TINYUSDT",
                  "contractType": "PERPETUAL",
                  "status": "TRADING",
                  "quoteAsset": "USDT",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "50.0"}
                  ]
                },
                {
                  "symbol": "OKUSDT",
                  "contractType": "PERPETUAL",
                  "status": "TRADING",
                  "quoteAsset": "USDT",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "5.0"}
                  ]
                }
              ]
            }
            """.trimIndent(),
            nowMs = 1_000_000L
        )
        val engine = PaperBotEngine(file, cache)

        val tinyRule = TelemetryRule(
            id = "short_oineg_eff1x_bot_5m",
            name = "short_oineg_eff1x_bot_5m",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 1,
                    stopLossPct = 10.0,
                    takeProfitPct = 10.0,
                    positionRiskPct = 0.1,
                    maxDcaEntries = 1
                )
            )
        )
        val tinyAction = tinyRule.actions.single() as PaperBotAction
        // 1) Min-notional skip is recorded in skipLog
        assertNull(engine.openPosition(tinyRule, tinyAction, sampleRow("TINYUSDT", livePrice = 100.0, updatedAtMs = 2_000_000L)))
        assertEquals(1, engine.skipLog.value.size)
        assertTrue(engine.skipLog.value.first().reason.contains("minNotional"))
        assertEquals("short_oineg_eff1x_bot_5m", engine.skipLog.value.first().ruleId)

        // 2) Previously silent invalid-side skip is also recorded
        val badSideAction = tinyAction.copy(side = "FLAT")
        assertNull(engine.openPosition(tinyRule, badSideAction, sampleRow("OKUSDT", livePrice = 100.0, updatedAtMs = 2_005_000L)))
        assertEquals(2, engine.skipLog.value.size)
        assertTrue(engine.skipLog.value.first().reason.contains("invalid side"))

        // 3) Successful open clears _lastSkipReason, but preserves skipLog!
        val okPos = engine.openPosition(tinyRule, tinyAction, sampleRow("OKUSDT", livePrice = 100.0, updatedAtMs = 2_010_000L))
        assertNotNull(okPos)
        assertNull(engine.lastSkipReason.value)
        assertEquals(2, engine.skipLog.value.size)

        // 4) Reloading from disk preserves skipLog AND archive JSON remains strictly unchanged schema
        val reloaded = PaperBotEngine(file, cache)
        assertEquals(2, reloaded.skipLog.value.size)
        assertEquals(1, reloaded.openPositions.value.size)
        val archiveJson = reloaded.exportArchiveJson()
        assertFalse(archiveJson.contains("skipLog"))
        assertFalse(archiveJson.contains("minNotional"))
        val csvLines = reloaded.exportClosedPositionsCsv().trimEnd().lines()
        assertEquals(1, csvLines.size)
        assertTrue(csvLines[0].endsWith(",exportSchemaVersion"))

        // 5) clearSkipLog clears both memory and sidecar file
        reloaded.clearSkipLog()
        assertTrue(reloaded.skipLog.value.isEmpty())
        assertTrue(PaperBotEngine(file, cache).skipLog.value.isEmpty())
    }
}
