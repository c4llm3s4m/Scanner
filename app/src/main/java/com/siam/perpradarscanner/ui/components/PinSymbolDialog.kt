package com.siam.perpradarscanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.ExchangeSymbolInfo
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.LightText

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PinSymbolDialog(
    availableSymbols: List<ExchangeSymbolInfo>,
    pinnedSymbols: Set<String>,
    onTogglePin: (String) -> Unit,
    onAddCustomSymbol: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val normalized = query.trim().uppercase()

    val filteredSymbols = remember(availableSymbols, normalized) {
        if (normalized.isEmpty()) {
            availableSymbols.take(50)
        } else {
            availableSymbols.filter {
                it.symbol.contains(normalized) || it.baseAsset.contains(normalized)
            }.take(50)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DebugPanelBg,
        titleContentColor = LightText,
        textContentColor = LightText,
        title = {
            Text(
                text = "Pin USDⓈ-M Perpetual Symbols",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (pinnedSymbols.isNotEmpty()) {
                    Text(
                        text = "Pinned (${pinnedSymbols.size} • Uncapped):",
                        style = MaterialTheme.typography.labelMedium,
                        color = GoldNeutral
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pinnedSymbols.sorted().forEach { sym ->
                            Surface(
                                color = CardBackground,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, GoldNeutral.copy(alpha = 0.5f)),
                                modifier = Modifier.clickable { onTogglePin(sym) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = sym,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LightText
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Unpin $sym",
                                        tint = GrayText,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search e.g. BTCUSDT, SUI, WIF...", color = GrayText) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = GrayText
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = ElevatedBorder,
                        focusedTextColor = LightText,
                        unfocusedTextColor = LightText,
                        focusedContainerColor = CardBackground,
                        unfocusedContainerColor = CardBackground
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (availableSymbols.isEmpty() && normalized.isNotEmpty()) {
                    TextButton(onClick = { onAddCustomSymbol(normalized) }) {
                        Text("Pin \"$normalized\" directly", color = AccentBlue)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filteredSymbols, key = { it.symbol }) { item ->
                        val isPinned = item.symbol in pinnedSymbols
                        Surface(
                            color = CardBackground,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, ElevatedBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTogglePin(item.symbol) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.symbol,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LightText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "PERP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GrayText
                                    )
                                }
                                IconButton(
                                    onClick = { onTogglePin(item.symbol) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                        contentDescription = "Pin",
                                        tint = if (isPinned) GoldNeutral else GrayText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = AccentBlue)
            }
        }
    )
}
