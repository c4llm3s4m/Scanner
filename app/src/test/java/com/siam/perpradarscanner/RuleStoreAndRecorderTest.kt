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

        // Delete & resetDefaults
        reloaded.deleteRule("custom_1")
        assertEquals(4, reloaded.rules.value.size)
        reloaded.resetDefaults()
        assertFalse(reloaded.rules.value.first { it.id == "preset_oi_squeeze_flip" }.enabled)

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

        // CSV export contains header, trigger features, entryPrice, resolvedPrice, forwardReturnPct
        val csv = reloaded.exportOutcomesCsv()
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("id,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes,targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct,struct,"))
        assertTrue(lines[1].contains("SOLUSDT"))
        assertTrue(lines[1].contains(",100,105,5.0000,"))
        assertTrue(lines[1].contains(",84,76,78,24,86,"))
    }
}
