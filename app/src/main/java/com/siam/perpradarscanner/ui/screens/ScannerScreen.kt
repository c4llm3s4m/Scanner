package com.siam.perpradarscanner.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.siam.perpradarscanner.ui.components.FilterChipsRow
import com.siam.perpradarscanner.ui.components.PinSymbolDialog
import com.siam.perpradarscanner.ui.components.RuleHarvesterSheet
import com.siam.perpradarscanner.ui.components.ScannerTableHeader
import com.siam.perpradarscanner.ui.components.ScannerTableRow
import com.siam.perpradarscanner.ui.components.SortSelectorSheet
import com.siam.perpradarscanner.ui.components.SpotlightCardsRow
import com.siam.perpradarscanner.ui.components.SymbolDetailSheet
import com.siam.perpradarscanner.ui.components.TopControlBar
import com.siam.perpradarscanner.ui.components.TransitionLogPanel
import com.siam.perpradarscanner.ui.components.UniverseSelectorSheet
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.AppBackground
import com.siam.perpradarscanner.ui.theme.DebugPanelBg
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.viewmodel.ScannerViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val ruleSkipStats by viewModel.ruleSkipStats.collectAsState()
    val recordedEvents by viewModel.recordedEvents.collectAsState()
    val trackedOutcomes by viewModel.trackedOutcomes.collectAsState()
    val evaluationTraces by viewModel.evaluationTraces.collectAsState()
    val openPaperPositions by viewModel.openPaperPositions.collectAsState()
    val closedPaperPositions by viewModel.closedPaperPositions.collectAsState()
    val paperEquityUsd by viewModel.paperEquityUsd.collectAsState()
    val paperAccountEpoch by viewModel.paperAccountEpoch.collectAsState()
    val paperBotLastSkipReason by viewModel.paperBotLastSkipReason.collectAsState()
    val paperBotSkipLog by viewModel.paperBotSkipLog.collectAsState()
    val mlHarvestStatus by viewModel.mlHarvestStatus.collectAsState()
    val lifecycleState by viewModel.lifecycleState.collectAsState()
    val compilerStatus by viewModel.compilerStatus.collectAsState()
    val compiledDraftRule by viewModel.compiledDraftRule.collectAsState()
    val compilerError by viewModel.compilerError.collectAsState()
    val tableHorizontalScroll = rememberScrollState()
    val context = LocalContext.current

    var pendingBgScanEnable by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (pendingBgScanEnable) {
            pendingBgScanEnable = false
            viewModel.setBgScanEnabled(true)
        }
    }

    fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        if (state.alertsEnabled || state.bgScanEnabled) {
            ensureNotificationPermissionIfNeeded()
        }
    }

    val selectedDetailRow = state.selectedSymbolForDetail?.let { sym ->
        state.allRows.firstOrNull { it.symbol == sym }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = AppBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "top_control_bar") {
                TopControlBar(
                    timeframe = state.timeframe,
                    preset = state.preset,
                    cadence = state.cadence,
                    sortColumn = state.sortColumn,
                    sortAscending = state.sortAscending,
                    isScanning = state.isScanning,
                    scanCompleted = state.scanProgressCompleted,
                    scanTotal = state.scanProgressTotal,
                    nextScanCountdownSec = state.nextScanCountdownSec,
                    rateLimit = state.rateLimit,
                    rateLimitCountdownSec = state.rateLimitCountdownSec,
                    wsState = state.wsState,
                    pinnedCount = state.pinnedSymbols.size,
                    alertsEnabled = state.alertsEnabled,
                    cleanSignalsOnly = state.cleanSignalsOnly,
                    bgScanEnabled = state.bgScanEnabled,
                    activeRuleCount = rules.count { it.enabled },
                    totalRuleCount = rules.size,
                    harvestedCount = recordedEvents.size + trackedOutcomes.size,
                    lastError = state.lastError,
                    onSelectTimeframe = viewModel::selectTimeframe,
                    onOpenUniverseSheet = { viewModel.setUniverseSheetOpen(true) },
                    onOpenSortSheet = { viewModel.setSortSheetOpen(true) },
                    onSelectCadence = viewModel::selectCadence,
                    onOpenPinDialog = { viewModel.setPinDialogOpen(true) },
                    onToggleAlerts = {
                        if (!state.alertsEnabled) ensureNotificationPermissionIfNeeded()
                        viewModel.toggleAlertsEnabled()
                    },
                    onToggleCleanSignalsOnly = viewModel::toggleCleanSignalsOnly,
                    onToggleBgScan = {
                        if (!state.bgScanEnabled && !hasNotificationPermission()) {
                            pendingBgScanEnable = true
                            ensureNotificationPermissionIfNeeded()
                        } else {
                            viewModel.toggleBgScanEnabled()
                        }
                    },
                    onOpenRuleHarvesterSheet = viewModel::openRuleHarvesterSheet,
                    onScanNow = viewModel::triggerScanNow
                )
            }

            item(key = "filter_chips") {
                FilterChipsRow(
                    selectedFilter = state.selectedFilter,
                    filterCounts = state.filterCounts,
                    onSelectFilter = viewModel::selectFilter
                )
            }

            item(key = "spotlights") {
                SpotlightCardsRow(
                    timeframe = state.timeframe,
                    bullSpotlights = state.earlyBullSpotlights,
                    bearSpotlights = state.earlyBearSpotlights,
                    onTogglePin = viewModel::togglePinSymbol,
                    onSelectRow = { row -> viewModel.openSymbolDetail(row.symbol) }
                )
            }

            stickyHeader(key = "scanner_table_header") {
                Surface(
                    color = DebugPanelBg,
                    shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                    border = BorderStroke(1.dp, ElevatedBorder)
                ) {
                    ScannerTableHeader(
                        sortColumn = state.sortColumn,
                        sortAscending = state.sortAscending,
                        horizontalScrollState = tableHorizontalScroll,
                        onToggleSort = viewModel::toggleSort
                    )
                }
            }

            if (state.filteredRows.isEmpty()) {
                item(key = "empty_table") {
                    Surface(
                        color = DebugPanelBg,
                        shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                        border = BorderStroke(1.dp, ElevatedBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isScanning && state.allRows.isEmpty()) {
                                CircularProgressIndicator(color = AccentBlue)
                            } else {
                                Text(
                                    text = if (state.allRows.isEmpty()) {
                                        "No symbols scanned yet — tap Scan Now or wait for cycle completion."
                                    } else {
                                        "No symbols match filter \"${state.selectedFilter.label}\"."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GrayText
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = state.filteredRows,
                    key = { it.symbol }
                ) { row ->
                    ScannerTableRow(
                        row = row,
                        horizontalScrollState = tableHorizontalScroll,
                        onTogglePin = viewModel::togglePinSymbol,
                        onClick = { viewModel.openSymbolDetail(row.symbol) }
                    )
                }
            }

            item(key = "transition_log") {
                TransitionLogPanel(
                    events = state.transitionLog,
                    expanded = state.isTransitionLogExpanded,
                    onToggleExpanded = viewModel::toggleTransitionLogExpanded,
                    onClearLog = viewModel::clearTransitionLog,
                    onSelectSymbol = viewModel::openSymbolDetail
                )
            }
        }
    }

    if (state.isPinDialogOpen) {
        PinSymbolDialog(
            availableSymbols = state.availableSymbols,
            pinnedSymbols = state.pinnedSymbols,
            onTogglePin = viewModel::togglePinSymbol,
            onAddCustomSymbol = viewModel::pinSymbolFromDialog,
            onDismiss = { viewModel.setPinDialogOpen(false) }
        )
    }

    if (state.isUniverseSheetOpen) {
        UniverseSelectorSheet(
            activeUniverse = state.preset,
            pinnedCount = state.pinnedSymbols.size,
            onSelectUniverse = viewModel::selectPreset,
            onDismiss = { viewModel.setUniverseSheetOpen(false) }
        )
    }

    if (state.isSortSheetOpen) {
        SortSelectorSheet(
            activeColumn = state.sortColumn,
            sortAscending = state.sortAscending,
            onSelectSort = viewModel::selectSortFromSheet,
            onDismiss = { viewModel.setSortSheetOpen(false) }
        )
    }

    if (selectedDetailRow != null) {
        SymbolDetailSheet(
            row = selectedDetailRow,
            detailExtra = state.detailExtra,
            isExtraLoading = state.isDetailExtraLoading,
            onTogglePin = viewModel::togglePinSymbol,
            onUpdateTargetVolPct = viewModel::updateTargetVolPct,
            onResetTargetVolPct = viewModel::resetTargetVolPct,
            onSelectValtMoveMode = viewModel::selectValtMoveMode,
            onDismiss = viewModel::closeSymbolDetail
        )
    }

    if (state.isRuleHarvesterSheetOpen) {
        RuleHarvesterSheet(
            rules = rules,
            activeScanTimeframe = state.timeframe,
            activeScanTimeframes = state.activeScanTimeframes,
            ruleSkipStats = ruleSkipStats,
            recordedEvents = recordedEvents,
            trackedOutcomes = trackedOutcomes,
            openPositions = openPaperPositions,
            closedPositions = closedPaperPositions,
            virtualEquityUsd = paperEquityUsd,
            accountEpoch = paperAccountEpoch,
            botMaxConcurrentPositions = state.botMaxConcurrentPositions,
            botMaxOpenPositionsPerRule = state.botMaxOpenPositionsPerRule,
            botDisableDca = state.botDisableDca,
            botLastSkipReason = paperBotLastSkipReason,
            botSkipLog = paperBotSkipLog,
            evaluationTraces = evaluationTraces,
            mlHarvestStatus = mlHarvestStatus,
            lifecycleState = lifecycleState,
            compilerStatus = compilerStatus,
            compiledDraftRule = compiledDraftRule,
            compilerError = compilerError,
            onToggleRule = viewModel::toggleRule,
            onUpdateRuleTimeframe = viewModel::updateRuleTimeframeFilter,
            onSaveEditedRuleJson = viewModel::saveEditedRuleJson,
            onDeleteRule = viewModel::deleteRule,
            onResetDefaults = viewModel::resetDefaultRules,
            onExportCsv = viewModel::exportRuleOutcomesCsv,
            onExportOutcomeCsv = viewModel::exportSingleOutcomeCsv,
            onExportBulkTrajectoriesCsvToStream = viewModel::exportBulkTrajectoriesCsvToStream,
            onBackfillPreTriggerCsv = viewModel::backfillPreTriggerPointsFromCsv,
            onClearResolvedOutcomes = viewModel::clearResolvedOutcomes,
            onExportBotTradesCsv = viewModel::exportPaperBotTradesCsv,
            onExportBotLedgerJsonl = viewModel::exportPaperBotLedgerJsonl,
            onClosePosition = viewModel::closePaperPosition,
            onResetPaperAccount = viewModel::resetPaperAccount,
            onUpdateBotMaxConcurrentPositions = viewModel::setBotMaxConcurrentPositions,
            onUpdateBotMaxOpenPositionsPerRule = viewModel::setBotMaxOpenPositionsPerRule,
            onSetBotDisableDca = viewModel::setBotDisableDca,
            onClearBotSkipLog = viewModel::clearPaperBotSkipLog,
            onSetMlHarvestEnabled = viewModel::setMlHarvestEnabled,
            onSetMlHarvest5m = viewModel::setMlHarvest5m,
            onSetMlHarvest30m = viewModel::setMlHarvest30m,
            onSetMlHarvestEnsureBtcContext = viewModel::setMlHarvestEnsureBtcContext,
            onSealMlHarvestPartialSnapshot = viewModel::sealMlHarvestPartialSnapshot,
            onExportMlHarvestArchiveToStream = viewModel::exportMlHarvestArchiveToStream,
            onDeleteMlHarvestArchive = viewModel::deleteMlHarvestArchive,
            onResumeBgHarvest = viewModel::resumeBgHarvestFromUi,
            onCompilePrompt = viewModel::compileRuleFromPrompt,
            onConfirmCompiledRule = viewModel::confirmSaveCompiledRule,
            onDiscardCompiledRule = viewModel::discardCompiledRule,
            onImportRuleJson = viewModel::loadDraftRuleFromJson,
            onDismiss = viewModel::closeRuleHarvesterSheet
        )
    }
}
