package com.siam.perpradarscanner.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import com.siam.perpradarscanner.data.ml.MlHarvestArchiveInfo
import com.siam.perpradarscanner.data.ml.MlHarvestStatusSnapshot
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
import com.siam.perpradarscanner.data.rule.PaperBotSkipEntry
import com.siam.perpradarscanner.data.rule.PreTriggerBackfillResult
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
import com.siam.perpradarscanner.data.rule.RecordedScanPoint
import com.siam.perpradarscanner.data.rule.RuleAction
import com.siam.perpradarscanner.data.rule.RuleCompileResult
import com.siam.perpradarscanner.data.rule.RuleCompilerStatus
import com.siam.perpradarscanner.data.rule.RuleCondition
import com.siam.perpradarscanner.data.rule.RuleEvaluationTrace
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.RuleSkipStats
import com.siam.perpradarscanner.data.rule.RuleStore
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.runtime.BackgroundHarvestStatus
import com.siam.perpradarscanner.data.runtime.RuntimeLifecycleCoordinator
import com.siam.perpradarscanner.data.runtime.RuntimeLifecycleState
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import com.siam.perpradarscanner.data.rule.TrajectoryStepPhase
import com.siam.perpradarscanner.data.rule.TrajectoryTimelineFormatter
import com.siam.perpradarscanner.data.rule.TrajectoryTimelineRow
import com.siam.perpradarscanner.data.rule.TrajectoryViewMode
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
import com.siam.perpradarscanner.ui.theme.OrangeTrap
import com.siam.perpradarscanner.ui.theme.SkyExit
import com.siam.perpradarscanner.ui.theme.TabularStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

private enum class RuleHarvesterTab(val label: String) {
    RULES("Rules"),
    EVENTS("Events"),
    OUTCOMES("Outcomes"),
    BOTS("Bots"),
    ML_HARVEST("ML Harvest")
}

private enum class OutcomeStatusFilter(val label: String) {
    ALL("All"),
    RESOLVED("Resolved"),
    PENDING("Pending")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleHarvesterSheet(
    rules: List<TelemetryRule>,
    activeScanTimeframe: String = "5m",
    activeScanTimeframes: List<String> = listOf(activeScanTimeframe),
    ruleSkipStats: Map<String, RuleSkipStats> = emptyMap(),
    recordedEvents: List<RecordedRuleEvent>,
    trackedOutcomes: List<TrackedOutcomeEvent>,
    openPositions: List<PaperBotPosition>,
    closedPositions: List<PaperBotPosition>,
    virtualEquityUsd: Double,
    accountEpoch: PaperBotAccountEpoch,
    botMaxConcurrentPositions: Int = PaperBotEngine.DEFAULT_MAX_CONCURRENT_POSITIONS,
    botMaxOpenPositionsPerRule: Int = PaperBotEngine.DEFAULT_MAX_POSITIONS_PER_RULE,
    botDisableDca: Boolean = PaperBotEngine.DEFAULT_DISABLE_DCA,
    botLastSkipReason: String? = null,
    botSkipLog: List<PaperBotSkipEntry> = emptyList(),
    evaluationTraces: List<RuleEvaluationTrace> = emptyList(),
    mlHarvestStatus: MlHarvestStatusSnapshot = MlHarvestStatusSnapshot(),
    lifecycleState: RuntimeLifecycleState = RuntimeLifecycleState(),
    compilerStatus: RuleCompilerStatus,
    compiledDraftRule: RuleCompileResult.Success?,
    compilerError: String?,
    onToggleRule: (String) -> Unit,
    onUpdateRuleTimeframe: (String, String?) -> Unit = { _, _ -> },
    onSaveEditedRuleJson: (String, String) -> String? = { _, _ -> null },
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
    onBackfillPreTriggerCsv: (InputStream) -> PreTriggerBackfillResult = {
        PreTriggerBackfillResult(updatedOutcomes = 0, restoredScanPoints = 0, parsedRows = 0)
    },
    onClearResolvedOutcomes: () -> Unit = {},
    onExportBotTradesCsv: () -> String,
    onExportBotLedgerJsonl: () -> String,
    onClosePosition: (String) -> Unit,
    onResetPaperAccount: () -> Unit,
    onUpdateBotMaxConcurrentPositions: (Int) -> Unit = {},
    onUpdateBotMaxOpenPositionsPerRule: (Int) -> Unit = {},
    onSetBotDisableDca: (Boolean) -> Unit = {},
    onClearBotSkipLog: () -> Unit = {},
    onSetMlHarvestEnabled: (Boolean) -> Unit = {},
    onSetMlHarvest5m: (Boolean) -> Unit = {},
    onSetMlHarvest30m: (Boolean) -> Unit = {},
    onSetMlHarvestEnsureBtcContext: (Boolean) -> Unit = {},
    onSealMlHarvestPartialSnapshot: ((Result<MlHarvestArchiveInfo>) -> Unit) -> Unit = {},
    onExportMlHarvestArchiveToStream: (File, OutputStream) -> Result<Int> = { file, stream ->
        runCatching {
            var total = 0
            file.inputStream().use { input ->
                val buf = ByteArray(16_384)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    stream.write(buf, 0, read)
                    total += read
                }
            }
            stream.flush()
            total
        }
    },
    onDeleteMlHarvestArchive: (File) -> Unit = {},
    onResumeBgHarvest: () -> Unit = {},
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
                        val mlTodayTotal = mlHarvestStatus.state.totalRowsTodayByTf.values.sum()
                        SheetSummaryPill(
                            text = if (mlHarvestStatus.config.enabled) "ML $mlTodayTotal" else "ML OFF",
                            accent = if (mlHarvestStatus.config.enabled) GreenPositive else GrayText
                        )
                        val bgTfs = activeScanTimeframes.filterNot {
                            it.equals(activeScanTimeframe, ignoreCase = true)
                        }
                        if (bgTfs.isNotEmpty()) {
                            SheetSummaryPill(
                                text = "BG ${bgTfs.joinToString(",")}",
                                accent = CyanAbsorption
                            )
                        }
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

            val outcomeCountsByRuleId = remember(trackedOutcomes) {
                trackedOutcomes.groupingBy { it.ruleId }.eachCount()
            }

            when (selectedTab) {
                RuleHarvesterTab.RULES -> RulesTabContent(
                    rules = rules,
                    activeScanTimeframe = activeScanTimeframe,
                    activeScanTimeframes = activeScanTimeframes,
                    ruleSkipStats = ruleSkipStats,
                    outcomeCountsByRuleId = outcomeCountsByRuleId,
                    compilerStatus = compilerStatus,
                    compiledDraftRule = compiledDraftRule,
                    compilerError = compilerError,
                    onToggleRule = onToggleRule,
                    onUpdateRuleTimeframe = onUpdateRuleTimeframe,
                    onSaveEditedRuleJson = onSaveEditedRuleJson,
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
                    onBackfillPreTriggerCsv = onBackfillPreTriggerCsv,
                    onClearResolvedOutcomes = onClearResolvedOutcomes,
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.BOTS -> BotsTabContent(
                    openPositions = openPositions,
                    closedPositions = closedPositions,
                    rules = rules,
                    virtualEquityUsd = virtualEquityUsd,
                    accountEpoch = accountEpoch,
                    maxConcurrentPositions = botMaxConcurrentPositions,
                    maxOpenPositionsPerRule = botMaxOpenPositionsPerRule,
                    disableDca = botDisableDca,
                    lastSkipReason = botLastSkipReason,
                    skipLog = botSkipLog,
                    evaluationTraces = evaluationTraces,
                    onExportBotTradesCsv = onExportBotTradesCsv,
                    onExportBotLedgerJsonl = onExportBotLedgerJsonl,
                    onClosePosition = onClosePosition,
                    onResetPaperAccount = onResetPaperAccount,
                    onUpdateMaxConcurrentPositions = onUpdateBotMaxConcurrentPositions,
                    onUpdateMaxOpenPositionsPerRule = onUpdateBotMaxOpenPositionsPerRule,
                    onSetDisableDca = onSetBotDisableDca,
                    onClearSkipLog = onClearBotSkipLog,
                    modifier = Modifier.weight(1f, fill = false)
                )

                RuleHarvesterTab.ML_HARVEST -> MlHarvestTabContent(
                    status = mlHarvestStatus,
                    lifecycleState = lifecycleState,
                    onSetEnabled = onSetMlHarvestEnabled,
                    onSetHarvest5m = onSetMlHarvest5m,
                    onSetHarvest30m = onSetMlHarvest30m,
                    onSetEnsureBtcContext = onSetMlHarvestEnsureBtcContext,
                    onSealPartialSnapshot = onSealMlHarvestPartialSnapshot,
                    onExportArchiveToStream = onExportMlHarvestArchiveToStream,
                    onDeleteArchive = onDeleteMlHarvestArchive,
                    onResumeBgHarvest = onResumeBgHarvest,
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
    activeScanTimeframe: String,
    activeScanTimeframes: List<String>,
    ruleSkipStats: Map<String, RuleSkipStats>,
    outcomeCountsByRuleId: Map<String, Int>,
    compilerStatus: RuleCompilerStatus,
    compiledDraftRule: RuleCompileResult.Success?,
    compilerError: String?,
    onToggleRule: (String) -> Unit,
    onUpdateRuleTimeframe: (String, String?) -> Unit,
    onSaveEditedRuleJson: (String, String) -> String?,
    onDeleteRule: (String) -> Unit,
    onResetDefaults: () -> Unit,
    onCompilePrompt: (String) -> Unit,
    onConfirmCompiledRule: () -> Unit,
    onDiscardCompiledRule: () -> Unit,
    onImportRuleJson: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var promptText by rememberSaveable { mutableStateOf("") }
    var editingRule by remember { mutableStateOf<TelemetryRule?>(null) }
    var editedJsonText by remember { mutableStateOf("") }
    var editJsonError by remember { mutableStateOf<String?>(null) }
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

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
                    activeScanTimeframe = activeScanTimeframe,
                    activeScanTimeframes = activeScanTimeframes,
                    outcomeCount = outcomeCountsByRuleId[rule.id] ?: 0,
                    skipStats = ruleSkipStats[rule.id],
                    onToggle = { onToggleRule(rule.id) },
                    onUpdateTimeframeFilter = { newTf -> onUpdateRuleTimeframe(rule.id, newTf) },
                    onEditJson = {
                        editingRule = rule
                        editedJsonText = RuleJson.encodeRulePretty(rule)
                        editJsonError = null
                    },
                    onCopyJson = {
                        val prettyJson = RuleJson.encodeRulePretty(rule)
                        clipboardManager.setText(AnnotatedString(prettyJson))
                        Toast.makeText(context, "Copied JSON for ${rule.name}", Toast.LENGTH_SHORT).show()
                    },
                    onDelete = { onDeleteRule(rule.id) }
                )
            }
        }
    }

    val targetRule = editingRule
    if (targetRule != null) {
        EditRuleJsonDialog(
            rule = targetRule,
            jsonText = editedJsonText,
            errorText = editJsonError,
            onJsonTextChange = {
                editedJsonText = it
                editJsonError = null
            },
            onCopyJson = {
                clipboardManager.setText(AnnotatedString(editedJsonText))
                Toast.makeText(context, "Copied edited JSON", Toast.LENGTH_SHORT).show()
            },
            onDismiss = {
                editingRule = null
                editJsonError = null
            },
            onSave = {
                val err = onSaveEditedRuleJson(targetRule.id, editedJsonText)
                if (err == null) {
                    editingRule = null
                    editJsonError = null
                    Toast.makeText(context, "Updated ${targetRule.name}", Toast.LENGTH_SHORT).show()
                } else {
                    editJsonError = err
                }
            }
        )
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
    activeScanTimeframe: String,
    activeScanTimeframes: List<String>,
    outcomeCount: Int,
    skipStats: RuleSkipStats?,
    onToggle: () -> Unit,
    onUpdateTimeframeFilter: (String?) -> Unit,
    onEditJson: () -> Unit,
    onCopyJson: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = if (rule.enabled) EmeraldBull.copy(alpha = 0.45f) else ElevatedBorder
    val isCustomRule = !RuleStore.isBuiltInRuleId(rule.id)
    val expectedTf = rule.timeframeFilter?.trim()?.takeIf { it.isNotEmpty() }
    val isPrimaryTfMatch = expectedTf == null || expectedTf.equals(activeScanTimeframe, ignoreCase = true)
    val isScheduledInBackground = rule.enabled &&
        expectedTf != null &&
        !isPrimaryTfMatch &&
        activeScanTimeframes.any { it.equals(expectedTf, ignoreCase = true) }
    val hasTimeframeMismatch = rule.enabled &&
        expectedTf != null &&
        !isPrimaryTfMatch &&
        !isScheduledInBackground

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
                        val tfText = expectedTf ?: "ALL TF"
                        SheetSummaryPill(
                            text = tfText,
                            accent = if (expectedTf != null) AccentBlue else GrayText
                        )
                        SheetSummaryPill(
                            text = "COOLDOWN ${rule.cooldownScans} SCANS",
                            accent = GrayText
                        )
                        if (isScheduledInBackground) {
                            SheetSummaryPill(
                                text = "BG $expectedTf scheduled",
                                accent = CyanAbsorption
                            )
                        } else if (hasTimeframeMismatch) {
                            SheetSummaryPill(
                                text = "Expects $expectedTf · scanning $activeScanTimeframe",
                                accent = AmberWarning
                            )
                        }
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

            // Inline timeframe selector + JSON actions
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TF:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedText,
                    fontWeight = FontWeight.SemiBold
                )
                val tfChoices = buildList<Pair<String, String?>> {
                    add("1m" to "1m")
                    add("5m" to "5m")
                    add("ANY" to null)
                    if (expectedTf != null &&
                        !expectedTf.equals("1m", ignoreCase = true) &&
                        !expectedTf.equals("5m", ignoreCase = true)
                    ) {
                        add(expectedTf to expectedTf)
                    }
                }
                tfChoices.forEach { (label, value) ->
                    val isSelected = if (value == null) {
                        expectedTf == null
                    } else {
                        expectedTf?.equals(value, ignoreCase = true) == true
                    }
                    val pillAccent = when {
                        isSelected && hasTimeframeMismatch && value != null -> AmberWarning
                        isSelected -> AccentBlue
                        else -> GrayText
                    }
                    Surface(
                        color = if (isSelected) pillAccent.copy(alpha = 0.18f) else DebugPanelBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) pillAccent else ElevatedBorder
                        ),
                        modifier = Modifier.clickable { onUpdateTimeframeFilter(value) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                            color = if (isSelected) pillAccent else GrayText,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Surface(
                    color = DebugPanelBg,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.5f)),
                    modifier = Modifier.clickable(onClick = onCopyJson)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy JSON",
                            tint = CyanAbsorption,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Copy JSON",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanAbsorption,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    color = DebugPanelBg,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.6f)),
                    modifier = Modifier.clickable(onClick = onEditJson)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit JSON",
                            tint = AccentBlue,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Edit JSON",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentBlue,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (outcomeCount == 0) {
                val tfSkips = skipStats?.skippedByTimeframe ?: 0L
                val condSkips = skipStats?.skippedByCondition ?: 0L
                val skipColor = when {
                    !rule.enabled -> MutedText
                    tfSkips > 0L -> AmberWarning
                    condSkips > 0L -> GrayText
                    else -> MutedText
                }
                Text(
                    text = "NO_DATA · Skips: $tfSkips tf · $condSkips cond",
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = skipColor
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

@Composable
private fun EditRuleJsonDialog(
    rule: TelemetryRule,
    jsonText: String,
    errorText: String?,
    onJsonTextChange: (String) -> Unit,
    onCopyJson: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardBackground,
        titleContentColor = LightText,
        textContentColor = LightText,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Edit Rule JSON",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${rule.name} • ID preserved: ${rule.id}",
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = GrayText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = onJsonTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 8,
                    maxLines = 15,
                    textStyle = MaterialTheme.typography.labelSmall
                        .copy(fontFamily = FontFamily.Monospace)
                        .merge(TabularStyle),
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
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralNegative
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave) {
                Text(
                    text = "Save",
                    color = GreenPositive,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onCopyJson) {
                    Text("Copy", color = CyanAbsorption)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = GrayText)
                }
            }
        }
    )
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

    var visibleLimit by remember { mutableStateOf(200) }
    val visibleEvents = remember(events, visibleLimit) { events.take(visibleLimit) }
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
        if (events.size > visibleEvents.size) {
            item(key = "events_load_more") {
                OutlinedButton(
                    onClick = { visibleLimit += 200 },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CardBackground,
                        contentColor = AccentBlue
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Show 200 more (${visibleEvents.size} / ${events.size})",
                        style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun EventTrajectoryTable(
    points: List<RecordedScanPoint>,
    triggerIndex: Int = points.lastIndex,
    viewMode: TrajectoryViewMode = TrajectoryViewMode.TIMELINE
) {
    if (points.isEmpty()) {
        Text(
            text = "No scan points captured.",
            style = MaterialTheme.typography.bodySmall,
            color = GrayText
        )
        return
    }

    when (viewMode) {
        TrajectoryViewMode.TIMELINE -> EventTrajectoryTimelineTable(points, triggerIndex)
        TrajectoryViewMode.RAW_SCORES -> EventTrajectoryRawScoresTable(points, triggerIndex)
    }
}

private val TimelineColStepMin = 44.dp
private val TimelineColDeltaStepMin = 54.dp
private val TimelineColPriceMin = 72.dp
private val TimelineColScoresMin = 112.dp
private val TimelineColOiDeltaMin = 62.dp
private val TimelineColFlowDeltaMin = 108.dp
private val TimelineColStageMin = 134.dp
private val TimelineColOiFlowMin = 124.dp
private val TimelineColConsensusTierMin = 128.dp
private val TimelineColExitFlagMin = 116.dp
private val TimelineMinContentWidth = TimelineColStepMin + TimelineColDeltaStepMin +
    TimelineColPriceMin + TimelineColScoresMin + TimelineColOiDeltaMin + TimelineColFlowDeltaMin +
    TimelineColStageMin + TimelineColOiFlowMin + TimelineColConsensusTierMin + TimelineColExitFlagMin + 3.dp
private val TimelineHorizontalPad = 8.dp
private val TimelineMinTotalWidth = TimelineMinContentWidth + (TimelineHorizontalPad * 2)

@Composable
private fun EventTrajectoryTimelineTable(
    points: List<RecordedScanPoint>,
    triggerIndex: Int
) {
    val scrollState = rememberScrollState()
    val timelineRows = remember(points, triggerIndex) {
        TrajectoryTimelineFormatter.buildRows(points, triggerIndex)
    }

    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useFullWidth = maxWidth >= TimelineMinTotalWidth
            val scrollModifier = if (useFullWidth) {
                Modifier.fillMaxWidth()
            } else {
                Modifier
                    .horizontalScroll(scrollState)
                    .width(TimelineMinTotalWidth)
            }

            Column(
                modifier = scrollModifier.padding(
                    horizontal = TimelineHorizontalPad,
                    vertical = 8.dp
                ),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Header row aligned identically with data rows (3.dp spacer matches left accent bar)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(3.dp))
                    TimelineHeaderCell("STEP", TimelineColStepMin, 44f, useFullWidth, TextAlign.Start)
                    TimelineHeaderCell("ΔSTEP", TimelineColDeltaStepMin, 54f, useFullWidth, TextAlign.End)
                    TimelineHeaderCell("PRICE", TimelineColPriceMin, 72f, useFullWidth, TextAlign.End)
                    TimelineHeaderCell("S/T/I/C/TR", TimelineColScoresMin, 112f, useFullWidth, TextAlign.Center)
                    TimelineHeaderCell("OIΔ%", TimelineColOiDeltaMin, 62f, useFullWidth, TextAlign.End)
                    TimelineHeaderCell("FLOWΔ%", TimelineColFlowDeltaMin, 108f, useFullWidth, TextAlign.End, startPad = 4.dp, endPad = 8.dp)
                    TimelineHeaderCell("STAGE", TimelineColStageMin, 134f, useFullWidth, TextAlign.Start, startPad = 6.dp, endPad = 5.dp)
                    TimelineHeaderCell("OI / FLOW", TimelineColOiFlowMin, 124f, useFullWidth, TextAlign.Start, startPad = 5.dp, endPad = 5.dp)
                    TimelineHeaderCell("CONSENSUS / TIER", TimelineColConsensusTierMin, 128f, useFullWidth, TextAlign.Start, startPad = 5.dp, endPad = 8.dp)
                    TimelineHeaderCell("EXIT FLAG", TimelineColExitFlagMin, 116f, useFullWidth, TextAlign.Start, startPad = 5.dp, endPad = 4.dp)
                }

                HorizontalDivider(
                    color = ElevatedBorder,
                    modifier = Modifier.padding(vertical = 2.dp)
                )

                timelineRows.forEach { row ->
                    key(row.stableKey) {
                        if (row.phase == TrajectoryStepPhase.TRIGGER && row.stepIndex > 0) {
                            HorizontalDivider(
                                color = CyanAbsorption.copy(alpha = 0.25f),
                                modifier = Modifier.padding(vertical = 1.dp)
                            )
                        } else if (row.relativeOffset == 1) {
                            HorizontalDivider(
                                color = AccentBlue.copy(alpha = 0.25f),
                                modifier = Modifier.padding(vertical = 1.dp)
                            )
                        }
                        TrajectoryTimelineDataRow(
                            row = row,
                            useFullWidth = useFullWidth
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrajectoryTimelineDataRow(
    row: TrajectoryTimelineRow,
    useFullWidth: Boolean
) {
    val isTrigger = row.phase == TrajectoryStepPhase.TRIGGER
    val isPost = row.phase == TrajectoryStepPhase.POST_TRIGGER
    val rowBg = when {
        isTrigger -> CyanAbsorption.copy(alpha = 0.13f)
        isPost -> AccentBlue.copy(alpha = 0.06f)
        row.stepIndex % 2 == 1 -> CardBackground.copy(alpha = 0.35f)
        else -> Color.Transparent
    }
    val rowShape = RoundedCornerShape(6.dp)
    val rowBorder = if (isTrigger) {
        BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.45f))
    } else {
        null
    }
    val barColor = when {
        isTrigger -> CyanAbsorption
        isPost -> AccentBlue.copy(alpha = 0.35f)
        else -> Color.Transparent
    }

    val stageColor = remember(row.confirmedStage, row.bearSubStage) {
        if (row.stageText == "--") {
            MutedText
        } else {
            val bearSub = BearSubStage.entries.firstOrNull { it.name == row.bearSubStage } ?: BearSubStage.NONE
            TelemetryFormat.stageColor(row.confirmedStage, bearSub)
        }
    }
    val scoresText = remember(row.struct, row.tact, row.inv, row.crowd, row.trade) {
        buildAnnotatedString {
            fun appendScore(value: Int, color: Color) {
                withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) {
                    append(value.toString())
                }
            }
            fun appendSlash() {
                withStyle(SpanStyle(color = MutedText)) {
                    append('/')
                }
            }
            appendScore(
                row.struct,
                when {
                    row.struct >= 70 -> GreenPositive
                    row.struct <= 30 -> CoralNegative
                    else -> LightText
                }
            )
            appendSlash()
            appendScore(
                row.tact,
                when {
                    row.tact >= 70 -> GreenPositive
                    row.tact <= 30 -> CoralNegative
                    else -> LightText
                }
            )
            appendSlash()
            appendScore(
                row.inv,
                when {
                    row.inv >= 75 -> EmeraldBull
                    row.inv <= 25 -> OrangeTrap
                    else -> LightText
                }
            )
            appendSlash()
            appendScore(
                row.crowd,
                when {
                    row.crowd >= 75 -> CoralNegative
                    row.crowd >= 60 -> OrangeTrap
                    row.crowd <= 25 -> EmeraldBull
                    else -> LightText
                }
            )
            appendSlash()
            appendScore(
                row.trade,
                when {
                    row.trade >= 70 -> GreenPositive
                    row.trade <= 25 -> CoralNegative
                    else -> LightText
                }
            )
        }
    }

    val rowModifier = Modifier
        .fillMaxWidth()
        .clip(rowShape)
        .background(rowBg, rowShape)
        .then(if (rowBorder != null) Modifier.border(rowBorder, rowShape) else Modifier)
        .drawBehind {
            if (barColor.alpha > 0f) {
                drawRect(color = barColor, size = Size(3.dp.toPx(), size.height))
            }
        }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(modifier = Modifier.width(3.dp))

        // STEP
        Text(
            text = row.stepLabel,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp
            ),
            color = when {
                isTrigger -> CyanAbsorption
                isPost -> AccentBlue
                else -> GrayText
            },
            fontWeight = if (isTrigger) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Start,
            maxLines = 1,
            modifier = timelineColModifier(TimelineColStepMin, 44f, useFullWidth)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        )

        // ΔSTEP
        Text(
            text = row.deltaStepText,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(fontSize = 10.sp),
            color = if (row.deltaStepText == "--") MutedText else GrayText,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = timelineColModifier(TimelineColDeltaStepMin, 54f, useFullWidth)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        )

        // PRICE
        Text(
            text = row.priceText,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(fontSize = 10.5.sp),
            color = if (row.priceText == "--") MutedText else LightText,
            fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = timelineColModifier(TimelineColPriceMin, 72f, useFullWidth)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        )

        // S/T/I/C/TR
        Text(
            text = scoresText,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(fontSize = 9.5.sp),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = timelineColModifier(TimelineColScoresMin, 112f, useFullWidth)
                .padding(horizontal = 3.dp, vertical = 6.dp)
        )

        // OIΔ%
        val oiColor = when {
            row.oiDeltaPct == null -> MutedText
            row.oiDeltaPct > 0.0 -> GreenPositive
            row.oiDeltaPct < 0.0 -> CoralNegative
            else -> GrayText
        }
        Text(
            text = row.oiDeltaText,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(fontSize = 10.sp),
            color = oiColor,
            fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = timelineColModifier(TimelineColOiDeltaMin, 62f, useFullWidth)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        )

        // FLOWΔ% + stacked B/S sub-line
        val flowColor = when {
            row.flowDeltaPct == null -> MutedText
            row.flowDeltaPct > 0.0 -> GreenPositive
            row.flowDeltaPct < 0.0 -> CoralNegative
            else -> GrayText
        }
        Column(
            modifier = timelineColModifier(TimelineColFlowDeltaMin, 108f, useFullWidth)
                .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = row.flowDeltaText,
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(fontSize = 10.sp),
                color = flowColor,
                fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = row.flowShareText,
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp
                ),
                color = if (row.flowShareText == "--") MutedText else GrayText,
                maxLines = 1
            )
        }

        // STAGE
        Text(
            text = row.stageText,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                lineHeight = 12.sp
            ),
            color = stageColor,
            fontWeight = if (isTrigger) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Start,
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            modifier = timelineColModifier(TimelineColStageMin, 134f, useFullWidth)
                .padding(start = 6.dp, end = 5.dp, top = 4.dp, bottom = 4.dp)
        )

        // OI / FLOW
        Column(
            modifier = timelineColModifier(TimelineColOiFlowMin, 124f, useFullWidth)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = if (row.oiRegimeText == "--" && row.flowRegimeText == "--") {
                    "--"
                } else {
                    "${row.oiRegimeText} /"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp
                ),
                color = if (row.oiRegimeText == "--") MutedText else LightText,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = row.flowRegimeText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp
                ),
                color = if (row.flowRegimeText == "--") MutedText else GrayText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // CONSENSUS / TIER
        Column(
            modifier = timelineColModifier(TimelineColConsensusTierMin, 128f, useFullWidth)
                .padding(start = 5.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = row.consensusText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp
                ),
                color = if (row.consensusText == "--") MutedText else LightText,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = row.tierText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp
                ),
                color = if (row.tierText == "--") MutedText else TelemetryFormat.tradeabilityColor(row.tierText),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // EXIT FLAG (never mid-word wrapped)
        val exitColor = when {
            row.exitFlagText == "--" -> MutedText
            row.isExitClassification -> when {
                row.exitFlagText.contains("CAPITUL", ignoreCase = true) ||
                    row.exitFlagText.contains("LIQUIDATION", ignoreCase = true) -> CoralNegative
                row.exitFlagText.contains("SQUEEZE", ignoreCase = true) -> OrangeTrap
                else -> AmberWarning
            }
            row.exitFlagText.contains("TRAP", ignoreCase = true) -> OrangeTrap
            row.exitFlagText.contains("COVER", ignoreCase = true) -> EmeraldBull
            else -> SkyExit
        }
        Text(
            text = row.exitFlagText,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                lineHeight = 11.sp
            ),
            color = exitColor,
            fontWeight = if (row.isExitClassification) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Start,
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            modifier = timelineColModifier(TimelineColExitFlagMin, 116f, useFullWidth)
                .padding(horizontal = 5.dp, vertical = 4.dp)
        )
    }
}

private fun RowScope.timelineColModifier(
    minWidth: Dp,
    weight: Float,
    useFullWidth: Boolean
): Modifier = if (useFullWidth) Modifier.weight(weight) else Modifier.width(minWidth)

@Composable
private fun RowScope.TimelineHeaderCell(
    text: String,
    minWidth: Dp,
    weight: Float,
    useFullWidth: Boolean,
    align: TextAlign,
    startPad: Dp = 4.dp,
    endPad: Dp = 4.dp
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(fontSize = 9.sp),
        color = GrayText,
        fontWeight = FontWeight.Bold,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = timelineColModifier(minWidth, weight, useFullWidth)
            .padding(start = startPad, end = endPad, top = 2.dp, bottom = 2.dp)
    )
}

private val RawScoresMinTotalWidth = (52 + 68 + 86 + 126 + 52 + 48 + 46 + 54 + 52 + 66 + 60 + 86 + 60 + 68 + 3 + 16).dp

@Composable
private fun EventTrajectoryRawScoresTable(
    points: List<RecordedScanPoint>,
    triggerIndex: Int = points.lastIndex
) {
    val scrollState = rememberScrollState()
    val resolvedTriggerIdx = triggerIndex.coerceIn(0, points.lastIndex)

    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElevatedBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val tableWidth = if (maxWidth > RawScoresMinTotalWidth) maxWidth else RawScoresMinTotalWidth
            Column(
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .width(tableWidth)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(3.dp))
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
                    TrajectoryCell("Net Δ%", 60.dp, GrayText, FontWeight.Bold, TextAlign.End)
                    TrajectoryCell("B/S %", 86.dp, GrayText, FontWeight.Bold, TextAlign.End)
                    TrajectoryCell("ClsΔ%", 60.dp, GrayText, FontWeight.Bold, TextAlign.End)
                    TrajectoryCell("24h Δ%", 68.dp, GrayText, FontWeight.Bold, TextAlign.End)
                }

                HorizontalDivider(
                    color = ElevatedBorder,
                    modifier = Modifier.padding(vertical = 2.dp)
                )

                points.forEachIndexed { idx, pt ->
                    key("${idx}_${pt.timestampMs}") {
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
                        val rowShape = RoundedCornerShape(6.dp)
                        val rowBgModifier = when {
                            isTrigger -> Modifier
                                .background(CyanAbsorption.copy(alpha = 0.12f), rowShape)
                                .border(0.5.dp, CyanAbsorption.copy(alpha = 0.4f), rowShape)
                            isPost -> Modifier
                                .background(AccentBlue.copy(alpha = 0.06f), rowShape)
                            idx % 2 == 1 -> Modifier
                                .background(CardBackground.copy(alpha = 0.35f), rowShape)
                            else -> Modifier
                        }
                        val barColor = when {
                            isTrigger -> CyanAbsorption
                            isPost -> AccentBlue.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }
                        val (compactStage, stageColor) = formatCompactStage(pt.confirmedStage, pt.bearSubStage)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .then(rowBgModifier)
                                .drawBehind {
                                    if (barColor.alpha > 0f) {
                                        drawRect(color = barColor, size = Size(3.dp.toPx(), size.height))
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(modifier = Modifier.width(3.dp))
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
                            val netDeltaPct = if (pt.deltaPct.isFinite()) pt.deltaPct.coerceIn(-100.0, 100.0) else 0.0
                            val buyShare = pt.buySharePct?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
                                ?: TelemetryDerivedMetrics.buySharePct(netDeltaPct)
                            val sellShare = pt.sellSharePct?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
                                ?: TelemetryDerivedMetrics.sellSharePct(netDeltaPct)
                            val closedDelta = pt.closedDeltaPct?.takeIf { it.isFinite() }?.coerceIn(-100.0, 100.0)
                            TrajectoryCell(
                                text = TelemetryFormat.signedPct(netDeltaPct, 1),
                                width = 60.dp,
                                color = when {
                                    netDeltaPct > 0.0 -> GreenPositive
                                    netDeltaPct < 0.0 -> CoralNegative
                                    else -> GrayText
                                },
                                fontWeight = FontWeight.Normal,
                                align = TextAlign.End
                            )
                            TrajectoryCell(
                                text = "${"%.1f".format(Locale.US, buyShare)} / ${"%.1f".format(Locale.US, sellShare)}",
                                width = 86.dp,
                                color = LightText,
                                fontWeight = FontWeight.Normal,
                                align = TextAlign.End
                            )
                            TrajectoryCell(
                                text = closedDelta?.let { TelemetryFormat.signedPct(it, 1) } ?: "--",
                                width = 60.dp,
                                color = when {
                                    closedDelta == null -> MutedText
                                    closedDelta > 0.0 -> GreenPositive
                                    closedDelta < 0.0 -> CoralNegative
                                    else -> GrayText
                                },
                                fontWeight = if (closedDelta != null) FontWeight.SemiBold else FontWeight.Normal,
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
    }
}

@Composable
private fun TrajectoryViewModeToggle(
    selectedMode: TrajectoryViewMode,
    onSelectMode: (TrajectoryViewMode) -> Unit
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 28.dp) {
        val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
        val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
        val modes = TrajectoryViewMode.entries

        ButtonGroup(
            overflowIndicator = { menuState ->
                ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
            },
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically
        ) {
            modes.forEachIndexed { index, mode ->
                val selected = selectedMode == mode
                val shapes = if (index == 0) leadingShapes else trailingShapes
                customItem(
                    buttonGroupContent = {
                        val interactionSource = remember { MutableInteractionSource() }
                        ToggleButton(
                            checked = selected,
                            onCheckedChange = { onSelectMode(mode) },
                            modifier = Modifier.animateWidth(interactionSource),
                            buttonSize = ToggleButtonSize.ExtraSmall,
                            shapes = shapes,
                            colors = ToggleButtonDefaults.colors(
                                containerColor = DebugPanelBg,
                                contentColor = GrayText,
                                checkedContainerColor = AccentBlue,
                                checkedContentColor = LightText
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (selected) AccentBlue else ElevatedBorder
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp),
                            interactionSource = interactionSource
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    },
                    menuContent = { menuState ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) AccentBlue else LightText
                                )
                            },
                            onClick = {
                                menuState.dismiss()
                                onSelectMode(mode)
                            }
                        )
                    }
                )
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
    onBackfillPreTriggerCsv: (InputStream) -> PreTriggerBackfillResult = {
        PreTriggerBackfillResult(updatedOutcomes = 0, restoredScanPoints = 0, parsedRows = 0)
    },
    modifier: Modifier = Modifier,
    onClearResolvedOutcomes: () -> Unit = {}
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    var isSavingTrajectoryCsv by remember { mutableStateOf(false) }
    var isBackfillingCsv by remember { mutableStateOf(false) }
    var isSharingOutcomesCsv by remember { mutableStateOf(false) }
    val backfillCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isBackfillingCsv = true
        coroutineScope.launch(Dispatchers.IO) {
            val result = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    onBackfillPreTriggerCsv(stream)
                } ?: error("Unable to open selected CSV file.")
            }
            withContext(Dispatchers.Main) {
                isBackfillingCsv = false
                result.onSuccess { stats ->
                    val msg = if (stats.updatedOutcomes > 0) {
                        "Backfilled ${stats.updatedOutcomes} outcome(s) (+${stats.restoredScanPoints} pre-trigger scans)"
                    } else {
                        "No missing pre-trigger rows matched (${stats.parsedRows} CSV rows scanned)"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "Backfill CSV failed: ${err.message ?: "Invalid CSV"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
    var statusFilter by rememberSaveable { mutableStateOf(OutcomeStatusFilter.ALL) }
    var symbolQuery by rememberSaveable { mutableStateOf("") }
    val normalizedSymbolQuery = symbolQuery.trim().uppercase(Locale.US)
    var visibleLimit by remember(statusFilter, normalizedSymbolQuery) { mutableStateOf(200) }
    var showClearResolvedConfirm by remember { mutableStateOf(false) }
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
    val filteredOutcomes = remember(outcomes, resolvedList, statusFilter, normalizedSymbolQuery) {
        val byStatus = when (statusFilter) {
            OutcomeStatusFilter.ALL -> outcomes
            OutcomeStatusFilter.RESOLVED -> resolvedList
            OutcomeStatusFilter.PENDING -> outcomes.filterNot { it.isResolved && it.effectiveReturnPct != null }
        }
        if (normalizedSymbolQuery.isEmpty()) {
            byStatus
        } else {
            byStatus.filter { it.symbol.uppercase(Locale.US).contains(normalizedSymbolQuery) }
        }
    }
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
                                runCatching {
                                    clipboardManager.setText(AnnotatedString(csv))
                                }.onSuccess {
                                    Toast.makeText(
                                        context,
                                        "Copied $totalCount outcome rows as CSV",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        "CSV too large for clipboard; use Share CSV or Save Trajectories",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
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
                                if (!isSharingOutcomesCsv) {
                                    shareTextPayloadAsFile(
                                        context = context,
                                        coroutineScope = coroutineScope,
                                        fileName = "perpradar_outcomes_${System.currentTimeMillis()}.csv",
                                        mimeType = "text/csv",
                                        chooserTitle = "Share Outcomes CSV",
                                        subject = "PerpRadar Telemetry Outcomes CSV",
                                        emptyMessage = "No outcome rows to share yet",
                                        onStarted = { isSharingOutcomesCsv = true },
                                        onFinished = { isSharingOutcomesCsv = false },
                                        generatePayload = onExportCsv
                                    )
                                }
                            },
                            enabled = !isSharingOutcomesCsv,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = DebugPanelBg,
                                contentColor = CyanAbsorption
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            if (isSharingOutcomesCsv) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = CyanAbsorption
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share CSV",
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isSharingOutcomesCsv) "Sharing..." else "Share CSV",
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

                        OutlinedButton(
                            onClick = {
                                if (!isBackfillingCsv) {
                                    backfillCsvLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                                }
                            },
                            enabled = !isBackfillingCsv,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = DebugPanelBg,
                                contentColor = CyanAbsorption
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            if (isBackfillingCsv) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = CyanAbsorption
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Upload,
                                    contentDescription = "Backfill Pre-Trigger CSV",
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isBackfillingCsv) "Importing..." else "Backfill CSV",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (resolvedCount > 0) {
                            OutlinedButton(
                                onClick = { showClearResolvedConfirm = true },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, CoralNegative.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = DebugPanelBg,
                                    contentColor = CoralNegative
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Clear Resolved Outcomes",
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Clear Resolved",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Expressive Status Filter + Symbol Search
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 30.dp) {
                        val leadingShapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
                        val middleShapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
                        val trailingShapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                        val filters = OutcomeStatusFilter.entries

                        ButtonGroup(
                            overflowIndicator = { menuState ->
                                ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
                            },
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            filters.forEachIndexed { index, filter ->
                                val selected = statusFilter == filter
                                val count = when (filter) {
                                    OutcomeStatusFilter.ALL -> totalCount
                                    OutcomeStatusFilter.RESOLVED -> resolvedCount
                                    OutcomeStatusFilter.PENDING -> pendingCount
                                }
                                val shapes = when (index) {
                                    0 -> leadingShapes
                                    filters.lastIndex -> trailingShapes
                                    else -> middleShapes
                                }
                                customItem(
                                    buttonGroupContent = {
                                        val interactionSource = remember { MutableInteractionSource() }
                                        ToggleButton(
                                            checked = selected,
                                            onCheckedChange = { statusFilter = filter },
                                            modifier = Modifier.animateWidth(interactionSource),
                                            buttonSize = ToggleButtonSize.ExtraSmall,
                                            shapes = shapes,
                                            colors = ToggleButtonDefaults.colors(
                                                containerColor = DebugPanelBg,
                                                contentColor = GrayText,
                                                checkedContainerColor = AccentBlue,
                                                checkedContentColor = LightText
                                            ),
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) AccentBlue else ElevatedBorder
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            interactionSource = interactionSource
                                        ) {
                                            Text(
                                                text = "${filter.label} ($count)",
                                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    },
                                    menuContent = { menuState ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${filter.label} ($count)",
                                                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle),
                                                    color = if (selected) AccentBlue else LightText
                                                )
                                            },
                                            onClick = {
                                                menuState.dismiss()
                                                statusFilter = filter
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = symbolQuery,
                        onValueChange = { symbolQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "Search symbol (${filteredOutcomes.size})",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = MutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search by symbol",
                                tint = if (normalizedSymbolQuery.isNotEmpty()) AccentBlue else GrayText,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = if (symbolQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { symbolQuery = "" },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear symbol search",
                                        tint = GrayText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        textStyle = MaterialTheme.typography.labelSmall.merge(TabularStyle),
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
                }
            }
        }

        if (outcomes.isEmpty()) {
            EmptyTabNotice(
                message = "No tracked outcomes yet. Enabled rules with TAG actions will register forward return targets here."
            )
        } else if (filteredOutcomes.isEmpty()) {
            val emptyLabel = if (normalizedSymbolQuery.isNotEmpty()) {
                "No ${statusFilter.label.lowercase(Locale.US)} outcomes matching \"$normalizedSymbolQuery\"."
            } else {
                when (statusFilter) {
                    OutcomeStatusFilter.RESOLVED -> "No resolved outcomes yet. Pending targets will appear here once their tracking horizon completes."
                    OutcomeStatusFilter.PENDING -> "No pending outcomes right now. Switch to Resolved ($resolvedCount) or All to inspect completed targets."
                    OutcomeStatusFilter.ALL -> "No tracked outcomes yet."
                }
            }
            EmptyTabNotice(message = emptyLabel)
        } else {
            val visibleOutcomes = remember(filteredOutcomes, visibleLimit) { filteredOutcomes.take(visibleLimit) }
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                if (statusFilter == OutcomeStatusFilter.ALL && pendingCount >= visibleLimit && resolvedCount > 0) {
                    item(key = "pending_hiding_resolved_hint") {
                        Surface(
                            color = CardBackground,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { statusFilter = OutcomeStatusFilter.RESOLVED }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$pendingCount pending triggers fill the top of All.",
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = GrayText,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "View $resolvedCount Resolved →",
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = AccentBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                items(visibleOutcomes, key = { it.id }) { outcome ->
                    OutcomeCard(
                        outcome = outcome,
                        recordedEvents = recordedEvents,
                        expanded = expandedOutcomeIds[outcome.id] == true,
                        onToggleExpand = { onToggleExpand(outcome.id) },
                        onExportOutcomeCsv = onExportOutcomeCsv
                    )
                }

                if (filteredOutcomes.size > visibleOutcomes.size) {
                    item(key = "outcomes_load_more") {
                        OutlinedButton(
                            onClick = { visibleLimit += 200 },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CardBackground,
                                contentColor = AccentBlue
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Show 200 more (${visibleOutcomes.size} / ${filteredOutcomes.size})",
                                style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearResolvedConfirm) {
        AlertDialog(
            onDismissRequest = { showClearResolvedConfirm = false },
            containerColor = CardBackground,
            titleContentColor = LightText,
            textContentColor = GrayText,
            title = {
                Text(
                    text = "Clear $resolvedCount Resolved Outcomes?",
                    style = MaterialTheme.typography.titleMedium.merge(TabularStyle),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This removes completed outcomes to free storage for fresh triggers while keeping all $pendingCount pending outcomes active. Export CSV or Trajectories first if you still need them.",
                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearResolvedConfirm = false
                        onClearResolvedOutcomes()
                    }
                ) {
                    Text(
                        text = "Clear Resolved",
                        color = CoralNegative,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearResolvedConfirm = false }) {
                    Text("Cancel", color = GrayText)
                }
            }
        )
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
                var viewMode by rememberSaveable(outcome.id) { mutableStateOf(TrajectoryViewMode.TIMELINE) }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = ElevatedBorder)

                    val firstLabel = trajectory.steps.firstOrNull()?.scanLabel ?: "t0"
                    val lastLabel = trajectory.steps.lastOrNull()?.scanLabel ?: "t0"
                    val isCsvBackfill = trajectory.historySource == RuleEventRecorder.HISTORY_SOURCE_CSV_BACKFILL
                    val isFallback = trajectory.historySource == RuleEventRecorder.HISTORY_SOURCE_TRIGGER_FALLBACK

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
                                } else if (isCsvBackfill) {
                                    SheetSummaryPill(
                                        text = "CSV BACKFILL",
                                        accent = CyanAbsorption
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
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                TrajectoryViewModeToggle(
                                    selectedMode = viewMode,
                                    onSelectMode = { viewMode = it }
                                )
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
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                "Unable to share CSV: ${err.message ?: "No compatible app found"}",
                                                Toast.LENGTH_LONG
                                            ).show()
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
                        } else if (isCsvBackfill) {
                            Text(
                                text = "Pre-trigger scans restored from imported trajectories CSV (original t0 and post-trigger data preserved).",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAbsorption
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
                        triggerIndex = trajectory.triggerIndex,
                        viewMode = viewMode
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
    rules: List<TelemetryRule>,
    virtualEquityUsd: Double,
    accountEpoch: PaperBotAccountEpoch,
    maxConcurrentPositions: Int,
    maxOpenPositionsPerRule: Int,
    disableDca: Boolean,
    lastSkipReason: String?,
    skipLog: List<PaperBotSkipEntry>,
    evaluationTraces: List<RuleEvaluationTrace>,
    onExportBotTradesCsv: () -> String,
    onExportBotLedgerJsonl: () -> String,
    onClosePosition: (String) -> Unit,
    onResetPaperAccount: () -> Unit,
    onUpdateMaxConcurrentPositions: (Int) -> Unit,
    onUpdateMaxOpenPositionsPerRule: (Int) -> Unit,
    onSetDisableDca: (Boolean) -> Unit,
    onClearSkipLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    var isSharingBotCsv by remember { mutableStateOf(false) }
    var isSharingLedger by remember { mutableStateOf(false) }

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
                            runCatching {
                                clipboardManager.setText(AnnotatedString(csv))
                            }.onSuccess {
                                val rows = (csv.lineSequence().count { it.isNotBlank() } - 1).coerceAtLeast(0)
                                Toast.makeText(
                                    context,
                                    "Copied $rows PaperBot trade rows as CSV",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    "CSV too large for clipboard; use Share CSV instead",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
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
                            if (!isSharingBotCsv) {
                                val safeEpoch = sanitizeExportToken(accountEpoch.epochId)
                                shareTextPayloadAsFile(
                                    context = context,
                                    coroutineScope = coroutineScope,
                                    fileName = "perpradar_paperbot_trades_$safeEpoch.csv",
                                    mimeType = "text/csv",
                                    chooserTitle = "Share PaperBot Trades CSV",
                                    subject = "PerpRadar PaperBot Trades CSV (${accountEpoch.epochId})",
                                    emptyMessage = "No closed PaperBot trades CSV to share yet",
                                    onStarted = { isSharingBotCsv = true },
                                    onFinished = { isSharingBotCsv = false },
                                    generatePayload = onExportBotTradesCsv
                                )
                            }
                        },
                        enabled = !isSharingBotCsv,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DebugPanelBg,
                            contentColor = CyanAbsorption
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        if (isSharingBotCsv) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = CyanAbsorption
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share Bot CSV",
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isSharingBotCsv) "Sharing..." else "Share CSV",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (!isSharingLedger) {
                                val safeEpoch = sanitizeExportToken(accountEpoch.epochId)
                                shareTextPayloadAsFile(
                                    context = context,
                                    coroutineScope = coroutineScope,
                                    fileName = "perpradar_paperbot_ledger_$safeEpoch.jsonl",
                                    mimeType = "text/plain",
                                    chooserTitle = "Share PaperBot Accounting Ledger",
                                    subject = "PerpRadar PaperBot Accounting Ledger (${accountEpoch.epochId})",
                                    emptyMessage = "No accounting ledger events to share yet",
                                    onStarted = { isSharingLedger = true },
                                    onFinished = { isSharingLedger = false },
                                    generatePayload = onExportBotLedgerJsonl
                                )
                            }
                        },
                        enabled = !isSharingLedger,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ElevatedBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DebugPanelBg,
                            contentColor = LightText
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        if (isSharingLedger) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = LightText
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share Ledger",
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isSharingLedger) "Sharing..." else "Share Ledger",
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

                HorizontalDivider(color = ElevatedBorder)

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    BotStepperControl(
                        label = "MAX OPEN",
                        value = maxConcurrentPositions,
                        valueText = "$maxConcurrentPositions",
                        minValue = 1,
                        maxValue = PaperBotEngine.MAX_OPEN_POSITIONS,
                        onValueChange = onUpdateMaxConcurrentPositions
                    )
                    BotStepperControl(
                        label = "PER RULE",
                        value = maxOpenPositionsPerRule,
                        valueText = if (maxOpenPositionsPerRule == 0) "OFF" else "$maxOpenPositionsPerRule",
                        minValue = 0,
                        maxValue = PaperBotEngine.MAX_OPEN_POSITIONS,
                        onValueChange = onUpdateMaxOpenPositionsPerRule
                    )
                    Surface(
                        color = DebugPanelBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (disableDca) AccentBlue.copy(alpha = 0.6f) else ElevatedBorder
                        ),
                        modifier = Modifier.clickable { onSetDisableDca(!disableDca) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SINGLE-ENTRY (NO DCA)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (disableDca) AccentBlue else GrayText,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (disableDca) "ON" else "OFF",
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = if (disableDca) GreenPositive else GoldNeutral,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (!lastSkipReason.isNullOrBlank()) {
                    Text(
                        text = "Last skip: $lastSkipReason",
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = GoldNeutral,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val visibleClosedPositions = remember(closedPositions) { closedPositions.take(200) }
        val paperBotRuleIds = remember(rules) {
            rules.filter { rule -> rule.actions.any { it is PaperBotAction } }
                .map { it.id }
                .toSet()
        }
        val botTraces = remember(evaluationTraces, paperBotRuleIds) {
            evaluationTraces.filter { it.ruleId in paperBotRuleIds }.take(20)
        }
        val visibleSkips = remember(skipLog) { skipLog.take(20) }

        if (openPositions.isEmpty() && closedPositions.isEmpty() && visibleSkips.isEmpty() && botTraces.isEmpty()) {
            EmptyTabNotice(
                message = "No paper bot positions yet. Enabled rules with PAPER BOT actions (max 5x isolated) will simulate trades here."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                if (openPositions.isEmpty() && closedPositions.isEmpty()) {
                    item(key = "empty_bots_notice") {
                        EmptyTabNotice(
                            message = "No open or closed paper bot positions yet."
                        )
                    }
                }

                if (visibleSkips.isNotEmpty()) {
                    item(key = "bot_skip_log") {
                        Surface(
                            color = CardBackground,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, GoldNeutral.copy(alpha = 0.4f)),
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
                                    Text(
                                        text = "Recent Bot Skips (${skipLog.size})",
                                        style = MaterialTheme.typography.titleSmall.merge(TabularStyle),
                                        color = GoldNeutral,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(
                                        onClick = onClearSkipLog,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(26.dp)
                                    ) {
                                        Text(
                                            text = "Clear",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GrayText
                                        )
                                    }
                                }
                                visibleSkips.forEach { skip ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(DebugPanelBg, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${skip.symbol} (${skip.timeframe}) · ${skip.side}${if (skip.isDca) " DCA" else ""}",
                                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                                color = LightText,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = formatEventTimestamp(skip.timestampMs),
                                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                                color = MutedText
                                            )
                                        }
                                        Text(
                                            text = "${skip.ruleName}: ${skip.reason}",
                                            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                            color = GoldNeutral
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (botTraces.isNotEmpty()) {
                    item(key = "bot_eval_traces") {
                        Surface(
                            color = CardBackground,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Recent Bot Rule Traces (${botTraces.size})",
                                    style = MaterialTheme.typography.titleSmall.merge(TabularStyle),
                                    color = AccentBlue,
                                    fontWeight = FontWeight.Bold
                                )
                                botTraces.forEach { trace ->
                                    val isCooldown = trace.outcome == "COOLDOWN_SUPPRESSED"
                                    val outcomeColor = if (isCooldown) AmberWarning else CyanAbsorption
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(DebugPanelBg, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${trace.symbol} (${trace.timeframe}) · ${trace.outcome}",
                                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                                color = outcomeColor,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = formatEventTimestamp(trace.evaluatedAtMs),
                                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                                color = MutedText
                                            )
                                        }
                                        Text(
                                            text = buildString {
                                                append(trace.ruleName)
                                                if (trace.matchedConditionsSummary.isNotEmpty()) {
                                                    append(" · ")
                                                    append(trace.matchedConditionsSummary.joinToString(" • "))
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                            color = GrayText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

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
        PaperBotEngine.REASON_MAX_HOLD -> CyanAbsorption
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

@Composable
private fun BotStepperControl(
    label: String,
    value: Int,
    valueText: String,
    minValue: Int,
    maxValue: Int,
    onValueChange: (Int) -> Unit
) {
    Surface(
        color = DebugPanelBg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, ElevatedBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = GrayText,
                fontWeight = FontWeight.SemiBold
            )
            val canDecrement = value > minValue
            Text(
                text = "−",
                style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                color = if (canDecrement) LightText else MutedText,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable(enabled = canDecrement) {
                        onValueChange((value - 1).coerceIn(minValue, maxValue))
                    }
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                color = AccentBlue,
                fontWeight = FontWeight.Bold
            )
            val canIncrement = value < maxValue
            Text(
                text = "+",
                style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                color = if (canIncrement) LightText else MutedText,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable(enabled = canIncrement) {
                        onValueChange((value + 1).coerceIn(minValue, maxValue))
                    }
                    .padding(horizontal = 5.dp, vertical = 1.dp)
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

private fun sanitizeExportToken(raw: String): String =
    raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

private fun shareTextPayloadAsFile(
    context: Context,
    coroutineScope: CoroutineScope,
    fileName: String,
    mimeType: String,
    chooserTitle: String,
    subject: String,
    emptyMessage: String,
    onStarted: () -> Unit,
    onFinished: () -> Unit,
    generatePayload: () -> String
) {
    onStarted()
    coroutineScope.launch(Dispatchers.IO) {
        val prepResult = runCatching {
            val payload = generatePayload()
            if (payload.isBlank()) {
                return@runCatching null
            }
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val nowMs = System.currentTimeMillis()
            exportsDir.listFiles()?.forEach { existing ->
                if (existing.name != fileName && nowMs - existing.lastModified() > 3_600_000L) {
                    existing.delete()
                }
            }
            val targetFile = File(exportsDir, fileName)
            targetFile.writeText(payload, Charsets.UTF_8)
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )
        }
        withContext(Dispatchers.Main) {
            onFinished()
            prepResult.onSuccess { uri ->
                if (uri == null) {
                    Toast.makeText(context, emptyMessage, Toast.LENGTH_SHORT).show()
                    return@onSuccess
                }
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(fileName, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(sendIntent, chooserTitle))
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "Unable to share file: ${err.message ?: "No compatible app found"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "Export failed: ${err.message ?: "I/O error"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MlHarvestTabContent(
    status: MlHarvestStatusSnapshot,
    lifecycleState: RuntimeLifecycleState,
    onSetEnabled: (Boolean) -> Unit,
    onSetHarvest5m: (Boolean) -> Unit,
    onSetHarvest30m: (Boolean) -> Unit,
    onSetEnsureBtcContext: (Boolean) -> Unit,
    onSealPartialSnapshot: ((Result<MlHarvestArchiveInfo>) -> Unit) -> Unit,
    onExportArchiveToStream: (File, OutputStream) -> Result<Int>,
    onDeleteArchive: (File) -> Unit,
    onResumeBgHarvest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isSealing by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var pendingExportArchive by remember { mutableStateOf<MlHarvestArchiveInfo?>(null) }
    var pendingDeleteArchive by remember { mutableStateOf<MlHarvestArchiveInfo?>(null) }

    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val archive = pendingExportArchive
        pendingExportArchive = null
        if (uri == null || archive == null) return@rememberLauncherForActivityResult
        isExporting = true
        coroutineScope.launch(Dispatchers.IO) {
            val exportRes = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    onExportArchiveToStream(archive.file, stream).getOrThrow()
                } ?: error("Unable to open selected ZIP destination.")
            }
            withContext(Dispatchers.Main) {
                isExporting = false
                exportRes.onSuccess { bytes ->
                    Toast.makeText(
                        context,
                        "Saved ${archive.fileName} (${formatBytesMb(bytes.toLong())})",
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "ZIP export failed: ${err.message ?: "I/O error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val cfg = status.config
    val st = status.state
    val totalTodayRows = st.totalRowsTodayByTf.values.sum()
    val rowsByTfText = if (st.totalRowsTodayByTf.isEmpty()) {
        "0"
    } else {
        st.totalRowsTodayByTf.entries
            .sortedBy { it.key }
            .joinToString(" • ") { "${it.key}:${it.value}" }
    }
    val totalArchivesBytes = status.archives.sumOf { it.sizeBytes }
    val lastCaptureText = st.lastCaptureAtMs?.let { ts ->
        val fmt = SimpleDateFormat("HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val lagSec = ((System.currentTimeMillis() - ts).coerceAtLeast(0L)) / 1000L
        "${fmt.format(Date(ts))} (${lagSec}s ago)"
    } ?: "--"

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "CLOSED-BAR ML HARVEST",
                            style = MaterialTheme.typography.titleSmall,
                            color = LightText,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Unconditional UTC daily spool & verified zip archives",
                            style = MaterialTheme.typography.bodySmall,
                            color = GrayText
                        )
                    }
                    Switch(
                        checked = cfg.enabled,
                        onCheckedChange = onSetEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LightText,
                            checkedTrackColor = GreenPositive,
                            uncheckedThumbColor = GrayText,
                            uncheckedTrackColor = DebugPanelBg
                        )
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    MlHarvestToggleChip(
                        label = "5m Bars",
                        selected = cfg.harvest5m,
                        accent = EmeraldBull,
                        onClick = { onSetHarvest5m(!cfg.harvest5m) }
                    )
                    MlHarvestToggleChip(
                        label = "30m Bars",
                        selected = cfg.harvest30m,
                        accent = CyanAbsorption,
                        onClick = { onSetHarvest30m(!cfg.harvest30m) }
                    )
                    MlHarvestToggleChip(
                        label = "Ensure BTC Context",
                        selected = cfg.ensureBtcContext,
                        accent = AccentBlue,
                        onClick = { onSetEnsureBtcContext(!cfg.ensureBtcContext) }
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    OutcomeStatItem(
                        label = "UTC DATE",
                        value = st.activeUtcDate.ifBlank { "--" },
                        valueColor = LightText
                    )
                    OutcomeStatItem(
                        label = "ROWS TODAY",
                        value = "$totalTodayRows ($rowsByTfText)",
                        valueColor = if (totalTodayRows > 0) GreenPositive else GrayText
                    )
                    OutcomeStatItem(
                        label = "FAIL / RL",
                        value = "${st.totalFailuresToday} / ${st.totalRateLimitEventsToday}",
                        valueColor = if (st.totalFailuresToday > 0 || st.totalRateLimitEventsToday > 0) {
                            AmberWarning
                        } else {
                            GrayText
                        }
                    )
                    OutcomeStatItem(
                        label = "LAST CAPTURE",
                        value = lastCaptureText,
                        valueColor = AccentBlue
                    )
                    OutcomeStatItem(
                        label = "SPOOL",
                        value = formatBytesMb(status.activeSpoolSizeBytes),
                        valueColor = CyanAbsorption
                    )
                    OutcomeStatItem(
                        label = "ARCHIVES",
                        value = "${status.archives.size} (${formatBytesMb(totalArchivesBytes)})",
                        valueColor = EmeraldBull
                    )
                }

                var nowTickerMs by remember { mutableStateOf(System.currentTimeMillis()) }
                LaunchedEffect(lifecycleState.serviceRunning, lifecycleState.dataSyncSessionStartMs) {
                    nowTickerMs = System.currentTimeMillis()
                    while (lifecycleState.serviceRunning) {
                        val currentElapsedMs = lifecycleState.approxDataSyncElapsedMs(nowTickerMs)
                        kotlinx.coroutines.delay(if (currentElapsedMs < 60_000L) 1_000L else 15_000L)
                        nowTickerMs = System.currentTimeMillis()
                    }
                }
                val bgStatus = lifecycleState.backgroundStatus
                val bgStatusLabel = when (bgStatus) {
                    BackgroundHarvestStatus.RUNNING -> "Running"
                    BackgroundHarvestStatus.PAUSED_DATA_SYNC_TIMEOUT -> "Paused (6h dataSync limit)"
                    BackgroundHarvestStatus.STOPPED -> "Stopped"
                }
                val bgStatusColor = when (bgStatus) {
                    BackgroundHarvestStatus.RUNNING -> GreenPositive
                    BackgroundHarvestStatus.PAUSED_DATA_SYNC_TIMEOUT -> AmberWarning
                    BackgroundHarvestStatus.STOPPED -> GrayText
                }
                val elapsedMs = lifecycleState.approxDataSyncElapsedMs(nowTickerMs)
                val totalSec = (elapsedMs / 1_000L).toInt()
                val elapsedMin = totalSec / 60
                val remSec = totalSec % 60
                val durationText = if (elapsedMin == 0 && (lifecycleState.serviceRunning || elapsedMs > 0L)) {
                    String.format(Locale.US, "0h 00m (%ds)", remSec)
                } else {
                    String.format(Locale.US, "%dh %02dm", elapsedMin / 60, elapsedMin % 60)
                }
                val hasDataSyncTimeoutLimit = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                val limitHours = (RuntimeLifecycleCoordinator.DATA_SYNC_SOFT_LIMIT_MS / 3_600_000L).toInt()
                val runtimeLineText = if (hasDataSyncTimeoutLimit) {
                    "Approx dataSync runtime: $durationText / ~${limitHours}h"
                } else {
                    "BG runtime today: $durationText (no 6h OS limit on Android ${Build.VERSION.RELEASE})"
                }
                Surface(
                    color = DebugPanelBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElevatedBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "BG HARVEST: $bgStatusLabel",
                                style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                                color = bgStatusColor,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = runtimeLineText,
                                style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                color = GrayText
                            )
                        }
                        if (bgStatus == BackgroundHarvestStatus.PAUSED_DATA_SYNC_TIMEOUT) {
                            OutlinedButton(
                                onClick = onResumeBgHarvest,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                border = BorderStroke(1.dp, AmberWarning)
                            ) {
                                Text(
                                    text = "Resume",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberWarning
                                )
                            }
                        }
                    }
                }

                if (!st.lastError.isNullOrBlank()) {
                    Text(
                        text = "Last warning: ${st.lastError}",
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = CoralNegative
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!isSealing) {
                                isSealing = true
                                onSealPartialSnapshot { result ->
                                    isSealing = false
                                    result.onSuccess { info ->
                                        Toast.makeText(
                                            context,
                                            "Sealed ${info.fileName} (${info.totalRows ?: 0} rows)",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: "Unable to seal partial snapshot",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        },
                        enabled = !isSealing,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, GoldNeutral.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DebugPanelBg,
                            contentColor = GoldNeutral
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        if (isSealing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = GoldNeutral
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = if (isSealing) "Sealing..." else "Seal Partial Snapshot Zip",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    val latestArchive = status.archives.firstOrNull()
                    OutlinedButton(
                        onClick = {
                            if (latestArchive != null && !isExporting) {
                                pendingExportArchive = latestArchive
                                saveZipLauncher.launch(latestArchive.fileName)
                            }
                        },
                        enabled = latestArchive != null && !isExporting,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, EmeraldBull.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = DebugPanelBg,
                            contentColor = EmeraldBull
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Export Latest Zip",
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isExporting) "Exporting..." else "Export Latest Zip (SAF)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (status.archives.isEmpty()) {
            Surface(
                color = CardBackground,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ElevatedBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No sealed or partial zip archives yet. Completed UTC days auto-seal on rollover, or use Seal Partial Snapshot Zip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GrayText,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(
                    items = status.archives,
                    key = { it.fileName }
                ) { archive ->
                    Surface(
                        color = CardBackground,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ElevatedBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = archive.fileName,
                                    style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                                    color = LightText,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                SheetSummaryPill(
                                    text = if (archive.isPartialSnapshot) "PARTIAL" else "SEALED",
                                    accent = if (archive.isPartialSnapshot) GoldNeutral else GreenPositive
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "UTC ${archive.utcDate.ifBlank { "--" }}",
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = GrayText
                                )
                                Text(
                                    text = formatBytesMb(archive.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = CyanAbsorption
                                )
                                val rowBreakdown = if (archive.rowCountsByTf.isEmpty()) {
                                    "${archive.totalRows ?: 0} rows"
                                } else {
                                    archive.rowCountsByTf.entries
                                        .sortedBy { it.key }
                                        .joinToString(" • ") { "${it.key}:${it.value}" }
                                }
                                Text(
                                    text = rowBreakdown,
                                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                    color = LightText
                                )
                                if (archive.distinctSymbols != null) {
                                    Text(
                                        text = "${archive.distinctSymbols} sym",
                                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                                        color = GrayText
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (!isExporting) {
                                            pendingExportArchive = archive
                                            saveZipLauncher.launch(archive.fileName)
                                        }
                                    },
                                    enabled = !isExporting,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, EmeraldBull.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = DebugPanelBg,
                                        contentColor = EmeraldBull
                                    ),
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Export Zip",
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Export",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                archive.file
                                            )
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/zip"
                                                putExtra(Intent.EXTRA_SUBJECT, "PerpRadar ML Harvest ${archive.fileName}")
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                clipData = ClipData.newRawUri(archive.fileName, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(sendIntent, "Share ML Archive Zip"))
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                "Unable to share zip: ${err.message ?: "Error"}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, CyanAbsorption.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = DebugPanelBg,
                                        contentColor = CyanAbsorption
                                    ),
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = "Share Zip",
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Share",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                OutlinedButton(
                                    onClick = { pendingDeleteArchive = archive },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, CoralNegative.copy(alpha = 0.55f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = DebugPanelBg,
                                        contentColor = CoralNegative
                                    ),
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete Zip",
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Delete",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteArchive?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteArchive = null },
            containerColor = CardBackground,
            titleContentColor = LightText,
            textContentColor = GrayText,
            title = {
                Text(
                    text = "Delete Archive?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Delete ${target.fileName}? This cannot be undone.",
                    style = MaterialTheme.typography.bodySmall.merge(TabularStyle)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteArchive(target.file)
                        pendingDeleteArchive = null
                    }
                ) {
                    Text(text = "Delete", color = CoralNegative, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteArchive = null }) {
                    Text(text = "Cancel", color = GrayText)
                }
            }
        )
    }
}

@Composable
private fun MlHarvestToggleChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.16f) else DebugPanelBg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (selected) accent else ElevatedBorder),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
            color = if (selected) accent else GrayText,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private fun formatBytesMb(bytes: Long): String =
    when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "%.1f KB".format(Locale.US, bytes / 1024.0)
        else -> "%.2f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
    }
