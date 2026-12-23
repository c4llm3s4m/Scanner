package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.data.network.ExchangeInfoCache
import com.siam.perpradarscanner.data.network.SymbolTradingRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@Serializable
enum class ExitReason {
    TAKE_PROFIT,
    STOP_LOSS,
    MANUAL_CLOSE,
    SIGNAL_INVALIDATED,
    RULE_EXIT,
    LIQUIDATION,
    MAX_HOLD
}

@Serializable
data class EntryThesis(
    val stage: String? = null,
    val flowRegime: String? = null,
    val warningFlags: Set<WarningFlag> = emptySet(),
    val leveragedStandoff: Boolean = false,
    val aPlusLong: Boolean = false,
    val aPlusShort: Boolean = false
)

@Serializable
data class PaperBotPosition(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val side: String,
    val leverage: Int,
    val isolatedMarginOnly: Boolean = true,
    val marginUsd: Double,
    val notionalUsd: Double,
    val entryPrice: Double,
    val currentPrice: Double,
    val stopLossPct: Double,
    val takeProfitPct: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val unrealizedPnlPct: Double,
    val unrealizedPnlUsd: Double,
    val openedAtMs: Long,
    val closedAtMs: Long? = null,
    val exitPrice: Double? = null,
    val exitReason: String? = null,
    val realizedPnlPct: Double? = null,
    val realizedPnlUsd: Double? = null,
    val isOpen: Boolean = true,
    val entryThesis: EntryThesis = EntryThesis(),
    val contradictionScore: Int = 0,
    val contradictionStreak: Int = 0,
    val exitOnContradictoryFlags: Boolean = true,
    val exitConditions: ConditionGroup? = null,
    val invalidationThreshold: Int = PaperBotAction.DEFAULT_INVALIDATION_THRESHOLD,
    val invalidationConfirmationScans: Int = PaperBotAction.DEFAULT_INVALIDATION_CONFIRMATION_SCANS,
    @SerialName("maxAdverseExcursionPct")
    val maxAdverseExcursionPct: Double = 0.0,
    @SerialName("maxFavorableExcursionPct")
    val maxFavorableExcursionPct: Double = 0.0,
    @SerialName("entryCount")
    val entryCount: Int = 1,
    @SerialName("maxDcaEntries")
    val maxDcaEntries: Int = PaperBotAction.DEFAULT_MAX_DCA_ENTRIES,
    @SerialName("minDcaStepPct")
    val minDcaStepPct: Double = PaperBotAction.DEFAULT_MIN_DCA_STEP_PCT,
    @SerialName("takerFeeRatePct")
    val takerFeeRatePct: Double = PaperBotEngine.DEFAULT_TAKER_FEE_RATE_PCT,
    @SerialName("feesPaidUsd")
    val feesPaidUsd: Double = 0.0,
    @SerialName("fundingPaidUsd")
    val fundingPaidUsd: Double = 0.0,
    @SerialName("lastFundingSettledAtMs")
    val lastFundingSettledAtMs: Long = 0L,
    @SerialName("netRealizedPnlUsd")
    val netRealizedPnlUsd: Double? = null,
    @SerialName("netRealizedPnlPct")
    val netRealizedPnlPct: Double? = null,
    @SerialName("accountEpochId")
    val accountEpochId: String? = null,
    @SerialName("accountingMethodologyVersion")
    val accountingMethodologyVersion: String? = null,
    @SerialName("paperBotConfigVersion")
    val paperBotConfigVersion: String? = null,
    @SerialName("triggerObservationId")
    val triggerObservationId: String? = null,
    @SerialName("signalTimestampMs")
    val signalTimestampMs: Long? = null,
    @SerialName("triggerOiRegime")
    val triggerOiRegime: String? = null,
    @SerialName("triggerTelemetry")
    val triggerTelemetry: PaperBotTriggerTelemetry? = null,
    @SerialName("triggerMarketContext")
    val triggerMarketContext: MarketContextSnapshot? = null,
    @SerialName("dcaEvents")
    val dcaEvents: List<PaperBotDcaEvent> = emptyList(),
    @SerialName("maxHoldMinutes")
    val maxHoldMinutes: Int? = null,
    @SerialName("scheduledFundingTimeMs")
    val scheduledFundingTimeMs: Long? = null
)

data class AccountingIntegrityReport(
    val epochId: String,
    val methodologyVersion: String,
    val openingBalanceUsd: Double,
    val freeEquityUsd: Double,
    val lockedOpenMarginUsd: Double,
    val closedNetPnlUsd: Double,
    val ledgerExpectedFreeEquityUsd: Double,
    val equityDriftUsd: Double,
    val ledgerChainValid: Boolean,
    val ledgerEventCount: Int
)

@Serializable
data class PaperBotSkipEntry(
    val id: String,
    val timestampMs: Long,
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val side: String,
    val reason: String,
    val isDca: Boolean = false
)

@Serializable
private data class PaperBotArchive(
    val virtualEquityUsd: Double = PaperBotEngine.INITIAL_EQUITY_USD,
    val openPositions: List<PaperBotPosition> = emptyList(),
    val closedPositions: List<PaperBotPosition> = emptyList(),
    val accountEpoch: PaperBotAccountEpoch? = null,
    val previousEpochs: List<PaperBotAccountEpoch> = emptyList(),
    val accountingSchemaVersion: String? = null
)

class PaperBotEngine(
    internal val storageFile: File,
    private val exchangeInfoCache: ExchangeInfoCache = ExchangeInfoCache(),
    private val readOnly: Boolean = false
) {

    constructor(
        context: Context,
        exchangeInfoCache: ExchangeInfoCache = ExchangeInfoCache()
    ) : this(File(context.filesDir, FILE_NAME), exchangeInfoCache, readOnly = false)

    internal enum class SettlementCrashPhase {
        AFTER_WAL_BEFORE_LEDGER,
        AFTER_LEDGER_BEFORE_ARCHIVE,
        AFTER_ARCHIVE_BEFORE_WAL_CLEAR
    }

    internal var settlementCrashHookForTesting: ((SettlementCrashPhase) -> Unit)? = null
    internal var archiveWriteFailureHookForTesting: ((File) -> Unit)? = null

    internal fun setLedgerWriteFailureHookForTesting(
        hook: ((PaperBotAccountingLedger.LedgerWriteFailurePhase, File) -> Unit)?
    ) {
        ledger.writeFailureHookForTesting = hook
    }

    internal fun setWalWriteFailureHookForTesting(hook: ((File) -> Unit)?) {
        ledger.walWriteFailureHookForTesting = hook
    }

    internal fun setClosedHistoryWriteFailureHookForTesting(hook: ((File) -> Unit)?) {
        ledger.closedHistoryWriteFailureHookForTesting = hook
    }

    private val lock = Any()
    private val idCounter = AtomicLong(1L)
    private val openSymbols = ConcurrentHashMap.newKeySet<String>()
    private val ledger = PaperBotAccountingLedger(storageFile)
    private val skipLogBaseName: String = storageFile.nameWithoutExtension.ifBlank { "paper_bot_positions" }
    internal val skipLogFile: File = File(storageFile.parentFile ?: File("."), "${skipLogBaseName}_skip_log.json")

    @Volatile
    var maxConcurrentPositions: Int = DEFAULT_MAX_CONCURRENT_POSITIONS

    @Volatile
    var maxOpenPositionsPerRule: Int = DEFAULT_MAX_POSITIONS_PER_RULE

    @Volatile
    var disableDca: Boolean = DEFAULT_DISABLE_DCA

    private val _virtualEquityUsd = MutableStateFlow(INITIAL_EQUITY_USD)
    val virtualEquityUsd: StateFlow<Double> = _virtualEquityUsd.asStateFlow()

    private val _openPositions = MutableStateFlow<List<PaperBotPosition>>(emptyList())
    val openPositions: StateFlow<List<PaperBotPosition>> = _openPositions.asStateFlow()

    private val _closedPositions = MutableStateFlow<List<PaperBotPosition>>(emptyList())
    val closedPositions: StateFlow<List<PaperBotPosition>> = _closedPositions.asStateFlow()

    private val _lastSkipReason = MutableStateFlow<String?>(null)
    val lastSkipReason: StateFlow<String?> = _lastSkipReason.asStateFlow()

    private val _skipLog = MutableStateFlow<List<PaperBotSkipEntry>>(emptyList())
    val skipLog: StateFlow<List<PaperBotSkipEntry>> = _skipLog.asStateFlow()

    private val _persistenceStatus = MutableStateFlow(PaperBotPersistenceStatus.HEALTHY)
    val persistenceStatus: StateFlow<PaperBotPersistenceStatus> = _persistenceStatus.asStateFlow()

    private val _lastPersistenceFailure = MutableStateFlow<PaperBotPersistenceFailure?>(null)
    val lastPersistenceFailure: StateFlow<PaperBotPersistenceFailure?> = _lastPersistenceFailure.asStateFlow()

    private val _accountEpoch = MutableStateFlow(
        PaperBotAccountEpoch(
            epochId = "epoch_initial",
            openingBalanceUsd = INITIAL_EQUITY_USD,
            accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
            createdAtMs = 0L,
            configVersion = PAPERBOT_CONFIG_VERSION,
            reason = "FRESH_BASELINE"
        )
    )
    val accountEpoch: StateFlow<PaperBotAccountEpoch> = _accountEpoch.asStateFlow()

    private var previousEpochs: List<PaperBotAccountEpoch> = emptyList()

    var preUpgradeBackupMetadata: PreUpgradeBackupMetadata? = null
        private set

    init {
        loadFromDisk()
    }

    private fun enterUncertainStateLocked(
        status: PaperBotPersistenceStatus,
        operation: String,
        message: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        _persistenceStatus.value = status
        _lastPersistenceFailure.value = PaperBotPersistenceFailure(
            operation = operation,
            message = message,
            timestampMs = nowMs,
            recoverableWalPresent = ledger.pendingSettlementFile.exists()
        )
        _lastSkipReason.value = "Accounting persistence halted ($status): $message"
    }

    private fun ensureMutationsAllowedLocked(): Boolean {
        val currentStatus = _persistenceStatus.value
        if (currentStatus == PaperBotPersistenceStatus.HEALTHY) return true
        val reason = _lastPersistenceFailure.value?.message ?: "persistence state uncertain"
        _lastSkipReason.value = "Blocked mutation ($currentStatus): $reason"
        return false
    }

    private fun loadSkipLogLocked() {
        if (!skipLogFile.exists() || skipLogFile.length() == 0L) {
            _skipLog.value = emptyList()
            return
        }
        val loaded = runCatching {
            val raw = skipLogFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                emptyList()
            } else {
                RuleJson.json.decodeFromString<List<PaperBotSkipEntry>>(raw).take(MAX_SKIP_LOG_ENTRIES)
            }
        }.getOrDefault(emptyList())
        _skipLog.value = loaded
    }

    private fun persistSkipLogLocked(entries: List<PaperBotSkipEntry>) {
        if (readOnly) return
        runCatching {
            val parent = skipLogFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tmpFile = File(parent ?: File("."), "${skipLogFile.name}.tmp")
            tmpFile.writeText(RuleJson.json.encodeToString(entries), Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    skipLogFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmpFile.toPath(),
                    skipLogFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    private fun recordSkipLocked(
        rule: TelemetryRule,
        currentRow: ScannerRowState,
        side: String,
        reason: String,
        isDca: Boolean = false,
        updateLastSkipReason: Boolean = true
    ) {
        if (updateLastSkipReason) {
            _lastSkipReason.value = if (isDca) {
                "${currentRow.symbol} (${currentRow.timeframe}) DCA: $reason"
            } else {
                "${currentRow.symbol} (${currentRow.timeframe}): $reason"
            }
        }
        val ts = currentRow.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        val latest = _skipLog.value.firstOrNull()
        if (latest != null &&
            latest.timestampMs == ts &&
            latest.ruleId == rule.id &&
            latest.symbol == currentRow.symbol &&
            latest.timeframe == currentRow.timeframe &&
            latest.reason == reason &&
            latest.isDca == isDca
        ) {
            return
        }
        val entry = PaperBotSkipEntry(
            id = "skip_${ts}_${idCounter.getAndIncrement()}",
            timestampMs = ts,
            ruleId = rule.id,
            ruleName = rule.name,
            symbol = currentRow.symbol,
            timeframe = currentRow.timeframe,
            side = side,
            reason = reason,
            isDca = isDca
        )
        val updated = (listOf(entry) + _skipLog.value).take(MAX_SKIP_LOG_ENTRIES)
        _skipLog.value = updated
        if (!readOnly) {
            persistSkipLogLocked(updated)
        }
    }

    fun clearSkipLog() = synchronized(lock) {
        _skipLog.value = emptyList()
        _lastSkipReason.value = null
        if (!readOnly && skipLogFile.exists()) {
            runCatching { skipLogFile.delete() }
        }
    }

    private fun loadFromDisk() = synchronized(lock) {
        loadSkipLogLocked()
        val nowMs = System.currentTimeMillis()
        if (!storageFile.exists()) {
            if (readOnly) {
                val ledgerLoad = ledger.ensureLoaded()
                if (ledgerLoad is PersistenceWriteResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                        operation = ledgerLoad.operation,
                        message = ledgerLoad.message,
                        nowMs = nowMs
                    )
                }
                _openPositions.value = emptyList()
                _closedPositions.value = emptyList()
                openSymbols.clear()
                return@synchronized
            }

            if (ledger.hasAnyAuxiliaryEvidenceFiles()) {
                _openPositions.value = emptyList()
                _closedPositions.value = emptyList()
                openSymbols.clear()
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                    operation = "load_archive",
                    message = "Account archive '${storageFile.name}' is missing while existing ledger/WAL evidence exists on disk",
                    nowMs = nowMs
                )
                return@synchronized
            }

            val ledgerLoad = ledger.ensureLoaded()
            if (ledgerLoad is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                    operation = ledgerLoad.operation,
                    message = ledgerLoad.message,
                    nowMs = nowMs
                )
                return@synchronized
            }

            val freshEpoch = PaperBotAccountEpoch(
                epochId = "epoch_${nowMs}_${idCounter.getAndIncrement()}",
                openingBalanceUsd = INITIAL_EQUITY_USD,
                accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                createdAtMs = nowMs,
                configVersion = PAPERBOT_CONFIG_VERSION,
                reason = "FRESH_BASELINE"
            )
            val appendRes = ledger.appendEvents(
                listOf(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "evt_open_${freshEpoch.epochId}",
                        epochId = freshEpoch.epochId,
                        eventType = PaperBotLedgerEventType.ACCOUNT_OPENED,
                        timestampMs = nowMs,
                        amountUsd = INITIAL_EQUITY_USD,
                        equityDeltaUsd = INITIAL_EQUITY_USD,
                        accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                        sourceEventRef = "baseline:fresh_1000"
                    )
                )
            )
            if (appendRes is LedgerAppendResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = appendRes.operation,
                    message = appendRes.message,
                    nowMs = nowMs
                )
                return@synchronized
            }

            val persistRes = persistArchiveSnapshotLocked(
                virtualEquityUsd = INITIAL_EQUITY_USD,
                openPositions = emptyList(),
                closedPositions = emptyList(),
                accountEpoch = freshEpoch,
                previousEpochs = emptyList()
            )
            if (persistRes is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = persistRes.operation,
                    message = persistRes.message,
                    nowMs = nowMs
                )
                return@synchronized
            }

            _accountEpoch.value = freshEpoch
            previousEpochs = emptyList()
            _virtualEquityUsd.value = INITIAL_EQUITY_USD
            _openPositions.value = emptyList()
            _closedPositions.value = emptyList()
            openSymbols.clear()
            _persistenceStatus.value = PaperBotPersistenceStatus.HEALTHY
            _lastPersistenceFailure.value = null
            return@synchronized
        }

        val rawText = try {
            storageFile.readText(Charsets.UTF_8)
        } catch (t: Throwable) {
            _openPositions.value = emptyList()
            _closedPositions.value = emptyList()
            openSymbols.clear()
            enterUncertainStateLocked(
                status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                operation = "load_archive",
                message = "Failed reading '${storageFile.name}': ${t.message ?: t::class.simpleName}",
                nowMs = nowMs
            )
            return@synchronized
        }

        if (rawText.isBlank()) {
            _openPositions.value = emptyList()
            _closedPositions.value = emptyList()
            openSymbols.clear()
            enterUncertainStateLocked(
                status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                operation = "load_archive",
                message = "Account archive '${storageFile.name}' is blank or truncated",
                nowMs = nowMs
            )
            return@synchronized
        }

        val archive = try {
            RuleJson.json.decodeFromString<PaperBotArchive>(rawText)
        } catch (t: Throwable) {
            _openPositions.value = emptyList()
            _closedPositions.value = emptyList()
            openSymbols.clear()
            enterUncertainStateLocked(
                status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                operation = "load_archive",
                message = "Failed decoding '${storageFile.name}': ${t.message ?: t::class.simpleName}",
                nowMs = nowMs
            )
            return@synchronized
        }

        if (!archive.virtualEquityUsd.isFinite() || archive.virtualEquityUsd < 0.0) {
            _openPositions.value = emptyList()
            _closedPositions.value = emptyList()
            openSymbols.clear()
            enterUncertainStateLocked(
                status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                operation = "load_archive",
                message = "Account archive '${storageFile.name}' contains invalid virtualEquityUsd (${archive.virtualEquityUsd})",
                nowMs = nowMs
            )
            return@synchronized
        }

        val ledgerLoad = ledger.ensureLoaded()
        if (ledgerLoad is PersistenceWriteResult.Failure) {
            _openPositions.value = emptyList()
            _closedPositions.value = emptyList()
            openSymbols.clear()
            enterUncertainStateLocked(
                status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                operation = ledgerLoad.operation,
                message = ledgerLoad.message,
                nowMs = nowMs
            )
            return@synchronized
        }

        var safeEquity = archive.virtualEquityUsd
        var safeOpen = archive.openPositions
            .take(MAX_OPEN_POSITIONS)
            .map { pos -> sanitizePosition(pos, isOpenFlag = true) }
        var safeClosed = archive.closedPositions
            .take(MAX_CLOSED_POSITIONS)
            .map { pos -> sanitizePosition(pos, isOpenFlag = false) }
        val loadedPreviousEpochs = archive.previousEpochs

        val openMargins = safeOpen.sumOf { it.marginUsd }
        val expectedOpeningBalance = safeEquity + openMargins
        val resolvedEpoch = archive.accountEpoch ?: run {
            val sourceSha = PaperBotAccountingLedger.sha256Hex(rawText.toByteArray(Charsets.UTF_8))
            if (!readOnly) {
                when (val backupRes = ledger.ensurePreUpgradeBackupIfNeeded(storageFile, nowMs)) {
                    is PaperBotAccountingLedger.PreUpgradeBackupResult.Success -> {
                        preUpgradeBackupMetadata = backupRes.metadata
                    }
                    is PaperBotAccountingLedger.PreUpgradeBackupResult.Failure -> {
                        enterUncertainStateLocked(
                            status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                            operation = "pre_upgrade_backup",
                            message = backupRes.message,
                            nowMs = nowMs
                        )
                        return@synchronized
                    }
                    PaperBotAccountingLedger.PreUpgradeBackupResult.NotApplicable -> Unit
                }
            }
            val epochCreatedAtMs = preUpgradeBackupMetadata?.backedUpAtMs ?: nowMs
            PaperBotAccountEpoch(
                epochId = "epoch_upgraded_${sourceSha.take(12)}",
                openingBalanceUsd = expectedOpeningBalance,
                accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                createdAtMs = epochCreatedAtMs,
                configVersion = PAPERBOT_CONFIG_VERSION,
                reason = "UPGRADE_PRESERVE_EXISTING"
            )
        }

        if (!readOnly && archive.accountEpoch == null) {
            val upgradeAppendRes = ledger.appendEvents(
                listOf(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "evt_open_${resolvedEpoch.epochId}",
                        epochId = resolvedEpoch.epochId,
                        eventType = PaperBotLedgerEventType.ACCOUNT_OPENED,
                        timestampMs = resolvedEpoch.createdAtMs,
                        amountUsd = expectedOpeningBalance,
                        equityDeltaUsd = safeEquity,
                        accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                        sourceEventRef = "upgrade:${preUpgradeBackupMetadata?.sourceSha256 ?: "existing"}"
                    )
                )
            )
            if (upgradeAppendRes is LedgerAppendResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = upgradeAppendRes.operation,
                    message = upgradeAppendRes.message,
                    nowMs = nowMs
                )
                return@synchronized
            }
        }

        // Recover any interrupted settlement batch atomically and idempotently
        when (val pendingRead = ledger.readPendingSettlementResult()) {
            is PendingSettlementReadResult.CorruptOrUnreadable -> {
                if (!readOnly) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.LOAD_FAILED_UNCERTAIN,
                        operation = "load_pending_settlement",
                        message = pendingRead.message,
                        nowMs = nowMs
                    )
                    return@synchronized
                }
            }
            is PendingSettlementReadResult.Present -> if (!readOnly) {
                val pendingBatch = pendingRead.record
                val pendingIds = pendingBatch.entries.map { it.positionId }.toSet()
                val pendingStillOpen = safeOpen.any { it.id in pendingIds }
                val pendingMissingInClosed = pendingBatch.entries.any { entry ->
                    safeClosed.none { it.id == entry.positionId }
                }

                // Ensure ledger & permanent closed history received every settled entry idempotently
                val recoveryEvents = ArrayList<PaperBotAccountingLedger.DraftLedgerEvent>()
                val recoveryPositions = ArrayList<PaperBotPosition>(pendingBatch.entries.size)
                for (entry in pendingBatch.entries) {
                    val closedPos = entry.closedPosition
                    recoveryPositions.add(closedPos)
                    recoveryEvents.addAll(
                        buildSettlementLedgerDrafts(
                            epochId = pendingBatch.epochId,
                            closedPos = closedPos,
                            exitFeeUsd = entry.exitFeeUsd,
                            liquidationFeeUsd = entry.liquidationFeeUsd,
                            creditUsd = entry.creditUsd,
                            timestampMs = closedPos.closedAtMs ?: pendingBatch.createdAtMs
                        )
                    )
                }
                val closedHistRes = ledger.appendClosedPositions(recoveryPositions)
                if (closedHistRes is PersistenceWriteResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = closedHistRes.operation,
                        message = closedHistRes.message,
                        nowMs = nowMs
                    )
                    return@synchronized
                }
                val ledgerRes = ledger.appendEvents(recoveryEvents)
                if (ledgerRes is LedgerAppendResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = ledgerRes.operation,
                        message = ledgerRes.message,
                        nowMs = nowMs
                    )
                    return@synchronized
                }

                if (pendingStillOpen || pendingMissingInClosed) {
                    safeEquity = pendingBatch.expectedPostCreditFreeEquityUsd.coerceAtLeast(0.0)
                    safeOpen = safeOpen.filterNot { it.id in pendingIds }
                    val recoveredClosed = pendingBatch.entries.map { it.closedPosition }
                    safeClosed = (recoveredClosed + safeClosed.filterNot { it.id in pendingIds })
                        .take(MAX_CLOSED_POSITIONS)
                    val persistRes = persistArchiveSnapshotLocked(
                        virtualEquityUsd = safeEquity,
                        openPositions = safeOpen,
                        closedPositions = safeClosed,
                        accountEpoch = resolvedEpoch,
                        previousEpochs = loadedPreviousEpochs
                    )
                    if (persistRes is PersistenceWriteResult.Failure) {
                        // Preserve pending WAL and fail closed; do not publish uncommitted archive recovery
                        enterUncertainStateLocked(
                            status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                            operation = persistRes.operation,
                            message = persistRes.message,
                            nowMs = nowMs
                        )
                        return@synchronized
                    }
                }

                _accountEpoch.value = resolvedEpoch
                previousEpochs = loadedPreviousEpochs
                _virtualEquityUsd.value = safeEquity
                _openPositions.value = safeOpen
                _closedPositions.value = safeClosed
                rebuildOpenSymbolIndex(safeOpen)

                val clearRes = ledger.clearPendingSettlement()
                if (clearRes is PersistenceWriteResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = clearRes.operation,
                        message = clearRes.message,
                        nowMs = nowMs
                    )
                    return@synchronized
                }
                _persistenceStatus.value = PaperBotPersistenceStatus.HEALTHY
                _lastPersistenceFailure.value = null
                return@synchronized
            }
            PendingSettlementReadResult.Absent -> Unit
        }

        _accountEpoch.value = resolvedEpoch
        previousEpochs = loadedPreviousEpochs
        _virtualEquityUsd.value = safeEquity
        _openPositions.value = safeOpen
        _closedPositions.value = safeClosed
        rebuildOpenSymbolIndex(safeOpen)
        _persistenceStatus.value = PaperBotPersistenceStatus.HEALTHY
        _lastPersistenceFailure.value = null
    }

    private fun sanitizePosition(pos: PaperBotPosition, isOpenFlag: Boolean): PaperBotPosition {
        val safeTakerFee = pos.takerFeeRatePct
            .takeIf { it.isFinite() && it >= 0.0 }
            ?: DEFAULT_TAKER_FEE_RATE_PCT
        val safeFeesPaid = pos.feesPaidUsd
            .takeIf { it.isFinite() && it >= 0.0 }
            ?: 0.0
        val safeFundingPaid = pos.fundingPaidUsd
            .takeIf { it.isFinite() }
            ?: 0.0
        val safeNetUsd = pos.netRealizedPnlUsd?.takeIf { it.isFinite() }
        val safeNetPct = pos.netRealizedPnlPct?.takeIf { it.isFinite() }
        return pos.copy(
            leverage = pos.leverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE),
            isolatedMarginOnly = true,
            isOpen = isOpenFlag,
            contradictionScore = pos.contradictionScore.coerceAtLeast(0),
            contradictionStreak = pos.contradictionStreak.coerceAtLeast(0),
            invalidationThreshold = pos.invalidationThreshold.coerceAtLeast(1),
            invalidationConfirmationScans = pos.invalidationConfirmationScans.coerceAtLeast(1),
            maxAdverseExcursionPct = pos.maxAdverseExcursionPct
                .takeIf { it.isFinite() }?.coerceAtMost(0.0) ?: 0.0,
            maxFavorableExcursionPct = pos.maxFavorableExcursionPct
                .takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0,
            entryCount = pos.entryCount.coerceAtLeast(1),
            maxDcaEntries = pos.maxDcaEntries.coerceIn(
                PaperBotAction.MIN_DCA_ENTRIES,
                PaperBotAction.MAX_DCA_ENTRIES
            ),
            minDcaStepPct = (pos.minDcaStepPct.takeIf { it.isFinite() }
                ?: PaperBotAction.DEFAULT_MIN_DCA_STEP_PCT)
                .coerceIn(PaperBotAction.MIN_DCA_STEP_PCT, PaperBotAction.MAX_DCA_STEP_PCT),
            takerFeeRatePct = safeTakerFee,
            feesPaidUsd = safeFeesPaid,
            fundingPaidUsd = safeFundingPaid,
            lastFundingSettledAtMs = pos.lastFundingSettledAtMs.coerceAtLeast(0L),
            maxHoldMinutes = pos.maxHoldMinutes?.takeIf { it > 0 }?.coerceAtMost(PaperBotAction.MAX_HOLD_MINUTES),
            scheduledFundingTimeMs = pos.scheduledFundingTimeMs?.takeIf { it > 0L },
            netRealizedPnlUsd = safeNetUsd,
            netRealizedPnlPct = safeNetPct
        )
    }

    private fun rebuildOpenSymbolIndex(positions: List<PaperBotPosition>) {
        openSymbols.clear()
        for (pos in positions) {
            if (pos.isOpen) {
                openSymbols.add(pos.symbol)
            }
        }
    }

    fun hasOpenPosition(symbol: String): Boolean = symbol in openSymbols

    fun openPosition(
        rule: TelemetryRule,
        action: PaperBotAction,
        currentRow: ScannerRowState,
        triggerObservationId: String? = null,
        marketContext: MarketContextSnapshot? = null
    ): PaperBotPosition? = synchronized(lock) {
        val normalizedSide = action.side.trim().uppercase()
        if (!ensureMutationsAllowedLocked()) {
            recordSkipLocked(
                rule = rule,
                currentRow = currentRow,
                side = normalizedSide,
                reason = _lastSkipReason.value ?: "Blocked mutation (${_persistenceStatus.value})",
                updateLastSkipReason = false
            )
            return@synchronized null
        }

        val rawEntryPrice = currentRow.livePrice
        if (!rawEntryPrice.isFinite() || rawEntryPrice <= 0.0) {
            recordSkipLocked(rule, currentRow, normalizedSide, "invalid entry price ($rawEntryPrice)")
            return@synchronized null
        }

        val safeSide = normalizedSide
        if (safeSide != SIDE_LONG && safeSide != SIDE_SHORT) {
            recordSkipLocked(rule, currentRow, safeSide, "invalid side '${action.side}' (expected LONG or SHORT)")
            return@synchronized null
        }

        val rules = exchangeInfoCache.getRulesOrDefault(currentRow.symbol)
        if (!rules.status.equals(SymbolTradingRules.STATUS_TRADING, ignoreCase = true)) {
            recordSkipLocked(rule, currentRow, safeSide, "contract status ${rules.status} is not TRADING")
            return@synchronized null
        }

        val entryPrice = ExchangeInfoCache.roundPriceToTick(rawEntryPrice, rules.tickSize)
            .takeIf { it.isFinite() && it > 0.0 } ?: rawEntryPrice

        val currentOpen = _openPositions.value
        val activeEpoch = _accountEpoch.value

        // Global (symbol, timeframe) exclusivity with controlled DCA scale-in
        val existing = currentOpen.firstOrNull {
            it.symbol == currentRow.symbol &&
                it.timeframe == currentRow.timeframe
        }
        if (existing != null) {
            if (existing.ruleId != rule.id) {
                recordSkipLocked(rule, currentRow, safeSide, "open position owned by ${existing.ruleName}")
                return@synchronized null
            }
            if (existing.side != safeSide) {
                recordSkipLocked(rule, currentRow, safeSide, "opposite side ${existing.side} position already open")
                return@synchronized null
            }
            val configuredMaxDca = if (disableDca) 1 else action.maxDcaEntries
            val effectiveMaxDcaEntries = minOf(existing.maxDcaEntries, configuredMaxDca)
                .coerceIn(PaperBotAction.MIN_DCA_ENTRIES, PaperBotAction.MAX_DCA_ENTRIES)
            if (existing.entryCount >= effectiveMaxDcaEntries) {
                return@synchronized null
            }
            if (existing.entryPrice <= 0.0) return@synchronized null

            val adverseMovePct = if (safeSide == SIDE_LONG) {
                ((existing.entryPrice - entryPrice) / existing.entryPrice) * 100.0
            } else {
                ((entryPrice - existing.entryPrice) / existing.entryPrice) * 100.0
            }
            val requiredStepPct = maxOf(existing.minDcaStepPct, action.minDcaStepPct)
            if (!adverseMovePct.isFinite() || adverseMovePct < requiredStepPct) {
                return@synchronized null
            }

            val availableFreeEquity = _virtualEquityUsd.value
            if (!availableFreeEquity.isFinite() || availableFreeEquity <= 0.0) {
                recordSkipLocked(rule, currentRow, safeSide, "no free equity available", isDca = true)
                return@synchronized null
            }
            val openEquity = currentOpen.sumOf { (it.marginUsd + it.unrealizedPnlUsd).coerceAtLeast(0.0) }
            val totalAccountEquity = availableFreeEquity + openEquity
            if (!totalAccountEquity.isFinite() || totalAccountEquity <= 0.0) {
                recordSkipLocked(rule, currentRow, safeSide, "invalid account equity ($totalAccountEquity)", isDca = true)
                return@synchronized null
            }

            val safeDcaRiskPct = action.dcaRiskPct.coerceIn(
                PaperBotAction.MIN_POSITION_RISK_PCT,
                PaperBotAction.MAX_POSITION_RISK_PCT
            )
            val addRiskUsd = totalAccountEquity * (safeDcaRiskPct / 100.0)
            val rawAddMargin = addRiskUsd / (existing.stopLossPct / 100.0)
            val perTrancheMaxMargin = (totalAccountEquity * MAX_SINGLE_MARGIN_FRACTION) / effectiveMaxDcaEntries
            val initialTrancheMargin = (existing.marginUsd - existing.dcaEvents.sumOf { it.addedMarginUsd })
                .coerceAtLeast(0.0)
            val maxSinglePositionMargin = (totalAccountEquity * MAX_SINGLE_MARGIN_FRACTION - existing.marginUsd)
                .coerceAtLeast(0.0)
            val desiredAddMarginUsd = rawAddMargin
                .coerceAtMost(perTrancheMaxMargin)
                .coerceAtMost(initialTrancheMargin)
                .coerceAtMost(maxSinglePositionMargin)
            if (!desiredAddMarginUsd.isFinite() || desiredAddMarginUsd <= 0.0) {
                recordSkipLocked(rule, currentRow, safeSide, "computed margin <= 0 ($desiredAddMarginUsd)", isDca = true)
                return@synchronized null
            }
            if (availableFreeEquity + 1e-9 < desiredAddMarginUsd) {
                recordSkipLocked(
                    rule,
                    currentRow,
                    safeSide,
                    "insufficient free cash ($${"%.2f".format(Locale.US, availableFreeEquity)} < $${"%.2f".format(Locale.US, desiredAddMarginUsd)})",
                    isDca = true
                )
                return@synchronized null
            }
            val addMarginUsd = desiredAddMarginUsd

            val dcaSizing = ExchangeInfoCache.validateOrderSizing(
                marginUsd = addMarginUsd,
                leverage = existing.leverage,
                entryPrice = entryPrice,
                rules = rules
            )
            if (!dcaSizing.isValid) {
                recordSkipLocked(rule, currentRow, safeSide, dcaSizing.reason ?: "Order sizing invalid", isDca = true)
                return@synchronized null
            }

            val addNotionalUsd = addMarginUsd * existing.leverage
            val oldQty = existing.notionalUsd / existing.entryPrice
            val addQty = addNotionalUsd / entryPrice
            val totalQty = oldQty + addQty
            if (!totalQty.isFinite() || totalQty <= 0.0) return@synchronized null

            val newNotionalUsd = existing.notionalUsd + addNotionalUsd
            val newMarginUsd = existing.marginUsd + addMarginUsd
            val newAvgEntry = newNotionalUsd / totalQty
            val (newStopLossPrice, newTakeProfitPrice) = snapTargetsToTick(
                anchorPrice = newAvgEntry,
                side = safeSide,
                slPct = existing.stopLossPct,
                tpPct = existing.takeProfitPct,
                tickSize = rules.tickSize
            )
            val addFeeUsd = addNotionalUsd * (existing.takerFeeRatePct / 100.0)
            val dcaTs = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
            val nextEntryCount = existing.entryCount + 1
            val newDcaEvent = PaperBotDcaEvent(
                trancheNumber = nextEntryCount,
                timestampMs = dcaTs,
                price = entryPrice,
                addedMarginUsd = addMarginUsd,
                addedNotionalUsd = addNotionalUsd,
                feePaidUsd = addFeeUsd,
                newAvgEntryPrice = newAvgEntry
            )

            val mergedDraft = existing.copy(
                marginUsd = newMarginUsd,
                notionalUsd = newNotionalUsd,
                entryPrice = newAvgEntry,
                currentPrice = entryPrice,
                stopLossPrice = newStopLossPrice,
                takeProfitPrice = newTakeProfitPrice,
                entryCount = nextEntryCount,
                contradictionStreak = 0,
                feesPaidUsd = existing.feesPaidUsd + addFeeUsd,
                dcaEvents = existing.dcaEvents + newDcaEvent
            )
            val (roePct, pnlUsd) = computeIsolatedPnl(mergedDraft, entryPrice)
            val mergedPosition = mergedDraft.copy(
                unrealizedPnlPct = roePct,
                unrealizedPnlUsd = pnlUsd,
                maxAdverseExcursionPct = minOf(existing.maxAdverseExcursionPct, roePct),
                maxFavorableExcursionPct = maxOf(existing.maxFavorableExcursionPct, roePct)
            )

            val nextFreeEquity = (availableFreeEquity - addMarginUsd).coerceAtLeast(0.0)
            val updatedOpen = currentOpen.map { if (it.id == existing.id) mergedPosition else it }

            if (!readOnly) {
                val epochForEvent = existing.accountEpochId ?: activeEpoch.epochId
                val drafts = mutableListOf(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "evt_dca_${existing.id}_$nextEntryCount",
                        epochId = epochForEvent,
                        eventType = PaperBotLedgerEventType.DCA_MARGIN_ADDED,
                        positionId = existing.id,
                        symbol = existing.symbol,
                        timestampMs = dcaTs,
                        amountUsd = addMarginUsd,
                        equityDeltaUsd = -addMarginUsd,
                        accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                        sourceEventRef = "dca_tranche:$nextEntryCount|rule:${rule.id}"
                    )
                )
                if (addFeeUsd > 0.0) {
                    drafts.add(
                        PaperBotAccountingLedger.DraftLedgerEvent(
                            eventId = "evt_fee_dca_${existing.id}_$nextEntryCount",
                            epochId = epochForEvent,
                            eventType = PaperBotLedgerEventType.FEE_CHARGED,
                            positionId = existing.id,
                            symbol = existing.symbol,
                            timestampMs = dcaTs,
                            amountUsd = addFeeUsd,
                            equityDeltaUsd = 0.0,
                            accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                            sourceEventRef = "dca_taker_fee:$nextEntryCount"
                        )
                    )
                }
                val appendRes = ledger.appendEvents(drafts)
                if (appendRes is LedgerAppendResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = appendRes.operation,
                        message = appendRes.message,
                        nowMs = dcaTs
                    )
                    return@synchronized null
                }
                val archiveRes = persistArchiveSnapshotLocked(
                    virtualEquityUsd = nextFreeEquity,
                    openPositions = updatedOpen,
                    closedPositions = _closedPositions.value,
                    accountEpoch = activeEpoch,
                    previousEpochs = previousEpochs
                )
                if (archiveRes is PersistenceWriteResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = archiveRes.operation,
                        message = archiveRes.message,
                        nowMs = dcaTs
                    )
                    return@synchronized null
                }
            }

            _virtualEquityUsd.value = nextFreeEquity
            _lastSkipReason.value = null
            _openPositions.value = updatedOpen
            rebuildOpenSymbolIndex(updatedOpen)
            return@synchronized mergedPosition
        }

        val effectiveConcurrencyCap = maxConcurrentPositions.coerceIn(1, MAX_OPEN_POSITIONS)
        if (currentOpen.size >= effectiveConcurrencyCap) {
            recordSkipLocked(rule, currentRow, safeSide, "max concurrent positions reached ($effectiveConcurrencyCap)")
            return@synchronized null
        }
        val effectivePerRuleCap = maxOpenPositionsPerRule.coerceIn(0, MAX_OPEN_POSITIONS)
        if (effectivePerRuleCap > 0 && currentOpen.count { it.ruleId == rule.id } >= effectivePerRuleCap) {
            recordSkipLocked(rule, currentRow, safeSide, "rule '${rule.name}' reached max $effectivePerRuleCap open positions")
            return@synchronized null
        }

        val availableFreeEquity = _virtualEquityUsd.value
        if (!availableFreeEquity.isFinite() || availableFreeEquity <= 0.0) {
            recordSkipLocked(rule, currentRow, safeSide, "no free equity available")
            return@synchronized null
        }
        val openEquity = currentOpen.sumOf { (it.marginUsd + it.unrealizedPnlUsd).coerceAtLeast(0.0) }
        val totalAccountEquity = availableFreeEquity + openEquity
        if (!totalAccountEquity.isFinite() || totalAccountEquity <= 0.0) {
            recordSkipLocked(rule, currentRow, safeSide, "invalid account equity ($totalAccountEquity)")
            return@synchronized null
        }

        val safeLeverage = action.maxLeverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE)
        val safeSlPct = action.stopLossPct.coerceIn(PaperBotAction.MIN_SL_PCT, PaperBotAction.MAX_SL_PCT)
        val safeTpPct = action.takeProfitPct.coerceAtLeast(PaperBotAction.MIN_TP_PCT)
        val effectiveMaxDcaEntries = if (disableDca) {
            1
        } else {
            action.maxDcaEntries.coerceIn(
                PaperBotAction.MIN_DCA_ENTRIES,
                PaperBotAction.MAX_DCA_ENTRIES
            )
        }
        val rawRiskPct = if (effectiveMaxDcaEntries > 1) action.dcaRiskPct else action.positionRiskPct
        val safeRiskPct = rawRiskPct.coerceIn(
            PaperBotAction.MIN_POSITION_RISK_PCT,
            PaperBotAction.MAX_POSITION_RISK_PCT
        )

        val riskUsd = totalAccountEquity * (safeRiskPct / 100.0)
        val rawMargin = riskUsd / (safeSlPct / 100.0)
        val perTrancheMaxMargin = (totalAccountEquity * MAX_SINGLE_MARGIN_FRACTION) / effectiveMaxDcaEntries
        val desiredMarginUsd = rawMargin.coerceAtMost(perTrancheMaxMargin)
        if (!desiredMarginUsd.isFinite() || desiredMarginUsd <= 0.0) {
            recordSkipLocked(rule, currentRow, safeSide, "computed margin <= 0 ($desiredMarginUsd)")
            return@synchronized null
        }
        if (availableFreeEquity + 1e-9 < desiredMarginUsd) {
            recordSkipLocked(
                rule,
                currentRow,
                safeSide,
                "insufficient free cash ($${"%.2f".format(Locale.US, availableFreeEquity)} < $${"%.2f".format(Locale.US, desiredMarginUsd)} full tranche)"
            )
            return@synchronized null
        }
        val marginUsd = desiredMarginUsd

        val sizingCheck = ExchangeInfoCache.validateOrderSizing(
            marginUsd = marginUsd,
            leverage = safeLeverage,
            entryPrice = entryPrice,
            rules = rules
        )
        if (!sizingCheck.isValid) {
            recordSkipLocked(rule, currentRow, safeSide, sizingCheck.reason ?: "Order sizing invalid")
            return@synchronized null
        }

        val notionalUsd = marginUsd * safeLeverage
        val (stopLossPrice, takeProfitPrice) = snapTargetsToTick(
            anchorPrice = entryPrice,
            side = safeSide,
            slPct = safeSlPct,
            tpPct = safeTpPct,
            tickSize = rules.tickSize
        )
        val entryFeeUsd = notionalUsd * (DEFAULT_TAKER_FEE_RATE_PCT / 100.0)

        val entryThesis = EntryThesis(
            stage = currentRow.confirmedStage,
            flowRegime = currentRow.card7.activeRegime,
            warningFlags = currentRow.warningFlags.toSet(),
            leveragedStandoff = currentRow.card8.isLeveragedStandoff,
            aPlusLong = currentRow.isAPlusLongSignal,
            aPlusShort = currentRow.isAPlusShortSignal
        )
        val triggerTelemetry = PaperBotTriggerTelemetry(
            struct = currentRow.card8.structuralDirectionScore,
            tact = currentRow.card8.tacticalDirectionScore,
            inv = currentRow.card8.inventoryScore,
            crowd = currentRow.card8.crowdingRiskScore,
            trade = currentRow.card8.tradeabilityScore,
            oiDeltaPct = currentRow.card6.oiDeltaPercent,
            oi20bPct = currentRow.card6.oiDelta20Pct,
            effortRatio = currentRow.card7.debugState.effortRatio,
            volScale = currentRow.valtState.volScaleFactor,
            change24hPct = currentRow.priceChange24hPct,
            smpeRatio = currentRow.card3.capitalRatio,
            deltaPct = currentRow.card7.deltaPct,
            closedDeltaPct = currentRow.closedDeltaPct?.takeIf { it.isFinite() },
            buySharePct = currentRow.card7.buySharePct.takeIf { it.isFinite() },
            sellSharePct = currentRow.card7.sellSharePct.takeIf { it.isFinite() },
            fundingRatePct = currentRow.card6.fundingRatePct,
            markIndexBasisPct = currentRow.card6.markIndexBasisPct,
            globalLsRatio = currentRow.card8.breakdown.globalLsRatio,
            leverageScore = currentRow.card6.leverageScore,
            confirmedBearSubStage = currentRow.confirmedBearSubStage.name,
            consensusState = currentRow.card8.consensusState,
            intentState = currentRow.card8.intentState,
            tradeabilityTier = currentRow.card8.tradeabilityTier,
            isDeadMarket = currentRow.valtState.isDeadMarket,
            isChoppy = currentRow.isChoppy,
            isLeveragedStandoff = currentRow.card8.isLeveragedStandoff ||
                WarningFlag.LEVERAGED_STANDOFF in currentRow.warningFlags,
            isSqueezeRisk = WarningFlag.SQUEEZE_RISK in currentRow.warningFlags,
            isLongTrap = WarningFlag.LONG_TRAP in currentRow.warningFlags,
            isShortTrap = currentRow.card8.consensusState == "SHORT TRAP" ||
                currentRow.card7.activeRegime == "SHORT TRAP",
            latestRawMovePct = currentRow.valtState.latestRawMovePct,
            rawIntensityYardstick = currentRow.valtState.rawIntensityYardstick
        )

        val signalTs = currentRow.updatedAtMs.takeIf { it > 0L }
        val openedAt = signalTs ?: System.currentTimeMillis()
        val position = PaperBotPosition(
            id = "bot_${openedAt}_${idCounter.getAndIncrement()}",
            ruleId = rule.id,
            ruleName = rule.name,
            symbol = currentRow.symbol,
            timeframe = currentRow.timeframe,
            side = safeSide,
            leverage = safeLeverage,
            isolatedMarginOnly = true,
            marginUsd = marginUsd,
            notionalUsd = notionalUsd,
            entryPrice = entryPrice,
            currentPrice = entryPrice,
            stopLossPct = safeSlPct,
            takeProfitPct = safeTpPct,
            stopLossPrice = stopLossPrice,
            takeProfitPrice = takeProfitPrice,
            unrealizedPnlPct = 0.0,
            unrealizedPnlUsd = 0.0,
            openedAtMs = openedAt,
            isOpen = true,
            entryThesis = entryThesis,
            contradictionScore = 0,
            contradictionStreak = 0,
            exitOnContradictoryFlags = action.exitOnContradictoryFlags,
            exitConditions = action.exitConditions,
            invalidationThreshold = action.invalidationThreshold.coerceAtLeast(1),
            invalidationConfirmationScans = action.invalidationConfirmationScans.coerceAtLeast(1),
            entryCount = 1,
            maxDcaEntries = effectiveMaxDcaEntries,
            minDcaStepPct = action.minDcaStepPct,
            takerFeeRatePct = DEFAULT_TAKER_FEE_RATE_PCT,
            feesPaidUsd = entryFeeUsd,
            fundingPaidUsd = 0.0,
            lastFundingSettledAtMs = openedAt,
            accountEpochId = activeEpoch.epochId,
            accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
            paperBotConfigVersion = PAPERBOT_CONFIG_VERSION,
            triggerObservationId = triggerObservationId?.takeIf { it.isNotBlank() },
            signalTimestampMs = signalTs,
            triggerOiRegime = currentRow.card6.activeRegime,
            triggerTelemetry = triggerTelemetry,
            triggerMarketContext = marketContext,
            dcaEvents = emptyList(),
            maxHoldMinutes = action.maxHoldMinutes
        )

        val nextFreeEquity = (availableFreeEquity - marginUsd).coerceAtLeast(0.0)
        val updatedOpen = (listOf(position) + currentOpen).take(MAX_OPEN_POSITIONS)

        if (!readOnly) {
            val drafts = mutableListOf(
                PaperBotAccountingLedger.DraftLedgerEvent(
                    eventId = "evt_reserve_${position.id}",
                    epochId = activeEpoch.epochId,
                    eventType = PaperBotLedgerEventType.MARGIN_RESERVED,
                    positionId = position.id,
                    symbol = position.symbol,
                    timestampMs = openedAt,
                    amountUsd = marginUsd,
                    equityDeltaUsd = -marginUsd,
                    accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                    sourceEventRef = "rule:${rule.id}|obs:${position.triggerObservationId ?: "none"}"
                )
            )
            if (entryFeeUsd > 0.0) {
                drafts.add(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "evt_fee_entry_${position.id}",
                        epochId = activeEpoch.epochId,
                        eventType = PaperBotLedgerEventType.FEE_CHARGED,
                        positionId = position.id,
                        symbol = position.symbol,
                        timestampMs = openedAt,
                        amountUsd = entryFeeUsd,
                        equityDeltaUsd = 0.0,
                        accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                        sourceEventRef = "entry_taker_fee:${position.id}"
                    )
                )
            }
            val appendRes = ledger.appendEvents(drafts)
            if (appendRes is LedgerAppendResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = appendRes.operation,
                    message = appendRes.message,
                    nowMs = openedAt
                )
                return@synchronized null
            }
            val archiveRes = persistArchiveSnapshotLocked(
                virtualEquityUsd = nextFreeEquity,
                openPositions = updatedOpen,
                closedPositions = _closedPositions.value,
                accountEpoch = activeEpoch,
                previousEpochs = previousEpochs
            )
            if (archiveRes is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = archiveRes.operation,
                    message = archiveRes.message,
                    nowMs = openedAt
                )
                return@synchronized null
            }
        }

        _virtualEquityUsd.value = nextFreeEquity
        _lastSkipReason.value = null
        _openPositions.value = updatedOpen
        rebuildOpenSymbolIndex(updatedOpen)
        position
    }

    fun computeContradictionScore(position: PaperBotPosition, row: ScannerRowState): Int {
        val thesis = position.entryThesis
        val currentStage = row.confirmedStage
        val currentFlow = row.card7.activeRegime
        val currentFlags = row.warningFlags
        val standoffNow = row.card8.isLeveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in currentFlags
        val standoffAtEntry = thesis.leveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in thesis.warningFlags

        var score = 0
        if (position.side == SIDE_LONG) {
            if (row.isAPlusShortSignal && !thesis.aPlusShort) {
                score += 50
            }
            if (currentStage in BEAR_CONTRADICTION_STAGES && thesis.stage != currentStage) {
                score += 50
            }
            if (currentStage == "DISTRIBUTION" && thesis.stage != "DISTRIBUTION") {
                score += 30
            }
            if (currentStage == "BULL EXHAUSTION" && thesis.stage != "BULL EXHAUSTION") {
                score += 30
            }
            if (standoffNow && !standoffAtEntry) {
                score += 25
            }
            if (currentFlow == "LONG TRAP" && thesis.flowRegime != "LONG TRAP") {
                score += 25
            }
            if (currentFlow == "EXPANSIVE SELLING" && thesis.flowRegime != "EXPANSIVE SELLING") {
                score += 20
            }
            if (currentFlow == "THIN-BID DROP" && thesis.flowRegime != "THIN-BID DROP") {
                score += 20
            }
            if (WarningFlag.LONG_TRAP in currentFlags && WarningFlag.LONG_TRAP !in thesis.warningFlags) {
                score += 20
            }
        } else if (position.side == SIDE_SHORT) {
            if (row.isAPlusLongSignal && !thesis.aPlusLong) {
                score += 50
            }
            if (currentStage in BULL_CONTRADICTION_STAGES && thesis.stage != currentStage) {
                score += 50
            }
            if (WarningFlag.SQUEEZE_RISK in currentFlags && WarningFlag.SQUEEZE_RISK !in thesis.warningFlags) {
                score += 25
            }
            if (standoffNow && !standoffAtEntry) {
                score += 25
            }
            if (currentFlow == "SHORT TRAP" && thesis.flowRegime != "SHORT TRAP") {
                score += 25
            }
            if (currentFlow == "EXPANSIVE BUYING" && thesis.flowRegime != "EXPANSIVE BUYING") {
                score += 20
            }
            if (currentFlow == "ASK ABSORPTION" && thesis.flowRegime != "ASK ABSORPTION") {
                score += 20
            }
        }
        return score
    }

    fun evaluateScanCycleForRow(
        row: ScannerRowState,
        historySnapshots: List<ScannerRowState> = listOf(row),
        rules: List<TelemetryRule> = emptyList(),
        ruleEvaluator: RuleEvaluator = RuleEvaluator(),
        nowMs: Long = if (row.updatedAtMs > 0L) row.updatedAtMs else System.currentTimeMillis(),
        lastFundingRate: Double? = null,
        nextFundingTimeMs: Long? = null
    ): Int = synchronized(lock) {
        if (!ensureMutationsAllowedLocked()) return@synchronized 0

        val currentOpen = _openPositions.value
        if (currentOpen.none { it.symbol == row.symbol && it.timeframe == row.timeframe }) {
            return@synchronized 0
        }

        val effectiveHistory = if (historySnapshots.isNotEmpty()) historySnapshots else listOf(row)
        val rulesById = rules.associateBy { it.id }

        val remainingOpen = ArrayList<PaperBotPosition>(currentOpen.size)
        val settlementOutcomes = ArrayList<SettlementOutcome>()
        var anyStateChanged = false

        for (pos in currentOpen) {
            if (pos.symbol != row.symbol || pos.timeframe != row.timeframe) {
                remainingOpen.add(pos)
                continue
            }

            val fundingOutcome = settleFundingIfDue(
                pos = pos,
                nowMs = nowMs,
                lastFundingRate = lastFundingRate,
                nextFundingTimeMs = nextFundingTimeMs
            )
            if (fundingOutcome.failure != null) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = fundingOutcome.failure.operation,
                    message = fundingOutcome.failure.message,
                    nowMs = nowMs
                )
                return@synchronized 0
            }
            val settledPos = fundingOutcome.position
            if (fundingOutcome.fundingSettled || settledPos.scheduledFundingTimeMs != pos.scheduledFundingTimeMs) {
                anyStateChanged = true
            }

            val ruleActions = rulesById[settledPos.ruleId]?.actions?.filterIsInstance<PaperBotAction>().orEmpty()
            val matchingAction = ruleActions.firstOrNull { it.side == settledPos.side } ?: ruleActions.firstOrNull()

            val exitConditions = matchingAction?.exitConditions ?: settledPos.exitConditions
            val exitOnContradictoryFlags = matchingAction?.exitOnContradictoryFlags ?: settledPos.exitOnContradictoryFlags
            val threshold = (matchingAction?.invalidationThreshold ?: settledPos.invalidationThreshold).coerceAtLeast(1)
            val confirmationScans = (matchingAction?.invalidationConfirmationScans ?: settledPos.invalidationConfirmationScans)
                .coerceAtLeast(1)
            val effectiveMaxHoldMinutes = matchingAction?.maxHoldMinutes ?: settledPos.maxHoldMinutes

            val exitPrice = row.livePrice.takeIf { it.isFinite() && it > 0.0 }
                ?: settledPos.currentPrice.takeIf { it.isFinite() && it > 0.0 }
                ?: settledPos.entryPrice
            val (roePct, pnlUsd) = computeIsolatedPnl(settledPos, exitPrice)
            val updatedMae = minOf(settledPos.maxAdverseExcursionPct, roePct)
            val updatedMfe = maxOf(settledPos.maxFavorableExcursionPct, roePct)

            val triggerReason = evaluateTriggerReason(settledPos, exitPrice, roePct)
            val hasExitConditions = exitConditions != null &&
                (exitConditions.all.isNotEmpty() || exitConditions.any.isNotEmpty())
            val maxHoldReached = effectiveMaxHoldMinutes != null &&
                effectiveMaxHoldMinutes > 0 &&
                (nowMs - settledPos.openedAtMs) >= effectiveMaxHoldMinutes * 60_000L

            if (triggerReason != null) {
                settlementOutcomes.add(
                    settleClosedPosition(
                        pos = settledPos,
                        exitPrice = exitPrice,
                        exitReason = triggerReason,
                        closedAtMs = nowMs,
                        grossRoePct = roePct,
                        grossPnlUsd = pnlUsd,
                        updatedMae = updatedMae,
                        updatedMfe = updatedMfe
                    )
                )
                anyStateChanged = true
            } else if (maxHoldReached) {
                settlementOutcomes.add(
                    settleClosedPosition(
                        pos = settledPos,
                        exitPrice = exitPrice,
                        exitReason = REASON_MAX_HOLD,
                        closedAtMs = nowMs,
                        grossRoePct = roePct,
                        grossPnlUsd = pnlUsd,
                        updatedMae = updatedMae,
                        updatedMfe = updatedMfe
                    )
                )
                anyStateChanged = true
            } else if (hasExitConditions && ruleEvaluator.evaluateConditions(exitConditions, effectiveHistory)) {
                settlementOutcomes.add(
                    settleClosedPosition(
                        pos = settledPos,
                        exitPrice = exitPrice,
                        exitReason = REASON_RULE_EXIT,
                        closedAtMs = nowMs,
                        grossRoePct = roePct,
                        grossPnlUsd = pnlUsd,
                        updatedMae = updatedMae,
                        updatedMfe = updatedMfe
                    )
                )
                anyStateChanged = true
            } else if (exitOnContradictoryFlags) {
                val score = computeContradictionScore(settledPos, row)
                val nextStreak = if (score >= threshold) settledPos.contradictionStreak + 1 else 0

                if (nextStreak >= confirmationScans) {
                    settlementOutcomes.add(
                        settleClosedPosition(
                            pos = settledPos,
                            exitPrice = exitPrice,
                            exitReason = REASON_SIGNAL_INVALIDATED,
                            closedAtMs = nowMs,
                            grossRoePct = roePct,
                            grossPnlUsd = pnlUsd,
                            updatedMae = updatedMae,
                            updatedMfe = updatedMfe,
                            contradictionScore = score,
                            contradictionStreak = nextStreak
                        )
                    )
                    anyStateChanged = true
                } else {
                    if (settledPos.contradictionScore != score ||
                        settledPos.contradictionStreak != nextStreak ||
                        settledPos.currentPrice != exitPrice ||
                        updatedMae != settledPos.maxAdverseExcursionPct ||
                        updatedMfe != settledPos.maxFavorableExcursionPct
                    ) {
                        anyStateChanged = true
                    }
                    remainingOpen.add(
                        settledPos.copy(
                            currentPrice = exitPrice,
                            unrealizedPnlPct = roePct,
                            unrealizedPnlUsd = pnlUsd,
                            contradictionScore = score,
                            contradictionStreak = nextStreak,
                            maxAdverseExcursionPct = updatedMae,
                            maxFavorableExcursionPct = updatedMfe
                        )
                    )
                }
            } else {
                if (settledPos.contradictionScore != 0 ||
                    settledPos.contradictionStreak != 0 ||
                    settledPos.currentPrice != exitPrice ||
                    updatedMae != settledPos.maxAdverseExcursionPct ||
                    updatedMfe != settledPos.maxFavorableExcursionPct
                ) {
                    anyStateChanged = true
                }
                remainingOpen.add(
                    settledPos.copy(
                        currentPrice = exitPrice,
                        unrealizedPnlPct = roePct,
                        unrealizedPnlUsd = pnlUsd,
                        contradictionScore = 0,
                        contradictionStreak = 0,
                        maxAdverseExcursionPct = updatedMae,
                        maxFavorableExcursionPct = updatedMfe
                    )
                )
            }
        }

        if (settlementOutcomes.isNotEmpty()) {
            val committed = commitSettlementBatch(
                outcomes = settlementOutcomes,
                remainingOpen = remainingOpen,
                nowMs = nowMs
            )
            return@synchronized if (committed) settlementOutcomes.size else 0
        } else if (anyStateChanged) {
            if (!readOnly) {
                val archiveRes = persistArchiveSnapshotLocked(
                    virtualEquityUsd = _virtualEquityUsd.value,
                    openPositions = remainingOpen,
                    closedPositions = _closedPositions.value,
                    accountEpoch = _accountEpoch.value,
                    previousEpochs = previousEpochs
                )
                if (archiveRes is PersistenceWriteResult.Failure) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = archiveRes.operation,
                        message = archiveRes.message,
                        nowMs = nowMs
                    )
                    return@synchronized 0
                }
            }
            _openPositions.value = remainingOpen
        }

        0
    }

    fun onLivePriceTick(
        symbol: String,
        livePrice: Double,
        nowMs: Long = System.currentTimeMillis(),
        lastFundingRate: Double? = null,
        nextFundingTimeMs: Long? = null
    ): Int {
        if (!livePrice.isFinite() || livePrice <= 0.0 || !hasOpenPosition(symbol)) return 0

        return synchronized(lock) {
            if (!ensureMutationsAllowedLocked()) return@synchronized 0
            if (!hasOpenPosition(symbol)) return@synchronized 0

            val currentOpen = _openPositions.value
            val remainingOpen = ArrayList<PaperBotPosition>(currentOpen.size)
            val settlementOutcomes = ArrayList<SettlementOutcome>()
            var anyPriceChanged = false
            var anyFundingChanged = false

            for (pos in currentOpen) {
                if (pos.symbol != symbol) {
                    remainingOpen.add(pos)
                    continue
                }

                val fundingOutcome = settleFundingIfDue(
                    pos = pos,
                    nowMs = nowMs,
                    lastFundingRate = lastFundingRate,
                    nextFundingTimeMs = nextFundingTimeMs
                )
                if (fundingOutcome.failure != null) {
                    enterUncertainStateLocked(
                        status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                        operation = fundingOutcome.failure.operation,
                        message = fundingOutcome.failure.message,
                        nowMs = nowMs
                    )
                    return@synchronized 0
                }
                val settledPos = fundingOutcome.position
                if (fundingOutcome.fundingSettled) anyFundingChanged = true
                if (settledPos.scheduledFundingTimeMs != pos.scheduledFundingTimeMs) {
                    anyPriceChanged = true
                }

                val (roePct, pnlUsd) = computeIsolatedPnl(settledPos, livePrice)
                val updatedMae = minOf(settledPos.maxAdverseExcursionPct, roePct)
                val updatedMfe = maxOf(settledPos.maxFavorableExcursionPct, roePct)
                val maxHoldReached = settledPos.maxHoldMinutes?.let { mins ->
                    mins > 0 && (nowMs - settledPos.openedAtMs) >= mins * 60_000L
                } == true
                val triggerReason = evaluateTriggerReason(settledPos, livePrice, roePct)
                    ?: if (maxHoldReached) REASON_MAX_HOLD else null
                if (triggerReason != null) {
                    settlementOutcomes.add(
                        settleClosedPosition(
                            pos = settledPos,
                            exitPrice = livePrice,
                            exitReason = triggerReason,
                            closedAtMs = nowMs,
                            grossRoePct = roePct,
                            grossPnlUsd = pnlUsd,
                            updatedMae = updatedMae,
                            updatedMfe = updatedMfe
                        )
                    )
                    anyPriceChanged = true
                } else {
                    if (settledPos.currentPrice != livePrice ||
                        updatedMae != settledPos.maxAdverseExcursionPct ||
                        updatedMfe != settledPos.maxFavorableExcursionPct
                    ) {
                        anyPriceChanged = true
                    }
                    remainingOpen.add(
                        settledPos.copy(
                            currentPrice = livePrice,
                            unrealizedPnlPct = roePct,
                            unrealizedPnlUsd = pnlUsd,
                            maxAdverseExcursionPct = updatedMae,
                            maxFavorableExcursionPct = updatedMfe
                        )
                    )
                }
            }

            if (settlementOutcomes.isNotEmpty()) {
                val committed = commitSettlementBatch(
                    outcomes = settlementOutcomes,
                    remainingOpen = remainingOpen,
                    nowMs = nowMs
                )
                return@synchronized if (committed) settlementOutcomes.size else 0
            } else if (anyFundingChanged) {
                if (!readOnly) {
                    val archiveRes = persistArchiveSnapshotLocked(
                        virtualEquityUsd = _virtualEquityUsd.value,
                        openPositions = remainingOpen,
                        closedPositions = _closedPositions.value,
                        accountEpoch = _accountEpoch.value,
                        previousEpochs = previousEpochs
                    )
                    if (archiveRes is PersistenceWriteResult.Failure) {
                        enterUncertainStateLocked(
                            status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                            operation = archiveRes.operation,
                            message = archiveRes.message,
                            nowMs = nowMs
                        )
                        return@synchronized 0
                    }
                }
                _openPositions.value = remainingOpen
            } else if (anyPriceChanged) {
                _openPositions.value = remainingOpen
            }

            0
        }
    }

    fun closePositionManually(
        positionId: String,
        nowMs: Long = System.currentTimeMillis(),
        lastFundingRate: Double? = null,
        nextFundingTimeMs: Long? = null
    ): PaperBotPosition? = synchronized(lock) {
        if (!ensureMutationsAllowedLocked()) return@synchronized null

        val currentOpen = _openPositions.value
        val target = currentOpen.firstOrNull { it.id == positionId } ?: return@synchronized null

        val fundingOutcome = settleFundingIfDue(
            pos = target,
            nowMs = nowMs,
            lastFundingRate = lastFundingRate,
            nextFundingTimeMs = nextFundingTimeMs
        )
        if (fundingOutcome.failure != null) {
            enterUncertainStateLocked(
                status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                operation = fundingOutcome.failure.operation,
                message = fundingOutcome.failure.message,
                nowMs = nowMs
            )
            return@synchronized null
        }
        val settledTarget = fundingOutcome.position
        val exitPrice = settledTarget.currentPrice.takeIf { it.isFinite() && it > 0.0 } ?: settledTarget.entryPrice
        val (roePct, pnlUsd) = computeIsolatedPnl(settledTarget, exitPrice)
        val updatedMae = minOf(settledTarget.maxAdverseExcursionPct, roePct)
        val updatedMfe = maxOf(settledTarget.maxFavorableExcursionPct, roePct)
        val outcome = settleClosedPosition(
            pos = settledTarget,
            exitPrice = exitPrice,
            exitReason = REASON_MANUAL_CLOSE,
            closedAtMs = nowMs,
            grossRoePct = roePct,
            grossPnlUsd = pnlUsd,
            updatedMae = updatedMae,
            updatedMfe = updatedMfe
        )

        val remainingOpen = currentOpen.filterNot { it.id == positionId }
        val committed = commitSettlementBatch(
            outcomes = listOf(outcome),
            remainingOpen = remainingOpen,
            nowMs = nowMs
        )
        if (committed) outcome.closedPosition else null
    }

    fun exportClosedPositionsCsv(includeAllEpochs: Boolean = false): String = synchronized(lock) {
        val allClosed = readAllClosedPositionsInternal(includeAllEpochs = includeAllEpochs)
        val sb = StringBuilder()
        sb.appendLine(
            "id,ruleId,ruleName,symbol,timeframe,side,leverage,marginUsd,entryPrice,exitPrice," +
                "exitReason,realizedPnlPct,realizedPnlUsd,maxAdverseExcursionPct,maxFavorableExcursionPct," +
                "contradictionScore,contradictionStreak,invalidationThreshold,invalidationConfirmationScans," +
                "openedAtMs,closedAtMs,entryCount,feesPaidUsd,fundingPaidUsd,netRealizedPnlPct," +
                "finalNotionalUsd,netRealizedPnlUsd,dcaEventsJson,accountingMethodologyVersion," +
                "accountEpochId,triggerObservationId,signalTimestampMs,triggerStage," +
                "triggerOiRegime,triggerFlowRegime,paperBotConfigVersion,exportSchemaVersion"
        )
        for (pos in allClosed) {
            val computedNetUsd = pos.netRealizedPnlUsd ?: pos.realizedPnlUsd?.let { gross ->
                if (pos.marginUsd > 0.0) {
                    (gross - pos.feesPaidUsd - pos.fundingPaidUsd).coerceAtLeast(-pos.marginUsd)
                } else {
                    0.0
                }
            }
            val computedNetPct = pos.netRealizedPnlPct ?: computedNetUsd?.let { netUsd ->
                if (pos.marginUsd > 0.0) (netUsd / pos.marginUsd) * 100.0 else 0.0
            }
            val dcaJson = if (pos.dcaEvents.isNotEmpty()) {
                RuleJson.json.encodeToString(pos.dcaEvents)
            } else {
                ""
            }
            sb.append(csvCell(pos.id)).append(',')
            sb.append(csvCell(pos.ruleId)).append(',')
            sb.append(csvCell(pos.ruleName)).append(',')
            sb.append(csvCell(pos.symbol)).append(',')
            sb.append(csvCell(pos.timeframe)).append(',')
            sb.append(csvCell(pos.side)).append(',')
            sb.append(pos.leverage).append(',')
            sb.append("%.4f".format(Locale.US, pos.marginUsd)).append(',')
            sb.append(formatNum(pos.entryPrice)).append(',')
            sb.append(pos.exitPrice?.let { formatNum(it) } ?: "").append(',')
            sb.append(csvCell(pos.exitReason ?: "")).append(',')
            sb.append(pos.realizedPnlPct?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
            sb.append(pos.realizedPnlUsd?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
            sb.append("%.4f".format(Locale.US, pos.maxAdverseExcursionPct)).append(',')
            sb.append("%.4f".format(Locale.US, pos.maxFavorableExcursionPct)).append(',')
            sb.append(pos.contradictionScore).append(',')
            sb.append(pos.contradictionStreak).append(',')
            sb.append(pos.invalidationThreshold).append(',')
            sb.append(pos.invalidationConfirmationScans).append(',')
            sb.append(pos.openedAtMs).append(',')
            sb.append(pos.closedAtMs?.toString() ?: "").append(',')
            sb.append(pos.entryCount).append(',')
            sb.append("%.4f".format(Locale.US, pos.feesPaidUsd)).append(',')
            sb.append("%.4f".format(Locale.US, pos.fundingPaidUsd)).append(',')
            sb.append(computedNetPct?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
            sb.append("%.4f".format(Locale.US, pos.notionalUsd)).append(',')
            sb.append(computedNetUsd?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
            sb.append(csvCell(dcaJson)).append(',')
            sb.append(csvCell(pos.accountingMethodologyVersion ?: "")).append(',')
            sb.append(csvCell(pos.accountEpochId ?: "")).append(',')
            sb.append(csvCell(pos.triggerObservationId ?: "")).append(',')
            sb.append(pos.signalTimestampMs?.toString() ?: "").append(',')
            sb.append(csvCell(pos.entryThesis.stage ?: "")).append(',')
            sb.append(csvCell(pos.triggerOiRegime ?: "")).append(',')
            sb.append(csvCell(pos.entryThesis.flowRegime ?: "")).append(',')
            sb.append(csvCell(pos.paperBotConfigVersion ?: "")).append(',')
            sb.append(BOT_TRADES_CSV_SCHEMA_VERSION)
            sb.appendLine()
        }
        sb.toString()
    }

    fun exportArchiveJson(includeAllClosedEpochs: Boolean = false): String = synchronized(lock) {
        RuleJson.json.encodeToString(
            PaperBotArchive(
                virtualEquityUsd = _virtualEquityUsd.value,
                openPositions = _openPositions.value,
                closedPositions = readAllClosedPositionsInternal(includeAllEpochs = includeAllClosedEpochs)
                    .take(MAX_CLOSED_POSITIONS),
                accountEpoch = _accountEpoch.value,
                previousEpochs = previousEpochs,
                accountingSchemaVersion = ACCOUNTING_METHODOLOGY_NET_V2
            )
        )
    }

    fun readClosedTradeCount(includeAllEpochs: Boolean = false): Int = synchronized(lock) {
        readAllClosedPositionsInternal(includeAllEpochs = includeAllEpochs).size
    }

    fun readLedgerEvents(): List<PaperBotLedgerEvent> = synchronized(lock) {
        ledger.readLedgerEvents()
    }

    fun exportAccountingLedgerJsonLines(): String = synchronized(lock) {
        ledger.readLedgerEvents().joinToString("\n") { RuleJson.json.encodeToString(it) }
    }

    fun verifyAccountingIntegrity(): AccountingIntegrityReport = synchronized(lock) {
        val currentEpoch = _accountEpoch.value
        val events = ledger.readLedgerEvents()
        val epochEvents = events.filter { it.epochId == currentEpoch.epochId }
        val ledgerExpectedFree = ledger.computeEpochEquityDeltaSum(currentEpoch.epochId)
        val freeEquity = _virtualEquityUsd.value
        val lockedMargin = _openPositions.value.sumOf { it.marginUsd }
        val closedNetPnl = readAllClosedPositionsInternal(includeAllEpochs = false)
            .filter { it.accountEpochId == currentEpoch.epochId }
            .sumOf { it.netRealizedPnlUsd ?: it.realizedPnlUsd ?: 0.0 }
        AccountingIntegrityReport(
            epochId = currentEpoch.epochId,
            methodologyVersion = currentEpoch.accountingMethodologyVersion,
            openingBalanceUsd = currentEpoch.openingBalanceUsd,
            freeEquityUsd = freeEquity,
            lockedOpenMarginUsd = lockedMargin,
            closedNetPnlUsd = closedNetPnl,
            ledgerExpectedFreeEquityUsd = ledgerExpectedFree,
            equityDriftUsd = freeEquity - ledgerExpectedFree,
            ledgerChainValid = ledger.verifyChainIntegrity(),
            ledgerEventCount = epochEvents.size
        )
    }

    fun resetPaperAccount(nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        if (!ensureMutationsAllowedLocked()) return@synchronized false

        val prevEpoch = _accountEpoch.value
        val existingEpochIds = (previousEpochs.map { it.epochId } + prevEpoch.epochId).toSet()
        var candidateId = "epoch_${nowMs}_${idCounter.getAndIncrement()}"
        while (candidateId in existingEpochIds) {
            candidateId = "epoch_${nowMs}_${idCounter.getAndIncrement()}"
        }
        val newEpoch = PaperBotAccountEpoch(
            epochId = candidateId,
            openingBalanceUsd = INITIAL_EQUITY_USD,
            accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
            createdAtMs = nowMs,
            configVersion = PAPERBOT_CONFIG_VERSION,
            reason = "ACCOUNT_RESET"
        )
        val nextPreviousEpochs = previousEpochs + prevEpoch

        if (!readOnly) {
            val appendRes = ledger.appendEvents(
                listOf(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "evt_reset_${newEpoch.epochId}",
                        epochId = newEpoch.epochId,
                        eventType = PaperBotLedgerEventType.ACCOUNT_RESET,
                        timestampMs = nowMs,
                        amountUsd = INITIAL_EQUITY_USD,
                        equityDeltaUsd = INITIAL_EQUITY_USD,
                        accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                        sourceEventRef = "reset_from:${prevEpoch.epochId}"
                    )
                )
            )
            if (appendRes is LedgerAppendResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = appendRes.operation,
                    message = appendRes.message,
                    nowMs = nowMs
                )
                return@synchronized false
            }

            val archiveRes = persistArchiveSnapshotLocked(
                virtualEquityUsd = INITIAL_EQUITY_USD,
                openPositions = emptyList(),
                closedPositions = emptyList(),
                accountEpoch = newEpoch,
                previousEpochs = nextPreviousEpochs
            )
            if (archiveRes is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = archiveRes.operation,
                    message = archiveRes.message,
                    nowMs = nowMs
                )
                return@synchronized false
            }
        }

        previousEpochs = nextPreviousEpochs
        _accountEpoch.value = newEpoch
        _virtualEquityUsd.value = INITIAL_EQUITY_USD
        _openPositions.value = emptyList()
        _closedPositions.value = emptyList()
        _lastSkipReason.value = null
        openSymbols.clear()
        true
    }

    private fun readAllClosedPositionsInternal(includeAllEpochs: Boolean): List<PaperBotPosition> {
        val currentEpochId = _accountEpoch.value.epochId
        val fromHistory = if (includeAllEpochs) {
            ledger.readClosedHistory(epochId = null)
        } else {
            ledger.readClosedHistory(epochId = currentEpochId)
        }
        val merged = ArrayList<PaperBotPosition>(_closedPositions.value.size + fromHistory.size)
        val seenIds = HashSet<String>()
        for (pos in _closedPositions.value) {
            if (includeAllEpochs || pos.accountEpochId == null || pos.accountEpochId == currentEpochId) {
                if (seenIds.add(pos.id)) {
                    merged.add(pos)
                }
            }
        }
        for (pos in fromHistory) {
            if (seenIds.add(pos.id)) {
                merged.add(pos)
            }
        }
        return merged
    }

    private fun snapTargetsToTick(
        anchorPrice: Double,
        side: String,
        slPct: Double,
        tpPct: Double,
        tickSize: Double
    ): Pair<Double, Double> {
        val rawSl = if (side == SIDE_LONG) {
            anchorPrice * (1.0 - slPct / 100.0)
        } else {
            anchorPrice * (1.0 + slPct / 100.0)
        }
        val rawTp = if (side == SIDE_LONG) {
            anchorPrice * (1.0 + tpPct / 100.0)
        } else {
            anchorPrice * (1.0 - tpPct / 100.0)
        }
        var sl = ExchangeInfoCache.roundPriceToTick(rawSl, tickSize)
        var tp = ExchangeInfoCache.roundPriceToTick(rawTp, tickSize)
        if (tickSize.isFinite() && tickSize > 0.0) {
            val bdAnchor = BigDecimal.valueOf(anchorPrice)
            val bdTick = BigDecimal.valueOf(tickSize)
            if (side == SIDE_LONG) {
                if (sl >= anchorPrice) {
                    sl = bdAnchor.subtract(bdTick).toDouble().coerceAtLeast(tickSize)
                }
                if (tp <= anchorPrice) {
                    tp = bdAnchor.add(bdTick).toDouble()
                }
            } else {
                if (sl <= anchorPrice) {
                    sl = bdAnchor.add(bdTick).toDouble()
                }
                if (tp >= anchorPrice) {
                    tp = bdAnchor.subtract(bdTick).toDouble().coerceAtLeast(tickSize)
                }
            }
        }
        return sl to tp
    }

    private data class FundingSettlementOutcome(
        val position: PaperBotPosition,
        val fundingSettled: Boolean,
        val failure: LedgerAppendResult.Failure? = null
    )

    private fun settleFundingIfDue(
        pos: PaperBotPosition,
        nowMs: Long,
        lastFundingRate: Double?,
        nextFundingTimeMs: Long?
    ): FundingSettlementOutcome {
        val validNextFunding = nextFundingTimeMs?.takeIf { it > 0L }
        val lastSettled = pos.lastFundingSettledAtMs.coerceAtLeast(pos.openedAtMs)
        val observedDueTime = pos.scheduledFundingTimeMs?.takeIf { it > 0L && lastSettled < it }

        if (lastFundingRate == null || !lastFundingRate.isFinite() || pos.notionalUsd <= 0.0) {
            if (validNextFunding != null &&
                nowMs < validNextFunding &&
                lastSettled < validNextFunding &&
                pos.scheduledFundingTimeMs != validNextFunding
            ) {
                return FundingSettlementOutcome(pos.copy(scheduledFundingTimeMs = validNextFunding), fundingSettled = false)
            }
            return FundingSettlementOutcome(pos, fundingSettled = false)
        }

        val dueByObservedAnchor = observedDueTime != null && nowMs >= observedDueTime
        val dueByNextTime = validNextFunding != null &&
            nowMs >= validNextFunding &&
            lastSettled < validNextFunding
        val prevFundingTime = validNextFunding?.minus(FUNDING_INTERVAL_MS)
        val dueByRolledInterval = prevFundingTime != null &&
            prevFundingTime > 0L &&
            nowMs >= prevFundingTime &&
            lastSettled < prevFundingTime
        val dueByClockBoundary = validNextFunding == null &&
            observedDueTime == null &&
            (nowMs / FUNDING_INTERVAL_MS) > (lastSettled / FUNDING_INTERVAL_MS)

        if (!dueByObservedAnchor && !dueByNextTime && !dueByRolledInterval && !dueByClockBoundary) {
            if (validNextFunding != null &&
                nowMs < validNextFunding &&
                lastSettled < validNextFunding &&
                pos.scheduledFundingTimeMs != validNextFunding
            ) {
                return FundingSettlementOutcome(pos.copy(scheduledFundingTimeMs = validNextFunding), fundingSettled = false)
            }
            return FundingSettlementOutcome(pos, fundingSettled = false)
        }

        // Positive funding rate -> LONGS pay, SHORTS receive rebate (negative cost)
        val fundingDeltaUsd = if (pos.side == SIDE_LONG) {
            pos.notionalUsd * lastFundingRate
        } else {
            -pos.notionalUsd * lastFundingRate
        }
        val settledMarker = when {
            dueByNextTime -> maxOf(validNextFunding, nowMs)
            dueByObservedAnchor -> maxOf(observedDueTime, nowMs)
            else -> nowMs
        }
        val nextAnchor = validNextFunding?.takeIf { it > settledMarker }

        val updatedPos = pos.copy(
            fundingPaidUsd = pos.fundingPaidUsd + fundingDeltaUsd,
            lastFundingSettledAtMs = settledMarker,
            scheduledFundingTimeMs = nextAnchor
        )

        if (!readOnly) {
            val epochForEvent = pos.accountEpochId ?: _accountEpoch.value.epochId
            val appendRes = ledger.appendEvents(
                listOf(
                    PaperBotAccountingLedger.DraftLedgerEvent(
                        eventId = "evt_fund_${pos.id}_$settledMarker",
                        epochId = epochForEvent,
                        eventType = PaperBotLedgerEventType.FUNDING_SETTLED,
                        positionId = pos.id,
                        symbol = pos.symbol,
                        timestampMs = nowMs,
                        amountUsd = fundingDeltaUsd,
                        equityDeltaUsd = 0.0,
                        accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                        sourceEventRef = "funding_rate:$lastFundingRate|window:$settledMarker"
                    )
                )
            )
            if (appendRes is LedgerAppendResult.Failure) {
                return FundingSettlementOutcome(pos, fundingSettled = false, failure = appendRes)
            }
        }

        return FundingSettlementOutcome(updatedPos, fundingSettled = true)
    }

    private data class SettlementOutcome(
        val closedPosition: PaperBotPosition,
        val equityCreditUsd: Double,
        val exitFeeUsd: Double,
        val liquidationFeeUsd: Double
    )

    private fun settleClosedPosition(
        pos: PaperBotPosition,
        exitPrice: Double,
        exitReason: String,
        closedAtMs: Long,
        grossRoePct: Double,
        grossPnlUsd: Double,
        updatedMae: Double,
        updatedMfe: Double,
        contradictionScore: Int = pos.contradictionScore,
        contradictionStreak: Int = pos.contradictionStreak
    ): SettlementOutcome {
        val rules = exchangeInfoCache.getRulesOrDefault(pos.symbol)
        val qty = if (pos.entryPrice > 0.0 && pos.notionalUsd > 0.0) {
            pos.notionalUsd / pos.entryPrice
        } else {
            0.0
        }
        val exitNotionalUsd = if (qty > 0.0 && exitPrice.isFinite() && exitPrice > 0.0) {
            qty * exitPrice
        } else {
            pos.marginUsd * pos.leverage
        }
        val exitFeeUsd = exitNotionalUsd * (pos.takerFeeRatePct / 100.0)
        val isLiquidated = grossRoePct <= -100.0 || exitReason == REASON_LIQUIDATION
        val liquidationFeeUsd = if (isLiquidated) {
            exitNotionalUsd * (rules.liquidationFeePct / 100.0)
        } else {
            0.0
        }
        val totalFeesPaidUsd = pos.feesPaidUsd + exitFeeUsd + liquidationFeeUsd
        val netPnlUsd = if (pos.marginUsd > 0.0) {
            (grossPnlUsd - totalFeesPaidUsd - pos.fundingPaidUsd).coerceAtLeast(-pos.marginUsd)
        } else {
            0.0
        }
        val netPnlPct = if (pos.marginUsd > 0.0) {
            (netPnlUsd / pos.marginUsd) * 100.0
        } else {
            0.0
        }
        val equityCreditUsd = (pos.marginUsd + netPnlUsd).coerceAtLeast(0.0)
        val activeEpochId = pos.accountEpochId ?: _accountEpoch.value.epochId
        val closedPos = pos.copy(
            currentPrice = exitPrice,
            unrealizedPnlPct = grossRoePct,
            unrealizedPnlUsd = grossPnlUsd,
            closedAtMs = closedAtMs,
            exitPrice = exitPrice,
            exitReason = exitReason,
            realizedPnlPct = grossRoePct,
            realizedPnlUsd = grossPnlUsd,
            isOpen = false,
            contradictionScore = contradictionScore,
            contradictionStreak = contradictionStreak,
            maxAdverseExcursionPct = updatedMae,
            maxFavorableExcursionPct = updatedMfe,
            feesPaidUsd = totalFeesPaidUsd,
            netRealizedPnlUsd = netPnlUsd,
            netRealizedPnlPct = netPnlPct,
            accountEpochId = activeEpochId,
            accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
            paperBotConfigVersion = pos.paperBotConfigVersion ?: PAPERBOT_CONFIG_VERSION
        )
        return SettlementOutcome(
            closedPosition = closedPos,
            equityCreditUsd = equityCreditUsd,
            exitFeeUsd = exitFeeUsd,
            liquidationFeeUsd = liquidationFeeUsd
        )
    }

    private fun commitSettlementBatch(
        outcomes: List<SettlementOutcome>,
        remainingOpen: List<PaperBotPosition>,
        nowMs: Long
    ): Boolean {
        val activeEpoch = _accountEpoch.value
        val preCreditFreeEquity = _virtualEquityUsd.value
        val totalCredit = outcomes.sumOf { it.equityCreditUsd }
        val postCreditFreeEquity = (preCreditFreeEquity + totalCredit).coerceAtLeast(0.0)
        val closedToPrepend = outcomes.map { it.closedPosition }
        val updatedClosed = (closedToPrepend + _closedPositions.value).take(MAX_CLOSED_POSITIONS)

        if (!readOnly) {
            val walRecord = PendingSettlementBatchRecord(
                settlementId = "settle_${nowMs}_${idCounter.getAndIncrement()}",
                epochId = activeEpoch.epochId,
                preCreditFreeEquityUsd = preCreditFreeEquity,
                totalCreditUsd = totalCredit,
                expectedPostCreditFreeEquityUsd = postCreditFreeEquity,
                entries = outcomes.map { outcome ->
                    PendingSettlementEntry(
                        positionId = outcome.closedPosition.id,
                        exitFeeUsd = outcome.exitFeeUsd,
                        liquidationFeeUsd = outcome.liquidationFeeUsd,
                        creditUsd = outcome.equityCreditUsd,
                        closedPosition = outcome.closedPosition
                    )
                },
                createdAtMs = nowMs
            )
            val walWriteRes = ledger.writePendingSettlement(walRecord)
            if (walWriteRes is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = walWriteRes.operation,
                    message = walWriteRes.message,
                    nowMs = nowMs
                )
                return false
            }
            settlementCrashHookForTesting?.invoke(SettlementCrashPhase.AFTER_WAL_BEFORE_LEDGER)

            val drafts = ArrayList<PaperBotAccountingLedger.DraftLedgerEvent>()
            val closedList = ArrayList<PaperBotPosition>(outcomes.size)
            for (outcome in outcomes) {
                val closedPos = outcome.closedPosition
                closedList.add(closedPos)
                drafts.addAll(
                    buildSettlementLedgerDrafts(
                        epochId = closedPos.accountEpochId ?: activeEpoch.epochId,
                        closedPos = closedPos,
                        exitFeeUsd = outcome.exitFeeUsd,
                        liquidationFeeUsd = outcome.liquidationFeeUsd,
                        creditUsd = outcome.equityCreditUsd,
                        timestampMs = closedPos.closedAtMs ?: nowMs
                    )
                )
            }
            val closedHistRes = ledger.appendClosedPositions(closedList)
            if (closedHistRes is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = closedHistRes.operation,
                    message = closedHistRes.message,
                    nowMs = nowMs
                )
                return false
            }
            val ledgerRes = ledger.appendEvents(drafts)
            if (ledgerRes is LedgerAppendResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = ledgerRes.operation,
                    message = ledgerRes.message,
                    nowMs = nowMs
                )
                return false
            }
            settlementCrashHookForTesting?.invoke(SettlementCrashPhase.AFTER_LEDGER_BEFORE_ARCHIVE)

            val archiveRes = persistArchiveSnapshotLocked(
                virtualEquityUsd = postCreditFreeEquity,
                openPositions = remainingOpen,
                closedPositions = updatedClosed,
                accountEpoch = activeEpoch,
                previousEpochs = previousEpochs
            )
            if (archiveRes is PersistenceWriteResult.Failure) {
                // CRITICAL: Never acknowledge settlement as durable and never clear WAL after failed archive write
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = archiveRes.operation,
                    message = archiveRes.message,
                    nowMs = nowMs
                )
                return false
            }
        }

        _virtualEquityUsd.value = postCreditFreeEquity
        _openPositions.value = remainingOpen
        _closedPositions.value = updatedClosed
        rebuildOpenSymbolIndex(remainingOpen)

        if (!readOnly) {
            settlementCrashHookForTesting?.invoke(SettlementCrashPhase.AFTER_ARCHIVE_BEFORE_WAL_CLEAR)
            val clearRes = ledger.clearPendingSettlement()
            if (clearRes is PersistenceWriteResult.Failure) {
                enterUncertainStateLocked(
                    status = PaperBotPersistenceStatus.PERSISTENCE_FAILED_UNCERTAIN,
                    operation = clearRes.operation,
                    message = clearRes.message,
                    nowMs = nowMs
                )
                return false
            }
        }
        return true
    }

    private fun buildSettlementLedgerDrafts(
        epochId: String,
        closedPos: PaperBotPosition,
        exitFeeUsd: Double,
        liquidationFeeUsd: Double,
        creditUsd: Double,
        timestampMs: Long
    ): List<PaperBotAccountingLedger.DraftLedgerEvent> {
        val drafts = ArrayList<PaperBotAccountingLedger.DraftLedgerEvent>(3)
        val combinedExitFee = exitFeeUsd + liquidationFeeUsd
        if (combinedExitFee > 0.0) {
            drafts.add(
                PaperBotAccountingLedger.DraftLedgerEvent(
                    eventId = "evt_fee_exit_${closedPos.id}",
                    epochId = epochId,
                    eventType = PaperBotLedgerEventType.FEE_CHARGED,
                    positionId = closedPos.id,
                    symbol = closedPos.symbol,
                    timestampMs = timestampMs,
                    amountUsd = combinedExitFee,
                    equityDeltaUsd = 0.0,
                    accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                    sourceEventRef = "exit_fee:${closedPos.exitReason ?: ""}|liq:${liquidationFeeUsd > 0.0}"
                )
            )
        }
        drafts.add(
            PaperBotAccountingLedger.DraftLedgerEvent(
                eventId = "evt_release_${closedPos.id}",
                epochId = epochId,
                eventType = PaperBotLedgerEventType.MARGIN_RELEASED,
                positionId = closedPos.id,
                symbol = closedPos.symbol,
                timestampMs = timestampMs,
                amountUsd = closedPos.marginUsd,
                equityDeltaUsd = closedPos.marginUsd,
                accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                sourceEventRef = "release:${closedPos.exitReason ?: ""}"
            )
        )
        val netUsd = closedPos.netRealizedPnlUsd ?: (creditUsd - closedPos.marginUsd)
        drafts.add(
            PaperBotAccountingLedger.DraftLedgerEvent(
                eventId = "evt_close_${closedPos.id}",
                epochId = epochId,
                eventType = PaperBotLedgerEventType.POSITION_CLOSED,
                positionId = closedPos.id,
                symbol = closedPos.symbol,
                timestampMs = timestampMs,
                amountUsd = netUsd,
                equityDeltaUsd = creditUsd - closedPos.marginUsd,
                accountingMethodologyVersion = ACCOUNTING_METHODOLOGY_NET_V2,
                sourceEventRef = "rule:${closedPos.ruleId}|reason:${closedPos.exitReason ?: ""}"
            )
        )
        return drafts
    }

    private fun evaluateTriggerReason(
        pos: PaperBotPosition,
        livePrice: Double,
        roePct: Double
    ): String? =
        if (pos.side == SIDE_LONG) {
            when {
                livePrice <= pos.stopLossPrice -> REASON_STOP_LOSS
                roePct <= -100.0 -> REASON_LIQUIDATION
                livePrice >= pos.takeProfitPrice -> REASON_TAKE_PROFIT
                else -> null
            }
        } else {
            when {
                livePrice >= pos.stopLossPrice -> REASON_STOP_LOSS
                roePct <= -100.0 -> REASON_LIQUIDATION
                livePrice <= pos.takeProfitPrice -> REASON_TAKE_PROFIT
                else -> null
            }
        }

    private fun computeIsolatedPnl(pos: PaperBotPosition, price: Double): Pair<Double, Double> {
        if (pos.entryPrice <= 0.0 || price <= 0.0) return 0.0 to 0.0
        val rawReturnPct = if (pos.side == SIDE_LONG) {
            ((price - pos.entryPrice) / pos.entryPrice) * 100.0
        } else {
            ((pos.entryPrice - price) / pos.entryPrice) * 100.0
        }
        val roePct = (rawReturnPct * pos.leverage).coerceAtLeast(-100.0)
        val pnlUsd = (pos.marginUsd * (roePct / 100.0)).coerceAtLeast(-pos.marginUsd)
        return roePct to pnlUsd
    }

    private fun persistArchiveSnapshotLocked(
        virtualEquityUsd: Double,
        openPositions: List<PaperBotPosition>,
        closedPositions: List<PaperBotPosition>,
        accountEpoch: PaperBotAccountEpoch,
        previousEpochs: List<PaperBotAccountEpoch>
    ): PersistenceWriteResult {
        return try {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw IOException("Failed creating storage directory '${parent.absolutePath}'")
            }
            val payload = RuleJson.json.encodeToString(
                PaperBotArchive(
                    virtualEquityUsd = virtualEquityUsd,
                    openPositions = openPositions,
                    closedPositions = closedPositions,
                    accountEpoch = accountEpoch,
                    previousEpochs = previousEpochs,
                    accountingSchemaVersion = ACCOUNTING_METHODOLOGY_NET_V2
                )
            )
            val payloadBytes = payload.toByteArray(Charsets.UTF_8)
            val tmpFile = File(parent ?: File("."), "${storageFile.name}.tmp")
            RandomAccessFile(tmpFile, "rw").use { raf ->
                val channel = raf.channel
                channel.truncate(0L)
                channel.position(0L)
                val buf = ByteBuffer.wrap(payloadBytes)
                while (buf.hasRemaining()) {
                    val written = channel.write(buf)
                    if (written <= 0) {
                        throw IOException("FileChannel wrote $written bytes while writing '${tmpFile.name}'")
                    }
                }
                archiveWriteFailureHookForTesting?.invoke(storageFile)
                channel.force(true)
            }
            try {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
            PersistenceWriteResult.Success
        } catch (t: Throwable) {
            PersistenceWriteResult.Failure(
                operation = "persist_archive",
                message = t.message ?: t::class.simpleName ?: "Archive persistence failed",
                cause = t
            )
        }
    }

    private fun csvCell(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        return if (needsQuotes) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }

    private fun formatNum(value: Double): String {
        if (value == 0.0) return "0"
        return "%.8f".format(Locale.US, value).trimEnd('0').trimEnd('.')
    }

    companion object {
        const val FILE_NAME = "paper_bot_positions.json"
        const val INITIAL_EQUITY_USD = 1000.0
        const val MAX_SINGLE_MARGIN_FRACTION = 0.25
        const val MAX_OPEN_POSITIONS = 100
        const val DEFAULT_MAX_CONCURRENT_POSITIONS = 6
        const val DEFAULT_MAX_POSITIONS_PER_RULE = 2
        const val DEFAULT_DISABLE_DCA = true
        const val MAX_CLOSED_POSITIONS = 1000
        const val MAX_SKIP_LOG_ENTRIES = 50
        const val DEFAULT_TAKER_FEE_RATE_PCT = 0.05
        const val FUNDING_INTERVAL_MS = 28_800_000L

        const val ACCOUNTING_METHODOLOGY_NET_V2 = "paperbot_net_v2"
        const val ACCOUNTING_METHODOLOGY_LEGACY_V1 = "paperbot_gross_v1"
        const val PAPERBOT_CONFIG_VERSION = "paperbot_cfg_v2"
        const val BOT_TRADES_CSV_SCHEMA_VERSION = "paperbot_trades_v2"

        const val SIDE_LONG = "LONG"
        const val SIDE_SHORT = "SHORT"
        val REASON_TAKE_PROFIT = ExitReason.TAKE_PROFIT.name
        val REASON_STOP_LOSS = ExitReason.STOP_LOSS.name
        val REASON_MANUAL_CLOSE = ExitReason.MANUAL_CLOSE.name
        val REASON_SIGNAL_INVALIDATED = ExitReason.SIGNAL_INVALIDATED.name
        val REASON_RULE_EXIT = ExitReason.RULE_EXIT.name
        val REASON_LIQUIDATION = ExitReason.LIQUIDATION.name
        val REASON_MAX_HOLD = ExitReason.MAX_HOLD.name

        private val BEAR_CONTRADICTION_STAGES = setOf(
            "EARLY / ESTABLISHED BEAR",
            "LATE-STAGE BEAR / SQUEEZE RISK"
        )

        private val BULL_CONTRADICTION_STAGES = setOf(
            "EARLY BULL",
            "ESTABLISHED BULL",
            "LATE-STAGE BULL"
        )

        internal fun readClosedPositionsCsvPayload(positionsFile: File): ByteArray {
            val csv = PaperBotEngine(positionsFile, readOnly = true).exportClosedPositionsCsv()
            return csv.toByteArray(Charsets.UTF_8)
        }

        internal fun readArchiveJsonPayload(positionsFile: File): ByteArray {
            val json = PaperBotEngine(positionsFile, readOnly = true).exportArchiveJson()
            return json.toByteArray(Charsets.UTF_8)
        }
    }
}
