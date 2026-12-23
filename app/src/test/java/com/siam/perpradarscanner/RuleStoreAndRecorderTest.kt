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
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.RuleStore
import com.siam.perpradarscanner.data.model.Card8Breakdown
import com.siam.perpradarscanner.data.model.ExitClassificationState
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
import com.siam.perpradarscanner.data.rule.RecordedScanPoint
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryExtractor
import com.siam.perpradarscanner.data.rule.TelemetryHistoryBuffer
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RuleStoreAndRecorderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleRow(
        symbol: String = "SOLUSDT",
        timeframe: String = "5m",
        livePrice: Double = 100.0,
        updatedAtMs: Long = 1_000_000L
    ): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = timeframe,
        livePrice = livePrice,
        activeCandleOpen = 99.0,
        priceChange24hPct = 21.5,
        quoteVolume24h = 500_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(capitalRatio = 1.4),
        card6 = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS",
            oiDeltaPercent = 1.25,
            oiDelta20Pct = 2.6,
            oiRegime20 = "NEW LONG EXPANSION"
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE BUYING",
            deltaPct = 14.0,
            debugState = WyckoffDebugState(effortRatio = 1.55)
        ),
        card8 = Card8FlowConsensusState(
            structuralDirectionScore = 84,
            tacticalDirectionScore = 76,
            inventoryScore = 78,
            crowdingRiskScore = 24,
            tradeabilityScore = 86,
            tradeabilityTier = "PREMIUM",
            campaignStage = "EARLY BULL"
        ),
        valtState = ValtVolatilityState(
            volScaleFactor = 1.0,
            rawIntensityYardstick = 1.8,
            latestRawMovePct = 1.2,
            isDeadMarket = false
        ),
        confirmedStage = "EARLY BULL",
        confirmedBearSubStage = BearSubStage.NONE,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = emptyList(),
        isChoppy = false,
        cleanBullChecklist = CleanGateChecklist(isClean = true),
        cleanBearChecklist = CleanGateChecklist(isClean = false),
        isAPlusLongSignal = true,
        isAPlusShortSignal = false,
        isNearEarlyBull = false,
        updatedAtMs = updatedAtMs
    )

    @Test
    fun ruleJson_roundTripsPolymorphicRules_andClampsDeserializedPaperBotAction() {
        val original = listOf(
            TelemetryRule(
                id = "custom_poly",
                name = "Polymorphic Rule",
                enabled = true,
                timeframeFilter = "15m",
                cooldownScans = 4,
                conditions = ConditionGroup(
                    all = listOf(
                        NumericCondition(NumericField.STRUCT, NumericOp.GTE, 80.0),
                        EnumCondition(
                            field = EnumField.OI_REGIME,
                            op = EnumOp.CHANGED_FROM_TO,
                            fromValue = "NEW SHORTS",
                            value = "SHORT EXIT",
                            lookbackScans = 1
                        )
                    ),
                    any = listOf(
                        BooleanCondition(BooleanField.IS_A_PLUS_LONG, BooleanOp.IS, true)
                    )
                ),
                actions = listOf(
                    AlertAction("Alert Title", "HIGH"),
                    RecordEventAction("TAG_REC", 8),
                    TagEventAction("TAG_OUT", 45),
                    PaperBotAction(side = "long", maxLeverage = 3, stopLossPct = 1.5, takeProfitPct = 3.5)
                )
            )
        )

        val encoded = RuleJson.encodeRules(original)
        assertTrue(encoded.contains("\"type\":\"numeric\""))
        assertTrue(encoded.contains("\"type\":\"paper_bot\""))

        val decoded = RuleJson.decodeRules(encoded)
        assertEquals(original, decoded)

        // Malicious / oversized JSON must still clamp PaperBotAction on deserialization
        val maliciousJson = """
            [
              {
                "id": "malicious_bot",
                "name": "Unsafe Bot",
                "enabled": true,
                "conditions": {
                  "all": [
                    {"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "IS", "value": true}
                  ]
                },
                "actions": [
                  {
                    "type": "paper_bot",
                    "side": " short ",
                    "maxLeverage": 99,
                    "stopLossPct": 0.1,
                    "takeProfitPct": 4.0,
                    "positionRiskPct": 8.0,
                    "isolatedMarginOnly": false,
                    "unknownFutureField": 123
                  }
                ]
              }
            ]
        """.trimIndent()

        val clampedRules = RuleJson.decodeRules(maliciousJson)
        assertEquals(1, clampedRules.size)
        val bot = clampedRules.first().actions.first() as PaperBotAction
        assertEquals("SHORT", bot.side)
        assertEquals(PaperBotAction.MAX_LEVERAGE, bot.maxLeverage)
        assertEquals(PaperBotAction.MIN_SL_PCT, bot.stopLossPct, 1e-9)
        assertEquals(PaperBotAction.MAX_POSITION_RISK_PCT, bot.positionRiskPct, 1e-9)
        assertTrue(bot.isolatedMarginOnly)
    }

    @Test
    fun ruleStore_seedsDefaults_persistsMutations_andRecoversFromCorruptJson() {
        val file = File(tempFolder.root, "telemetry_rules.json")
        assertFalse(file.exists())

        val store = RuleStore(file)
        assertTrue(file.exists())

        val seeded = store.rules.value
        assertEquals(7, seeded.size)
        assertTrue(seeded.first { it.id == "preset_exhaustion_fade" }.enabled)
        assertTrue(seeded.first { it.id == "preset_aplus_long_harvester" }.enabled)
        assertTrue(seeded.first { it.id == "preset_aplus_short_harvester" }.enabled)
        assertTrue(seeded.first { it.id == "preset_bull_trend_harvester" }.enabled)
        assertTrue(seeded.first { it.id == "preset_short_trap_harvester" }.enabled)
        assertFalse(seeded.first { it.id == "preset_oi_squeeze_flip" }.enabled)
        assertFalse(seeded.first { it.id == "preset_distribution_fade_sniper" }.enabled)
        assertTrue(seeded.none { it.id == "preset_aplus_harvester" })
        assertTrue(seeded.all { !RuleStore.isBuiltInRuleId(it.id) })

        // Toggle & upsert persist to disk
        store.toggleRule("preset_oi_squeeze_flip")
        val customRule = TelemetryRule(
            id = "custom_1",
            name = "Custom Test",
            conditions = ConditionGroup(
                all = listOf(NumericCondition(NumericField.TRADE, NumericOp.GTE, 75.0))
            ),
            actions = listOf(AlertAction("Test"))
        )
        store.upsertRule(customRule)

        val reloaded = RuleStore(file)
        assertEquals(8, reloaded.rules.value.size)
        assertTrue(reloaded.rules.value.first { it.id == "preset_oi_squeeze_flip" }.enabled)
        assertEquals("Custom Test", reloaded.rules.value.first { it.id == "custom_1" }.name)

        // Any rule (custom or preset) can be deleted, and resetDefaults restores all presets
        reloaded.deleteRule("custom_1")
        reloaded.deleteRule("preset_exhaustion_fade")
        assertEquals(6, reloaded.rules.value.size)

        val afterDelete = RuleStore(file)
        assertEquals(6, afterDelete.rules.value.size)
        assertTrue(afterDelete.rules.value.none { it.id == "custom_1" })
        assertTrue(afterDelete.rules.value.none { it.id == "preset_exhaustion_fade" })

        afterDelete.resetDefaults()
        assertEquals(7, afterDelete.rules.value.size)
        assertTrue(afterDelete.rules.value.any { it.id == "preset_exhaustion_fade" })
        assertFalse(afterDelete.rules.value.first { it.id == "preset_oi_squeeze_flip" }.enabled)
        assertFalse(afterDelete.rules.value.first { it.id == "preset_distribution_fade_sniper" }.enabled)

        // Corrupt file falls back cleanly to defaults
        file.writeText("{not valid json", Charsets.UTF_8)
        val recovered = RuleStore(file)
        assertEquals(7, recovered.rules.value.size)
    }

    @Test
    fun ruleEventRecorder_capturesHistory_resolvesOnLivePriceTick_andExportsCsv() {
        val eventsFile = File(tempFolder.root, "rule_events.json")
        val recorder = RuleEventRecorder(eventsFile)

        val rule = RuleStore.defaultPresets().first { it.id == "preset_aplus_long_harvester" }
        val recordAction = RecordEventAction(tag = "A_PLUS_LONG", includeHistoryScans = 10)
        val tagAction = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30)

        val r1 = sampleRow(symbol = "SOLUSDT", livePrice = 98.5, updatedAtMs = 1_000_000L)
        val r2 = sampleRow(symbol = "SOLUSDT", livePrice = 100.0, updatedAtMs = 1_060_000L)

        val recorded = recorder.recordSnapshotEvent(
            rule = rule,
            action = recordAction,
            historySnapshots = listOf(r1, r2),
            matchedConditionsSummary = listOf("A+ Long Signal == true")
        )
        assertNotNull(recorded)
        // Ordinary rules default to 0 historical pre-trigger scans (t0 only), even when legacy includeHistoryScans=10
        assertEquals(1, recorded?.historyPoints?.size)
        assertTrue(recorded?.priorHistoryPoints?.isEmpty() == true)
        assertEquals(100.0, recorded?.historyPoints?.last()?.livePrice ?: 0.0, 1e-9)

        val outcome = recorder.registerOutcomeTag(rule, tagAction, r2)
        assertNotNull(outcome)
        val targetMs = 1_060_000L + 30 * 60_000L
        assertEquals(targetMs, outcome?.targetAtMs)
        assertFalse(outcome?.isResolved ?: true)

        // Before targetAtMs: tick must NOT resolve
        assertEquals(0, recorder.onLivePriceTick("SOLUSDT", 104.0, nowMs = targetMs - 1L))
        assertFalse(recorder.trackedOutcomes.value.first().isResolved)

        // Wrong symbol does NOT resolve
        assertEquals(0, recorder.onLivePriceTick("BTCUSDT", 70_000.0, nowMs = targetMs + 100L))

        // At/after targetAtMs: resolves forward return (+5.0%)
        val resolvedCount = recorder.onLivePriceTick("SOLUSDT", 105.0, nowMs = targetMs)
        assertEquals(1, resolvedCount)

        val resolved = recorder.trackedOutcomes.value.first()
        assertTrue(resolved.isResolved)
        assertEquals(105.0, resolved.resolvedPrice ?: 0.0, 1e-9)
        assertEquals(5.0, resolved.forwardReturnPct ?: 0.0, 1e-6)

        // Persisted across reload
        val reloaded = RuleEventRecorder(eventsFile)
        assertEquals(1, reloaded.recordedEvents.value.size)
        assertEquals(1, reloaded.trackedOutcomes.value.size)
        assertTrue(reloaded.trackedOutcomes.value.first().isResolved)
        assertNull(reloaded.onLivePriceTick("SOLUSDT", 110.0, nowMs = targetMs + 60_000L).let { if (it == 0) null else it })

        // CSV export contains header, trigger features, entryPrice, resolvedPrice, forwardReturnPct, flowRegime, expectedSide, directionalReturnPct, resolvedAtMs, exportSchemaVersion
        val csv = reloaded.exportOutcomesCsv()
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("id,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes,targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct,struct,"))
        assertTrue(lines[0].endsWith(",confirmedStage,oiRegime,flowRegime,expectedSide,directionalReturnPct,resolvedAtMs,exportSchemaVersion,closedDeltaPct,buySharePct,sellSharePct"))
        assertTrue(lines[1].contains("SOLUSDT"))
        assertTrue(lines[1].contains(",100,105,5.0000,"))
        assertTrue(lines[1].contains(",84,76,78,24,86,"))
        assertTrue(lines[1].contains(",EXPANSIVE BUYING,LONG,5.0000,$targetMs,scanner_outcomes_v2,"))
    }

    @Test
    fun ruleEventRecorder_invertsShortEffectiveReturn_populatesFlowRegime_andDeserializesLegacyArchive() {
        val eventsFile = File(tempFolder.root, "directional_events.json")
        val recorder = RuleEventRecorder(eventsFile)

        // 1) SHORT paper-bot rule (preset_distribution_fade_sniper)
        val shortSniper = RuleStore.defaultPresets().first { it.id == "preset_distribution_fade_sniper" }
        val shortRow = sampleRow(symbol = "ETHUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L).let {
            it.copy(card7 = it.card7.copy(activeRegime = "ASK ABSORPTION"))
        }
        val shortOutcome = recorder.registerOutcomeTag(
            rule = shortSniper,
            action = TagEventAction(tag = "DIST_FADE_SNIPER", trackOutcomeMinutes = 15),
            currentRow = shortRow
        )
        assertNotNull(shortOutcome)
        assertEquals("SHORT", shortOutcome?.expectedSide)
        assertEquals("ASK ABSORPTION", shortOutcome?.flowRegime)

        // Price squeezes +5.69% against the short -> raw forwardReturnPct = +5.69, effectiveReturnPct = -5.69
        val targetMs = 1_000_000L + 15 * 60_000L
        assertEquals(1, recorder.onLivePriceTick("ETHUSDT", 105.69, nowMs = targetMs))
        val resolvedShort = recorder.trackedOutcomes.value.first { it.symbol == "ETHUSDT" }
        assertEquals(5.69, resolvedShort.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(-5.69, resolvedShort.effectiveReturnPct ?: 0.0, 1e-6)

        // 2) Tag-inferred SHORT (*FADE*), SHORT_TRAP_LONG_HARVEST -> LONG, BULL_TREND_HARVEST -> LONG, A_PLUS_SHORT -> SHORT, and neutral tag (null expectedSide)
        val fadeRule = RuleStore.defaultPresets().first { it.id == "preset_exhaustion_fade" }
        val shortTrapRule = RuleStore.defaultPresets().first { it.id == "preset_short_trap_harvester" }
        val bullTrendRule = RuleStore.defaultPresets().first { it.id == "preset_bull_trend_harvester" }
        val aPlusShortRule = RuleStore.defaultPresets().first { it.id == "preset_aplus_short_harvester" }
        val neutralRule = RuleStore.defaultPresets().first { it.id == "preset_oi_squeeze_flip" }
        val btcRow = sampleRow(symbol = "BTCUSDT", livePrice = 200.0, updatedAtMs = 2_000_000L)
        val solRow = sampleRow(symbol = "SOLUSDT", livePrice = 100.0, updatedAtMs = 2_000_000L)
        val avaxRow = sampleRow(symbol = "AVAXUSDT", livePrice = 50.0, updatedAtMs = 2_000_000L)
        val linkRow = sampleRow(symbol = "LINKUSDT", livePrice = 20.0, updatedAtMs = 2_000_000L)
        val xrpRow = sampleRow(symbol = "XRPUSDT", livePrice = 100.0, updatedAtMs = 2_000_000L)

        val fadeOutcome = recorder.registerOutcomeTag(fadeRule, TagEventAction("EXHAUSTION_FADE", 10), btcRow)
        val trapOutcome = recorder.registerOutcomeTag(shortTrapRule, TagEventAction("SHORT_TRAP_LONG_HARVEST", 10), solRow)
        val bullOutcome = recorder.registerOutcomeTag(bullTrendRule, TagEventAction("BULL_TREND_HARVEST", 10), avaxRow)
        val aPlusShortOutcome = recorder.registerOutcomeTag(aPlusShortRule, TagEventAction("A_PLUS_SHORT", 10), linkRow)
        val neutralOutcome = recorder.registerOutcomeTag(neutralRule, TagEventAction("OI_SQUEEZE_FLIP", 10), xrpRow)
        assertEquals("SHORT", fadeOutcome?.expectedSide)
        assertEquals("LONG", trapOutcome?.expectedSide)
        assertEquals("LONG", bullOutcome?.expectedSide)
        assertEquals("SHORT", aPlusShortOutcome?.expectedSide)
        assertNull(neutralOutcome?.expectedSide)

        assertEquals(1, recorder.onLivePriceTick("BTCUSDT", 190.0, nowMs = 2_000_000L + 10 * 60_000L))
        assertEquals(1, recorder.onLivePriceTick("SOLUSDT", 106.0, nowMs = 2_000_000L + 10 * 60_000L))
        assertEquals(1, recorder.onLivePriceTick("AVAXUSDT", 54.0, nowMs = 2_000_000L + 10 * 60_000L))
        assertEquals(1, recorder.onLivePriceTick("LINKUSDT", 19.0, nowMs = 2_000_000L + 10 * 60_000L))
        assertEquals(1, recorder.onLivePriceTick("XRPUSDT", 104.0, nowMs = 2_000_000L + 10 * 60_000L))

        val resolvedFade = recorder.trackedOutcomes.value.first { it.symbol == "BTCUSDT" }
        assertEquals(-5.0, resolvedFade.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(5.0, resolvedFade.effectiveReturnPct ?: 0.0, 1e-6)

        val resolvedTrap = recorder.trackedOutcomes.value.first { it.symbol == "SOLUSDT" }
        assertEquals(6.0, resolvedTrap.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(6.0, resolvedTrap.effectiveReturnPct ?: 0.0, 1e-6)

        val resolvedBull = recorder.trackedOutcomes.value.first { it.symbol == "AVAXUSDT" }
        assertEquals(8.0, resolvedBull.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(8.0, resolvedBull.effectiveReturnPct ?: 0.0, 1e-6)

        val resolvedAPlusShort = recorder.trackedOutcomes.value.first { it.symbol == "LINKUSDT" }
        assertEquals(-5.0, resolvedAPlusShort.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(5.0, resolvedAPlusShort.effectiveReturnPct ?: 0.0, 1e-6)

        val resolvedNeutral = recorder.trackedOutcomes.value.first { it.symbol == "XRPUSDT" }
        assertEquals(4.0, resolvedNeutral.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(4.0, resolvedNeutral.effectiveReturnPct ?: 0.0, 1e-6)

        val csvLines = recorder.exportOutcomesCsv().trim().lines()
        assertEquals(7, csvLines.size)
        val ethCsvLine = csvLines.first { it.contains("ETHUSDT") }
        assertTrue(ethCsvLine.contains(",100,105.69,5.6900,"))
        assertTrue(ethCsvLine.contains(",ASK ABSORPTION,SHORT,-5.6900,$targetMs,scanner_outcomes_v2,"))

        val solCsvLine = csvLines.first { it.contains("SOLUSDT") }
        assertTrue(solCsvLine.contains(",EXPANSIVE BUYING,LONG,6.0000,${2_000_000L + 10 * 60_000L},scanner_outcomes_v2,"))

        val avaxCsvLine = csvLines.first { it.contains("AVAXUSDT") }
        assertTrue(avaxCsvLine.contains(",EXPANSIVE BUYING,LONG,8.0000,${2_000_000L + 10 * 60_000L},scanner_outcomes_v2,"))

        val xrpCsvLine = csvLines.first { it.contains("XRPUSDT") }
        assertTrue(xrpCsvLine.contains(",EXPANSIVE BUYING,,4.0000,${2_000_000L + 10 * 60_000L},scanner_outcomes_v2,"))

        // 3) Legacy / mislabeled archive repair on loadFromDisk()
        val legacyJson = """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "legacy_neutral",
                  "ruleId": "preset_oi_squeeze_flip",
                  "ruleName": "OI Squeeze Flip Alert",
                  "tag": "OI_SQUEEZE_FLIP",
                  "symbol": "DOGEUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 1000000,
                  "entryPrice": 0.2,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 2800000,
                  "triggerFeatures": {
                    "timestampMs": 1000000,
                    "livePrice": 0.2,
                    "struct": 55,
                    "tact": 60,
                    "inv": 58,
                    "crowd": 30,
                    "trade": 75,
                    "oiDeltaPct": 1.1,
                    "oi20bPct": 2.2,
                    "effortRatio": 1.4,
                    "volScale": 1.0,
                    "change24hPct": 8.0,
                    "confirmedStage": "EARLY BULL",
                    "oiRegime": "SHORT EXIT",
                    "flowRegime": "THIN-ASK DRIFT"
                  },
                  "resolvedPrice": 0.21,
                  "forwardReturnPct": 5.0,
                  "resolvedAtMs": 2800000,
                  "isResolved": true
                },
                {
                  "id": "mislabeled_short_trap",
                  "ruleId": "preset_short_trap_harvester",
                  "ruleName": "Short Trap Squeeze Harvester",
                  "tag": "SHORT_TRAP_LONG_HARVEST",
                  "symbol": "ADAUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 1000000,
                  "entryPrice": 1.0,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 2800000,
                  "triggerFeatures": {
                    "timestampMs": 1000000,
                    "livePrice": 1.0,
                    "struct": 72,
                    "tact": 68,
                    "inv": 70,
                    "crowd": 28,
                    "trade": 76,
                    "oiDeltaPct": 1.4,
                    "oi20bPct": 2.1,
                    "effortRatio": 1.3,
                    "volScale": 1.0,
                    "change24hPct": 6.0,
                    "confirmedStage": "EARLY BULL",
                    "oiRegime": "SHORT EXIT",
                    "flowRegime": "SHORT TRAP"
                  },
                  "expectedSide": "SHORT",
                  "resolvedPrice": 1.04,
                  "forwardReturnPct": 4.0,
                  "resolvedAtMs": 2800000,
                  "isResolved": true
                },
                {
                  "id": "missing_bull_trend",
                  "ruleId": "preset_bull_trend_harvester",
                  "ruleName": "Clean Bull Trend Harvester",
                  "tag": "BULL_TREND_HARVEST",
                  "symbol": "SUIUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 1000000,
                  "entryPrice": 2.0,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 2800000,
                  "triggerFeatures": {
                    "timestampMs": 1000000,
                    "livePrice": 2.0,
                    "struct": 78,
                    "tact": 74,
                    "inv": 72,
                    "crowd": 32,
                    "trade": 82,
                    "oiDeltaPct": 1.8,
                    "oi20bPct": 2.5,
                    "effortRatio": 1.4,
                    "volScale": 1.0,
                    "change24hPct": 9.0,
                    "confirmedStage": "ESTABLISHED BULL",
                    "oiRegime": "NEW LONGS",
                    "flowRegime": "EXPANSIVE BUYING"
                  },
                  "resolvedPrice": 2.1,
                  "forwardReturnPct": 5.0,
                  "resolvedAtMs": 2800000,
                  "isResolved": true
                },
                {
                  "id": "missing_crowd_exh_fade",
                  "ruleId": "custom_exh_fade",
                  "ruleName": "Crowd Exhaustion",
                  "tag": "CROWD_EXH_FADE",
                  "symbol": "PEPEUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 1000000,
                  "entryPrice": 100.0,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 2800000,
                  "triggerFeatures": {
                    "timestampMs": 1000000,
                    "livePrice": 100.0,
                    "struct": 25,
                    "tact": 30,
                    "inv": 35,
                    "crowd": 68,
                    "trade": 45,
                    "oiDeltaPct": -0.9,
                    "oi20bPct": -1.4,
                    "effortRatio": 1.2,
                    "volScale": 1.0,
                    "change24hPct": 24.0,
                    "confirmedStage": "BULL EXHAUSTION",
                    "oiRegime": "LONG EXIT",
                    "flowRegime": "ASK ABSORPTION"
                  },
                  "resolvedPrice": 94.0,
                  "forwardReturnPct": -6.0,
                  "resolvedAtMs": 2800000,
                  "isResolved": true
                }
              ]
            }
        """.trimIndent()
        val legacyFile = File(tempFolder.root, "legacy_events.json")
        legacyFile.writeText(legacyJson, Charsets.UTF_8)
        val legacyRecorder = RuleEventRecorder(legacyFile)

        val neutralLegacy: TrackedOutcomeEvent = legacyRecorder.trackedOutcomes.value.first { it.id == "legacy_neutral" }
        assertNull(neutralLegacy.expectedSide)
        assertEquals("", neutralLegacy.flowRegime)
        assertEquals(5.0, neutralLegacy.effectiveReturnPct ?: 0.0, 1e-6)

        val repairedTrap = legacyRecorder.trackedOutcomes.value.first { it.id == "mislabeled_short_trap" }
        assertEquals("LONG", repairedTrap.expectedSide)
        assertEquals(4.0, repairedTrap.effectiveReturnPct ?: 0.0, 1e-6)

        val repairedBull = legacyRecorder.trackedOutcomes.value.first { it.id == "missing_bull_trend" }
        assertEquals("LONG", repairedBull.expectedSide)
        assertEquals(5.0, repairedBull.effectiveReturnPct ?: 0.0, 1e-6)

        val repairedFade = legacyRecorder.trackedOutcomes.value.first { it.id == "missing_crowd_exh_fade" }
        assertEquals("SHORT", repairedFade.expectedSide)
        assertEquals(6.0, repairedFade.effectiveReturnPct ?: 0.0, 1e-6)

        val legacyCsvLines = legacyRecorder.exportOutcomesCsv().trim().lines()
        assertTrue(legacyCsvLines.first { it.contains("DOGEUSDT") }.endsWith(",THIN-ASK DRIFT,,5.0000,2800000,scanner_outcomes_v2,,,"))
        assertTrue(legacyCsvLines.first { it.contains("ADAUSDT") }.endsWith(",SHORT TRAP,LONG,4.0000,2800000,scanner_outcomes_v2,,,"))
        assertTrue(legacyCsvLines.first { it.contains("SUIUSDT") }.endsWith(",EXPANSIVE BUYING,LONG,5.0000,2800000,scanner_outcomes_v2,,,"))
        assertTrue(legacyCsvLines.first { it.contains("PEPEUSDT") }.endsWith(",ASK ABSORPTION,SHORT,6.0000,2800000,scanner_outcomes_v2,,,"))
    }

    @Test
    fun ruleEventRecorder_capsTrackedOutcomesAt2500AndPreservesAllInCsvAndReload() {
        assertEquals(2500, RuleEventRecorder.MAX_TRACKED_OUTCOMES)
        val eventsFile = File(tempFolder.root, "cap_2500_events.json")
        val recorder = RuleEventRecorder(eventsFile)

        val rule = RuleStore.defaultPresets().first { it.id == "preset_aplus_long_harvester" }
        val tagAction = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30)
        val totalInserted = RuleEventRecorder.MAX_TRACKED_OUTCOMES + 15

        for (i in 1..totalInserted) {
            val row = sampleRow(
                symbol = "SYM${i}USDT",
                livePrice = 100.0 + i,
                updatedAtMs = 1_000_000L + i * 1_000L
            )
            recorder.registerOutcomeTag(rule, tagAction, row)
        }

        val current = recorder.trackedOutcomes.value
        assertEquals(RuleEventRecorder.MAX_TRACKED_OUTCOMES, current.size)
        // Newest inserted rows are kept at head; oldest 15 are evicted
        assertEquals("SYM${totalInserted}USDT", current.first().symbol)
        assertEquals("SYM16USDT", current.last().symbol)

        // CSV exports all 2500 rows + header line
        val csvLines = recorder.exportOutcomesCsv().trim().lines()
        assertEquals(RuleEventRecorder.MAX_TRACKED_OUTCOMES + 1, csvLines.size)

        // Reload preserves all 2500 rows
        val reloaded = RuleEventRecorder(eventsFile)
        assertEquals(RuleEventRecorder.MAX_TRACKED_OUTCOMES, reloaded.trackedOutcomes.value.size)
        assertEquals(1000, RuleEventRecorder.MAX_RECORDED_EVENTS)
    }

    @Test
    fun paperBotAction_backwardCompatibleDeserialization_andNewBooleanFieldsRoundTrip() {
        // Legacy JSON without new invalidation fields deserializes with defaults
        val legacyRuleJson = """
            [
              {
                "id": "legacy_bot_rule",
                "name": "Legacy Bot Rule",
                "enabled": true,
                "conditions": {
                  "all": [{"type": "boolean", "field": "IS_DEAD_MARKET", "op": "IS", "value": false}]
                },
                "actions": [
                  {
                    "type": "paper_bot",
                    "side": "SHORT",
                    "maxLeverage": 3,
                    "stopLossPct": 2.0,
                    "takeProfitPct": 3.0,
                    "positionRiskPct": 1.0,
                    "isolatedMarginOnly": true
                  }
                ]
              }
            ]
        """.trimIndent()
        val legacyRule = RuleJson.decodeRules(legacyRuleJson).single()
        val legacyBot = legacyRule.actions.single() as PaperBotAction
        assertTrue(legacyBot.exitOnContradictoryFlags)
        assertNull(legacyBot.exitConditions)
        assertEquals(50, legacyBot.invalidationThreshold)
        assertEquals(2, legacyBot.invalidationConfirmationScans)
        assertEquals(2, legacyBot.maxDcaEntries)
        assertEquals(0.8, legacyBot.minDcaStepPct, 1e-9)
        assertEquals(0.5, legacyBot.dcaRiskPct, 1e-9)

        // New invalidation & DCA fields + IS_LEVERAGED_STANDOFF / HAS_SQUEEZE_RISK round-trip intact
        val exitConds = ConditionGroup(
            any = listOf(
                BooleanCondition(BooleanField.IS_LEVERAGED_STANDOFF, BooleanOp.IS, true),
                BooleanCondition(BooleanField.HAS_SQUEEZE_RISK, BooleanOp.IS, true)
            )
        )
        val modernRule = TelemetryRule(
            id = "modern_bot_rule",
            name = "Modern Bot Rule",
            conditions = ConditionGroup(
                all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 4,
                    stopLossPct = 1.5,
                    takeProfitPct = 4.0,
                    positionRiskPct = 0.75,
                    exitOnContradictoryFlags = false,
                    exitConditions = exitConds,
                    invalidationThreshold = 75,
                    invalidationConfirmationScans = 3,
                    maxDcaEntries = 3,
                    minDcaStepPct = 1.25,
                    dcaRiskPct = 0.4
                )
            )
        )
        val encoded = RuleJson.encodeRules(listOf(modernRule))
        val decoded = RuleJson.decodeRules(encoded).single()
        val decodedBot = decoded.actions.single() as PaperBotAction
        assertFalse(decodedBot.exitOnContradictoryFlags)
        assertEquals(exitConds, decodedBot.exitConditions)
        assertEquals(75, decodedBot.invalidationThreshold)
        assertEquals(3, decodedBot.invalidationConfirmationScans)
        assertEquals(3, decodedBot.maxDcaEntries)
        assertEquals(1.25, decodedBot.minDcaStepPct, 1e-9)
        assertEquals(0.4, decodedBot.dcaRiskPct, 1e-9)
        assertEquals(modernRule, decoded)

        // Clamping checks for out-of-range DCA fields
        val clampedBot = PaperBotAction(
            side = "LONG",
            maxDcaEntries = 9,
            minDcaStepPct = 25.0,
            dcaRiskPct = 5.0
        )
        assertEquals(4, clampedBot.maxDcaEntries)
        assertEquals(10.0, clampedBot.minDcaStepPct, 1e-9)
        assertEquals(1.0, clampedBot.dcaRiskPct, 1e-9)

        val lowerClampedBot = PaperBotAction(
            side = "LONG",
            maxDcaEntries = 0,
            minDcaStepPct = 0.01,
            dcaRiskPct = 0.01
        )
        assertEquals(1, lowerClampedBot.maxDcaEntries)
        assertEquals(0.1, lowerClampedBot.minDcaStepPct, 1e-9)
        assertEquals(0.1, lowerClampedBot.dcaRiskPct, 1e-9)

        val standoffRow = sampleRow().let { base ->
            base.copy(
                card8 = base.card8.copy(isLeveragedStandoff = true),
                warningFlags = listOf(WarningFlag.SQUEEZE_RISK)
            )
        }
        assertTrue(TelemetryExtractor.readBoolean(standoffRow, BooleanField.IS_LEVERAGED_STANDOFF))
        assertTrue(TelemetryExtractor.readBoolean(standoffRow, BooleanField.HAS_SQUEEZE_RISK))
    }

    private fun parseRfc4180Csv(csvText: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < csvText.length) {
            val ch = csvText[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < csvText.length && csvText[i + 1] == '"') {
                        currentField.append('"')
                        i += 2
                        continue
                    }
                    inQuotes = false
                    i++
                } else {
                    currentField.append(ch)
                    i++
                }
            } else {
                when (ch) {
                    '"' -> {
                        inQuotes = true
                        i++
                    }
                    ',' -> {
                        currentRow += currentField.toString()
                        currentField.clear()
                        i++
                    }
                    '\r' -> {
                        currentRow += currentField.toString()
                        currentField.clear()
                        if (currentRow.any { it.isNotEmpty() }) records += currentRow.toList()
                        currentRow.clear()
                        i += if (i + 1 < csvText.length && csvText[i + 1] == '\n') 2 else 1
                    }
                    '\n' -> {
                        currentRow += currentField.toString()
                        currentField.clear()
                        if (currentRow.any { it.isNotEmpty() }) records += currentRow.toList()
                        currentRow.clear()
                        i++
                    }
                    else -> {
                        currentField.append(ch)
                        i++
                    }
                }
            }
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += currentField.toString()
            if (currentRow.any { it.isNotEmpty() }) records += currentRow.toList()
        }
        return records
    }

    @Test
    fun exportOutcomesCsv_phase4A2A_completenessPreservesLegacyColumnsAppendsTimestampAndSchema() {
        val eventsFile = File(tempFolder.root, "phase4a2a_outcomes.json")
        val recorder = RuleEventRecorder(eventsFile)

        // T06 & T07: Multiple rule triggers + CSV quoting with commas and escaped quotes
        val baseRule = RuleStore.defaultPresets().first { it.id == "preset_exhaustion_fade" }
        val quotedRule = baseRule.copy(
            id = "quoted_fade_rule",
            name = "Fade, \"Alpha\" Rule"
        )
        val secondRule = baseRule.copy(
            id = "second_fade_rule",
            name = "Secondary Fade Rule"
        )

        val triggeredAtMs = 1_700_000_000_000L
        val row1 = sampleRow(symbol = "BTCUSDT", timeframe = "5m", livePrice = 50_000.0, updatedAtMs = triggeredAtMs)
        val row2 = sampleRow(symbol = "ETHUSDT", timeframe = "15m", livePrice = 2_500.0, updatedAtMs = triggeredAtMs + 5_000L)

        // Resolved outcome with distinct resolvedAtMs != targetAtMs != triggeredAtMs
        val targetAtMs1 = triggeredAtMs + 30 * 60_000L
        val exactResolvedAtMs1 = targetAtMs1 + 17_432L
        assertNotNull(recorder.registerOutcomeTag(quotedRule, TagEventAction("EXHAUSTION_FADE", 30), row1))
        // Unresolved outcome (resolvedAtMs == null)
        assertNotNull(recorder.registerOutcomeTag(secondRule, TagEventAction("EXHAUSTION_FADE", 45), row2))

        assertEquals(1, recorder.onLivePriceTick("BTCUSDT", 49_000.0, nowMs = exactResolvedAtMs1))

        val csvFirst = recorder.exportOutcomesCsv()
        val csvSecond = recorder.exportOutcomesCsv()
        // T09: Repeated export of unchanged records produces identical output
        assertEquals(csvFirst, csvSecond)

        // No comment lines, JSON preambles, or metadata-only rows: header must be first record
        val records = parseRfc4180Csv(csvFirst)
        assertEquals(3, records.size)

        // T03 & T04: Exact 28 original headers at indices 0..27 + resolvedAtMs (28) + exportSchemaVersion (29)
        val expectedHeaders = listOf(
            "id", "ruleId", "ruleName", "tag", "symbol", "timeframe",
            "triggeredAtMs", "trackOutcomeMinutes", "targetAtMs", "isResolved",
            "entryPrice", "resolvedPrice", "forwardReturnPct",
            "struct", "tact", "inv", "crowd", "trade",
            "oiDeltaPct", "oi20bPct", "effortRatio", "volScale", "change24hPct",
            "confirmedStage", "oiRegime", "flowRegime", "expectedSide", "directionalReturnPct",
            "resolvedAtMs", "exportSchemaVersion",
            "closedDeltaPct", "buySharePct", "sellSharePct"
        )
        assertEquals(expectedHeaders, records[0])
        assertEquals("scanner_outcomes_v2", RuleEventRecorder.OUTCOMES_CSV_SCHEMA_VERSION)

        // Unresolved row was inserted second, so sits at index 1 (head)
        val unresolvedFields = records[1]
        assertEquals(33, unresolvedFields.size)
        // T05: Unresolved observation remains exported
        assertEquals("second_fade_rule", unresolvedFields[1])
        assertEquals("Secondary Fade Rule", unresolvedFields[2])
        assertEquals("ETHUSDT", unresolvedFields[4])
        assertEquals("false", unresolvedFields[9])
        assertEquals("2500", unresolvedFields[10])
        assertEquals("", unresolvedFields[11])
        assertEquals("", unresolvedFields[12])
        assertEquals("", unresolvedFields[27])
        // T02 & T04: Null resolvedAtMs exports blank, schema identifier still written
        assertEquals("", unresolvedFields[28])
        assertEquals("scanner_outcomes_v2", unresolvedFields[29])

        // Resolved row with quoted comma & quotes in ruleName sits at index 2
        val resolvedFields = records[2]
        assertEquals(33, resolvedFields.size)
        assertEquals("quoted_fade_rule", resolvedFields[1])
        // T07: Unescaped field aligns cleanly without shifting downstream indices
        assertEquals("Fade, \"Alpha\" Rule", resolvedFields[2])
        assertEquals("BTCUSDT", resolvedFields[4])
        assertEquals(triggeredAtMs.toString(), resolvedFields[6])
        assertEquals(targetAtMs1.toString(), resolvedFields[8])
        assertEquals("true", resolvedFields[9])
        // T08 & T10: Original numeric strings and forward/directional returns remain unchanged
        assertEquals("50000", resolvedFields[10])
        assertEquals("49000", resolvedFields[11])
        assertEquals("-2.0000", resolvedFields[12])
        assertEquals("1.2500", resolvedFields[18])
        assertEquals("2.6000", resolvedFields[19])
        assertEquals("1.5500", resolvedFields[20])
        assertEquals("1.0000", resolvedFields[21])
        assertEquals("21.5000", resolvedFields[22])
        assertEquals("SHORT", resolvedFields[26])
        assertEquals("2.0000", resolvedFields[27])
        // T01 & T04: Exact epoch ms decimal integer (not targetAtMs or triggeredAtMs)
        assertEquals(exactResolvedAtMs1.toString(), resolvedFields[28])
        assertFalse(resolvedFields[28] == targetAtMs1.toString())
        assertEquals("scanner_outcomes_v2", resolvedFields[29])
    }

    @Test
    fun exportOutcomesCsv_phase4A2A_legacyJsonMissingResolvedAtMsExportsBlankWithoutInference() {
        // T02 & T11: Legacy JSON lacking resolvedAtMs must export blank cell (not targetAtMs / triggeredAtMs / nowMs)
        val legacyFile = File(tempFolder.root, "phase4a2a_legacy_null_ts.json")
        legacyFile.writeText(
            """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "legacy_no_ts",
                  "ruleId": "preset_exhaustion_fade",
                  "ruleName": "Exhaustion Fade Alert",
                  "tag": "EXHAUSTION_FADE",
                  "symbol": "SOLUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 1700000000000,
                  "entryPrice": 100.0,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 1700001800000,
                  "triggerFeatures": {
                    "timestampMs": 1700000000000,
                    "livePrice": 100.0,
                    "struct": 40,
                    "tact": 35,
                    "inv": 38,
                    "crowd": 60,
                    "trade": 45,
                    "oiDeltaPct": -0.5,
                    "oi20bPct": -1.2,
                    "effortRatio": 1.3,
                    "volScale": 1.1,
                    "change24hPct": 22.0,
                    "confirmedStage": "DISTRIBUTION",
                    "oiRegime": "LONG EXIT",
                    "flowRegime": "EXPANSIVE SELLING"
                  },
                  "expectedSide": "SHORT",
                  "flowRegime": "EXPANSIVE SELLING",
                  "resolvedPrice": 97.0,
                  "forwardReturnPct": -3.0,
                  "isResolved": true
                }
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )

        val recorder = RuleEventRecorder(legacyFile)
        val records = parseRfc4180Csv(recorder.exportOutcomesCsv())
        assertEquals(2, records.size)
        assertEquals(33, records[1].size)
        assertEquals("true", records[1][9])
        assertEquals("-3.0000", records[1][12])
        assertEquals("3.0000", records[1][27])
        assertEquals("", records[1][28])
        assertEquals("scanner_outcomes_v2", records[1][29])
        assertEquals("", records[1][30])
        assertEquals("", records[1][31])
        assertEquals("", records[1][32])
    }

    @Test
    fun ruleEventRecorder_capturesRichScanPoint_priorAndPostContext_traces_andOutcomeMfeMae() {
        val eventsFile = File(tempFolder.root, "rich_context_events.json")
        val recorder = RuleEventRecorder(eventsFile)
        val buffer = TelemetryHistoryBuffer()

        val baseRow = sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 2000.0, updatedAtMs = 1_000_000L)
        val richTriggerRow = baseRow.copy(
            confirmedStage = "DISTRIBUTION",
            confirmedBearSubStage = BearSubStage.EARLY_BEAR,
            pendingStage = "EARLY / ESTABLISHED BEAR",
            pendingCount = 1,
            warningFlags = listOf(WarningFlag.SQUEEZE_RISK, WarningFlag.LEVERAGED_STANDOFF),
            isChoppy = true,
            cleanBullChecklist = CleanGateChecklist(isClean = false),
            isAPlusLongSignal = false,
            card3 = Card3SmpeState(
                capitalRatio = 0.82,
                regimeLabel = "SHORT ACCUMULATION",
                dominanceLabel = "SHORTS DOMINANT",
                longAccountPct = 0.42,
                shortAccountPct = 0.58,
                longCapitalDeltaPct = -1.8,
                shortCapitalDeltaPct = 2.4
            ),
            card6 = Card6OiFlowRegimeState(
                activeRegime = "LONG EXIT",
                priceDeltaPct = -0.9,
                oiDeltaPercent = -1.4,
                oiDelta20Pct = 1.9,
                priceDelta20Pct = 4.2,
                oiRegime20 = "DISTRIBUTION",
                oiPercentile50 = 81.0,
                fundingRatePct = 0.032,
                markIndexBasisPct = -0.14,
                leverageScore = 72,
                exitClassification = ExitClassificationState(isApplicable = true, classification = "FORCED_LONG_UNWIND")
            ),
            card7 = Card7OrderFlowRegimeState(
                activeRegime = "ASK ABSORPTION",
                deltaPct = -12.5,
                convictionBullPct = 28,
                debugState = WyckoffDebugState(
                    effortRatio = 1.72,
                    flowEfficiency = 0.64,
                    directionalEfficiency = -0.45,
                    effSlope = -0.12,
                    volSlope = 0.35,
                    persistenceCount = 3,
                    currentRegimeAgeBars = 4
                )
            ),
            card8 = Card8FlowConsensusState(
                structuralDirectionScore = 36,
                rawStructuralScore = 40,
                tacticalDirectionScore = 29,
                rawTacticalScore = 31,
                flowScore = 34,
                inventoryScore = 41,
                crowdingRiskScore = 64,
                crowdingSide = "LONG",
                tradeabilityScore = 44,
                tradeabilityTier = "MODERATE",
                consensusState = "BEARISH DIVERGENCE",
                intentState = "UNWINDING",
                invVsFlowBias = "BEARISH",
                isLeveragedStandoff = true,
                totalConfidence = 68,
                breakdown = Card8Breakdown(globalLsRatio = 1.85)
            ),
            valtState = ValtVolatilityState(
                volScaleFactor = 1.22,
                rawIntensityYardstick = 2.4,
                latestRawMovePct = 1.65,
                intensityRatio = 1.48,
                isDeadMarket = false,
                isHighIntensity = true
            )
        )

        // Build 15 scans in extended history before trigger (t-14 .. t0)
        for (idx in 0..13) {
            val stepRow = baseRow.copy(
                livePrice = 1980.0 + idx,
                confirmedStage = if (idx < 7) "RANGEBOUND / ROTATION" else "DISTRIBUTION",
                updatedAtMs = 1_000_000L + idx * 60_000L
            )
            buffer.record(stepRow)
        }
        val t0Row = richTriggerRow.copy(updatedAtMs = 1_000_000L + 14 * 60_000L)
        buffer.record(t0Row)

        val history10 = buffer.history("ETHUSDT", "5m")
        val extHistory = buffer.extendedHistory("ETHUSDT", "5m")
        val marketCtxByTf = buffer.recordBatchMarketContext(listOf(t0Row))
        val marketCtx = marketCtxByTf["5m"]!!

        val rule = RuleStore.defaultPresets()
            .first { it.id == "preset_distribution_fade_sniper" }
            .copy(enabled = true)
        val evaluator = RuleEvaluator()
        val matchRes = evaluator.evaluate(rule, history10)
        assertTrue(matchRes.matched)

        // Check RecordedScanPoint captures full telemetry context
        val pt = RecordedScanPoint.fromRow(t0Row)
        assertEquals("EARLY_BEAR", pt.bearSubStage)
        assertEquals("EARLY / ESTABLISHED BEAR", pt.pendingStage)
        assertEquals(1, pt.pendingCount)
        assertEquals(listOf("SQUEEZE_RISK", "LEVERAGED_STANDOFF"), pt.warningFlags)
        assertTrue(pt.isChoppy)
        assertTrue(pt.isHighIntensity)
        assertTrue(pt.isLeveragedStandoff)
        assertEquals(0.82, pt.smpeRatio, 1e-9)
        assertEquals("SHORT ACCUMULATION", pt.smpeRegime)
        assertEquals(0.032, pt.fundingRatePct, 1e-9)
        assertEquals(-0.14, pt.markIndexBasisPct, 1e-9)
        assertEquals(1.85, pt.globalLsRatio, 1e-9)
        assertEquals(-12.5, pt.deltaPct, 1e-9)
        assertEquals(0.64, pt.flowEfficiency, 1e-9)
        assertEquals("BEARISH DIVERGENCE", pt.consensusState)
        assertEquals("FORCED_LONG_UNWIND", pt.exitClassification)

        val evt = recorder.recordSnapshotEvent(
            rule = rule,
            action = RecordEventAction(tag = "DIST_FADE_SNIPER", includeHistoryScans = 10),
            historySnapshots = history10,
            matchedConditionsSummary = matchRes.matchedConditionsSummary,
            extendedHistorySnapshots = extHistory,
            marketContext = marketCtx,
            triggerSource = "AUTO_TRIGGER",
            persistImmediately = false
        )!!
        assertEquals(1, evt.historyPoints.size)
        assertTrue(evt.priorHistoryPoints.isEmpty())
        assertEquals(t0Row.updatedAtMs, evt.historyPoints.single().timestampMs)
        assertEquals("AUTO_TRIGGER", evt.triggerSource)
        assertEquals(marketCtx, evt.marketContext)
        assertEquals(15, evt.preTriggerSummary?.scanCount)
        assertTrue((evt.preTriggerSummary?.stageTransitionCount ?: 0) >= 1)

        val outcome = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "DIST_FADE_SNIPER", trackOutcomeMinutes = 30),
            currentRow = t0Row,
            extendedHistorySnapshots = extHistory,
            marketContext = marketCtx,
            matchedConditionsSummary = matchRes.matchedConditionsSummary,
            persistImmediately = false
        )!!
        assertEquals(marketCtx, outcome.marketContext)
        assertEquals(15, outcome.preTriggerSummary?.scanCount)

        // Cooldown suppressed evaluation trace
        val suppressedRes = evaluator.evaluate(rule, history10)
        assertTrue(suppressedRes.suppressedByCooldown)
        recorder.recordEvaluationTrace(rule, t0Row, matchRes, marketCtx, persistImmediately = false)
        recorder.recordEvaluationTrace(rule, t0Row, suppressedRes, marketCtx, persistImmediately = false)

        // Same-timestamp onScanBatch should flush traces/events without duplicating t0 as postTriggerPoint
        assertEquals(0, recorder.onScanBatch(listOf(t0Row), marketCtxByTf, forcePersist = true))
        assertTrue(recorder.recordedEvents.value.single().postTriggerPoints.isEmpty())

        // Subsequent 8 scan cycles -> spaced buckets over 30m captured on outcome (not duplicated on paired event)
        for (step in 1..8) {
            val postRow = t0Row.copy(
                livePrice = 2000.0 - step * 5.0,
                updatedAtMs = t0Row.updatedAtMs + step * 60_000L
            )
            recorder.onScanBatch(listOf(postRow), marketCtxByTf)
        }
        val updatedEvt = recorder.recordedEvents.value.single()
        assertTrue(updatedEvt.postTriggerPoints.isEmpty())
        val resolvedEvtPost = RuleEventRecorder.resolveEventPostTriggerPoints(
            event = updatedEvt,
            trackedOutcomes = recorder.trackedOutcomes.value
        )
        assertTrue(resolvedEvtPost.isNotEmpty())
        assertEquals(1995.0, resolvedEvtPost.first().livePrice, 1e-9)

        // Live ticks before target track MFE/MAE for SHORT without resolving prematurely
        val maeTime = t0Row.updatedAtMs + 600_000L
        val mfeTime = t0Row.updatedAtMs + 900_000L
        assertEquals(0, recorder.onLivePriceTick("ETHUSDT", 2040.0, nowMs = maeTime)) // -2% adverse
        assertEquals(0, recorder.onLivePriceTick("ETHUSDT", 1900.0, nowMs = mfeTime)) // +5% favorable
        assertFalse(recorder.trackedOutcomes.value.single().isResolved)

        // Resolution tick at +30m (1940 -> +3.0% SHORT directional return)
        val resolvedAt = outcome.targetAtMs + 1_000L
        assertEquals(1, recorder.onLivePriceTick("ETHUSDT", 1940.0, nowMs = resolvedAt))

        // Reload from disk and verify everything persisted cleanly
        val reloaded = RuleEventRecorder(eventsFile)
        assertEquals(1, reloaded.recordedEvents.value.size)
        assertTrue(reloaded.recordedEvents.value.single().postTriggerPoints.isEmpty())
        assertEquals(2, reloaded.evaluationTraces.value.size)
        assertEquals("COOLDOWN_SUPPRESSED", reloaded.evaluationTraces.value.first().outcome)
        assertEquals("TRIGGERED", reloaded.evaluationTraces.value.last().outcome)

        val reloadedOutcome = reloaded.trackedOutcomes.value.single()
        assertTrue(reloadedOutcome.isResolved)
        assertTrue(reloadedOutcome.postTriggerPoints.isNotEmpty())
        assertEquals(5.0, reloadedOutcome.maxFavorableExcursionPct ?: 0.0, 1e-6)
        assertEquals(-2.0, reloadedOutcome.maxAdverseExcursionPct ?: 0.0, 1e-6)
        assertEquals(mfeTime, reloadedOutcome.mfeAtMs)
        assertEquals(maeTime, reloadedOutcome.maeAtMs)
        assertEquals(1900.0, reloadedOutcome.minObservedPrice ?: 0.0, 1e-9)
        assertEquals(2040.0, reloadedOutcome.maxObservedPrice ?: 0.0, 1e-9)
        assertEquals(3.0, reloadedOutcome.effectiveReturnPct ?: 0.0, 1e-6)

        // Existing /outcomes CSV contract preserves indices 0..29 + appends bounded flow columns (33 cols)
        val csvRecords = parseRfc4180Csv(reloaded.exportOutcomesCsv())
        assertEquals(2, csvRecords.size)
        assertEquals(33, csvRecords[0].size)
        assertEquals(33, csvRecords[1].size)
        assertEquals("scanner_outcomes_v2", csvRecords[1][29])

        // Pattern JSON export includes evaluation traces and postTriggerPoints
        val patternsJson = reloaded.exportTriggerPatternsJson()
        assertTrue(patternsJson.contains("COOLDOWN_SUPPRESSED"))
        assertTrue(patternsJson.contains("FORCED_LONG_UNWIND"))

        // PaperBotEngine preserves 5x isolated margin + captures triggerMarketContext without altering 37-col CSV
        val botFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val botEngine = PaperBotEngine(botFile)
        val botAction = rule.actions.first() as PaperBotAction
        val opened = botEngine.openPosition(
            rule = rule,
            action = botAction,
            currentRow = t0Row,
            triggerObservationId = reloadedOutcome.id,
            marketContext = marketCtx
        )!!
        assertTrue(opened.isolatedMarginOnly)
        assertTrue(opened.leverage <= PaperBotAction.MAX_LEVERAGE)
        assertEquals(marketCtx, opened.triggerMarketContext)
        assertEquals(0.032, opened.triggerTelemetry?.fundingRatePct ?: 0.0, 1e-9)
        assertEquals(0.82, opened.triggerTelemetry?.smpeRatio ?: 0.0, 1e-9)
    }

    @Test
    fun exportSingleOutcomeCsv_exportsFullPreAndPostTrajectoryWithEscapingAndPreservesBulkCsv() {
        val eventsFile = File(tempFolder.root, "single_outcome_csv.json")
        val recorder = RuleEventRecorder(eventsFile)
        val buffer = TelemetryHistoryBuffer()

        val quotedRule = RuleStore.defaultPresets()
            .first { it.id == "preset_aplus_long_harvester" }
            .copy(name = "Bull, \"Breakout\" Rule")

        val baseRow = sampleRow(symbol = "SOLUSDT", timeframe = "15m", livePrice = 100.0, updatedAtMs = 1_000_000L)
        for (i in 0..11) {
            buffer.record(
                baseRow.copy(
                    livePrice = 100.0 + i,
                    updatedAtMs = 1_000_000L + i * 60_000L
                )
            )
        }
        val history10 = buffer.history("SOLUSDT", "15m")
        val extHistory12 = buffer.extendedHistory("SOLUSDT", "15m")
        val t0Row = extHistory12.last()
        val matchedSummary = listOf("Struct >= 80,0", "Stage == \"EARLY BULL\"")

        val recordedEvent = recorder.recordSnapshotEvent(
            rule = quotedRule,
            action = RecordEventAction(tag = "A_PLUS_LONG", includeHistoryScans = 10, preTriggerScans = 1),
            historySnapshots = history10,
            matchedConditionsSummary = matchedSummary,
            extendedHistorySnapshots = extHistory12,
            persistImmediately = false
        )!!

        val outcome = recorder.registerOutcomeTag(
            rule = quotedRule,
            action = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30),
            currentRow = t0Row,
            extendedHistorySnapshots = extHistory12,
            matchedConditionsSummary = matchedSummary,
            persistImmediately = false
        )!!

        // Append 2 spaced post-trigger scans (t+1 at +1m bucket 0, t+2 at +3m bucket 1)
        val post1 = t0Row.copy(livePrice = 112.5, updatedAtMs = t0Row.updatedAtMs + 60_000L)
        val post2 = t0Row.copy(livePrice = 114.0, updatedAtMs = t0Row.updatedAtMs + 180_000L)
        recorder.onScanBatch(listOf(post1), forcePersist = false)
        recorder.onScanBatch(listOf(post2), forcePersist = true)

        // Unknown ID returns null
        assertNull(recorder.exportSingleOutcomeCsv("missing_id"))

        val singleCsv = recorder.exportSingleOutcomeCsv(outcome.id)!!
        val rows = parseRfc4180Csv(singleCsv)
        // Header + 2 explicit pre/trigger (t-1, t0) + 2 post-trigger (t+1, t+2) = 5 rows
        assertEquals(5, rows.size)

        val headers = rows[0]
        val colIdx = headers.withIndex().associate { (i, name) -> name to i }
        assertEquals(headers.size, rows[1].size)
        assertEquals(RuleEventRecorder.SINGLE_OUTCOME_CSV_SCHEMA_VERSION, rows[1][colIdx.getValue("exportSchemaVersion")])

        // First row is t-1 (PRE_TRIGGER), unresolved blanks handled safely
        val firstRow = rows[1]
        assertEquals(outcome.id, firstRow[colIdx.getValue("outcomeId")])
        assertEquals("Bull, \"Breakout\" Rule", firstRow[colIdx.getValue("ruleName")])
        assertEquals("Struct >= 80,0 | Stage == \"EARLY BULL\"", firstRow[colIdx.getValue("matchedConditionsSummary")])
        assertEquals(RuleEventRecorder.HISTORY_SOURCE_RECORDED_EVENT, firstRow[colIdx.getValue("historySource")])
        assertEquals(recordedEvent.id, firstRow[colIdx.getValue("matchedEventId")])
        assertEquals("t-1", firstRow[colIdx.getValue("scanLabel")])
        assertEquals("-1", firstRow[colIdx.getValue("scanOffset")])
        assertEquals("PRE_TRIGGER", firstRow[colIdx.getValue("scanPhase")])
        assertEquals("", firstRow[colIdx.getValue("stepDeltaSec")])
        assertEquals("12", firstRow[colIdx.getValue("preSummaryScanCount")])
        assertEquals("false", firstRow[colIdx.getValue("isResolved")])
        assertEquals("", firstRow[colIdx.getValue("resolvedPrice")])
        assertEquals("", firstRow[colIdx.getValue("forwardReturnPct")])
        assertEquals("", firstRow[colIdx.getValue("resolvedAtMs")])
        assertEquals("", firstRow[colIdx.getValue("pendingStage")])

        // Row 2 is t0 (TRIGGER)
        val triggerRow = rows[2]
        assertEquals("t0", triggerRow[colIdx.getValue("scanLabel")])
        assertEquals("0", triggerRow[colIdx.getValue("scanOffset")])
        assertEquals("TRIGGER", triggerRow[colIdx.getValue("scanPhase")])
        assertEquals("60", triggerRow[colIdx.getValue("stepDeltaSec")])
        assertEquals("111", triggerRow[colIdx.getValue("livePrice")])

        // Rows 3..4 are t+1, t+2 (POST_TRIGGER)
        val postRow1 = rows[3]
        assertEquals("t+1", postRow1[colIdx.getValue("scanLabel")])
        assertEquals("1", postRow1[colIdx.getValue("scanOffset")])
        assertEquals("POST_TRIGGER", postRow1[colIdx.getValue("scanPhase")])
        assertEquals("60", postRow1[colIdx.getValue("stepDeltaSec")])
        assertEquals("112.5", postRow1[colIdx.getValue("livePrice")])

        val postRow2 = rows[4]
        assertEquals("t+2", postRow2[colIdx.getValue("scanLabel")])
        assertEquals("2", postRow2[colIdx.getValue("scanOffset")])
        assertEquals("POST_TRIGGER", postRow2[colIdx.getValue("scanPhase")])
        assertEquals("120", postRow2[colIdx.getValue("stepDeltaSec")])
        assertEquals("114", postRow2[colIdx.getValue("livePrice")])

        // Bulk scanner_outcomes_v2 CSV preserves indices 0..29 + appends bounded flow columns (33 cols)
        val bulkRows = parseRfc4180Csv(recorder.exportOutcomesCsv())
        assertEquals(2, bulkRows.size)
        assertEquals(33, bulkRows[0].size)
        assertEquals("scanner_outcomes_v2", bulkRows[1][29])
    }

    @Test
    fun resolveOutcomeTrajectory_andSingleCsv_fallbackCleanlyWhenRecordedEventMissing() {
        val eventsFile = File(tempFolder.root, "fallback_single_outcome.json")
        val recorder = RuleEventRecorder(eventsFile)

        val neutralRule = RuleStore.defaultPresets().first { it.id == "preset_oi_squeeze_flip" }
        val row = sampleRow(symbol = "XRPUSDT", timeframe = "5m", livePrice = 0.55, updatedAtMs = 2_000_000L)
        val outcome = recorder.registerOutcomeTag(
            rule = neutralRule,
            action = TagEventAction(tag = "OI_SQUEEZE_FLIP", trackOutcomeMinutes = 15),
            currentRow = row,
            persistImmediately = false
        )!!
        val post = row.copy(livePrice = 0.57, updatedAtMs = 2_060_000L)
        recorder.onScanBatch(listOf(post), forcePersist = true)

        // No RecordedRuleEvent exists for this outcome -> falls back cleanly to triggerFeatures (t0) + postTriggerPoints
        val trajectory = recorder.resolveOutcomeTrajectory(outcome.id)!!
        assertNull(trajectory.matchedEventId)
        assertEquals(RuleEventRecorder.HISTORY_SOURCE_TRIGGER_FALLBACK, trajectory.historySource)
        assertEquals(1, trajectory.preTriggerPoints.size)
        assertEquals(1, trajectory.postTriggerPoints.size)
        assertEquals(0, trajectory.triggerIndex)
        assertEquals(listOf("t0", "t+1"), trajectory.steps.map { it.scanLabel })

        val csvRows = parseRfc4180Csv(recorder.exportSingleOutcomeCsv(outcome.id)!!)
        assertEquals(3, csvRows.size)
        val colIdx = csvRows[0].withIndex().associate { (i, name) -> name to i }
        assertEquals(RuleEventRecorder.HISTORY_SOURCE_TRIGGER_FALLBACK, csvRows[1][colIdx.getValue("historySource")])
        assertEquals("", csvRows[1][colIdx.getValue("matchedEventId")])
        assertEquals("", csvRows[1][colIdx.getValue("expectedSide")])
        assertEquals("t0", csvRows[1][colIdx.getValue("scanLabel")])
        assertEquals("TRIGGER", csvRows[1][colIdx.getValue("scanPhase")])
        assertEquals("t+1", csvRows[2][colIdx.getValue("scanLabel")])
        assertEquals("POST_TRIGGER", csvRows[2][colIdx.getValue("scanPhase")])
    }

    @Test
    fun resolveOutcomeTrajectory_deduplicatesAndBackfillsSparsePreHistoryWithinWindow() {
        val baseRow = sampleRow(symbol = "BARDUSDT", timeframe = "5m", livePrice = 1.0, updatedAtMs = 10_000_000L)

        // Prior rule event on the exact same (symbol, timeframe) captured scans at t-4..t-2 relative to main trigger
        val earlierPts = (0..2).map { idx ->
            RecordedScanPoint.fromRow(
                baseRow.copy(
                    livePrice = 1.0 + idx * 0.01,
                    updatedAtMs = 10_000_000L + idx * 60_000L
                )
            )
        }
        val staleOutOfWindowPt = RecordedScanPoint.fromRow(
            baseRow.copy(livePrice = 0.5, updatedAtMs = 10_000_000L - 40 * 60_000L)
        )
        val otherTimeframePt = RecordedScanPoint.fromRow(
            baseRow.copy(timeframe = "15m", livePrice = 9.9, updatedAtMs = 10_000_000L + 150_000L)
        )
        val neighborEvent = RecordedRuleEvent(
            id = "evt_neighbor",
            ruleId = "other_rule",
            ruleName = "Earlier Rule",
            tag = "EARLY_TAG",
            symbol = "BARDUSDT",
            timeframe = "5m",
            triggeredAtMs = earlierPts.last().timestampMs,
            priorHistoryPoints = listOf(staleOutOfWindowPt),
            historyPoints = earlierPts,
            postTriggerPoints = listOf(
                RecordedScanPoint.fromRow(
                    baseRow.copy(livePrice = 1.03, updatedAtMs = 10_000_000L + 3 * 60_000L)
                )
            )
        )
        val otherTfEvent = RecordedRuleEvent(
            id = "evt_other_tf",
            ruleId = "other_rule",
            ruleName = "Other TF Rule",
            tag = "OTHER_TF",
            symbol = "BARDUSDT",
            timeframe = "15m",
            triggeredAtMs = otherTimeframePt.timestampMs,
            historyPoints = listOf(otherTimeframePt)
        )

        // Matched rule event only has t-1 and t0 (with an overlapping timestamp between prior & history)
        val tMinus1 = RecordedScanPoint.fromRow(
            baseRow.copy(livePrice = 1.04, updatedAtMs = 10_000_000L + 4 * 60_000L)
        )
        val t0Row = baseRow.copy(livePrice = 1.05, updatedAtMs = 10_000_000L + 5 * 60_000L)
        val t0Pt = RecordedScanPoint.fromRow(t0Row)
        val matchedEvent = RecordedRuleEvent(
            id = "evt_main",
            ruleId = "preset_oi_squeeze_flip",
            ruleName = "OI Squeeze Flip",
            tag = "OI_SQUEEZE_FLIP",
            symbol = "BARDUSDT",
            timeframe = "5m",
            triggeredAtMs = t0Row.updatedAtMs,
            priorHistoryPoints = listOf(tMinus1),
            historyPoints = listOf(tMinus1, t0Pt), // intentional overlap on tMinus1
            postTriggerPoints = listOf(
                RecordedScanPoint.fromRow(
                    baseRow.copy(livePrice = 1.06, updatedAtMs = 10_000_000L + 6 * 60_000L)
                )
            )
        )

        val outcome = TrackedOutcomeEvent(
            id = "out_bard",
            ruleId = "preset_oi_squeeze_flip",
            ruleName = "OI Squeeze Flip",
            tag = "OI_SQUEEZE_FLIP",
            symbol = "BARDUSDT",
            timeframe = "5m",
            triggeredAtMs = t0Row.updatedAtMs,
            entryPrice = t0Row.livePrice,
            trackOutcomeMinutes = 15,
            targetAtMs = t0Row.updatedAtMs + 15 * 60_000L,
            triggerFeatures = t0Pt
        )

        val trajectory = RuleEventRecorder.resolveOutcomeTrajectory(
            outcome = outcome,
            recordedEvents = listOf(neighborEvent, otherTfEvent, matchedEvent)
        )
        assertEquals("evt_main", trajectory.matchedEventId)
        assertEquals(RuleEventRecorder.HISTORY_SOURCE_RECORDED_EVENT, trajectory.historySource)
        // 4 backfilled contiguous scans (1.00, 1.01, 1.02, 1.03) + deduplicated t-1 (1.04) + t0 (1.05) = 6 pre/trigger
        assertEquals(listOf(1.0, 1.01, 1.02, 1.03, 1.04, 1.05), trajectory.preTriggerPoints.map { it.livePrice })
        assertEquals(listOf(1.06), trajectory.postTriggerPoints.map { it.livePrice })
        assertEquals(5, trajectory.triggerIndex)
        assertEquals(listOf("t-5", "t-4", "t-3", "t-2", "t-1", "t0", "t+1"), trajectory.steps.map { it.scanLabel })
    }

    @Test
    fun mfeAndMaeTimestamps_preserveExtremeOrdering_andFreezeAfterResolution() {
        val eventsFile = File(tempFolder.root, "mfe_mae_timing.json")
        val recorder = RuleEventRecorder(eventsFile)
        val rule = RuleStore.defaultPresets().first { it.id == "preset_aplus_long_harvester" }
        val t0Ms = 10_000_000L
        val t0Row = sampleRow(symbol = "BTCUSDT", timeframe = "5m", livePrice = 100.0, updatedAtMs = t0Ms)

        val outcome = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30),
            currentRow = t0Row,
            persistImmediately = false
        )!!
        assertEquals(t0Ms, outcome.mfeAtMs)
        assertEquals(t0Ms, outcome.maeAtMs)

        // First: adverse dip (-3% at +4m), then favorable rally (+4% at +12m), then smaller swings that must NOT overwrite timestamps
        val maeTs = t0Ms + 4 * 60_000L
        val mfeTs = t0Ms + 12 * 60_000L
        recorder.onLivePriceTick("BTCUSDT", 97.0, nowMs = maeTs)
        recorder.onLivePriceTick("BTCUSDT", 104.0, nowMs = mfeTs)
        recorder.onLivePriceTick("BTCUSDT", 104.0, nowMs = t0Ms + 15 * 60_000L) // equal tie -> do NOT overwrite mfeAtMs
        recorder.onLivePriceTick("BTCUSDT", 98.5, nowMs = t0Ms + 18 * 60_000L) // milder dip -> do NOT overwrite maeAtMs

        val resolvedAtMs = outcome.targetAtMs + 2_000L
        assertEquals(1, recorder.onLivePriceTick("BTCUSDT", 102.0, nowMs = resolvedAtMs))

        // Ticks after resolution must not alter MFE/MAE or their timestamps
        assertEquals(0, recorder.onLivePriceTick("BTCUSDT", 120.0, nowMs = resolvedAtMs + 60_000L))
        assertEquals(0, recorder.onLivePriceTick("BTCUSDT", 80.0, nowMs = resolvedAtMs + 120_000L))

        val resolved = recorder.trackedOutcomes.value.single()
        assertEquals(4.0, resolved.maxFavorableExcursionPct ?: 0.0, 1e-6)
        assertEquals(-3.0, resolved.maxAdverseExcursionPct ?: 0.0, 1e-6)
        assertEquals(mfeTs, resolved.mfeAtMs)
        assertEquals(maeTs, resolved.maeAtMs)
        assertTrue((resolved.maeAtMs ?: 0L) < (resolved.mfeAtMs ?: 0L))

        val rows = parseRfc4180Csv(recorder.exportSingleOutcomeCsv(resolved.id)!!)
        val colIdx = rows[0].withIndex().associate { (i, name) -> name to i }
        assertEquals(mfeTs.toString(), rows[1][colIdx.getValue("mfeAtMs")])
        assertEquals(maeTs.toString(), rows[1][colIdx.getValue("maeAtMs")])
        assertEquals("12.0000", rows[1][colIdx.getValue("minutesToMfe")])
        assertEquals("4.0000", rows[1][colIdx.getValue("minutesToMae")])
    }

    @Test
    fun postTriggerSampling_coversFull30mHorizonWithBoundedCap_andCapturesClosingSnapshotAfterLiveTickResolution() {
        val eventsFile = File(tempFolder.root, "full_horizon_sampling.json")
        val recorder = RuleEventRecorder(eventsFile)
        val rule = RuleStore.defaultPresets().first { it.id == "preset_aplus_long_harvester" }
        val t0Ms = 20_000_000L
        val t0Row = sampleRow(symbol = "SOLUSDT", timeframe = "5m", livePrice = 100.0, updatedAtMs = t0Ms)

        val pairedEvent = recorder.recordSnapshotEvent(
            rule = rule,
            action = RecordEventAction(tag = "A_PLUS_LONG", includeHistoryScans = 10),
            historySnapshots = listOf(t0Row.copy(updatedAtMs = t0Ms - 60_000L), t0Row),
            persistImmediately = false
        )!!
        val outcome = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30),
            currentRow = t0Row,
            persistImmediately = false
        )!!

        // Simulate dense 30s scan cadence for 29m30s (59 scans before targetAtMs)
        for (tick in 1..59) {
            val ts = t0Ms + tick * 30_000L
            recorder.onScanBatch(listOf(t0Row.copy(livePrice = 100.0 + tick * 0.1, updatedAtMs = ts)), forcePersist = false)
        }

        val beforeTarget = recorder.trackedOutcomes.value.single()
        assertEquals(RuleEventRecorder.DEFAULT_POST_TRIGGER_SCANS - 1, beforeTarget.postTriggerPoints.size)
        assertTrue(beforeTarget.postTriggerPoints.last().timestampMs > t0Ms + 25 * 60_000L)

        // Resolve via 1s live tick right at +30m before the next scan batch lands
        assertEquals(1, recorder.onLivePriceTick("SOLUSDT", 106.5, nowMs = outcome.targetAtMs + 5_000L))
        assertTrue(recorder.trackedOutcomes.value.single().isResolved)

        // Next scan batch arrives at +30m15s -> must still capture the 1 closing resolution snapshot (total = 12)
        val closingTs = outcome.targetAtMs + 15_000L
        recorder.onScanBatch(listOf(t0Row.copy(livePrice = 106.6, updatedAtMs = closingTs)), forcePersist = false)

        // Further scan batches after closing snapshot must NOT add extra points
        recorder.onScanBatch(listOf(t0Row.copy(livePrice = 107.0, updatedAtMs = outcome.targetAtMs + 60_000L)), forcePersist = true)

        val finalOutcome = recorder.trackedOutcomes.value.single()
        assertEquals(RuleEventRecorder.DEFAULT_POST_TRIGGER_SCANS, finalOutcome.postTriggerPoints.size)
        assertEquals(closingTs, finalOutcome.postTriggerPoints.last().timestampMs)
        // Strict chronological ordering
        val timestamps = finalOutcome.postTriggerPoints.map { it.timestampMs }
        assertEquals(timestamps.sorted(), timestamps)
        // Paired RecordedRuleEvent did NOT duplicate postTriggerPoints
        val persistedEvt = recorder.recordedEvents.value.first { it.id == pairedEvent.id }
        assertTrue(persistedEvt.postTriggerPoints.isEmpty())
        assertEquals(12, RuleEventRecorder.resolveEventPostTriggerPoints(persistedEvt, recorder.trackedOutcomes.value).size)
    }

    @Test
    fun postTriggerSampling_handlesMissedScans_andRespectsEarlyResolutionAndStandaloneEvents() {
        val eventsFile = File(tempFolder.root, "missed_scans_and_early.json")
        val recorder = RuleEventRecorder(eventsFile)
        val rule = RuleStore.defaultPresets().first { it.id == "preset_aplus_long_harvester" }
        val t0Ms = 30_000_000L
        val row = sampleRow(symbol = "AVAXUSDT", timeframe = "5m", livePrice = 50.0, updatedAtMs = t0Ms)

        val outcome = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30),
            currentRow = row,
            persistImmediately = false
        )!!

        // Capture +1m scan, then miss 18 minutes of scans, then resume at +20m and +23m
        recorder.onScanBatch(listOf(row.copy(livePrice = 50.5, updatedAtMs = t0Ms + 60_000L)), forcePersist = false)
        recorder.onScanBatch(listOf(row.copy(livePrice = 52.0, updatedAtMs = t0Ms + 20 * 60_000L)), forcePersist = false)
        recorder.onScanBatch(listOf(row.copy(livePrice = 52.4, updatedAtMs = t0Ms + 23 * 60_000L)), forcePersist = false)

        val trajectory = recorder.resolveOutcomeTrajectory(outcome.id)!!
        assertEquals(listOf(t0Ms, t0Ms + 60_000L, t0Ms + 20 * 60_000L, t0Ms + 23 * 60_000L), trajectory.allPoints.map { it.timestampMs })

        val csvRows = parseRfc4180Csv(recorder.exportSingleOutcomeCsv(outcome.id)!!)
        val colIdx = csvRows[0].withIndex().associate { (i, name) -> name to i }
        assertEquals("", csvRows[1][colIdx.getValue("stepDeltaSec")])
        assertEquals("60", csvRows[2][colIdx.getValue("stepDeltaSec")])
        assertEquals("1140", csvRows[3][colIdx.getValue("stepDeltaSec")])
        assertEquals("180", csvRows[4][colIdx.getValue("stepDeltaSec")])

        // Event-only rule (no paired outcome) still captures spaced postTriggerPoints directly on RecordedRuleEvent
        val evtOnly = recorder.recordSnapshotEvent(
            rule = rule,
            action = RecordEventAction(tag = "STANDALONE_EVT", includeHistoryScans = 10),
            historySnapshots = listOf(row.copy(symbol = "LINKUSDT", updatedAtMs = t0Ms - 60_000L), row.copy(symbol = "LINKUSDT")),
            persistImmediately = false
        )!!
        recorder.onScanBatch(
            listOf(row.copy(symbol = "LINKUSDT", livePrice = 51.0, updatedAtMs = t0Ms + 5 * 60_000L)),
            forcePersist = false
        )
        val updatedStandalone = recorder.recordedEvents.value.first { it.id == evtOnly.id }
        assertEquals(1, updatedStandalone.postTriggerPoints.size)

        // Early-resolved outcome stops collecting intermediate points past resolvedAtMs
        val earlyFile = File(tempFolder.root, "early_resolved.json")
        val earlyT0 = 40_000_000L
        val earlyJson = """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "early_out",
                  "ruleId": "preset_aplus_long_harvester",
                  "ruleName": "Early Resolved",
                  "tag": "A_PLUS_LONG",
                  "symbol": "DOGEUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": $earlyT0,
                  "entryPrice": 1.0,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": ${earlyT0 + 30 * 60_000L},
                  "triggerFeatures": {
                    "timestampMs": $earlyT0,
                    "livePrice": 1.0,
                    "struct": 80, "tact": 75, "inv": 75, "crowd": 25, "trade": 80,
                    "oiDeltaPct": 1.0, "oi20bPct": 2.0, "effortRatio": 1.4, "volScale": 1.0,
                    "change24hPct": 5.0, "confirmedStage": "EARLY BULL", "oiRegime": "NEW LONGS", "flowRegime": "EXPANSIVE BUYING"
                  },
                  "resolvedPrice": 1.05,
                  "forwardReturnPct": 5.0,
                  "resolvedAtMs": ${earlyT0 + 10 * 60_000L},
                  "isResolved": true
                }
              ]
            }
        """.trimIndent()
        earlyFile.writeText(earlyJson, Charsets.UTF_8)
        val earlyRecorder = RuleEventRecorder(earlyFile)
        val earlyBase = sampleRow(symbol = "DOGEUSDT", timeframe = "5m", livePrice = 1.05)
        // Scan within closing grace of early resolvedAtMs (+10m10s) -> 1 closing point
        earlyRecorder.onScanBatch(listOf(earlyBase.copy(updatedAtMs = earlyT0 + 10 * 60_000L + 10_000L)), forcePersist = false)
        // Later scans (+15m, +25m) -> ignored
        earlyRecorder.onScanBatch(listOf(earlyBase.copy(updatedAtMs = earlyT0 + 15 * 60_000L)), forcePersist = false)
        earlyRecorder.onScanBatch(listOf(earlyBase.copy(updatedAtMs = earlyT0 + 25 * 60_000L)), forcePersist = false)
        assertEquals(1, earlyRecorder.trackedOutcomes.value.single().postTriggerPoints.size)
    }

    @Test
    fun singleOutcomeCsv_preservesLegacyNullTimestamps_andKeepsRuleSnapshotImmutableAfterRuleEdit() {
        val rulesFile = File(tempFolder.root, "immutable_rules.json")
        val ruleStore = RuleStore(rulesFile)
        val eventsFile = File(tempFolder.root, "immutable_snapshot.json")
        val recorder = RuleEventRecorder(eventsFile)

        val originalRule = ruleStore.rules.value.first { it.id == "preset_aplus_long_harvester" }
        val t0Ms = 50_000_000L
        val buffer = TelemetryHistoryBuffer()
        val rowPrev = sampleRow(symbol = "ADAUSDT", timeframe = "5m", livePrice = 0.99, updatedAtMs = t0Ms - 60_000L)
        val rowNow = sampleRow(symbol = "ADAUSDT", timeframe = "5m", livePrice = 1.00, updatedAtMs = t0Ms)
        buffer.record(rowPrev)
        buffer.record(rowNow)
        val mktCtx = buffer.recordBatchMarketContext(listOf(rowNow))["5m"]!!

        val outcome = recorder.registerOutcomeTag(
            rule = originalRule,
            action = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30),
            currentRow = rowNow,
            extendedHistorySnapshots = buffer.extendedHistory("ADAUSDT", "5m"),
            marketContext = mktCtx,
            matchedConditionsSummary = listOf("IS_A_PLUS_LONG == true"),
            persistImmediately = true
        )!!

        // Edit and then delete the rule in RuleStore -> outcome.ruleSnapshotJson must NOT mutate
        ruleStore.upsertRule(originalRule.copy(name = "Edited Rule Name", cooldownScans = 99))
        ruleStore.deleteRule(originalRule.id)

        val csvRows = parseRfc4180Csv(recorder.exportSingleOutcomeCsv(outcome.id)!!)
        val colIdx = csvRows[0].withIndex().associate { (i, name) -> name to i }
        val row1 = csvRows[1]
        val capturedRuleJson = row1[colIdx.getValue("ruleSnapshotJson")]
        assertTrue(capturedRuleJson.isNotBlank())
        val decodedCapturedRule = RuleJson.json.decodeFromString<TelemetryRule>(capturedRuleJson)
        assertEquals(originalRule.name, decodedCapturedRule.name)
        assertEquals(originalRule.cooldownScans, decodedCapturedRule.cooldownScans)
        assertEquals(originalRule.conditions, decodedCapturedRule.conditions)
        assertEquals(mktCtx.universeSize.toString(), row1[colIdx.getValue("mktUniverseSize")])
        assertEquals("2", row1[colIdx.getValue("preSummaryScanCount")])

        // Legacy archive without mfeAtMs, maeAtMs, ruleSnapshotJson, marketContext, preTriggerSummary
        val legacyFile = File(tempFolder.root, "legacy_missing_timing.json")
        legacyFile.writeText(
            """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "legacy_out_1",
                  "ruleId": "preset_aplus_long_harvester",
                  "ruleName": "Legacy Harvester",
                  "tag": "A_PLUS_LONG",
                  "symbol": "XRPUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 60000000,
                  "entryPrice": 0.5,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 61800000,
                  "triggerFeatures": {
                    "timestampMs": 60000000,
                    "livePrice": 0.5,
                    "struct": 82, "tact": 76, "inv": 74, "crowd": 22, "trade": 84,
                    "oiDeltaPct": 1.1, "oi20bPct": 2.1, "effortRatio": 1.5, "volScale": 1.0,
                    "change24hPct": 6.0, "confirmedStage": "EARLY BULL", "oiRegime": "NEW LONGS", "flowRegime": "EXPANSIVE BUYING"
                  },
                  "expectedSide": "LONG",
                  "resolvedPrice": 0.52,
                  "forwardReturnPct": 4.0,
                  "resolvedAtMs": 61800000,
                  "isResolved": true,
                  "maxFavorableExcursionPct": 5.5,
                  "maxAdverseExcursionPct": -1.2
                }
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )
        val legacyRecorder = RuleEventRecorder(legacyFile)
        val legacyOutcome = legacyRecorder.trackedOutcomes.value.single()
        assertNull(legacyOutcome.mfeAtMs)
        assertNull(legacyOutcome.maeAtMs)
        assertNull(legacyOutcome.ruleSnapshotJson)

        val legacyCsv = parseRfc4180Csv(legacyRecorder.exportSingleOutcomeCsv(legacyOutcome.id)!!)
        val lIdx = legacyCsv[0].withIndex().associate { (i, name) -> name to i }
        assertEquals("5.5000", legacyCsv[1][lIdx.getValue("maxFavorableExcursionPct")])
        assertEquals("-1.2000", legacyCsv[1][lIdx.getValue("maxAdverseExcursionPct")])
        assertEquals("", legacyCsv[1][lIdx.getValue("mfeAtMs")])
        assertEquals("", legacyCsv[1][lIdx.getValue("maeAtMs")])
        assertEquals("", legacyCsv[1][lIdx.getValue("minutesToMfe")])
        assertEquals("", legacyCsv[1][lIdx.getValue("minutesToMae")])
        assertEquals("", legacyCsv[1][lIdx.getValue("ruleSnapshotJson")])
        assertEquals("", legacyCsv[1][lIdx.getValue("mktUniverseSize")])
        assertEquals("", legacyCsv[1][lIdx.getValue("preSummaryScanCount")])
    }

    @Test
    fun perRulePreAndPostOverrides_andMultiScanLookbackWithoutPersistingPreHistory_andAggregateBounds() {
        val eventsFile = File(tempFolder.root, "selective_recording.json")
        val recorder = RuleEventRecorder(eventsFile, maxAggregateScanPoints = 40)
        val buffer = TelemetryHistoryBuffer()
        val evaluator = RuleEvaluator()
        val t0Base = 70_000_000L

        for (i in 0..24) {
            buffer.record(
                sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 2000.0 + i, updatedAtMs = t0Base + i * 60_000L).let {
                    it.copy(card8 = it.card8.copy(structuralDirectionScore = 60 + i))
                }
            )
        }
        val history10 = buffer.history("ETHUSDT", "5m")
        val extHistory25 = buffer.extendedHistory("ETHUSDT", "5m")
        val t0Row = extHistory25.last()

        // 1) Lookback evaluation (5 scans back) triggers cleanly while default recording saves 0 pre-trigger scans (t0 only)
        val lookbackRule = TelemetryRule(
            id = "lb_zero_pre",
            name = "Lookback Zero Pre",
            conditions = ConditionGroup(
                all = listOf(NumericCondition(NumericField.STRUCT, NumericOp.DELTA_GTE, 5.0, lookbackScans = 5))
            ),
            actions = listOf(RecordEventAction(tag = "LB_ZERO", includeHistoryScans = 10, preTriggerScans = 0))
        )
        val matchRes = evaluator.evaluate(lookbackRule, history10)
        assertTrue(matchRes.matched)
        val zeroEvt = recorder.recordSnapshotEvent(
            rule = lookbackRule,
            action = lookbackRule.actions.single() as RecordEventAction,
            historySnapshots = history10,
            matchedConditionsSummary = matchRes.matchedConditionsSummary,
            extendedHistorySnapshots = extHistory25,
            persistImmediately = false
        )!!
        assertEquals(1, zeroEvt.historyPoints.size)
        assertTrue(zeroEvt.priorHistoryPoints.isEmpty())
        assertEquals(t0Row.updatedAtMs, zeroEvt.historyPoints.single().timestampMs)

        // 2) Explicit preTriggerScans = 15 retains 15 pre + t0 (16 total: 6 in priorHistoryPoints + 10 in historyPoints)
        val overrideRule = TelemetryRule(
            id = "override_15_pre",
            name = "Override Pre 15 Post 15",
            conditions = ConditionGroup(all = listOf(NumericCondition(NumericField.STRUCT, NumericOp.GTE, 60.0))),
            actions = listOf(
                RecordEventAction(tag = "OVR_15", preTriggerScans = 15, postTriggerScans = 15),
                TagEventAction(tag = "OVR_15", trackOutcomeMinutes = 30, postTriggerScans = 15)
            )
        )
        val evt15 = recorder.recordSnapshotEvent(
            rule = overrideRule,
            action = overrideRule.actions.first() as RecordEventAction,
            historySnapshots = history10,
            extendedHistorySnapshots = extHistory25,
            persistImmediately = false
        )!!
        assertEquals(10, evt15.historyPoints.size)
        assertEquals(6, evt15.priorHistoryPoints.size)
        assertEquals(15, evt15.maxPostTriggerScans)

        // 3) postTriggerScans = 0 skips post snapshots while still resolving on ticks
        val postZeroOut = recorder.registerOutcomeTag(
            rule = overrideRule,
            action = TagEventAction(tag = "POST_ZERO", trackOutcomeMinutes = 10, postTriggerScans = 0),
            currentRow = t0Row.copy(symbol = "XRPUSDT", livePrice = 0.50),
            persistImmediately = false
        )!!
        recorder.onScanBatch(
            listOf(t0Row.copy(symbol = "XRPUSDT", livePrice = 0.55, updatedAtMs = t0Row.updatedAtMs + 60_000L)),
            forcePersist = false
        )
        assertTrue(recorder.trackedOutcomes.value.first { it.id == postZeroOut.id }.postTriggerPoints.isEmpty())
        assertEquals(1, recorder.onLivePriceTick("XRPUSDT", 0.56, nowMs = postZeroOut.targetAtMs))
        assertTrue(recorder.trackedOutcomes.value.first { it.id == postZeroOut.id }.isResolved)

        // 4) postTriggerScans = 15 captures up to 15 spaced scans over 30m
        val post15Out = recorder.registerOutcomeTag(
            rule = overrideRule,
            action = TagEventAction(tag = "OVR_15", trackOutcomeMinutes = 30, postTriggerScans = 15),
            currentRow = t0Row.copy(symbol = "SOLUSDT", livePrice = 100.0),
            persistImmediately = false
        )!!
        for (m in 1..30) {
            recorder.onScanBatch(
                listOf(t0Row.copy(symbol = "SOLUSDT", livePrice = 100.0 + m, updatedAtMs = t0Row.updatedAtMs + m * 60_000L)),
                forcePersist = false
            )
        }
        val solOut = recorder.trackedOutcomes.value.first { it.id == post15Out.id }
        assertEquals(15, solOut.postTriggerPoints.size)

        // 5) Aggregate memory cap (40) enforced without ever dropping t0 on events or outcomes
        val evtMax25 = recorder.recordSnapshotEvent(
            rule = overrideRule,
            action = RecordEventAction(tag = "BIG_25", preTriggerScans = 25),
            historySnapshots = history10.map { it.copy(symbol = "BTCUSDT") },
            extendedHistorySnapshots = extHistory25.map { it.copy(symbol = "BTCUSDT") },
            persistImmediately = true
        )!!
        val finalEvents = recorder.recordedEvents.value
        val finalOutcomes = recorder.trackedOutcomes.value
        val totalRemainingPoints =
            finalEvents.sumOf { it.priorHistoryPoints.size + it.historyPoints.size + it.postTriggerPoints.size } +
                finalOutcomes.sumOf { 1 + it.postTriggerPoints.size }
        assertTrue("Expected totalPoints <= 40, got $totalRemainingPoints", totalRemainingPoints <= 40)
        // t0 preserved on all events even after aggregate trimming
        assertTrue(finalEvents.all { it.historyPoints.isNotEmpty() })
        assertTrue(finalEvents.any { it.id == evtMax25.id })
        assertTrue(finalOutcomes.first { it.id == postZeroOut.id }.isResolved)
    }

    @Test
    fun streamBulkTrajectoriesCsv_groupsByOutcomeId_writesT0OnlyMetadata_reportsCoverage_andHandlesLegacyRecords() {
        val eventsFile = File(tempFolder.root, "bulk_trajectories_v2.json")
        val recorder = RuleEventRecorder(eventsFile)
        val buffer = TelemetryHistoryBuffer()
        val baseTs = 80_000_000L

        for (i in 0..4) {
            buffer.record(
                sampleRow(symbol = "ETHUSDT", timeframe = "5m", livePrice = 2000.0 + i * 10.0, updatedAtMs = baseTs + i * 60_000L)
            )
        }
        val hist10 = buffer.history("ETHUSDT", "5m")
        val ext5 = buffer.extendedHistory("ETHUSDT", "5m")
        val t0Row = ext5.last()
        val mktCtx = buffer.recordBatchMarketContext(listOf(t0Row))["5m"]!!

        // 1) Outcome 1: pre=2, post=2, resolved -> COMPLETE / COMPLETE
        val rule1 = RuleStore.defaultPresets()
            .first { it.id == "preset_aplus_long_harvester" }
            .copy(
                id = "bulk_rule_1",
                name = "Bulk, \"Complete\" Rule",
                actions = listOf(
                    RecordEventAction(tag = "A_PLUS_LONG", preTriggerScans = 2, postTriggerScans = 2),
                    TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 10, postTriggerScans = 2)
                )
            )
        recorder.recordSnapshotEvent(
            rule = rule1,
            action = rule1.actions[0] as RecordEventAction,
            historySnapshots = hist10,
            matchedConditionsSummary = listOf("Struct >= 80", "Stage == EARLY BULL"),
            extendedHistorySnapshots = ext5,
            marketContext = mktCtx,
            persistImmediately = false
        )!!
        val out1 = recorder.registerOutcomeTag(
            rule = rule1,
            action = rule1.actions[1] as TagEventAction,
            currentRow = t0Row,
            extendedHistorySnapshots = ext5,
            marketContext = mktCtx,
            matchedConditionsSummary = listOf("Struct >= 80", "Stage == EARLY BULL"),
            persistImmediately = false
        )!!
        recorder.onScanBatch(listOf(t0Row.copy(livePrice = 2060.0, updatedAtMs = t0Row.updatedAtMs + 2 * 60_000L)), forcePersist = false)
        assertEquals(1, recorder.onLivePriceTick("ETHUSDT", 2080.0, nowMs = out1.targetAtMs))
        recorder.onScanBatch(listOf(t0Row.copy(livePrice = 2085.0, updatedAtMs = out1.targetAtMs + 30_000L)), forcePersist = false)

        // 2) Outcome 2: intentional pre=0, post=0 on SAME (ETHUSDT, 5m) -> MUST NOT backfill from rule1!
        val t0Later = t0Row.copy(livePrice = 2090.0, updatedAtMs = out1.targetAtMs + 5 * 60_000L)
        val rule2 = TelemetryRule(
            id = "bulk_rule_zero",
            name = "Bulk Zero Pre Post",
            conditions = ConditionGroup(all = listOf(NumericCondition(NumericField.STRUCT, NumericOp.GTE, 50.0))),
            actions = listOf(
                RecordEventAction(tag = "ZERO_REC", preTriggerScans = 0, postTriggerScans = 0),
                TagEventAction(tag = "ZERO_REC", trackOutcomeMinutes = 15, postTriggerScans = 0)
            )
        )
        recorder.recordSnapshotEvent(
            rule = rule2,
            action = rule2.actions[0] as RecordEventAction,
            historySnapshots = listOf(t0Later),
            extendedHistorySnapshots = listOf(t0Row, t0Later),
            persistImmediately = false
        )!!
        val out2 = recorder.registerOutcomeTag(
            rule = rule2,
            action = rule2.actions[1] as TagEventAction,
            currentRow = t0Later,
            persistImmediately = false
        )!!

        // 3) Outcome 3: unresolved pending outcome with default post=12 and 1 captured post scan
        val rule3 = TelemetryRule(
            id = "bulk_rule_pending",
            name = "Bulk Pending Rule",
            conditions = ConditionGroup(all = listOf(NumericCondition(NumericField.TRADE, NumericOp.GTE, 50.0))),
            actions = listOf(TagEventAction(tag = "PENDING_LONG", trackOutcomeMinutes = 30))
        )
        val solT0 = sampleRow(symbol = "SOLUSDT", timeframe = "15m", livePrice = 100.0, updatedAtMs = baseTs + 10 * 60_000L)
        val out3 = recorder.registerOutcomeTag(
            rule = rule3,
            action = rule3.actions.single() as TagEventAction,
            currentRow = solT0,
            persistImmediately = false
        )!!
        recorder.onScanBatch(listOf(solT0.copy(livePrice = 102.0, updatedAtMs = solT0.updatedAtMs + 60_000L)), forcePersist = false)

        val baos = java.io.ByteArrayOutputStream()
        val exportResult = recorder.streamBulkTrajectoriesCsv(baos)
        assertEquals(3, exportResult.outcomeCount)
        assertEquals(8, exportResult.rowCount) // out1 (2 pre + t0 + 2 post = 5) + out2 (t0 = 1) + out3 (t0 + 1 post = 2)

        val records = parseRfc4180Csv(baos.toString(Charsets.UTF_8.name()))
        assertEquals(9, records.size) // header + 8 rows
        val headers = records[0]
        val colIdx = headers.withIndex().associate { (i, name) -> name to i }

        // Every row must align strictly with header column count and declare v2 schema
        for (rowIdx in 1 until records.size) {
            assertEquals("Row $rowIdx col mismatch", headers.size, records[rowIdx].size)
            assertEquals(RuleEventRecorder.BULK_TRAJECTORY_CSV_SCHEMA_VERSION, records[rowIdx][colIdx.getValue("exportSchemaVersion")])
        }

        // Note outcomes are stored newest-first: out3 (2 rows), out2 (1 row), out1 (5 rows)
        val out3Rows = records.drop(1).filter { it[colIdx.getValue("outcomeId")] == out3.id }
        assertEquals(listOf("t0", "t+1"), out3Rows.map { it[colIdx.getValue("scanLabel")] })
        assertEquals("PENDING", out3Rows[0][colIdx.getValue("outcomeStatus")])
        assertEquals("INCOMPLETE_PENDING", out3Rows[0][colIdx.getValue("postCoverageStatus")])
        assertEquals("INTENTIONALLY_OMITTED", out3Rows[0][colIdx.getValue("preCoverageStatus")]) // Tag-only rule -> requestedPre=0
        assertEquals("0", out3Rows[0][colIdx.getValue("requestedPreScans")])
        assertEquals("12", out3Rows[0][colIdx.getValue("requestedPostScans")])
        assertEquals("1", out3Rows[0][colIdx.getValue("actualPostScans")])
        assertEquals("", out3Rows[0][colIdx.getValue("resolvedPrice")])
        assertEquals("", out3Rows[1][colIdx.getValue("outcomeStatus")]) // blank on t+1
        assertEquals("", out3Rows[1][colIdx.getValue("ruleSnapshotJson")]) // blank on t+1

        val out2Rows = records.drop(1).filter { it[colIdx.getValue("outcomeId")] == out2.id }
        assertEquals(1, out2Rows.size) // Strict per-event only: NO neighbor backfill from out1
        assertEquals("t0", out2Rows[0][colIdx.getValue("scanLabel")])
        assertEquals("0", out2Rows[0][colIdx.getValue("requestedPreScans")])
        assertEquals("0", out2Rows[0][colIdx.getValue("actualPreScans")])
        assertEquals("INTENTIONALLY_OMITTED", out2Rows[0][colIdx.getValue("preCoverageStatus")])
        assertEquals("0", out2Rows[0][colIdx.getValue("requestedPostScans")])
        assertEquals("0", out2Rows[0][colIdx.getValue("actualPostScans")])
        assertEquals("INTENTIONALLY_OMITTED", out2Rows[0][colIdx.getValue("postCoverageStatus")])

        val out1Rows = records.drop(1).filter { it[colIdx.getValue("outcomeId")] == out1.id }
        assertEquals(listOf("t-2", "t-1", "t0", "t+1", "t+2"), out1Rows.map { it[colIdx.getValue("scanLabel")] })
        // PRE_TRIGGER and POST_TRIGGER rows must leave heavy & outcome-level metadata blank
        for (nonTrigger in listOf(out1Rows[0], out1Rows[1], out1Rows[3], out1Rows[4])) {
            assertEquals("", nonTrigger[colIdx.getValue("isResolved")])
            assertEquals("", nonTrigger[colIdx.getValue("outcomeStatus")])
            assertEquals("", nonTrigger[colIdx.getValue("forwardReturnPct")])
            assertEquals("", nonTrigger[colIdx.getValue("requestedPreScans")])
            assertEquals("", nonTrigger[colIdx.getValue("matchedConditionsSummary")])
            assertEquals("", nonTrigger[colIdx.getValue("preSummaryScanCount")])
            assertEquals("", nonTrigger[colIdx.getValue("mktUniverseSize")])
            assertEquals("", nonTrigger[colIdx.getValue("ruleSnapshotJson")])
        }
        // TRIGGER (t0) row has complete outcome, coverage, preSummary, marketContext, and ruleSnapshotJson
        val out1T0 = out1Rows[2]
        assertEquals("TRIGGER", out1T0[colIdx.getValue("scanPhase")])
        assertEquals("RESOLVED", out1T0[colIdx.getValue("outcomeStatus")])
        assertEquals("2", out1T0[colIdx.getValue("requestedPreScans")])
        assertEquals("2", out1T0[colIdx.getValue("actualPreScans")])
        assertEquals("COMPLETE", out1T0[colIdx.getValue("preCoverageStatus")])
        assertEquals("2", out1T0[colIdx.getValue("requestedPostScans")])
        assertEquals("2", out1T0[colIdx.getValue("actualPostScans")])
        assertEquals("COMPLETE", out1T0[colIdx.getValue("postCoverageStatus")])
        assertEquals(mktCtx.universeSize.toString(), out1T0[colIdx.getValue("mktUniverseSize")])
        assertEquals("5", out1T0[colIdx.getValue("preSummaryScanCount")])
        assertTrue(out1T0[colIdx.getValue("ruleSnapshotJson")].contains("bulk_rule_1"))

        // Existing exports remain untouched
        val outcomesV2 = parseRfc4180Csv(recorder.exportOutcomesCsv())
        assertEquals(33, outcomesV2[0].size)
        assertEquals(RuleEventRecorder.OUTCOMES_CSV_SCHEMA_VERSION, outcomesV2[1][29])
        val singleV1 = parseRfc4180Csv(recorder.exportSingleOutcomeCsv(out1.id)!!)
        val singleSchemaIdx = singleV1[0].indexOf("exportSchemaVersion")
        assertEquals(RuleEventRecorder.SINGLE_OUTCOME_CSV_SCHEMA_VERSION, singleV1[1][singleSchemaIdx])

        // 4) Memory-trimmed coverage status + legacy JSON without ruleSnapshotJson
        val trimmedFile = File(tempFolder.root, "trimmed_and_legacy.json")
        trimmedFile.writeText(
            """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "legacy_v2_out",
                  "ruleId": "old_rule",
                  "ruleName": "Legacy Rule",
                  "tag": "LEGACY_TAG",
                  "symbol": "BTCUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 50000000,
                  "entryPrice": 40000.0,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 51800000,
                  "triggerFeatures": {
                    "timestampMs": 50000000,
                    "livePrice": 40000.0,
                    "struct": 75, "tact": 70, "inv": 70, "crowd": 25, "trade": 75,
                    "oiDeltaPct": 1.0, "oi20bPct": 2.0, "effortRatio": 1.2, "volScale": 1.0,
                    "change24hPct": 3.0, "confirmedStage": "EARLY BULL", "oiRegime": "NEW LONGS", "flowRegime": "EXPANSIVE BUYING"
                  },
                  "resolvedPrice": 41200.0,
                  "forwardReturnPct": 3.0,
                  "isResolved": true
                }
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )
        val trimmedRecorder = RuleEventRecorder(trimmedFile, maxAggregateScanPoints = 5)
        val bigRule = TelemetryRule(
            id = "trim_rule",
            name = "Trim Rule",
            conditions = ConditionGroup(all = listOf(NumericCondition(NumericField.STRUCT, NumericOp.GTE, 50.0))),
            actions = listOf(
                RecordEventAction(tag = "TRIM", preTriggerScans = 4, postTriggerScans = 2),
                TagEventAction(tag = "TRIM", trackOutcomeMinutes = 10, postTriggerScans = 2)
            )
        )
        trimmedRecorder.recordSnapshotEvent(
            rule = bigRule,
            action = bigRule.actions[0] as RecordEventAction,
            historySnapshots = hist10,
            extendedHistorySnapshots = ext5,
            persistImmediately = false
        )
        val trimmedOut = trimmedRecorder.registerOutcomeTag(
            rule = bigRule,
            action = bigRule.actions[1] as TagEventAction,
            currentRow = t0Row,
            persistImmediately = true
        )!!
        // Legacy JSON outcome stays persisted -> stream directly from disk too
        val diskBaos = java.io.ByteArrayOutputStream()
        RuleEventRecorder.streamBulkTrajectoriesCsvFromFile(trimmedFile, diskBaos)
        val trimmedRows = parseRfc4180Csv(diskBaos.toString(Charsets.UTF_8.name()))
        val tCol = trimmedRows[0].withIndex().associate { (i, name) -> name to i }
        val trimOutRow = trimmedRows.drop(1).first { it[tCol.getValue("outcomeId")] == trimmedOut.id && it[tCol.getValue("scanPhase")] == "TRIGGER" }
        assertEquals("MEMORY_TRIMMED", trimOutRow[tCol.getValue("preCoverageStatus")])
        val legacyRow = trimmedRows.drop(1).first { it[tCol.getValue("outcomeId")] == "legacy_v2_out" }
        assertEquals("UNKNOWN_LEGACY", legacyRow[tCol.getValue("preCoverageStatus")])
        assertEquals("UNKNOWN_LEGACY", legacyRow[tCol.getValue("postCoverageStatus")])
        assertEquals("", legacyRow[tCol.getValue("requestedPreScans")])
        assertEquals("", legacyRow[tCol.getValue("requestedPostScans")])
        assertEquals("", legacyRow[tCol.getValue("mfeAtMs")])
    }

    @Test
    fun ruleEventRecorder_deduplicatesActivePending_protectsResolvedFromPendingFlood_resolvesInScanBatch_andClearsResolved() {
        val eventsFile = File(tempFolder.root, "eviction_protection.json")
        val recorder = RuleEventRecorder(eventsFile)
        val rule1 = RuleStore.defaultPresets().first { it.id == "preset_aplus_long_harvester" }
        val rule2 = RuleStore.defaultPresets().first { it.id == "preset_bull_trend_harvester" }
        val tagAction = TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30)

        val t0 = 10_000_000L
        val row1 = sampleRow(symbol = "PUMPUSDT", timeframe = "1m", livePrice = 1.0, updatedAtMs = t0)
        val first = recorder.registerOutcomeTag(rule1, tagAction, row1, persistImmediately = false)
        assertNotNull(first)

        // Overlapping trigger for same (ruleId, symbol, timeframe) while still pending is deduplicated
        val dup = recorder.registerOutcomeTag(
            rule1,
            tagAction,
            row1.copy(livePrice = 1.02, updatedAtMs = t0 + 180_000L),
            persistImmediately = false
        )
        assertNull(dup)
        assertEquals(1, recorder.trackedOutcomes.value.size)

        // Different rule or different timeframe on same symbol is still allowed
        assertNotNull(
            recorder.registerOutcomeTag(
                rule2,
                TagEventAction(tag = "BULL_TREND_LONG", trackOutcomeMinutes = 30),
                row1.copy(updatedAtMs = t0 + 60_000L),
                persistImmediately = false
            )
        )
        assertNotNull(
            recorder.registerOutcomeTag(
                rule1,
                tagAction,
                row1.copy(timeframe = "5m", updatedAtMs = t0 + 60_000L),
                persistImmediately = false
            )
        )
        assertEquals(3, recorder.trackedOutcomes.value.size)

        // onScanBatch resolves overdue outcomes even without onLivePriceTick (exact tf + symbol fallback)
        val dueTs = t0 + 31 * 60_000L
        val resolvedInBatch = recorder.onScanBatch(
            rows = listOf(sampleRow(symbol = "PUMPUSDT", timeframe = "1m", livePrice = 1.10, updatedAtMs = dueTs)),
            forcePersist = false
        )
        assertTrue(resolvedInBatch >= 3)
        assertTrue(recorder.trackedOutcomes.value.all { it.isResolved })
        assertFalse(recorder.hasPendingOutcome("PUMPUSDT"))

        // Once resolved, same (ruleId, symbol, timeframe) can register a new outcome
        assertNotNull(
            recorder.registerOutcomeTag(
                rule1,
                tagAction,
                row1.copy(livePrice = 1.11, updatedAtMs = dueTs + 60_000L),
                persistImmediately = false
            )
        )

        // clearResolvedOutcomes removes resolved items & paired AUTO_TRIGGER events while keeping pending items & RECORD_ACTION events
        recorder.recordSnapshotEvent(
            rule = rule1,
            action = RecordEventAction(tag = "A_PLUS_LONG", preTriggerScans = 0),
            historySnapshots = listOf(row1.copy(updatedAtMs = dueTs + 60_000L)),
            triggerSource = "AUTO_TRIGGER",
            persistImmediately = false
        )
        recorder.recordSnapshotEvent(
            rule = rule1,
            action = RecordEventAction(tag = "MANUAL_REC", preTriggerScans = 0),
            historySnapshots = listOf(row1.copy(updatedAtMs = t0)),
            triggerSource = "RECORD_ACTION",
            persistImmediately = false
        )
        val cleared = recorder.clearResolvedOutcomes()
        assertEquals(3, cleared)
        assertEquals(1, recorder.trackedOutcomes.value.size)
        assertFalse(recorder.trackedOutcomes.value.single().isResolved)
        assertEquals(2, recorder.recordedEvents.value.size) // pending AUTO_TRIGGER + explicit RECORD_ACTION kept

        // Pending flood protection: fill 2050 resolved + 499 pending, verify 500th pending succeeds, 501st is throttled to preserve resolved pool
        val floodFile = File(tempFolder.root, "flood_protection.json")
        val floodRecorder = RuleEventRecorder(floodFile)
        val totalResolved = RuleEventRecorder.MAX_TRACKED_OUTCOMES - RuleEventRecorder.MAX_ACTIVE_PENDING_WITH_RESOLVED
        for (i in 1..totalResolved) {
            val r = sampleRow(symbol = "RES${i}USDT", timeframe = "5m", livePrice = 10.0, updatedAtMs = t0 + i * 1_000L)
            floodRecorder.registerOutcomeTag(rule1, tagAction, r, persistImmediately = false)
            floodRecorder.onLivePriceTick("RES${i}USDT", 10.5, nowMs = t0 + i * 1_000L + 31 * 60_000L)
        }
        assertEquals(totalResolved, floodRecorder.trackedOutcomes.value.count { it.isResolved })

        for (i in 1..RuleEventRecorder.MAX_ACTIVE_PENDING_WITH_RESOLVED) {
            val p = sampleRow(symbol = "PEN${i}USDT", timeframe = "5m", livePrice = 20.0, updatedAtMs = dueTs + i * 1_000L)
            assertNotNull(floodRecorder.registerOutcomeTag(rule1, tagAction, p, persistImmediately = false))
        }
        assertEquals(RuleEventRecorder.MAX_TRACKED_OUTCOMES, floodRecorder.trackedOutcomes.value.size)
        assertEquals(
            RuleEventRecorder.MAX_ACTIVE_PENDING_WITH_RESOLVED,
            floodRecorder.trackedOutcomes.value.count { !it.isResolved }
        )

        // Next pending trigger when resolved > 0 and pending >= 500 must NOT evict resolved outcomes
        val overflow = floodRecorder.registerOutcomeTag(
            rule1,
            tagAction,
            sampleRow(symbol = "OVERFLOWUSDT", timeframe = "5m", livePrice = 30.0, updatedAtMs = dueTs + 900_000L),
            persistImmediately = false
        )
        assertNull(overflow)
        assertEquals(totalResolved, floodRecorder.trackedOutcomes.value.count { it.isResolved })
        assertEquals(RuleEventRecorder.MAX_ACTIVE_PENDING_WITH_RESOLVED, floodRecorder.trackedOutcomes.value.count { !it.isResolved })
    }

    @Test
    fun expectedSideInference_andReloadRepair_ignoreShortCoveringPhrase_recomputeDirectionalReturn_andPreferSnapshotSide() {
        // 1) Registration: OI_REGIME_20=SHORT COVERING RALLY paired with PaperBotAction(LONG) resolves LONG, not SHORT
        val liveFile = File(tempFolder.root, "short_cover_live.json")
        val liveRecorder = RuleEventRecorder(liveFile)
        val longShortCoverRule = TelemetryRule(
            id = "rule_short_cover_long",
            name = "Draft: OI_REGIME_20=SHORT COVERING RALLY",
            conditions = ConditionGroup(
                all = listOf(EnumCondition(EnumField.OI_REGIME, EnumOp.EQ, "SHORT COVERING"))
            ),
            actions = listOf(
                TagEventAction(tag = "HYP_CAT_OI_REGIME_20_SHORT_COVER", trackOutcomeMinutes = 15),
                PaperBotAction(side = "LONG", maxLeverage = 2)
            )
        )
        val bullNameShortBotRule = TelemetryRule(
            id = "rule_bull_name_short_bot",
            name = "EARLY BULL Reversal Fade",
            conditions = ConditionGroup(
                all = listOf(NumericCondition(NumericField.STRUCT, NumericOp.GTE, 50.0))
            ),
            actions = listOf(
                TagEventAction(tag = "HYP_BULL_OVERRIDE", trackOutcomeMinutes = 15),
                PaperBotAction(side = "SHORT", maxLeverage = 2)
            )
        )
        val t0 = 90_000_000L
        val row = sampleRow(symbol = "POWERUSDT", timeframe = "5m", livePrice = 1.0, updatedAtMs = t0)
        val outLong = liveRecorder.registerOutcomeTag(
            rule = longShortCoverRule,
            action = longShortCoverRule.actions[0] as TagEventAction,
            currentRow = row,
            persistImmediately = false
        )!!
        assertEquals("LONG", outLong.expectedSide)

        // PaperBotAction(side = "SHORT") must override "BULL" tokens in ruleName
        val outShortOverride = liveRecorder.registerOutcomeTag(
            rule = bullNameShortBotRule,
            action = bullNameShortBotRule.actions[0] as TagEventAction,
            currentRow = row.copy(symbol = "ETHUSDT", livePrice = 2000.0),
            persistImmediately = false
        )!!
        assertEquals("SHORT", outShortOverride.expectedSide)

        // 2) Reload repair:
        //    - Legacy row with corrupted expectedSide = "SHORT" + PaperBotAction(LONG) snapshot -> repaired to "LONG" AND directionalReturnPct flipped from -4.0 to +4.0
        //    - Row with blank ruleSnapshotJson -> left untouched (expectedSide remains "SHORT" and directionalReturnPct stays -4.0)
        //    - Row with "BULL" in ruleName + PaperBotAction(SHORT) snapshot -> repaired to "SHORT" AND directionalReturnPct becomes -3.0
        val longRuleJsonEscaped = RuleJson.json.encodeToString(TelemetryRule.serializer(), longShortCoverRule)
            .replace("\\", "\\\\").replace("\"", "\\\"")
        val shortOverrideJsonEscaped = RuleJson.json.encodeToString(TelemetryRule.serializer(), bullNameShortBotRule)
            .replace("\\", "\\\\").replace("\"", "\\\"")

        val repairFile = File(tempFolder.root, "short_cover_reload_repair.json")
        repairFile.writeText(
            """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "out_repair_long",
                  "ruleId": "rule_short_cover_long",
                  "ruleName": "Draft: OI_REGIME_20=SHORT COVERING RALLY",
                  "tag": "HYP_CAT_OI_REGIME_20_SHORT_COVER",
                  "symbol": "POWERUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 90000000,
                  "entryPrice": 1.0,
                  "trackOutcomeMinutes": 15,
                  "targetAtMs": 90900000,
                  "triggerFeatures": {
                    "timestampMs": 90000000,
                    "livePrice": 1.0,
                    "struct": 70, "tact": 70, "inv": 70, "crowd": 30, "trade": 75,
                    "oiDeltaPct": 1.0, "oi20bPct": 2.0, "effortRatio": 1.2, "volScale": 1.0,
                    "change24hPct": 2.0, "confirmedStage": "EARLY BULL", "oiRegime": "SHORT COVERING", "flowRegime": "EXPANSIVE BUYING"
                  },
                  "expectedSide": "SHORT",
                  "resolvedPrice": 1.04,
                  "forwardReturnPct": 4.0,
                  "resolvedAtMs": 90900000,
                  "isResolved": true,
                  "ruleSnapshotJson": "$longRuleJsonEscaped"
                },
                {
                  "id": "out_blank_snapshot",
                  "ruleId": "rule_short_cover_long",
                  "ruleName": "Draft: OI_REGIME_20=SHORT COVERING RALLY",
                  "tag": "HYP_CAT_OI_REGIME_20_SHORT_COVER",
                  "symbol": "SUIUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 90000000,
                  "entryPrice": 1.0,
                  "trackOutcomeMinutes": 15,
                  "targetAtMs": 90900000,
                  "triggerFeatures": {
                    "timestampMs": 90000000,
                    "livePrice": 1.0,
                    "struct": 70, "tact": 70, "inv": 70, "crowd": 30, "trade": 75,
                    "oiDeltaPct": 1.0, "oi20bPct": 2.0, "effortRatio": 1.2, "volScale": 1.0,
                    "change24hPct": 2.0, "confirmedStage": "EARLY BULL", "oiRegime": "SHORT COVERING", "flowRegime": "EXPANSIVE BUYING"
                  },
                  "expectedSide": "SHORT",
                  "resolvedPrice": 1.04,
                  "forwardReturnPct": 4.0,
                  "resolvedAtMs": 90900000,
                  "isResolved": true,
                  "ruleSnapshotJson": "   "
                },
                {
                  "id": "out_bull_override_short",
                  "ruleId": "rule_bull_name_short_bot",
                  "ruleName": "EARLY BULL Reversal Fade",
                  "tag": "HYP_BULL_OVERRIDE",
                  "symbol": "ETHUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 90000000,
                  "entryPrice": 2000.0,
                  "trackOutcomeMinutes": 15,
                  "targetAtMs": 90900000,
                  "triggerFeatures": {
                    "timestampMs": 90000000,
                    "livePrice": 2000.0,
                    "struct": 70, "tact": 70, "inv": 70, "crowd": 30, "trade": 75,
                    "oiDeltaPct": 1.0, "oi20bPct": 2.0, "effortRatio": 1.2, "volScale": 1.0,
                    "change24hPct": 2.0, "confirmedStage": "EARLY BULL", "oiRegime": "SHORT COVERING", "flowRegime": "EXPANSIVE BUYING"
                  },
                  "expectedSide": "LONG",
                  "resolvedPrice": 2060.0,
                  "forwardReturnPct": 3.0,
                  "resolvedAtMs": 90900000,
                  "isResolved": true,
                  "ruleSnapshotJson": "$shortOverrideJsonEscaped"
                }
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8
        )

        val repairedRecorder = RuleEventRecorder(repairFile)
        val byId = repairedRecorder.trackedOutcomes.value.associateBy { it.id }

        val repairedLong = byId.getValue("out_repair_long")
        assertEquals("LONG", repairedLong.expectedSide)
        assertEquals(4.0, repairedLong.effectiveReturnPct!!, 1e-6)

        val blankSnap = byId.getValue("out_blank_snapshot")
        assertEquals("SHORT", blankSnap.expectedSide)
        assertEquals(-4.0, blankSnap.effectiveReturnPct!!, 1e-6)

        val bullOverridden = byId.getValue("out_bull_override_short")
        assertEquals("SHORT", bullOverridden.expectedSide)
        assertEquals(-3.0, bullOverridden.effectiveReturnPct!!, 1e-6)

        // Verify Outcomes CSV and Trajectory v2 CSV both carry recomputed directionalReturnPct
        val outcomesCsv = parseRfc4180Csv(repairedRecorder.exportOutcomesCsv())
        val oIdx = outcomesCsv[0].withIndex().associate { (i, name) -> name to i }
        val oById = outcomesCsv.drop(1).associateBy { it[oIdx.getValue("id")] }
        assertEquals("LONG", oById.getValue("out_repair_long")[oIdx.getValue("expectedSide")])
        assertEquals("4.0000", oById.getValue("out_repair_long")[oIdx.getValue("directionalReturnPct")])
        assertEquals("SHORT", oById.getValue("out_blank_snapshot")[oIdx.getValue("expectedSide")])
        assertEquals("-4.0000", oById.getValue("out_blank_snapshot")[oIdx.getValue("directionalReturnPct")])
        assertEquals("SHORT", oById.getValue("out_bull_override_short")[oIdx.getValue("expectedSide")])
        assertEquals("-3.0000", oById.getValue("out_bull_override_short")[oIdx.getValue("directionalReturnPct")])

        val trajBaos = java.io.ByteArrayOutputStream()
        repairedRecorder.streamBulkTrajectoriesCsv(trajBaos)
        val trajCsv = parseRfc4180Csv(trajBaos.toString(Charsets.UTF_8.name()))
        val tIdx = trajCsv[0].withIndex().associate { (i, name) -> name to i }
        val tById = trajCsv.drop(1).associateBy { it[tIdx.getValue("outcomeId")] }
        assertEquals("LONG", tById.getValue("out_repair_long")[tIdx.getValue("expectedSide")])
        assertEquals("4.0000", tById.getValue("out_repair_long")[tIdx.getValue("directionalReturnPct")])
        assertEquals("SHORT", tById.getValue("out_blank_snapshot")[tIdx.getValue("expectedSide")])
        assertEquals("-4.0000", tById.getValue("out_blank_snapshot")[tIdx.getValue("directionalReturnPct")])
        assertEquals("SHORT", tById.getValue("out_bull_override_short")[tIdx.getValue("expectedSide")])
        assertEquals("-3.0000", tById.getValue("out_bull_override_short")[tIdx.getValue("directionalReturnPct")])
    }

    @Test
    fun ruleStore_updateTimeframeFilter_persists1m5mAndNull_preservingIdAndRuleFields() {
        val rulesFile = File(tempFolder.root, "telemetry_rules_tf_edit.json")
        val store = RuleStore(rulesFile)
        val original = TelemetryRule(
            id = "probe_keep_id",
            name = "Keep Identity Probe",
            enabled = false,
            timeframeFilter = null,
            cooldownScans = 7,
            conditions = ConditionGroup(
                all = listOf(
                    NumericCondition(field = NumericField.TRADE, op = NumericOp.GTE, value = 42.0)
                )
            ),
            actions = listOf(
                TagEventAction(tag = "PROBE_KEEP", trackOutcomeMinutes = 30)
            )
        )
        store.upsertRule(original)

        store.updateTimeframeFilter("probe_keep_id", "1m")
        var loaded = RuleStore(rulesFile).rules.value.single { it.id == "probe_keep_id" }
        assertEquals("1m", loaded.timeframeFilter)
        assertEquals(original.id, loaded.id)
        assertEquals(original.name, loaded.name)
        assertEquals(original.enabled, loaded.enabled)
        assertEquals(original.cooldownScans, loaded.cooldownScans)
        assertEquals(original.conditions, loaded.conditions)
        assertEquals(original.actions, loaded.actions)

        store.updateTimeframeFilter("probe_keep_id", "5m")
        loaded = RuleStore(rulesFile).rules.value.single { it.id == "probe_keep_id" }
        assertEquals("5m", loaded.timeframeFilter)
        assertEquals(original.conditions, loaded.conditions)

        store.updateTimeframeFilter("probe_keep_id", null)
        loaded = RuleStore(rulesFile).rules.value.single { it.id == "probe_keep_id" }
        assertNull(loaded.timeframeFilter)
        assertEquals(original.id, loaded.id)
        assertEquals(original.cooldownScans, loaded.cooldownScans)

        store.updateTimeframeFilter("probe_keep_id", "ANY")
        loaded = RuleStore(rulesFile).rules.value.single { it.id == "probe_keep_id" }
        assertNull(loaded.timeframeFilter)
    }

    @Test
    fun recordedScanPoint_capturesDerivedMetrics_andDeserializesLegacyRowsWithNullDefaults() {
        val rowWithDerived = sampleRow(symbol = "NEARUSDT", timeframe = "5m", updatedAtMs = 9_000_000L).copy(
            closedEffortRatio = 1.42,
            barElapsedRatio = 0.26,
            effortPace = 1.85,
            oiDeltaStreakScans = -3
        )
        val pt = RecordedScanPoint.fromRow(rowWithDerived)
        assertEquals(1.42, pt.closedEffortRatio!!, 1e-9)
        assertEquals(0.26, pt.barElapsedRatio!!, 1e-9)
        assertEquals(1.85, pt.effortPace!!, 1e-9)
        assertEquals(-3, pt.oiDeltaStreakScans)

        // Non-finite derived doubles sanitize to null
        val rowWithNaN = rowWithDerived.copy(
            closedEffortRatio = Double.NaN,
            barElapsedRatio = Double.POSITIVE_INFINITY,
            effortPace = Double.NEGATIVE_INFINITY
        )
        val sanitizedPt = RecordedScanPoint.fromRow(rowWithNaN)
        assertNull(sanitizedPt.closedEffortRatio)
        assertNull(sanitizedPt.barElapsedRatio)
        assertNull(sanitizedPt.effortPace)
        assertEquals(-3, sanitizedPt.oiDeltaStreakScans)

        // Legacy JSON without closedEffortRatio / barElapsedRatio / effortPace / oiDeltaStreakScans deserializes with null
        val legacyJson = """
            {
              "recordedEvents": [
                {
                  "id": "evt_legacy_1",
                  "ruleId": "short_oineg_eff1x_5m",
                  "ruleName": "Short OI Neg Eff 1x",
                  "tag": "RULE_TRIGGER",
                  "symbol": "NEARUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 9000000,
                  "historyPoints": [
                    {
                      "timestampMs": 9000000,
                      "livePrice": 3.5,
                      "struct": 30,
                      "tact": 25,
                      "inv": 40,
                      "crowd": 55,
                      "trade": 65,
                      "oiDeltaPct": -0.01,
                      "oi20bPct": -0.5,
                      "effortRatio": 0.45,
                      "volScale": 1.1,
                      "change24hPct": 2.0,
                      "confirmedStage": "EARLY / ESTABLISHED BEAR",
                      "oiRegime": "LONG EXIT",
                      "flowRegime": "THIN-BID DROP"
                    }
                  ]
                }
              ],
              "trackedOutcomes": []
            }
        """.trimIndent()
        val eventsFile = File(tempFolder.root, "legacy_recorded_point.json")
        eventsFile.writeText(legacyJson, Charsets.UTF_8)
        val loadedRecorder = RuleEventRecorder(eventsFile, readOnly = true)
        val loadedPoint = loadedRecorder.recordedEvents.value.single().historyPoints.single()
        assertNull(loadedPoint.closedEffortRatio)
        assertNull(loadedPoint.barElapsedRatio)
        assertNull(loadedPoint.effortPace)
        assertNull(loadedPoint.oiDeltaStreakScans)
        assertEquals(0.45, loadedPoint.effortRatio, 1e-9)
    }

    @Test
    fun backfillPreTriggerPointsFromCsv_restoresOverlappingScansSafely_isIdempotent_andRejectsInvalidCsv() {
        val eventsFile = File(tempFolder.root, "backfill_events.json")
        val recorder = RuleEventRecorder(eventsFile)

        val t0 = 1_797_608_699_017L
        val rule = TelemetryRule(
            id = "clean_bull_long",
            name = "Clean Bull Long",
            conditions = ConditionGroup(all = listOf(BooleanCondition(BooleanField.IS_CLEAN_BULL, BooleanOp.IS, true))),
            actions = listOf(TagEventAction(tag = "CLEAN_BULL_LONG", trackOutcomeMinutes = 30))
        )
        val triggerRow = sampleRow(symbol = "TAKEUSDT", timeframe = "5m", livePrice = 0.06947, updatedAtMs = t0)
        val tracked = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "CLEAN_BULL_LONG", trackOutcomeMinutes = 30),
            currentRow = triggerRow
        )!!
        // No paired recordedEvent exists -> currently TRIGGER_ONLY_FALLBACK (1 scan)
        val before = RuleEventRecorder.resolveOutcomeTrajectory(tracked, recorder.recordedEvents.value)
        assertEquals(RuleEventRecorder.HISTORY_SOURCE_TRIGGER_FALLBACK, before.historySource)
        assertEquals(1, before.preTriggerPoints.size)

        // CSV contains 2 overlapping earlier scans (including quoted ruleName) + 1 future scan (must be ignored)
        // + 1 different symbol scan (must be ignored) + 1 duplicate timestamp (must dedup)
        val csv = """
            outcomeId,ruleId,ruleName,symbol,timeframe,timestampMs,livePrice,struct,tact,inv,crowd,trade,oiDeltaPct,oi20bPct,effortRatio,volScale,change24hPct,confirmedStage,oiRegime,flowRegime,warningFlags,deltaPct,closedDeltaPct,buySharePct,sellSharePct
            other_1,probe,"Probe, @@Active@@",TAKEUSDT,5m,${t0 - 120_000L},0.06938,70,79,85,50,42,-0.6819,-1.0,1.2,1.0,5.0,ESTABLISHED BULL,LONG EXIT,THIN-ASK DRIFT,SQUEEZE_RISK|LONG_TRAP,-12.5,-10.0,43.75,56.25
            other_1,probe,"Probe, @@Active@@",TAKEUSDT,5m,${t0 - 60_000L},0.06956,75,93,95,10,79,-0.1211,-0.5,1.4,1.0,5.2,ESTABLISHED BULL,NEUTRAL,THIN-ASK DRIFT,,8.0,6.0,54.0,46.0
            other_dup,probe,"Dup",TAKEUSDT,5m,${t0 - 60_000L},0.09999,1,1,1,1,1,0,0,0,0,0,ROTATION,NEUTRAL,BALANCED FLOW,,,,,
            other_future,probe,"Future",TAKEUSDT,5m,${t0 + 60_000L},0.06100,20,20,20,20,20,0,0,0,0,0,EARLY BEAR,NEUTRAL,BALANCED FLOW,,,,,
            other_sym,probe,"Sym",BTCUSDT,5m,${t0 - 60_000L},90000.0,80,80,80,80,80,0,0,0,0,0,EARLY BULL,NEUTRAL,BALANCED FLOW,,,,,
        """.trimIndent().replace("@@", "\"\"")

        // Invalid CSV (missing required columns) throws and modifies nothing
        var invalidErr: Throwable? = null
        try {
            recorder.backfillPreTriggerPointsFromCsv("foo,bar\n1,2\n".byteInputStream(Charsets.UTF_8))
        } catch (t: IllegalArgumentException) {
            invalidErr = t
        }
        assertNotNull(invalidErr)
        assertTrue(recorder.trackedOutcomes.value.single().preTriggerPoints.isEmpty())

        // First import restores exactly the 2 valid pre-trigger TAKEUSDT scans
        val res1 = recorder.backfillPreTriggerPointsFromCsv(csv.byteInputStream(Charsets.UTF_8))
        assertEquals(1, res1.updatedOutcomes)
        assertEquals(2, res1.restoredScanPoints)
        assertEquals(5, res1.parsedRows)

        // Reload from disk to verify atomic persistence & backward-compatible deserialization
        val reloaded = RuleEventRecorder(eventsFile)
        val reloadedOut = reloaded.trackedOutcomes.value.single()
        assertEquals(2, reloadedOut.preTriggerPoints.size)
        assertEquals(0.06947, reloadedOut.entryPrice, 1e-9)
        assertEquals(t0, reloadedOut.triggerFeatures.timestampMs)

        val traj = RuleEventRecorder.resolveOutcomeTrajectory(reloadedOut, reloaded.recordedEvents.value)
        assertEquals(RuleEventRecorder.HISTORY_SOURCE_CSV_BACKFILL, traj.historySource)
        assertEquals(3, traj.preTriggerPoints.size) // t-2, t-1, t0
        assertEquals(listOf("t-2", "t-1", "t0"), traj.steps.map { it.scanLabel })
        assertEquals(0.06938, traj.steps[0].point.livePrice, 1e-9)
        assertEquals(listOf("SQUEEZE_RISK", "LONG_TRAP"), traj.steps[0].point.warningFlags)
        assertEquals(-10.0, traj.steps[0].point.closedDeltaPct!!, 1e-9)
        assertEquals(0.06956, traj.steps[1].point.livePrice, 1e-9) // dedup kept first
        assertEquals(t0, traj.steps[2].point.timestampMs)

        // Idempotent: second import updates 0 outcomes
        val res2 = reloaded.backfillPreTriggerPointsFromCsv(csv.byteInputStream(Charsets.UTF_8))
        assertEquals(0, res2.updatedOutcomes)
        assertEquals(0, res2.restoredScanPoints)
    }
}
