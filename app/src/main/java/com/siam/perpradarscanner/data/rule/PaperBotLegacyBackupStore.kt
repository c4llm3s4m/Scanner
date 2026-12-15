package com.siam.perpradarscanner.data.rule

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class ConsistentSourceCapture(
    val sourceFilename: String,
    val bytes: ByteArray,
    val sha256: String,
    val byteLength: Long,
    val decoded: DecodedLegacyArchiveResult,
    val attempts: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ConsistentSourceCapture) return false
        return sourceFilename == other.sourceFilename &&
            bytes.contentEquals(other.bytes) &&
            sha256 == other.sha256 &&
            byteLength == other.byteLength &&
            decoded == other.decoded &&
            attempts == other.attempts
    }

    override fun hashCode(): Int {
        var result = sourceFilename.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + sha256.hashCode()
        result = 31 * result + byteLength.hashCode()
        result = 31 * result + decoded.hashCode()
        result = 31 * result + attempts
        return result
    }
}

class PaperBotLegacyBackupStore(
    val backupRootDir: File
) {
    val stagingDir: File = File(backupRootDir, "staging")
    val backupsDir: File = File(backupRootDir, "backups")
    val checkpointsDir: File = File(backupRootDir, "checkpoints")
    val manifestsDir: File = File(backupRootDir, "manifests")
    val journalDir: File = File(backupRootDir, "journal")

    internal var forceNonAtomicFallbackForTesting: Boolean = false

    fun ensureDirectories() {
        listOf(backupRootDir, stagingDir, backupsDir, checkpointsDir, manifestsDir, journalDir).forEach { dir ->
            if (!dir.exists()) {
                dir.mkdirs()
            }
        }
    }

    fun backupIdFor(sourceSha256: String): String = "bak_${sourceSha256.take(16)}"

    fun backupFileFor(sourceSha256: String): File = File(backupsDir, "bak_${sourceSha256}.json")

    fun backupMetaFileFor(sourceSha256: String): File = File(backupsDir, "bak_${sourceSha256}.meta.json")

    fun stagingFileFor(sourceSha256: String): File = File(stagingDir, "bak_${sourceSha256}.json.staging")

    fun captureConsistentSource(
        sourceFile: File,
        maxAttempts: Int = DEFAULT_MAX_CONSISTENCY_ATTEMPTS,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
    ): Result<ConsistentSourceCapture> {
        if (!sourceFile.exists() || !sourceFile.isFile) {
            return Result.failure(
                IllegalStateException("Source PaperBot file does not exist: ${sourceFile.absolutePath}")
            )
        }

        var lastFailureReason = "Unable to capture consistent source generation"
        for (attempt in 1..maxAttempts.coerceAtLeast(1)) {
            val attemptOutcome = runCatching {
                val lengthBefore = sourceFile.length()
                val mtimeBefore = sourceFile.lastModified()
                val bytesFirst = PaperBotLegacyIntegrityVerifier.readBoundedBytes(sourceFile)
                val shaFirst = PaperBotLegacyIntegrityVerifier.sha256Hex(bytesFirst)
                val decoded = PaperBotLegacyIntegrityVerifier.decodeLosslessArchive(bytesFirst)
                if (!decoded.isValid) {
                    lastFailureReason = "Source decode invalid on attempt $attempt: ${decoded.validationErrors.joinToString("; ")}"
                    return@runCatching null
                }

                val lengthAfter = sourceFile.length()
                val mtimeAfter = sourceFile.lastModified()
                val bytesSecond = PaperBotLegacyIntegrityVerifier.readBoundedBytes(sourceFile)
                val shaSecond = PaperBotLegacyIntegrityVerifier.sha256Hex(bytesSecond)

                val isStable = lengthBefore == bytesFirst.size.toLong() &&
                    lengthAfter == bytesFirst.size.toLong() &&
                    mtimeBefore == mtimeAfter &&
                    shaFirst == shaSecond &&
                    bytesFirst.contentEquals(bytesSecond)

                if (!isStable) {
                    lastFailureReason = "Concurrent source write detected during attempt $attempt"
                    return@runCatching null
                }

                ConsistentSourceCapture(
                    sourceFilename = sourceFile.name,
                    bytes = bytesFirst,
                    sha256 = shaFirst,
                    byteLength = bytesFirst.size.toLong(),
                    decoded = decoded,
                    attempts = attempt
                )
            }

            val captured = attemptOutcome.getOrNull()
            if (captured != null) {
                return Result.success(captured)
            }
            attemptOutcome.exceptionOrNull()?.let { err ->
                lastFailureReason = err.message ?: lastFailureReason
            }
            if (attempt < maxAttempts && retryDelayMs > 0L) {
                runCatching { Thread.sleep(retryDelayMs) }
            }
        }

        return Result.failure(
            IllegalStateException("Consistent snapshot failed after $maxAttempts attempts: $lastFailureReason")
        )
    }

    fun stageAndPromoteBackup(
        capture: ConsistentSourceCapture,
        backupTimestampMs: Long,
        testHooks: MigrationTestingHooks? = null
    ): Result<PaperBotLegacyBackupRecord> {
        ensureDirectories()
        val backupId = backupIdFor(capture.sha256)
        val backupFile = backupFileFor(capture.sha256)
        val metaFile = backupMetaFileFor(capture.sha256)
        val stagingFile = stagingFileFor(capture.sha256)

        if (backupFile.exists()) {
            val existingVerification = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
                backupFile = backupFile,
                expectedSourceSha256 = capture.sha256,
                expectedByteLength = capture.byteLength,
                expectedArchive = capture.decoded.archive
            )
            if (!existingVerification.isValid) {
                return Result.failure(
                    IllegalStateException(
                        "Existing backup failed verification and will not be overwritten: " +
                            existingVerification.errors.joinToString("; ")
                    )
                )
            }
            val existingRecord = readBackupRecord(capture.sha256) ?: PaperBotLegacyBackupRecord(
                backupId = backupId,
                backupSchemaVersion = PaperBotLegacyContract.BACKUP_SCHEMA_VERSION,
                sourceFilename = capture.sourceFilename,
                sourceByteLength = capture.byteLength,
                sourceSha256 = capture.sha256,
                backupSha256 = existingVerification.backupSha256,
                backupTimestampMs = backupTimestampMs,
                backupRelativePath = "backups/${backupFile.name}",
                verified = true
            )
            if (!metaFile.exists()) {
                writeTextDurablyAtomic(
                    metaFile,
                    PaperBotLegacyContract.strictArchiveJson.encodeToString(
                        PaperBotLegacyBackupRecord.serializer(),
                        existingRecord
                    )
                )
            }
            testHooks?.onBackupVerified(backupFile, capture.sha256)
            return Result.success(existingRecord)
        }

        writeBytesDurably(stagingFile, capture.bytes)
        testHooks?.onBackupStaged(stagingFile, capture.sha256)

        promoteStagedBytesWithoutOverwrite(stagingFile, backupFile)

        val verification = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = backupFile,
            expectedSourceSha256 = capture.sha256,
            expectedByteLength = capture.byteLength,
            expectedArchive = capture.decoded.archive
        )
        if (!verification.isValid) {
            return Result.failure(
                IllegalStateException(
                    "Backup post-write verification failed: ${verification.errors.joinToString("; ")}"
                )
            )
        }

        val record = PaperBotLegacyBackupRecord(
            backupId = backupId,
            backupSchemaVersion = PaperBotLegacyContract.BACKUP_SCHEMA_VERSION,
            sourceFilename = capture.sourceFilename,
            sourceByteLength = capture.byteLength,
            sourceSha256 = capture.sha256,
            backupSha256 = verification.backupSha256,
            backupTimestampMs = backupTimestampMs,
            backupRelativePath = "backups/${backupFile.name}",
            verified = true
        )
        writeTextDurablyAtomic(
            metaFile,
            PaperBotLegacyContract.strictArchiveJson.encodeToString(
                PaperBotLegacyBackupRecord.serializer(),
                record
            )
        )
        testHooks?.onBackupVerified(backupFile, capture.sha256)
        return Result.success(record)
    }

    fun recoverStagedBackupIfValid(
        sourceSha256: String,
        sourceFilename: String = PaperBotEngine.FILE_NAME,
        backupTimestampMs: Long
    ): PaperBotLegacyBackupRecord? {
        ensureDirectories()
        val stagingFile = stagingFileFor(sourceSha256)
        val backupFile = backupFileFor(sourceSha256)
        if (backupFile.exists()) {
            val existingMeta = readBackupRecord(sourceSha256)
            val expectedLength = existingMeta?.sourceByteLength ?: backupFile.length()
            val verification = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
                backupFile = backupFile,
                expectedSourceSha256 = sourceSha256,
                expectedByteLength = expectedLength
            )
            return if (verification.isValid) {
                existingMeta ?: PaperBotLegacyBackupRecord(
                    backupId = backupIdFor(sourceSha256),
                    backupSchemaVersion = PaperBotLegacyContract.BACKUP_SCHEMA_VERSION,
                    sourceFilename = sourceFilename,
                    sourceByteLength = verification.byteLength,
                    sourceSha256 = sourceSha256,
                    backupSha256 = verification.backupSha256,
                    backupTimestampMs = backupTimestampMs,
                    backupRelativePath = "backups/${backupFile.name}",
                    verified = true
                )
            } else {
                null
            }
        }

        if (!stagingFile.exists()) return null
        val stagedVerification = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = stagingFile,
            expectedSourceSha256 = sourceSha256,
            expectedByteLength = stagingFile.length()
        )
        if (!stagedVerification.isValid) return null

        promoteStagedBytesWithoutOverwrite(stagingFile, backupFile)
        val verifiedAfterPromote = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = backupFile,
            expectedSourceSha256 = sourceSha256,
            expectedByteLength = stagedVerification.byteLength,
            expectedArchive = stagedVerification.archive
        )
        if (!verifiedAfterPromote.isValid) return null

        val record = PaperBotLegacyBackupRecord(
            backupId = backupIdFor(sourceSha256),
            backupSchemaVersion = PaperBotLegacyContract.BACKUP_SCHEMA_VERSION,
            sourceFilename = sourceFilename,
            sourceByteLength = verifiedAfterPromote.byteLength,
            sourceSha256 = sourceSha256,
            backupSha256 = verifiedAfterPromote.backupSha256,
            backupTimestampMs = backupTimestampMs,
            backupRelativePath = "backups/${backupFile.name}",
            verified = true
        )
        writeTextDurablyAtomic(
            backupMetaFileFor(sourceSha256),
            PaperBotLegacyContract.strictArchiveJson.encodeToString(
                PaperBotLegacyBackupRecord.serializer(),
                record
            )
        )
        return record
    }

    fun readBackupRecord(sourceSha256: String): PaperBotLegacyBackupRecord? {
        val metaFile = backupMetaFileFor(sourceSha256)
        if (!metaFile.exists()) return null
        return runCatching {
            PaperBotLegacyContract.strictArchiveJson.decodeFromString(
                PaperBotLegacyBackupRecord.serializer(),
                metaFile.readText(Charsets.UTF_8)
            )
        }.getOrNull()
    }

    fun restoreBackup(
        backupRecord: PaperBotLegacyBackupRecord,
        destinationFile: File,
        targetPolicy: RestoreTargetPolicy = RestoreTargetPolicy.ISOLATED_DESTINATION_ONLY,
        activeSourceFile: File? = null,
        isAccountQuiescent: () -> Boolean = { false }
    ): PaperBotLegacyRestoreResult {
        val errors = mutableListOf<String>()
        if (!backupRecord.verified) {
            return PaperBotLegacyRestoreResult(
                success = false,
                targetPath = destinationFile.absolutePath,
                restoredSha256 = null,
                restoredByteLength = 0L,
                backupSha256 = backupRecord.backupSha256,
                errors = listOf("Refusing restore from unverified backup record ${backupRecord.backupId}")
            )
        }

        val targetsActiveFile = activeSourceFile != null &&
            destinationFile.canonicalFile == activeSourceFile.canonicalFile
        if (targetsActiveFile && targetPolicy != RestoreTargetPolicy.ACTIVE_ACCOUNT_WITH_QUIESCENCE) {
            return PaperBotLegacyRestoreResult(
                success = false,
                targetPath = destinationFile.absolutePath,
                restoredSha256 = null,
                restoredByteLength = 0L,
                backupSha256 = backupRecord.backupSha256,
                errors = listOf("Restore to active PaperBot file blocked by ISOLATED_DESTINATION_ONLY policy")
            )
        }
        if (targetPolicy == RestoreTargetPolicy.ACTIVE_ACCOUNT_WITH_QUIESCENCE && !isAccountQuiescent()) {
            return PaperBotLegacyRestoreResult(
                success = false,
                targetPath = destinationFile.absolutePath,
                restoredSha256 = null,
                restoredByteLength = 0L,
                backupSha256 = backupRecord.backupSha256,
                errors = listOf("Cannot restore over active PaperBot account without confirmed quiescence")
            )
        }

        val backupFile = File(backupRootDir, backupRecord.backupRelativePath)
        val preVerify = PaperBotLegacyIntegrityVerifier.verifyBackupFile(
            backupFile = backupFile,
            expectedSourceSha256 = backupRecord.sourceSha256,
            expectedByteLength = backupRecord.sourceByteLength
        )
        if (!preVerify.isValid) {
            return PaperBotLegacyRestoreResult(
                success = false,
                targetPath = destinationFile.absolutePath,
                restoredSha256 = null,
                restoredByteLength = 0L,
                backupSha256 = backupRecord.backupSha256,
                errors = preVerify.errors
            )
        }

        val backupBytes = PaperBotLegacyIntegrityVerifier.readBoundedBytes(backupFile)
        val destParent = destinationFile.parentFile
        if (destParent != null && !destParent.exists()) {
            destParent.mkdirs()
        }
        val tmpDest = File(destParent, "${destinationFile.name}.restore.tmp")
        writeBytesDurably(tmpDest, backupBytes)
        moveReplacingTarget(tmpDest, destinationFile)

        val restoredBytes = PaperBotLegacyIntegrityVerifier.readBoundedBytes(destinationFile)
        val restoredSha = PaperBotLegacyIntegrityVerifier.sha256Hex(restoredBytes)
        if (restoredSha != backupRecord.backupSha256) {
            errors += "Restored SHA-256 mismatch: expected=${backupRecord.backupSha256} actual=$restoredSha"
        }
        if (!restoredBytes.contentEquals(backupBytes)) {
            errors += "Restored file bytes differ from verified backup"
        }

        return PaperBotLegacyRestoreResult(
            success = errors.isEmpty(),
            targetPath = destinationFile.absolutePath,
            restoredSha256 = restoredSha,
            restoredByteLength = restoredBytes.size.toLong(),
            backupSha256 = backupRecord.backupSha256,
            errors = errors
        )
    }

    internal fun writeBytesDurably(target: File, bytes: ByteArray) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        FileOutputStream(target, false).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
    }

    internal fun writeTextDurablyAtomic(target: File, text: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(parent, "${target.name}.tmp")
        writeBytesDurably(tmp, text.toByteArray(Charsets.UTF_8))
        moveReplacingTarget(tmp, target)
    }

    private fun promoteStagedBytesWithoutOverwrite(stagingFile: File, backupFile: File) {
        require(!backupFile.exists()) {
            "Immutable backup already exists and must never be overwritten: ${backupFile.name}"
        }
        if (!forceNonAtomicFallbackForTesting) {
            val atomicMoved = runCatching {
                Files.move(
                    stagingFile.toPath(),
                    backupFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE
                )
            }.isSuccess
            if (atomicMoved) return
        }
        // Crash-safe staged fallback: copy with fsync to a per-target partial file, then non-atomic move, then clean staging.
        val bytes = PaperBotLegacyIntegrityVerifier.readBoundedBytes(stagingFile)
        val fallbackTmp = File(backupFile.parentFile, "${backupFile.name}.promote.tmp")
        writeBytesDurably(fallbackTmp, bytes)
        Files.move(fallbackTmp.toPath(), backupFile.toPath())
        stagingFile.delete()
    }

    private fun moveReplacingTarget(sourceTmp: File, target: File) {
        if (!forceNonAtomicFallbackForTesting) {
            val movedAtomically = runCatching {
                Files.move(
                    sourceTmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            }.isSuccess
            if (movedAtomically) return
        }
        Files.move(
            sourceTmp.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
    }

    companion object {
        const val DEFAULT_MAX_CONSISTENCY_ATTEMPTS = 16
        const val DEFAULT_RETRY_DELAY_MS = 10L
    }
}
