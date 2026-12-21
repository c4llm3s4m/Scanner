package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.WarningFlag
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Writer
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@Serializable
data class RecordedScanPoint(
    val timestampMs: Long,
    val livePrice: Double,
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
    val confirmedStage: String,
    val oiRegime: String,
    val flowRegime: String,
    val bearSubStage: String = "",
    val pendingStage: String? = null,
    val pendingCount: Int = 0,
    val warningFlags: List<String> = emptyList(),
    val isChoppy: Boolean = false,
    val isDeadMarket: Boolean = false,
    val isHighIntensity: Boolean = false,
    val isCleanBull: Boolean = false,
    val isCleanBear: Boolean = false,
    val isAPlusLong: Boolean = false,
    val isAPlusShort: Boolean = false,
    val isNearEarlyBull: Boolean = false,
    val isLeveragedStandoff: Boolean = false,
    val smpeRatio: Double = 1.0,
    val smpeRegime: String = "",
    val smpeDominance: String = "",
    val longAccountPct: Double = 0.5,
    val shortAccountPct: Double = 0.5,
    val longCapitalDeltaPct: Double = 0.0,
    val shortCapitalDeltaPct: Double = 0.0,
    val deltaPct: Double = 0.0,
    val priceDeltaPct: Double = 0.0,
    val priceDelta20Pct: Double = 0.0,
    val oiRegime20: String = "",
    val oiPercentile50: Double = 50.0,
    val fundingRatePct: Double = 0.0,
    val markIndexBasisPct: Double = 0.0,
    val leverageScore: Int = 0,
    val globalLsRatio: Double = 1.0,
    val crowdingSide: String = "",
    val flowEfficiency: Double = 0.0,
    val directionalEfficiency: Double = 0.0,
    val effSlope: Double = 0.0,
    val volSlope: Double = 0.0,
    val persistenceCount: Int = 1,
    val currentRegimeAgeBars: Int = 1,
    val convictionBullPct: Int = 50,
    val consensusState: String = "",
    val intentState: String = "",
    val invVsFlowBias: String = "",
    val tradeabilityTier: String = "",
    val totalConfidence: Int = 0,
    val rawStruct: Int = 50,
    val rawTact: Int = 50,
    val flowScore: Int = 50,
    val rawIntensityYardstick: Double = 0.0,
    val latestRawMovePct: Double = 0.0,
    val intensityRatio: Double = 0.0,
    val quoteVolume24h: Double = 0.0,
    val activeCandleOpen: Double = 0.0,
    val exitClassification: String = "",
    val closedEffortRatio: Double? = null,
    val barElapsedRatio: Double? = null,
    val effortPace: Double? = null,
    val oiDeltaStreakScans: Int? = null
) {
    companion object {
        fun fromRow(row: ScannerRowState): RecordedScanPoint = RecordedScanPoint(
            timestampMs = row.updatedAtMs,
            livePrice = row.livePrice,
            struct = row.card8.structuralDirectionScore,
            tact = row.card8.tacticalDirectionScore,
            inv = row.card8.inventoryScore,
            crowd = row.card8.crowdingRiskScore,
            trade = row.card8.tradeabilityScore,
            oiDeltaPct = row.card6.oiDeltaPercent,
            oi20bPct = row.card6.oiDelta20Pct,
            effortRatio = row.card7.debugState.effortRatio,
            volScale = row.valtState.volScaleFactor,
            change24hPct = row.priceChange24hPct,
            confirmedStage = row.confirmedStage,
            oiRegime = row.card6.activeRegime,
            flowRegime = row.card7.activeRegime,
            bearSubStage = row.confirmedBearSubStage.name,
            pendingStage = row.pendingStage,
            pendingCount = row.pendingCount,
            warningFlags = row.warningFlags.map { it.name },
            isChoppy = row.isChoppy,
            isDeadMarket = row.valtState.isDeadMarket,
            isHighIntensity = row.valtState.isHighIntensity,
            isCleanBull = row.cleanBullChecklist.isClean,
            isCleanBear = row.cleanBearChecklist.isClean,
            isAPlusLong = row.isAPlusLongSignal,
            isAPlusShort = row.isAPlusShortSignal,
            isNearEarlyBull = row.isNearEarlyBull,
            isLeveragedStandoff = row.card8.isLeveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in row.warningFlags,
            smpeRatio = row.card3.capitalRatio,
            smpeRegime = row.card3.regimeLabel,
            smpeDominance = row.card3.dominanceLabel,
            longAccountPct = row.card3.longAccountPct,
            shortAccountPct = row.card3.shortAccountPct,
            longCapitalDeltaPct = row.card3.longCapitalDeltaPct,
            shortCapitalDeltaPct = row.card3.shortCapitalDeltaPct,
            deltaPct = row.card7.deltaPct,
            priceDeltaPct = row.card6.priceDeltaPct,
            priceDelta20Pct = row.card6.priceDelta20Pct,
            oiRegime20 = row.card6.oiRegime20,
            oiPercentile50 = row.card6.oiPercentile50,
            fundingRatePct = row.card6.fundingRatePct,
            markIndexBasisPct = row.card6.markIndexBasisPct,
            leverageScore = row.card6.leverageScore,
            globalLsRatio = row.card8.breakdown.globalLsRatio,
            crowdingSide = row.card8.crowdingSide,
            flowEfficiency = row.card7.debugState.flowEfficiency,
            directionalEfficiency = row.card7.debugState.directionalEfficiency,
            effSlope = row.card7.debugState.effSlope,
            volSlope = row.card7.debugState.volSlope,
            persistenceCount = row.card7.debugState.persistenceCount,
            currentRegimeAgeBars = row.card7.debugState.currentRegimeAgeBars,
            convictionBullPct = row.card7.convictionBullPct,
            consensusState = row.card8.consensusState,
            intentState = row.card8.intentState,
            invVsFlowBias = row.card8.invVsFlowBias,
            tradeabilityTier = row.card8.tradeabilityTier,
            totalConfidence = row.card8.totalConfidence,
            rawStruct = row.card8.rawStructuralScore,
            rawTact = row.card8.rawTacticalScore,
            flowScore = row.card8.flowScore,
            rawIntensityYardstick = row.valtState.rawIntensityYardstick,
            latestRawMovePct = row.valtState.latestRawMovePct,
            intensityRatio = row.valtState.intensityRatio,
            quoteVolume24h = row.quoteVolume24h,
            activeCandleOpen = row.activeCandleOpen,
            exitClassification = if (row.card6.exitClassification.isApplicable) {
                row.card6.exitClassification.classification
            } else {
                ""
            },
            closedEffortRatio = row.closedEffortRatio?.takeIf { it.isFinite() },
            barElapsedRatio = row.barElapsedRatio?.takeIf { it.isFinite() },
            effortPace = row.effortPace?.takeIf { it.isFinite() },
            oiDeltaStreakScans = row.oiDeltaStreakScans
        )
    }
}

@Serializable
data class RecordedRuleEvent(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val tag: String,
    val symbol: String,
    val timeframe: String,
    val triggeredAtMs: Long,
    val matchedConditionsSummary: List<String> = emptyList(),
    val historyPoints: List<RecordedScanPoint> = emptyList(),
    val priorHistoryPoints: List<RecordedScanPoint> = emptyList(),
    val postTriggerPoints: List<RecordedScanPoint> = emptyList(),
    val marketContext: MarketContextSnapshot? = null,
    val preTriggerSummary: TrajectoryContextSummary? = null,
    val triggerSource: String = "RECORD_ACTION",
    val maxPostTriggerScans: Int? = null,
    val requestedPreTriggerScans: Int? = null,
    val preHistoryTrimmed: Boolean = false,
    val postHistoryTrimmed: Boolean = false
)

@Serializable
data class TrackedOutcomeEvent(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val tag: String,
    val symbol: String,
    val timeframe: String,
    val triggeredAtMs: Long,
    val entryPrice: Double,
    val trackOutcomeMinutes: Int,
    val targetAtMs: Long,
    val triggerFeatures: RecordedScanPoint,
    val expectedSide: String? = null,
    val flowRegime: String = "",
    val resolvedPrice: Double? = null,
    val forwardReturnPct: Double? = null,
    val resolvedAtMs: Long? = null,
    val isResolved: Boolean = false,
    val matchedConditionsSummary: List<String> = emptyList(),
    val marketContext: MarketContextSnapshot? = null,
    val preTriggerSummary: TrajectoryContextSummary? = null,
    val postTriggerPoints: List<RecordedScanPoint> = emptyList(),
    val maxFavorableExcursionPct: Double? = null,
    val maxAdverseExcursionPct: Double? = null,
    val minObservedPrice: Double? = null,
    val maxObservedPrice: Double? = null,
    val mfeAtMs: Long? = null,
    val maeAtMs: Long? = null,
    val ruleSnapshotJson: String? = null,
    val maxPostTriggerScans: Int? = null,
    val postHistoryTrimmed: Boolean = false
) {
    val effectiveReturnPct: Double?
        get() = forwardReturnPct?.let {
            if (expectedSide.equals("SHORT", ignoreCase = true)) -it else it
        }
}

@Serializable
data class RuleEvaluationTrace(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val evaluatedAtMs: Long,
    val outcome: String,
    val cooldownRemainingAfter: Int = 0,
    val matchedConditionsSummary: List<String> = emptyList(),
    val triggerPoint: RecordedScanPoint,
    val marketContext: MarketContextSnapshot? = null
)

data class OutcomeScanStep(
    val scanLabel: String,
    val scanOffset: Int,
    val scanPhase: String,
    val point: RecordedScanPoint
)

data class OutcomeTrajectory(
    val outcomeId: String,
    val matchedEventId: String?,
    val historySource: String,
    val preTriggerPoints: List<RecordedScanPoint>,
    val postTriggerPoints: List<RecordedScanPoint>,
    val steps: List<OutcomeScanStep>
) {
    val allPoints: List<RecordedScanPoint>
        get() = steps.map { it.point }

    val triggerIndex: Int
        get() = (preTriggerPoints.size - 1).coerceAtLeast(0)
}

data class BulkTrajectoryExportResult(
    val outcomeCount: Int,
    val rowCount: Int
)

@Serializable
private data class RuleEventsArchive(
    val recordedEvents: List<RecordedRuleEvent> = emptyList(),
    val trackedOutcomes: List<TrackedOutcomeEvent> = emptyList(),
    val evaluationTraces: List<RuleEvaluationTrace> = emptyList()
)

@Serializable
private data class TrackedOutcomesOnlyArchive(
    val trackedOutcomes: List<TrackedOutcomeEvent> = emptyList()
)

@Serializable
private data class BulkTrajectoriesOnlyArchive(
    val recordedEvents: List<RecordedRuleEvent> = emptyList(),
    val trackedOutcomes: List<TrackedOutcomeEvent> = emptyList()
)

class RuleEventRecorder(
    internal val storageFile: File,
    private val readOnly: Boolean = false,
    internal val maxAggregateScanPoints: Int = MAX_AGGREGATE_SCAN_POINTS
) {

    constructor(context: Context, readOnly: Boolean = false) :
        this(File(context.filesDir, FILE_NAME), readOnly = readOnly)

    private val lock = Any()
    private val persistLock = Any()
    private var stateVersion = 0L
    private var persistedVersion = 0L
    private val idCounter = AtomicLong(1L)
    private val pendingSymbolTargets = ConcurrentHashMap<String, Long>()

    private data class PersistSnapshot(
        val version: Long,
        val archive: RuleEventsArchive
    )

    private val _recordedEvents = MutableStateFlow<List<RecordedRuleEvent>>(emptyList())
    val recordedEvents: StateFlow<List<RecordedRuleEvent>> = _recordedEvents.asStateFlow()

    private val _trackedOutcomes = MutableStateFlow<List<TrackedOutcomeEvent>>(emptyList())
    val trackedOutcomes: StateFlow<List<TrackedOutcomeEvent>> = _trackedOutcomes.asStateFlow()

    private val _evaluationTraces = MutableStateFlow<List<RuleEvaluationTrace>>(emptyList())
    val evaluationTraces: StateFlow<List<RuleEvaluationTrace>> = _evaluationTraces.asStateFlow()

    init {
        loadFromDisk()
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun loadFromDisk() {
        val repairSnapshot = synchronized(lock) {
            if (!storageFile.exists() || storageFile.length() == 0L) return@synchronized null
            val archive = runCatching {
                storageFile.inputStream().buffered(STREAM_BUFFER_BYTES).use { input ->
                    RuleJson.json.decodeFromStream<RuleEventsArchive>(input)
                }
            }.getOrNull() ?: return@synchronized null

            val events = archive.recordedEvents.take(MAX_RECORDED_EVENTS)
            val (outcomes, repaired) = normalizeLoadedOutcomes(archive.trackedOutcomes)
            val traces = archive.evaluationTraces.take(MAX_EVALUATION_TRACES)
            _recordedEvents.value = events
            _trackedOutcomes.value = outcomes
            _evaluationTraces.value = traces
            rebuildPendingIndex(outcomes)
            if (!readOnly && repaired) captureSnapshotLocked() else null
        }
        if (repairSnapshot != null) {
            persistSnapshot(repairSnapshot)
        }
    }

    private fun rebuildPendingIndex(outcomes: List<TrackedOutcomeEvent>) {
        pendingSymbolTargets.clear()
        for (outcome in outcomes) {
            if (!outcome.isResolved) {
                val prev = pendingSymbolTargets[outcome.symbol]
                if (prev == null || outcome.targetAtMs < prev) {
                    pendingSymbolTargets[outcome.symbol] = outcome.targetAtMs
                }
            }
        }
    }

    fun hasPendingOutcome(symbol: String): Boolean =
        pendingSymbolTargets.containsKey(symbol)

    fun hasDueOutcome(symbol: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val earliestTarget = pendingSymbolTargets[symbol] ?: return false
        return nowMs >= earliestTarget
    }

    fun recordSnapshotEvent(
        rule: TelemetryRule,
        action: RecordEventAction,
        historySnapshots: List<ScannerRowState>,
        matchedConditionsSummary: List<String> = emptyList(),
        extendedHistorySnapshots: List<ScannerRowState> = historySnapshots,
        marketContext: MarketContextSnapshot? = null,
        triggerSource: String = "RECORD_ACTION",
        persistImmediately: Boolean = true,
        postTriggerScansOverride: Int? = action.postTriggerScans
    ): RecordedRuleEvent? {
        var snapshotToPersist: PersistSnapshot? = null
        val event = synchronized(lock) {
            if (readOnly || historySnapshots.isEmpty()) return@synchronized null
            val current = historySnapshots.last()
            val requestedPreScans = action.preTriggerScans
                ?.coerceIn(0, MAX_PRE_TRIGGER_SCANS)
                ?: DEFAULT_PRE_TRIGGER_SCANS
            val requestedTotalScans = requestedPreScans + 1 // always includes t0

            val sourceHistory = if (extendedHistorySnapshots.size >= historySnapshots.size) {
                extendedHistorySnapshots
            } else {
                historySnapshots
            }
            val selectedPoints = sourceHistory
                .takeLast(requestedTotalScans)
                .map { RecordedScanPoint.fromRow(it) }
            val recentCap = TelemetryHistoryBuffer.MAX_HISTORY_SCANS
            val historyPoints = selectedPoints.takeLast(recentCap)
            val priorCount = (selectedPoints.size - historyPoints.size).coerceAtLeast(0)
            val priorPoints = if (priorCount > 0) selectedPoints.take(priorCount) else emptyList()

            val summarySource = sourceHistory
                .takeLast(TelemetryHistoryBuffer.EXTENDED_HISTORY_SCANS)
                .map { RecordedScanPoint.fromRow(it) }
            val summary = buildTrajectoryContextSummary(summarySource)

            val triggeredAt = if (current.updatedAtMs > 0L) current.updatedAtMs else System.currentTimeMillis()
            val resolvedMaxPost = postTriggerScansOverride?.coerceIn(0, MAX_POST_TRIGGER_SCANS)
            val created = RecordedRuleEvent(
                id = "evt_${triggeredAt}_${idCounter.getAndIncrement()}",
                ruleId = rule.id,
                ruleName = rule.name,
                tag = action.tag,
                symbol = current.symbol,
                timeframe = current.timeframe,
                triggeredAtMs = triggeredAt,
                matchedConditionsSummary = matchedConditionsSummary,
                historyPoints = historyPoints,
                priorHistoryPoints = priorPoints,
                postTriggerPoints = emptyList(),
                marketContext = marketContext,
                preTriggerSummary = summary,
                triggerSource = triggerSource,
                maxPostTriggerScans = resolvedMaxPost,
                requestedPreTriggerScans = requestedPreScans
            )

            val updated = (listOf(created) + _recordedEvents.value).take(MAX_RECORDED_EVENTS)
            _recordedEvents.value = updated
            enforceAggregateMemoryBoundsLocked()
            if (persistImmediately) {
                snapshotToPersist = captureSnapshotLocked()
            }
            created
        }
        snapshotToPersist?.let { persistSnapshot(it) }
        return event
    }

    fun registerOutcomeTag(
        rule: TelemetryRule,
        action: TagEventAction,
        currentRow: ScannerRowState,
        extendedHistorySnapshots: List<ScannerRowState> = emptyList(),
        marketContext: MarketContextSnapshot? = null,
        matchedConditionsSummary: List<String> = emptyList(),
        persistImmediately: Boolean = true
    ): TrackedOutcomeEvent? {
        var snapshotToPersist: PersistSnapshot? = null
        val tracked = synchronized(lock) {
            if (readOnly || currentRow.livePrice <= 0.0) return@synchronized null
            val currentList = _trackedOutcomes.value
            val alreadyPending = currentList.any {
                !it.isResolved &&
                    it.ruleId == rule.id &&
                    it.symbol == currentRow.symbol &&
                    it.timeframe == currentRow.timeframe
            }
            if (alreadyPending) return@synchronized null

            if (currentList.size >= MAX_TRACKED_OUTCOMES) {
                val hasResolved = currentList.any { it.isResolved }
                val pendingCount = currentList.count { !it.isResolved }
                if (hasResolved && pendingCount >= MAX_ACTIVE_PENDING_WITH_RESOLVED) {
                    return@synchronized null
                }
            }

            val triggeredAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
            val minutes = action.trackOutcomeMinutes.coerceIn(1, MAX_TRACK_OUTCOME_MINUTES)
            val targetAt = triggeredAt + minutes * 60_000L

            val snapshot = RecordedScanPoint.fromRow(currentRow)
            val summaryPoints = if (extendedHistorySnapshots.isNotEmpty()) {
                extendedHistorySnapshots
                    .takeLast(TelemetryHistoryBuffer.EXTENDED_HISTORY_SCANS)
                    .map { RecordedScanPoint.fromRow(it) }
            } else {
                listOf(snapshot)
            }
            val preSummary = buildTrajectoryContextSummary(summaryPoints)

            val ruleSnapshotJson = runCatching { RuleJson.json.encodeToString(rule) }.getOrNull()
            val resolvedMaxPost = action.postTriggerScans?.coerceIn(0, MAX_POST_TRIGGER_SCANS)
            val created = TrackedOutcomeEvent(
                id = "out_${triggeredAt}_${idCounter.getAndIncrement()}",
                ruleId = rule.id,
                ruleName = rule.name,
                tag = action.tag,
                symbol = currentRow.symbol,
                timeframe = currentRow.timeframe,
                triggeredAtMs = triggeredAt,
                entryPrice = currentRow.livePrice,
                trackOutcomeMinutes = minutes,
                targetAtMs = targetAt,
                triggerFeatures = snapshot,
                expectedSide = inferExpectedSide(rule = rule, tag = action.tag),
                flowRegime = snapshot.flowRegime,
                matchedConditionsSummary = matchedConditionsSummary,
                marketContext = marketContext,
                preTriggerSummary = preSummary,
                postTriggerPoints = emptyList(),
                maxFavorableExcursionPct = 0.0,
                maxAdverseExcursionPct = 0.0,
                minObservedPrice = currentRow.livePrice,
                maxObservedPrice = currentRow.livePrice,
                mfeAtMs = triggeredAt,
                maeAtMs = triggeredAt,
                ruleSnapshotJson = ruleSnapshotJson,
                maxPostTriggerScans = resolvedMaxPost
            )

            val trimmed = if (currentList.size >= MAX_TRACKED_OUTCOMES) {
                val oldestResolvedIdx = currentList.indexOfLast { it.isResolved }
                if (oldestResolvedIdx >= 0) {
                    currentList.toMutableList().apply { removeAt(oldestResolvedIdx) }
                } else {
                    currentList.take(MAX_TRACKED_OUTCOMES - 1)
                }
            } else {
                currentList
            }
            val updated = listOf(created) + trimmed
            _trackedOutcomes.value = updated
            enforceAggregateMemoryBoundsLocked()
            rebuildPendingIndex(_trackedOutcomes.value)
            if (persistImmediately) {
                snapshotToPersist = captureSnapshotLocked()
            }
            created
        }
        snapshotToPersist?.let { persistSnapshot(it) }
        return tracked
    }

    fun clearResolvedOutcomes(): Int {
        if (readOnly) return 0
        var snapshotToPersist: PersistSnapshot? = null
        val clearedCount = synchronized(lock) {
            val currentOutcomes = _trackedOutcomes.value
            val remainingOutcomes = currentOutcomes.filterNot { it.isResolved }
            val removedCount = currentOutcomes.size - remainingOutcomes.size
            if (removedCount <= 0) return@synchronized 0

            _trackedOutcomes.value = remainingOutcomes
            rebuildPendingIndex(remainingOutcomes)

            val currentEvents = _recordedEvents.value
            val remainingEvents = currentEvents.filter { evt ->
                if (evt.triggerSource != "AUTO_TRIGGER") {
                    true
                } else {
                    remainingOutcomes.any { out ->
                        out.ruleId == evt.ruleId &&
                            out.symbol == evt.symbol &&
                            out.timeframe == evt.timeframe &&
                            abs(out.triggeredAtMs - evt.triggeredAtMs) <= EVENT_MATCH_TOLERANCE_MS
                    }
                }
            }
            if (remainingEvents != currentEvents) {
                _recordedEvents.value = remainingEvents
            }

            enforceAggregateMemoryBoundsLocked()
            snapshotToPersist = captureSnapshotLocked()
            removedCount
        }
        snapshotToPersist?.let { persistSnapshot(it) }
        return clearedCount
    }

    fun recordEvaluationTrace(
        rule: TelemetryRule,
        currentRow: ScannerRowState,
        result: RuleMatchResult,
        marketContext: MarketContextSnapshot? = null,
        persistImmediately: Boolean = true
    ): RuleEvaluationTrace? {
        var snapshotToPersist: PersistSnapshot? = null
        val trace = synchronized(lock) {
            if (readOnly || !result.matched) return@synchronized null
            val evalAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
            val created = RuleEvaluationTrace(
                id = "trc_${evalAt}_${idCounter.getAndIncrement()}",
                ruleId = rule.id,
                ruleName = rule.name,
                symbol = currentRow.symbol,
                timeframe = currentRow.timeframe,
                evaluatedAtMs = evalAt,
                outcome = if (result.suppressedByCooldown) "COOLDOWN_SUPPRESSED" else "TRIGGERED",
                cooldownRemainingAfter = result.cooldownRemainingAfter,
                matchedConditionsSummary = result.matchedConditionsSummary,
                triggerPoint = RecordedScanPoint.fromRow(currentRow),
                marketContext = marketContext
            )
            val updated = (listOf(created) + _evaluationTraces.value).take(MAX_EVALUATION_TRACES)
            _evaluationTraces.value = updated
            if (persistImmediately) {
                snapshotToPersist = captureSnapshotLocked()
            }
            created
        }
        snapshotToPersist?.let { persistSnapshot(it) }
        return trace
    }

    fun onScanBatch(
        rows: List<ScannerRowState>,
        @Suppress("UNUSED_PARAMETER") marketContextByTimeframe: Map<String, MarketContextSnapshot> = emptyMap(),
        forcePersist: Boolean = false
    ): Int {
        if (readOnly) return 0
        if (rows.isEmpty()) {
            if (forcePersist) {
                val snap = synchronized(lock) { captureSnapshotLocked() }
                persistSnapshot(snap)
            }
            return 0
        }

        val rowByKey = HashMap<Pair<String, String>, ScannerRowState>(rows.size)
        val rowBySymbol = HashMap<String, ScannerRowState>(rows.size)
        for (row in rows) {
            rowByKey[row.symbol to row.timeframe] = row
            val prev = rowBySymbol[row.symbol]
            if (prev == null || row.updatedAtMs > prev.updatedAtMs) {
                rowBySymbol[row.symbol] = row
            }
        }

        var snapshotToPersist: PersistSnapshot? = null
        val updatedCount = synchronized(lock) {
            var count = 0
            var anyResolvedNow = false

            val currentOutcomes = _trackedOutcomes.value
            val outcomeTriggersByKey = HashMap<Triple<String, String, String>, MutableList<Long>>()
            for (outcome in currentOutcomes) {
                outcomeTriggersByKey
                    .getOrPut(Triple(outcome.ruleId, outcome.symbol, outcome.timeframe)) { ArrayList(2) }
                    .add(outcome.triggeredAtMs)
            }

            val currentEvents = _recordedEvents.value
            val updatedEvents = currentEvents.map { evt ->
                val pairedTriggers = outcomeTriggersByKey[Triple(evt.ruleId, evt.symbol, evt.timeframe)]
                val hasPairedOutcome = pairedTriggers?.any { abs(it - evt.triggeredAtMs) <= EVENT_MATCH_TOLERANCE_MS } == true
                val maxPost = (evt.maxPostTriggerScans ?: DEFAULT_POST_TRIGGER_SCANS).coerceIn(0, MAX_POST_TRIGGER_SCANS)
                if (hasPairedOutcome || evt.postTriggerPoints.size >= maxPost) {
                    evt
                } else {
                    val row = rowByKey[evt.symbol to evt.timeframe]
                    val candidateTs = row?.updatedAtMs ?: 0L
                    if (row != null &&
                        shouldCapturePostTriggerPoint(
                            triggeredAtMs = evt.triggeredAtMs,
                            horizonEndMs = evt.triggeredAtMs + DEFAULT_EVENT_POST_HORIZON_MS,
                            existingPoints = evt.postTriggerPoints,
                            candidateTs = candidateTs,
                            maxPostScans = maxPost
                        )
                    ) {
                        count++
                        evt.copy(postTriggerPoints = evt.postTriggerPoints + RecordedScanPoint.fromRow(row))
                    } else {
                        evt
                    }
                }
            }
            if (updatedEvents != currentEvents) {
                _recordedEvents.value = updatedEvents
            }

            val updatedOutcomes = currentOutcomes.map { outcome ->
                val row = rowByKey[outcome.symbol to outcome.timeframe]
                val priceRow = row ?: rowBySymbol[outcome.symbol]
                val maxPost = (outcome.maxPostTriggerScans ?: DEFAULT_POST_TRIGGER_SCANS).coerceIn(0, MAX_POST_TRIGGER_SCANS)
                if (outcome.isResolved) {
                    if (row == null || row.updatedAtMs <= 0L) {
                        outcome
                    } else {
                        val horizonEndMs = effectiveHorizonEndMs(outcome)
                        if (row.updatedAtMs >= horizonEndMs &&
                            shouldCapturePostTriggerPoint(
                                triggeredAtMs = outcome.triggeredAtMs,
                                horizonEndMs = horizonEndMs,
                                existingPoints = outcome.postTriggerPoints,
                                candidateTs = row.updatedAtMs,
                                maxPostScans = maxPost
                            )
                        ) {
                            count++
                            outcome.copy(
                                postTriggerPoints = outcome.postTriggerPoints + RecordedScanPoint.fromRow(row)
                            )
                        } else {
                            outcome
                        }
                    }
                } else if (priceRow == null || priceRow.updatedAtMs <= 0L) {
                    outcome
                } else if (priceRow.updatedAtMs >= outcome.targetAtMs && priceRow.livePrice > 0.0) {
                    var nextOutcome = resolveOutcomeWithPrice(
                        outcome = outcome,
                        livePrice = priceRow.livePrice,
                        resolvedAtMs = priceRow.updatedAtMs
                    )
                    anyResolvedNow = true
                    count++
                    if (row != null) {
                        val horizonEndMs = effectiveHorizonEndMs(nextOutcome)
                        if (row.updatedAtMs >= horizonEndMs &&
                            shouldCapturePostTriggerPoint(
                                triggeredAtMs = nextOutcome.triggeredAtMs,
                                horizonEndMs = horizonEndMs,
                                existingPoints = nextOutcome.postTriggerPoints,
                                candidateTs = row.updatedAtMs,
                                maxPostScans = maxPost
                            )
                        ) {
                            nextOutcome = nextOutcome.copy(
                                postTriggerPoints = nextOutcome.postTriggerPoints + RecordedScanPoint.fromRow(row)
                            )
                        }
                    }
                    nextOutcome
                } else {
                    var nextOutcome = updateOutcomeExcursions(outcome, priceRow.livePrice, priceRow.updatedAtMs)
                    if (row != null &&
                        shouldCapturePostTriggerPoint(
                            triggeredAtMs = outcome.triggeredAtMs,
                            horizonEndMs = outcome.targetAtMs,
                            existingPoints = outcome.postTriggerPoints,
                            candidateTs = row.updatedAtMs,
                            maxPostScans = maxPost
                        )
                    ) {
                        nextOutcome = nextOutcome.copy(
                            postTriggerPoints = nextOutcome.postTriggerPoints + RecordedScanPoint.fromRow(row)
                        )
                        count++
                    } else if (nextOutcome != outcome) {
                        count++
                    }
                    nextOutcome
                }
            }
            if (updatedOutcomes != currentOutcomes) {
                _trackedOutcomes.value = updatedOutcomes
            }
            if (anyResolvedNow) {
                rebuildPendingIndex(_trackedOutcomes.value)
            }

            if (count > 0) {
                enforceAggregateMemoryBoundsLocked()
            }
            if (count > 0 || forcePersist) {
                snapshotToPersist = captureSnapshotLocked()
            }
            count
        }
        snapshotToPersist?.let { persistSnapshot(it) }
        return updatedCount
    }

    fun onLivePriceTick(
        symbol: String,
        livePrice: Double,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (readOnly || livePrice <= 0.0 || !hasPendingOutcome(symbol)) return 0

        var snapshotToPersist: PersistSnapshot? = null
        val resolvedCount = synchronized(lock) {
            if (!hasPendingOutcome(symbol)) return@synchronized 0

            var count = 0
            var anyExcursionChanged = false
            val updated = _trackedOutcomes.value.map { outcome ->
                if (outcome.isResolved || outcome.symbol != symbol) {
                    outcome
                } else if (nowMs >= outcome.targetAtMs) {
                    count++
                    resolveOutcomeWithPrice(
                        outcome = outcome,
                        livePrice = livePrice,
                        resolvedAtMs = nowMs
                    )
                } else {
                    val withExcursion = updateOutcomeExcursions(outcome, livePrice, nowMs)
                    if (withExcursion != outcome) {
                        anyExcursionChanged = true
                    }
                    withExcursion
                }
            }

            if (anyExcursionChanged || count > 0) {
                _trackedOutcomes.value = updated
            }
            if (count > 0) {
                rebuildPendingIndex(updated)
                snapshotToPersist = captureSnapshotLocked()
            }
            count
        }
        snapshotToPersist?.let { persistSnapshot(it) }
        return resolvedCount
    }

    fun exportOutcomesCsv(): String = synchronized(lock) {
        formatOutcomesCsv(_trackedOutcomes.value)
    }

    fun resolveOutcomeTrajectory(outcomeId: String): OutcomeTrajectory? = synchronized(lock) {
        val outcome = _trackedOutcomes.value.firstOrNull { it.id == outcomeId } ?: return@synchronized null
        resolveOutcomeTrajectory(outcome, _recordedEvents.value)
    }

    fun exportSingleOutcomeCsv(outcomeId: String): String? = synchronized(lock) {
        val outcome = _trackedOutcomes.value.firstOrNull { it.id == outcomeId } ?: return@synchronized null
        formatSingleOutcomeCsv(outcome, _recordedEvents.value)
    }

    fun streamBulkTrajectoriesCsv(outputStream: OutputStream): BulkTrajectoryExportResult {
        val (outcomes, events) = synchronized(lock) {
            _trackedOutcomes.value to _recordedEvents.value
        }
        val writer = BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8), STREAM_BUFFER_BYTES)
        val result = writeBulkTrajectoriesCsv(
            writer = writer,
            outcomes = outcomes,
            recordedEvents = events
        )
        writer.flush()
        return result
    }

    fun exportTriggerPatternsJson(): String = synchronized(lock) {
        RuleJson.json.encodeToString(
            RuleEventsArchive(
                recordedEvents = _recordedEvents.value,
                trackedOutcomes = _trackedOutcomes.value,
                evaluationTraces = _evaluationTraces.value
            )
        )
    }

    private fun resolveOutcomeWithPrice(
        outcome: TrackedOutcomeEvent,
        livePrice: Double,
        resolvedAtMs: Long
    ): TrackedOutcomeEvent {
        val withExcursion = updateOutcomeExcursions(outcome, livePrice, resolvedAtMs)
        val retPct = if (withExcursion.entryPrice > 0.0) {
            ((livePrice - withExcursion.entryPrice) / withExcursion.entryPrice) * 100.0
        } else {
            0.0
        }
        return withExcursion.copy(
            resolvedPrice = livePrice,
            forwardReturnPct = retPct,
            resolvedAtMs = resolvedAtMs,
            isResolved = true
        )
    }

    private fun updateOutcomeExcursions(
        outcome: TrackedOutcomeEvent,
        livePrice: Double,
        observedAtMs: Long
    ): TrackedOutcomeEvent {
        if (livePrice <= 0.0 || !livePrice.isFinite() || outcome.entryPrice <= 0.0) {
            return outcome
        }
        val rawRetPct = ((livePrice - outcome.entryPrice) / outcome.entryPrice) * 100.0
        val directionalRetPct = if (outcome.expectedSide.equals("SHORT", ignoreCase = true)) {
            -rawRetPct
        } else {
            rawRetPct
        }
        val prevMin = outcome.minObservedPrice
        val prevMax = outcome.maxObservedPrice
        val nextMin = if (prevMin == null) livePrice else minOf(prevMin, livePrice)
        val nextMax = if (prevMax == null) livePrice else maxOf(prevMax, livePrice)
        val prevMfe = outcome.maxFavorableExcursionPct ?: 0.0
        val prevMae = outcome.maxAdverseExcursionPct ?: 0.0
        val hasNewMfe = directionalRetPct > prevMfe
        val hasNewMae = directionalRetPct < prevMae
        val nextMfe = if (hasNewMfe) directionalRetPct else prevMfe
        val nextMae = if (hasNewMae) directionalRetPct else prevMae
        val nextMfeAtMs = if (hasNewMfe) observedAtMs else outcome.mfeAtMs
        val nextMaeAtMs = if (hasNewMae) observedAtMs else outcome.maeAtMs
        return if (
            nextMin == outcome.minObservedPrice &&
            nextMax == outcome.maxObservedPrice &&
            nextMfe == outcome.maxFavorableExcursionPct &&
            nextMae == outcome.maxAdverseExcursionPct &&
            nextMfeAtMs == outcome.mfeAtMs &&
            nextMaeAtMs == outcome.maeAtMs
        ) {
            outcome
        } else {
            outcome.copy(
                minObservedPrice = nextMin,
                maxObservedPrice = nextMax,
                maxFavorableExcursionPct = nextMfe,
                maxAdverseExcursionPct = nextMae,
                mfeAtMs = nextMfeAtMs,
                maeAtMs = nextMaeAtMs
            )
        }
    }

    private fun inferExpectedSide(rule: TelemetryRule, tag: String): String? {
        val botSide = rule.actions
            .filterIsInstance<PaperBotAction>()
            .firstOrNull()
            ?.side
            ?.trim()
            ?.uppercase(Locale.US)
        if (botSide == PaperBotEngine.SIDE_LONG || botSide == PaperBotEngine.SIDE_SHORT) {
            return botSide
        }
        return inferExpectedSideFromText(tag = tag, ruleName = rule.name)
    }

    private fun enforceAggregateMemoryBoundsLocked() {
        val events = _recordedEvents.value.toMutableList()
        val outcomes = _trackedOutcomes.value.toMutableList()
        val totalPoints =
            events.sumOf { it.priorHistoryPoints.size + it.historyPoints.size + it.postTriggerPoints.size } +
                outcomes.sumOf { 1 + it.postTriggerPoints.size }

        var excess = totalPoints - maxAggregateScanPoints
        if (excess <= 0) return

        // 1. Trim oldest pre-trigger history (preserving t0 = last point of historyPoints)
        for (idx in events.indices.reversed()) {
            if (excess <= 0) break
            val evt = events[idx]
            var nextPrior = evt.priorHistoryPoints
            var nextHist = evt.historyPoints
            if (nextPrior.isNotEmpty()) {
                val drop = minOf(excess, nextPrior.size)
                nextPrior = nextPrior.drop(drop)
                excess -= drop
            }
            if (excess > 0 && nextHist.size > 1) {
                val drop = minOf(excess, nextHist.size - 1)
                nextHist = nextHist.drop(drop)
                excess -= drop
            }
            if (nextPrior !== evt.priorHistoryPoints || nextHist !== evt.historyPoints) {
                events[idx] = evt.copy(
                    priorHistoryPoints = nextPrior,
                    historyPoints = nextHist,
                    preHistoryTrimmed = true
                )
            }
        }

        // 2. Trim oldest post-trigger snapshots from oldest outcomes (resolved first, preserving t0 & outcome metrics)
        if (excess > 0) {
            val order = outcomes.indices.reversed().sortedBy { if (outcomes[it].isResolved) 0 else 1 }
            for (idx in order) {
                if (excess <= 0) break
                val out = outcomes[idx]
                if (out.postTriggerPoints.isNotEmpty()) {
                    val drop = minOf(excess, out.postTriggerPoints.size)
                    outcomes[idx] = out.copy(
                        postTriggerPoints = out.postTriggerPoints.drop(drop),
                        postHistoryTrimmed = true
                    )
                    excess -= drop
                }
            }
        }

        // 3. Trim oldest standalone event post-trigger snapshots if still needed
        if (excess > 0) {
            for (idx in events.indices.reversed()) {
                if (excess <= 0) break
                val evt = events[idx]
                if (evt.postTriggerPoints.isNotEmpty()) {
                    val drop = minOf(excess, evt.postTriggerPoints.size)
                    events[idx] = evt.copy(
                        postTriggerPoints = evt.postTriggerPoints.drop(drop),
                        postHistoryTrimmed = true
                    )
                    excess -= drop
                }
            }
        }

        if (events != _recordedEvents.value) {
            _recordedEvents.value = events
        }
        if (outcomes != _trackedOutcomes.value) {
            _trackedOutcomes.value = outcomes
        }
    }

    private fun captureSnapshotLocked(): PersistSnapshot = PersistSnapshot(
        version = ++stateVersion,
        archive = RuleEventsArchive(
            recordedEvents = _recordedEvents.value,
            trackedOutcomes = _trackedOutcomes.value,
            evaluationTraces = _evaluationTraces.value
        )
    )

    @OptIn(ExperimentalSerializationApi::class)
    private fun persistSnapshot(snapshot: PersistSnapshot) {
        if (readOnly) return
        synchronized(persistLock) {
            if (snapshot.version <= persistedVersion) return
            runCatching {
                val parent = storageFile.parentFile
                if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
                    throw IOException("Failed creating storage directory '${parent.absolutePath}'")
                }
                val tmpFile = File(parent ?: File("."), "${storageFile.name}.tmp")
                FileOutputStream(tmpFile, false).use { fos ->
                    val bos = BufferedOutputStream(fos, STREAM_BUFFER_BYTES)
                    RuleJson.json.encodeToStream(snapshot.archive, bos)
                    bos.flush()
                    fos.fd.sync()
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
                persistedVersion = snapshot.version
            }
        }
    }

    companion object {
        const val FILE_NAME = "rule_events.json"
        const val MAX_RECORDED_EVENTS = 1000
        const val MAX_TRACKED_OUTCOMES = 2500
        const val MAX_ACTIVE_PENDING_WITH_RESOLVED = 500
        const val MAX_EVALUATION_TRACES = 500
        const val DEFAULT_PRE_TRIGGER_SCANS = 0
        const val MAX_PRE_TRIGGER_SCANS = 30
        const val DEFAULT_POST_TRIGGER_SCANS = 12
        const val MAX_POST_TRIGGER_SCANS = 15
        const val MAX_TRACK_OUTCOME_MINUTES = 1440
        const val MAX_AGGREGATE_SCAN_POINTS = 45_000
        private const val DEFAULT_EVENT_POST_HORIZON_MS = 30 * 60_000L
        private const val RESOLUTION_CAPTURE_GRACE_MS = 10 * 60_000L
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        const val OUTCOMES_CSV_SCHEMA_VERSION = "scanner_outcomes_v2"
        const val SINGLE_OUTCOME_CSV_SCHEMA_VERSION = "scanner_outcome_trajectory_v1"
        const val BULK_TRAJECTORY_CSV_SCHEMA_VERSION = "scanner_outcome_trajectory_v2"
        const val HISTORY_SOURCE_RECORDED_EVENT = "RECORDED_EVENT"
        const val HISTORY_SOURCE_TRIGGER_FALLBACK = "TRIGGER_ONLY_FALLBACK"
        private const val EVENT_MATCH_TOLERANCE_MS = 2_000L
        private const val SPARSE_PRE_BACKFILL_WINDOW_MS = 30 * 60_000L
        private const val BULK_TRIGGER_ONLY_OUTCOME_COLS = 27
        private const val BULK_TRIGGER_ONLY_TAIL_COLS = 39

        private fun effectiveHorizonEndMs(outcome: TrackedOutcomeEvent): Long =
            if (outcome.isResolved && outcome.resolvedAtMs != null) {
                minOf(outcome.targetAtMs, outcome.resolvedAtMs)
            } else {
                outcome.targetAtMs
            }

        private fun postTriggerBucket(
            triggeredAtMs: Long,
            horizonMs: Long,
            timestampMs: Long,
            intermediateSlots: Int
        ): Int = (((timestampMs - triggeredAtMs).coerceAtLeast(0L) * intermediateSlots) / horizonMs)
            .toInt()
            .coerceIn(0, intermediateSlots - 1)

        private fun shouldCapturePostTriggerPoint(
            triggeredAtMs: Long,
            horizonEndMs: Long,
            existingPoints: List<RecordedScanPoint>,
            candidateTs: Long,
            maxPostScans: Int = DEFAULT_POST_TRIGGER_SCANS
        ): Boolean {
            val effectiveCap = maxPostScans.coerceIn(0, MAX_POST_TRIGGER_SCANS)
            if (effectiveCap == 0) return false
            if (candidateTs <= triggeredAtMs) return false
            val lastPostTs = existingPoints.lastOrNull()?.timestampMs ?: triggeredAtMs
            if (candidateTs <= lastPostTs) return false
            if (existingPoints.size >= effectiveCap) return false
            return if (candidateTs >= horizonEndMs) {
                candidateTs <= horizonEndMs + RESOLUTION_CAPTURE_GRACE_MS &&
                    existingPoints.none { it.timestampMs >= horizonEndMs }
            } else {
                val intermediateSlots = effectiveCap - 1
                if (intermediateSlots <= 0 || existingPoints.size >= intermediateSlots) return false
                val horizonMs = (horizonEndMs - triggeredAtMs).coerceAtLeast(1L)
                val candidateBucket = postTriggerBucket(triggeredAtMs, horizonMs, candidateTs, intermediateSlots)
                val lastBucket = existingPoints.lastOrNull()?.let {
                    postTriggerBucket(triggeredAtMs, horizonMs, it.timestampMs, intermediateSlots)
                } ?: -1
                candidateBucket > lastBucket
            }
        }

        private val NON_DIRECTIONAL_SIDE_PHRASES = Regex(
            "SHORT[ _]COVER(?:ING)?|SHORT[ _]TRAP|SHORT[ _]SQUEEZE|LONG[ _]TRAP|LONG[ _]EXIT|LONG[ _]LIQ"
        )
        private val EXPLICIT_SIDE_TOKEN = Regex("(?:^|[^A-Z0-9])(LONG|SHORT)(?:$|[^A-Z0-9])")

        private fun inferExpectedSideFromText(tag: String, ruleName: String): String? {
            val sanitized = "$tag $ruleName"
                .uppercase(Locale.US)
                .replace(NON_DIRECTIONAL_SIDE_PHRASES, " ")
            EXPLICIT_SIDE_TOKEN.find(sanitized)?.groupValues?.getOrNull(1)?.let { return it }
            return when {
                sanitized.contains("A_PLUS") || sanitized.contains("BULL") -> PaperBotEngine.SIDE_LONG
                sanitized.contains("FADE") || sanitized.contains("BEAR") -> PaperBotEngine.SIDE_SHORT
                else -> null
            }
        }

        private fun normalizeLoadedOutcomes(
            rawOutcomes: List<TrackedOutcomeEvent>
        ): Pair<List<TrackedOutcomeEvent>, Boolean> {
            var repaired = false
            val decodedRuleSideCache = HashMap<String, String?>()
            val outcomes = rawOutcomes.take(MAX_TRACKED_OUTCOMES).map { outcome ->
                val snapshotSide = outcome.ruleSnapshotJson
                    ?.takeIf { it.isNotBlank() }
                    ?.let { raw ->
                        decodedRuleSideCache.getOrPut(raw) {
                            runCatching { RuleJson.json.decodeFromString<TelemetryRule>(raw) }
                                .getOrNull()
                                ?.actions
                                ?.filterIsInstance<PaperBotAction>()
                                ?.firstOrNull()
                                ?.side
                                ?.trim()
                                ?.uppercase(Locale.US)
                                ?.takeIf { it == PaperBotEngine.SIDE_LONG || it == PaperBotEngine.SIDE_SHORT }
                        }
                    }
                val inferredSide = snapshotSide ?: inferExpectedSideFromText(tag = outcome.tag, ruleName = outcome.ruleName)
                if (inferredSide != null && inferredSide != outcome.expectedSide) {
                    repaired = true
                    outcome.copy(expectedSide = inferredSide)
                } else {
                    outcome
                }
            }
            return outcomes to repaired
        }

        fun formatOutcomesCsv(outcomes: List<TrackedOutcomeEvent>): String {
            val sb = StringBuilder()
            sb.appendLine(
                "id,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes," +
                    "targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct," +
                    "struct,tact,inv,crowd,trade,oiDeltaPct,oi20bPct,effortRatio," +
                    "volScale,change24hPct,confirmedStage,oiRegime,flowRegime,expectedSide,directionalReturnPct," +
                    "resolvedAtMs,exportSchemaVersion"
            )
            for (item in outcomes) {
                val f = item.triggerFeatures
                val resolvedFlowRegime = item.flowRegime.ifBlank { f.flowRegime }
                sb.append(csvCell(item.id)).append(',')
                sb.append(csvCell(item.ruleId)).append(',')
                sb.append(csvCell(item.ruleName)).append(',')
                sb.append(csvCell(item.tag)).append(',')
                sb.append(csvCell(item.symbol)).append(',')
                sb.append(csvCell(item.timeframe)).append(',')
                sb.append(item.triggeredAtMs).append(',')
                sb.append(item.trackOutcomeMinutes).append(',')
                sb.append(item.targetAtMs).append(',')
                sb.append(item.isResolved).append(',')
                sb.append(formatNum(item.entryPrice)).append(',')
                sb.append(item.resolvedPrice?.let { formatNum(it) } ?: "").append(',')
                sb.append(item.forwardReturnPct?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
                sb.append(f.struct).append(',')
                sb.append(f.tact).append(',')
                sb.append(f.inv).append(',')
                sb.append(f.crowd).append(',')
                sb.append(f.trade).append(',')
                sb.append("%.4f".format(Locale.US, f.oiDeltaPct)).append(',')
                sb.append("%.4f".format(Locale.US, f.oi20bPct)).append(',')
                sb.append("%.4f".format(Locale.US, f.effortRatio)).append(',')
                sb.append("%.4f".format(Locale.US, f.volScale)).append(',')
                sb.append("%.4f".format(Locale.US, f.change24hPct)).append(',')
                sb.append(csvCell(f.confirmedStage)).append(',')
                sb.append(csvCell(f.oiRegime)).append(',')
                sb.append(csvCell(resolvedFlowRegime)).append(',')
                sb.append(csvCell(item.expectedSide ?: "")).append(',')
                sb.append(item.effectiveReturnPct?.let { "%.4f".format(Locale.US, it) } ?: "").append(',')
                sb.append(item.resolvedAtMs?.toString() ?: "").append(',')
                sb.append(OUTCOMES_CSV_SCHEMA_VERSION)
                sb.appendLine()
            }
            return sb.toString()
        }

        /**
         * Reads only `trackedOutcomes` from [storageFile] without deserializing `recordedEvents`
         * or `evaluationTraces`, avoiding heavy memory spikes during ContentProvider fallback reads.
         */
        @OptIn(ExperimentalSerializationApi::class)
        fun exportOutcomesCsvFromFile(storageFile: File): String {
            if (!storageFile.exists() || storageFile.length() == 0L) return formatOutcomesCsv(emptyList())
            val archive = runCatching {
                storageFile.inputStream().buffered(STREAM_BUFFER_BYTES).use { input ->
                    RuleJson.json.decodeFromStream<TrackedOutcomesOnlyArchive>(input)
                }
            }.getOrNull() ?: return formatOutcomesCsv(emptyList())
            val (outcomes, _) = normalizeLoadedOutcomes(archive.trackedOutcomes)
            return formatOutcomesCsv(outcomes)
        }

        fun resolveEventPostTriggerPoints(
            event: RecordedRuleEvent,
            trackedOutcomes: List<TrackedOutcomeEvent> = emptyList(),
            triggerTs: Long = event.historyPoints.lastOrNull()?.timestampMs
                ?: event.priorHistoryPoints.lastOrNull()?.timestampMs
                ?: event.triggeredAtMs
        ): List<RecordedScanPoint> {
            val postByTs = LinkedHashMap<Long, RecordedScanPoint>()
            for (pt in event.postTriggerPoints) {
                if (pt.timestampMs > triggerTs) {
                    postByTs[pt.timestampMs] = pt
                }
            }
            val matchedOutcome = trackedOutcomes.firstOrNull { out ->
                out.ruleId == event.ruleId &&
                    out.symbol == event.symbol &&
                    out.timeframe == event.timeframe &&
                    abs(out.triggeredAtMs - event.triggeredAtMs) <= EVENT_MATCH_TOLERANCE_MS
            }
            if (matchedOutcome != null) {
                for (pt in matchedOutcome.postTriggerPoints) {
                    if (pt.timestampMs > triggerTs && pt.timestampMs !in postByTs) {
                        postByTs[pt.timestampMs] = pt
                    }
                }
            }
            return postByTs.values.sortedBy { it.timestampMs }
        }

        fun resolveOutcomeTrajectory(
            outcome: TrackedOutcomeEvent,
            recordedEvents: List<RecordedRuleEvent> = emptyList(),
            allowNeighborBackfill: Boolean = true
        ): OutcomeTrajectory {
            val matchedEvent = matchRecordedEventForOutcome(outcome, recordedEvents)

            val dedupedPre = if (matchedEvent != null) {
                val byTs = LinkedHashMap<Long, RecordedScanPoint>()
                for (pt in matchedEvent.priorHistoryPoints) {
                    byTs[pt.timestampMs] = pt
                }
                for (pt in matchedEvent.historyPoints) {
                    byTs[pt.timestampMs] = pt
                }
                byTs.values.sortedBy { it.timestampMs }
            } else {
                emptyList()
            }

            val enrichedPre = if (
                allowNeighborBackfill &&
                matchedEvent != null &&
                dedupedPre.isNotEmpty() &&
                dedupedPre.size < TelemetryHistoryBuffer.MAX_HISTORY_SCANS
            ) {
                val earliestTs = dedupedPre.first().timestampMs
                val minWindowTs = (earliestTs - SPARSE_PRE_BACKFILL_WINDOW_MS).coerceAtLeast(0L)
                val needed = TelemetryHistoryBuffer.MAX_HISTORY_SCANS - dedupedPre.size
                val earlierByTs = LinkedHashMap<Long, RecordedScanPoint>()
                for (evt in recordedEvents) {
                    if (evt.id == matchedEvent.id ||
                        evt.symbol != outcome.symbol ||
                        evt.timeframe != outcome.timeframe
                    ) {
                        continue
                    }
                    for (pt in evt.priorHistoryPoints) {
                        if (pt.timestampMs in minWindowTs until earliestTs) {
                            earlierByTs[pt.timestampMs] = pt
                        }
                    }
                    for (pt in evt.historyPoints) {
                        if (pt.timestampMs in minWindowTs until earliestTs) {
                            earlierByTs[pt.timestampMs] = pt
                        }
                    }
                    for (pt in evt.postTriggerPoints) {
                        if (pt.timestampMs in minWindowTs until earliestTs) {
                            earlierByTs[pt.timestampMs] = pt
                        }
                    }
                }
                val backfill = earlierByTs.values
                    .sortedBy { it.timestampMs }
                    .takeLast(needed)
                backfill + dedupedPre
            } else {
                dedupedPre
            }

            val hasRecordedPre = matchedEvent != null && enrichedPre.isNotEmpty()
            val prePoints = if (hasRecordedPre) enrichedPre else listOf(outcome.triggerFeatures)
            val historySource = if (hasRecordedPre) {
                HISTORY_SOURCE_RECORDED_EVENT
            } else {
                HISTORY_SOURCE_TRIGGER_FALLBACK
            }

            val t0Ts = prePoints.last().timestampMs
            val postByTs = LinkedHashMap<Long, RecordedScanPoint>()
            for (pt in outcome.postTriggerPoints) {
                if (pt.timestampMs > t0Ts) {
                    postByTs[pt.timestampMs] = pt
                }
            }
            if (matchedEvent != null) {
                for (pt in matchedEvent.postTriggerPoints) {
                    if (pt.timestampMs > t0Ts && pt.timestampMs !in postByTs) {
                        postByTs[pt.timestampMs] = pt
                    }
                }
            }
            val postPoints = postByTs.values.sortedBy { it.timestampMs }

            val steps = ArrayList<OutcomeScanStep>(prePoints.size + postPoints.size)
            val triggerIdx = prePoints.lastIndex
            for (i in prePoints.indices) {
                val offset = i - triggerIdx
                val label = if (offset == 0) "t0" else "t$offset"
                val phase = if (offset == 0) "TRIGGER" else "PRE_TRIGGER"
                steps.add(
                    OutcomeScanStep(
                        scanLabel = label,
                        scanOffset = offset,
                        scanPhase = phase,
                        point = prePoints[i]
                    )
                )
            }
            for ((idx, pt) in postPoints.withIndex()) {
                val offset = idx + 1
                steps.add(
                    OutcomeScanStep(
                        scanLabel = "t+$offset",
                        scanOffset = offset,
                        scanPhase = "POST_TRIGGER",
                        point = pt
                    )
                )
            }

            return OutcomeTrajectory(
                outcomeId = outcome.id,
                matchedEventId = matchedEvent?.id,
                historySource = historySource,
                preTriggerPoints = prePoints,
                postTriggerPoints = postPoints,
                steps = steps
            )
        }

        fun formatSingleOutcomeCsv(
            outcome: TrackedOutcomeEvent,
            recordedEvents: List<RecordedRuleEvent> = emptyList()
        ): String {
            val trajectory = resolveOutcomeTrajectory(outcome, recordedEvents)
            val matchedConditions = outcome.matchedConditionsSummary.joinToString(" | ")
            val minutesToMfe = outcome.mfeAtMs?.let {
                ((it - outcome.triggeredAtMs).coerceAtLeast(0L)) / 60_000.0
            }
            val minutesToMae = outcome.maeAtMs?.let {
                ((it - outcome.triggeredAtMs).coerceAtLeast(0L)) / 60_000.0
            }
            val preSummary = outcome.preTriggerSummary
            val mkt = outcome.marketContext
            val sb = StringBuilder()
            sb.appendLine(
                "outcomeId,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes," +
                    "targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct," +
                    "expectedSide,directionalReturnPct,resolvedAtMs," +
                    "maxFavorableExcursionPct,maxAdverseExcursionPct,mfeAtMs,maeAtMs,minutesToMfe,minutesToMae," +
                    "minObservedPrice,maxObservedPrice," +
                    "historySource,matchedEventId,matchedConditionsSummary," +
                    "scanLabel,scanOffset,scanPhase,timestampMs,stepDeltaSec,livePrice," +
                    "struct,tact,inv,crowd,trade,oiDeltaPct,oi20bPct,effortRatio,volScale,change24hPct," +
                    "confirmedStage,oiRegime,flowRegime,bearSubStage,pendingStage,pendingCount,warningFlags," +
                    "isChoppy,isDeadMarket,isHighIntensity,isCleanBull,isCleanBear," +
                    "isAPlusLong,isAPlusShort,isNearEarlyBull,isLeveragedStandoff," +
                    "smpeRatio,smpeRegime,smpeDominance,longAccountPct,shortAccountPct," +
                    "longCapitalDeltaPct,shortCapitalDeltaPct,deltaPct,priceDeltaPct,priceDelta20Pct," +
                    "oiRegime20,oiPercentile50,fundingRatePct,markIndexBasisPct,leverageScore," +
                    "globalLsRatio,crowdingSide,flowEfficiency,directionalEfficiency,effSlope,volSlope," +
                    "persistenceCount,currentRegimeAgeBars,convictionBullPct,consensusState,intentState," +
                    "invVsFlowBias,tradeabilityTier,totalConfidence,rawStruct,rawTact,flowScore," +
                    "rawIntensityYardstick,latestRawMovePct,intensityRatio,quoteVolume24h,activeCandleOpen," +
                    "exitClassification," +
                    "preSummaryScanCount,preSummaryWindowMs,preSummaryPriceChangePct,preSummaryStructDelta," +
                    "preSummaryTactDelta,preSummaryInvDelta,preSummaryCrowdDelta,preSummaryTradeDelta," +
                    "preSummaryOiDeltaAccumPct,preSummaryVolScaleDelta,preSummaryStageTransitions," +
                    "preSummaryMinTradeability,preSummaryMaxCrowding,preSummaryMaxEffortRatio," +
                    "mktCapturedAtMs,mktUniverseSize,mktDeadMarketCount,mktChoppyCount," +
                    "mktBullStageCount,mktBearStageCount,mktRotationStageCount," +
                    "mktAPlusLongCount,mktAPlusShortCount,mktCleanBullCount,mktCleanBearCount," +
                    "mktSqueezeRiskCount,mktLongTrapCount,mktLeveragedStandoffCount," +
                    "mktMedianTradeability,mktMedianCrowding,mktMedianVolScale,mktMedianChange24hPct," +
                    "mktBtcLivePrice,mktBtcConfirmedStage,mktBtcFlowRegime,mktBtcOiRegime," +
                    "mktBtcChange24hPct,mktBtcFundingRatePct," +
                    "ruleSnapshotJson,exportSchemaVersion"
            )
            for (idx in trajectory.steps.indices) {
                val step = trajectory.steps[idx]
                val p = step.point
                val stepDeltaSec: Double? = if (idx == 0) {
                    null
                } else {
                    ((p.timestampMs - trajectory.steps[idx - 1].point.timestampMs).coerceAtLeast(0L)) / 1000.0
                }
                sb.append(csvCell(outcome.id)).append(',')
                sb.append(csvCell(outcome.ruleId)).append(',')
                sb.append(csvCell(outcome.ruleName)).append(',')
                sb.append(csvCell(outcome.tag)).append(',')
                sb.append(csvCell(outcome.symbol)).append(',')
                sb.append(csvCell(outcome.timeframe)).append(',')
                sb.append(outcome.triggeredAtMs).append(',')
                sb.append(outcome.trackOutcomeMinutes).append(',')
                sb.append(outcome.targetAtMs).append(',')
                sb.append(outcome.isResolved).append(',')
                sb.append(formatNum(outcome.entryPrice)).append(',')
                sb.append(outcome.resolvedPrice?.let { formatNum(it) } ?: "").append(',')
                sb.append(formatFixed4(outcome.forwardReturnPct)).append(',')
                sb.append(csvCell(outcome.expectedSide ?: "")).append(',')
                sb.append(formatFixed4(outcome.effectiveReturnPct)).append(',')
                sb.append(outcome.resolvedAtMs?.toString() ?: "").append(',')
                sb.append(formatFixed4(outcome.maxFavorableExcursionPct)).append(',')
                sb.append(formatFixed4(outcome.maxAdverseExcursionPct)).append(',')
                sb.append(outcome.mfeAtMs?.toString() ?: "").append(',')
                sb.append(outcome.maeAtMs?.toString() ?: "").append(',')
                sb.append(formatFixed4(minutesToMfe)).append(',')
                sb.append(formatFixed4(minutesToMae)).append(',')
                sb.append(outcome.minObservedPrice?.let { formatNum(it) } ?: "").append(',')
                sb.append(outcome.maxObservedPrice?.let { formatNum(it) } ?: "").append(',')
                sb.append(csvCell(trajectory.historySource)).append(',')
                sb.append(csvCell(trajectory.matchedEventId ?: "")).append(',')
                sb.append(csvCell(matchedConditions)).append(',')
                sb.append(csvCell(step.scanLabel)).append(',')
                sb.append(step.scanOffset).append(',')
                sb.append(csvCell(step.scanPhase)).append(',')
                sb.append(p.timestampMs).append(',')
                sb.append(stepDeltaSec?.let { formatNum(it) } ?: "").append(',')
                sb.append(formatNum(p.livePrice)).append(',')
                sb.append(p.struct).append(',')
                sb.append(p.tact).append(',')
                sb.append(p.inv).append(',')
                sb.append(p.crowd).append(',')
                sb.append(p.trade).append(',')
                sb.append(formatFixed4(p.oiDeltaPct)).append(',')
                sb.append(formatFixed4(p.oi20bPct)).append(',')
                sb.append(formatFixed4(p.effortRatio)).append(',')
                sb.append(formatFixed4(p.volScale)).append(',')
                sb.append(formatFixed4(p.change24hPct)).append(',')
                sb.append(csvCell(p.confirmedStage)).append(',')
                sb.append(csvCell(p.oiRegime)).append(',')
                sb.append(csvCell(p.flowRegime)).append(',')
                sb.append(csvCell(p.bearSubStage)).append(',')
                sb.append(csvCell(p.pendingStage ?: "")).append(',')
                sb.append(p.pendingCount).append(',')
                sb.append(csvCell(p.warningFlags.joinToString("|"))).append(',')
                sb.append(p.isChoppy).append(',')
                sb.append(p.isDeadMarket).append(',')
                sb.append(p.isHighIntensity).append(',')
                sb.append(p.isCleanBull).append(',')
                sb.append(p.isCleanBear).append(',')
                sb.append(p.isAPlusLong).append(',')
                sb.append(p.isAPlusShort).append(',')
                sb.append(p.isNearEarlyBull).append(',')
                sb.append(p.isLeveragedStandoff).append(',')
                sb.append(formatFixed4(p.smpeRatio)).append(',')
                sb.append(csvCell(p.smpeRegime)).append(',')
                sb.append(csvCell(p.smpeDominance)).append(',')
                sb.append(formatFixed4(p.longAccountPct)).append(',')
                sb.append(formatFixed4(p.shortAccountPct)).append(',')
                sb.append(formatFixed4(p.longCapitalDeltaPct)).append(',')
                sb.append(formatFixed4(p.shortCapitalDeltaPct)).append(',')
                sb.append(formatFixed4(p.deltaPct)).append(',')
                sb.append(formatFixed4(p.priceDeltaPct)).append(',')
                sb.append(formatFixed4(p.priceDelta20Pct)).append(',')
                sb.append(csvCell(p.oiRegime20)).append(',')
                sb.append(formatFixed4(p.oiPercentile50)).append(',')
                sb.append(formatFixed4(p.fundingRatePct)).append(',')
                sb.append(formatFixed4(p.markIndexBasisPct)).append(',')
                sb.append(p.leverageScore).append(',')
                sb.append(formatFixed4(p.globalLsRatio)).append(',')
                sb.append(csvCell(p.crowdingSide)).append(',')
                sb.append(formatFixed4(p.flowEfficiency)).append(',')
                sb.append(formatFixed4(p.directionalEfficiency)).append(',')
                sb.append(formatFixed4(p.effSlope)).append(',')
                sb.append(formatFixed4(p.volSlope)).append(',')
                sb.append(p.persistenceCount).append(',')
                sb.append(p.currentRegimeAgeBars).append(',')
                sb.append(p.convictionBullPct).append(',')
                sb.append(csvCell(p.consensusState)).append(',')
                sb.append(csvCell(p.intentState)).append(',')
                sb.append(csvCell(p.invVsFlowBias)).append(',')
                sb.append(csvCell(p.tradeabilityTier)).append(',')
                sb.append(p.totalConfidence).append(',')
                sb.append(p.rawStruct).append(',')
                sb.append(p.rawTact).append(',')
                sb.append(p.flowScore).append(',')
                sb.append(formatFixed4(p.rawIntensityYardstick)).append(',')
                sb.append(formatFixed4(p.latestRawMovePct)).append(',')
                sb.append(formatFixed4(p.intensityRatio)).append(',')
                sb.append(formatNum(p.quoteVolume24h)).append(',')
                sb.append(formatNum(p.activeCandleOpen)).append(',')
                sb.append(csvCell(p.exitClassification)).append(',')
                sb.append(preSummary?.scanCount?.toString() ?: "").append(',')
                sb.append(preSummary?.windowDurationMs?.toString() ?: "").append(',')
                sb.append(formatFixed4(preSummary?.priceChangeOverWindowPct)).append(',')
                sb.append(preSummary?.structDelta?.toString() ?: "").append(',')
                sb.append(preSummary?.tactDelta?.toString() ?: "").append(',')
                sb.append(preSummary?.invDelta?.toString() ?: "").append(',')
                sb.append(preSummary?.crowdDelta?.toString() ?: "").append(',')
                sb.append(preSummary?.tradeDelta?.toString() ?: "").append(',')
                sb.append(formatFixed4(preSummary?.oiDeltaAccumPct)).append(',')
                sb.append(formatFixed4(preSummary?.volScaleDelta)).append(',')
                sb.append(preSummary?.stageTransitionCount?.toString() ?: "").append(',')
                sb.append(preSummary?.minTradeability?.toString() ?: "").append(',')
                sb.append(preSummary?.maxCrowding?.toString() ?: "").append(',')
                sb.append(formatFixed4(preSummary?.maxEffortRatio)).append(',')
                sb.append(mkt?.capturedAtMs?.toString() ?: "").append(',')
                sb.append(mkt?.universeSize?.toString() ?: "").append(',')
                sb.append(mkt?.deadMarketCount?.toString() ?: "").append(',')
                sb.append(mkt?.choppyCount?.toString() ?: "").append(',')
                sb.append(mkt?.bullStageCount?.toString() ?: "").append(',')
                sb.append(mkt?.bearStageCount?.toString() ?: "").append(',')
                sb.append(mkt?.rotationStageCount?.toString() ?: "").append(',')
                sb.append(mkt?.aPlusLongCount?.toString() ?: "").append(',')
                sb.append(mkt?.aPlusShortCount?.toString() ?: "").append(',')
                sb.append(mkt?.cleanBullCount?.toString() ?: "").append(',')
                sb.append(mkt?.cleanBearCount?.toString() ?: "").append(',')
                sb.append(mkt?.squeezeRiskCount?.toString() ?: "").append(',')
                sb.append(mkt?.longTrapCount?.toString() ?: "").append(',')
                sb.append(mkt?.leveragedStandoffCount?.toString() ?: "").append(',')
                sb.append(mkt?.medianTradeability?.toString() ?: "").append(',')
                sb.append(mkt?.medianCrowding?.toString() ?: "").append(',')
                sb.append(formatFixed4(mkt?.medianVolScale)).append(',')
                sb.append(formatFixed4(mkt?.medianChange24hPct)).append(',')
                sb.append(mkt?.btcLivePrice?.let { formatNum(it) } ?: "").append(',')
                sb.append(csvCell(mkt?.btcConfirmedStage ?: "")).append(',')
                sb.append(csvCell(mkt?.btcFlowRegime ?: "")).append(',')
                sb.append(csvCell(mkt?.btcOiRegime ?: "")).append(',')
                sb.append(formatFixed4(mkt?.btcChange24hPct)).append(',')
                sb.append(formatFixed4(mkt?.btcFundingRatePct)).append(',')
                sb.append(csvCell(outcome.ruleSnapshotJson ?: "")).append(',')
                sb.append(SINGLE_OUTCOME_CSV_SCHEMA_VERSION)
                sb.appendLine()
            }
            return sb.toString()
        }

        private fun matchRecordedEventForOutcome(
            outcome: TrackedOutcomeEvent,
            candidateEvents: List<RecordedRuleEvent>
        ): RecordedRuleEvent? {
            if (candidateEvents.isEmpty()) return null
            val candidates = candidateEvents.filter {
                it.ruleId == outcome.ruleId &&
                    it.symbol == outcome.symbol &&
                    it.timeframe == outcome.timeframe
            }
            if (candidates.isEmpty()) return null
            val exactMatches = candidates.filter { it.triggeredAtMs == outcome.triggeredAtMs }
            return if (exactMatches.isNotEmpty()) {
                exactMatches.maxWithOrNull(
                    compareBy<RecordedRuleEvent>(
                        { it.priorHistoryPoints.size + it.historyPoints.size },
                        { if (it.triggerSource == "RECORD_ACTION") 1 else 0 }
                    )
                )
            } else {
                candidates
                    .filter { abs(it.triggeredAtMs - outcome.triggeredAtMs) <= EVENT_MATCH_TOLERANCE_MS }
                    .minWithOrNull(
                        compareBy<RecordedRuleEvent>(
                            { abs(it.triggeredAtMs - outcome.triggeredAtMs) },
                            { -(it.priorHistoryPoints.size + it.historyPoints.size) }
                        )
                    )
            }
        }

        @OptIn(ExperimentalSerializationApi::class)
        fun streamBulkTrajectoriesCsvFromFile(
            storageFile: File,
            outputStream: OutputStream
        ): BulkTrajectoryExportResult {
            val writer = BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8), STREAM_BUFFER_BYTES)
            val result = if (!storageFile.exists() || storageFile.length() == 0L) {
                writeBulkTrajectoriesCsv(writer, emptyList(), emptyList())
            } else {
                val archive = runCatching {
                    storageFile.inputStream().buffered(STREAM_BUFFER_BYTES).use { input ->
                        RuleJson.json.decodeFromStream<BulkTrajectoriesOnlyArchive>(input)
                    }
                }.getOrNull()
                if (archive == null) {
                    writeBulkTrajectoriesCsv(writer, emptyList(), emptyList())
                } else {
                    val (outcomes, _) = normalizeLoadedOutcomes(archive.trackedOutcomes)
                    val events = archive.recordedEvents.take(MAX_RECORDED_EVENTS)
                    writeBulkTrajectoriesCsv(writer, outcomes, events)
                }
            }
            writer.flush()
            return result
        }

        fun writeBulkTrajectoriesCsv(
            writer: Writer,
            outcomes: List<TrackedOutcomeEvent>,
            recordedEvents: List<RecordedRuleEvent> = emptyList()
        ): BulkTrajectoryExportResult {
            writer.append(
                "outcomeId,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs," +
                    "trackOutcomeMinutes,targetAtMs,isResolved,outcomeStatus," +
                    "entryPrice,resolvedPrice,forwardReturnPct," +
                    "expectedSide,directionalReturnPct,resolvedAtMs," +
                    "maxFavorableExcursionPct,maxAdverseExcursionPct,mfeAtMs,maeAtMs,minutesToMfe,minutesToMae," +
                    "minObservedPrice,maxObservedPrice," +
                    "historySource,matchedEventId," +
                    "requestedPreScans,actualPreScans,preCoverageStatus," +
                    "requestedPostScans,actualPostScans,postCoverageStatus," +
                    "matchedConditionsSummary," +
                    "scanLabel,scanOffset,scanPhase,timestampMs,stepDeltaSec,livePrice," +
                    "struct,tact,inv,crowd,trade,oiDeltaPct,oi20bPct,effortRatio,volScale,change24hPct," +
                    "confirmedStage,oiRegime,flowRegime,bearSubStage,pendingStage,pendingCount,warningFlags," +
                    "isChoppy,isDeadMarket,isHighIntensity,isCleanBull,isCleanBear," +
                    "isAPlusLong,isAPlusShort,isNearEarlyBull,isLeveragedStandoff," +
                    "smpeRatio,smpeRegime,smpeDominance,longAccountPct,shortAccountPct," +
                    "longCapitalDeltaPct,shortCapitalDeltaPct,deltaPct,priceDeltaPct,priceDelta20Pct," +
                    "oiRegime20,oiPercentile50,fundingRatePct,markIndexBasisPct,leverageScore," +
                    "globalLsRatio,crowdingSide,flowEfficiency,directionalEfficiency,effSlope,volSlope," +
                    "persistenceCount,currentRegimeAgeBars,convictionBullPct,consensusState,intentState," +
                    "invVsFlowBias,tradeabilityTier,totalConfidence,rawStruct,rawTact,flowScore," +
                    "rawIntensityYardstick,latestRawMovePct,intensityRatio,quoteVolume24h,activeCandleOpen," +
                    "exitClassification," +
                    "preSummaryScanCount,preSummaryWindowMs,preSummaryPriceChangePct,preSummaryStructDelta," +
                    "preSummaryTactDelta,preSummaryInvDelta,preSummaryCrowdDelta,preSummaryTradeDelta," +
                    "preSummaryOiDeltaAccumPct,preSummaryVolScaleDelta,preSummaryStageTransitions," +
                    "preSummaryMinTradeability,preSummaryMaxCrowding,preSummaryMaxEffortRatio," +
                    "mktCapturedAtMs,mktUniverseSize,mktDeadMarketCount,mktChoppyCount," +
                    "mktBullStageCount,mktBearStageCount,mktRotationStageCount," +
                    "mktAPlusLongCount,mktAPlusShortCount,mktCleanBullCount,mktCleanBearCount," +
                    "mktSqueezeRiskCount,mktLongTrapCount,mktLeveragedStandoffCount," +
                    "mktMedianTradeability,mktMedianCrowding,mktMedianVolScale,mktMedianChange24hPct," +
                    "mktBtcLivePrice,mktBtcConfirmedStage,mktBtcFlowRegime,mktBtcOiRegime," +
                    "mktBtcChange24hPct,mktBtcFundingRatePct," +
                    "ruleSnapshotJson,exportSchemaVersion\n"
            )

            val eventsByKey = HashMap<Triple<String, String, String>, MutableList<RecordedRuleEvent>>(recordedEvents.size)
            for (evt in recordedEvents) {
                eventsByKey
                    .getOrPut(Triple(evt.ruleId, evt.symbol, evt.timeframe)) { ArrayList(2) }
                    .add(evt)
            }
            val decodedRuleCache = HashMap<String, TelemetryRule?>()
            val sb = StringBuilder(1024)
            var totalRows = 0

            for (outcome in outcomes) {
                val keyEvents = eventsByKey[Triple(outcome.ruleId, outcome.symbol, outcome.timeframe)].orEmpty()
                val matchedEvent = matchRecordedEventForOutcome(outcome, keyEvents)
                val trajectory = resolveOutcomeTrajectory(
                    outcome = outcome,
                    recordedEvents = keyEvents,
                    allowNeighborBackfill = false
                )

                val decodedRule = outcome.ruleSnapshotJson?.let { raw ->
                    decodedRuleCache.getOrPut(raw) {
                        runCatching { RuleJson.json.decodeFromString<TelemetryRule>(raw) }.getOrNull()
                    }
                }
                val recAction = decodedRule?.actions?.filterIsInstance<RecordEventAction>()?.firstOrNull()
                val tagAction = decodedRule?.actions?.filterIsInstance<TagEventAction>()?.firstOrNull()

                val requestedPreScans: Int? = when {
                    matchedEvent?.requestedPreTriggerScans != null -> matchedEvent.requestedPreTriggerScans
                    decodedRule != null && recAction == null -> 0
                    else -> null
                }
                val actualPreScans = (trajectory.preTriggerPoints.size - 1).coerceAtLeast(0)
                val preTrimmed = matchedEvent?.preHistoryTrimmed == true
                val preCoverageStatus = when {
                    preTrimmed -> "MEMORY_TRIMMED"
                    requestedPreScans == null -> "UNKNOWN_LEGACY"
                    requestedPreScans == 0 && actualPreScans == 0 -> "INTENTIONALLY_OMITTED"
                    actualPreScans >= requestedPreScans -> "COMPLETE"
                    else -> "PARTIAL"
                }

                val requestedPostScans: Int? = outcome.maxPostTriggerScans
                    ?: matchedEvent?.maxPostTriggerScans
                    ?: recAction?.postTriggerScans
                    ?: tagAction?.postTriggerScans
                    ?: if (decodedRule != null) DEFAULT_POST_TRIGGER_SCANS else null
                val actualPostScans = trajectory.postTriggerPoints.size
                val postTrimmed = outcome.postHistoryTrimmed || matchedEvent?.postHistoryTrimmed == true
                val postCoverageStatus = when {
                    postTrimmed -> "MEMORY_TRIMMED"
                    requestedPostScans == null -> "UNKNOWN_LEGACY"
                    requestedPostScans == 0 && actualPostScans == 0 -> "INTENTIONALLY_OMITTED"
                    !outcome.isResolved -> "INCOMPLETE_PENDING"
                    actualPostScans >= requestedPostScans -> "COMPLETE"
                    else -> "PARTIAL_MISSED_SCANS"
                }

                val outcomeStatus = if (outcome.isResolved) "RESOLVED" else "PENDING"
                val matchedConditions = outcome.matchedConditionsSummary.joinToString(" | ")
                val minutesToMfe = outcome.mfeAtMs?.let {
                    ((it - outcome.triggeredAtMs).coerceAtLeast(0L)) / 60_000.0
                }
                val minutesToMae = outcome.maeAtMs?.let {
                    ((it - outcome.triggeredAtMs).coerceAtLeast(0L)) / 60_000.0
                }
                val preSummary = outcome.preTriggerSummary
                val mkt = outcome.marketContext

                for (idx in trajectory.steps.indices) {
                    val step = trajectory.steps[idx]
                    val p = step.point
                    val isTriggerRow = step.scanPhase == "TRIGGER"
                    val stepDeltaSec: Double? = if (idx == 0) {
                        null
                    } else {
                        ((p.timestampMs - trajectory.steps[idx - 1].point.timestampMs).coerceAtLeast(0L)) / 1000.0
                    }

                    sb.setLength(0)
                    sb.append(csvCell(outcome.id)).append(',')
                    sb.append(csvCell(outcome.ruleId)).append(',')
                    sb.append(csvCell(outcome.ruleName)).append(',')
                    sb.append(csvCell(outcome.tag)).append(',')
                    sb.append(csvCell(outcome.symbol)).append(',')
                    sb.append(csvCell(outcome.timeframe)).append(',')
                    sb.append(outcome.triggeredAtMs).append(',')

                    if (isTriggerRow) {
                        sb.append(outcome.trackOutcomeMinutes).append(',')
                        sb.append(outcome.targetAtMs).append(',')
                        sb.append(outcome.isResolved).append(',')
                        sb.append(outcomeStatus).append(',')
                        sb.append(formatNum(outcome.entryPrice)).append(',')
                        sb.append(outcome.resolvedPrice?.let { formatNum(it) } ?: "").append(',')
                        sb.append(formatFixed4(outcome.forwardReturnPct)).append(',')
                        sb.append(csvCell(outcome.expectedSide ?: "")).append(',')
                        sb.append(formatFixed4(outcome.effectiveReturnPct)).append(',')
                        sb.append(outcome.resolvedAtMs?.toString() ?: "").append(',')
                        sb.append(formatFixed4(outcome.maxFavorableExcursionPct)).append(',')
                        sb.append(formatFixed4(outcome.maxAdverseExcursionPct)).append(',')
                        sb.append(outcome.mfeAtMs?.toString() ?: "").append(',')
                        sb.append(outcome.maeAtMs?.toString() ?: "").append(',')
                        sb.append(formatFixed4(minutesToMfe)).append(',')
                        sb.append(formatFixed4(minutesToMae)).append(',')
                        sb.append(outcome.minObservedPrice?.let { formatNum(it) } ?: "").append(',')
                        sb.append(outcome.maxObservedPrice?.let { formatNum(it) } ?: "").append(',')
                        sb.append(csvCell(trajectory.historySource)).append(',')
                        sb.append(csvCell(trajectory.matchedEventId ?: "")).append(',')
                        sb.append(requestedPreScans?.toString() ?: "").append(',')
                        sb.append(actualPreScans).append(',')
                        sb.append(preCoverageStatus).append(',')
                        sb.append(requestedPostScans?.toString() ?: "").append(',')
                        sb.append(actualPostScans).append(',')
                        sb.append(postCoverageStatus).append(',')
                        sb.append(csvCell(matchedConditions)).append(',')
                    } else {
                        repeat(BULK_TRIGGER_ONLY_OUTCOME_COLS) { sb.append(',') }
                    }

                    sb.append(csvCell(step.scanLabel)).append(',')
                    sb.append(step.scanOffset).append(',')
                    sb.append(csvCell(step.scanPhase)).append(',')
                    sb.append(p.timestampMs).append(',')
                    sb.append(stepDeltaSec?.let { formatNum(it) } ?: "").append(',')
                    sb.append(formatNum(p.livePrice)).append(',')
                    sb.append(p.struct).append(',')
                    sb.append(p.tact).append(',')
                    sb.append(p.inv).append(',')
                    sb.append(p.crowd).append(',')
                    sb.append(p.trade).append(',')
                    sb.append(formatFixed4(p.oiDeltaPct)).append(',')
                    sb.append(formatFixed4(p.oi20bPct)).append(',')
                    sb.append(formatFixed4(p.effortRatio)).append(',')
                    sb.append(formatFixed4(p.volScale)).append(',')
                    sb.append(formatFixed4(p.change24hPct)).append(',')
                    sb.append(csvCell(p.confirmedStage)).append(',')
                    sb.append(csvCell(p.oiRegime)).append(',')
                    sb.append(csvCell(p.flowRegime)).append(',')
                    sb.append(csvCell(p.bearSubStage)).append(',')
                    sb.append(csvCell(p.pendingStage ?: "")).append(',')
                    sb.append(p.pendingCount).append(',')
                    sb.append(csvCell(p.warningFlags.joinToString("|"))).append(',')
                    sb.append(p.isChoppy).append(',')
                    sb.append(p.isDeadMarket).append(',')
                    sb.append(p.isHighIntensity).append(',')
                    sb.append(p.isCleanBull).append(',')
                    sb.append(p.isCleanBear).append(',')
                    sb.append(p.isAPlusLong).append(',')
                    sb.append(p.isAPlusShort).append(',')
                    sb.append(p.isNearEarlyBull).append(',')
                    sb.append(p.isLeveragedStandoff).append(',')
                    sb.append(formatFixed4(p.smpeRatio)).append(',')
                    sb.append(csvCell(p.smpeRegime)).append(',')
                    sb.append(csvCell(p.smpeDominance)).append(',')
                    sb.append(formatFixed4(p.longAccountPct)).append(',')
                    sb.append(formatFixed4(p.shortAccountPct)).append(',')
                    sb.append(formatFixed4(p.longCapitalDeltaPct)).append(',')
                    sb.append(formatFixed4(p.shortCapitalDeltaPct)).append(',')
                    sb.append(formatFixed4(p.deltaPct)).append(',')
                    sb.append(formatFixed4(p.priceDeltaPct)).append(',')
                    sb.append(formatFixed4(p.priceDelta20Pct)).append(',')
                    sb.append(csvCell(p.oiRegime20)).append(',')
                    sb.append(formatFixed4(p.oiPercentile50)).append(',')
                    sb.append(formatFixed4(p.fundingRatePct)).append(',')
                    sb.append(formatFixed4(p.markIndexBasisPct)).append(',')
                    sb.append(p.leverageScore).append(',')
                    sb.append(formatFixed4(p.globalLsRatio)).append(',')
                    sb.append(csvCell(p.crowdingSide)).append(',')
                    sb.append(formatFixed4(p.flowEfficiency)).append(',')
                    sb.append(formatFixed4(p.directionalEfficiency)).append(',')
                    sb.append(formatFixed4(p.effSlope)).append(',')
                    sb.append(formatFixed4(p.volSlope)).append(',')
                    sb.append(p.persistenceCount).append(',')
                    sb.append(p.currentRegimeAgeBars).append(',')
                    sb.append(p.convictionBullPct).append(',')
                    sb.append(csvCell(p.consensusState)).append(',')
                    sb.append(csvCell(p.intentState)).append(',')
                    sb.append(csvCell(p.invVsFlowBias)).append(',')
                    sb.append(csvCell(p.tradeabilityTier)).append(',')
                    sb.append(p.totalConfidence).append(',')
                    sb.append(p.rawStruct).append(',')
                    sb.append(p.rawTact).append(',')
                    sb.append(p.flowScore).append(',')
                    sb.append(formatFixed4(p.rawIntensityYardstick)).append(',')
                    sb.append(formatFixed4(p.latestRawMovePct)).append(',')
                    sb.append(formatFixed4(p.intensityRatio)).append(',')
                    sb.append(formatNum(p.quoteVolume24h)).append(',')
                    sb.append(formatNum(p.activeCandleOpen)).append(',')
                    sb.append(csvCell(p.exitClassification)).append(',')

                    if (isTriggerRow) {
                        sb.append(preSummary?.scanCount?.toString() ?: "").append(',')
                        sb.append(preSummary?.windowDurationMs?.toString() ?: "").append(',')
                        sb.append(formatFixed4(preSummary?.priceChangeOverWindowPct)).append(',')
                        sb.append(preSummary?.structDelta?.toString() ?: "").append(',')
                        sb.append(preSummary?.tactDelta?.toString() ?: "").append(',')
                        sb.append(preSummary?.invDelta?.toString() ?: "").append(',')
                        sb.append(preSummary?.crowdDelta?.toString() ?: "").append(',')
                        sb.append(preSummary?.tradeDelta?.toString() ?: "").append(',')
                        sb.append(formatFixed4(preSummary?.oiDeltaAccumPct)).append(',')
                        sb.append(formatFixed4(preSummary?.volScaleDelta)).append(',')
                        sb.append(preSummary?.stageTransitionCount?.toString() ?: "").append(',')
                        sb.append(preSummary?.minTradeability?.toString() ?: "").append(',')
                        sb.append(preSummary?.maxCrowding?.toString() ?: "").append(',')
                        sb.append(formatFixed4(preSummary?.maxEffortRatio)).append(',')
                        sb.append(mkt?.capturedAtMs?.toString() ?: "").append(',')
                        sb.append(mkt?.universeSize?.toString() ?: "").append(',')
                        sb.append(mkt?.deadMarketCount?.toString() ?: "").append(',')
                        sb.append(mkt?.choppyCount?.toString() ?: "").append(',')
                        sb.append(mkt?.bullStageCount?.toString() ?: "").append(',')
                        sb.append(mkt?.bearStageCount?.toString() ?: "").append(',')
                        sb.append(mkt?.rotationStageCount?.toString() ?: "").append(',')
                        sb.append(mkt?.aPlusLongCount?.toString() ?: "").append(',')
                        sb.append(mkt?.aPlusShortCount?.toString() ?: "").append(',')
                        sb.append(mkt?.cleanBullCount?.toString() ?: "").append(',')
                        sb.append(mkt?.cleanBearCount?.toString() ?: "").append(',')
                        sb.append(mkt?.squeezeRiskCount?.toString() ?: "").append(',')
                        sb.append(mkt?.longTrapCount?.toString() ?: "").append(',')
                        sb.append(mkt?.leveragedStandoffCount?.toString() ?: "").append(',')
                        sb.append(mkt?.medianTradeability?.toString() ?: "").append(',')
                        sb.append(mkt?.medianCrowding?.toString() ?: "").append(',')
                        sb.append(formatFixed4(mkt?.medianVolScale)).append(',')
                        sb.append(formatFixed4(mkt?.medianChange24hPct)).append(',')
                        sb.append(mkt?.btcLivePrice?.let { formatNum(it) } ?: "").append(',')
                        sb.append(csvCell(mkt?.btcConfirmedStage ?: "")).append(',')
                        sb.append(csvCell(mkt?.btcFlowRegime ?: "")).append(',')
                        sb.append(csvCell(mkt?.btcOiRegime ?: "")).append(',')
                        sb.append(formatFixed4(mkt?.btcChange24hPct)).append(',')
                        sb.append(formatFixed4(mkt?.btcFundingRatePct)).append(',')
                        sb.append(csvCell(outcome.ruleSnapshotJson ?: "")).append(',')
                    } else {
                        repeat(BULK_TRIGGER_ONLY_TAIL_COLS) { sb.append(',') }
                    }

                    sb.append(BULK_TRAJECTORY_CSV_SCHEMA_VERSION).append('\n')
                    writer.append(sb)
                    totalRows++
                }
            }

            return BulkTrajectoryExportResult(
                outcomeCount = outcomes.size,
                rowCount = totalRows
            )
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
            if (!value.isFinite()) return ""
            if (value == 0.0) return "0"
            return "%.8f".format(Locale.US, value).trimEnd('0').trimEnd('.').ifEmpty { "0" }
        }

        private fun formatFixed4(value: Double?): String {
            if (value == null || !value.isFinite()) return ""
            return "%.4f".format(Locale.US, value)
        }

        fun buildTrajectoryContextSummary(points: List<RecordedScanPoint>): TrajectoryContextSummary? {
            if (points.isEmpty()) return null
            val first = points.first()
            val last = points.last()
            val priceChangePct = if (first.livePrice > 0.0) {
                ((last.livePrice - first.livePrice) / first.livePrice) * 100.0
            } else {
                0.0
            }
            var transitions = 0
            var minTrade = first.trade
            var maxCrowd = first.crowd
            var maxEffort = first.effortRatio
            for (i in points.indices) {
                val pt = points[i]
                if (i > 0 && pt.confirmedStage != points[i - 1].confirmedStage) {
                    transitions++
                }
                if (pt.trade < minTrade) minTrade = pt.trade
                if (pt.crowd > maxCrowd) maxCrowd = pt.crowd
                if (pt.effortRatio > maxEffort) maxEffort = pt.effortRatio
            }
            return TrajectoryContextSummary(
                scanCount = points.size,
                windowDurationMs = (last.timestampMs - first.timestampMs).coerceAtLeast(0L),
                priceChangeOverWindowPct = priceChangePct,
                structDelta = last.struct - first.struct,
                tactDelta = last.tact - first.tact,
                invDelta = last.inv - first.inv,
                crowdDelta = last.crowd - first.crowd,
                tradeDelta = last.trade - first.trade,
                oiDeltaAccumPct = last.oi20bPct - first.oi20bPct,
                volScaleDelta = last.volScale - first.volScale,
                stageTransitionCount = transitions,
                minTradeability = minTrade,
                maxCrowding = maxCrowd,
                maxEffortRatio = maxEffort
            )
        }
    }
}
