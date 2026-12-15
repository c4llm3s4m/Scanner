package com.siam.perpradarscanner.data.rule

import java.io.File

data class PaperBotMigrationResult(
    val state: PaperBotMigrationState,
    val alreadyPrepared: Boolean,
    val backupRecord: PaperBotLegacyBackupRecord?,
    val checkpoint: PaperBotLegacyCheckpoint?,
    val manifest: PaperBotMigrationManifest?,
    val journalEntries: List<PaperBotMigrationJournalEntry>,
    val errors: List<String> = emptyList()
)

data class PaperBotMigrationRecoveryReport(
    val recoveredState: PaperBotMigrationState,
    val latestSourceSha256: String?,
    val verifiedBackupCount: Int,
    val verifiedManifestCount: Int,
    val backupRecord: PaperBotLegacyBackupRecord?,
    val checkpoint: PaperBotLegacyCheckpoint?,
    val manifest: PaperBotMigrationManifest?,
    val journalEntries: List<PaperBotMigrationJournalEntry>,
    val canResume: Boolean,
    val notes: List<String> = emptyList()
)

class PaperBotMigrationCoordinator(
    private val backupStore: PaperBotLegacyBackupStore,
    private val manifestStore: PaperBotMigrationManifestStore = PaperBotMigrationManifestStore(backupStore)
) {
    private val coordinatorLock = Any()

    fun prepareLegacyPreservation(
        sourceFile: File,
        snapshotTimestampMs: Long = System.currentTimeMillis(),
        sourceCommit: String = PaperBotLegacyContract.DEFAULT_SOURCE_COMMIT,
        testHooks: MigrationTestingHooks? = null
    ): PaperBotMigrationResult = synchronized(coordinatorLock) {
        backupStore.ensureDirectories()

        val captureResult = backupStore.captureConsistentSource(sourceFile)
        val capture = captureResult.getOrElse { err ->
            val message = err.message ?: "Failed to read consistent PaperBot source file"
            manifestStore.appendJournalEntry(
                timestampMs = snapshotTimestampMs,
                sourceSha256 = "",
                checkpointId = null,
                state = PaperBotMigrationState.FAILED_RECOVERABLE,
                detail = message
            )
            return@synchronized PaperBotMigrationResult(
                state = PaperBotMigrationState.FAILED_RECOVERABLE,
                alreadyPrepared = false,
                backupRecord = null,
                checkpoint = null,
                manifest = null,
                journalEntries = manifestStore.readJournalEntries(),
                errors = listOf(message)
            )
        }

        // Idempotency: if a verified manifest, checkpoint, and backup already exist for this exact source SHA-256,
        // verify the existing backup and return without creating duplicates or overwriting anything.
        val existingManifest = manifestStore.readManifestForSource(capture.sha256)
        val existingCheckpoint = manifestStore.readCheckpointForSource(capture.sha256)
        val existingBackupFile = backupStore.backupFileFor(capture.sha256)
        if (existingManifest != null && existingCheckpoint != null && existingBackupFile.exists()) {
            val verifyExisting = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
                backupFile = existingBackupFile,
                expectedSourceSha256 = capture.sha256,
                expectedByteLength = capture.byteLength,
                expectedArchive = capture.decoded.archive
            )
            if (verifyExisting.isValid) {
                val existingBackup = backupStore.readBackupRecord(capture.sha256) ?: PaperBotLegacyBackupRecord(
                    backupId = backupStore.backupIdFor(capture.sha256),
                    backupSchemaVersion = PaperBotLegacyContract.BACKUP_SCHEMA_VERSION,
                    sourceFilename = capture.sourceFilename,
                    sourceByteLength = capture.byteLength,
                    sourceSha256 = capture.sha256,
                    backupSha256 = verifyExisting.backupSha256,
                    backupTimestampMs = existingManifest.snapshotTimestampMs,
                    backupRelativePath = existingManifest.backupRelativePath,
                    verified = true
                )
                return@synchronized PaperBotMigrationResult(
                    state = existingManifest.migrationState,
                    alreadyPrepared = true,
                    backupRecord = existingBackup,
                    checkpoint = existingCheckpoint,
                    manifest = existingManifest,
                    journalEntries = manifestStore.readJournalEntries()
                )
            } else {
                val errMsg = "Existing backup for ${capture.sha256} failed verification: " +
                    verifyExisting.errors.joinToString("; ")
                manifestStore.appendJournalEntry(
                    timestampMs = snapshotTimestampMs,
                    sourceSha256 = capture.sha256,
                    checkpointId = existingCheckpoint.checkpointId,
                    state = PaperBotMigrationState.FAILED_RECOVERABLE,
                    detail = errMsg
                )
                return@synchronized PaperBotMigrationResult(
                    state = PaperBotMigrationState.FAILED_RECOVERABLE,
                    alreadyPrepared = false,
                    backupRecord = null,
                    checkpoint = null,
                    manifest = null,
                    journalEntries = manifestStore.readJournalEntries(),
                    errors = listOf(errMsg)
                )
            }
        }

        // Stage & verify immutable backup before checkpointing.
        val wrappedHooks = object : MigrationTestingHooks {
            override fun onBackupStaged(stagingFile: File, sourceSha256: String) {
                manifestStore.appendJournalEntry(
                    timestampMs = snapshotTimestampMs,
                    sourceSha256 = sourceSha256,
                    checkpointId = null,
                    state = PaperBotMigrationState.BACKUP_STAGED,
                    detail = "Staged raw bytes (${capture.byteLength} bytes) to ${stagingFile.name}"
                )
                testHooks?.onBackupStaged(stagingFile, sourceSha256)
            }

            override fun onBackupVerified(backupFile: File, sourceSha256: String) {
                manifestStore.appendJournalEntry(
                    timestampMs = snapshotTimestampMs,
                    sourceSha256 = sourceSha256,
                    checkpointId = null,
                    state = PaperBotMigrationState.BACKUP_VERIFIED,
                    detail = "Verified backup ${backupFile.name} SHA-256=$sourceSha256"
                )
                testHooks?.onBackupVerified(backupFile, sourceSha256)
            }
        }

        val backupResult = backupStore.stageAndPromoteBackup(
            capture = capture,
            backupTimestampMs = snapshotTimestampMs,
            testHooks = wrappedHooks
        )
        val backupRecord = backupResult.getOrElse { err ->
            val msg = err.message ?: "Backup staging or verification failed"
            manifestStore.appendJournalEntry(
                timestampMs = snapshotTimestampMs,
                sourceSha256 = capture.sha256,
                checkpointId = null,
                state = PaperBotMigrationState.FAILED_RECOVERABLE,
                detail = msg
            )
            return@synchronized PaperBotMigrationResult(
                state = PaperBotMigrationState.FAILED_RECOVERABLE,
                alreadyPrepared = false,
                backupRecord = null,
                checkpoint = null,
                manifest = null,
                journalEntries = manifestStore.readJournalEntries(),
                errors = listOf(msg)
            )
        }

        return@synchronized completeCheckpointAndManifest(
            capture = capture,
            backupRecord = backupRecord,
            snapshotTimestampMs = snapshotTimestampMs,
            sourceCommit = sourceCommit,
            testHooks = testHooks
        )
    }

    fun inspectPersistedRecoveryState(): PaperBotMigrationRecoveryReport = synchronized(coordinatorLock) {
        backupStore.ensureDirectories()
        val journal = manifestStore.readJournalEntries()
        val manifests = manifestStore.readAllManifests()
        val latestEntry = journal.lastOrNull()
        val latestSha = latestEntry?.sourceSha256?.takeIf { it.isNotBlank() }
            ?: manifests.lastOrNull()?.sourceSha256

        if (latestSha == null) {
            return@synchronized PaperBotMigrationRecoveryReport(
                recoveredState = PaperBotMigrationState.NOT_STARTED,
                latestSourceSha256 = null,
                verifiedBackupCount = countVerifiedBackups(),
                verifiedManifestCount = manifests.size,
                backupRecord = null,
                checkpoint = null,
                manifest = null,
                journalEntries = journal,
                canResume = false
            )
        }

        val manifest = manifestStore.readManifestForSource(latestSha)
        val checkpoint = manifestStore.readCheckpointForSource(latestSha)
        val backupFile = backupStore.backupFileFor(latestSha)
        val backupMeta = backupStore.readBackupRecord(latestSha)
        val backupValid = backupFile.exists() && PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = backupFile,
            expectedSourceSha256 = latestSha,
            expectedByteLength = backupMeta?.sourceByteLength ?: backupFile.length()
        ).isValid

        val notes = mutableListOf<String>()
        val recoveredState = when {
            manifest != null && checkpoint != null && backupValid -> manifest.migrationState
            backupValid && checkpoint != null -> {
                notes += "Checkpoint exists with verified backup; manifest creation was interrupted and can resume."
                PaperBotMigrationState.CHECKPOINT_CREATED
            }
            backupValid -> {
                notes += "Verified backup exists; checkpoint creation has not completed and can resume."
                PaperBotMigrationState.BACKUP_VERIFIED
            }
            backupStore.stagingFileFor(latestSha).exists() -> {
                val stagedValid = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
                    backupFile = backupStore.stagingFileFor(latestSha),
                    expectedSourceSha256 = latestSha,
                    expectedByteLength = backupStore.stagingFileFor(latestSha).length()
                ).isValid
                if (stagedValid) {
                    notes += "Intact staged backup detected; ready to promote and verify on resume."
                    PaperBotMigrationState.BACKUP_STAGED
                } else {
                    notes += "Staged backup is incomplete or corrupted; recoverable by re-staging from source."
                    PaperBotMigrationState.FAILED_RECOVERABLE
                }
            }
            latestEntry?.state == PaperBotMigrationState.FAILED_RECOVERABLE -> PaperBotMigrationState.FAILED_RECOVERABLE
            else -> {
                notes += "Incomplete or unverified journal state without valid backup."
                PaperBotMigrationState.FAILED_RECOVERABLE
            }
        }

        val canResume = recoveredState in setOf(
            PaperBotMigrationState.BACKUP_STAGED,
            PaperBotMigrationState.BACKUP_VERIFIED,
            PaperBotMigrationState.CHECKPOINT_CREATED,
            PaperBotMigrationState.FAILED_RECOVERABLE
        )

        return@synchronized PaperBotMigrationRecoveryReport(
            recoveredState = recoveredState,
            latestSourceSha256 = latestSha,
            verifiedBackupCount = countVerifiedBackups(),
            verifiedManifestCount = manifests.size,
            backupRecord = if (backupValid) backupMeta else null,
            checkpoint = if (backupValid) checkpoint else null,
            manifest = if (backupValid) manifest else null,
            journalEntries = journal,
            canResume = canResume,
            notes = notes
        )
    }

    fun recoverOrResume(
        sourceFile: File? = null,
        snapshotTimestampMs: Long = System.currentTimeMillis(),
        sourceCommit: String = PaperBotLegacyContract.DEFAULT_SOURCE_COMMIT,
        testHooks: MigrationTestingHooks? = null
    ): PaperBotMigrationResult = synchronized(coordinatorLock) {
        val inspection = inspectPersistedRecoveryState()
        val latestSha = inspection.latestSourceSha256

        if (latestSha == null) {
            return@synchronized if (sourceFile != null && sourceFile.exists()) {
                prepareLegacyPreservation(sourceFile, snapshotTimestampMs, sourceCommit, testHooks)
            } else {
                PaperBotMigrationResult(
                    state = PaperBotMigrationState.NOT_STARTED,
                    alreadyPrepared = false,
                    backupRecord = null,
                    checkpoint = null,
                    manifest = null,
                    journalEntries = inspection.journalEntries
                )
            }
        }

        if (inspection.recoveredState == PaperBotMigrationState.READY_FOR_HUMAN_REVIEW ||
            inspection.recoveredState == PaperBotMigrationState.REQUIRES_HUMAN_REVIEW
        ) {
            return@synchronized PaperBotMigrationResult(
                state = inspection.recoveredState,
                alreadyPrepared = true,
                backupRecord = inspection.backupRecord,
                checkpoint = inspection.checkpoint,
                manifest = inspection.manifest,
                journalEntries = inspection.journalEntries
            )
        }

        // Attempt recovery from staged or verified backup first without overwriting existing verified evidence.
        val recoveredBackup = backupStore.recoverStagedBackupIfValid(
            sourceSha256 = latestSha,
            sourceFilename = sourceFile?.name ?: PaperBotEngine.FILE_NAME,
            backupTimestampMs = snapshotTimestampMs
        )
        if (recoveredBackup != null) {
            val backupFile = File(backupStore.backupRootDir, recoveredBackup.backupRelativePath)
            val backupBytes = PaperBotLegacyIntegrityVerifier.readBoundedBytes(backupFile)
            val decoded = PaperBotLegacyIntegrityVerifier.decodeLosslessArchive(backupBytes)
            if (decoded.isValid) {
                if (inspection.recoveredState == PaperBotMigrationState.BACKUP_STAGED) {
                    manifestStore.appendJournalEntry(
                        timestampMs = snapshotTimestampMs,
                        sourceSha256 = latestSha,
                        checkpointId = null,
                        state = PaperBotMigrationState.BACKUP_VERIFIED,
                        detail = "Recovered and verified staged backup ${backupFile.name}"
                    )
                }
                val capture = ConsistentSourceCapture(
                    sourceFilename = recoveredBackup.sourceFilename,
                    bytes = backupBytes,
                    sha256 = latestSha,
                    byteLength = recoveredBackup.sourceByteLength,
                    decoded = decoded,
                    attempts = 1
                )
                return@synchronized completeCheckpointAndManifest(
                    capture = capture,
                    backupRecord = recoveredBackup,
                    snapshotTimestampMs = snapshotTimestampMs,
                    sourceCommit = sourceCommit,
                    testHooks = testHooks
                )
            }
        }

        if (sourceFile != null && sourceFile.exists()) {
            return@synchronized prepareLegacyPreservation(sourceFile, snapshotTimestampMs, sourceCommit, testHooks)
        }

        return@synchronized PaperBotMigrationResult(
            state = PaperBotMigrationState.FAILED_RECOVERABLE,
            alreadyPrepared = false,
            backupRecord = inspection.backupRecord,
            checkpoint = inspection.checkpoint,
            manifest = inspection.manifest,
            journalEntries = inspection.journalEntries,
            errors = inspection.notes.ifEmpty { listOf("No valid backup or source file available for recovery") }
        )
    }

    fun restoreVerifiedBackup(
        backupRecord: PaperBotLegacyBackupRecord,
        destinationFile: File,
        targetPolicy: RestoreTargetPolicy = RestoreTargetPolicy.ISOLATED_DESTINATION_ONLY,
        activeSourceFile: File? = null,
        isAccountQuiescent: () -> Boolean = { false }
    ): PaperBotLegacyRestoreResult = synchronized(coordinatorLock) {
        backupStore.restoreBackup(
            backupRecord = backupRecord,
            destinationFile = destinationFile,
            targetPolicy = targetPolicy,
            activeSourceFile = activeSourceFile,
            isAccountQuiescent = isAccountQuiescent
        )
    }

    private fun completeCheckpointAndManifest(
        capture: ConsistentSourceCapture,
        backupRecord: PaperBotLegacyBackupRecord,
        snapshotTimestampMs: Long,
        sourceCommit: String,
        testHooks: MigrationTestingHooks?
    ): PaperBotMigrationResult {
        val historySummary = PaperBotLegacyIntegrityVerifier.classifyHistory(capture.decoded)
        val openReview = PaperBotLegacyIntegrityVerifier.reviewOpenPositions(capture.decoded)
        val archive = capture.decoded.archive
        val reservedMarginUsd = archive.openPositions.sumOf { it.marginUsd }
        val checkpointId = manifestStore.checkpointIdFor(capture.sha256)

        val existingCheckpoint = manifestStore.readCheckpointForSource(capture.sha256)
        val checkpoint = existingCheckpoint ?: PaperBotLegacyCheckpoint(
            checkpointId = checkpointId,
            sourceBackupSha256 = backupRecord.backupSha256,
            legacyVirtualEquityUsd = archive.virtualEquityUsd,
            openPositionCount = archive.openPositions.size,
            closedPositionCount = archive.closedPositions.size,
            totalReservedMarginUsd = reservedMarginUsd,
            snapshotTimestampMs = snapshotTimestampMs,
            legacyMethodologyVersion = PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION,
            historyCompleteness = historySummary.historyCompleteness,
            openPositionReviewStatus = openReview.status
        )

        if (existingCheckpoint == null) {
            testHooks?.onBeforeCheckpointCreate(capture.sha256)
            val cpWrite = manifestStore.writeImmutableCheckpoint(checkpoint)
            val cpFile = cpWrite.getOrElse { err ->
                val msg = err.message ?: "Checkpoint persistence failed"
                manifestStore.appendJournalEntry(
                    timestampMs = snapshotTimestampMs,
                    sourceSha256 = capture.sha256,
                    checkpointId = checkpoint.checkpointId,
                    state = PaperBotMigrationState.FAILED_RECOVERABLE,
                    detail = msg
                )
                return PaperBotMigrationResult(
                    state = PaperBotMigrationState.FAILED_RECOVERABLE,
                    alreadyPrepared = false,
                    backupRecord = backupRecord,
                    checkpoint = null,
                    manifest = null,
                    journalEntries = manifestStore.readJournalEntries(),
                    errors = listOf(msg)
                )
            }
            manifestStore.appendJournalEntry(
                timestampMs = snapshotTimestampMs,
                sourceSha256 = capture.sha256,
                checkpointId = checkpoint.checkpointId,
                state = PaperBotMigrationState.CHECKPOINT_CREATED,
                detail = "Created immutable opening balance checkpoint ${checkpoint.checkpointId}"
            )
            testHooks?.onCheckpointWritten(cpFile, capture.sha256)
        }

        val finalState = if (openReview.status == OpenPositionReviewStatus.REQUIRES_HUMAN_REVIEW) {
            PaperBotMigrationState.REQUIRES_HUMAN_REVIEW
        } else {
            PaperBotMigrationState.READY_FOR_HUMAN_REVIEW
        }

        val draftManifest = PaperBotMigrationManifest(
            manifestVersion = PaperBotLegacyContract.MANIFEST_VERSION,
            sourceApplication = PaperBotLegacyContract.SOURCE_APPLICATION,
            sourceCommit = sourceCommit,
            legacyMethodologyVersion = PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION,
            sourceFilename = capture.sourceFilename,
            sourceSha256 = capture.sha256,
            backupSha256 = backupRecord.backupSha256,
            sourceByteLength = capture.byteLength,
            checkpointId = checkpoint.checkpointId,
            snapshotTimestampMs = checkpoint.snapshotTimestampMs,
            virtualEquityUsd = archive.virtualEquityUsd,
            openPositionCount = archive.openPositions.size,
            closedPositionCount = archive.closedPositions.size,
            historyCompleteness = historySummary.historyCompleteness,
            openPositionReviewStatus = openReview.status,
            migrationState = finalState,
            backupRelativePath = backupRecord.backupRelativePath,
            checkpointRelativePath = "checkpoints/${manifestStore.checkpointFileFor(capture.sha256).name}",
            historySummary = historySummary,
            openPositionReviews = openReview.snapshots
        )

        val (_, persistedManifest) = manifestStore.writeImmutableManifest(draftManifest).getOrElse { err ->
            val msg = err.message ?: "Manifest persistence failed"
            manifestStore.appendJournalEntry(
                timestampMs = snapshotTimestampMs,
                sourceSha256 = capture.sha256,
                checkpointId = checkpoint.checkpointId,
                state = PaperBotMigrationState.FAILED_RECOVERABLE,
                detail = msg
            )
            return PaperBotMigrationResult(
                state = PaperBotMigrationState.FAILED_RECOVERABLE,
                alreadyPrepared = false,
                backupRecord = backupRecord,
                checkpoint = checkpoint,
                manifest = null,
                journalEntries = manifestStore.readJournalEntries(),
                errors = listOf(msg)
            )
        }

        manifestStore.appendJournalEntry(
            timestampMs = snapshotTimestampMs,
            sourceSha256 = capture.sha256,
            checkpointId = checkpoint.checkpointId,
            state = finalState,
            detail = "Persisted immutable manifest ${persistedManifest.manifestVersion} (${persistedManifest.manifestContentHash.take(16)})"
        )

        return PaperBotMigrationResult(
            state = finalState,
            alreadyPrepared = false,
            backupRecord = backupRecord,
            checkpoint = checkpoint,
            manifest = persistedManifest,
            journalEntries = manifestStore.readJournalEntries()
        )
    }

    private fun countVerifiedBackups(): Int {
        return backupStore.backupsDir.listFiles()
            ?.count { file ->
                file.isFile && file.name.startsWith("bak_") && file.name.endsWith(".meta.json")
            } ?: 0
    }
}
