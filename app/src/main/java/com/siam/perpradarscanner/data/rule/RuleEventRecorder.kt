package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.WarningFlag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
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
    val exitClassification: String = ""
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
            }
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
    val triggerSource: String = "RECORD_ACTION"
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
    val maxObservedPrice: Double? = null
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

@Serializable
private data class RuleEventsArchive(
    val recordedEvents: List<RecordedRuleEvent> = emptyList(),
    val trackedOutcomes: List<TrackedOutcomeEvent> = emptyList(),
    val evaluationTraces: List<RuleEvaluationTrace> = emptyList()
)

class RuleEventRecorder(
    private val storageFile: File,
    private val readOnly: Boolean = false
) {

    constructor(context: Context, readOnly: Boolean = false) :
        this(File(context.filesDir, FILE_NAME), readOnly = readOnly)

    private val lock = Any()
    private val idCounter = AtomicLong(1L)
    private val pendingSymbolTargets = ConcurrentHashMap<String, Long>()

    private val _recordedEvents = MutableStateFlow<List<RecordedRuleEvent>>(emptyList())
    val recordedEvents: StateFlow<List<RecordedRuleEvent>> = _recordedEvents.asStateFlow()

    private val _trackedOutcomes = MutableStateFlow<List<TrackedOutcomeEvent>>(emptyList())
    val trackedOutcomes: StateFlow<List<TrackedOutcomeEvent>> = _trackedOutcomes.asStateFlow()

    private val _evaluationTraces = MutableStateFlow<List<RuleEvaluationTrace>>(emptyList())
    val evaluationTraces: StateFlow<List<RuleEvaluationTrace>> = _evaluationTraces.asStateFlow()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() = synchronized(lock) {
        if (!storageFile.exists()) return@synchronized
        val archive = runCatching {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) null else RuleJson.json.decodeFromString<RuleEventsArchive>(raw)
        }.getOrNull() ?: return@synchronized

        val events = archive.recordedEvents.take(MAX_RECORDED_EVENTS)
        var repaired = false
        val outcomes = archive.trackedOutcomes.take(MAX_TRACKED_OUTCOMES).map { outcome ->
            val inferredSide = inferExpectedSideFromText(tag = outcome.tag, ruleName = outcome.ruleName)
            if (inferredSide != null && inferredSide != outcome.expectedSide) {
                repaired = true
                outcome.copy(expectedSide = inferredSide)
            } else {
                outcome
            }
        }
        val traces = archive.evaluationTraces.take(MAX_EVALUATION_TRACES)
        _recordedEvents.value = events
        _trackedOutcomes.value = outcomes
        _evaluationTraces.value = traces
        rebuildPendingIndex(outcomes)
        if (!readOnly && repaired) {
            persistAtomically()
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
        persistImmediately: Boolean = true
    ): RecordedRuleEvent? = synchronized(lock) {
        if (readOnly || historySnapshots.isEmpty()) return@synchronized null
        val current = historySnapshots.last()
        val scanLimit = action.includeHistoryScans.coerceAtLeast(1)
        val points = historySnapshots
            .takeLast(scanLimit)
            .map { RecordedScanPoint.fromRow(it) }

        val fullExtendedPoints = if (extendedHistorySnapshots.size > points.size) {
            extendedHistorySnapshots
                .takeLast(TelemetryHistoryBuffer.EXTENDED_HISTORY_SCANS)
                .map { RecordedScanPoint.fromRow(it) }
        } else {
            points
        }
        val priorCount = (fullExtendedPoints.size - points.size).coerceAtLeast(0)
        val priorPoints = if (priorCount > 0) fullExtendedPoints.take(priorCount) else emptyList()
        val summary = buildTrajectoryContextSummary(fullExtendedPoints)

        val triggeredAt = if (current.updatedAtMs > 0L) current.updatedAtMs else System.currentTimeMillis()
        val event = RecordedRuleEvent(
            id = "evt_${triggeredAt}_${idCounter.getAndIncrement()}",
            ruleId = rule.id,
            ruleName = rule.name,
            tag = action.tag,
            symbol = current.symbol,
            timeframe = current.timeframe,
            triggeredAtMs = triggeredAt,
            matchedConditionsSummary = matchedConditionsSummary,
            historyPoints = points,
            priorHistoryPoints = priorPoints,
            postTriggerPoints = emptyList(),
            marketContext = marketContext,
            preTriggerSummary = summary,
            triggerSource = triggerSource
        )

        val updated = (listOf(event) + _recordedEvents.value).take(MAX_RECORDED_EVENTS)
        _recordedEvents.value = updated
        if (persistImmediately) {
            persistAtomically()
        }
        event
    }

    fun registerOutcomeTag(
        rule: TelemetryRule,
        action: TagEventAction,
        currentRow: ScannerRowState,
        extendedHistorySnapshots: List<ScannerRowState> = emptyList(),
        marketContext: MarketContextSnapshot? = null,
        matchedConditionsSummary: List<String> = emptyList(),
        persistImmediately: Boolean = true
    ): TrackedOutcomeEvent? = synchronized(lock) {
        if (readOnly || currentRow.livePrice <= 0.0) return@synchronized null
        val triggeredAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
        val minutes = action.trackOutcomeMinutes.coerceAtLeast(1)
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

        val tracked = TrackedOutcomeEvent(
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
            maxObservedPrice = currentRow.livePrice
        )

        val updated = (listOf(tracked) + _trackedOutcomes.value).take(MAX_TRACKED_OUTCOMES)
        _trackedOutcomes.value = updated
        rebuildPendingIndex(updated)
        if (persistImmediately) {
            persistAtomically()
        }
        tracked
    }

    fun recordEvaluationTrace(
        rule: TelemetryRule,
        currentRow: ScannerRowState,
        result: RuleMatchResult,
        marketContext: MarketContextSnapshot? = null,
        persistImmediately: Boolean = true
    ): RuleEvaluationTrace? = synchronized(lock) {
        if (readOnly || !result.matched) return@synchronized null
        val evalAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
        val trace = RuleEvaluationTrace(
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
        val updated = (listOf(trace) + _evaluationTraces.value).take(MAX_EVALUATION_TRACES)
        _evaluationTraces.value = updated
        if (persistImmediately) {
            persistAtomically()
        }
        trace
    }

    fun onScanBatch(
        rows: List<ScannerRowState>,
        @Suppress("UNUSED_PARAMETER") marketContextByTimeframe: Map<String, MarketContextSnapshot> = emptyMap(),
        forcePersist: Boolean = false
    ): Int {
        if (readOnly) return 0
        if (rows.isEmpty()) {
            if (forcePersist) {
                synchronized(lock) { persistAtomically() }
            }
            return 0
        }

        val rowByKey = HashMap<Pair<String, String>, ScannerRowState>(rows.size)
        for (row in rows) {
            rowByKey[row.symbol to row.timeframe] = row
        }

        return synchronized(lock) {
            var updatedCount = 0

            val currentEvents = _recordedEvents.value
            val updatedEvents = currentEvents.map { evt ->
                if (evt.postTriggerPoints.size >= MAX_POST_TRIGGER_SCANS) {
                    evt
                } else {
                    val row = rowByKey[evt.symbol to evt.timeframe]
                    val lastPointTs = evt.postTriggerPoints.lastOrNull()?.timestampMs ?: evt.triggeredAtMs
                    if (row != null && row.updatedAtMs > lastPointTs) {
                        updatedCount++
                        evt.copy(postTriggerPoints = evt.postTriggerPoints + RecordedScanPoint.fromRow(row))
                    } else {
                        evt
                    }
                }
            }
            if (updatedEvents != currentEvents) {
                _recordedEvents.value = updatedEvents
            }

            val currentOutcomes = _trackedOutcomes.value
            val updatedOutcomes = currentOutcomes.map { outcome ->
                if (outcome.isResolved) {
                    outcome
                } else {
                    val row = rowByKey[outcome.symbol to outcome.timeframe]
                    if (row == null) {
                        outcome
                    } else {
                        var nextOutcome = updateOutcomeExcursions(outcome, row.livePrice)
                        val lastPostTs = outcome.postTriggerPoints.lastOrNull()?.timestampMs ?: outcome.triggeredAtMs
                        if (outcome.postTriggerPoints.size < MAX_POST_TRIGGER_SCANS &&
                            row.updatedAtMs > lastPostTs &&
                            row.updatedAtMs <= outcome.targetAtMs
                        ) {
                            nextOutcome = nextOutcome.copy(
                                postTriggerPoints = outcome.postTriggerPoints + RecordedScanPoint.fromRow(row)
                            )
                            updatedCount++
                        } else if (nextOutcome != outcome) {
                            updatedCount++
                        }
                        nextOutcome
                    }
                }
            }
            if (updatedOutcomes != currentOutcomes) {
                _trackedOutcomes.value = updatedOutcomes
            }

            if (updatedCount > 0 || forcePersist) {
                persistAtomically()
            }
            updatedCount
        }
    }

    fun onLivePriceTick(
        symbol: String,
        livePrice: Double,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (readOnly || livePrice <= 0.0 || !hasPendingOutcome(symbol)) return 0

        return synchronized(lock) {
            if (!hasPendingOutcome(symbol)) return@synchronized 0

            var resolvedCount = 0
            var anyExcursionChanged = false
            val updated = _trackedOutcomes.value.map { outcome ->
                if (outcome.isResolved || outcome.symbol != symbol) {
                    outcome
                } else {
                    val withExcursion = updateOutcomeExcursions(outcome, livePrice)
                    if (withExcursion != outcome) {
                        anyExcursionChanged = true
                    }
                    if (nowMs >= withExcursion.targetAtMs) {
                        resolvedCount++
                        val retPct = if (withExcursion.entryPrice > 0.0) {
                            ((livePrice - withExcursion.entryPrice) / withExcursion.entryPrice) * 100.0
                        } else {
                            0.0
                        }
                        withExcursion.copy(
                            resolvedPrice = livePrice,
                            forwardReturnPct = retPct,
                            resolvedAtMs = nowMs,
                            isResolved = true
                        )
                    } else {
                        withExcursion
                    }
                }
            }

            if (anyExcursionChanged || resolvedCount > 0) {
                _trackedOutcomes.value = updated
            }
            if (resolvedCount > 0) {
                rebuildPendingIndex(updated)
                persistAtomically()
            }
            resolvedCount
        }
    }

    fun exportOutcomesCsv(): String = synchronized(lock) {
        val sb = StringBuilder()
        sb.appendLine(
            "id,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes," +
                "targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct," +
                "struct,tact,inv,crowd,trade,oiDeltaPct,oi20bPct,effortRatio," +
                "volScale,change24hPct,confirmedStage,oiRegime,flowRegime,expectedSide,directionalReturnPct," +
                "resolvedAtMs,exportSchemaVersion"
        )
        for (item in _trackedOutcomes.value) {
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
        sb.toString()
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

    private fun updateOutcomeExcursions(
        outcome: TrackedOutcomeEvent,
        livePrice: Double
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
        val nextMfe = maxOf(prevMfe, directionalRetPct)
        val nextMae = minOf(prevMae, directionalRetPct)
        return if (
            nextMin == outcome.minObservedPrice &&
            nextMax == outcome.maxObservedPrice &&
            nextMfe == outcome.maxFavorableExcursionPct &&
            nextMae == outcome.maxAdverseExcursionPct
        ) {
            outcome
        } else {
            outcome.copy(
                minObservedPrice = nextMin,
                maxObservedPrice = nextMax,
                maxFavorableExcursionPct = nextMfe,
                maxAdverseExcursionPct = nextMae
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

    private fun inferExpectedSideFromText(tag: String, ruleName: String): String? {
        val combined = "$tag $ruleName".uppercase(Locale.US)
        return when {
            combined.contains("_LONG") || combined.contains(" LONG") -> PaperBotEngine.SIDE_LONG
            combined.contains("_SHORT") || combined.contains(" SHORT") -> PaperBotEngine.SIDE_SHORT
            combined.contains("A_PLUS") || combined.contains("BULL") -> PaperBotEngine.SIDE_LONG
            combined.contains("FADE") || combined.contains("BEAR") -> PaperBotEngine.SIDE_SHORT
            else -> null
        }
    }

    private fun persistAtomically() {
        if (readOnly) return
        runCatching {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw IOException("Failed creating storage directory '${parent.absolutePath}'")
            }
            val payload = RuleJson.json.encodeToString(
                RuleEventsArchive(
                    recordedEvents = _recordedEvents.value,
                    trackedOutcomes = _trackedOutcomes.value,
                    evaluationTraces = _evaluationTraces.value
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

    private fun formatNum(value: Double): String =
        "%.8f".format(Locale.US, value).trimEnd('0').trimEnd('.')

    companion object {
        const val FILE_NAME = "rule_events.json"
        const val MAX_RECORDED_EVENTS = 1000
        const val MAX_TRACKED_OUTCOMES = 2500
        const val MAX_EVALUATION_TRACES = 500
        const val MAX_POST_TRIGGER_SCANS = 6
        const val OUTCOMES_CSV_SCHEMA_VERSION = "scanner_outcomes_v2"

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
