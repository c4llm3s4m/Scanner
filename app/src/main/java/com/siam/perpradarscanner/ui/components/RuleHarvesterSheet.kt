package com.siam.perpradarscanner.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BulkTrajectoryExportResult
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanOp
import com.siam.perpradarscanner.data.rule.CompilerBackendMode
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAccountEpoch
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotPosition
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
import com.siam.perpradarscanner.data.rule.RecordedScanPoint
import com.siam.perpradarscanner.data.rule.RuleAction
import com.siam.perpradarscanner.data.rule.RuleCompileResult
import com.siam.perpradarscanner.data.rule.RuleCompilerStatus
import com.siam.perpradarscanner.data.rule.RuleCondition
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.data.rule.RuleStore
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.AmberWarning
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class RuleHarvesterTab(val label: String) {
    RULES("Rules"),
    EVENTS("Events"),
    OUTCOMES("Outcomes"),
    BOTS("Bots")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleHarvesterSheet(
    rules: List<TelemetryRule>,
    recordedEvents: List<RecordedRuleEvent>,
    trackedOutcomes: List<TrackedOutcomeEvent>,
    openPositions: List<PaperBotPosition>,
    closedPositions: List<PaperBotPosition>,
    virtualEquityUsd: Double,
    accountEpoch: PaperBotAccountEpoch,
    compilerStatus: RuleCompilerStatus,
    compiledDraftRule: RuleCompileResult.Success?,
    compilerError: String?,
    onToggleRule: (String) -> Unit,
    onDeleteRule: (String) -> Unit,
    onResetDefaults: () -> Unit,
    onExportCsv: () -> String,
    onExportOutcomeCsv: (String) -> String? = { id ->
        trackedOutcomes.firstOrNull { it.id == id }?.let {
            RuleEventRecorder.formatSingleOutcomeCsv(it, recordedEvents)
        }
    },
    onExportBulkTrajectoriesCsvToStream: (OutputStream) -> BulkTrajectoryExportResult = { stream ->
        val writer = BufferedWriter(OutputStreamWriter(stream, Charsets.UTF_8))
        val res = RuleEventRecorder.writeBulkTrajectoriesCsv(writer, trackedOutcomes, recordedEvents)
        writer.flush()
        res
    },
    onExportBotTradesCsv: () -> String,
    onExportBotLedgerJsonl: () -> String,
    onClosePosition: (String) -> Unit,
    onResetPaperAccount: () -> Unit,
    onCompilePrompt: (String) -> Unit,
    onConfirmCompiledRule: () -> Unit,
    onDiscardCompiledRule: () -> Unit,
    onImportRuleJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var selectedTab by remember { mutableStateOf(RuleHarvesterTab.RULES) }
    val expandedEventIds = remember { mutableStateMapOf<String, Boolean>() }
    val expandedOutcomeIds = remember { mutableStateMapOf<String, Boolean>() }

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
                .imePadding()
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
                        SheetSummaryPill(
                            text = "BOTS ${openPositions.size} OPEN",
                            accent = if (openPositions.isNotEmpty()) EmeraldBull else GrayText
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
                    compilerStatus = compilerStatus,
                    compiledDraftRule = compiledDraftRule,
                    compilerError = compilerError,
                    onToggleRule = onToggleRule,
                    onDeleteRule = onDeleteRule,
                    onResetDefaults = onResetDefaults,
                    onCompilePrompt = onCompilePrompt,
                    onConfirmCompiledRule = onConfirmCompiledRule,
                    onDiscardCompiledRule = onDiscardCompiledRule,
                    onImportRuleJson = onImportRuleJson,
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.EVENTS -> EventsTabContent(
                    events = recordedEvents,
                    trackedOutcomes = trackedOutcomes,
                    expandedEventIds = expandedEventIds,
                    onToggleExpand = { id ->
                        val current = expandedEventIds[id] ?: false
                        expandedEventIds[id] = !current
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.OUTCOMES -> OutcomesTabContent(
                    outcomes = trackedOutcomes,
                    recordedEvents = recordedEvents,
                    expandedOutcomeIds = expandedOutcomeIds,
                    onToggleExpand = { id ->
                        val current = expandedOutcomeIds[id] ?: false
                        expandedOutcomeIds[id] = !current
                    },
                    onExportCsv = onExportCsv,
                    onExportOutcomeCsv = onExportOutcomeCsv,
                    onExportBulkTrajectoriesCsvToStream = onExportBulkTrajectoriesCsvToStream,
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.BOTS -> BotsTabContent(
                    openPositions = openPositions,
                    closedPositions = closedPositions,
                    virtualEquityUsd = virtualEquityUsd,
                    accountEpoch = accountEpoch,
                    onExportBotTradesCsv = onExportBotTradesCsv,
                    onExportBotLedgerJsonl = onExportBotLedgerJsonl,
                    onClosePosition = onClosePosition,
                    onResetPaperAccount = onResetPaperAccount,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RulesTabContent(
    rules: List<TelemetryRule>,
    compilerStatus: RuleCompilerStatus,
    compiledDraftRule: RuleCompileResult.Success?,
    compilerError: String?,
    onToggleRule: (String) -> Unit,
    onDeleteRule: (String) -> Unit,
    onResetDefaults: () -> Unit,
    onCompilePrompt: (String) -> Unit,
    onConfirmCompiledRule: () -> Unit,
    onDiscardCompiledRule: () -> Unit,
    onImportRuleJson: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var promptText by rememberSaveable { mutableStateOf("") }
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        item(key = "nl_rule_compiler") {
            RuleCompilerCard(
                promptText = promptText,
                onPromptChange = { promptText = it },
                compilerStatus = compilerStatus,
                compilerError = compilerError,
                onPasteJsonClick = {
                    val clipText = clipboardManager.getText()?.text.orEmpty()
                    onImportRuleJson(clipText)
                },
                onCompileClick = { onCompilePrompt(promptText) }
            )
        }

        if (compiledDraftRule != null) {
            item(key = "compiled_draft_confirmation") {
                CompiledDraftConfirmationCard(
                    draft = compiledDraftRule,
                    onSave = {
                        onConfirmCompiledRule()
                        promptText = ""
                    },
                    onDiscard = onDiscardCompiledRule
                )
            }
        }

        item(key = "active_rules_header") {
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
        }

        if (rules.isEmpty()) {
            item(key = "empty_rules") {
                EmptyTabNotice(
                    message = "No telemetry rules configured. Tap Reset Defaults to restore built-in rules."
                )
            }
        } else {
            items(rules, key = { it.id }) { rule ->
                RuleCard(
                    rule = rule,
                    onToggle = { onToggleRule(rule.id) },
                    onDelete = { onDeleteRule(rule.id) }
                )
            }
        }
    }
}

@Composable
private fun RuleCompilerCard(
    promptText: String,
    onPromptChange: (String) -> Unit,
    compilerStatus: RuleCompilerStatus,
    compilerError: String?,
    onPasteJsonClick: () -> Unit,
    onCompileClick: () -> Unit
) {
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NATURAL-LANGUAGE RULE COMPILER",
                    style = MaterialTheme.typography.labelMedium,
                    color = LightText,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                OutlinedButton(
                    onClick = onPasteJsonClick,
                    enabled = !compilerStatus.isCompiling,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = DebugPanelBg,
                        contentColor = CyanAbsorption
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(
                        text = "Paste JSON",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            OutlinedTextField(
                value = promptText,
                onValueChange = onPromptChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                placeholder = {
                    Text(
                        text = "e.g. Short 3x when DISTRIBUTION, trade >= 30, crowd >= 50, OI became LONG EXIT, SL 2%, TP 3%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = ElevatedBorder,
                    focusedTextColor = LightText,
                    unfocusedTextColor = LightText,
                    cursorColor = AccentBlue,
                    focusedContainerColor = DebugPanelBg,
                    unfocusedContainerColor = DebugPanelBg
                ),
                shape = RoundedCornerShape(8.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Compiles to draft preview before saving",
                    style = MaterialTheme.typography.labelSmall,
                    color = GrayText,
                    modifier = Modifier.weight(1f)
                )

                OutlinedButton(
                    onClick = onCompileClick,
                    enabled = !compilerStatus.isCompiling && promptText.isNotBlank(),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (!compilerStatus.isCompiling && promptText.isNotBlank()) AccentBlue else ElevatedBorder
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = AccentBlue.copy(alpha = 0.16f),
                        contentColor = LightText,
                        disabledContainerColor = DebugPanelBg,
                        disabledContentColor = GrayText
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    if (compilerStatus.isCompiling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = AccentBlue
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (compilerStatus.isCompiling) "Compiling..." else "Compile",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            val visibleError = compilerError ?: compilerStatus.lastError
            if (!visibleError.isNullOrBlank()) {
                Text(
                    text = visibleError,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralNegative
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompiledDraftConfirmationCard(
    draft: RuleCompileResult.Success,
    onSave: () -> Unit,
    onDiscard: () -> Unit
) {
    var showRawJson by rememberSaveable(draft.rule.id) { mutableStateOf(false) }
    val rule = draft.rule
    val backendAccent = when (draft.backend) {
        CompilerBackendMode.DETERMINISTIC_FALLBACK -> CyanAbsorption
    }

    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.5.dp, AccentBlue.copy(alpha = 0.75f)),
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
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "CONFIRM COMPILED RULE",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentBlue,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                }

                SheetSummaryPill(
                    text = draft.backend.label,
                    accent = backendAccent
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val tfLabel = rule.timeframeFilter?.takeIf { it.isNotBlank() } ?: "ALL TF"
                SheetSummaryPill(text = tfLabel, accent = if (rule.timeframeFilter != null) AccentBlue else GrayText)
                SheetSummaryPill(text = "COOLDOWN ${rule.cooldownScans} SCANS", accent = GrayText)
            }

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

            if (rule.actions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rule.actions.forEach { action ->
                        val (label, accent) = when (action) {
                            is PaperBotAction ->
                                "PAPER BOT ${action.side} ${action.maxLeverage}x • SL ${formatCompactConditionNumber(action.stopLossPct)}% TP ${formatCompactConditionNumber(action.takeProfitPct)}%" to AccentBlue
                            else -> formatActionBadge(action)
                        }
                        SheetSummaryPill(text = label, accent = accent)
                    }
                }
            }

            TextButton(
                onClick = { showRawJson = !showRawJson },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (showRawJson) "Hide Raw JSON" else "Preview Raw JSON",
                    style = MaterialTheme.typography.labelSmall,
                    color = GrayText
                )
            }

            AnimatedVisibility(visible = showRawJson) {
                Surface(
                    color = CardBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElevatedBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = draft.rawJson,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace).merge(TabularStyle),
                        color = LightText.copy(alpha = 0.9f),
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDiscard,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CoralNegative.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CardBackground,
                        contentColor = CoralNegative
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                ) {
                    Text(
                        text = "Discard",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onSave,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, GreenPositive.copy(alpha = 0.8f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = GreenPositive.copy(alpha = 0.16f),
                        contentColor = GreenPositive
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                ) {
                    Text(
                        text = "Save & Enable",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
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
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = if (rule.enabled) EmeraldBull.copy(alpha = 0.45f) else ElevatedBorder
    val isCustomRule = !RuleStore.isBuiltInRuleId(rule.id)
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isCustomRule) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete Rule",
                                tint = CoralNegative,
                                modifier = Modifier.size(18.dp)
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
    trackedOutcomes: List<TrackedOutcomeEvent>,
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

    val visibleEvents = remember(events) { events.take(200) }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        items(visibleEvents, key = { it.id }) { event ->
            val expanded = expandedEventIds[event.id] == true
            val prePoints = remember(event) {
                val byTs = LinkedHashMap<Long, RecordedScanPoint>()
                for (pt in event.priorHistoryPoints) {
                    byTs[pt.timestampMs] = pt
                }
                for (pt in event.historyPoints) {
                    byTs[pt.timestampMs] = pt
                }
                byTs.values.sortedBy { it.timestampMs }
            }
            val triggerTs = prePoints.lastOrNull()?.timestampMs ?: event.triggeredAtMs
            val postPoints = remember(event, trackedOutcomes, triggerTs) {
                RuleEventRecorder.resolveEventPostTriggerPoints(
                    event = event,
                    trackedOutcomes = trackedOutcomes,
                    triggerTs = triggerTs
                )
            }
            val allPoints = remember(prePoints, postPoints) { prePoints + postPoints }
            val triggerIdx = (prePoints.size - 1).coerceAtLeast(0)
            val stepCountLabel = if (postPoints.isNotEmpty()) {
                "${prePoints.size}+${postPoints.size}b"
            } else {
                "${prePoints.size}b"
            }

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
                                text = stepCountLabel,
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
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(color = ElevatedBorder)
                            val firstLabel = if (prePoints.size <= 1) "t0" else "t-${prePoints.lastIndex}"
                            val lastLabel = if (postPoints.isNotEmpty()) "t+${postPoints.size}" else "t0"
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                SheetSummaryPill(
                                    text = "WINDOW $firstLabel..$lastLabel • ${allPoints.size} SCANS",
                                    accent = AccentBlue
                                )
                                SheetSummaryPill(
                                    text = "PRE ${prePoints.size}",
                                    accent = CyanAbsorption
                                )
                                if (postPoints.isNotEmpty()) {
                                    SheetSummaryPill(
                                        text = "POST +${postPoints.size}",
                                        accent = AccentBlue
                                    )
                                }
                            }
                            EventTrajectoryTable(
                                points = allPoints,
                                triggerIndex = triggerIdx
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventTrajectoryTable(
    points: List<RecordedScanPoint>,
    triggerIndex: Int = points.lastIndex
) {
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
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrajectoryCell("Scan", 52.dp, GrayText, FontWeight.Bold, TextAlign.Start)
                TrajectoryCell("Time", 68.dp, GrayText, FontWeight.Bold, TextAlign.Start)
                TrajectoryCell("Price", 86.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Stage", 126.dp, GrayText, FontWeight.Bold, TextAlign.Start)
                TrajectoryCell("Struct", 52.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Tact", 48.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Inv", 46.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Crowd", 54.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Trade", 52.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("OI Δ%", 66.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("Effort", 58.dp, GrayText, FontWeight.Bold, TextAlign.End)
                TrajectoryCell("24h Δ%", 68.dp, GrayText, FontWeight.Bold, TextAlign.End)
            }

            HorizontalDivider(
                color = ElevatedBorder,
                modifier = Modifier.padding(vertical = 2.dp)
            )

            val resolvedTriggerIdx = triggerIndex.coerceIn(0, points.lastIndex)
            points.forEachIndexed { idx, pt ->
                if (idx == resolvedTriggerIdx && resolvedTriggerIdx > 0) {
                    HorizontalDivider(
                        color = CyanAbsorption.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                } else if (idx == resolvedTriggerIdx + 1 && resolvedTriggerIdx < points.lastIndex) {
                    HorizontalDivider(
                        color = AccentBlue.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }

                val relOffset = idx - resolvedTriggerIdx
                val scanLabel = when {
                    relOffset == 0 -> "t0"
                    relOffset < 0 -> "t$relOffset"
                    else -> "t+$relOffset"
                }
                val isTrigger = relOffset == 0
                val isPost = relOffset > 0
                val rowBgModifier = when {
                    isTrigger -> Modifier
                        .background(CyanAbsorption.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                        .border(0.5.dp, CyanAbsorption.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    isPost -> Modifier
                        .background(AccentBlue.copy(alpha = 0.06f), RoundedCornerShape(6.dp))
                    idx % 2 == 1 -> Modifier
                        .background(CardBackground.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    else -> Modifier
                }
                val (compactStage, stageColor) = formatCompactStage(pt.confirmedStage, pt.bearSubStage)

                Row(
                    modifier = rowBgModifier.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrajectoryCell(
                        text = scanLabel,
                        width = 52.dp,
                        color = when {
                            isTrigger -> CyanAbsorption
                            isPost -> AccentBlue
                            else -> GrayText
                        },
                        fontWeight = if (isTrigger) FontWeight.Bold else FontWeight.Medium,
                        align = TextAlign.Start
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.timeHms(pt.timestampMs),
                        width = 68.dp,
                        color = if (isTrigger) LightText else GrayText,
                        fontWeight = if (isTrigger) FontWeight.Medium else FontWeight.Normal,
                        align = TextAlign.Start
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.price(pt.livePrice),
                        width = 86.dp,
                        color = LightText,
                        fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = compactStage,
                        width = 126.dp,
                        color = stageColor,
                        fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Medium,
                        align = TextAlign.Start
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
                        width = 54.dp,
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
                        width = 66.dp,
                        color = if (pt.oiDeltaPct >= 0.0) GreenPositive else CoralNegative,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.effort(pt.effortRatio),
                        width = 58.dp,
                        color = if (pt.effortRatio >= 1.25) CyanAbsorption else LightText,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                    TrajectoryCell(
                        text = TelemetryFormat.signedPct(pt.change24hPct, 2),
                        width = 68.dp,
                        color = if (pt.change24hPct >= 0.0) GreenPositive else CoralNegative,
                        fontWeight = FontWeight.Normal,
                        align = TextAlign.End
                    )
                }
            }
        }
    }
}

private fun formatCompactStage(confirmedStage: String, bearSubStage: String): Pair<String, Color> {
    val bearSub = BearSubStage.entries.firstOrNull { it.name == bearSubStage } ?: BearSubStage.NONE
    val label = when (confirmedStage) {
        "EARLY / ESTABLISHED BEAR" -> when (bearSub) {
            BearSubStage.EARLY_BEAR -> "EARLY BEAR"
            BearSubStage.ESTABLISHED_BEAR -> "ESTAB BEAR"
            BearSubStage.NONE -> "EARLY/EST BEAR"
        }
        "LATE-STAGE BEAR / SQUEEZE RISK" -> "LATE BEAR/SQZ"
        "LATE-STAGE BULL" -> "LATE BULL"
        "ESTABLISHED BULL" -> "ESTAB BULL"
        "RANGEBOUND / ROTATION" -> "ROTATION"
        "BULL EXHAUSTION" -> "BULL EXHAUST"
        else -> confirmedStage
    }
    return label to TelemetryFormat.stageColor(confirmedStage, bearSub)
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
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutcomesTabContent(
    outcomes: List<TrackedOutcomeEvent>,
    recordedEvents: List<RecordedRuleEvent>,
    expandedOutcomeIds: Map<String, Boolean>,
    onToggleExpand: (String) -> Unit,
    onExportCsv: () -> String,
    onExportOutcomeCsv: (String) -> String?,
    onExportBulkTrajectoriesCsvToStream: (OutputStream) -> BulkTrajectoryExportResult,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    var isSavingTrajectoryCsv by remember { mutableStateOf(false) }
    val saveTrajectoriesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isSavingTrajectoryCsv = true
        coroutineScope.launch(Dispatchers.IO) {
            val exportResult = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    onExportBulkTrajectoriesCsvToStream(stream)
                } ?: error("Unable to open selected CSV destination.")
            }
            withContext(Dispatchers.Main) {
                isSavingTrajectoryCsv = false
                exportResult.onSuccess { stats ->
                    Toast.makeText(
                        context,
                        "Saved ${stats.outcomeCount} outcomes (${stats.rowCount} scan rows) as trajectory CSV v2",
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "Trajectory CSV export failed: ${err.message ?: "I/O error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val totalCount = outcomes.size
    val resolvedList = remember(outcomes) { outcomes.filter { it.isResolved && it.effectiveReturnPct != null } }
    val resolvedCount = resolvedList.size
    val pendingCount = totalCount - resolvedCount
    val winCount = remember(resolvedList) {
        resolvedList.count { (it.effectiveReturnPct ?: 0.0) > 0.0 }
    }
    val winRatePct = if (resolvedCount > 0) {
        (winCount.toDouble() / resolvedCount.toDouble()) * 100.0
    } else {
        null
    }
    val avgEdgePct = remember(resolvedList) {
        if (resolvedList.isNotEmpty()) {
            resolvedList.mapNotNull { it.effectiveReturnPct }.average()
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
                            label = "WIN RATE",
                            value = winRatePct?.let { "%.1f%%".format(Locale.US, it) } ?: "--",
                            valueColor = when {
                                winRatePct == null -> GrayText
                                winRatePct >= 50.0 -> GreenPositive
                                else -> CoralNegative
                            }
                        )
                        OutcomeStatItem(
                            label = "AVG EDGE",
                            value = avgEdgePct?.let { TelemetryFormat.signedPct(it, 2) } ?: "--",
                            valueColor = when {
                                avgEdgePct == null -> GrayText
                                avgEdgePct > 0.0 -> GreenPositive
                                avgEdgePct < 0.0 -> CoralNegative
                                else -> GrayText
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

                        OutlinedButton(
                            onClick = {
                                if (!isSavingTrajectoryCsv) {
                                    saveTrajectoriesLauncher.launch(
                                        "perpradar_trajectories_v2_${System.currentTimeMillis()}.csv"
                                    )
                                }
                            },
                            enabled = !isSavingTrajectoryCsv,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, EmeraldBull.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = DebugPanelBg,
                                contentColor = EmeraldBull
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            if (isSavingTrajectoryCsv) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = EmeraldBull
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Save Trajectory CSV v2",
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isSavingTrajectoryCsv) "Saving..." else "Save Trajectories",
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
            val visibleOutcomes = remember(outcomes) { outcomes.take(200) }
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(visibleOutcomes, key = { it.id }) { outcome ->
                    OutcomeCard(
                        outcome = outcome,
                        recordedEvents = recordedEvents,
                        expanded = expandedOutcomeIds[outcome.id] == true,
                        onToggleExpand = { onToggleExpand(outcome.id) },
                        onExportOutcomeCsv = onExportOutcomeCsv
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OutcomeCard(
    outcome: TrackedOutcomeEvent,
    recordedEvents: List<RecordedRuleEvent>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onExportOutcomeCsv: (String) -> String?
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    val trajectory = remember(outcome, recordedEvents) {
        RuleEventRecorder.resolveOutcomeTrajectory(outcome, recordedEvents)
    }

    val rawRetPct = outcome.forwardReturnPct
    val effectiveRetPct = outcome.effectiveReturnPct
    val isResolved = outcome.isResolved && rawRetPct != null && effectiveRetPct != null
    val statusColor = when {
        !isResolved -> GoldNeutral
        outcome.expectedSide == null -> CyanAbsorption
        effectiveRetPct > 0.0 -> GreenPositive
        effectiveRetPct < 0.0 -> CoralNegative
        else -> GrayText
    }

    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            when {
                expanded -> AccentBlue.copy(alpha = 0.55f)
                isResolved -> statusColor.copy(alpha = 0.45f)
                else -> ElevatedBorder
            }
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
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = statusColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f))
                    ) {
                        val badgeText = when {
                            !isResolved -> "PENDING (+${outcome.trackOutcomeMinutes}m)"
                            outcome.expectedSide != null ->
                                "${outcome.expectedSide} ${TelemetryFormat.signedPct(effectiveRetPct, 2)}"
                            else -> "RAW ${TelemetryFormat.signedPct(rawRetPct, 2)}"
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    val stepCountLabel = if (trajectory.postTriggerPoints.isNotEmpty()) {
                        "${trajectory.preTriggerPoints.size}+${trajectory.postTriggerPoints.size}b"
                    } else {
                        "${trajectory.preTriggerPoints.size}b"
                    }
                    Text(
                        text = stepCountLabel,
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = MutedText
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse Outcome Scans" else "Expand Outcome Scans",
                        tint = GrayText,
                        modifier = Modifier.size(20.dp)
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

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = ElevatedBorder)

                    val firstLabel = trajectory.steps.firstOrNull()?.scanLabel ?: "t0"
                    val lastLabel = trajectory.steps.lastOrNull()?.scanLabel ?: "t0"
                    val isFallback = trajectory.historySource != RuleEventRecorder.HISTORY_SOURCE_RECORDED_EVENT

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            FlowRow(
                                modifier = Modifier.weight(1f, fill = false),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                SheetSummaryPill(
                                    text = "WINDOW $firstLabel..$lastLabel • ${trajectory.steps.size} SCANS",
                                    accent = AccentBlue
                                )
                                SheetSummaryPill(
                                    text = "PRE ${trajectory.preTriggerPoints.size}",
                                    accent = CyanAbsorption
                                )
                                if (trajectory.postTriggerPoints.isNotEmpty()) {
                                    SheetSummaryPill(
                                        text = "POST +${trajectory.postTriggerPoints.size}",
                                        accent = AccentBlue
                                    )
                                }
                                if (isFallback) {
                                    SheetSummaryPill(
                                        text = "SNAPSHOT ONLY",
                                        accent = AmberWarning
                                    )
                                }
                                outcome.maxFavorableExcursionPct?.let { mfe ->
                                    SheetSummaryPill(
                                        text = "MFE ${TelemetryFormat.signedPct(mfe, 2)}",
                                        accent = GreenPositive
                                    )
                                }
                                outcome.maxAdverseExcursionPct?.let { mae ->
                                    SheetSummaryPill(
                                        text = "MAE ${TelemetryFormat.signedPct(mae, 2)}",
                                        accent = CoralNegative
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val csv = onExportOutcomeCsv(outcome.id)
                                            ?: RuleEventRecorder.formatSingleOutcomeCsv(outcome, recordedEvents)
                                        clipboardManager.setText(AnnotatedString(csv))
                                        Toast.makeText(
                                            context,
                                            "Copied ${outcome.symbol} (${trajectory.steps.size} scan rows) CSV",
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
                                        contentDescription = "Copy Outcome CSV",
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
                                        val csv = onExportOutcomeCsv(outcome.id)
                                            ?: RuleEventRecorder.formatSingleOutcomeCsv(outcome, recordedEvents)
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(
                                                Intent.EXTRA_SUBJECT,
                                                "PerpRadar ${outcome.symbol} ${outcome.tag} Scan CSV"
                                            )
                                            putExtra(Intent.EXTRA_TEXT, csv)
                                        }
                                        runCatching {
                                            context.startActivity(
                                                Intent.createChooser(sendIntent, "Share Outcome Scan CSV")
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
                                        contentDescription = "Share Outcome CSV",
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

                        if (isFallback) {
                            Text(
                                text = "Trigger snapshot only — no matching recorded event found for pre-trigger history.",
                                style = MaterialTheme.typography.labelSmall,
                                color = GrayText
                            )
                        } else if (trajectory.preTriggerPoints.size <= 2) {
                            val n = trajectory.preTriggerPoints.size
                            Text(
                                text = "Short pre-trigger history ($n ${if (n == 1) "scan" else "scans"} captured before rule match, e.g. newly active symbol).",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = GrayText
                            )
                        }
                    }

                    EventTrajectoryTable(
                        points = trajectory.allPoints,
                        triggerIndex = trajectory.triggerIndex
                    )
                }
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
    is RecordEventAction -> {
        val label = if (action.preTriggerScans != null || action.postTriggerScans != null) {
            val prePart = "pre=${action.preTriggerScans ?: RuleEventRecorder.DEFAULT_PRE_TRIGGER_SCANS}b"
            val postPart = action.postTriggerScans?.let { " post=${it}b" } ?: ""
            "RECORD $prePart$postPart"
        } else {
            "RECORD ${action.includeHistoryScans}b"
        }
        label to CyanAbsorption
    }
    is TagEventAction -> {
        val postSuffix = action.postTriggerScans?.let { " • ${it}p" } ?: ""
        "TAG +${action.trackOutcomeMinutes}m$postSuffix" to GoldNeutral
    }
    is AlertAction -> "ALERT" to EmeraldBull
    is PaperBotAction -> "PAPER BOT ${action.side} ${action.maxLeverage}x" to AccentBlue
}

private fun formatEventTimestamp(timestampMs: Long): String {
    val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    return fmt.format(Date(timestampMs))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotsTabContent(
    openPositions: List<PaperBotPosition>,
    closedPositions: List<PaperBotPosition>,
    virtualEquityUsd: Double,
    accountEpoch: PaperBotAccountEpoch,
    onExportBotTradesCsv: () -> String,
    onExportBotLedgerJsonl: () -> String,
    onClosePosition: (String) -> Unit,
    onResetPaperAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    val openMarginAndUnrealized = remember(openPositions) {
        openPositions.sumOf { (it.marginUsd + it.unrealizedPnlUsd).coerceAtLeast(0.0) }
    }
    val totalEquityUsd = virtualEquityUsd + openMarginAndUnrealized
    val winCount = remember(closedPositions) {
        closedPositions.count { (it.netRealizedPnlUsd ?: it.realizedPnlUsd ?: 0.0) > 0.0 }
    }
    val winRatePct = if (closedPositions.isNotEmpty()) {
        (winCount.toDouble() / closedPositions.size.toDouble()) * 100.0
    } else {
        null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Account Summary & Export Strip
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        OutcomeStatItem(
                            label = "VIRTUAL EQUITY",
                            value = formatUsd(totalEquityUsd),
                            valueColor = when {
                                totalEquityUsd > accountEpoch.openingBalanceUsd -> GreenPositive
                                totalEquityUsd < accountEpoch.openingBalanceUsd -> CoralNegative
                                else -> LightText
                            }
                        )
                        OutcomeStatItem(
                            label = "FREE",
                            value = formatUsd(virtualEquityUsd),
                            valueColor = GrayText
                        )
                        OutcomeStatItem(
                            label = "OPEN",
                            value = "${openPositions.size}",
                            valueColor = if (openPositions.isNotEmpty()) EmeraldBull else LightText
                        )
                        OutcomeStatItem(
                            label = "CLOSED",
                            value = "${closedPositions.size}",
                            valueColor = AccentBlue
                        )
                        OutcomeStatItem(
                            label = "WIN RATE",
                            value = winRatePct?.let { "%.1f%%".format(Locale.US, it) } ?: "--",
                            valueColor = when {
                                winRatePct == null -> GrayText
                                winRatePct >= 50.0 -> GreenPositive
                                else -> CoralNegative
                            }
                        )
                    }

                    SheetSummaryPill(
                        text = "${accountEpoch.accountingMethodologyVersion} • ${accountEpoch.epochId.take(18)}",
                        accent = CyanAbsorption
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val csv = onExportBotTradesCsv()
                            clipboardManager.setText(AnnotatedString(csv))
                            val rows = (csv.lineSequence().count { it.isNotBlank() } - 1).coerceAtLeast(0)
                            Toast.makeText(
                                context,
                                "Copied $rows PaperBot trade rows as CSV",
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
                            contentDescription = "Copy Bot CSV",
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
                            val csv = onExportBotTradesCsv()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_SUBJECT, "PerpRadar PaperBot Trades CSV (${accountEpoch.epochId})")
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(sendIntent, "Share PaperBot Trades CSV")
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
                            contentDescription = "Share Bot CSV",
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Share CSV",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val ledger = onExportBotLedgerJsonl()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "PerpRadar PaperBot Accounting Ledger (${accountEpoch.epochId})")
                                putExtra(Intent.EXTRA_TEXT, ledger)
                            }
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(sendIntent, "Share PaperBot Accounting Ledger")
                                )
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ElevatedBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DebugPanelBg,
                            contentColor = LightText
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share Ledger",
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Share Ledger",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = onResetPaperAccount,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CoralNegative.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DebugPanelBg,
                            contentColor = CoralNegative
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            text = "Reset Account",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        val visibleClosedPositions = remember(closedPositions) { closedPositions.take(200) }
        if (openPositions.isEmpty() && closedPositions.isEmpty()) {
            EmptyTabNotice(
                message = "No paper bot positions yet. Enabled rules with PAPER BOT actions (max 5x isolated) will simulate trades here."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                if (openPositions.isNotEmpty()) {
                    item(key = "open_bots_header") {
                        Text(
                            text = "Open Positions (${openPositions.size})",
                            style = MaterialTheme.typography.titleMedium.merge(TabularStyle),
                            color = LightText,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(openPositions, key = { it.id }) { pos ->
                        OpenPaperBotCard(
                            position = pos,
                            onClose = { onClosePosition(pos.id) }
                        )
                    }
                }

                if (closedPositions.isNotEmpty()) {
                    item(key = "closed_bots_header") {
                        Text(
                            text = "Closed Trade History (${closedPositions.size})",
                            style = MaterialTheme.typography.titleMedium.merge(TabularStyle),
                            color = LightText,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = if (openPositions.isNotEmpty()) 4.dp else 0.dp)
                        )
                    }
                    items(visibleClosedPositions, key = { it.id }) { pos ->
                        ClosedPaperBotCard(position = pos)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpenPaperBotCard(
    position: PaperBotPosition,
    onClose: () -> Unit
) {
    val isLong = position.side == PaperBotEngine.SIDE_LONG
    val sideColor = if (isLong) GreenPositive else CoralNegative
    val pnlColor = if (position.unrealizedPnlUsd >= 0.0) GreenPositive else CoralNegative

    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, pnlColor.copy(alpha = 0.4f)),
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
                        text = position.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                    SheetSummaryPill(text = position.timeframe, accent = AccentBlue)
                    SheetSummaryPill(text = position.side, accent = sideColor)
                    SheetSummaryPill(text = "ISOLATED • ${position.leverage}x", accent = CyanAbsorption)
                    if (position.maxDcaEntries > 1) {
                        SheetSummaryPill(
                            text = "DCA ${position.entryCount}/${position.maxDcaEntries}",
                            accent = AccentBlue
                        )
                    }
                    if (position.contradictionScore > 0 || position.contradictionStreak > 0) {
                        SheetSummaryPill(
                            text = "INV ${position.contradictionScore} (${position.contradictionStreak}/${position.invalidationConfirmationScans})",
                            accent = AmberWarning
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                OutlinedButton(
                    onClick = onClose,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, GoldNeutral.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = DebugPanelBg,
                        contentColor = GoldNeutral
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Text(
                text = "${position.ruleName} • Opened ${formatEventTimestamp(position.openedAtMs)}",
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = GrayText
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Entry ${TelemetryFormat.price(position.entryPrice)} → ${TelemetryFormat.price(position.currentPrice)}",
                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                    color = LightText,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${TelemetryFormat.signedPct(position.unrealizedPnlPct, 2)} (${formatSignedUsd(position.unrealizedPnlUsd)})",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = pnlColor,
                    fontWeight = FontWeight.Bold
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BotMetricChip("Margin", formatUsd(position.marginUsd), LightText)
                BotMetricChip("Notional", formatUsd(position.notionalUsd), GrayText)
                BotMetricChip(
                    "SL",
                    "${TelemetryFormat.price(position.stopLossPrice)} (-${formatCompactConditionNumber(position.stopLossPct)}%)",
                    CoralNegative
                )
                BotMetricChip(
                    "TP",
                    "${TelemetryFormat.price(position.takeProfitPrice)} (+${formatCompactConditionNumber(position.takeProfitPct)}%)",
                    GreenPositive
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClosedPaperBotCard(position: PaperBotPosition) {
    val isLong = position.side == PaperBotEngine.SIDE_LONG
    val sideColor = if (isLong) GreenPositive else CoralNegative
    val realizedUsd = position.realizedPnlUsd ?: 0.0
    val realizedPct = position.realizedPnlPct ?: 0.0
    val pnlColor = if (realizedUsd >= 0.0) GreenPositive else CoralNegative
    val reasonColor = when (position.exitReason) {
        PaperBotEngine.REASON_TAKE_PROFIT -> GreenPositive
        PaperBotEngine.REASON_STOP_LOSS -> CoralNegative
        PaperBotEngine.REASON_SIGNAL_INVALIDATED -> AmberWarning
        PaperBotEngine.REASON_RULE_EXIT -> AccentBlue
        else -> GoldNeutral
    }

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
                    Text(
                        text = position.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = LightText,
                        fontWeight = FontWeight.Bold
                    )
                    SheetSummaryPill(text = position.timeframe, accent = AccentBlue)
                    SheetSummaryPill(text = position.side, accent = sideColor)
                    SheetSummaryPill(text = "ISOLATED • ${position.leverage}x", accent = GrayText)
                    if (position.entryCount > 1) {
                        SheetSummaryPill(
                            text = "DCA ${position.entryCount}x",
                            accent = AccentBlue
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                SheetSummaryPill(
                    text = position.exitReason ?: PaperBotEngine.REASON_MANUAL_CLOSE,
                    accent = reasonColor
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                val exitPrice = position.exitPrice ?: position.currentPrice
                Text(
                    text = "Entry ${TelemetryFormat.price(position.entryPrice)} → Exit ${TelemetryFormat.price(exitPrice)}",
                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                    color = LightText
                )
                Text(
                    text = "Gross ${TelemetryFormat.signedPct(realizedPct, 2)} (${formatSignedUsd(realizedUsd)})",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularStyle),
                    color = pnlColor,
                    fontWeight = FontWeight.Bold
                )
            }

            val netUsd = position.netRealizedPnlUsd
            val netPct = position.netRealizedPnlPct
            if (netUsd != null && netPct != null) {
                val netColor = if (netUsd >= 0.0) GreenPositive else CoralNegative
                val fundingSignText = when {
                    position.fundingPaidUsd > 0.0 -> "-${formatUsd(position.fundingPaidUsd)}"
                    position.fundingPaidUsd < 0.0 -> "+${formatUsd(abs(position.fundingPaidUsd))}"
                    else -> "$0.00"
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    BotMetricChip(
                        label = "Net",
                        value = "${TelemetryFormat.signedPct(netPct, 2)} (${formatSignedUsd(netUsd)})",
                        valueColor = netColor
                    )
                    BotMetricChip(
                        label = "Fees",
                        value = formatUsd(position.feesPaidUsd),
                        valueColor = GrayText
                    )
                    BotMetricChip(
                        label = "Fund",
                        value = fundingSignText,
                        valueColor = if (position.fundingPaidUsd < 0.0) GreenPositive else GrayText
                    )
                }
            }

            val closedTs = position.closedAtMs ?: position.openedAtMs
            Text(
                text = "${position.ruleName} • Closed ${formatEventTimestamp(closedTs)} • Margin ${formatUsd(position.marginUsd)}",
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = GrayText
            )
        }
    }
}

@Composable
private fun BotMetricChip(
    label: String,
    value: String,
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
                text = value,
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = valueColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun formatUsd(value: Double): String =
    "$%,.2f".format(Locale.US, value)

private fun formatSignedUsd(value: Double): String {
    val sign = when {
        value > 0.0 -> "+"
        value < 0.0 -> "-"
        else -> ""
    }
    return "$sign$%,.2f".format(Locale.US, abs(value))
}
