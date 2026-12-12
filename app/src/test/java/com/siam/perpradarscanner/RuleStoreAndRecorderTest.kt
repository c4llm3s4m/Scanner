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
import com.siam.perpradarscanner.data.rule.TagEventAction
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
        assertEquals(4, seeded.size)
        assertTrue(seeded.first { it.id == "preset_exhaustion_fade" }.enabled)
        assertTrue(seeded.first { it.id == "preset_aplus_harvester" }.enabled)
        assertFalse(seeded.first { it.id == "preset_oi_squeeze_flip" }.enabled)
        assertTrue(seeded.first { it.id == "preset_distribution_fade_sniper" }.enabled)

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
        assertEquals(5, reloaded.rules.value.size)
        assertTrue(reloaded.rules.value.first { it.id == "preset_oi_squeeze_flip" }.enabled)
        assertEquals("Custom Test", reloaded.rules.value.first { it.id == "custom_1" }.name)

        // Built-in rules cannot be deleted, while custom rules are deleted and persisted
        val builtInRule = TelemetryRule(
            id = "builtin_guard_test",
            name = "Built-In Guard",
            conditions = ConditionGroup(
                all = listOf(NumericCondition(NumericField.TRADE, NumericOp.GTE, 80.0))
            ),
            actions = listOf(AlertAction("Built-In"))
        )
        reloaded.upsertRule(builtInRule)
        assertEquals(6, reloaded.rules.value.size)

        reloaded.deleteRule("builtin_guard_test")
        reloaded.deleteRule("preset_exhaustion_fade")
        assertEquals(6, reloaded.rules.value.size)

        reloaded.deleteRule("custom_1")
        assertEquals(5, reloaded.rules.value.size)
        val afterDelete = RuleStore(file)
        assertEquals(5, afterDelete.rules.value.size)
        assertTrue(afterDelete.rules.value.none { it.id == "custom_1" })

        afterDelete.resetDefaults()
        assertFalse(afterDelete.rules.value.first { it.id == "preset_oi_squeeze_flip" }.enabled)

        // Corrupt file falls back cleanly to defaults
        file.writeText("{not valid json", Charsets.UTF_8)
        val recovered = RuleStore(file)
        assertEquals(4, recovered.rules.value.size)
    }

    @Test
    fun ruleEventRecorder_capturesHistory_resolvesOnLivePriceTick_andExportsCsv() {
        val eventsFile = File(tempFolder.root, "rule_events.json")
        val recorder = RuleEventRecorder(eventsFile)

        val rule = RuleStore.defaultPresets().first { it.id == "preset_aplus_harvester" }
        val recordAction = RecordEventAction(tag = "A_PLUS_SETUP", includeHistoryScans = 10)
        val tagAction = TagEventAction(tag = "A_PLUS_SETUP", trackOutcomeMinutes = 30)

        val r1 = sampleRow(symbol = "SOLUSDT", livePrice = 98.5, updatedAtMs = 1_000_000L)
        val r2 = sampleRow(symbol = "SOLUSDT", livePrice = 100.0, updatedAtMs = 1_060_000L)

        val recorded = recorder.recordSnapshotEvent(
            rule = rule,
            action = recordAction,
            historySnapshots = listOf(r1, r2),
            matchedConditionsSummary = listOf("A+ Long Signal == true")
        )
        assertNotNull(recorded)
        assertEquals(2, recorded?.historyPoints?.size)
        assertEquals(98.5, recorded?.historyPoints?.first()?.livePrice ?: 0.0, 1e-9)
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

        // CSV export contains header, trigger features, entryPrice, resolvedPrice, forwardReturnPct, flowRegime, expectedSide, directionalReturnPct
        val csv = reloaded.exportOutcomesCsv()
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("id,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes,targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct,struct,"))
        assertTrue(lines[0].endsWith(",confirmedStage,oiRegime,flowRegime,expectedSide,directionalReturnPct"))
        assertTrue(lines[1].contains("SOLUSDT"))
        assertTrue(lines[1].contains(",100,105,5.0000,"))
        assertTrue(lines[1].contains(",84,76,78,24,86,"))
        assertTrue(lines[1].endsWith(",EXPANSIVE BUYING,LONG,5.0000"))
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

        // 2) Tag-inferred SHORT (*FADE*) without PaperBotAction & neutral tag (null expectedSide)
        val fadeRule = RuleStore.defaultPresets().first { it.id == "preset_exhaustion_fade" }
        val neutralRule = RuleStore.defaultPresets().first { it.id == "preset_oi_squeeze_flip" }
        val btcRow = sampleRow(symbol = "BTCUSDT", livePrice = 200.0, updatedAtMs = 2_000_000L)
        val xrpRow = sampleRow(symbol = "XRPUSDT", livePrice = 100.0, updatedAtMs = 2_000_000L)

        val fadeOutcome = recorder.registerOutcomeTag(fadeRule, TagEventAction("EXHAUSTION_FADE", 10), btcRow)
        val neutralOutcome = recorder.registerOutcomeTag(neutralRule, TagEventAction("OI_SQUEEZE_FLIP", 10), xrpRow)
        assertEquals("SHORT", fadeOutcome?.expectedSide)
        assertNull(neutralOutcome?.expectedSide)

        assertEquals(1, recorder.onLivePriceTick("BTCUSDT", 190.0, nowMs = 2_000_000L + 10 * 60_000L))
        assertEquals(1, recorder.onLivePriceTick("XRPUSDT", 104.0, nowMs = 2_000_000L + 10 * 60_000L))

        val resolvedFade = recorder.trackedOutcomes.value.first { it.symbol == "BTCUSDT" }
        assertEquals(-5.0, resolvedFade.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(5.0, resolvedFade.effectiveReturnPct ?: 0.0, 1e-6)

        val resolvedNeutral = recorder.trackedOutcomes.value.first { it.symbol == "XRPUSDT" }
        assertEquals(4.0, resolvedNeutral.forwardReturnPct ?: 0.0, 1e-6)
        assertEquals(4.0, resolvedNeutral.effectiveReturnPct ?: 0.0, 1e-6)

        val csvLines = recorder.exportOutcomesCsv().trim().lines()
        assertEquals(4, csvLines.size)
        val ethCsvLine = csvLines.first { it.contains("ETHUSDT") }
        assertTrue(ethCsvLine.contains(",100,105.69,5.6900,"))
        assertTrue(ethCsvLine.endsWith(",ASK ABSORPTION,SHORT,-5.6900"))

        val xrpCsvLine = csvLines.first { it.contains("XRPUSDT") }
        assertTrue(xrpCsvLine.endsWith(",EXPANSIVE BUYING,,4.0000"))

        // 3) Legacy JSON archive without expectedSide or flowRegime deserializes cleanly
        val legacyJson = """
            {
              "recordedEvents": [],
              "trackedOutcomes": [
                {
                  "id": "legacy_1",
                  "ruleId": "preset_aplus_harvester",
                  "ruleName": "A+ Setup Outcome Harvester",
                  "tag": "A_PLUS_SETUP",
                  "symbol": "DOGEUSDT",
                  "timeframe": "5m",
                  "triggeredAtMs": 1000000,
                  "entryPrice": 0.2,
                  "trackOutcomeMinutes": 30,
                  "targetAtMs": 2800000,
                  "triggerFeatures": {
                    "timestampMs": 1000000,
                    "livePrice": 0.2,
                    "struct": 82,
                    "tact": 74,
                    "inv": 75,
                    "crowd": 25,
                    "trade": 80,
                    "oiDeltaPct": 1.1,
                    "oi20bPct": 2.2,
                    "effortRatio": 1.4,
                    "volScale": 1.0,
                    "change24hPct": 8.0,
                    "confirmedStage": "EARLY BULL",
                    "oiRegime": "NEW LONGS",
                    "flowRegime": "THIN-ASK DRIFT"
                  },
                  "resolvedPrice": 0.21,
                  "forwardReturnPct": 5.0,
                  "resolvedAtMs": 2800000,
                  "isResolved": true
                }
              ]
            }
        """.trimIndent()
        val legacyFile = File(tempFolder.root, "legacy_events.json")
        legacyFile.writeText(legacyJson, Charsets.UTF_8)
        val legacyRecorder = RuleEventRecorder(legacyFile)
        val legacyOutcome: TrackedOutcomeEvent = legacyRecorder.trackedOutcomes.value.single()
        assertNull(legacyOutcome.expectedSide)
        assertEquals("", legacyOutcome.flowRegime)
        assertEquals(5.0, legacyOutcome.effectiveReturnPct ?: 0.0, 1e-6)
        assertTrue(legacyRecorder.exportOutcomesCsv().trim().lines()[1].endsWith(",THIN-ASK DRIFT,,5.0000"))
    }
}
