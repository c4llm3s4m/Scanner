package com.siam.perpradarscanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.GreenPositive
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.TabularStyle

@Composable
fun SpotlightCardsRow(
    timeframe: String,
    bullSpotlights: List<ScannerRowState>,
    bearSpotlights: List<ScannerRowState>,
    onTogglePin: (String) -> Unit,
    onSelectRow: (ScannerRowState) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isTabletWide = maxWidth >= 600.dp
        if (isTabletWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SpotlightPanel(
                    title = "EARLY BULL SPOTLIGHT",
                    accentColor = GreenPositive,
                    emptyText = "No confirmed EARLY BULL setups on $timeframe — check NEAR EARLY BULL",
                    items = bullSpotlights,
                    isBull = true,
                    onTogglePin = onTogglePin,
                    onSelectRow = onSelectRow,
                    modifier = Modifier.weight(1f)
                )
                SpotlightPanel(
                    title = "EARLY BEAR SPOTLIGHT",
                    accentColor = CoralNegative,
                    emptyText = "No confirmed EARLY BEAR setups on $timeframe",
                    items = bearSpotlights,
                    isBull = false,
                    onTogglePin = onTogglePin,
                    onSelectRow = onSelectRow,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpotlightPanel(
                    title = "EARLY BULL SPOTLIGHT",
                    accentColor = GreenPositive,
                    emptyText = "No confirmed EARLY BULL setups on $timeframe — check NEAR EARLY BULL",
                    items = bullSpotlights,
                    isBull = true,
                    onTogglePin = onTogglePin,
                    onSelectRow = onSelectRow,
                    modifier = Modifier.fillMaxWidth()
                )
                SpotlightPanel(
                    title = "EARLY BEAR SPOTLIGHT",
                    accentColor = CoralNegative,
                    emptyText = "No confirmed EARLY BEAR setups on $timeframe",
                    items = bearSpotlights,
                    isBull = false,
                    onTogglePin = onTogglePin,
                    onSelectRow = onSelectRow,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SpotlightPanel(
    title: String,
    accentColor: Color,
    emptyText: String,
    items: List<ScannerRowState>,
    isBull: Boolean,
    onTogglePin: (String) -> Unit,
    onSelectRow: (ScannerRowState) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = DebugPanelBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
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
                    style = MaterialTheme.typography.titleMedium,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = accentColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${items.size} active",
                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (items.isEmpty()) {
                Surface(
                    color = CardBackground.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElevatedBorder)
                ) {
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodySmall,
                        color = GrayText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            } else {
                items.take(4).forEach { row ->
                    SpotlightItemCard(
                        row = row,
                        isBull = isBull,
                        accentColor = accentColor,
                        onTogglePin = { onTogglePin(row.symbol) },
                        onClick = { onSelectRow(row) }
                    )
                }
                if (items.size > 4) {
                    Text(
                        text = "+${items.size - 4} more in table below",
                        style = MaterialTheme.typography.labelSmall,
                        color = GrayText
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpotlightItemCard(
    row: ScannerRowState,
    isBull: Boolean,
    accentColor: Color,
    onTogglePin: () -> Unit,
    onClick: () -> Unit
) {
    val checklist = if (isBull) row.cleanBullChecklist else row.cleanBearChecklist
    val gatesPassedCount = listOf(
        checklist.gate1Passed,
        checklist.gate2Passed,
        checklist.gate3Passed
    ).count { it }

    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            imageVector = if (row.isPinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Pin ${row.symbol}",
                            tint = if (row.isPinned) GoldNeutral else GrayText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = row.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                    if (isBull && row.isAPlusLongSignal) {
                        MiniBadge(text = "A+ LONG", color = GreenPositive)
                    }
                    if (!isBull && row.isAPlusShortSignal) {
                        MiniBadge(text = "A+ SHORT", color = CoralNegative)
                    }
                    if (checklist.isClean) {
                        MiniBadge(text = "CLEAN", color = accentColor)
                    } else {
                        MiniBadge(text = "GATE $gatesPassedCount/3", color = GoldNeutral)
                    }
                }

                Text(
                    text = TelemetryFormat.price(row.livePrice),
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = LightText,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Struct / Tact / Inv / Crowd / Trade mini-pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ScoreMiniPill("S", row.card8.structuralDirectionScore, TelemetryFormat.directionScoreColor(row.card8.structuralDirectionScore))
                ScoreMiniPill("T", row.card8.tacticalDirectionScore, TelemetryFormat.directionScoreColor(row.card8.tacticalDirectionScore))
                ScoreMiniPill("I", row.card8.inventoryScore, TelemetryFormat.directionScoreColor(row.card8.inventoryScore))
                ScoreMiniPill("C", row.card8.crowdingRiskScore, TelemetryFormat.crowdingColor(row.card8.crowdingRiskScore))
                ScoreMiniPill("Tr", row.card8.tradeabilityScore, TelemetryFormat.tradeabilityColor(row.card8.tradeabilityTier))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "OI ${TelemetryFormat.signedPct(row.card6.oiDeltaPercent)} • ${row.card6.oiRegime20}",
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = GrayText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.height(0.dp))
                Text(
                    text = row.card7.activeRegime,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(row.card7.activeRegimeColorHex),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.18f),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ScoreMiniPill(label: String, value: Int, color: Color) {
    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = "$label:$value",
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
