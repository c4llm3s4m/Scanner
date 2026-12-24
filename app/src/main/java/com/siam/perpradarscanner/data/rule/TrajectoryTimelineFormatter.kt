package com.siam.perpradarscanner.data.rule

import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class TrajectoryViewMode(val label: String) {
    TIMELINE("Timeline"),
    RAW_SCORES("Raw Scores")
}

enum class TrajectoryStepPhase {
    PRE_TRIGGER,
    TRIGGER,
    POST_TRIGGER
}

data class TrajectoryTimelineRow(
    val stableKey: String,
    val stepIndex: Int,
    val relativeOffset: Int,
    val phase: TrajectoryStepPhase,
    val stepLabel: String,
    val deltaStepText: String,
    val priceText: String,
    val struct: Int,
    val tact: Int,
    val inv: Int,
    val crowd: Int,
    val trade: Int,
    val oiDeltaPct: Double?,
    val oiDeltaText: String,
    val flowDeltaPct: Double?,
    val flowDeltaText: String,
    val flowShareText: String,
    val stageText: String,
    val confirmedStage: String,
    val bearSubStage: String,
    val oiRegimeText: String,
    val flowRegimeText: String,
    val consensusText: String,
    val tierText: String,
    val exitFlagText: String,
    val isExitClassification: Boolean
)

/**
 * Pure-Kotlin mapper producing pre-formatted, allocation-light rows for the DossierAI-style
 * step-by-step Outcomes trajectory timeline. Zero `android.*` or Compose dependencies.
 */
object TrajectoryTimelineFormatter {

    fun buildRows(
        points: List<RecordedScanPoint>,
        triggerIndex: Int
    ): List<TrajectoryTimelineRow> {
        if (points.isEmpty()) return emptyList()
        val resolvedTriggerIdx = triggerIndex.coerceIn(0, points.lastIndex)
        val rows = ArrayList<TrajectoryTimelineRow>(points.size)

        for (idx in points.indices) {
            val pt = points[idx]
            val prevTs = if (idx > 0) points[idx - 1].timestampMs else null
            val relOffset = idx - resolvedTriggerIdx
            val phase = when {
                relOffset < 0 -> TrajectoryStepPhase.PRE_TRIGGER
                relOffset == 0 -> TrajectoryStepPhase.TRIGGER
                else -> TrajectoryStepPhase.POST_TRIGGER
            }
            val stepLabel = when {
                relOffset == 0 -> "t0"
                relOffset < 0 -> "t$relOffset"
                else -> "t+$relOffset"
            }

            val oiDelta = pt.oiDeltaPct.takeIf { it.isFinite() }
            val oiDeltaText = oiDelta?.let { formatSignedPct(it, decimals = 2) } ?: "--"

            val flowDelta = pt.deltaPct.takeIf { it.isFinite() }?.coerceIn(-100.0, 100.0)
            val flowDeltaText: String
            val flowShareText: String
            if (flowDelta == null) {
                flowDeltaText = "--"
                flowShareText = "--"
            } else {
                val buyShare = pt.buySharePct?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
                    ?: TelemetryDerivedMetrics.buySharePct(flowDelta)
                val sellShare = pt.sellSharePct?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
                    ?: TelemetryDerivedMetrics.sellSharePct(flowDelta)
                flowDeltaText = formatSignedPct(flowDelta, decimals = 1)
                val buyTenths = (buyShare * 10.0).roundToInt().coerceIn(0, 1000)
                val sellTenths = if (abs((buyShare + sellShare) - 100.0) <= 0.15) {
                    (1000 - buyTenths).coerceIn(0, 1000)
                } else {
                    (sellShare * 10.0).roundToInt().coerceIn(0, 1000)
                }
                flowShareText = "${formatFixed1(buyTenths / 10.0)}%B / ${formatFixed1(sellTenths / 10.0)}%S"
            }

            val stageText = formatStageLabel(pt.confirmedStage, pt.bearSubStage)
            val oiRegimeText = pt.oiRegime.trim().ifEmpty { "--" }
            val flowRegimeText = pt.flowRegime.trim().ifEmpty { "--" }
            val consensusText = pt.consensusState.trim().ifEmpty { "--" }
            val tierText = pt.tradeabilityTier.trim().ifEmpty { "--" }

            val rawExit = pt.exitClassification.trim()
            val rawIntent = pt.intentState.trim()
            val isExitClass = rawExit.isNotEmpty() && !rawExit.equals("NONE", ignoreCase = true)
            val exitFlagText = when {
                isExitClass -> rawExit
                rawIntent.isNotEmpty() && !rawIntent.equals("NONE", ignoreCase = true) -> rawIntent
                else -> "--"
            }

            rows.add(
                TrajectoryTimelineRow(
                    stableKey = "${idx}_${pt.timestampMs}",
                    stepIndex = idx,
                    relativeOffset = relOffset,
                    phase = phase,
                    stepLabel = stepLabel,
                    deltaStepText = formatDeltaStep(prevTs, pt.timestampMs),
                    priceText = formatCompactPrice(pt.livePrice),
                    struct = pt.struct,
                    tact = pt.tact,
                    inv = pt.inv,
                    crowd = pt.crowd,
                    trade = pt.trade,
                    oiDeltaPct = oiDelta,
                    oiDeltaText = oiDeltaText,
                    flowDeltaPct = flowDelta,
                    flowDeltaText = flowDeltaText,
                    flowShareText = flowShareText,
                    stageText = stageText,
                    confirmedStage = pt.confirmedStage,
                    bearSubStage = pt.bearSubStage,
                    oiRegimeText = oiRegimeText,
                    flowRegimeText = flowRegimeText,
                    consensusText = consensusText,
                    tierText = tierText,
                    exitFlagText = exitFlagText,
                    isExitClassification = isExitClass
                )
            )
        }

        return rows
    }

    fun formatDeltaStep(prevTimestampMs: Long?, currentTimestampMs: Long): String {
        if (prevTimestampMs == null || prevTimestampMs <= 0L || currentTimestampMs <= 0L) return "--"
        val deltaMs = currentTimestampMs - prevTimestampMs
        if (deltaMs < 0L) return "--"
        return when {
            deltaMs < 60_000L -> "%.1fs".format(Locale.US, deltaMs / 1000.0)
            deltaMs < 3_600_000L -> {
                val totalSec = deltaMs / 1000L
                val mins = totalSec / 60L
                val secs = totalSec % 60L
                "${mins}m${secs.toString().padStart(2, '0')}s"
            }
            else -> {
                val totalMin = deltaMs / 60_000L
                val hrs = totalMin / 60L
                val mins = totalMin % 60L
                "${hrs}h${mins.toString().padStart(2, '0')}m"
            }
        }
    }

    fun formatCompactPrice(price: Double): String {
        if (!price.isFinite() || price <= 0.0) return "--"
        val decimals = when {
            price >= 1_000.0 -> 2
            price >= 10.0 -> 3
            price >= 1.0 -> 4
            price >= 0.01 -> 5
            else -> 7
        }
        return "%.${decimals}f".format(Locale.US, price)
    }

    fun formatStageLabel(confirmedStage: String, bearSubStage: String): String {
        val trimmed = confirmedStage.trim()
        if (trimmed.isEmpty()) return "--"
        if (trimmed == "EARLY / ESTABLISHED BEAR") {
            return when (bearSubStage.trim().uppercase(Locale.US)) {
                "EARLY_BEAR" -> "EARLY BEAR"
                "ESTABLISHED_BEAR" -> "ESTABLISHED BEAR"
                else -> trimmed
            }
        }
        return trimmed
    }

    private fun formatSignedPct(value: Double, decimals: Int): String {
        val sign = if (value > 0.0) "+" else ""
        return "$sign%.${decimals}f%%".format(Locale.US, value)
    }

    private fun formatFixed1(value: Double): String =
        "%.1f".format(Locale.US, value)
}
