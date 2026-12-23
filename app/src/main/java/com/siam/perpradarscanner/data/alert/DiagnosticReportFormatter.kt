package com.siam.perpradarscanner.data.alert

import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SymbolDetailExtra
import com.siam.perpradarscanner.ui.components.TelemetryFormat
import java.util.Locale

object DiagnosticReportFormatter {

    fun format(
        row: ScannerRowState,
        detailExtra: SymbolDetailExtra? = null
    ): String = buildString {
        val stageDisplay = TelemetryFormat.stageDisplayName(row.confirmedStage, row.confirmedBearSubStage)
        val c3 = row.card3
        val c6 = row.card6
        val c7 = row.card7
        val c8 = row.card8
        val v = row.valtState
        val gatePassed = ScannerEvaluator.isValtVolatilityGatePassed(v, row.timeframe)

        appendLine("=== PERP RADAR DIAGNOSTIC REPORT ===")
        appendLine("Symbol: ${row.symbol} (${row.timeframe})")
        appendLine(
            "Price: ${TelemetryFormat.price(row.livePrice)} | " +
                "24h Δ: ${TelemetryFormat.signedPct(row.priceChange24hPct)} | " +
                "24h Vol: ${TelemetryFormat.compactUsd(row.quoteVolume24h)}"
        )
        appendLine("Confirmed Stage: $stageDisplay")
        appendLine("Consensus: ${c8.consensusState} | Intent: ${c8.intentState}")
        appendLine(
            "Scores: Struct ${c8.structuralDirectionScore} | Tact ${c8.tacticalDirectionScore} | " +
                "Inv ${c8.inventoryScore} | Crowd ${c8.crowdingRiskScore} | " +
                "Trade ${c8.tradeabilityScore} (${c8.tradeabilityTier})"
        )
        appendLine(
            "OI Flow: ${c6.activeRegime} (${TelemetryFormat.signedPct(c6.oiDeltaPercent)}) | " +
                "20b: ${c6.oiRegime20} (${TelemetryFormat.signedPct(c6.oiDelta20Pct)}) | " +
                "SMPE: ${c3.regimeLabel} (${"%.2f".format(Locale.US, c3.capitalRatio)}x)"
        )
        appendLine(
            "Wyckoff: ${c7.activeRegime} | Delta ${TelemetryFormat.signedPct(c7.deltaPct, 1)} " +
                "(${"%.1f".format(Locale.US, c7.buySharePct)}%B / ${"%.1f".format(Locale.US, c7.sellSharePct)}%S) | " +
                "Effort ${TelemetryFormat.effort(c7.debugState.effortRatio)} | ${c7.persistenceLabel}"
        )
        appendLine(
            "VALT (${v.moveMode.label}): VolScale ${"%.2f".format(Locale.US, v.volScaleFactor)}x | " +
                "Raw ${"%.2f".format(Locale.US, v.rawIntensityYardstick)}% | " +
                "Latest ${"%.2f".format(Locale.US, v.latestRawMovePct)}% | " +
                "Active Range ${"%.2f".format(Locale.US, v.targetVolPct)}%–${"%.2f".format(Locale.US, v.highIntensityPct)}% | " +
                "Gate3=${if (gatePassed) "PASS" else "FAIL"}"
        )
        if (row.warningFlags.isNotEmpty()) {
            appendLine("Warnings: ${row.warningFlags.joinToString(", ") { it.detailLabel }}")
        }
        if (detailExtra != null && (detailExtra.takerBuySellRatio != null || detailExtra.topAccountRatio != null)) {
            val takerStr = detailExtra.takerBuySellRatio?.let { "%.3f".format(Locale.US, it) } ?: "N/A"
            val topAccStr = detailExtra.topAccountRatio?.let { "%.3f".format(Locale.US, it) } ?: "N/A"
            appendLine("Supplemental Ratios: Taker B/S=$takerStr | Top Acc L/S=$topAccStr")
        }
        appendLine(
            "A+ LONG: ${if (row.isAPlusLongSignal) "PASS" else "FAIL"} | " +
                "A+ SHORT: ${if (row.isAPlusShortSignal) "PASS" else "FAIL"}"
        )
        appendChecklist("CLEAN EARLY BULL", row.cleanBullChecklist)
        appendChecklist("CLEAN EARLY BEAR", row.cleanBearChecklist)
    }.trimEnd()

    private fun StringBuilder.appendChecklist(title: String, checklist: CleanGateChecklist) {
        appendLine("$title: ${if (checklist.isClean) "ALL 3 GATES PASSED" else "INCOMPLETE"}")
        checklist.gates.forEach { gate ->
            val mark = if (gate.passed) "PASS" else "FAIL"
            appendLine("  [$mark] ${gate.label}: ${gate.detail}")
        }
    }
}
