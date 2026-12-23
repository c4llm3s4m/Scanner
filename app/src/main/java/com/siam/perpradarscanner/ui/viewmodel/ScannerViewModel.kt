package com.siam.perpradarscanner.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.siam.perpradarscanner.PerpRadarApp
import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.engine.ValtEngine
import com.siam.perpradarscanner.data.ml.MlHarvestArchiveInfo
import com.siam.perpradarscanner.data.ml.MlHarvestStatusSnapshot
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.ExchangeSymbolInfo
import com.siam.perpradarscanner.data.model.RateLimitTelemetry
import com.siam.perpradarscanner.data.model.ScanCadence
import com.siam.perpradarscanner.data.model.ScannerFilter
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SortColumn
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import com.siam.perpradarscanner.data.model.SymbolDetailExtra
import com.siam.perpradarscanner.data.model.UniversePreset
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.WsConnectionState
import com.siam.perpradarscanner.data.rule.BulkTrajectoryExportResult
import com.siam.perpradarscanner.data.rule.CompilerBackendMode
import com.siam.perpradarscanner.data.rule.LiteRtRuleCompiler
import com.siam.perpradarscanner.data.rule.PaperBotAccountEpoch
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotPosition
import com.siam.perpradarscanner.data.rule.PaperBotSkipEntry
import com.siam.perpradarscanner.data.rule.PreTriggerBackfillResult
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
import com.siam.perpradarscanner.data.rule.RuleCompileResult
import com.siam.perpradarscanner.data.rule.RuleCompilerStatus
import com.siam.perpradarscanner.data.rule.RuleEvaluationTrace
import com.siam.perpradarscanner.data.rule.RuleSkipStats
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import com.siam.perpradarscanner.data.runtime.RuntimeLifecycleState
import com.siam.perpradarscanner.data.runtime.ScannerRuntime
import com.siam.perpradarscanner.data.runtime.ScannerRuntimeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream
import java.io.OutputStream

data class ScannerUiState(
    val timeframe: String = "5m",
    val activeScanTimeframes: List<String> = listOf("5m"),
    val preset: UniversePreset = UniversePreset.TOP_20_VOL,
    val cadence: ScanCadence = ScanCadence.SEC_45,
    val pinnedSymbols: Set<String> = emptySet(),
    val selectedFilter: ScannerFilter = ScannerFilter.ALL,
    val sortColumn: SortColumn = SortColumn.TRADE,
    val sortAscending: Boolean = false,
    val isScanning: Boolean = false,
    val scanProgressCompleted: Int = 0,
    val scanProgressTotal: Int = 0,
    val nextScanCountdownSec: Int = 0,
    val lastScanCompletedAtMs: Long = 0L,
    val lastError: String? = null,
    val rateLimit: RateLimitTelemetry = RateLimitTelemetry(),
    val rateLimitCountdownSec: Int = 0,
    val wsState: WsConnectionState = WsConnectionState.DISCONNECTED,
    val allRows: List<ScannerRowState> = emptyList(),
    val filteredRows: List<ScannerRowState> = emptyList(),
    val filterCounts: Map<ScannerFilter, Int> = emptyMap(),
    val earlyBullSpotlights: List<ScannerRowState> = emptyList(),
    val earlyBearSpotlights: List<ScannerRowState> = emptyList(),
    val transitionLog: List<StageTransitionEvent> = emptyList(),
    val availableSymbols: List<ExchangeSymbolInfo> = emptyList(),
    val selectedSymbolForDetail: String? = null,
    val detailExtra: SymbolDetailExtra? = null,
    val isDetailExtraLoading: Boolean = false,
    val isPinDialogOpen: Boolean = false,
    val isUniverseSheetOpen: Boolean = false,
    val isSortSheetOpen: Boolean = false,
    val isRuleHarvesterSheetOpen: Boolean = false,
    val isTransitionLogExpanded: Boolean = false,
    val targetVolPct: Double = ValtEngine.DEFAULT_TARGET_VOL_PCT,
    val valtMoveMode: ValtMoveMode = ValtMoveMode.FULL_CANDLE,
    val alertsEnabled: Boolean = true,
    val cleanSignalsOnly: Boolean = true,
    val bgScanEnabled: Boolean = false,
    val botMaxConcurrentPositions: Int = PaperBotEngine.DEFAULT_MAX_CONCURRENT_POSITIONS,
    val botMaxOpenPositionsPerRule: Int = PaperBotEngine.DEFAULT_MAX_POSITIONS_PER_RULE,
    val botDisableDca: Boolean = PaperBotEngine.DEFAULT_DISABLE_DCA
)

private data class ScannerUiLocalState(
    val selectedFilter: ScannerFilter = ScannerFilter.ALL,
    val sortColumn: SortColumn = SortColumn.TRADE,
    val sortAscending: Boolean = false,
    val selectedSymbolForDetail: String? = null,
    val detailExtra: SymbolDetailExtra? = null,
    val isDetailExtraLoading: Boolean = false,
    val isPinDialogOpen: Boolean = false,
    val isUniverseSheetOpen: Boolean = false,
    val isSortSheetOpen: Boolean = false,
    val isRuleHarvesterSheetOpen: Boolean = false,
    val isTransitionLogExpanded: Boolean = false
)

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        internal fun applyPriceTickToRow(
            existingRow: ScannerRowState,
            newPrice: Double,
            newQuoteVolume24h: Double = 0.0
        ): ScannerRowState? = ScannerRuntime.applyPriceTickToRow(
            existingRow = existingRow,
            newPrice = newPrice,
            newQuoteVolume24h = newQuoteVolume24h
        )
    }

    private val runtime: ScannerRuntime = PerpRadarApp.from(application).scannerRuntime
    private val ruleCompiler = LiteRtRuleCompiler(application)
    private var detailExtraJob: Job? = null

    val rules: StateFlow<List<TelemetryRule>> = runtime.rules
    val ruleSkipStats: StateFlow<Map<String, RuleSkipStats>> = runtime.ruleSkipStats
    val recordedEvents: StateFlow<List<RecordedRuleEvent>> = runtime.recordedEvents
    val trackedOutcomes: StateFlow<List<TrackedOutcomeEvent>> = runtime.trackedOutcomes
    val evaluationTraces: StateFlow<List<RuleEvaluationTrace>> = runtime.evaluationTraces
    val openPaperPositions: StateFlow<List<PaperBotPosition>> = runtime.openPaperPositions
    val closedPaperPositions: StateFlow<List<PaperBotPosition>> = runtime.closedPaperPositions
    val paperEquityUsd: StateFlow<Double> = runtime.paperEquityUsd
    val paperAccountEpoch: StateFlow<PaperBotAccountEpoch> = runtime.paperAccountEpoch
    val paperBotLastSkipReason: StateFlow<String?> = runtime.paperBotLastSkipReason
    val paperBotSkipLog: StateFlow<List<PaperBotSkipEntry>> = runtime.paperBotSkipLog
    val compilerStatus: StateFlow<RuleCompilerStatus> = ruleCompiler.status
    val mlHarvestStatus: StateFlow<MlHarvestStatusSnapshot> = runtime.mlHarvestStatus
    val lifecycleState: StateFlow<RuntimeLifecycleState> = runtime.lifecycleState

    private val _compiledDraftRule = MutableStateFlow<RuleCompileResult.Success?>(null)
    val compiledDraftRule: StateFlow<RuleCompileResult.Success?> = _compiledDraftRule.asStateFlow()

    private val _compilerError = MutableStateFlow<String?>(null)
    val compilerError: StateFlow<String?> = _compilerError.asStateFlow()

    private val _localState = MutableStateFlow(ScannerUiLocalState())

    val uiState: StateFlow<ScannerUiState> = combine(
        runtime.runtimeState,
        _localState
    ) { rt, local ->
        buildUiState(rt, local)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildUiState(runtime.runtimeState.value, _localState.value)
    )

    init {
        runtime.onUiAttached()
    }

    private fun buildUiState(
        rt: ScannerRuntimeState,
        local: ScannerUiLocalState
    ): ScannerUiState {
        val rows = rt.allRows
        val counts = ScannerFilter.entries.associateWith { filter ->
            rows.count { matchesFilter(it, filter) }
        }
        val filtered = rows.filter { matchesFilter(it, local.selectedFilter) }
        val sorted = sortRows(filtered, local.sortColumn, local.sortAscending)

        val bullSpotlights = rows
            .filter { it.confirmedStage == "EARLY BULL" && !it.valtState.isDeadMarket }
            .sortedWith(
                compareByDescending<ScannerRowState> { it.cleanBullChecklist.isClean }
                    .thenByDescending { it.card8.tradeabilityScore }
                    .thenByDescending { it.card8.structuralDirectionScore }
            )

        val bearSpotlights = rows
            .filter {
                it.confirmedStage == "EARLY / ESTABLISHED BEAR" &&
                    it.confirmedBearSubStage == BearSubStage.EARLY_BEAR &&
                    !it.valtState.isDeadMarket
            }
            .sortedWith(
                compareByDescending<ScannerRowState> { it.cleanBearChecklist.isClean }
                    .thenByDescending { it.card8.tradeabilityScore }
                    .thenBy { it.card8.structuralDirectionScore }
            )

        return ScannerUiState(
            timeframe = rt.timeframe,
            activeScanTimeframes = rt.activeScanTimeframes,
            preset = rt.preset,
            cadence = rt.cadence,
            pinnedSymbols = rt.pinnedSymbols,
            selectedFilter = local.selectedFilter,
            sortColumn = local.sortColumn,
            sortAscending = local.sortAscending,
            isScanning = rt.isScanning,
            scanProgressCompleted = rt.scanProgressCompleted,
            scanProgressTotal = rt.scanProgressTotal,
            nextScanCountdownSec = rt.nextScanCountdownSec,
            lastScanCompletedAtMs = rt.lastScanCompletedAtMs,
            lastError = rt.lastError,
            rateLimit = rt.rateLimit,
            rateLimitCountdownSec = rt.rateLimitCountdownSec,
            wsState = rt.wsState,
            allRows = rows,
            filteredRows = sorted,
            filterCounts = counts,
            earlyBullSpotlights = bullSpotlights,
            earlyBearSpotlights = bearSpotlights,
            transitionLog = rt.transitionLog,
            availableSymbols = rt.availableSymbols,
            selectedSymbolForDetail = local.selectedSymbolForDetail,
            detailExtra = local.detailExtra,
            isDetailExtraLoading = local.isDetailExtraLoading,
            isPinDialogOpen = local.isPinDialogOpen,
            isUniverseSheetOpen = local.isUniverseSheetOpen,
            isSortSheetOpen = local.isSortSheetOpen,
            isRuleHarvesterSheetOpen = local.isRuleHarvesterSheetOpen,
            isTransitionLogExpanded = local.isTransitionLogExpanded,
            targetVolPct = rt.targetVolPct,
            valtMoveMode = rt.valtMoveMode,
            alertsEnabled = rt.alertsEnabled,
            cleanSignalsOnly = rt.cleanSignalsOnly,
            bgScanEnabled = rt.bgScanEnabled,
            botMaxConcurrentPositions = rt.botMaxConcurrentPositions,
            botMaxOpenPositionsPerRule = rt.botMaxOpenPositionsPerRule,
            botDisableDca = rt.botDisableDca
        )
    }

    private fun matchesFilter(row: ScannerRowState, filter: ScannerFilter): Boolean = when (filter) {
        ScannerFilter.ALL -> true
        ScannerFilter.PINNED_ONLY -> row.isPinned
        ScannerFilter.VOL_ACTIVE -> ScannerEvaluator.isValtVolatilityGatePassed(row.valtState, row.timeframe)
        ScannerFilter.EARLY_BULL_ONLY -> row.confirmedStage == "EARLY BULL"
        ScannerFilter.CLEAN_EARLY_BULL -> !row.valtState.isDeadMarket && row.cleanBullChecklist.isClean
        ScannerFilter.A_PLUS_LONG -> row.isAPlusLongSignal
        ScannerFilter.NEAR_EARLY_BULL -> row.isNearEarlyBull
        ScannerFilter.EARLY_BEAR_ONLY ->
            row.confirmedStage == "EARLY / ESTABLISHED BEAR" &&
                row.card8.crowdingRiskScore < 40
        ScannerFilter.CLEAN_EARLY_BEAR -> !row.valtState.isDeadMarket && row.cleanBearChecklist.isClean
        ScannerFilter.A_PLUS_SHORT -> row.isAPlusShortSignal
        ScannerFilter.HIGH_TRADEABILITY -> row.card8.tradeabilityScore >= 61
    }

    private fun sortRows(
        rows: List<ScannerRowState>,
        column: SortColumn,
        ascending: Boolean
    ): List<ScannerRowState> {
        val comparator = when (column) {
            SortColumn.PIN -> compareBy<ScannerRowState> { it.isPinned }
                .thenBy { it.card8.tradeabilityScore }
            SortColumn.SYMBOL -> compareBy<ScannerRowState> { it.symbol }
            SortColumn.PRICE -> compareBy<ScannerRowState> { it.livePrice }
            SortColumn.STAGE -> compareBy<ScannerRowState> { stageSortRank(it) }
                .thenBy { it.card8.tradeabilityScore }
            SortColumn.STRUCT -> compareBy<ScannerRowState> { it.card8.structuralDirectionScore }
            SortColumn.TACT -> compareBy<ScannerRowState> { it.card8.tacticalDirectionScore }
            SortColumn.INV -> compareBy<ScannerRowState> { it.card8.inventoryScore }
            SortColumn.CROWD -> compareBy<ScannerRowState> { it.card8.crowdingRiskScore }
            SortColumn.TRADE -> compareBy<ScannerRowState> { it.card8.tradeabilityScore }
            SortColumn.VALT_VOL_SCALE -> compareBy<ScannerRowState> { it.valtState.volScaleFactor }
                .thenBy { it.valtState.rawIntensityYardstick }
            SortColumn.OI_DELTA -> compareBy<ScannerRowState> { it.card6.oiDeltaPercent }
            SortColumn.EFFORT -> compareBy<ScannerRowState> { it.card7.debugState.effortRatio }
        }
        return if (ascending) rows.sortedWith(comparator) else rows.sortedWith(comparator.reversed())
    }

    private fun stageSortRank(row: ScannerRowState): Int = when (row.confirmedStage) {
        "EARLY BULL" -> 8
        "ESTABLISHED BULL" -> 7
        "EARLY / ESTABLISHED BEAR" -> if (row.confirmedBearSubStage == BearSubStage.EARLY_BEAR) 6 else 5
        "LATE-STAGE BULL" -> 4
        "LATE-STAGE BEAR / SQUEEZE RISK" -> 3
        "DISTRIBUTION" -> 2
        "BULL EXHAUSTION" -> 1
        else -> 0
    }

    fun triggerScanNow() = runtime.triggerScanNow()

    fun selectTimeframe(newTimeframe: String) = runtime.selectTimeframe(newTimeframe)

    fun setUniverseSheetOpen(open: Boolean) {
        _localState.update { it.copy(isUniverseSheetOpen = open) }
    }

    fun setSortSheetOpen(open: Boolean) {
        _localState.update { it.copy(isSortSheetOpen = open) }
    }

    fun selectPreset(preset: UniversePreset) {
        _localState.update { it.copy(isUniverseSheetOpen = false) }
        runtime.selectPreset(preset)
    }

    fun selectCadence(cadence: ScanCadence) = runtime.selectCadence(cadence)

    fun toggleAlertsEnabled() = runtime.toggleAlertsEnabled()

    fun toggleCleanSignalsOnly() = runtime.toggleCleanSignalsOnly()

    fun toggleBgScanEnabled() = runtime.toggleBgScanEnabled()

    fun setBgScanEnabled(enabled: Boolean) = runtime.setBgScanEnabled(enabled)

    fun resumeBgHarvestFromUi() = runtime.resumeBgHarvestFromUi()

    fun selectFilter(filter: ScannerFilter) {
        _localState.update { it.copy(selectedFilter = filter) }
    }

    fun toggleSort(column: SortColumn) {
        _localState.update { state ->
            val ascending = if (state.sortColumn == column) {
                !state.sortAscending
            } else {
                when (column) {
                    SortColumn.SYMBOL -> true
                    else -> false
                }
            }
            state.copy(sortColumn = column, sortAscending = ascending)
        }
    }

    fun selectSortFromSheet(column: SortColumn) {
        _localState.update { state ->
            val ascending = if (state.sortColumn == column) {
                !state.sortAscending
            } else {
                when (column) {
                    SortColumn.SYMBOL -> true
                    else -> false
                }
            }
            state.copy(
                sortColumn = column,
                sortAscending = ascending,
                isSortSheetOpen = false
            )
        }
    }

    fun updateTargetVolPct(timeframe: String, value: Double) =
        runtime.updateTargetVolPct(timeframe, value)

    fun resetTargetVolPct(timeframe: String) =
        runtime.resetTargetVolPct(timeframe)

    fun selectValtMoveMode(mode: ValtMoveMode) =
        runtime.selectValtMoveMode(mode)

    fun togglePinSymbol(symbol: String) =
        runtime.togglePinSymbol(symbol)

    fun pinSymbolFromDialog(symbol: String) {
        runtime.pinSymbol(symbol)
        _localState.update { it.copy(isPinDialogOpen = false) }
    }

    fun setPinDialogOpen(open: Boolean) {
        _localState.update { it.copy(isPinDialogOpen = open) }
        if (open) {
            runtime.ensureAvailableSymbolsLoaded()
        }
    }

    fun toggleTransitionLogExpanded() {
        _localState.update { it.copy(isTransitionLogExpanded = !it.isTransitionLogExpanded) }
    }

    fun clearTransitionLog() = runtime.clearTransitionLog()

    fun openSymbolDetail(symbol: String) {
        _localState.update {
            it.copy(
                selectedSymbolForDetail = symbol,
                detailExtra = null,
                isDetailExtraLoading = true
            )
        }
        detailExtraJob?.cancel()
        detailExtraJob = viewModelScope.launch {
            val tf = uiState.value.timeframe
            val extra = runtime.fetchDetailExtras(symbol, tf)
            _localState.update { state ->
                if (state.selectedSymbolForDetail == symbol) {
                    state.copy(detailExtra = extra, isDetailExtraLoading = false)
                } else {
                    state
                }
            }
        }
    }

    fun closeSymbolDetail() {
        detailExtraJob?.cancel()
        _localState.update {
            it.copy(
                selectedSymbolForDetail = null,
                detailExtra = null,
                isDetailExtraLoading = false
            )
        }
    }

    fun toggleRule(ruleId: String) = runtime.toggleRule(ruleId)

    fun updateRuleTimeframeFilter(ruleId: String, timeframeFilter: String?) =
        runtime.updateRuleTimeframeFilter(ruleId, timeframeFilter)

    fun saveEditedRuleJson(originalRuleId: String, rawJson: String): String? {
        return when (val result = ruleCompiler.validateEditedRuleJson(originalRuleId, rawJson)) {
            is RuleCompileResult.Success -> {
                runtime.upsertRule(result.rule)
                null
            }
            is RuleCompileResult.Failure -> result.reason
        }
    }

    fun deleteRule(ruleId: String) = runtime.deleteRule(ruleId)

    fun openRuleHarvesterSheet() {
        _localState.update { it.copy(isRuleHarvesterSheetOpen = true) }
    }

    fun closeRuleHarvesterSheet() {
        _localState.update { it.copy(isRuleHarvesterSheetOpen = false) }
    }

    fun resetDefaultRules() = runtime.resetDefaultRules()

    fun exportRuleOutcomesCsv(): String = runtime.exportRuleOutcomesCsv()

    fun exportSingleOutcomeCsv(outcomeId: String): String? =
        runtime.exportSingleOutcomeCsv(outcomeId)

    fun exportBulkTrajectoriesCsvToStream(outputStream: OutputStream): BulkTrajectoryExportResult =
        runtime.exportBulkTrajectoriesCsvToStream(outputStream)

    fun backfillPreTriggerPointsFromCsv(inputStream: InputStream): PreTriggerBackfillResult =
        runtime.backfillPreTriggerPointsFromCsv(inputStream)

    fun exportTriggerPatternsJson(): String = runtime.exportTriggerPatternsJson()

    fun exportPaperBotTradesCsv(): String = runtime.exportPaperBotTradesCsv()

    fun exportPaperBotLedgerJsonl(): String = runtime.exportPaperBotLedgerJsonl()

    fun readTotalPaperClosedTradesCount(): Int = runtime.readTotalPaperClosedTradesCount()

    fun closePaperPosition(positionId: String) = runtime.closePaperPosition(positionId)

    fun resetPaperAccount() = runtime.resetPaperAccount()

    fun setBotMaxConcurrentPositions(value: Int) = runtime.setBotMaxConcurrentPositions(value)

    fun setBotMaxOpenPositionsPerRule(value: Int) = runtime.setBotMaxOpenPositionsPerRule(value)

    fun setBotDisableDca(disabled: Boolean) = runtime.setBotDisableDca(disabled)

    fun clearPaperBotSkipLog() = runtime.clearPaperBotSkipLog()

    fun clearResolvedOutcomes() = runtime.clearResolvedOutcomes()

    fun compileRuleFromPrompt(prompt: String) {
        viewModelScope.launch {
            _compilerError.value = null
            when (val result = ruleCompiler.compilePrompt(prompt)) {
                is RuleCompileResult.Success -> {
                    _compiledDraftRule.value = result
                    _compilerError.value = null
                }
                is RuleCompileResult.Failure -> {
                    _compiledDraftRule.value = null
                    _compilerError.value = result.reason
                }
            }
        }
    }

    fun loadDraftRuleFromJson(rawJson: String) {
        ruleCompiler.clearLastError()
        when (val result = ruleCompiler.parseAndValidateRuleJson(rawJson, CompilerBackendMode.DETERMINISTIC_FALLBACK)) {
            is RuleCompileResult.Success -> {
                _compiledDraftRule.value = result
                _compilerError.value = null
            }
            is RuleCompileResult.Failure -> {
                _compiledDraftRule.value = null
                _compilerError.value = result.reason
            }
        }
    }

    fun confirmSaveCompiledRule() {
        val draft = _compiledDraftRule.value ?: return
        runtime.upsertRule(draft.rule)
        _compiledDraftRule.value = null
        _compilerError.value = null
        ruleCompiler.clearLastError()
    }

    fun discardCompiledRule() {
        _compiledDraftRule.value = null
        _compilerError.value = null
        ruleCompiler.clearLastError()
    }

    fun setMlHarvestEnabled(enabled: Boolean) = runtime.setMlHarvestEnabled(enabled)

    fun setMlHarvest5m(enabled: Boolean) = runtime.setMlHarvest5m(enabled)

    fun setMlHarvest30m(enabled: Boolean) = runtime.setMlHarvest30m(enabled)

    fun setMlHarvestEnsureBtcContext(enabled: Boolean) =
        runtime.setMlHarvestEnsureBtcContext(enabled)

    fun sealMlHarvestPartialSnapshot(onComplete: (Result<MlHarvestArchiveInfo>) -> Unit = {}) =
        runtime.sealMlHarvestPartialSnapshot(onComplete)

    fun exportMlHarvestArchiveToStream(archiveFile: File, outputStream: OutputStream): Result<Int> =
        runtime.exportMlHarvestArchiveToStream(archiveFile, outputStream)

    fun deleteMlHarvestArchive(archiveFile: File) = runtime.deleteMlHarvestArchive(archiveFile)

    override fun onCleared() {
        super.onCleared()
        detailExtraJob?.cancel()
        runtime.onUiDetached()
    }
}
