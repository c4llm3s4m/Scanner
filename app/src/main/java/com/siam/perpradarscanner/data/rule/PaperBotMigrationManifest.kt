package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream

@Serializable
data class PaperBotMigrationManifest(
    val manifestVersion: String = PaperBotLegacyContract.MANIFEST_VERSION,
    val sourceApplication: String = PaperBotLegacyContract.SOURCE_APPLICATION,
    val sourceCommit: String = PaperBotLegacyContract.DEFAULT_SOURCE_COMMIT,
    val legacyMethodologyVersion: String = PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION,
    val sourceFilename: String,
    val sourceSha256: String,
    val backupSha256: String,
    val sourceByteLength: Long,
    val checkpointId: String,
    val snapshotTimestampMs: Long,
    val virtualEquityUsd: Double,
    val openPositionCount: Int,
    val closedPositionCount: Int,
    val historyCompleteness: HistoryCompleteness,
    val openPositionReviewStatus: OpenPositionReviewStatus,
    val migrationState: PaperBotMigrationState,
    val backupRelativePath: String,
    val checkpointRelativePath: String,
    val historySummary: PaperBotLegacyHistorySummary,
    val openPositionReviews: List<PaperBotLegacyOpenPositionSnapshot>,
    val sourceIdentityHash: String = "",
    val manifestContentHash: String = ""
)

@Serializable
data class PaperBotMigrationJournalEntry(
    val sequence: Long,
    val timestampMs: Long,
    val sourceSha256: String,
    val checkpointId: String? = null,
    val state: PaperBotMigrationState,
    val detail: String
)

class PaperBotMigrationManifestStore(
    private val backupStore: PaperBotLegacyBackupStore
) {
    private val json = PaperBotLegacyContract.strictArchiveJson

    fun checkpointIdFor(sourceSha256: String): String = "chk_${sourceSha256.take(16)}"

    fun checkpointFileFor(sourceSha256: String): File =
        File(backupStore.checkpointsDir, "chk_${sourceSha256}.json")

    fun manifestFileFor(sourceSha256: String): File =
        File(backupStore.manifestsDir, "manifest_${sourceSha256}.json")

    fun journalFile(): File = File(backupStore.journalDir, "migration_journal.jsonl")

    fun computeSourceIdentityHash(sourceSha256: String): String {
        val canonicalIdentity = buildString {
            append(PaperBotLegacyContract.MANIFEST_VERSION).append('|')
            append(PaperBotLegacyContract.BACKUP_SCHEMA_VERSION).append('|')
            append(PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION).append('|')
            append(sourceSha256)
        }
        return PaperBotLegacyIntegrityVerifier.sha256Hex(canonicalIdentity.toByteArray(Charsets.UTF_8))
    }

    fun withDeterministicHashes(manifest: PaperBotMigrationManifest): PaperBotMigrationManifest {
        val sourceIdentityHash = computeSourceIdentityHash(manifest.sourceSha256)
        val draft = manifest.copy(
            sourceIdentityHash = sourceIdentityHash,
            manifestContentHash = ""
        )
        val canonicalJson = json.encodeToString(PaperBotMigrationManifest.serializer(), draft)
        val contentHash = PaperBotLegacyIntegrityVerifier.sha256Hex(canonicalJson.toByteArray(Charsets.UTF_8))
        return draft.copy(manifestContentHash = contentHash)
    }

    fun writeImmutableCheckpoint(checkpoint: PaperBotLegacyCheckpoint): Result<File> {
        backupStore.ensureDirectories()
        val file = checkpointFileFor(checkpoint.sourceBackupSha256)
        val encoded = json.encodeToString(PaperBotLegacyCheckpoint.serializer(), checkpoint)
        if (file.exists()) {
            val existing = readCheckpointForSource(checkpoint.sourceBackupSha256)
            return if (existing != null && checkpointContentEquals(existing, checkpoint)) {
                Result.success(file)
            } else {
                Result.failure(
                    IllegalStateException(
                        "Immutable checkpoint already exists for ${checkpoint.sourceBackupSha256} and cannot be replaced"
                    )
                )
            }
        }
        backupStore.writeTextDurablyAtomic(file, encoded)
        return Result.success(file)
    }

    fun writeImmutableManifest(manifest: PaperBotMigrationManifest): Result<Pair<File, PaperBotMigrationManifest>> {
        backupStore.ensureDirectories()
        val hashed = withDeterministicHashes(manifest)
        val file = manifestFileFor(hashed.sourceSha256)
        if (file.exists()) {
            val existing = readManifestForSource(hashed.sourceSha256)
            return if (existing != null && existing.manifestContentHash == hashed.manifestContentHash) {
                Result.success(file to existing)
            } else {
                Result.failure(
                    IllegalStateException(
                        "Immutable manifest already exists for ${hashed.sourceSha256} and cannot be mutated"
                    )
                )
            }
        }
        val encoded = json.encodeToString(PaperBotMigrationManifest.serializer(), hashed)
        backupStore.writeTextDurablyAtomic(file, encoded)
        return Result.success(file to hashed)
    }

    fun readCheckpointForSource(sourceSha256: String): PaperBotLegacyCheckpoint? {
        val file = checkpointFileFor(sourceSha256)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString(PaperBotLegacyCheckpoint.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun readManifestForSource(sourceSha256: String): PaperBotMigrationManifest? {
        val file = manifestFileFor(sourceSha256)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString(PaperBotMigrationManifest.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun readAllManifests(): List<PaperBotMigrationManifest> {
        backupStore.ensureDirectories()
        return backupStore.manifestsDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("manifest_") && it.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.mapNotNull { file ->
                runCatching {
                    json.decodeFromString(PaperBotMigrationManifest.serializer(), file.readText(Charsets.UTF_8))
                }.getOrNull()
            }
            .orEmpty()
    }

    fun appendJournalEntry(
        timestampMs: Long,
        sourceSha256: String,
        checkpointId: String?,
        state: PaperBotMigrationState,
        detail: String
    ): PaperBotMigrationJournalEntry {
        backupStore.ensureDirectories()
        val existing = readJournalEntries()
        val nextSeq = (existing.maxOfOrNull { it.sequence } ?: 0L) + 1L
        val entry = PaperBotMigrationJournalEntry(
            sequence = nextSeq,
            timestampMs = timestampMs,
            sourceSha256 = sourceSha256,
            checkpointId = checkpointId,
            state = state,
            detail = detail
        )
        val line = json.encodeToString(PaperBotMigrationJournalEntry.serializer(), entry) + "\n"
        val file = journalFile()
        FileOutputStream(file, true).use { fos ->
            fos.write(line.toByteArray(Charsets.UTF_8))
            fos.flush()
            fos.fd.sync()
        }
        return entry
    }

    fun readJournalEntries(): List<PaperBotMigrationJournalEntry> {
        val file = journalFile()
        if (!file.exists()) return emptyList()
        return file.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                runCatching {
                    json.decodeFromString(PaperBotMigrationJournalEntry.serializer(), line)
                }.getOrNull()
            }
            .sortedBy { it.sequence }
    }

    private fun checkpointContentEquals(a: PaperBotLegacyCheckpoint, b: PaperBotLegacyCheckpoint): Boolean =
        a.checkpointId == b.checkpointId &&
            a.sourceBackupSha256 == b.sourceBackupSha256 &&
            java.lang.Double.compare(a.legacyVirtualEquityUsd, b.legacyVirtualEquityUsd) == 0 &&
            a.openPositionCount == b.openPositionCount &&
            a.closedPositionCount == b.closedPositionCount &&
            java.lang.Double.compare(a.totalReservedMarginUsd, b.totalReservedMarginUsd) == 0 &&
            a.legacyMethodologyVersion == b.legacyMethodologyVersion &&
            a.historyCompleteness == b.historyCompleteness &&
            a.openPositionReviewStatus == b.openPositionReviewStatus
}
