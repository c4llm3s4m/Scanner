package com.siam.perpradarscanner.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanOp
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
import com.siam.perpradarscanner.data.rule.RecordedScanPoint
import com.siam.perpradarscanner.data.rule.RuleAction
import com.siam.perpradarscanner.data.rule.RuleCondition
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.CyanAbsorption
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.EmeraldBull
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.GreenPositive
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.MutedText
import com.siam.perpradarscanner.ui.theme.TabularStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class RuleHarvesterTab(val label: String) {
    RULES("Rules"),
    EVENTS("Events"),
    OUTCOMES("Outcomes")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleHarvesterSheet(
    rules: List<TelemetryRule>,
    recordedEvents: List<RecordedRuleEvent>,
    trackedOutcomes: List<TrackedOutcomeEvent>,
    onToggleRule: (String) -> Unit,
    onResetDefaults: () -> Unit,
    onExportCsv: () -> String,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var selectedTab by remember { mutableStateOf(RuleHarvesterTab.RULES) }
    val expandedEventIds = remember { mutableStateMapOf<String, Boolean>() }

    val activeRulesCount = rules.count { it.enabled }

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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "RULES & TELEMETRY HARVESTER",
                        style = MaterialTheme.typography.titleLarge,
                        color = LightText
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        SheetSummaryPill(
                            text = "ACTIVE $activeRulesCount/${rules.size}",
                            accent = if (activeRulesCount > 0) GreenPositive else GrayText
                        )
                        SheetSummaryPill(
                            text = "EVENTS ${recordedEvents.size}",
                            accent = AccentBlue
                        )
                        SheetSummaryPill(
                            text = "OUTCOMES ${trackedOutcomes.size}",
                            accent = CyanAbsorption
                        )
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = GrayText
                    )
                }
            }

            // Connected Expressive ButtonGroup + ToggleButton selector
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
                val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
                val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
                val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                val tabs = RuleHarvesterTab.entries

                ButtonGroup(
                    overflowIndicator = { menuState ->
                        ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
                    },
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = selectedTab == tab
                        val shapes = when (index) {
                            0 -> leadingShapes
                            tabs.lastIndex -> trailingShapes
                            else -> middleShapes
                        }
                        customItem(
                            buttonGroupContent = {
                                val interactionSource = remember { MutableInteractionSource() }
                                ToggleButton(
                                    checked = selected,
                                    onCheckedChange = { selectedTab = tab },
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
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp),
                                    interactionSource = interactionSource
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            },
                            menuContent = { menuState ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (selected) AccentBlue else LightText
                                        )
                                    },
                                    onClick = {
                                        menuState.dismiss()
                                        selectedTab = tab
                                    }
                                )
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = ElevatedBorder)

            when (selectedTab) {
                RuleHarvesterTab.RULES -> RulesTabContent(
                    rules = rules,
                    onToggleRule = onToggleRule,
                    onResetDefaults = onResetDefaults,
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.EVENTS -> EventsTabContent(
                    events = recordedEvents,
                    expandedEventIds = expandedEventIds,
                    onToggleExpand = { id ->
                        val current = expandedEventIds[id] ?: false
                        expandedEventIds[id] = !current
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.OUTCOMES -> OutcomesTabContent(
                    outcomes = trackedOutcomes,
                    onExportCsv = onExportCsv,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun RulesTabContent(
    rules: List<TelemetryRule>,
    onToggleRule: (String) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Active Telemetry Rules",
                style = MaterialTheme.typography.titleMedium,
                color = LightText,
                fontWeight = FontWeight.Bold
            )

            TextButton(
                onClick = onResetDefaults,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Reset Defaults",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentBlue,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (rules.isEmpty()) {
            EmptyTabNotice(
                message = "No telemetry rules configured. Tap Reset Defaults to restore built-in rules."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(rules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggle = { onToggleRule(rule.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
    rule: TelemetryRule,
    onToggle: () -> Unit
) {
    val borderColor = if (rule.enabled) EmeraldBull.copy(alpha = 0.45f) else ElevatedBorder
    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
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
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (rule.enabled) LightText else GrayText,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val tfText = rule.timeframeFilter?.takeIf { it.isNotBlank() } ?: "ALL TF"
                        SheetSummaryPill(
                            text = tfText,
                            accent = if (rule.timeframeFilter != null) AccentBlue else GrayText
                        )
                        SheetSummaryPill(
                            text = "COOLDOWN ${rule.cooldownScans} SCANS",
                            accent = GrayText
                        )
                    }
                }

                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LightText,
                        checkedTrackColor = GreenPositive,
                        uncheckedThumbColor = GrayText,
                        uncheckedTrackColor = DebugPanelBg,
                        uncheckedBorderColor = ElevatedBorder
                    )
                )
            }

            // Condition pills
            if (rule.conditions.all.isNotEmpty() || rule.conditions.any.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rule.conditions.all.forEach { cond ->
                        ConditionBadge(
                            prefix = "ALL:",
                            label = formatRuleCondition(cond),
                            accent = CyanAbsorption
                        )
                    }
                    rule.conditions.any.forEach { cond ->
                        ConditionBadge(
                            prefix = "ANY:",
                            label = formatRuleCondition(cond),
                            accent = GoldNeutral
                        )
                    }
                }
            }

            // Action pills
            if (rule.actions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rule.actions.forEach { action ->
                        val (label, accent) = formatActionBadge(action)
                        SheetSummaryPill(text = label, accent = accent)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventsTabContent(
    events: List<RecordedRuleEvent>,
    expandedEventIds: Map<String, Boolean>,
    onToggleExpand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (events.isEmpty()) {
        EmptyTabNotice(
            message = "No snapshot events recorded yet. Enabled rules with RECORD actions will capture multi-scan trajectories here.",
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        items(events, key = { it.id }) { event ->
            val expanded = expandedEventIds[event.id] == true
            Surface(
                color = CardBackground,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (expanded) AccentBlue.copy(alpha = 0.5f) else ElevatedBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleExpand(event.id) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = event.symbol,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LightText,
                                    fontWeight = FontWeight.Bold
                                )
                                SheetSummaryPill(text = event.timeframe, accent = AccentBlue)
                                SheetSummaryPill(text = event.tag, accent = CyanAbsorption)
                            }
                            Text(
                                text = "${event.ruleName} • ${formatEventTimestamp(event.triggeredAtMs)}",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = GrayText
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${event.historyPoints.size}b",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = MutedText
                            )
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (expanded) "Collapse Trajectory" else "Expand Trajectory",
                                tint = GrayText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (event.matchedConditionsSummary.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            event.matchedConditionsSummary.forEach { summary ->
                                Surface(
                                    color = DebugPanelBg,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, ElevatedBorder)
                                ) {
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                        color = LightText.copy(alpha = 0.9f),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = expanded) {
                        EventTrajectoryTable(points = event.historyPoints)
                    }
                }
            }
        }
    }
}

@Composable
private fun EventTrajectoryTable(points: List<RecordedScanPoint>) {
    if (points.isEmpty()) {
        Text(
            text = "No scan points captured.",
            style = MaterialTheme.typography.bodySmall,
            color = GrayText
        )
        return
    }

    val scrollState = rememberScrollState()
    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrajectoryCell("Scan", 44.dp, GrayText, FontWeight.Bold, TextAlign.Start)
                TrajectoryCell("Price", 82.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Struct", 52.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Tact", 48.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Inv", 46.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Crowd", 52.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Trade", 52.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("OI Δ%", 64.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Effort", 56.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("24h Δ%", 66.dp, GrayText, FontWeight.Bold, TextAlign.End)
            }

            HorizontalDivider(color = ElevatedBorder)

            val lastIdx = points.lastIndex
            points.forEachIndexed { idx, pt ->
                val relOffset = lastIdx - idx
                val scanLabel = if (relOffset == 0) "t0" else "t-$relOffset"
                val isTrigger = relOffset == 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrajectoryCell(
                        text = scanLabel,
                        width = 44.dp,
                        color = if (isTrigger) CyanAbsorption else GrayText,
                        fontWeight = if (isTrigger) FontWeight.Bold else FontWeight.Medium,
                        align = TextAlign.Start
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.price(pt.livePrice),
                        width = 82.dp,
                        color = LightText,
                        fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = "${pt.struct}",
                        width = 52.dp,
                        color = TelemetryFormat.directionScoreColor(pt.struct),
                        fontWeight = FontWeight.SemiBold,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = "${pt.tact}",
                        width = 48.dp,
                        color = TelemetryFormat.directionScoreColor(pt.tact),
                        fontWeight = FontWeight.SemiBold,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = "${pt.inv}",
                        width = 46.dp,
                        color = LightText,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = "${pt.crowd}",
                        width = 52.dp,
                        color = TelemetryFormat.crowdingColor(pt.crowd),
                        fontWeight = FontWeight.SemiBold,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = "${pt.trade}",
                        width = 52.dp,
                        color = if (pt.trade >= 70) GreenPositive else LightText,
                        fontWeight = FontWeight.SemiBold,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.signedPct(pt.oiDeltaPct, 2),
                        width = 64.dp,
                        color = if (pt.oiDeltaPct >= 0.0) GreenPositive else CoralNegative,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.effort(pt.effortRatio),
                        width = 56.dp,
                        color = if (pt.effortRatio >= 1.25) CyanAbsorption else LightText,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.signedPct(pt.change24hPct, 2),
                        width = 66.dp,
                        color = if (pt.change24hPct >= 0.0) GreenPositive else CoralNegative,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                }
            }
        }
    }
}

@Composable
private fun TrajectoryCell(
    text: String,
    width: Dp,
    color: Color,
    fontWeight: FontWeight,
    align: TextAlign
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
        color = color,
        fontWeight = fontWeight,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 3.dp, vertical = 2.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutcomesTabContent(
    outcomes: List<TrackedOutcomeEvent>,
    onExportCsv: () -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    val totalCount = outcomes.size
    val resolvedList = remember(outcomes) { outcomes.filter { it.isResolved && it.forwardReturnPct != null } }
    val resolvedCount = resolvedList.size
    val pendingCount = totalCount - resolvedCount
    val avgReturnPct = remember(resolvedList) {
        if (resolvedList.isNotEmpty()) {
            resolvedList.mapNotNull { it.forwardReturnPct }.average()
        } else {
            null
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Summary & Export Strip
        Surface(
            color = CardBackground,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, ElevatedBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                        OutcomeStatItem(label = "TRACKED", value = "$totalCount", valueColor = LightText)
                        OutcomeStatItem(label = "PENDING", value = "$pendingCount", valueColor = GoldNeutral)
                        OutcomeStatItem(label = "RESOLVED", value = "$resolvedCount", valueColor = AccentBlue)
                        OutcomeStatItem(
                            label = "AVG FWD",
                            value = avgReturnPct?.let { TelemetryFormat.signedPct(it, 2) } ?: "--",
                            valueColor = when {
                                avgReturnPct == null -> GrayText
                                avgReturnPct >= 0.0 -> GreenPositive
                                else -> CoralNegative
                            }
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val csv = onExportCsv()
                                clipboardManager.setText(AnnotatedString(csv))
                                Toast.makeText(
                                    context,
                                    "Copied $totalCount outcome rows as CSV",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = DebugPanelBg,
                                contentColor = AccentBlue
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy CSV",
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Copy CSV",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val csv = onExportCsv()
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "PerpRadar Telemetry Outcomes CSV")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(sendIntent, "Share Outcomes CSV")
                                    )
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = DebugPanelBg,
                                contentColor = CyanAbsorption
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share CSV",
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Share CSV",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (outcomes.isEmpty()) {
            EmptyTabNotice(
                message = "No tracked outcomes yet. Enabled rules with TAG actions will register forward return targets here."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(outcomes, key = { it.id }) { outcome ->
                    OutcomeCard(outcome = outcome)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutcomeCard(outcome: TrackedOutcomeEvent) {
    val retPct = outcome.forwardReturnPct
    val isResolved = outcome.isResolved && retPct != null
    val statusColor = when {
        !isResolved -> GoldNeutral
        retPct >= 0.0 -> GreenPositive
        else -> CoralNegative
    }

    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (isResolved) statusColor.copy(alpha = 0.45f) else ElevatedBorder
        ),
        modifier = Modifier.fillMaxWidth()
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
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = outcome.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                    SheetSummaryPill(text = outcome.timeframe, accent = AccentBlue)
                    SheetSummaryPill(text = outcome.tag, accent = CyanAbsorption)
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f))
                ) {
                    val badgeText = if (isResolved) {
                        TelemetryFormat.signedPct(retPct, 2)
                    } else {
                        "PENDING (+${outcome.trackOutcomeMinutes}m)"
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Entry -> Resolved price & timestamp
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val resolvedPriceText = outcome.resolvedPrice?.let { TelemetryFormat.price(it) } ?: "Pending"
                Text(
                    text = "Entry ${TelemetryFormat.price(outcome.entryPrice)} → $resolvedPriceText",
                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                    color = LightText,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatEventTimestamp(outcome.triggeredAtMs),
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = GrayText
                )
            }

            // Trigger score snapshot
            val f = outcome.triggerFeatures
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScoreSnapshotChip("Struct", f.struct, TelemetryFormat.directionScoreColor(f.struct))
                ScoreSnapshotChip("Tact", f.tact, TelemetryFormat.directionScoreColor(f.tact))
                ScoreSnapshotChip("Inv", f.inv, LightText)
                ScoreSnapshotChip("Crowd", f.crowd, TelemetryFormat.crowdingColor(f.crowd))
                ScoreSnapshotChip("Trade", f.trade, if (f.trade >= 70) GreenPositive else LightText)
            }
        }
    }
}

@Composable
private fun OutcomeStatItem(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = GrayText
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.merge(TabularStyle),
            color = valueColor,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ScoreSnapshotChip(
    label: String,
    score: Int,
    valueColor: Color
) {
    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, ElevatedBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = GrayText
            )
            Text(
                text = "$score",
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = valueColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SheetSummaryPill(
    text: String,
    accent: Color
) {
    Surface(
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
            color = accent,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ConditionBadge(
    prefix: String,
    label: String,
    accent: Color
) {
    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, ElevatedBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = prefix,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = LightText
            )
        }
    }
}

@Composable
private fun EmptyTabNotice(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = GrayText,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun formatRuleCondition(condition: RuleCondition): String = when (condition) {
    is NumericCondition -> {
        val opStr = when (condition.op) {
            NumericOp.GT -> ">"
            NumericOp.GTE -> ">="
            NumericOp.LT -> "<"
            NumericOp.LTE -> "<="
            NumericOp.EQ -> "=="
            NumericOp.DELTA_GTE -> "Δ>="
            NumericOp.DELTA_LTE -> "Δ<="
        }
        val valStr = formatCompactConditionNumber(condition.value)
        val lb = if (condition.lookbackScans > 0) " (${condition.lookbackScans}b)" else ""
        "${condition.field.label} $opStr $valStr$lb"
    }

    is EnumCondition -> when (condition.op) {
        EnumOp.EQ -> "${condition.field.label} == ${condition.value}"
        EnumOp.NEQ -> "${condition.field.label} != ${condition.value}"
        EnumOp.BECAME -> "${condition.field.label} → ${condition.value}"
        EnumOp.CHANGED_FROM_TO -> "${condition.field.label}: ${condition.fromValue ?: "?"} → ${condition.value}"
    }

    is BooleanCondition -> when (condition.op) {
        BooleanOp.IS -> "${condition.field.label} is ${condition.value}"
        BooleanOp.BECAME -> "${condition.field.label} → ${condition.value}"
    }
}

private fun formatCompactConditionNumber(value: Double): String {
    val isWhole = abs(value - value.toLong().toDouble()) < 1e-9
    return if (isWhole) {
        value.toLong().toString()
    } else {
        "%.2f".format(Locale.US, value).trimEnd('0').trimEnd('.')
    }
}

private fun formatActionBadge(action: RuleAction): Pair<String, Color> = when (action) {
    is RecordEventAction -> "RECORD ${action.includeHistoryScans}b" to CyanAbsorption
    is TagEventAction -> "TAG +${action.trackOutcomeMinutes}m" to GoldNeutral
    is AlertAction -> "ALERT" to EmeraldBull
    is PaperBotAction -> "PAPER BOT ${action.maxLeverage}x" to AccentBlue
}

private fun formatEventTimestamp(timestampMs: Long): String {
    val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    return fmt.format(Date(timestampMs))
}
