package com.siam.perpradarscanner.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.TabularStyle

@Composable
fun TransitionLogPanel(
    events: List<StageTransitionEvent>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onClearLog: () -> Unit,
    onSelectSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = DebugPanelBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ElevatedBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "STAGE TRANSITION LOG",
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = CardBackground,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, ElevatedBorder)
                    ) {
                        Text(
                            text = "${events.size}",
                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                            color = GrayText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (events.isNotEmpty()) {
                        TextButton(
                            onClick = onClearLog,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Clear Log",
                                style = MaterialTheme.typography.labelMedium,
                                color = CoralNegative
                            )
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = GrayText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (events.isEmpty()) {
                        Text(
                            text = "No confirmed post-hysteresis stage transitions yet (requires 2 consecutive scan cycles).",
                            style = MaterialTheme.typography.bodySmall,
                            color = GrayText
                        )
                    } else {
                        events.forEach { ev ->
                            Surface(
                                color = CardBackground,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, ElevatedBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectSymbol(ev.symbol) }
                            ) {
                                Text(
                                    text = "[${TelemetryFormat.timeHms(ev.timestampMs)}] " +
                                        "${ev.symbol} (${ev.timeframe}): " +
                                        "${ev.fromStage} -> ${ev.toStage} | " +
                                        "Trade: ${ev.tradeabilityScore} (${ev.tradeabilityTier}) | " +
                                        "Price: ${TelemetryFormat.price(ev.price)}",
                                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                                    color = LightText,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
