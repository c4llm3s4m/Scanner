package com.siam.perpradarscanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.UniversePreset
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.TabularStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniverseSelectorSheet(
    activeUniverse: UniversePreset,
    pinnedCount: Int,
    onSelectUniverse: (UniversePreset) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 640.dp,
        containerColor = DebugPanelBg,
        contentColor = LightText
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Scan Universe Preset",
                        style = MaterialTheme.typography.titleLarge,
                        color = LightText
                    )
                    Text(
                        text = "Pinned symbols ($pinnedCount) always scan first alongside preset",
                        style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                        color = GrayText
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(UniversePreset.entries, key = { it.name }) { preset ->
                    val isSelected = preset == activeUniverse
                    Surface(
                        color = if (isSelected) AccentBlue.copy(alpha = 0.14f) else CardBackground,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) AccentBlue else ElevatedBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectUniverse(preset) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) AccentBlue else LightText,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                )
                                Text(
                                    text = presetSubtitle(preset, pinnedCount),
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = GrayText
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val capLabel = if (preset == UniversePreset.PINNED_ONLY) {
                                    "$pinnedCount"
                                } else {
                                    "max ${preset.maxSymbols}"
                                }
                                Surface(
                                    color = DebugPanelBg,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (preset == UniversePreset.PINNED_ONLY) {
                                            GoldNeutral.copy(alpha = 0.5f)
                                        } else {
                                            ElevatedBorder
                                        }
                                    )
                                ) {
                                    Text(
                                        text = capLabel,
                                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                        color = if (preset == UniversePreset.PINNED_ONLY) GoldNeutral else GrayText,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }

                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = AccentBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ElevatedBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = CardBackground,
                    contentColor = LightText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Text(
                    text = "Cancel",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private fun presetSubtitle(preset: UniversePreset, pinnedCount: Int): String = when (preset) {
    UniversePreset.TOP_20_VOL -> "Highest 24h USDT volume perpetuals"
    UniversePreset.TOP_30_VOL -> "Broad top 30 USDT volume leaders"
    UniversePreset.MID_CAP_ACTIVE -> "Vol rank 31–80 (≥\$5M vol), sorted by |24h%|"
    UniversePreset.TOP_GAINERS_24H -> "Positive 24h% gainers (≥\$5M vol)"
    UniversePreset.TOP_LOSERS_24H -> "Deepest 24h% losers (≥\$5M vol)"
    UniversePreset.TOP_MOVERS_24H -> "Largest |24h%| movers (≥\$5M vol)"
    UniversePreset.TOP_TRADES_24H -> "Highest 24h trade count (≥\$5M vol)"
    UniversePreset.EXTREME_POS_FUNDING -> "Highest positive funding rates via batch /premiumIndex (≥\$5M vol)"
    UniversePreset.EXTREME_NEG_FUNDING -> "Deepest negative funding rates via batch /premiumIndex (≥\$5M vol)"
    UniversePreset.PINNED_ONLY -> "Scans only your $pinnedCount pinned symbol(s) for minimal API weight"
}
