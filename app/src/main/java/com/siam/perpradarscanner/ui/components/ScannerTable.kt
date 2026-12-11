package com.siam.perpradarscanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SortColumn
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.GreenPositive
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.SkyExit
import com.siam.perpradarscanner.ui.theme.TabularStyle

private object TableColWidths {
    val PIN = 42.dp
    val SYMBOL = 116.dp
    val PRICE = 104.dp
    val STAGE = 186.dp
    val STRUCT = 64.dp
    val TACT = 64.dp
    val INV = 84.dp
    val CROWD = 68.dp
    val TRADE = 112.dp
    val VALT = 134.dp
    val OI = 156.dp
    val FLOW = 166.dp
    val FLAGS = 216.dp
}

@Composable
fun ScannerTableHeader(
    sortColumn: SortColumn,
    sortAscending: Boolean,
    horizontalScrollState: ScrollState,
    onToggleSort: (SortColumn) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CardBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SortableHeaderCell("★", TableColWidths.PIN, SortColumn.PIN, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("Symbol", TableColWidths.SYMBOL, SortColumn.SYMBOL, sortColumn, sortAscending, TextAlign.Start, onToggleSort)
            SortableHeaderCell("Price / TF Δ%", TableColWidths.PRICE, SortColumn.PRICE, sortColumn, sortAscending, TextAlign.End, onToggleSort)
            SortableHeaderCell("Campaign Stage", TableColWidths.STAGE, SortColumn.STAGE, sortColumn, sortAscending, TextAlign.Start, onToggleSort)
            SortableHeaderCell("Struct", TableColWidths.STRUCT, SortColumn.STRUCT, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("Tact", TableColWidths.TACT, SortColumn.TACT, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("Inv", TableColWidths.INV, SortColumn.INV, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("Crowd", TableColWidths.CROWD, SortColumn.CROWD, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("Tradeability", TableColWidths.TRADE, SortColumn.TRADE, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("Vol Scale / Intensity", TableColWidths.VALT, SortColumn.VALT_VOL_SCALE, sortColumn, sortAscending, TextAlign.Center, onToggleSort)
            SortableHeaderCell("OI Δ% / 20b", TableColWidths.OI, SortColumn.OI_DELTA, sortColumn, sortAscending, TextAlign.Start, onToggleSort)
            SortableHeaderCell("Vol / Flow", TableColWidths.FLOW, SortColumn.EFFORT, sortColumn, sortAscending, TextAlign.Start, onToggleSort)
            Box(modifier = Modifier.width(TableColWidths.FLAGS).padding(horizontal = 4.dp)) {
                Text(
                    text = "Flags",
                    style = MaterialTheme.typography.labelMedium,
                    color = GrayText,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        HorizontalDivider(color = ElevatedBorder, thickness = 1.dp)
    }
}

@Composable
private fun SortableHeaderCell(
    title: String,
    width: Dp,
    column: SortColumn,
    activeColumn: SortColumn,
    ascending: Boolean,
    textAlign: TextAlign,
    onToggleSort: (SortColumn) -> Unit
) {
    val isActive = column == activeColumn
    val indicator = if (isActive) if (ascending) " ▲" else " ▼" else ""
    Box(
        modifier = Modifier
            .width(width)
            .clickable { onToggleSort(column) }
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            text = "$title$indicator",
            style = MaterialTheme.typography.labelMedium,
            color = if (isActive) LightText else GrayText,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerTableRow(
    row: ScannerRowState,
    horizontalScrollState: ScrollState,
    onTogglePin: (String) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rowBg = if (row.isPinned) {
        DebugPanelBg.copy(alpha = 0.95f)
    } else {
        DebugPanelBg
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pin column
            Box(
                modifier = Modifier.width(TableColWidths.PIN),
                contentAlignment = Alignment.Center
            ) {
                IconButton(
                    onClick = { onTogglePin(row.symbol) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = if (row.isPinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Toggle Pin ${row.symbol}",
                        tint = if (row.isPinned) GoldNeutral else GrayText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Symbol + 24h Vol / 24h %
            Column(
                modifier = Modifier
                    .width(TableColWidths.SYMBOL)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = row.symbol,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LightText,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val chgColor = if (row.priceChange24hPct >= 0.0) GreenPositive else CoralNegative
                Text(
                    text = "${TelemetryFormat.compactUsd(row.quoteVolume24h)} • ${TelemetryFormat.signedPct(row.priceChange24hPct, 1)}",
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = chgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Price / TF Δ%
            Column(
                modifier = Modifier
                    .width(TableColWidths.PRICE)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = TelemetryFormat.price(row.livePrice),
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = LightText,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                val tfDelta = row.card7.priceDeltaPct
                Text(
                    text = TelemetryFormat.signedPct(tfDelta),
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = if (tfDelta >= 0.0) GreenPositive else CoralNegative,
                    maxLines = 1
                )
            }

            // Campaign Stage + pending (1/2)
            Column(
                modifier = Modifier
                    .width(TableColWidths.STAGE)
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val stageColor = TelemetryFormat.stageColor(row.confirmedStage, row.confirmedBearSubStage)
                val stageLabel = TelemetryFormat.stageDisplayName(row.confirmedStage, row.confirmedBearSubStage)
                Surface(
                    color = stageColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, stageColor.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = stageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = stageColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
                if (row.pendingStage != null && row.pendingCount > 0) {
                    val pendLabel = StageHysteresisTracker.formatStageLabel(
                        row.pendingStage,
                        row.pendingBearSubStage ?: BearSubStage.NONE
                    )
                    Text(
                        text = "-> $pendLabel (${row.pendingCount}/2)",
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = GoldNeutral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Struct
            ScoreCell(
                score = row.card8.structuralDirectionScore,
                color = TelemetryFormat.directionScoreColor(row.card8.structuralDirectionScore),
                width = TableColWidths.STRUCT
            )

            // Tact
            ScoreCell(
                score = row.card8.tacticalDirectionScore,
                color = TelemetryFormat.directionScoreColor(row.card8.tacticalDirectionScore),
                width = TableColWidths.TACT
            )

            // Inv + Standoff
            Column(
                modifier = Modifier
                    .width(TableColWidths.INV)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${row.card8.inventoryScore}",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = TelemetryFormat.directionScoreColor(row.card8.inventoryScore),
                    fontWeight = FontWeight.Bold
                )
                if (row.card8.isLeveragedStandoff) {
                    Text(
                        text = "STANDOFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyExit,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp
                    )
                }
            }

            // Crowd
            Column(
                modifier = Modifier
                    .width(TableColWidths.CROWD)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val cColor = TelemetryFormat.crowdingColor(row.card8.crowdingRiskScore)
                Text(
                    text = "${row.card8.crowdingRiskScore}",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = cColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = row.card8.crowdingRiskLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = cColor.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }

            // Tradeability
            Column(
                modifier = Modifier
                    .width(TableColWidths.TRADE)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val tColor = TelemetryFormat.tradeabilityColor(row.card8.tradeabilityTier)
                Text(
                    text = "${row.card8.tradeabilityScore}",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = tColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = row.card8.tradeabilityTier,
                    style = MaterialTheme.typography.labelSmall,
                    color = tColor,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }

            // Vol Scale / Intensity (VALT)
            Column(
                modifier = Modifier
                    .width(TableColWidths.VALT)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val v = row.valtState
                val vColor = TelemetryFormat.valtScaleColor(v.volScaleFactor, v.isHighIntensity)
                Text(
                    text = "${"%.2f".format(java.util.Locale.US, v.volScaleFactor)}x",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = vColor,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "Raw: ${"%.2f".format(java.util.Locale.US, v.rawIntensityYardstick)}%",
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = GrayText,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }

            // OI Δ% / 20b
            Column(
                modifier = Modifier
                    .width(TableColWidths.OI)
                    .padding(horizontal = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = TelemetryFormat.signedPct(row.card6.oiDeltaPercent),
                        style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                        color = Color(row.card6.activeRegimeColorHex),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = row.card6.activeRegime,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(row.card6.activeRegimeColorHex),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = shortOi20Tag(row.card6.oiRegime20),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(row.card6.oiRegime20ColorHex),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Vol / Flow
            Column(
                modifier = Modifier
                    .width(TableColWidths.FLOW)
                    .padding(horizontal = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = TelemetryFormat.effort(row.card7.debugState.effortRatio),
                        style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                        color = if (row.card7.debugState.effortRatio >= 1.3) GoldNeutral else LightText,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = TelemetryFormat.signedPct(row.card7.deltaPct, 1),
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = if (row.card7.deltaPct >= 0) GreenPositive else CoralNegative
                    )
                }
                Text(
                    text = row.card7.activeRegime,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(row.card7.activeRegimeColorHex),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Flags
            FlowRow(
                modifier = Modifier
                    .width(TableColWidths.FLAGS)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (row.isAPlusLongSignal) {
                    FlagChip("A+ LONG", GreenPositive)
                }
                if (row.isAPlusShortSignal) {
                    FlagChip("A+ SHORT", CoralNegative)
                }
                if (row.cleanBullChecklist.isClean) {
                    FlagChip("CLEAN BULL", GreenPositive)
                }
                if (row.cleanBearChecklist.isClean) {
                    FlagChip("CLEAN BEAR", CoralNegative)
                }
                if (row.isNearEarlyBull) {
                    FlagChip("NEAR BULL", GoldNeutral)
                }
                if (row.isChoppy) {
                    FlagChip("CHOPPY", GoldNeutral)
                }
                row.warningFlags.forEach { flag ->
                    FlagChip(flag.label, TelemetryFormat.warningFlagColor(flag))
                }
            }
        }
        HorizontalDivider(color = ElevatedBorder.copy(alpha = 0.65f), thickness = 1.dp)
    }
}

@Composable
private fun ScoreCell(
    score: Int,
    color: Color,
    width: Dp
) {
    Box(
        modifier = Modifier
            .width(width)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$score",
            style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun FlagChip(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

private fun shortOi20Tag(oiRegime20: String): String = when (oiRegime20) {
    "SHORT COVERING RALLY" -> "20b: SHORT COVERING"
    "NEW LONG EXPANSION" -> "20b: LONG EXPANSION"
    "NEW SHORT EXPANSION" -> "20b: SHORT EXPANSION"
    "LONG LIQUIDATION CASCADE" -> "20b: LONG LIQ CASCADE"
    else -> "20b: BALANCED OI"
}
