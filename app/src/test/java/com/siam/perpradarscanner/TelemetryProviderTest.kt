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
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumField
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.RuleStore
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.telemetry.TelemetryProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class TelemetryProviderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun uriRouting_returnsExpectedMimeTypesAndRejectsUnknownUris() {
        assertEquals(
            "application/json",
            TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry/rules")
        )
        assertEquals(
            "text/csv",
            TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry/outcomes")
        )
        assertEquals(
            "text/csv",
            TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry/bot_trades")
        )
        assertEquals(
            "text/csv",
            TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry/trajectories")
        )

        assertEquals(
            TelemetryProvider.TelemetryRoute.RULES,
            TelemetryProvider.resolveRoute(TelemetryProvider.RULES_URI_STRING)
        )
        assertEquals(
            TelemetryProvider.TelemetryRoute.OUTCOMES,
            TelemetryProvider.resolveRoute(TelemetryProvider.OUTCOMES_URI_STRING)
        )
        assertEquals(
            TelemetryProvider.TelemetryRoute.BOT_TRADES,
            TelemetryProvider.resolveRoute(TelemetryProvider.BOT_TRADES_URI_STRING)
        )
        assertEquals(
            TelemetryProvider.TelemetryRoute.TRAJECTORIES,
            TelemetryProvider.resolveRoute(TelemetryProvider.TRAJECTORIES_URI_STRING)
        )

        assertNull(TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry/unknown"))
        assertNull(TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry/"))
        assertNull(TelemetryProvider.getTypeForUriString("content://com.siam.perpradarscanner.telemetry"))
        assertNull(TelemetryProvider.getTypeForUriString("content://com.other.app.telemetry/rules"))
        assertNull(TelemetryProvider.getTypeForUriString("file://com.siam.perpradarscanner.telemetry/rules"))
    }

    @Test
    fun validateReadMode_acceptsOnlyReadMode() {
        TelemetryProvider.validateReadMode("r")

        assertThrows(SecurityException::class.java) { TelemetryProvider.validateReadMode("w") }
        assertThrows(SecurityException::class.java) { TelemetryProvider.validateReadMode("rw") }
        assertThrows(SecurityException::class.java) { TelemetryProvider.validateReadMode("rwt") }
        assertThrows(SecurityException::class.java) { TelemetryProvider.validateReadMode("") }
    }

    @Test
    fun readRulesJsonPayload_serializesDefaultAndPersistedRulesWithDiscriminator() {
        val rulesFile = File(tempFolder.root, RuleStore.FILE_NAME)
        val store = RuleStore(rulesFile)
        val customRule = TelemetryRule(
            id = "compiled_dist_fade_test",
            name = "Compiled Distribution Fade Sniper",
            enabled = true,
            timeframeFilter = "5m",
            cooldownScans = 4,
            conditions = ConditionGroup(
                all = listOf(
                    EnumCondition(
                        field = EnumField.CONFIRMED_STAGE,
                        op = EnumOp.EQ,
                        value = "DISTRIBUTION"
                    ),
                    NumericCondition(
                        field = NumericField.TRADE,
                        op = NumericOp.GTE,
                        value = 25.0
                    )
                )
            ),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 3,
                    stopLossPct = 2.0,
                    takeProfitPct = 3.0,
                    positionRiskPct = 1.0
                ),
                TagEventAction(
                    tag = "DIST_FADE_COMPILED",
                    trackOutcomeMinutes = 30
                )
            )
        )
        store.upsertRule(customRule)

        val payloadBytes = TelemetryProvider.readRulesJsonPayload(rulesFile)
        val out = ByteArrayOutputStream()
        TelemetryProvider.writePayloadToOutputStream(payloadBytes, out)
        val jsonText = out.toString(Charsets.UTF_8.name())

        assertTrue(jsonText.contains("\"type\":\"paper_bot\""))
        assertTrue(jsonText.contains("\"type\":\"tag_event\""))
        assertTrue(jsonText.contains("\"compiled_dist_fade_test\""))

        val decoded = RuleJson.decodeRules(jsonText)
        assertTrue(decoded.any { it.id == "preset_exhaustion_fade" })
        val decodedCustom = decoded.firstOrNull { it.id == "compiled_dist_fade_test" }
        assertNotNull(decodedCustom)
        assertEquals("Compiled Distribution Fade Sniper", decodedCustom!!.name)
        assertEquals("5m", decodedCustom.timeframeFilter)
    }

    @Test
    fun readOutcomesCsvPayload_streamsPersistedResolvedOutcomesCsv() {
        val eventsFile = File(tempFolder.root, RuleEventRecorder.FILE_NAME)
        val recorder = RuleEventRecorder(eventsFile)

        val rule = TelemetryRule(
            id = "preset_dist_fade",
            name = "Distribution Fade Sniper",
            enabled = true,
            conditions = ConditionGroup(
                all = listOf(
                    EnumCondition(
                        field = EnumField.CONFIRMED_STAGE,
                        op = EnumOp.EQ,
                        value = "DISTRIBUTION"
                    )
                )
            ),
            actions = listOf(
                PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 2.0, takeProfitPct = 3.0),
                TagEventAction(tag = "EXHAUSTION_FADE", trackOutcomeMinutes = 30)
            )
        )
        val entryTimeMs = 1_000_000L
        val row = ScannerRowState(
            symbol = "ETHUSDT",
            timeframe = "5m",
            livePrice = 2000.0,
            activeCandleOpen = 1980.0,
            priceChange24hPct = 21.0,
            quoteVolume24h = 800_000_000.0,
            isPinned = false,
            card3 = Card3SmpeState(capitalRatio = 1.3),
            card6 = Card6OiFlowRegimeState(
                activeRegime = "LONG EXIT",
                oiDeltaPercent = -0.8,
                oiDelta20Pct = -1.5,
                oiRegime20 = "LONG UNWIND"
            ),
            card7 = Card7OrderFlowRegimeState(
                activeRegime = "ABSORPTION",
                deltaPct = -8.5,
                debugState = WyckoffDebugState(effortRatio = 1.45)
            ),
            card8 = Card8FlowConsensusState(
                structuralDirectionScore = 30,
                tacticalDirectionScore = 25,
                inventoryScore = 35,
                crowdingRiskScore = 62,
                tradeabilityScore = 36,
                tradeabilityTier = "MODERATE",
                campaignStage = "DISTRIBUTION"
            ),
            valtState = ValtVolatilityState(
                volScaleFactor = 1.15,
                rawIntensityYardstick = 2.0,
                latestRawMovePct = 1.3,
                isDeadMarket = false
            ),
            confirmedStage = "DISTRIBUTION",
            confirmedBearSubStage = BearSubStage.NONE,
            pendingStage = null,
            pendingBearSubStage = null,
            pendingCount = 0,
            warningFlags = emptyList(),
            isChoppy = false,
            cleanBullChecklist = CleanGateChecklist(isClean = false),
            cleanBearChecklist = CleanGateChecklist(isClean = false),
            isAPlusLongSignal = false,
            isAPlusShortSignal = false,
            isNearEarlyBull = false,
            updatedAtMs = entryTimeMs
        )

        val tracked = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "EXHAUSTION_FADE", trackOutcomeMinutes = 30),
            currentRow = row
        )
        assertNotNull(tracked)

        val resolvedAtMs = entryTimeMs + 30 * 60_000L + 12_345L
        val resolved = recorder.onLivePriceTick(
            symbol = "ETHUSDT",
            livePrice = 1940.0,
            nowMs = resolvedAtMs
        )
        assertEquals(1, resolved)

        val csvBytes = TelemetryProvider.readOutcomesCsvPayload(eventsFile)
        val stream = ByteArrayOutputStream()
        TelemetryProvider.writePayloadToOutputStream(csvBytes, stream)
        val csvText = stream.toString(Charsets.UTF_8.name())

        val lines = csvText.trimEnd().lines()
        assertEquals(2, lines.size)
        val headers = lines[0].split(",")
        assertEquals(30, headers.size)
        assertTrue(lines[0].startsWith("id,ruleId,ruleName,tag,symbol,timeframe,"))
        assertTrue(lines[0].contains("isResolved,entryPrice,resolvedPrice,forwardReturnPct"))
        assertTrue(lines[0].endsWith(",expectedSide,directionalReturnPct,resolvedAtMs,exportSchemaVersion"))
        assertTrue(lines[1].contains("EXHAUSTION_FADE"))
        assertTrue(lines[1].contains("ETHUSDT"))
        assertTrue(lines[1].contains(",true,2000,1940,-3.0000,"))
        assertTrue(lines[1].endsWith(",DISTRIBUTION,LONG EXIT,ABSORPTION,SHORT,3.0000,$resolvedAtMs,scanner_outcomes_v2"))
    }

    @Test
    fun readClosedPositionsCsvPayload_streamsPersistedClosedBotTradesCsv() {
        val positionsFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val engine = PaperBotEngine(positionsFile)

        val rule = TelemetryRule(
            id = "preset_dist_fade",
            name = "Distribution Fade Sniper",
            enabled = true,
            conditions = ConditionGroup(
                all = listOf(
                    EnumCondition(
                        field = EnumField.CONFIRMED_STAGE,
                        op = EnumOp.EQ,
                        value = "DISTRIBUTION"
                    )
                )
            ),
            actions = listOf(
                PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 2.0, takeProfitPct = 3.0)
            )
        )
        val entryTimeMs = 1_000_000L
        val row = ScannerRowState(
            symbol = "ETHUSDT",
            timeframe = "5m",
            livePrice = 2000.0,
            activeCandleOpen = 1980.0,
            priceChange24hPct = 21.0,
            quoteVolume24h = 800_000_000.0,
            isPinned = false,
            card3 = Card3SmpeState(capitalRatio = 1.3),
            card6 = Card6OiFlowRegimeState(
                activeRegime = "LONG EXIT",
                oiDeltaPercent = -0.8,
                oiDelta20Pct = -1.5,
                oiRegime20 = "LONG UNWIND"
            ),
            card7 = Card7OrderFlowRegimeState(
                activeRegime = "ABSORPTION",
                deltaPct = -8.5,
                debugState = WyckoffDebugState(effortRatio = 1.45)
            ),
            card8 = Card8FlowConsensusState(
                structuralDirectionScore = 30,
                tacticalDirectionScore = 25,
                inventoryScore = 35,
                crowdingRiskScore = 62,
                tradeabilityScore = 36,
                tradeabilityTier = "MODERATE",
                campaignStage = "DISTRIBUTION"
            ),
            valtState = ValtVolatilityState(
                volScaleFactor = 1.15,
                rawIntensityYardstick = 2.0,
                latestRawMovePct = 1.3,
                isDeadMarket = false
            ),
            confirmedStage = "DISTRIBUTION",
            confirmedBearSubStage = BearSubStage.NONE,
            pendingStage = null,
            pendingBearSubStage = null,
            pendingCount = 0,
            warningFlags = emptyList(),
            isChoppy = false,
            cleanBullChecklist = CleanGateChecklist(isClean = false),
            cleanBearChecklist = CleanGateChecklist(isClean = false),
            isAPlusLongSignal = false,
            isAPlusShortSignal = false,
            isNearEarlyBull = false,
            updatedAtMs = entryTimeMs
        )

        val action = rule.actions.single() as PaperBotAction
        assertNotNull(engine.openPosition(rule, action, row))
        // Drawdown tick at 2020 (+1% adverse on SHORT -> -3% ROE at 3x)
        assertEquals(0, engine.onLivePriceTick("ETHUSDT", 2020.0, nowMs = entryTimeMs + 30_000L))
        // Take profit at 1940 (+3% favorable on SHORT -> +9% ROE at 3x)
        assertEquals(1, engine.onLivePriceTick("ETHUSDT", 1940.0, nowMs = entryTimeMs + 60_000L))

        val csvBytes = TelemetryProvider.readClosedPositionsCsvPayload(positionsFile)
        val stream = ByteArrayOutputStream()
        TelemetryProvider.writePayloadToOutputStream(csvBytes, stream)
        val csvText = stream.toString(Charsets.UTF_8.name())

        val lines = csvText.trimEnd().lines()
        assertEquals(2, lines.size)
        val headers = lines[0].split(",")
        assertEquals(37, headers.size)
        assertTrue(lines[0].startsWith("id,ruleId,ruleName,symbol,timeframe,side,leverage,marginUsd,entryPrice,exitPrice,"))
        assertTrue(lines[0].contains("maxAdverseExcursionPct,maxFavorableExcursionPct"))
        assertTrue(lines[0].contains(",openedAtMs,closedAtMs,entryCount,feesPaidUsd,fundingPaidUsd,netRealizedPnlPct,"))
        assertTrue(lines[0].endsWith(",paperBotConfigVersion,exportSchemaVersion"))
        assertTrue(lines[1].contains(",preset_dist_fade,Distribution Fade Sniper,ETHUSDT,5m,SHORT,3,"))
        assertTrue(lines[1].contains(",2000,1940,TAKE_PROFIT,9.0000,"))
        assertTrue(lines[1].contains(",-3.0000,9.0000,"))
        assertTrue(lines[1].contains(",1,0.3750,0.0000,8.7000,375.0000,10.8750,,paperbot_net_v2,"))
        assertTrue(lines[1].endsWith(",1000000,DISTRIBUTION,LONG EXIT,ABSORPTION,paperbot_cfg_v2,paperbot_trades_v2"))
    }

    @Test
    fun registerLiveInstances_reusesInMemoryStateAndFallsBackToDiskAfterUnregister() {
        val rulesFile = File(tempFolder.root, RuleStore.FILE_NAME)
        val eventsFile = File(tempFolder.root, RuleEventRecorder.FILE_NAME)
        val positionsFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)

        val ruleStore = RuleStore(rulesFile)
        val recorder = RuleEventRecorder(eventsFile)
        val paperBot = PaperBotEngine(positionsFile)

        val rule = TelemetryRule(
            id = "live_reuse_rule",
            name = "Live Reuse Rule",
            enabled = true,
            conditions = ConditionGroup(
                all = listOf(
                    EnumCondition(field = EnumField.CONFIRMED_STAGE, op = EnumOp.EQ, value = "DISTRIBUTION")
                )
            ),
            actions = listOf(
                PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 2.0, takeProfitPct = 3.0),
                TagEventAction(tag = "LIVE_REUSE_TAG", trackOutcomeMinutes = 15)
            )
        )
        ruleStore.upsertRule(rule)

        val entryMs = 5_000_000L
        val row = ScannerRowState(
            symbol = "BTCUSDT",
            timeframe = "5m",
            livePrice = 60_000.0,
            activeCandleOpen = 59_800.0,
            priceChange24hPct = 4.2,
            quoteVolume24h = 1_500_000_000.0,
            isPinned = false,
            card3 = Card3SmpeState(capitalRatio = 1.1),
            card6 = Card6OiFlowRegimeState(activeRegime = "LONG EXIT", oiDeltaPercent = -0.4),
            card7 = Card7OrderFlowRegimeState(activeRegime = "ABSORPTION", deltaPct = -5.0),
            card8 = Card8FlowConsensusState(
                structuralDirectionScore = 35,
                tacticalDirectionScore = 30,
                inventoryScore = 38,
                crowdingRiskScore = 60,
                tradeabilityScore = 45,
                tradeabilityTier = "MODERATE",
                campaignStage = "DISTRIBUTION"
            ),
            valtState = ValtVolatilityState(volScaleFactor = 1.1, isDeadMarket = false),
            confirmedStage = "DISTRIBUTION",
            confirmedBearSubStage = BearSubStage.NONE,
            pendingStage = null,
            pendingBearSubStage = null,
            pendingCount = 0,
            warningFlags = emptyList(),
            isChoppy = false,
            cleanBullChecklist = CleanGateChecklist(isClean = false),
            cleanBearChecklist = CleanGateChecklist(isClean = false),
            isAPlusLongSignal = false,
            isAPlusShortSignal = false,
            isNearEarlyBull = false,
            updatedAtMs = entryMs
        )

        // Register outcome without persisting immediately so disk is behind memory
        val outcome = recorder.registerOutcomeTag(
            rule = rule,
            action = TagEventAction(tag = "LIVE_REUSE_TAG", trackOutcomeMinutes = 15),
            currentRow = row,
            persistImmediately = false
        )
        assertNotNull(outcome)
        assertNotNull(paperBot.openPosition(rule, rule.actions[0] as PaperBotAction, row))
        assertEquals(1, paperBot.onLivePriceTick("BTCUSDT", 58_200.0, nowMs = entryMs + 60_000L))

        TelemetryProvider.registerLiveInstances(ruleStore, recorder, paperBot)
        try {
            // Live in-memory outcomes CSV includes the un-persisted outcome
            val liveOutcomesCsv = String(TelemetryProvider.readOutcomesCsvPayload(eventsFile), Charsets.UTF_8)
            assertTrue(liveOutcomesCsv.contains("LIVE_REUSE_TAG"))

            val liveTrajectoriesOut = ByteArrayOutputStream()
            val liveTrajStats = TelemetryProvider.writeTrajectoriesCsvToStream(eventsFile, liveTrajectoriesOut)
            val liveTrajCsv = liveTrajectoriesOut.toString(Charsets.UTF_8.name())
            assertEquals(1, liveTrajStats.outcomeCount)
            assertEquals(1, liveTrajStats.rowCount)
            assertTrue(liveTrajCsv.contains("LIVE_REUSE_TAG"))
            assertTrue(liveTrajCsv.contains(RuleEventRecorder.BULK_TRAJECTORY_CSV_SCHEMA_VERSION))

            val liveRulesJson = String(TelemetryProvider.readRulesJsonPayload(rulesFile), Charsets.UTF_8)
            assertTrue(liveRulesJson.contains("live_reuse_rule"))

            val liveBotCsv = String(TelemetryProvider.readClosedPositionsCsvPayload(positionsFile), Charsets.UTF_8)
            assertTrue(liveBotCsv.contains("BTCUSDT"))
            assertTrue(liveBotCsv.contains("TAKE_PROFIT"))

            // Isolated different file still uses disk path cleanly without colliding with registered live instances
            val otherEventsFile = File(tempFolder.root, "other_events.json")
            val otherCsv = String(TelemetryProvider.readOutcomesCsvPayload(otherEventsFile), Charsets.UTF_8)
            assertEquals(1, otherCsv.trimEnd().lines().size)
        } finally {
            TelemetryProvider.unregisterLiveInstances(ruleStore, recorder, paperBot)
        }

        // Persist events and verify fallback disk path produces identical outcomes & trajectories CSV
        recorder.onScanBatch(listOf(row), forcePersist = true)
        val diskOutcomesCsv = String(TelemetryProvider.readOutcomesCsvPayload(eventsFile), Charsets.UTF_8)
        assertEquals(recorder.exportOutcomesCsv(), diskOutcomesCsv)

        val diskTrajOut = ByteArrayOutputStream()
        TelemetryProvider.writeTrajectoriesCsvToStream(eventsFile, diskTrajOut)
        val memTrajOut = ByteArrayOutputStream()
        recorder.streamBulkTrajectoriesCsv(memTrajOut)
        assertEquals(memTrajOut.toString(Charsets.UTF_8.name()), diskTrajOut.toString(Charsets.UTF_8.name()))
    }
}
