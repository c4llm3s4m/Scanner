package com.siam.perpradarscanner.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.alert.DiagnosticReportFormatter
import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.engine.ValtEngine
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SymbolDetailExtra
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.AmberWarning
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.EmeraldBull
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.GreenPositive
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.TabularStyle
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SymbolDetailSheet(
    row: ScannerRowState,
    detailExtra: SymbolDetailExtra?,
    isExtraLoading: Boolean,
    onTogglePin: (String) -> Unit,
    onUpdateTargetVolPct: (String, Double) -> Unit,
    onResetTargetVolPct: (String) -> Unit,
    onSelectValtMoveMode: (ValtMoveMode) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 880.dp,
        containerColor = DebugPanelBg,
        contentColor = LightText
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { onTogglePin(row.symbol) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (row.isPinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Pin",
                            tint = if (row.isPinned) GoldNeutral else GrayText
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${row.symbol} (${row.timeframe})",
                                style = MaterialTheme.typography.titleLarge,
                                color = LightText
                            )
                            Text(
                                text = TelemetryFormat.price(row.livePrice),
                                style = MaterialTheme.typography.titleMedium.merge(TabularStyle),
                                color = LightText
                            )
                        }
                        Text(
                            text = "24h Vol ${TelemetryFormat.compactUsd(row.quoteVolume24h)} • 24h ${TelemetryFormat.signedPct(row.priceChange24hPct)}",
                            style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                            color = GrayText
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val report = DiagnosticReportFormatter.format(row, detailExtra)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText("${row.symbol} Diagnostic Report", report)
                            )
                            Toast.makeText(
                                context,
                                "Copied ${row.symbol} diagnostic report",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Report",
                            tint = AccentBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Copy Report",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentBlue,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = GrayText
                        )
                    }
                }
            }

            // Stage, Consensus, Intent & Market Summary
            val stageColor = TelemetryFormat.stageColor(row.confirmedStage, row.confirmedBearSubStage)
            val stageDisplay = TelemetryFormat.stageDisplayName(row.confirmedStage, row.confirmedBearSubStage)
            Surface(
                color = CardBackground,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, stageColor.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DetailPill("STAGE: $stageDisplay", stageColor)
                        if (row.pendingStage != null) {
                            val pendText = StageHysteresisTracker.formatStageLabel(
                                row.pendingStage,
                                row.pendingBearSubStage ?: BearSubStage.NONE
                            )
                            DetailPill("PENDING: $pendText (${row.pendingCount}/2)", GoldNeutral)
                        }
                        DetailPill("CONSENSUS: ${row.card8.consensusState}", Color(row.card8.consensusColorHex))
                        DetailPill("INTENT: ${row.card8.intentState}", Color(row.card8.intentColorHex))
                        DetailPill(
                            "CONFIDENCE: ${row.card8.totalConfidence}% (${row.card8.confidenceLabel})",
                            AccentBlue
                        )
                        DetailPill(
                            "CONVICTION: ${row.card8.tradeConviction}",
                            TelemetryFormat.tradeabilityColor(row.card8.tradeabilityTier)
                        )
                        row.warningFlags.forEach { flag ->
                            DetailPill(
                                flag.detailLabel,
                                TelemetryFormat.warningFlagColor(flag)
                            )
                        }
                    }

                    Text(
                        text = row.card8.marketStateSummary.headline,
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = row.card8.marketStateSummary.expectedBehavior,
                        style = MaterialTheme.typography.bodySmall,
                        color = GrayText
                    )
                    Text(
                        text = "Intent: ${row.card8.intentDescription}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(row.card8.intentColorHex)
                    )
                    Text(
                        text = row.card8.narrative,
                        style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                        color = LightText.copy(alpha = 0.85f)
                    )
                }
            }

            if (row.recentKlines.isNotEmpty()) {
                MinimalCandleChart(
                    klines = row.recentKlines,
                    livePrice = row.livePrice,
                    timeframe = row.timeframe
                )
            }

            // 3-Gate Checklists (Clean Early Bull & Clean Early Bear)
            Text(
                text = "CLEAN SETUP 3-GATE CHECKLISTS",
                style = MaterialTheme.typography.titleMedium,
                color = LightText,
                fontWeight = FontWeight.Bold
            )

            val highlightBull = row.card8.structuralDirectionScore >= 50
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GateChecklistCard(
                            title = "CLEAN EARLY BULL",
                            checklist = row.cleanBullChecklist,
                            accent = GreenPositive,
                            highlighted = highlightBull,
                            modifier = Modifier.weight(1f)
                        )
                        GateChecklistCard(
                            title = "CLEAN EARLY BEAR",
                            checklist = row.cleanBearChecklist,
                            accent = CoralNegative,
                            highlighted = !highlightBull,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GateChecklistCard(
                            title = "CLEAN EARLY BULL",
                            checklist = row.cleanBullChecklist,
                            accent = GreenPositive,
                            highlighted = highlightBull,
                            modifier = Modifier.fillMaxWidth()
                        )
                        GateChecklistCard(
                            title = "CLEAN EARLY BEAR",
                            checklist = row.cleanBearChecklist,
                            accent = CoralNegative,
                            highlighted = !highlightBull,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // VALT Volatility Gate Section
            ValtVolatilityDetailSection(
                row = row,
                onUpdateTargetVolPct = onUpdateTargetVolPct,
                onResetTargetVolPct = onResetTargetVolPct,
                onSelectValtMoveMode = onSelectValtMoveMode
            )

            // Exact Card 8 Point-by-Point Breakdown
            Text(
                text = "CARD 8 V5 POINT-BY-POINT BREAKDOWN",
                style = MaterialTheme.typography.titleMedium,
                color = LightText,
                fontWeight = FontWeight.Bold
            )

            val b = row.card8.breakdown
            Surface(
                color = CardBackground,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ElevatedBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BreakdownRow(
                        title = "Structural Direction (${b.structuralDirectionScore} • ${row.card8.structuralDirectionLabel})",
                        formula = "50 base ${fmtPts(b.smpeRegimePts)} SMPE Regime ${fmtPts(b.smpeDomPts)} SMPE Dom " +
                            "${fmtPts(b.cvdTrendPts)} CVD Trend ${fmtPts(b.whalePosPts)} Whale Pos = ${b.rawStructuralScore}" +
                            if (b.decayPts > 0) " | Decay: -${b.decayPts} (${b.counterFlowBars} counter bars) -> ${b.structuralDirectionScore}" else "",
                        color = TelemetryFormat.directionScoreColor(b.structuralDirectionScore)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    BreakdownRow(
                        title = "Flow Score (${b.rawFlowScore} • ${row.card8.flowLabel})",
                        formula = "50 base ${fmtPts(b.flowRegimePts)} Flow Regime ${fmtPts(b.flowEffPts)} Flow Eff " +
                            "${fmtPts(b.dirEffBiasPts)} Dir Eff ${fmtPts(b.persistencePts)} Persist " +
                            "${fmtPts(b.momentumPts)} Momentum = ${b.rawFlowScore}",
                        color = TelemetryFormat.directionScoreColor(b.rawFlowScore)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    BreakdownRow(
                        title = "Tactical Direction (${b.rawTacticalScore} • ${row.card8.tacticalDirectionLabel})",
                        formula = "50 base ${fmtPts(b.flowDevPts)} Flow Dev ${fmtPts(b.oiRegimePts)} OI Regime " +
                            "${fmtPts(b.momentumPts)} Momentum = ${b.rawTacticalScore}",
                        color = TelemetryFormat.directionScoreColor(b.rawTacticalScore)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    BreakdownRow(
                        title = "Inventory Score (${b.inventoryScore} • ${row.card8.inventoryLabel})",
                        formula = "50 base ${fmtPts(b.capDeltaPts)} CapΔ ${fmtPts(b.oi20RegimePts)} OI20 " +
                            "${fmtPts(b.whaleAlignPts)} Whale Align = ${b.inventoryScore} | " +
                            "LongΔ ${TelemetryFormat.signedPct(b.longCapitalDeltaPct)}, ShortΔ ${TelemetryFormat.signedPct(b.shortCapitalDeltaPct)}",
                        color = TelemetryFormat.directionScoreColor(b.inventoryScore)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    BreakdownRow(
                        title = "Crowding Risk (${b.crowdingRiskScore} • ${row.card8.crowdingRiskLabel} • Side: ${b.crowdingSide})",
                        formula = "${b.fundingMagPts} Funding (${"%.4f".format(Locale.US, b.fundingRatePct)}%) " +
                            "+ ${b.basisAlignPts} Basis (${"%.3f".format(Locale.US, b.markIndexBasisPct)}%) " +
                            "+ ${b.skewAlignPts} Global L/S (${"%.2f".format(Locale.US, b.globalLsRatio)}) " +
                            "+ ${b.oiDivergencePts} OI Div/Lev (${b.leverageScore}) = ${b.crowdingRiskScore}",
                        color = TelemetryFormat.crowdingColor(b.crowdingRiskScore)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    val multStr = if (b.isAlignedWithCrowding) "0.28x aligned" else "0.15x counter"
                    BreakdownRow(
                        title = "Tradeability (${b.tradeabilityScore} • ${b.tradeabilityTier})",
                        formula = "Edge ${"%.1f".format(Locale.US, b.directionalEdge)} " +
                            "- Crowding ${"%.1f".format(Locale.US, b.crowdingDeduction)} ($multStr) " +
                            "+ Floor ${b.structuralFloor} = ${b.tradeabilityScore}",
                        color = TelemetryFormat.tradeabilityColor(b.tradeabilityTier)
                    )
                }
            }

            // Upstream Card Summaries
            Text(
                text = "UPSTREAM ENGINE SUMMARIES",
                style = MaterialTheme.typography.titleMedium,
                color = LightText,
                fontWeight = FontWeight.Bold
            )

            Surface(
                color = CardBackground,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ElevatedBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val c3 = row.card3
                    BreakdownRow(
                        title = "Card 3 • SMPE (${c3.regimeLabel} • ${c3.dominanceLabel})",
                        formula = "CapRatio ${"%.2f".format(Locale.US, c3.capitalRatio)}x | " +
                            "Notional OI ${TelemetryFormat.compactUsd(c3.totalNotionalOI)} | " +
                            "Net Inv ${TelemetryFormat.compactUsd(c3.netInventory)} | " +
                            "LongΔ ${TelemetryFormat.signedPct(c3.longCapitalDeltaPct)} ShortΔ ${TelemetryFormat.signedPct(c3.shortCapitalDeltaPct)}",
                        color = Color(c3.regimeColorHex)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    val c6 = row.card6
                    val exitInfo = if (c6.exitClassification.isApplicable) {
                        " | Exit: ${c6.exitClassification.classification} (${c6.exitClassification.confidencePct}%, V=${c6.exitClassification.violenceScore})"
                    } else {
                        ""
                    }
                    BreakdownRow(
                        title = "Card 6 • OI Flow (${c6.activeRegime} • ${c6.strengthLevel} • ${c6.cvdConfirmation})",
                        formula = "OI Δ ${TelemetryFormat.signedPct(c6.oiDeltaPercent)} | " +
                            "Price Δ ${TelemetryFormat.signedPct(c6.priceDeltaPct)} | " +
                            "20b: ${c6.oiRegime20} (${TelemetryFormat.signedPct(c6.oiDelta20Pct)}) | " +
                            "Lev ${c6.leverageScore} (${c6.leverageEnvironment})$exitInfo",
                        color = Color(c6.activeRegimeColorHex)
                    )
                    HorizontalDivider(color = ElevatedBorder)
                    val c7 = row.card7
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BreakdownRow(
                            title = "Card 7 • Wyckoff V3.5 (${c7.activeRegime} • ${c7.persistenceLabel})",
                            formula = "Delta ${TelemetryFormat.signedPct(c7.deltaPct, 1)} | " +
                                "Effort ${TelemetryFormat.effort(c7.debugState.effortRatio)} | " +
                                "FlowEff ${"%.3f".format(Locale.US, c7.debugState.flowEfficiency)} (${c7.debugState.flowEffLabel}) | " +
                                "${c7.momentumLabel} | 20w Bull Conv ${c7.convictionBullPct}%",
                            color = Color(c7.activeRegimeColorHex)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Net Delta: ${TelemetryFormat.compactVol(c7.netDelta)} (${TelemetryFormat.signedPct(c7.deltaPct, 1)})",
                                style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                                color = if (c7.deltaPct >= 0.0) GreenPositive else CoralNegative,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Buy: ${TelemetryFormat.compactVol(c7.debugState.buyVol)} (${"%.1f".format(Locale.US, c7.buySharePct)}%) | " +
                                    "Sell: ${TelemetryFormat.compactVol(c7.debugState.sellVol)} (${"%.1f".format(Locale.US, c7.sellSharePct)}%)",
                                style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                                color = GrayText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isExtraLoading) {
                        HorizontalDivider(color = ElevatedBorder)
                        Text(
                            text = "Fetching optional Taker L/S & Top Account ratios...",
                            style = MaterialTheme.typography.bodySmall,
                            color = GrayText
                        )
                    } else if (detailExtra != null &&
                        (detailExtra.takerBuySellRatio != null || detailExtra.topAccountRatio != null)
                    ) {
                        HorizontalDivider(color = ElevatedBorder)
                        val takerStr = detailExtra.takerBuySellRatio?.let { "%.3f".format(Locale.US, it) } ?: "N/A"
                        val topAccStr = detailExtra.topAccountRatio?.let { "%.3f".format(Locale.US, it) } ?: "N/A"
                        BreakdownRow(
                            title = "Supplemental Binance Ratios (${row.timeframe})",
                            formula = "Taker Buy/Sell Ratio: $takerStr | Top Trader Account L/S Ratio: $topAccStr",
                            color = AccentBlue
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun GateChecklistCard(
    title: String,
    checklist: CleanGateChecklist,
    accent: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (checklist.isClean) accent else if (highlighted) accent.copy(alpha = 0.5f) else ElevatedBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                DetailPill(
                    text = if (checklist.isClean) "ALL 3 GATES PASSED" else "INCOMPLETE",
                    color = if (checklist.isClean) accent else GrayText
                )
            }

            checklist.gates.forEach { gate ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = if (gate.passed) Icons.Filled.CheckCircle else Icons.Outlined.Cancel,
                        contentDescription = if (gate.passed) "Passed" else "Failed",
                        tint = if (gate.passed) GreenPositive else CoralNegative,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp)
                    )
                    Column {
                        Text(
                            text = gate.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = LightText,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = gate.detail,
                            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                            color = GrayText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownRow(
    title: String,
    formula: String,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = formula,
            style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
            color = LightText.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun DetailPill(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private fun fmtPts(pts: Int): String = if (pts >= 0) "+$pts" else "$pts"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValtVolatilityDetailSection(
    row: ScannerRowState,
    onUpdateTargetVolPct: (String, Double) -> Unit,
    onResetTargetVolPct: (String) -> Unit,
    onSelectValtMoveMode: (ValtMoveMode) -> Unit
) {
    val v = row.valtState
    val gatePassed = ScannerEvaluator.isValtVolatilityGatePassed(v, row.timeframe)
    val scaleColor = TelemetryFormat.valtScaleColor(v.volScaleFactor, v.isHighIntensity)
    val (rangeBadgeText, rangeBadgeColor) = when {
        v.isDeadMarket -> "DEAD MARKET" to AmberWarning
        v.isHighIntensity -> "HIGH INTENSITY" to GreenPositive
        else -> "ACTIVE RANGE" to EmeraldBull
    }

    Text(
        text = "VALT VOLATILITY GATE (${row.timeframe})",
        style = MaterialTheme.typography.titleMedium,
        color = LightText,
        fontWeight = FontWeight.Bold
    )

    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (gatePassed) GreenPositive.copy(alpha = 0.5f) else AmberWarning.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DetailPill(
                    text = rangeBadgeText,
                    color = rangeBadgeColor
                )
                DetailPill(
                    text = if (gatePassed) "GATE 3 VOL: PASS" else "GATE 3 VOL: FAIL",
                    color = if (gatePassed) GreenPositive else CoralNegative
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ValtMetricBlock(
                    label = "Vol Scale Factor",
                    value = "${"%.2f".format(Locale.US, v.volScaleFactor)}x",
                    color = scaleColor
                )
                ValtMetricBlock(
                    label = "Raw Intensity Yardstick (20b)",
                    value = "${"%.2f".format(Locale.US, v.rawIntensityYardstick)}%",
                    color = if (!v.isDeadMarket) GreenPositive else AmberWarning
                )
                ValtMetricBlock(
                    label = "Latest Candle Move %",
                    value = "${"%.2f".format(Locale.US, v.latestRawMovePct)}% (${"%.2f".format(Locale.US, v.intensityRatio)}x avg)",
                    color = LightText
                )
                ValtMetricBlock(
                    label = "Active Range",
                    value = "${"%.2f".format(Locale.US, v.targetVolPct)}% – ${"%.2f".format(Locale.US, v.highIntensityPct)}%",
                    color = if (v.isHighIntensity) GreenPositive else AccentBlue
                )
            }

            Text(
                text = "Active Range: ${"%.2f".format(Locale.US, v.targetVolPct)}% – ${"%.2f".format(Locale.US, v.highIntensityPct)}%",
                style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                color = GrayText
            )

            HorizontalDivider(color = ElevatedBorder)

            // Target Vol % inline adjuster
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Target Vol % (${row.timeframe}): ${"%.2f".format(Locale.US, v.targetVolPct)}%",
                        style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                        color = LightText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (v.targetVolPct >= 5.0) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateTargetVolPct(
                                        row.timeframe,
                                        (v.targetVolPct - 1.0).coerceAtLeast(ValtEngine.MIN_TARGET_VOL_PCT)
                                    )
                                },
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, ElevatedBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("-1.0%", style = MaterialTheme.typography.labelSmall.merge(TabularStyle), color = LightText)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onUpdateTargetVolPct(
                                    row.timeframe,
                                    (v.targetVolPct - 0.25).coerceAtLeast(ValtEngine.MIN_TARGET_VOL_PCT)
                                )
                            },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, ElevatedBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("-0.25%", style = MaterialTheme.typography.labelSmall.merge(TabularStyle), color = LightText)
                        }
                        OutlinedButton(
                            onClick = {
                                onUpdateTargetVolPct(
                                    row.timeframe,
                                    (v.targetVolPct + 0.25).coerceAtMost(ValtEngine.MAX_TARGET_VOL_PCT)
                                )
                            },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, ElevatedBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("+0.25%", style = MaterialTheme.typography.labelSmall.merge(TabularStyle), color = LightText)
                        }
                        if (v.targetVolPct >= 5.0) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateTargetVolPct(
                                        row.timeframe,
                                        (v.targetVolPct + 1.0).coerceAtMost(ValtEngine.MAX_TARGET_VOL_PCT)
                                    )
                                },
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, ElevatedBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("+1.0%", style = MaterialTheme.typography.labelSmall.merge(TabularStyle), color = LightText)
                            }
                        }
                        OutlinedButton(
                            onClick = { onResetTargetVolPct(row.timeframe) },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("Reset Default", style = MaterialTheme.typography.labelSmall, color = AccentBlue)
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ValtEngine.quickPresetsForTimeframe(row.timeframe).forEach { presetVal ->
                        val active = abs(v.targetVolPct - presetVal) < 0.01
                        Surface(
                            color = if (active) AccentBlue.copy(alpha = 0.2f) else DebugPanelBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (active) AccentBlue else ElevatedBorder),
                            modifier = Modifier.clickable { onUpdateTargetVolPct(row.timeframe, presetVal) }
                        ) {
                            Text(
                                text = formatPresetPct(presetVal),
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = if (active) AccentBlue else GrayText,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
                        val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
                        val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
                        val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                        ButtonGroup(
                            overflowIndicator = { menuState ->
                                ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
                            },
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val modeEntries = ValtMoveMode.entries
                            modeEntries.forEachIndexed { index, mode ->
                                val active = v.moveMode == mode
                                val shapes = when (index) {
                                    0 -> leadingShapes
                                    modeEntries.lastIndex -> trailingShapes
                                    else -> middleShapes
                                }
                                customItem(
                                    buttonGroupContent = {
                                        val interactionSource = remember { MutableInteractionSource() }
                                        ToggleButton(
                                            checked = active,
                                            onCheckedChange = { onSelectValtMoveMode(mode) },
                                            modifier = Modifier.animateWidth(interactionSource),
                                            buttonSize = ToggleButtonSize.ExtraSmall,
                                            shapes = shapes,
                                            colors = ToggleButtonDefaults.colors(
                                                containerColor = DebugPanelBg,
                                                contentColor = GrayText,
                                                checkedContainerColor = AccentBlue.copy(alpha = 0.24f),
                                                checkedContentColor = AccentBlue
                                            ),
                                            border = BorderStroke(
                                                1.dp,
                                                if (active) AccentBlue else ElevatedBorder
                                            ),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            interactionSource = interactionSource
                                        ) {
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    },
                                    menuContent = { menuState ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = mode.label,
                                                    color = if (active) AccentBlue else LightText,
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            },
                                            onClick = {
                                                menuState.dismiss()
                                                onSelectValtMoveMode(mode)
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = ElevatedBorder)

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (gatePassed) Icons.Filled.CheckCircle else Icons.Outlined.Cancel,
                    contentDescription = null,
                    tint = if (gatePassed) GreenPositive else CoralNegative,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Gate 3 Volatility Check: VolScale ${"%.2f".format(Locale.US, v.volScaleFactor)}x (>= 1.00x) " +
                        "| Raw ${"%.2f".format(Locale.US, v.rawIntensityYardstick)}% " +
                        "| Active Range ${"%.2f".format(Locale.US, v.targetVolPct)}%..${"%.2f".format(Locale.US, v.highIntensityPct)}%",
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = if (gatePassed) LightText else GrayText
                )
            }
        }
    }
}

@Composable
private fun ValtMetricBlock(
    label: String,
    value: String,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = GrayText
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

internal fun formatPresetPct(presetVal: Double): String {
    val rem = abs((presetVal * 10.0) % 1.0)
    val needsTwoDecimals = rem > 1e-4 && rem < 1.0 - 1e-4
    return if (needsTwoDecimals) {
        "%.2f%%".format(Locale.US, presetVal)
    } else {
        "%.1f%%".format(Locale.US, presetVal)
    }
}
