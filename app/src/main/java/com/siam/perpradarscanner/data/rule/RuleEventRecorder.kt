package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.ScannerRowState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File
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
    val flowRegime: String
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
            flowRegime = row.card7.activeRegime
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
    val historyPoints: List<RecordedScanPoint> = emptyList()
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
    val isResolved: Boolean = false
) {
    val effectiveReturnPct: Double?
        get() = forwardReturnPct?.let {
            if (expectedSide.equals("SHORT", ignoreCase = true)) -it else it
        }
}

@Serializable
private data class RuleEventsArchive(
    val recordedEvents: List<RecordedRuleEvent> = emptyList(),
    val trackedOutcomes: List<TrackedOutcomeEvent> = emptyList()
)

class RuleEventRecorder(private val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = Any()
    private val idCounter = AtomicLong(1L)
    private val pendingSymbolTargets = ConcurrentHashMap<String, Long>()

    private val _recordedEvents = MutableStateFlow<List<RecordedRuleEvent>>(emptyList())
    val recordedEvents: StateFlow<List<RecordedRuleEvent>> = _recordedEvents.asStateFlow()

    private val _trackedOutcomes = MutableStateFlow<List<TrackedOutcomeEvent>>(emptyList())
    val trackedOutcomes: StateFlow<List<TrackedOutcomeEvent>> = _trackedOutcomes.asStateFlow()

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
        _recordedEvents.value = events
        _trackedOutcomes.value = outcomes
        rebuildPendingIndex(outcomes)
        if (repaired) {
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

    fun hasDueOutcome(symbol: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val earliestTarget = pendingSymbolTargets[symbol] ?: return false
        return nowMs >= earliestTarget
    }

    fun recordSnapshotEvent(
        rule: TelemetryRule,
        action: RecordEventAction,
        historySnapshots: List<ScannerRowState>,
        matchedConditionsSummary: List<String> = emptyList()
    ): RecordedRuleEvent? = synchronized(lock) {
        if (historySnapshots.isEmpty()) return@synchronized null
        val current = historySnapshots.last()
        val scanLimit = action.includeHistoryScans.coerceAtLeast(1)
        val points = historySnapshots
            .takeLast(scanLimit)
            .map { RecordedScanPoint.fromRow(it) }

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
            historyPoints = points
        )

        val updated = (listOf(event) + _recordedEvents.value).take(MAX_RECORDED_EVENTS)
        _recordedEvents.value = updated
        persistAtomically()
        event
    }

    fun registerOutcomeTag(
        rule: TelemetryRule,
        action: TagEventAction,
        currentRow: ScannerRowState
    ): TrackedOutcomeEvent? = synchronized(lock) {
        if (currentRow.livePrice <= 0.0) return@synchronized null
        val triggeredAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
        val minutes = action.trackOutcomeMinutes.coerceAtLeast(1)
        val targetAt = triggeredAt + minutes * 60_000L

        val snapshot = RecordedScanPoint.fromRow(currentRow)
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
            flowRegime = snapshot.flowRegime
        )

        val updated = (listOf(tracked) + _trackedOutcomes.value).take(MAX_TRACKED_OUTCOMES)
        _trackedOutcomes.value = updated
        rebuildPendingIndex(updated)
        persistAtomically()
        tracked
    }

    fun onLivePriceTick(
        symbol: String,
        livePrice: Double,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (livePrice <= 0.0 || !hasDueOutcome(symbol, nowMs)) return 0

        return synchronized(lock) {
            if (!hasDueOutcome(symbol, nowMs)) return@synchronized 0

            var resolvedCount = 0
            val updated = _trackedOutcomes.value.map { outcome ->
                if (!outcome.isResolved && outcome.symbol == symbol && nowMs >= outcome.targetAtMs) {
                    resolvedCount++
                    val retPct = if (outcome.entryPrice > 0.0) {
                        ((livePrice - outcome.entryPrice) / outcome.entryPrice) * 100.0
                    } else {
                        0.0
                    }
                    outcome.copy(
                        resolvedPrice = livePrice,
                        forwardReturnPct = retPct,
                        resolvedAtMs = nowMs,
                        isResolved = true
                    )
                } else {
                    outcome
                }
            }

            if (resolvedCount > 0) {
                _trackedOutcomes.value = updated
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
        runCatching {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val payload = RuleJson.json.encodeToString(
                RuleEventsArchive(
                    recordedEvents = _recordedEvents.value,
                    trackedOutcomes = _trackedOutcomes.value
                )
            )
            val tmpFile = File(parent, "${storageFile.name}.tmp")
            tmpFile.writeText(payload, Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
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
        const val OUTCOMES_CSV_SCHEMA_VERSION = "scanner_outcomes_v2"
    }
}
