package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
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
    val change24hPct: Double,
    val smpeRatio: Double = 1.0,
    val deltaPct: Double = 0.0,
    val fundingRatePct: Double = 0.0,
    val markIndexBasisPct: Double = 0.0,
    val globalLsRatio: Double = 1.0,
    val leverageScore: Int = 0,
    val confirmedBearSubStage: String = "",
    val consensusState: String = "",
    val intentState: String = "",
    val tradeabilityTier: String = "",
    val isDeadMarket: Boolean = false,
    val isChoppy: Boolean = false,
    val isLeveragedStandoff: Boolean = false,
    val isSqueezeRisk: Boolean = false,
    val isLongTrap: Boolean = false,
    val isShortTrap: Boolean = false,
    val latestRawMovePct: Double = 0.0,
    val rawIntensityYardstick: Double = 0.0,
    val closedDeltaPct: Double? = null,
    val buySharePct: Double? = null,
    val sellSharePct: Double? = null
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

enum class PaperBotPersistenceStatus {
    HEALTHY,
    LOAD_FAILED_UNCERTAIN,
    PERSISTENCE_FAILED_UNCERTAIN
}

data class PaperBotPersistenceFailure(
    val operation: String,
    val message: String,
    val timestampMs: Long,
    val recoverableWalPresent: Boolean = false
)

sealed class PersistenceWriteResult {
    data object Success : PersistenceWriteResult()
    data class Failure(
        val operation: String,
        val message: String,
        val cause: Throwable? = null
    ) : PersistenceWriteResult()
}

sealed class LedgerAppendResult {
    data class Success(val appendedEvents: List<PaperBotLedgerEvent>) : LedgerAppendResult()
    data class Failure(
        val operation: String,
        val message: String,
        val cause: Throwable? = null
    ) : LedgerAppendResult()
}

sealed class PendingSettlementReadResult {
    data object Absent : PendingSettlementReadResult()
    data class Present(val record: PendingSettlementBatchRecord) : PendingSettlementReadResult()
    data class CorruptOrUnreadable(
        val message: String,
        val cause: Throwable? = null
    ) : PendingSettlementReadResult()
}

internal class PaperBotAccountingLedger(
    private val storageFile: File
) {
    internal enum class LedgerWriteFailurePhase {
        MID_CHUNK_PARTIAL_WRITE,
        BEFORE_FORCE_SYNC,
        AFTER_WRITE_FORCE_FAILURE
    }

    internal var writeFailureHookForTesting: ((LedgerWriteFailurePhase, File) -> Unit)? = null
    internal var closedHistoryWriteFailureHookForTesting: ((File) -> Unit)? = null
    internal var walWriteFailureHookForTesting: ((File) -> Unit)? = null

    private val baseName: String = storageFile.nameWithoutExtension.ifBlank { "paper_bot_positions" }
    private val parentDir: File = storageFile.parentFile ?: File(".")

    val ledgerFile: File = File(parentDir, "${baseName}_accounting_ledger.jsonl")
    val closedHistoryFile: File = File(parentDir, "${baseName}_closed_history.jsonl")
    val pendingSettlementFile: File = File(parentDir, "${baseName}_pending_settlement.json")

    private val lock = Any()
    private var loaded = false
    private var loadFailure: PersistenceWriteResult.Failure? = null
    private var committedLedgerByteLength: Long = 0L
    private var committedClosedByteLength: Long = 0L

    private val seenEventIds = HashSet<String>()
    private val ledgerEventsCache = ArrayList<PaperBotLedgerEvent>()
    private val seenClosedPositionIds = HashSet<String>()
    private val closedHistoryCache = ArrayList<PaperBotPosition>()
    private var lastSequence = 0L
    private var lastHash = GENESIS_HASH

    fun ensureLoaded(): PersistenceWriteResult = synchronized(lock) {
        ensureLoadedLocked()
    }

    fun hasAnyAuxiliaryEvidenceFiles(): Boolean = synchronized(lock) {
        ledgerFile.exists() || closedHistoryFile.exists() || pendingSettlementFile.exists()
    }

    private fun ensureLoadedLocked(): PersistenceWriteResult {
        if (loaded) {
            return loadFailure ?: PersistenceWriteResult.Success
        }

        val parsedSeenEventIds = HashSet<String>()
        val parsedEvents = ArrayList<PaperBotLedgerEvent>()
        var parsedLastSequence = 0L
        var parsedLastHash = GENESIS_HASH
        var parsedLedgerByteLen = 0L

        if (ledgerFile.exists()) {
            val rawBytes = try {
                ledgerFile.readBytes()
            } catch (t: Throwable) {
                val failure = PersistenceWriteResult.Failure(
                    operation = "load_ledger",
                    message = "Failed reading ledger file '${ledgerFile.name}': ${t.message ?: t::class.simpleName}",
                    cause = t
                )
                loaded = true
                loadFailure = failure
                return failure
            }

            if (rawBytes.isNotEmpty()) {
                val lastNewlineIdx = rawBytes.indexOfLast { it == '\n'.code.toByte() }
                parsedLedgerByteLen = if (lastNewlineIdx >= 0) (lastNewlineIdx + 1).toLong() else 0L
                val completeText = if (parsedLedgerByteLen > 0L) {
                    String(rawBytes, 0, parsedLedgerByteLen.toInt(), Charsets.UTF_8)
                } else {
                    ""
                }

                var expectedPrev = GENESIS_HASH
                var expectedSeq = 0L
                for ((lineIdx, line) in completeText.lineSequence().withIndex()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    val event = try {
                        RuleJson.json.decodeFromString<PaperBotLedgerEvent>(trimmed)
                    } catch (t: Throwable) {
                        val failure = PersistenceWriteResult.Failure(
                            operation = "load_ledger",
                            message = "Corrupt ledger record at line ${lineIdx + 1} in '${ledgerFile.name}': ${t.message ?: t::class.simpleName}",
                            cause = t
                        )
                        loaded = true
                        loadFailure = failure
                        return failure
                    }
                    expectedSeq++
                    if (event.sequence != expectedSeq || event.prevHash != expectedPrev) {
                        val failure = PersistenceWriteResult.Failure(
                            operation = "load_ledger",
                            message = "Ledger sequence/prevHash mismatch at sequence ${event.sequence} (expected $expectedSeq)",
                            cause = null
                        )
                        loaded = true
                        loadFailure = failure
                        return failure
                    }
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
                    if (recomputed != event.integrityHash) {
                        val failure = PersistenceWriteResult.Failure(
                            operation = "load_ledger",
                            message = "Ledger integrity hash mismatch at sequence ${event.sequence}",
                            cause = null
                        )
                        loaded = true
                        loadFailure = failure
                        return failure
                    }
                    if (!parsedSeenEventIds.add(event.eventId)) {
                        val failure = PersistenceWriteResult.Failure(
                            operation = "load_ledger",
                            message = "Duplicate eventId '${event.eventId}' detected in committed ledger",
                            cause = null
                        )
                        loaded = true
                        loadFailure = failure
                        return failure
                    }
                    parsedEvents.add(event)
                    parsedLastSequence = event.sequence
                    parsedLastHash = event.integrityHash
                    expectedPrev = event.integrityHash
                }
            }
        }

        val parsedClosedSeenIds = HashSet<String>()
        val parsedClosedList = ArrayList<PaperBotPosition>()
        var parsedClosedByteLen = 0L

        if (closedHistoryFile.exists()) {
            val rawBytes = try {
                closedHistoryFile.readBytes()
            } catch (t: Throwable) {
                val failure = PersistenceWriteResult.Failure(
                    operation = "load_closed_history",
                    message = "Failed reading closed history file '${closedHistoryFile.name}': ${t.message ?: t::class.simpleName}",
                    cause = t
                )
                loaded = true
                loadFailure = failure
                return failure
            }

            if (rawBytes.isNotEmpty()) {
                val lastNewlineIdx = rawBytes.indexOfLast { it == '\n'.code.toByte() }
                parsedClosedByteLen = if (lastNewlineIdx >= 0) (lastNewlineIdx + 1).toLong() else 0L
                val completeText = if (parsedClosedByteLen > 0L) {
                    String(rawBytes, 0, parsedClosedByteLen.toInt(), Charsets.UTF_8)
                } else {
                    ""
                }

                for ((lineIdx, line) in completeText.lineSequence().withIndex()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    val pos = try {
                        RuleJson.json.decodeFromString<PaperBotPosition>(trimmed)
                    } catch (t: Throwable) {
                        val failure = PersistenceWriteResult.Failure(
                            operation = "load_closed_history",
                            message = "Corrupt closed-history record at line ${lineIdx + 1}: ${t.message ?: t::class.simpleName}",
                            cause = t
                        )
                        loaded = true
                        loadFailure = failure
                        return failure
                    }
                    if (parsedClosedSeenIds.add(pos.id)) {
                        parsedClosedList.add(pos)
                    }
                }
            }
        }

        seenEventIds.clear()
        seenEventIds.addAll(parsedSeenEventIds)
        ledgerEventsCache.clear()
        ledgerEventsCache.addAll(parsedEvents)
        lastSequence = parsedLastSequence
        lastHash = parsedLastHash
        committedLedgerByteLength = parsedLedgerByteLen

        seenClosedPositionIds.clear()
        seenClosedPositionIds.addAll(parsedClosedSeenIds)
        closedHistoryCache.clear()
        closedHistoryCache.addAll(parsedClosedList)
        committedClosedByteLength = parsedClosedByteLen

        loadFailure = null
        loaded = true
        return PersistenceWriteResult.Success
    }

    fun hasEventId(eventId: String): Boolean = synchronized(lock) {
        if (ensureLoadedLocked() is PersistenceWriteResult.Failure) return@synchronized false
        eventId in seenEventIds
    }

    fun hasClosedPositionId(positionId: String): Boolean = synchronized(lock) {
        if (ensureLoadedLocked() is PersistenceWriteResult.Failure) return@synchronized false
        positionId in seenClosedPositionIds
    }

    fun readLastSequence(): Long = synchronized(lock) {
        ensureLoadedLocked()
        lastSequence
    }

    fun readLastHash(): String = synchronized(lock) {
        ensureLoadedLocked()
        lastHash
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
    ): LedgerAppendResult = synchronized(lock) {
        val loadStatus = ensureLoadedLocked()
        if (loadStatus is PersistenceWriteResult.Failure) {
            return@synchronized LedgerAppendResult.Failure(
                operation = loadStatus.operation,
                message = loadStatus.message,
                cause = loadStatus.cause
            )
        }
        if (drafts.isEmpty()) return@synchronized LedgerAppendResult.Success(emptyList())

        // 1. Prepare and validate candidates strictly using local variables (zero authoritative mutation)
        var candidateSeq = lastSequence
        var candidatePrevHash = lastHash
        val candidateSeenIds = HashSet<String>(drafts.size)
        val candidateEvents = ArrayList<PaperBotLedgerEvent>(drafts.size)
        val encodedLines = StringBuilder()

        for (draft in drafts) {
            val validationError = validateDraft(draft)
            if (validationError != null) {
                return@synchronized LedgerAppendResult.Failure(
                    operation = "validate_ledger_draft",
                    message = validationError
                )
            }
            if (draft.eventId in seenEventIds) {
                // Already durably committed in an earlier batch (idempotent recovery)
                continue
            }
            if (!candidateSeenIds.add(draft.eventId)) {
                return@synchronized LedgerAppendResult.Failure(
                    operation = "validate_ledger_draft",
                    message = "Duplicate eventId '${draft.eventId}' within single append batch"
                )
            }

            val nextSeq = candidateSeq + 1L
            val hash = computeEventHash(
                sequence = nextSeq,
                prevHash = candidatePrevHash,
                draft = draft
            )
            val event = PaperBotLedgerEvent(
                eventId = draft.eventId,
                sequence = nextSeq,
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
                prevHash = candidatePrevHash,
                integrityHash = hash
            )
            if (event.sequence != candidateSeq + 1L ||
                event.prevHash != candidatePrevHash ||
                computeEventHash(event.sequence, event.prevHash, draft) != event.integrityHash
            ) {
                return@synchronized LedgerAppendResult.Failure(
                    operation = "validate_ledger_event",
                    message = "Candidate event failed sequence/hash validation for '${event.eventId}'"
                )
            }

            val encodedLine = try {
                RuleJson.json.encodeToString(event)
            } catch (t: Throwable) {
                return@synchronized LedgerAppendResult.Failure(
                    operation = "encode_ledger_event",
                    message = "Failed serializing event '${event.eventId}': ${t.message ?: t::class.simpleName}",
                    cause = t
                )
            }
            if (encodedLine.contains('\n') || encodedLine.contains('\r')) {
                return@synchronized LedgerAppendResult.Failure(
                    operation = "encode_ledger_event",
                    message = "Serialized event '${event.eventId}' contains forbidden newline characters"
                )
            }
            encodedLines.append(encodedLine).append('\n')
            candidateEvents.add(event)
            candidateSeq = nextSeq
            candidatePrevHash = hash
        }

        if (candidateEvents.isEmpty()) {
            return@synchronized LedgerAppendResult.Success(emptyList())
        }

        // 2. Crash-consistent file append with explicit durability confirmation and rollback on partial failure
        val chunkBytes = encodedLines.toString().toByteArray(Charsets.UTF_8)
        val rollbackLength = committedLedgerByteLength
        try {
            ensureParentDirLocked()
            RandomAccessFile(ledgerFile, "rw").use { raf ->
                val channel = raf.channel
                val currentFileSize = channel.size()
                if (rollbackLength > currentFileSize) {
                    throw IOException("Committed ledger byte length ($rollbackLength) exceeds actual file size ($currentFileSize)")
                }
                if (currentFileSize != rollbackLength) {
                    // Remove any incomplete trailing fragment left by a prior mid-append crash
                    channel.truncate(rollbackLength)
                }
                channel.position(rollbackLength)

                try {
                    val splitIndex = (chunkBytes.size / 2).coerceAtLeast(1)
                    if (writeFailureHookForTesting != null && chunkBytes.size > 1) {
                        writeAllBytes(channel, chunkBytes, 0, splitIndex)
                        writeFailureHookForTesting?.invoke(LedgerWriteFailurePhase.MID_CHUNK_PARTIAL_WRITE, ledgerFile)
                        writeAllBytes(channel, chunkBytes, splitIndex, chunkBytes.size - splitIndex)
                    } else {
                        writeAllBytes(channel, chunkBytes, 0, chunkBytes.size)
                    }
                    writeFailureHookForTesting?.invoke(LedgerWriteFailurePhase.BEFORE_FORCE_SYNC, ledgerFile)
                    channel.force(true)
                    writeFailureHookForTesting?.invoke(LedgerWriteFailurePhase.AFTER_WRITE_FORCE_FAILURE, ledgerFile)
                } catch (writeErr: Throwable) {
                    val rollbackErr = runCatching {
                        channel.truncate(rollbackLength)
                        channel.force(true)
                    }.exceptionOrNull()
                    if (rollbackErr != null) {
                        writeErr.addSuppressed(rollbackErr)
                    }
                    throw writeErr
                }
            }
        } catch (t: Throwable) {
            return@synchronized LedgerAppendResult.Failure(
                operation = "append_ledger_events",
                message = t.message ?: t::class.simpleName ?: "Ledger append failed",
                cause = t
            )
        }

        // 3. Publish committed events to authoritative in-memory state ONLY after durability succeeds
        committedLedgerByteLength = rollbackLength + chunkBytes.size.toLong()
        lastSequence = candidateSeq
        lastHash = candidatePrevHash
        for (event in candidateEvents) {
            seenEventIds.add(event.eventId)
            ledgerEventsCache.add(event)
        }

        LedgerAppendResult.Success(candidateEvents)
    }

    fun appendClosedPosition(position: PaperBotPosition): PersistenceWriteResult =
        appendClosedPositions(listOf(position))

    fun appendClosedPositions(positions: List<PaperBotPosition>): PersistenceWriteResult = synchronized(lock) {
        val loadStatus = ensureLoadedLocked()
        if (loadStatus is PersistenceWriteResult.Failure) return@synchronized loadStatus
        if (positions.isEmpty()) return@synchronized PersistenceWriteResult.Success

        val candidateSeen = HashSet<String>(positions.size)
        val candidatePositions = ArrayList<PaperBotPosition>(positions.size)
        val encodedLines = StringBuilder()

        for (pos in positions) {
            if (pos.id in seenClosedPositionIds || !candidateSeen.add(pos.id)) {
                continue
            }
            val encoded = try {
                RuleJson.json.encodeToString(pos)
            } catch (t: Throwable) {
                return@synchronized PersistenceWriteResult.Failure(
                    operation = "encode_closed_history",
                    message = "Failed serializing closed position '${pos.id}': ${t.message ?: t::class.simpleName}",
                    cause = t
                )
            }
            if (encoded.contains('\n') || encoded.contains('\r')) {
                return@synchronized PersistenceWriteResult.Failure(
                    operation = "encode_closed_history",
                    message = "Serialized closed position '${pos.id}' contains newline characters"
                )
            }
            encodedLines.append(encoded).append('\n')
            candidatePositions.add(pos)
        }

        if (candidatePositions.isEmpty()) {
            return@synchronized PersistenceWriteResult.Success
        }

        val chunkBytes = encodedLines.toString().toByteArray(Charsets.UTF_8)
        val rollbackLength = committedClosedByteLength
        try {
            ensureParentDirLocked()
            RandomAccessFile(closedHistoryFile, "rw").use { raf ->
                val channel = raf.channel
                val currentSize = channel.size()
                if (rollbackLength > currentSize) {
                    throw IOException("Committed closed-history byte length ($rollbackLength) exceeds file size ($currentSize)")
                }
                if (currentSize != rollbackLength) {
                    channel.truncate(rollbackLength)
                }
                channel.position(rollbackLength)
                try {
                    writeAllBytes(channel, chunkBytes, 0, chunkBytes.size)
                    closedHistoryWriteFailureHookForTesting?.invoke(closedHistoryFile)
                    channel.force(true)
                } catch (writeErr: Throwable) {
                    val rollbackErr = runCatching {
                        channel.truncate(rollbackLength)
                        channel.force(true)
                    }.exceptionOrNull()
                    if (rollbackErr != null) {
                        writeErr.addSuppressed(rollbackErr)
                    }
                    throw writeErr
                }
            }
        } catch (t: Throwable) {
            return@synchronized PersistenceWriteResult.Failure(
                operation = "append_closed_history",
                message = t.message ?: t::class.simpleName ?: "Closed history append failed",
                cause = t
            )
        }

        committedClosedByteLength = rollbackLength + chunkBytes.size.toLong()
        for (pos in candidatePositions) {
            seenClosedPositionIds.add(pos.id)
            closedHistoryCache.add(pos)
        }
        PersistenceWriteResult.Success
    }

    fun writePendingSettlement(record: PendingSettlementBatchRecord): PersistenceWriteResult = synchronized(lock) {
        try {
            ensureParentDirLocked()
            val bytes = RuleJson.json.encodeToString(record).toByteArray(Charsets.UTF_8)
            val tmp = File(parentDir, "${pendingSettlementFile.name}.tmp")
            writeFileDurably(tmp, bytes)
            walWriteFailureHookForTesting?.invoke(pendingSettlementFile)
            moveAtomicOrReplace(tmp, pendingSettlementFile)
            PersistenceWriteResult.Success
        } catch (t: Throwable) {
            PersistenceWriteResult.Failure(
                operation = "write_pending_settlement",
                message = t.message ?: t::class.simpleName ?: "Failed writing settlement WAL",
                cause = t
            )
        }
    }

    fun readPendingSettlementResult(): PendingSettlementReadResult = synchronized(lock) {
        if (!pendingSettlementFile.exists()) return@synchronized PendingSettlementReadResult.Absent
        try {
            val raw = pendingSettlementFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                return@synchronized PendingSettlementReadResult.CorruptOrUnreadable(
                    message = "Pending settlement WAL file '${pendingSettlementFile.name}' is blank"
                )
            }
            val record = RuleJson.json.decodeFromString<PendingSettlementBatchRecord>(raw)
            PendingSettlementReadResult.Present(record)
        } catch (t: Throwable) {
            PendingSettlementReadResult.CorruptOrUnreadable(
                message = "Failed reading pending settlement WAL '${pendingSettlementFile.name}': ${t.message ?: t::class.simpleName}",
                cause = t
            )
        }
    }

    fun readPendingSettlement(): PendingSettlementBatchRecord? =
        (readPendingSettlementResult() as? PendingSettlementReadResult.Present)?.record

    fun clearPendingSettlement(): PersistenceWriteResult = synchronized(lock) {
        if (!pendingSettlementFile.exists()) return@synchronized PersistenceWriteResult.Success
        try {
            if (!pendingSettlementFile.delete() && pendingSettlementFile.exists()) {
                return@synchronized PersistenceWriteResult.Failure(
                    operation = "clear_pending_settlement",
                    message = "Failed deleting pending settlement WAL '${pendingSettlementFile.name}'"
                )
            }
            PersistenceWriteResult.Success
        } catch (t: Throwable) {
            PersistenceWriteResult.Failure(
                operation = "clear_pending_settlement",
                message = t.message ?: t::class.simpleName ?: "Failed deleting pending settlement WAL",
                cause = t
            )
        }
    }

    fun ensurePreUpgradeBackupIfNeeded(sourceFile: File, nowMs: Long): PreUpgradeBackupResult = synchronized(lock) {
        if (!sourceFile.exists() || !sourceFile.isFile) return@synchronized PreUpgradeBackupResult.NotApplicable
        try {
            val bytes = sourceFile.readBytes()
            if (bytes.isEmpty()) {
                return@synchronized PreUpgradeBackupResult.Failure(
                    "Legacy source file '${sourceFile.name}' is empty"
                )
            }
            val sha = sha256Hex(bytes)
            val backupFile = File(parentDir, "${baseName}.pre_net_v2_${sha.take(12)}.bak")
            val metaFile = File(parentDir, "${baseName}.pre_net_v2_${sha.take(12)}.meta.json")
            if (backupFile.exists() && metaFile.exists()) {
                val existingMeta = RuleJson.json.decodeFromString<PreUpgradeBackupMetadata>(
                    metaFile.readText(Charsets.UTF_8)
                )
                return@synchronized PreUpgradeBackupResult.Success(existingMeta)
            }

            ensureParentDirLocked()
            val tmpBackup = File(parentDir, "${backupFile.name}.tmp")
            writeFileDurably(tmpBackup, bytes)
            moveAtomicOrReplace(tmpBackup, backupFile)

            // Independently verify written backup hash & readability
            val verifiedBytes = backupFile.readBytes()
            if (sha256Hex(verifiedBytes) != sha) {
                return@synchronized PreUpgradeBackupResult.Failure(
                    "Pre-upgrade backup checksum verification failed for '${backupFile.name}'"
                )
            }

            val metadata = PreUpgradeBackupMetadata(
                sourceFilename = sourceFile.name,
                sourceByteLength = bytes.size.toLong(),
                sourceSha256 = sha,
                backupFilename = backupFile.name,
                backedUpAtMs = nowMs
            )
            val tmpMeta = File(parentDir, "${metaFile.name}.tmp")
            writeFileDurably(tmpMeta, RuleJson.json.encodeToString(metadata).toByteArray(Charsets.UTF_8))
            moveAtomicOrReplace(tmpMeta, metaFile)
            PreUpgradeBackupResult.Success(metadata)
        } catch (t: Throwable) {
            PreUpgradeBackupResult.Failure(
                message = t.message ?: t::class.simpleName ?: "Pre-upgrade backup failed",
                cause = t
            )
        }
    }

    sealed class PreUpgradeBackupResult {
        data object NotApplicable : PreUpgradeBackupResult()
        data class Success(val metadata: PreUpgradeBackupMetadata) : PreUpgradeBackupResult()
        data class Failure(val message: String, val cause: Throwable? = null) : PreUpgradeBackupResult()
    }

    fun verifyChainIntegrity(): Boolean = synchronized(lock) {
        if (ensureLoadedLocked() is PersistenceWriteResult.Failure) return@synchronized false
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
        if (ensureLoadedLocked() is PersistenceWriteResult.Failure) return@synchronized 0.0
        ledgerEventsCache
            .filter { it.epochId == epochId }
            .sumOf { it.equityDeltaUsd }
    }

    private fun validateDraft(draft: DraftLedgerEvent): String? {
        if (draft.eventId.isBlank() || draft.eventId.contains('\n') || draft.eventId.contains('\r')) {
            return "Invalid ledger draft eventId '${draft.eventId}'"
        }
        if (draft.epochId.isBlank() || draft.epochId.contains('\n') || draft.epochId.contains('\r')) {
            return "Invalid ledger draft epochId '${draft.epochId}'"
        }
        if (draft.sourceEventRef.isBlank() || draft.sourceEventRef.contains('\n') || draft.sourceEventRef.contains('\r')) {
            return "Invalid ledger draft sourceEventRef '${draft.sourceEventRef}'"
        }
        if (draft.accountingMethodologyVersion.isBlank()) {
            return "Blank accountingMethodologyVersion on draft '${draft.eventId}'"
        }
        if (!draft.amountUsd.isFinite() || !draft.equityDeltaUsd.isFinite()) {
            return "Non-finite amount on draft '${draft.eventId}'"
        }
        if (draft.timestampMs < 0L) {
            return "Negative timestampMs on draft '${draft.eventId}'"
        }
        return null
    }

    private fun ensureParentDirLocked() {
        if (!parentDir.exists() && !parentDir.mkdirs() && !parentDir.exists()) {
            throw IOException("Failed to create ledger parent directory '${parentDir.absolutePath}'")
        }
    }

    private fun writeAllBytes(
        channel: FileChannel,
        bytes: ByteArray,
        offset: Int,
        length: Int
    ) {
        val buf = ByteBuffer.wrap(bytes, offset, length)
        while (buf.hasRemaining()) {
            val written = channel.write(buf)
            if (written <= 0) {
                throw IOException("FileChannel wrote $written bytes while flushing ${buf.remaining()} remaining bytes")
            }
        }
    }

    private fun writeFileDurably(target: File, bytes: ByteArray) {
        RandomAccessFile(target, "rw").use { raf ->
            val channel = raf.channel
            channel.truncate(0L)
            channel.position(0L)
            writeAllBytes(channel, bytes, 0, bytes.size)
            channel.force(true)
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
        } catch (_: AtomicMoveNotSupportedException) {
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
