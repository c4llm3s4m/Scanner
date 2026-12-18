package com.siam.perpradarscanner

import android.content.Context
import android.os.Build
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import com.siam.perpradarscanner.data.rule.LedgerAppendResult
import com.siam.perpradarscanner.data.rule.MigrationSimulatedCrashException
import com.siam.perpradarscanner.data.rule.MigrationTestingHooks
import com.siam.perpradarscanner.data.rule.OpenPositionReviewStatus
import com.siam.perpradarscanner.data.rule.PaperBotAccountingLedger
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotLedgerEventType
import com.siam.perpradarscanner.data.rule.PaperBotLegacyBackupStore
import com.siam.perpradarscanner.data.rule.PaperBotLegacyIntegrityVerifier
import com.siam.perpradarscanner.data.rule.PaperBotMigrationCoordinator
import com.siam.perpradarscanner.data.rule.PaperBotMigrationManifestStore
import com.siam.perpradarscanner.data.rule.PaperBotMigrationState
import com.siam.perpradarscanner.data.rule.PaperBotPersistenceStatus
import com.siam.perpradarscanner.data.rule.RestoreTargetPolicy
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.telemetry.TelemetryProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PaperBotLegacyMigrationInstrumentedTest {

    private lateinit var appContext: Context
    private lateinit var testRoot: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        // Strictly isolated test sandbox; never touches real filesDir/paper_bot_positions.json.
        testRoot = File(appContext.cacheDir, "paperbot_4a3a1_test_${UUID.randomUUID()}")
        testRoot.mkdirs()
    }

    @After
    fun tearDown() {
        testRoot.deleteRecursively()
    }

    private fun sampleRow(symbol: String, price: Double, updatedAtMs: Long): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = "5m",
        livePrice = price,
        activeCandleOpen = price * 0.99,
        priceChange24hPct = 18.0,
        quoteVolume24h = 500_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(capitalRatio = 1.2),
        card6 = Card6OiFlowRegimeState(
            activeRegime = "LONG EXIT",
            oiDeltaPercent = -0.8,
            oiDelta20Pct = -1.5,
            oiRegime20 = "LONG EXIT"
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE SELLING",
            deltaPct = -8.0,
            debugState = WyckoffDebugState(effortRatio = 1.3)
        ),
        card8 = Card8FlowConsensusState(
            structuralDirectionScore = 40,
            tacticalDirectionScore = 36,
            inventoryScore = 42,
            crowdingRiskScore = 58,
            tradeabilityScore = 62,
            tradeabilityTier = "GOOD",
            campaignStage = "DISTRIBUTION"
        ),
        valtState = ValtVolatilityState(
            volScaleFactor = 1.0,
            rawIntensityYardstick = 1.5,
            latestRawMovePct = 1.0,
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
        updatedAtMs = updatedAtMs
    )

    private fun createSyntheticEngineAccount(sourceFile: File): ByteArray {
        val engine = PaperBotEngine(sourceFile)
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
        val action = rule.actions.single() as PaperBotAction
        assertNotNull(engine.openPosition(rule, action, sampleRow("ETHUSDT", 2000.0, 1_700_000_000_000L)))
        assertEquals(1, engine.onLivePriceTick("ETHUSDT", 1940.0, nowMs = 1_700_000_060_000L))
        assertNotNull(engine.openPosition(rule, action, sampleRow("BTCUSDT", 50000.0, 1_700_000_120_000L)))
        return sourceFile.readBytes()
    }

    @Test
    fun t19_realFilesystemBackup_preservesExactBytesAndMetadata() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        val expectedBytes = createSyntheticEngineAccount(sourceFile)

        val backupStore = PaperBotLegacyBackupStore(File(testRoot, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, result.state)
        val backupRecord = result.backupRecord!!
        val backupFile = File(backupStore.backupRootDir, backupRecord.backupRelativePath)
        assertTrue(backupFile.exists())
        assertTrue(expectedBytes.contentEquals(backupFile.readBytes()))
        assertEquals(
            PaperBotLegacyIntegrityVerifier.sha256Hex(expectedBytes),
            backupRecord.backupSha256
        )
    }

    @Test
    fun t20_atomicAndStagedBackupFallback_producesVerifiedImmutableBackup() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        val expectedBytes = createSyntheticEngineAccount(sourceFile)

        val backupStore = PaperBotLegacyBackupStore(File(testRoot, "archive_fallback")).apply {
            forceNonAtomicFallbackForTesting = true
        }
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, result.state)
        val backupRecord = result.backupRecord!!
        val backupFile = File(backupStore.backupRootDir, backupRecord.backupRelativePath)
        assertTrue(backupFile.exists())
        assertTrue(expectedBytes.contentEquals(backupFile.readBytes()))
        assertFalse(backupStore.stagingFileFor(backupRecord.sourceSha256).exists())
    }

    @Test
    fun t21_crashAfterBackupStaging_recoversCleanlyOnRestart() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        val expectedBytes = createSyntheticEngineAccount(sourceFile)
        val archiveDir = File(testRoot, "archive_t21")

        val coordinator1 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        try {
            coordinator1.prepareLegacyPreservation(
                sourceFile = sourceFile,
                snapshotTimestampMs = 1_700_005_000_000L,
                testHooks = object : MigrationTestingHooks {
                    override fun onBackupStaged(stagingFile: File, sourceSha256: String) {
                        throw MigrationSimulatedCrashException(PaperBotMigrationState.BACKUP_STAGED)
                    }
                }
            )
            fail("Expected simulated crash after staging")
        } catch (expected: MigrationSimulatedCrashException) {
            assertEquals(PaperBotMigrationState.BACKUP_STAGED, expected.stage)
        }

        // Fresh coordinator after simulated restart
        val coordinator2 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val inspection = coordinator2.inspectPersistedRecoveryState()
        assertEquals(PaperBotMigrationState.BACKUP_STAGED, inspection.recoveredState)
        assertTrue(inspection.canResume)
        assertNull(inspection.checkpoint)

        val resumed = coordinator2.recoverOrResume(sourceFile, snapshotTimestampMs = 1_700_005_010_000L)
        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, resumed.state)
        assertNotNull(resumed.checkpoint)
        assertNotNull(resumed.manifest)
        val backupFile = File(archiveDir, resumed.backupRecord!!.backupRelativePath)
        assertTrue(expectedBytes.contentEquals(backupFile.readBytes()))
    }

    @Test
    fun t22_crashAfterVerification_resumesWithoutOverwritingBackup() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        val expectedBytes = createSyntheticEngineAccount(sourceFile)
        val archiveDir = File(testRoot, "archive_t22")
        val verifiedBackupFileRef = AtomicReference<File?>()

        val coordinator1 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        try {
            coordinator1.prepareLegacyPreservation(
                sourceFile = sourceFile,
                snapshotTimestampMs = 1_700_005_000_000L,
                testHooks = object : MigrationTestingHooks {
                    override fun onBackupVerified(backupFile: File, sourceSha256: String) {
                        verifiedBackupFileRef.set(backupFile)
                        throw MigrationSimulatedCrashException(PaperBotMigrationState.BACKUP_VERIFIED)
                    }
                }
            )
            fail("Expected simulated crash after verification")
        } catch (expected: MigrationSimulatedCrashException) {
            assertEquals(PaperBotMigrationState.BACKUP_VERIFIED, expected.stage)
        }

        val verifiedFile = verifiedBackupFileRef.get()!!
        val originalMtime = verifiedFile.lastModified()

        val coordinator2 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val inspection = coordinator2.inspectPersistedRecoveryState()
        assertEquals(PaperBotMigrationState.BACKUP_VERIFIED, inspection.recoveredState)
        assertNull(inspection.checkpoint)

        val resumed = coordinator2.recoverOrResume(sourceFile, snapshotTimestampMs = 1_700_005_020_000L)
        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, resumed.state)
        assertNotNull(resumed.checkpoint)
        assertNotNull(resumed.manifest)
        assertEquals(originalMtime, verifiedFile.lastModified())
        assertTrue(expectedBytes.contentEquals(verifiedFile.readBytes()))
    }

    @Test
    fun t23_t24_crashDuringCheckpointCreation_andRestartSafeRecovery() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        createSyntheticEngineAccount(sourceFile)
        val archiveDir = File(testRoot, "archive_t23")

        val coordinator1 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        try {
            coordinator1.prepareLegacyPreservation(
                sourceFile = sourceFile,
                snapshotTimestampMs = 1_700_005_000_000L,
                testHooks = object : MigrationTestingHooks {
                    override fun onCheckpointWritten(checkpointFile: File, sourceSha256: String) {
                        throw MigrationSimulatedCrashException(PaperBotMigrationState.CHECKPOINT_CREATED)
                    }
                }
            )
            fail("Expected simulated crash during checkpoint creation")
        } catch (expected: MigrationSimulatedCrashException) {
            assertEquals(PaperBotMigrationState.CHECKPOINT_CREATED, expected.stage)
        }

        val coordinator2 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val inspection = coordinator2.inspectPersistedRecoveryState()
        assertEquals(PaperBotMigrationState.CHECKPOINT_CREATED, inspection.recoveredState)
        assertNotNull(inspection.backupRecord)
        assertNotNull(inspection.checkpoint)
        assertNull(inspection.manifest)

        val resumed = coordinator2.recoverOrResume(sourceFile, snapshotTimestampMs = 1_700_005_030_000L)
        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, resumed.state)
        assertNotNull(resumed.manifest)

        // Fresh coordinator after full completion reads persisted state cleanly (T24)
        val coordinator3 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val finalReport = coordinator3.inspectPersistedRecoveryState()
        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, finalReport.recoveredState)
        assertEquals(1, finalReport.verifiedBackupCount)
        assertEquals(1, finalReport.verifiedManifestCount)
        assertEquals(OpenPositionReviewStatus.VERIFIED_OPEN_EVIDENCE, finalReport.checkpoint!!.openPositionReviewStatus)
    }

    @Test
    fun t25_t26_t28_verifiedRestoreIntoTestLocation_leavesActiveAccountUnchangedAndNeverResets() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        val activeBytesBefore = createSyntheticEngineAccount(sourceFile)
        val archiveDir = File(testRoot, "archive_t25")

        val coordinator = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val prep = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        // T26 & T28: active file untouched and PaperBotEngine reload retains exact state
        assertTrue(activeBytesBefore.contentEquals(sourceFile.readBytes()))
        val reloaded = PaperBotEngine(sourceFile)
        assertEquals(1, reloaded.openPositions.value.size)
        assertEquals(1, reloaded.closedPositions.value.size)

        // T25: restore into isolated test location succeeds with byte equivalence
        val isolatedTarget = File(testRoot, "restore_probe/${PaperBotEngine.FILE_NAME}")
        val restoreOk = coordinator.restoreVerifiedBackup(
            backupRecord = prep.backupRecord!!,
            destinationFile = isolatedTarget,
            targetPolicy = RestoreTargetPolicy.ISOLATED_DESTINATION_ONLY,
            activeSourceFile = sourceFile
        )
        assertTrue(restoreOk.success)
        assertTrue(activeBytesBefore.contentEquals(isolatedTarget.readBytes()))

        // Overwriting active file rejected without quiescence; permitted only when quiescence confirmed
        val blocked = coordinator.restoreVerifiedBackup(
            backupRecord = prep.backupRecord!!,
            destinationFile = sourceFile,
            targetPolicy = RestoreTargetPolicy.ACTIVE_ACCOUNT_WITH_QUIESCENCE,
            activeSourceFile = sourceFile,
            isAccountQuiescent = { false }
        )
        assertFalse(blocked.success)

        val quiescentOk = coordinator.restoreVerifiedBackup(
            backupRecord = prep.backupRecord!!,
            destinationFile = sourceFile,
            targetPolicy = RestoreTargetPolicy.ACTIVE_ACCOUNT_WITH_QUIESCENCE,
            activeSourceFile = sourceFile,
            isAccountQuiescent = { true }
        )
        assertTrue(quiescentOk.success)
    }

    @Test
    fun t27_concurrentSourceWriteHandling_neverCapturesTornOrCorruptedBackup() {
        val sourceFile = File(testRoot, "concurrent/${PaperBotEngine.FILE_NAME}")
        createSyntheticEngineAccount(sourceFile)
        val archiveDir = File(testRoot, "archive_t27")

        val engine = PaperBotEngine(sourceFile)
        val keepWriting = AtomicBoolean(true)
        val writerError = AtomicReference<Throwable?>(null)
        val executor = Executors.newSingleThreadExecutor()
        val writerStarted = CountDownLatch(1)

        val future = executor.submit {
            try {
                writerStarted.countDown()
                var price = 49990.0
                var now = 1_700_000_200_000L
                var cycles = 0
                while (keepWriting.get() && cycles < 40) {
                    price -= 1.0
                    now += 10_000L
                    // Force disk persistence on every iteration via funding tick
                    engine.onLivePriceTick(
                        symbol = "BTCUSDT",
                        livePrice = price,
                        nowMs = now,
                        lastFundingRate = 0.0001,
                        nextFundingTimeMs = now - 1000L
                    )
                    cycles++
                }
            } catch (t: Throwable) {
                writerError.set(t)
            }
        }

        assertTrue(writerStarted.await(3, TimeUnit.SECONDS))
        val coordinator = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        keepWriting.set(false)
        future.get(10, TimeUnit.SECONDS)
        executor.shutdownNow()
        assertNull(writerError.get())

        // Must never produce a torn/corrupted backup or unverified checkpoint:
        // either captures a completely valid single generation OR fails cleanly as FAILED_RECOVERABLE.
        if (result.backupRecord != null) {
            val backupFile = File(archiveDir, result.backupRecord!!.backupRelativePath)
            val verify = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
                backupFile = backupFile,
                expectedSourceSha256 = result.backupRecord!!.sourceSha256,
                expectedByteLength = result.backupRecord!!.sourceByteLength
            )
            assertTrue("Captured backup must verify cleanly as a whole generation", verify.isValid)
        } else {
            assertEquals(PaperBotMigrationState.FAILED_RECOVERABLE, result.state)
            assertNull(result.checkpoint)
        }
    }

    @Test
    fun t29_noDuplicateCheckpointsAcrossRestarts() {
        val sourceFile = File(testRoot, "active/${PaperBotEngine.FILE_NAME}")
        createSyntheticEngineAccount(sourceFile)
        val archiveDir = File(testRoot, "archive_t29")

        val coord1 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val first = coord1.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)
        assertFalse(first.alreadyPrepared)

        val coord2 = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(archiveDir))
        val second = coord2.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_009_000_000L)
        assertTrue(second.alreadyPrepared)
        assertEquals(first.checkpoint!!.checkpointId, second.checkpoint!!.checkpointId)

        val manifestStore = PaperBotMigrationManifestStore(PaperBotLegacyBackupStore(archiveDir))
        assertEquals(1, manifestStore.readAllManifests().size)
    }

    @Test
    fun t30_existingProviderBehaviorUnchanged() {
        val resolver = appContext.contentResolver
        assertEquals(
            TelemetryProvider.MIME_TYPE_CSV,
            resolver.getType(TelemetryProvider.BOT_TRADES_URI_STRING.toUri())
        )
        assertEquals(
            TelemetryProvider.MIME_TYPE_CSV,
            resolver.getType(TelemetryProvider.OUTCOMES_URI_STRING.toUri())
        )
        assertEquals(
            TelemetryProvider.MIME_TYPE_JSON,
            resolver.getType(TelemetryProvider.RULES_URI_STRING.toUri())
        )

        // Verify read-only CSV payload generation on isolated test file
        val isolatedFile = File(testRoot, "provider_check/${PaperBotEngine.FILE_NAME}")
        val engine = PaperBotEngine(isolatedFile)
        val rule = TelemetryRule(
            id = "preset_dist_fade",
            name = "Distribution Fade Sniper",
            enabled = true,
            conditions = ConditionGroup(
                all = listOf(
                    EnumCondition(field = EnumField.CONFIRMED_STAGE, op = EnumOp.EQ, value = "DISTRIBUTION")
                )
            ),
            actions = listOf(PaperBotAction(side = "SHORT", maxLeverage = 3, stopLossPct = 2.0, takeProfitPct = 3.0))
        )
        assertNotNull(
            engine.openPosition(
                rule,
                rule.actions.single() as PaperBotAction,
                sampleRow("ETHUSDT", 2000.0, 1_700_000_000_000L)
            )
        )
        assertEquals(1, engine.onLivePriceTick("ETHUSDT", 1940.0, nowMs = 1_700_000_060_000L))

        val csv = String(PaperBotEngine.readClosedPositionsCsvPayload(isolatedFile), Charsets.UTF_8)
        val lines = csv.trimEnd().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains(",openedAtMs,closedAtMs,entryCount,feesPaidUsd,fundingPaidUsd,netRealizedPnlPct,"))
        assertTrue(lines[0].endsWith(",paperBotConfigVersion,exportSchemaVersion"))
        assertTrue(lines[1].contains(",TAKE_PROFIT,"))
        assertTrue(lines[1].endsWith(",paperbot_cfg_v2,paperbot_trades_v2"))
    }

    @Test
    fun t31_paperBotAccountingV2_realFilesystemPersistenceWalRecoveryAnd37ColumnExport() {
        val isolatedFile = File(testRoot, "v2_accounting/${PaperBotEngine.FILE_NAME}")
        val engine1 = PaperBotEngine(isolatedFile)
        val rule = TelemetryRule(
            id = "v2_inst_rule",
            name = "V2 Instrumented Rule",
            enabled = true,
            conditions = ConditionGroup(
                all = listOf(EnumCondition(field = EnumField.CONFIRMED_STAGE, op = EnumOp.EQ, value = "DISTRIBUTION"))
            ),
            actions = listOf(
                PaperBotAction(
                    side = "SHORT",
                    maxLeverage = 4,
                    stopLossPct = 2.0,
                    takeProfitPct = 5.0,
                    positionRiskPct = 1.0,
                    maxDcaEntries = 1
                )
            )
        )
        val action = rule.actions.single() as PaperBotAction
        // Margin $250, notional $1000, entry fee $0.50
        val pos = engine1.openPosition(
            rule = rule,
            action = action,
            currentRow = sampleRow("ETHUSDT", 100.0, 1_700_010_000_000L),
            triggerObservationId = "out_inst_1"
        )
        assertNotNull(pos)

        // Simulate crash mid-settlement after ledger commit, before archive update
        engine1.settlementCrashHookForTesting = { phase ->
            if (phase == PaperBotEngine.SettlementCrashPhase.AFTER_LEDGER_BEFORE_ARCHIVE) {
                throw IllegalStateException("Simulated Android process death")
            }
        }
        try {
            engine1.onLivePriceTick("ETHUSDT", 95.0, nowMs = 1_700_010_060_000L)
            fail("Expected simulated crash")
        } catch (_: IllegalStateException) {
            // Expected
        }

        // Restart from disk recovers cleanly: +5% * 4x = +20% (+$50 gross - $0.975 fees (entry $0.50 + exit $0.475) = +$49.025 net -> $1,049.025)
        val recovered = PaperBotEngine(isolatedFile)
        assertTrue(recovered.openPositions.value.isEmpty())
        assertEquals(1, recovered.closedPositions.value.size)
        assertEquals(1049.025, recovered.virtualEquityUsd.value, 1e-6)
        val report = recovered.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-6)

        val csv = String(TelemetryProvider.readClosedPositionsCsvPayload(isolatedFile), Charsets.UTF_8)
        val lines = csv.trimEnd().lines()
        assertEquals(2, lines.size)
        assertEquals(37, lines[0].split(",").size)
        assertTrue(lines[1].contains("out_inst_1"))
        assertTrue(lines[1].contains(",paperbot_net_v2,"))
        assertTrue(lines[1].endsWith(",paperbot_cfg_v2,paperbot_trades_v2"))
    }

    @Test
    fun t32_realFilesystemPersistenceFailureAndPartialLedgerRollback_recoversCleanlyOnEmulator() {
        // Confirm test execution never runs on protected physical tablet 23043RP34G
        assertNotEquals("23043RP34G", Build.MODEL)

        // 1. Archive write failure preserves WAL, blocks mutations, and recovers cleanly on restart
        val walDir = File(testRoot, "phase4a3b_wal").apply { mkdirs() }
        val walFile = File(walDir, PaperBotEngine.FILE_NAME)
        val engine = PaperBotEngine(walFile)
        val rule = TelemetryRule(
            id = "v2_inst_fail_rule",
            name = "V2 Fail Test Rule",
            enabled = true,
            conditions = ConditionGroup(
                all = listOf(EnumCondition(field = EnumField.CONFIRMED_STAGE, op = EnumOp.EQ, value = "DISTRIBUTION"))
            ),
            actions = listOf(
                PaperBotAction(side = "SHORT", maxLeverage = 4, stopLossPct = 2.0, takeProfitPct = 5.0, positionRiskPct = 1.0, maxDcaEntries = 1)
            )
        )
        val action = rule.actions.single() as PaperBotAction
        assertNotNull(engine.openPosition(rule, action, sampleRow("ETHUSDT", 100.0, 1_700_020_000_000L)))

        engine.archiveWriteFailureHookForTesting = {
            throw java.io.IOException("Simulated Android filesystem ENOSPC")
        }
        assertEquals(0, engine.onLivePriceTick("ETHUSDT", 95.0, nowMs = 1_700_020_060_000L))
        assertEquals(PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN, engine.persistenceStatus.value)
        assertTrue(File(walDir, "paper_bot_positions_pending_settlement.json").exists())
        assertEquals(750.0, engine.virtualEquityUsd.value, 1e-6)
        assertEquals(1, engine.openPositions.value.size)

        engine.archiveWriteFailureHookForTesting = null
        assertFalse(engine.resetPaperAccount(nowMs = 1_700_020_100_000L))

        val recovered = PaperBotEngine(walFile)
        assertEquals(PaperBotPersistenceStatus.HEALTHY, recovered.persistenceStatus.value)
        assertEquals(1049.025, recovered.virtualEquityUsd.value, 1e-6)
        assertTrue(recovered.openPositions.value.isEmpty())
        assertEquals(1, recovered.closedPositions.value.size)
        assertFalse(File(walDir, "paper_bot_positions_pending_settlement.json").exists())
        val report = recovered.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-6)

        // 2. Partial ledger write failure on real Android filesystem rolls back partial bytes & preserves chain
        val ledgerDir = File(testRoot, "phase4a3b_ledger").apply { mkdirs() }
        val ledger = PaperBotAccountingLedger(File(ledgerDir, PaperBotEngine.FILE_NAME))
        assertTrue(
            ledger.appendEvents(
                listOf(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "inst_evt_1",
                        epochId = "ep_inst",
                        eventType = PaperBotLedgerEventType.ACCOUNT_OPENED,
                        timestampMs = 1_700_020_000_000L,
                        amountUsd = 1000.0,
                        equityDeltaUsd = 1000.0,
                        sourceEventRef = "inst:open"
                    )
                )
            ) is LedgerAppendResult.Success
        )
        val beforeLen = ledger.ledgerFile.length()
        val beforeHash = ledger.readLastHash()
        ledger.writeFailureHookForTesting = { phase, _ ->
            if (phase == PaperBotAccountingLedger.LedgerWriteFailurePhase.MID_CHUNK_PARTIAL_WRITE) {
                throw java.io.IOException("Simulated partial write on Android cache")
            }
        }
        val candDraft = PaperBotAccountingLedger.DraftLedgerEvent(
            eventId = "inst_evt_2",
            epochId = "ep_inst",
            eventType = PaperBotLedgerEventType.MARGIN_RESERVED,
            positionId = "pos_inst",
            symbol = "ETHUSDT",
            timestampMs = 1_700_020_010_000L,
            amountUsd = 200.0,
            equityDeltaUsd = -200.0,
            sourceEventRef = "inst:reserve"
        )
        assertTrue(ledger.appendEvents(listOf(candDraft)) is LedgerAppendResult.Failure)
        assertEquals(beforeLen, ledger.ledgerFile.length())
        assertEquals(beforeHash, ledger.readLastHash())
        assertFalse(ledger.hasEventId("inst_evt_2"))

        ledger.writeFailureHookForTesting = null
        assertTrue(ledger.appendEvents(listOf(candDraft)) is LedgerAppendResult.Success)
        assertTrue(ledger.verifyChainIntegrity())

        // 3. Corrupt main archive triggers fail-closed LOAD_FAILED_UNCERTAIN without overwriting bytes
        val corruptFile = File(testRoot, "phase4a3b_corrupt/${PaperBotEngine.FILE_NAME}").apply {
            parentFile?.mkdirs()
        }
        val corruptBytes = "{ broken json".toByteArray(Charsets.UTF_8)
        corruptFile.writeBytes(corruptBytes)
        val corruptEngine = PaperBotEngine(corruptFile)
        assertEquals(PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN, corruptEngine.persistenceStatus.value)
        assertFalse(corruptEngine.resetPaperAccount())
        assertTrue(corruptBytes.contentEquals(corruptFile.readBytes()))
    }
}
