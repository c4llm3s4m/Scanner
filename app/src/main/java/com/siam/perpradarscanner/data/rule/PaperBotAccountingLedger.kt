package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale

@Serializable
data class PaperBotAccountEpoch(
    val epochId: String,
    val openingBalanceUsd: Double = PaperBotEngine.INITIAL_EQUITY_USD,
    val accountingMethodologyVersion: String = PaperBotEngine.ACCOUNTING_METHODOLOGY_NET_V2,
    val createdAtMs: Long,
    val configVersion: String = PaperBotEngine.PAPERBOT_CONFIG_VERSION,
    val reason: String = "FRESH_BASELINE"
)

@Serializable
data class PaperBotDcaEvent(
    val trancheNumber: Int,
    val timestampMs: Long,
    val price: Double,
    val addedMarginUsd: Double,
    val addedNotionalUsd: Double,
    val feePaidUsd: Double,
    val newAvgEntryPrice: Double
)

@Serializable
data class PaperBotTriggerTelemetry(
    val struct: Int,
    val tact: Int,
    val inv: Int,
    val crowd: Int,
    val trade: Int,
    val oiDeltaPct: Double,
    val oi20bPct: Double,
    val effortRatio: Double,
    val volScale: Double,
    val change24hPct: Double
)

@Serializable
enum class PaperBotLedgerEventType {
    ACCOUNT_OPENED,
    MARGIN_RESERVED,
    MARGIN_RELEASED,
    DCA_MARGIN_ADDED,
    FEE_CHARGED,
    FUNDING_SETTLED,
    POSITION_CLOSED,
    ACCOUNT_RESET
}

@Serializable
data class PaperBotLedgerEvent(
    val eventId: String,
    val sequence: Long,
    val epochId: String,
    val eventType: PaperBotLedgerEventType,
    val positionId: String? = null,
    val symbol: String? = null,
    val timestampMs: Long,
    val amountUsd: Double,
    val equityDeltaUsd: Double,
    val currency: String = "USD",
    val accountingMethodologyVersion: String = PaperBotEngine.ACCOUNTING_METHODOLOGY_NET_V2,
    val sourceEventRef: String,
    val prevHash: String,
    val integrityHash: String
)

@Serializable
data class PendingSettlementEntry(
    val positionId: String,
    val exitFeeUsd: Double,
    val liquidationFeeUsd: Double,
    val creditUsd: Double,
    val closedPosition: PaperBotPosition
)

@Serializable
data class PendingSettlementBatchRecord(
    val settlementId: String,
    val epochId: String,
    val preCreditFreeEquityUsd: Double,
    val totalCreditUsd: Double,
    val expectedPostCreditFreeEquityUsd: Double,
    val entries: List<PendingSettlementEntry>,
    val createdAtMs: Long
)

@Serializable
data class PreUpgradeBackupMetadata(
    val sourceFilename: String,
    val sourceByteLength: Long,
    val sourceSha256: String,
    val backupFilename: String,
    val backedUpAtMs: Long
)

internal class PaperBotAccountingLedger(
    private val storageFile: File
) {
    private val baseName: String = storageFile.nameWithoutExtension.ifBlank { "paper_bot_positions" }
    private val parentDir: File = storageFile.parentFile ?: File(".")

    val ledgerFile: File = File(parentDir, "${baseName}_accounting_ledger.jsonl")
    val closedHistoryFile: File = File(parentDir, "${baseName}_closed_history.jsonl")
    val pendingSettlementFile: File = File(parentDir, "${baseName}_pending_settlement.json")

    private val lock = Any()
    private var loaded = false
    private val seenEventIds = HashSet<String>()
    private val ledgerEventsCache = ArrayList<PaperBotLedgerEvent>()
    private val seenClosedPositionIds = HashSet<String>()
    private val closedHistoryCache = ArrayList<PaperBotPosition>()
    private var lastSequence = 0L
    private var lastHash = GENESIS_HASH

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true

        if (ledgerFile.exists()) {
            val rawLines = runCatching { ledgerFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            // Ignore a truncated trailing line without newline if a crash occurred mid-append
            val normalizedLines = if (rawLines.endsWith("\n")) {
                rawLines.lineSequence()
            } else {
                val idx = rawLines.lastIndexOf('\n')
                if (idx >= 0) rawLines.substring(0, idx).lineSequence() else emptySequence()
            }
            for (line in normalizedLines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val event = runCatching {
                    RuleJson.json.decodeFromString<PaperBotLedgerEvent>(trimmed)
                }.getOrNull() ?: continue
                if (seenEventIds.add(event.eventId)) {
                    ledgerEventsCache.add(event)
                    if (event.sequence > lastSequence) {
                        lastSequence = event.sequence
                    }
                    lastHash = event.integrityHash
                }
            }
        }

        if (closedHistoryFile.exists()) {
            val rawLines = runCatching { closedHistoryFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            val normalizedLines = if (rawLines.endsWith("\n")) {
                rawLines.lineSequence()
            } else {
                val idx = rawLines.lastIndexOf('\n')
                if (idx >= 0) rawLines.substring(0, idx).lineSequence() else emptySequence()
            }
            for (line in normalizedLines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val pos = runCatching {
                    RuleJson.json.decodeFromString<PaperBotPosition>(trimmed)
                }.getOrNull() ?: continue
                if (seenClosedPositionIds.add(pos.id)) {
                    closedHistoryCache.add(pos)
                }
            }
        }
    }

    fun hasEventId(eventId: String): Boolean = synchronized(lock) {
        ensureLoadedLocked()
        eventId in seenEventIds
    }

    fun hasClosedPositionId(positionId: String): Boolean = synchronized(lock) {
        ensureLoadedLocked()
        positionId in seenClosedPositionIds
    }

    fun readLedgerEvents(): List<PaperBotLedgerEvent> = synchronized(lock) {
        ensureLoadedLocked()
        ledgerEventsCache.toList()
    }

    fun readClosedHistory(epochId: String? = null): List<PaperBotPosition> = synchronized(lock) {
        ensureLoadedLocked()
        val filtered = if (epochId == null) {
            closedHistoryCache
        } else {
            closedHistoryCache.filter { it.accountEpochId == epochId }
        }
        // Return newest first (file is appended chronologically)
        filtered.asReversed()
    }

    fun appendEvents(
        drafts: List<DraftLedgerEvent>
    ): List<PaperBotLedgerEvent> = synchronized(lock) {
        ensureLoadedLocked()
        if (drafts.isEmpty()) return@synchronized emptyList()

        val toAppend = ArrayList<PaperBotLedgerEvent>(drafts.size)
        for (draft in drafts) {
            if (draft.eventId in seenEventIds) continue
            val seq = ++lastSequence
            val prev = lastHash
            val hash = computeEventHash(
                sequence = seq,
                prevHash = prev,
                draft = draft
            )
            val event = PaperBotLedgerEvent(
                eventId = draft.eventId,
                sequence = seq,
                epochId = draft.epochId,
                eventType = draft.eventType,
                positionId = draft.positionId,
                symbol = draft.symbol,
                timestampMs = draft.timestampMs,
                amountUsd = draft.amountUsd,
                equityDeltaUsd = draft.equityDeltaUsd,
                currency = "USD",
                accountingMethodologyVersion = draft.accountingMethodologyVersion,
                sourceEventRef = draft.sourceEventRef,
                prevHash = prev,
                integrityHash = hash
            )
            seenEventIds.add(event.eventId)
            ledgerEventsCache.add(event)
            lastHash = hash
            toAppend.add(event)
        }

        if (toAppend.isNotEmpty()) {
            ensureParentDirLocked()
            val chunk = buildString {
                for (event in toAppend) {
                    append(RuleJson.json.encodeToString(event))
                    append('\n')
                }
            }
            FileOutputStream(ledgerFile, true).use { fos ->
                fos.write(chunk.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
        }
        toAppend
    }

    fun appendClosedPosition(position: PaperBotPosition): Boolean = synchronized(lock) {
        ensureLoadedLocked()
        if (position.id in seenClosedPositionIds) return@synchronized false

        ensureParentDirLocked()
        val line = RuleJson.json.encodeToString(position) + "\n"
        FileOutputStream(closedHistoryFile, true).use { fos ->
            fos.write(line.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        seenClosedPositionIds.add(position.id)
        closedHistoryCache.add(position)
        true
    }

    fun writePendingSettlement(record: PendingSettlementBatchRecord) = synchronized(lock) {
        ensureParentDirLocked()
        val tmp = File(parentDir, "${pendingSettlementFile.name}.tmp")
        val bytes = RuleJson.json.encodeToString(record).toByteArray(Charsets.UTF_8)
        FileOutputStream(tmp).use { fos ->
            fos.write(bytes)
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        moveAtomicOrReplace(tmp, pendingSettlementFile)
    }

    fun readPendingSettlement(): PendingSettlementBatchRecord? = synchronized(lock) {
        if (!pendingSettlementFile.exists()) return@synchronized null
        runCatching {
            val raw = pendingSettlementFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) null else RuleJson.json.decodeFromString<PendingSettlementBatchRecord>(raw)
        }.getOrNull()
    }

    fun clearPendingSettlement() = synchronized(lock) {
        if (pendingSettlementFile.exists()) {
            pendingSettlementFile.delete()
        }
    }

    fun ensurePreUpgradeBackupIfNeeded(sourceFile: File, nowMs: Long): PreUpgradeBackupMetadata? = synchronized(lock) {
        if (!sourceFile.exists() || !sourceFile.isFile) return@synchronized null
        val bytes = runCatching { sourceFile.readBytes() }.getOrNull() ?: return@synchronized null
        if (bytes.isEmpty()) return@synchronized null
        val sha = sha256Hex(bytes)
        val backupFile = File(parentDir, "${baseName}.pre_net_v2_${sha.take(12)}.bak")
        val metaFile = File(parentDir, "${baseName}.pre_net_v2_${sha.take(12)}.meta.json")
        if (backupFile.exists() && metaFile.exists()) {
            return@synchronized runCatching {
                RuleJson.json.decodeFromString<PreUpgradeBackupMetadata>(metaFile.readText(Charsets.UTF_8))
            }.getOrNull()
        }

        ensureParentDirLocked()
        val tmpBackup = File(parentDir, "${backupFile.name}.tmp")
        FileOutputStream(tmpBackup).use { fos ->
            fos.write(bytes)
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        moveAtomicOrReplace(tmpBackup, backupFile)

        // Independently verify written backup hash & readability
        val verifiedBytes = backupFile.readBytes()
        if (sha256Hex(verifiedBytes) != sha) {
            return@synchronized null
        }

        val metadata = PreUpgradeBackupMetadata(
            sourceFilename = sourceFile.name,
            sourceByteLength = bytes.size.toLong(),
            sourceSha256 = sha,
            backupFilename = backupFile.name,
            backedUpAtMs = nowMs
        )
        val tmpMeta = File(parentDir, "${metaFile.name}.tmp")
        tmpMeta.writeText(RuleJson.json.encodeToString(metadata), Charsets.UTF_8)
        moveAtomicOrReplace(tmpMeta, metaFile)
        metadata
    }

    fun verifyChainIntegrity(): Boolean = synchronized(lock) {
        ensureLoadedLocked()
        var expectedPrev = GENESIS_HASH
        var expectedSeq = 0L
        for (event in ledgerEventsCache) {
            expectedSeq++
            if (event.sequence != expectedSeq) return@synchronized false
            if (event.prevHash != expectedPrev) return@synchronized false
            val recomputed = computeEventHash(
                sequence = event.sequence,
                prevHash = event.prevHash,
                draft = DraftLedgerEvent(
                    eventId = event.eventId,
                    epochId = event.epochId,
                    eventType = event.eventType,
                    positionId = event.positionId,
                    symbol = event.symbol,
                    timestampMs = event.timestampMs,
                    amountUsd = event.amountUsd,
                    equityDeltaUsd = event.equityDeltaUsd,
                    accountingMethodologyVersion = event.accountingMethodologyVersion,
                    sourceEventRef = event.sourceEventRef
                )
            )
            if (recomputed != event.integrityHash) return@synchronized false
            expectedPrev = event.integrityHash
        }
        true
    }

    fun computeEpochEquityDeltaSum(epochId: String): Double = synchronized(lock) {
        ensureLoadedLocked()
        ledgerEventsCache
            .filter { it.epochId == epochId }
            .sumOf { it.equityDeltaUsd }
    }

    private fun ensureParentDirLocked() {
        if (!parentDir.exists()) {
            parentDir.mkdirs()
        }
    }

    private fun moveAtomicOrReplace(src: File, dst: File) {
        try {
            Files.move(
                src.toPath(),
                dst.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Throwable) {
            Files.move(
                src.toPath(),
                dst.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    data class DraftLedgerEvent(
        val eventId: String,
        val epochId: String,
        val eventType: PaperBotLedgerEventType,
        val positionId: String? = null,
        val symbol: String? = null,
        val timestampMs: Long,
        val amountUsd: Double,
        val equityDeltaUsd: Double,
        val accountingMethodologyVersion: String = PaperBotEngine.ACCOUNTING_METHODOLOGY_NET_V2,
        val sourceEventRef: String
    )

    companion object {
        const val GENESIS_HASH = "GENESIS"

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(Locale.US, it) }
        }

        private fun computeEventHash(
            sequence: Long,
            prevHash: String,
            draft: DraftLedgerEvent
        ): String {
            val canonical = buildString {
                append(sequence).append('|')
                append(prevHash).append('|')
                append(draft.eventId).append('|')
                append(draft.epochId).append('|')
                append(draft.eventType.name).append('|')
                append(draft.positionId ?: "").append('|')
                append(draft.symbol ?: "").append('|')
                append(draft.timestampMs).append('|')
                append(String.format(Locale.US, "%.8f", draft.amountUsd)).append('|')
                append(String.format(Locale.US, "%.8f", draft.equityDeltaUsd)).append('|')
                append(draft.accountingMethodologyVersion).append('|')
                append(draft.sourceEventRef)
            }
            return sha256Hex(canonical.toByteArray(Charsets.UTF_8))
        }
    }
}
