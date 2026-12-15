package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.rule.HistoryCompleteness
import com.siam.perpradarscanner.data.rule.OpenPositionReviewStatus
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotLegacyBackupStore
import com.siam.perpradarscanner.data.rule.PaperBotLegacyContract
import com.siam.perpradarscanner.data.rule.PaperBotLegacyIntegrityVerifier
import com.siam.perpradarscanner.data.rule.PaperBotLegacyMethodologySpec
import com.siam.perpradarscanner.data.rule.PaperBotMigrationCoordinator
import com.siam.perpradarscanner.data.rule.PaperBotMigrationManifestStore
import com.siam.perpradarscanner.data.rule.PaperBotMigrationState
import com.siam.perpradarscanner.data.rule.RestoreTargetPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PaperBotLegacyPreservationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleLegacyJson(
        virtualEquityUsd: Double = 942.125,
        includeOpenPosition: Boolean = false,
        openEntryCount: Int = 1,
        openFundingPaidUsd: Double = 0.0,
        openFeesPaidUsd: Double = 0.225,
        openLastFundingSettledAtMs: Long = 1_700_000_000_000L,
        omitOpenFeeFields: Boolean = false,
        closedCount: Int = 2,
        includeClosedTimestamp: Boolean = true,
        customTrailingWhitespace: String = "\n  \n"
    ): String {
        val openBlock = if (includeOpenPosition) {
            val feeFields = if (omitOpenFeeFields) {
                ""
            } else {
                """
                ,"takerFeeRatePct": 0.05,
                "feesPaidUsd": $openFeesPaidUsd,
                "fundingPaidUsd": $openFundingPaidUsd,
                "lastFundingSettledAtMs": $openLastFundingSettledAtMs
                """.trimIndent()
            }
            """
            {
              "id": "bot_1700000000000_1",
              "ruleId": "preset_early_bull_a_plus",
              "ruleName": "Early Bull A+ Long",
              "symbol": "BTCUSDT",
              "timeframe": "15m",
              "side": "LONG",
              "leverage": 3,
              "isolatedMarginOnly": true,
              "marginUsd": 150.0,
              "notionalUsd": 450.0,
              "entryPrice": 50000.1234,
              "currentPrice": 50300.5,
              "stopLossPct": 2.0,
              "takeProfitPct": 4.0,
              "stopLossPrice": 49000.1,
              "takeProfitPrice": 52000.1,
              "unrealizedPnlPct": 1.8022,
              "unrealizedPnlUsd": 2.7033,
              "openedAtMs": 1700000000000,
              "isOpen": true,
              "entryCount": $openEntryCount,
              "maxDcaEntries": 2,
              "minDcaStepPct": 0.8,
              "exitOnContradictoryFlags": true,
              "invalidationThreshold": 50,
              "invalidationConfirmationScans": 2,
              "legacyExtraNote": "preserve-verbatim"
              $feeFields
            }
            """.trimIndent()
        } else {
            ""
        }

        val closedEntries = (1..closedCount).joinToString(",\n") { idx ->
            val closedAtJson = if (includeClosedTimestamp) {
                "\"closedAtMs\": ${1700000100000L + idx * 60_000L},"
            } else {
                ""
            }
            """
            {
              "id": "bot_closed_${1700000000000L + idx}_$idx",
              "ruleId": "preset_exhaustion_fade",
              "ruleName": "Distribution Fade Sniper",
              "symbol": "ETHUSDT",
              "timeframe": "5m",
              "side": "SHORT",
              "leverage": 3,
              "isolatedMarginOnly": true,
              "marginUsd": 125.0,
              "notionalUsd": 375.0,
              "entryPrice": 2000.5,
              "currentPrice": 1940.25,
              "stopLossPct": 2.0,
              "takeProfitPct": 3.0,
              "stopLossPrice": 2040.51,
              "takeProfitPrice": 1940.485,
              "unrealizedPnlPct": 9.0352,
              "unrealizedPnlUsd": 11.2940,
              "openedAtMs": ${1700000000000L + idx * 1000L},
              $closedAtJson
              "exitPrice": 1940.25,
              "exitReason": "TAKE_PROFIT",
              "realizedPnlPct": 9.0352,
              "realizedPnlUsd": 11.2940,
              "isOpen": false,
              "takerFeeRatePct": 0.05,
              "feesPaidUsd": 0.375,
              "fundingPaidUsd": 0.05,
              "netRealizedPnlUsd": 10.8690,
              "netRealizedPnlPct": 8.6952
            }
            """.trimIndent()
        }

        return """
        {
          "virtualEquityUsd": $virtualEquityUsd,
          "openPositions": [$openBlock],
          "closedPositions": [$closedEntries]
        }$customTrailingWhitespace
        """.trimIndent()
    }

    @Test
    fun t01_exactSourceByteBackup_preservesRawJsonWithoutReserialization() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val rawJson = sampleLegacyJson(includeOpenPosition = true, customTrailingWhitespace = "\n  \n")
        val rawBytes = rawJson.toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(rawBytes)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, result.state)
        val backupFile = File(backupStore.backupRootDir, result.backupRecord!!.backupRelativePath)
        assertTrue(backupFile.exists())
        val backupBytes = backupFile.readBytes()
        assertTrue(rawBytes.contentEquals(backupBytes))
        assertTrue(String(backupBytes, Charsets.UTF_8).contains("\"legacyExtraNote\": \"preserve-verbatim\""))
    }

    @Test
    fun t02_sha256Reproducibility_identicalBytesYieldIdenticalHash() {
        val rawBytes = sampleLegacyJson(includeOpenPosition = true).toByteArray(Charsets.UTF_8)
        val hash1 = PaperBotLegacyIntegrityVerifier.sha256Hex(rawBytes)
        val hash2 = PaperBotLegacyIntegrityVerifier.sha256Hex(rawBytes.copyOf())
        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
    }

    @Test
    fun t03_backupIntegrityVerification_validatesHashLengthSchemaAndIds() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val bytes = sampleLegacyJson(includeOpenPosition = true, closedCount = 3).toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(bytes)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        val backupRecord = result.backupRecord!!
        assertTrue(backupRecord.verified)
        assertEquals(bytes.size.toLong(), backupRecord.sourceByteLength)
        assertEquals(backupRecord.sourceSha256, backupRecord.backupSha256)

        val backupFile = File(backupStore.backupRootDir, backupRecord.backupRelativePath)
        val decodedExpected = PaperBotLegacyIntegrityVerifier.decodeLosslessArchive(bytes).archive
        val verify = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = backupFile,
            expectedSourceSha256 = backupRecord.sourceSha256,
            expectedByteLength = backupRecord.sourceByteLength,
            expectedArchive = decodedExpected
        )
        assertTrue(verify.isValid)
        assertTrue(verify.errors.isEmpty())
    }

    @Test
    fun t04_corruptedBackupRejection_rejectsTamperedBytesAndBlocksCheckpoint() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val bytes = sampleLegacyJson(includeOpenPosition = true).toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(bytes)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val initial = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)
        val backupFile = File(backupStore.backupRootDir, initial.backupRecord!!.backupRelativePath)

        // Corrupt existing backup file on disk
        backupFile.writeText("{corrupted_json", Charsets.UTF_8)

        val initialBackup = initial.backupRecord!!
        val verify = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = backupFile,
            expectedSourceSha256 = initialBackup.sourceSha256,
            expectedByteLength = bytes.size.toLong()
        )
        assertFalse(verify.isValid)
        assertTrue(verify.errors.isNotEmpty())

        // Re-running must detect corruption rather than overwriting verified backup silently.
        val recheck = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_001_000L)
        assertEquals(PaperBotMigrationState.FAILED_RECOVERABLE, recheck.state)
        assertNull(recheck.checkpoint)

        // Fresh directory: tampered staging/backup never produces a valid checkpoint.
        val malformedSource = File(tempFolder.root, "bad_paper_bot_positions.json")
        malformedSource.writeText("{\"virtualEquityUsd\": -50.0}", Charsets.UTF_8)
        val badStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive_bad"))
        val badCoordinator = PaperBotMigrationCoordinator(badStore)
        val badResult = badCoordinator.prepareLegacyPreservation(malformedSource, snapshotTimestampMs = 1_700_005_000_000L)
        assertEquals(PaperBotMigrationState.FAILED_RECOVERABLE, badResult.state)
        assertNull(badResult.checkpoint)
        assertNull(badResult.backupRecord)
    }

    @Test
    fun t05_restoreByteEquivalence_restoresExactBackupBytesIntoIsolatedDestination() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val rawBytes = sampleLegacyJson(includeOpenPosition = true, closedCount = 2).toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(rawBytes)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        val isolatedDest = File(tempFolder.root, "isolated_restore/paper_bot_positions.json")
        val restoreResult = coordinator.restoreVerifiedBackup(
            backupRecord = result.backupRecord!!,
            destinationFile = isolatedDest,
            targetPolicy = RestoreTargetPolicy.ISOLATED_DESTINATION_ONLY,
            activeSourceFile = sourceFile
        )

        assertTrue(restoreResult.success)
        assertEquals(result.backupRecord!!.backupSha256, restoreResult.restoredSha256)
        assertTrue(rawBytes.contentEquals(isolatedDest.readBytes()))

        // Must block overwriting active file without confirmed quiescence
        val blockedActiveRestore = coordinator.restoreVerifiedBackup(
            backupRecord = result.backupRecord!!,
            destinationFile = sourceFile,
            targetPolicy = RestoreTargetPolicy.ISOLATED_DESTINATION_ONLY,
            activeSourceFile = sourceFile
        )
        assertFalse(blockedActiveRestore.success)
    }

    @Test
    fun t06_t07_t08_t09_t10_preservesEquityIdsNumericsOpenAndClosedPositionsVerbatim() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        sourceFile.writeText(
            sampleLegacyJson(
                virtualEquityUsd = 873.456789,
                includeOpenPosition = true,
                openEntryCount = 1,
                openFeesPaidUsd = 0.225,
                openFundingPaidUsd = 0.0,
                closedCount = 3
            ),
            Charsets.UTF_8
        )

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val result = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        val checkpoint = result.checkpoint!!
        val manifest = result.manifest!!
        assertEquals(PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION, checkpoint.legacyMethodologyVersion)
        assertEquals(873.456789, checkpoint.legacyVirtualEquityUsd, 0.0)
        assertEquals(150.0, checkpoint.totalReservedMarginUsd, 0.0)
        assertEquals(1, checkpoint.openPositionCount)
        assertEquals(3, checkpoint.closedPositionCount)

        val methodology = PaperBotLegacyMethodologySpec()
        assertFalse(methodology.activatesNewAccounting)
        assertTrue(methodology.grossPnlCreditedAtClosing)
        assertTrue(methodology.netPnlStoredSeparately)

        val decoded = PaperBotLegacyIntegrityVerifier.decodeLosslessArchive(
            File(backupStore.backupRootDir, result.backupRecord!!.backupRelativePath).readBytes()
        ).archive

        assertEquals(listOf("bot_1700000000000_1"), decoded.openPositions.map { it.id })
        assertEquals(
            listOf("bot_closed_1700000000001_1", "bot_closed_1700000000002_2", "bot_closed_1700000000003_3"),
            decoded.closedPositions.map { it.id }
        )

        val openSnap = manifest.openPositionReviews.single()
        assertEquals(50000.1234, openSnap.entryPrice, 0.0)
        assertEquals(50300.5, openSnap.currentPrice, 0.0)
        assertEquals(150.0, openSnap.marginUsd, 0.0)
        assertEquals(450.0, openSnap.notionalUsd, 0.0)
        assertEquals(0.225, openSnap.feesPaidUsd, 0.0)
        assertEquals(0.0, openSnap.fundingPaidUsd, 0.0)

        val closed1 = decoded.closedPositions[0]
        assertEquals(11.2940, closed1.realizedPnlUsd!!, 0.0)
        assertEquals(10.8690, closed1.netRealizedPnlUsd!!, 0.0)
        assertEquals(0.375, closed1.feesPaidUsd, 0.0)
        assertEquals(0.05, closed1.fundingPaidUsd, 0.0)
    }

    @Test
    fun t11_migrationIdempotency_repeatedRunsProduceSingleCheckpointAndManifest() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        sourceFile.writeText(sampleLegacyJson(), Charsets.UTF_8)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val manifestStore = PaperBotMigrationManifestStore(backupStore)
        val coordinator = PaperBotMigrationCoordinator(backupStore, manifestStore)

        val first = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)
        assertFalse(first.alreadyPrepared)

        val second = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_009_999_000L)
        assertTrue(second.alreadyPrepared)
        assertEquals(first.checkpoint, second.checkpoint)
        assertEquals(first.manifest, second.manifest)
        assertEquals(1_700_005_000_000L, second.checkpoint!!.snapshotTimestampMs)
        assertEquals(1, manifestStore.readAllManifests().size)
    }

    @Test
    fun t12_changedSourceDetection_preservesPreviousBackupAndCreatesNewGeneration() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val gen1Bytes = sampleLegacyJson(virtualEquityUsd = 1000.0, closedCount = 1).toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(gen1Bytes)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val manifestStore = PaperBotMigrationManifestStore(backupStore)
        val coordinator = PaperBotMigrationCoordinator(backupStore, manifestStore)

        val first = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        val gen2Bytes = sampleLegacyJson(virtualEquityUsd = 1011.294, closedCount = 2).toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(gen2Bytes)

        val second = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_006_000_000L)
        assertFalse(second.alreadyPrepared)
        assertNotEquals(first.backupRecord!!.sourceSha256, second.backupRecord!!.sourceSha256)
        assertNotEquals(first.checkpoint!!.checkpointId, second.checkpoint!!.checkpointId)
        assertEquals(2, manifestStore.readAllManifests().size)

        // Verify previous backup remains intact and unchanged
        val firstBackupFile = File(backupStore.backupRootDir, first.backupRecord!!.backupRelativePath)
        assertTrue(gen1Bytes.contentEquals(firstBackupFile.readBytes()))
    }

    @Test
    fun t13_manifestDeterminism_identicalSourceAndTimestampYieldIdenticalManifest() {
        val sourceBytes = sampleLegacyJson(includeOpenPosition = true).toByteArray(Charsets.UTF_8)
        val srcA = File(tempFolder.root, "srcA/${PaperBotEngine.FILE_NAME}").apply {
            parentFile?.mkdirs()
            writeBytes(sourceBytes)
        }
        val srcB = File(tempFolder.root, "srcB/${PaperBotEngine.FILE_NAME}").apply {
            parentFile?.mkdirs()
            writeBytes(sourceBytes)
        }

        val coordA = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(File(tempFolder.root, "archA")))
        val coordB = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(File(tempFolder.root, "archB")))

        val resA = coordA.prepareLegacyPreservation(srcA, snapshotTimestampMs = 1_700_005_000_000L)
        val resB = coordB.prepareLegacyPreservation(srcB, snapshotTimestampMs = 1_700_005_000_000L)

        val manifestA = resA.manifest!!
        val manifestB = resB.manifest!!
        assertEquals(manifestA.manifestContentHash, manifestB.manifestContentHash)
        assertEquals(manifestA.sourceIdentityHash, manifestB.sourceIdentityHash)
        assertEquals(manifestA, manifestB)

        // sourceIdentityHash stays identical even if snapshotTimestampMs differs
        val srcC = File(tempFolder.root, "srcC/${PaperBotEngine.FILE_NAME}").apply {
            parentFile?.mkdirs()
            writeBytes(sourceBytes)
        }
        val coordC = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(File(tempFolder.root, "archC")))
        val resC = coordC.prepareLegacyPreservation(srcC, snapshotTimestampMs = 1_700_099_000_000L)
        assertEquals(resA.manifest!!.sourceIdentityHash, resC.manifest!!.sourceIdentityHash)
        assertEquals(resA.checkpoint!!.checkpointId, resC.checkpoint!!.checkpointId)
    }

    @Test
    fun t14_checkpointImmutability_rejectsSilentOverwriteWithDifferentValues() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        sourceFile.writeText(sampleLegacyJson(virtualEquityUsd = 950.0), Charsets.UTF_8)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val manifestStore = PaperBotMigrationManifestStore(backupStore)
        val coordinator = PaperBotMigrationCoordinator(backupStore, manifestStore)
        val initial = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        val initialCheckpoint = initial.checkpoint!!
        val mutatedCheckpoint = initialCheckpoint.copy(legacyVirtualEquityUsd = 1234.56)
        val writeAttempt = manifestStore.writeImmutableCheckpoint(mutatedCheckpoint)
        assertTrue(writeAttempt.isFailure)

        val persisted = manifestStore.readCheckpointForSource(initialCheckpoint.sourceBackupSha256)
        assertEquals(950.0, persisted!!.legacyVirtualEquityUsd, 0.0)
    }

    @Test
    fun t15_incompleteHistoryClassification_classifiesBoundedAndPartialHistoryWithoutInference() {
        val boundedDecoded = PaperBotLegacyIntegrityVerifier.decodeLosslessArchive(
            sampleLegacyJson(closedCount = 3, includeClosedTimestamp = true).toByteArray(Charsets.UTF_8)
        )
        val boundedSummary = PaperBotLegacyIntegrityVerifier.classifyHistory(boundedDecoded)
        assertEquals(HistoryCompleteness.BOUNDED_HISTORY, boundedSummary.historyCompleteness)
        assertEquals(PaperBotEngine.MAX_CLOSED_POSITIONS, boundedSummary.retentionLimit)
        assertEquals(3, boundedSummary.retainedClosedCount)
        assertNotNull(boundedSummary.oldestRetainedClosedAtMs)
        assertNotNull(boundedSummary.newestRetainedClosedAtMs)

        val partialDecoded = PaperBotLegacyIntegrityVerifier.decodeLosslessArchive(
            sampleLegacyJson(closedCount = 2, includeClosedTimestamp = false).toByteArray(Charsets.UTF_8)
        )
        val partialSummary = PaperBotLegacyIntegrityVerifier.classifyHistory(partialDecoded)
        assertEquals(HistoryCompleteness.PARTIAL_HISTORY, partialSummary.historyCompleteness)
        assertNull(partialSummary.oldestRetainedClosedAtMs)
        assertNull(partialSummary.newestRetainedClosedAtMs)
    }

    @Test
    fun t16_openPositionReviewClassification_flagsDcaFundingAndMissingLegacyFieldsAsRequiresHumanReview() {
        // 1) DCA multi-tranche + non-zero funding -> REQUIRES_HUMAN_REVIEW without force-close/conversion
        val sourceDca = File(tempFolder.root, "dca_paper_bot_positions.json")
        sourceDca.writeText(
            sampleLegacyJson(
                includeOpenPosition = true,
                openEntryCount = 2,
                openFundingPaidUsd = -0.45,
                openLastFundingSettledAtMs = 1_700_028_800_000L
            ),
            Charsets.UTF_8
        )
        val coordDca = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(File(tempFolder.root, "arch_dca")))
        val dcaRes = coordDca.prepareLegacyPreservation(sourceDca, snapshotTimestampMs = 1_700_030_000_000L)
        assertEquals(PaperBotMigrationState.REQUIRES_HUMAN_REVIEW, dcaRes.state)
        assertEquals(OpenPositionReviewStatus.REQUIRES_HUMAN_REVIEW, dcaRes.checkpoint!!.openPositionReviewStatus)
        assertTrue(dcaRes.manifest!!.openPositionReviews.single().requiresHumanReview)

        // 2) Legacy open position missing fee/funding fields -> REQUIRES_HUMAN_REVIEW
        val sourceMissingFields = File(tempFolder.root, "legacy_missing_paper_bot_positions.json")
        sourceMissingFields.writeText(
            sampleLegacyJson(includeOpenPosition = true, omitOpenFeeFields = true),
            Charsets.UTF_8
        )
        val coordMissing = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(File(tempFolder.root, "arch_missing")))
        val missingRes = coordMissing.prepareLegacyPreservation(sourceMissingFields, snapshotTimestampMs = 1_700_030_000_000L)
        assertEquals(PaperBotMigrationState.REQUIRES_HUMAN_REVIEW, missingRes.state)
        assertEquals(OpenPositionReviewStatus.REQUIRES_HUMAN_REVIEW, missingRes.checkpoint!!.openPositionReviewStatus)

        // 3) Zero open positions -> READY_FOR_HUMAN_REVIEW / NO_OPEN_POSITIONS
        val sourceNoOpen = File(tempFolder.root, "no_open_paper_bot_positions.json")
        sourceNoOpen.writeText(sampleLegacyJson(includeOpenPosition = false), Charsets.UTF_8)
        val coordNoOpen = PaperBotMigrationCoordinator(PaperBotLegacyBackupStore(File(tempFolder.root, "arch_no_open")))
        val noOpenRes = coordNoOpen.prepareLegacyPreservation(sourceNoOpen, snapshotTimestampMs = 1_700_030_000_000L)
        assertEquals(PaperBotMigrationState.READY_FOR_HUMAN_REVIEW, noOpenRes.state)
        assertEquals(OpenPositionReviewStatus.NO_OPEN_POSITIONS, noOpenRes.checkpoint!!.openPositionReviewStatus)
    }

    @Test
    fun t17_noHistoricalPnlRecalculation_preservesLegacyGrossVsNetValuesAndActiveFileUntouched() {
        val sourceFile = File(tempFolder.root, PaperBotEngine.FILE_NAME)
        val legacyText = sampleLegacyJson(
            virtualEquityUsd = 1011.2940,
            includeOpenPosition = false,
            closedCount = 1
        )
        val originalBytes = legacyText.toByteArray(Charsets.UTF_8)
        sourceFile.writeBytes(originalBytes)

        val backupStore = PaperBotLegacyBackupStore(File(tempFolder.root, "archive"))
        val coordinator = PaperBotMigrationCoordinator(backupStore)
        val res = coordinator.prepareLegacyPreservation(sourceFile, snapshotTimestampMs = 1_700_005_000_000L)

        // Active source file untouched
        assertTrue(originalBytes.contentEquals(sourceFile.readBytes()))

        // Legacy virtualEquityUsd reflects gross credit (1011.2940) rather than recomputed net (1010.8690)
        assertEquals(1011.2940, res.checkpoint!!.legacyVirtualEquityUsd, 0.0)
        assertEquals(1011.2940, res.manifest!!.virtualEquityUsd, 0.0)

        // Restoring into test location preserves exact legacy gross/net fields without recalculation
        val restoredFile = File(tempFolder.root, "restored/${PaperBotEngine.FILE_NAME}")
        val restored = coordinator.restoreVerifiedBackup(res.backupRecord!!, restoredFile)
        assertTrue(restored.success)
        val restoredEngine = PaperBotEngine(restoredFile)
        assertEquals(1011.2940, restoredEngine.virtualEquityUsd.value, 1e-9)
        assertEquals(11.2940, restoredEngine.closedPositions.value.single().realizedPnlUsd!!, 1e-9)
        assertEquals(10.8690, restoredEngine.closedPositions.value.single().netRealizedPnlUsd!!, 1e-9)
    }
}
