package com.siam.perpradarscanner.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.LimiterState
import com.siam.perpradarscanner.data.model.RateLimitTelemetry
import com.siam.perpradarscanner.data.model.ScanCadence
import com.siam.perpradarscanner.data.model.SortColumn
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.UniversePreset
import com.siam.perpradarscanner.data.model.WsConnectionState
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.AmberWarning
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.EmeraldBull
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.TabularStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopControlBar(
    timeframe: String,
    preset: UniversePreset,
    cadence: ScanCadence,
    sortColumn: SortColumn,
    sortAscending: Boolean,
    isScanning: Boolean,
    scanCompleted: Int,
    scanTotal: Int,
    nextScanCountdownSec: Int,
    rateLimit: RateLimitTelemetry,
    rateLimitCountdownSec: Int,
    wsState: WsConnectionState,
    pinnedCount: Int,
    alertsEnabled: Boolean,
    cleanSignalsOnly: Boolean,
    bgScanEnabled: Boolean,
    activeRuleCount: Int,
    totalRuleCount: Int,
    harvestedCount: Int,
    lastError: String?,
    onSelectTimeframe: (String) -> Unit,
    onOpenUniverseSheet: () -> Unit,
    onOpenSortSheet: () -> Unit,
    onSelectCadence: (ScanCadence) -> Unit,
    onOpenPinDialog: () -> Unit,
    onToggleAlerts: () -> Unit,
    onToggleCleanSignalsOnly: () -> Unit,
    onToggleBgScan: () -> Unit,
    onOpenRuleHarvesterSheet: () -> Unit,
    onScanNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGloballyPaused = (rateLimit.state == LimiterState.GLOBAL_PAUSE ||
        rateLimit.state == LimiterState.BACKOFF) && rateLimitCountdownSec > 0

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = DebugPanelBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ElevatedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Title, Scan Status Badge, WS Pill, Live API Weight Pill, Scan Now + Cadence SplitButton
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "PERP RADAR SCANNER",
                        style = MaterialTheme.typography.titleLarge,
                        color = LightText,
                        maxLines = 1
                    )

                    val progressText = when {
                        isScanning && scanTotal > 0 -> "Scanning $scanCompleted/$scanTotal"
                        isScanning -> "Discovering Universe..."
                        cadence == ScanCadence.MANUAL -> "Idle • Manual"
                        else -> "Idle • Next in ${nextScanCountdownSec}s"
                    }
                    Surface(
                        color = CardBackground,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (isScanning) AccentBlue else ElevatedBorder)
                    ) {
                        Text(
                            text = progressText,
                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                            color = if (isScanning) AccentBlue else GrayText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    WsStatusPill(wsState = wsState)

                    ApiWeightPill(
                        rateLimit = rateLimit,
                        countdownSec = rateLimitCountdownSec
                    )

                    ScanNowCadenceSplitButton(
                        isScanning = isScanning,
                        isGloballyPaused = isGloballyPaused,
                        cadence = cadence,
                        onScanNow = onScanNow,
                        onSelectCadence = onSelectCadence
                    )
                }
            }

            // Row 2: Timeframe ButtonGroup, Universe, Sort, Pin Symbol, Alerts, Clean Only / All Early, Bg Scan
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Material 3 Expressive connected ButtonGroup for all 7 timeframes
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
                    val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
                    val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
                    val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                    ButtonGroup(
                        overflowIndicator = { menuState ->
                            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
                        },
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val entries = Timeframe.entries
                        entries.forEachIndexed { index, tf ->
                            val selected = timeframe.equals(tf.apiValue, ignoreCase = true)
                            val shapes = when (index) {
                                0 -> leadingShapes
                                entries.lastIndex -> trailingShapes
                                else -> middleShapes
                            }
                            customItem(
                                buttonGroupContent = {
                                    val interactionSource = remember { MutableInteractionSource() }
                                    ToggleButton(
                                        checked = selected,
                                        onCheckedChange = { onSelectTimeframe(tf.apiValue) },
                                        modifier = Modifier.animateWidth(interactionSource),
                                        buttonSize = ToggleButtonSize.ExtraSmall,
                                        shapes = shapes,
                                        colors = ToggleButtonDefaults.colors(
                                            containerColor = CardBackground,
                                            contentColor = GrayText,
                                            checkedContainerColor = AccentBlue,
                                            checkedContentColor = LightText
                                        ),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) AccentBlue else ElevatedBorder
                                        ),
                                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                        interactionSource = interactionSource
                                    ) {
                                        Text(
                                            text = tf.label,
                                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                },
                                menuContent = { menuState ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = tf.label,
                                                style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                                                color = if (selected) AccentBlue else LightText
                                            )
                                        },
                                        onClick = {
                                            menuState.dismiss()
                                            onSelectTimeframe(tf.apiValue)
                                        }
                                    )
                                }
                            )
                        }
                    }
                }

                // Universe selector chip (opens Coinglass-style ModalBottomSheet)
                UniverseSelectorChip(
                    selected = preset,
                    onClick = onOpenUniverseSheet
                )

                // Sort selector chip (opens Coinglass-style ModalBottomSheet)
                SortSelectorChip(
                    sortColumn = sortColumn,
                    sortAscending = sortAscending,
                    onClick = onOpenSortSheet
                )

                // + Pin Symbol button
                OutlinedButton(
                    onClick = onOpenPinDialog,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElevatedBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CardBackground,
                        contentColor = LightText
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Pin Symbol",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (pinnedCount > 0) "Pin Symbol ($pinnedCount)" else "Pin Symbol",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                // Alerts toggle chip
                Surface(
                    color = if (alertsEnabled) EmeraldBull.copy(alpha = 0.14f) else CardBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (alertsEnabled) EmeraldBull.copy(alpha = 0.55f) else ElevatedBorder
                    ),
                    modifier = Modifier
                        .height(32.dp)
                        .clickable(onClick = onToggleAlerts)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (alertsEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                            contentDescription = if (alertsEnabled) "Alerts On" else "Alerts Off",
                            tint = if (alertsEnabled) EmeraldBull else GrayText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (alertsEnabled) "Alerts: ON" else "Alerts: OFF",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (alertsEnabled) EmeraldBull else GrayText,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Clean Only / All Early alert mode pill (enabled when alerts are active)
                val cleanModeColor = when {
                    !alertsEnabled -> GrayText.copy(alpha = 0.45f)
                    cleanSignalsOnly -> EmeraldBull
                    else -> AmberWarning
                }
                Surface(
                    color = if (alertsEnabled) cleanModeColor.copy(alpha = 0.14f) else CardBackground.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (alertsEnabled) cleanModeColor.copy(alpha = 0.55f) else ElevatedBorder.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .height(32.dp)
                        .clickable(enabled = alertsEnabled, onClick = onToggleCleanSignalsOnly)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (cleanSignalsOnly) "Clean Only" else "All Early",
                            style = MaterialTheme.typography.labelMedium,
                            color = cleanModeColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Bg Scan toggle chip
                Surface(
                    color = if (bgScanEnabled) AccentBlue.copy(alpha = 0.16f) else CardBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (bgScanEnabled) AccentBlue.copy(alpha = 0.65f) else ElevatedBorder
                    ),
                    modifier = Modifier
                        .height(32.dp)
                        .clickable(onClick = onToggleBgScan)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (bgScanEnabled) Icons.Default.Sync else Icons.Default.SyncDisabled,
                            contentDescription = if (bgScanEnabled) "Background Scan On" else "Background Scan Off",
                            tint = if (bgScanEnabled) AccentBlue else GrayText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (bgScanEnabled) "Bg Scan: ON" else "Bg Scan: OFF",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (bgScanEnabled) AccentBlue else GrayText,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Rules & Harvester sheet trigger button
                OutlinedButton(
                    onClick = onOpenRuleHarvesterSheet,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (harvestedCount > 0) EmeraldBull.copy(alpha = 0.55f) else ElevatedBorder
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (harvestedCount > 0) EmeraldBull.copy(alpha = 0.12f) else CardBackground,
                        contentColor = LightText
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    if (harvestedCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(EmeraldBull, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "Rules $activeRuleCount/$totalRuleCount",
                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                        color = LightText,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    if (harvestedCount > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = EmeraldBull.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "$harvestedCount",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = EmeraldBull,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            if (!lastError.isNullOrBlank()) {
                Text(
                    text = "Last warning: $lastError",
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralNegative
                )
            }
        }
    }
}

@Composable
private fun ScanNowCadenceSplitButton(
    isScanning: Boolean,
    isGloballyPaused: Boolean,
    cadence: ScanCadence,
    onScanNow: () -> Unit,
    onSelectCadence: (ScanCadence) -> Unit
) {
    var cadenceExpanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (cadenceExpanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "CadenceArrowRotation"
    )

    Box {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 36.dp) {
            SplitButtonLayout(
                leadingButton = {
                    SplitButtonDefaults.LeadingButton(
                        onClick = onScanNow,
                        enabled = !isScanning && !isGloballyPaused,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentBlue,
                            disabledContainerColor = CardBackground,
                            contentColor = LightText,
                            disabledContentColor = GrayText
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = AccentBlue
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Scanning",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Scan Now",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Scan Now",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                },
                trailingButton = {
                    SplitButtonDefaults.TrailingButton(
                        checked = cadenceExpanded,
                        onCheckedChange = { cadenceExpanded = it },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentBlue,
                            contentColor = LightText
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = cadence.label,
                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Select Cadence (${cadence.label})",
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = arrowRotation }
                        )
                    }
                }
            )
        }

        DropdownMenu(
            expanded = cadenceExpanded,
            onDismissRequest = { cadenceExpanded = false },
            containerColor = CardBackground
        ) {
            ScanCadence.entries.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Cadence: ${item.label}",
                            color = if (item == cadence) AccentBlue else LightText,
                            style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                            fontWeight = if (item == cadence) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        cadenceExpanded = false
                        onSelectCadence(item)
                    }
                )
            }
        }
    }
}

@Composable
private fun WsStatusPill(wsState: WsConnectionState) {
    val color = when (wsState) {
        WsConnectionState.CONNECTED -> EmeraldBull
        WsConnectionState.CONNECTING -> GoldNeutral
        WsConnectionState.RECONNECTING -> AmberWarning
        WsConnectionState.DISCONNECTED -> GrayText
    }
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Text(
            text = wsState.label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ApiWeightPill(
    rateLimit: RateLimitTelemetry,
    countdownSec: Int
) {
    val (bgColor, textColor, label) = when (rateLimit.state) {
        LimiterState.GLOBAL_PAUSE -> Triple(
            CoralNegative.copy(alpha = 0.16f),
            CoralNegative,
            "PAUSED (rollover ${countdownSec}s) • ${rateLimit.usedWeight1m}/${rateLimit.limit1m}"
        )
        LimiterState.BACKOFF -> Triple(
            CoralNegative.copy(alpha = 0.16f),
            CoralNegative,
            "HTTP ${rateLimit.lastHttpCode ?: 429} BACKOFF (${countdownSec}s)"
        )
        LimiterState.SOFT_PACING -> Triple(
            AmberWarning.copy(alpha = 0.16f),
            AmberWarning,
            "SOFT PACING • ${rateLimit.usedWeight1m}/${rateLimit.limit1m}"
        )
        LimiterState.NORMAL -> Triple(
            CardBackground,
            if (rateLimit.usedWeight1m > 0) EmeraldBull else GrayText,
            "Weight: ${rateLimit.usedWeight1m} / ${rateLimit.limit1m}"
        )
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.5f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun UniverseSelectorChip(
    selected: UniversePreset,
    onClick: () -> Unit
) {
    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.5f)),
        modifier = Modifier
            .height(32.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Universe: ${selected.label} ▾",
                style = MaterialTheme.typography.labelMedium,
                color = LightText,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SortSelectorChip(
    sortColumn: SortColumn,
    sortAscending: Boolean,
    onClick: () -> Unit
) {
    val dirArrow = if (sortAscending) "▲" else "▼"
    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = Modifier
            .height(32.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Sort: ${sortColumn.label} $dirArrow",
                style = MaterialTheme.typography.labelMedium,
                color = LightText,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
