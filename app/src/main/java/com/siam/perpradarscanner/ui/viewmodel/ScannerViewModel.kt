package com.siam.perpradarscanner.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.siam.perpradarscanner.data.engine.FlowConsensusEngine
import com.siam.perpradarscanner.data.engine.OiFlowRegimeEngine
import com.siam.perpradarscanner.data.engine.OrderFlowWyckoffEngine
import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.engine.SmpeEngine
import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.engine.UniverseResolver
import com.siam.perpradarscanner.data.engine.ValtEngine
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.ExchangeSymbolInfo
import com.siam.perpradarscanner.data.model.LimiterState
import com.siam.perpradarscanner.data.model.RateLimitTelemetry
import com.siam.perpradarscanner.data.model.ScanCadence
import com.siam.perpradarscanner.data.model.ScannerFilter
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.SortColumn
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import com.siam.perpradarscanner.data.model.SymbolDetailExtra
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.SymbolWindowHistory
import com.siam.perpradarscanner.data.model.Ticker24hrResponse
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.UniversePreset
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.WsConnectionState
import com.siam.perpradarscanner.data.alert.SignalAlertNotifier
import com.siam.perpradarscanner.data.ml.MlHarvestArchiveInfo
import com.siam.perpradarscanner.data.ml.MlHarvestMetaEvent
import com.siam.perpradarscanner.data.ml.MlHarvestMetaEventType
import com.siam.perpradarscanner.data.ml.MlHarvestRowInput
import com.siam.perpradarscanner.data.ml.MlHarvestStatusSnapshot
import com.siam.perpradarscanner.data.ml.MlHarvestStore
import com.siam.perpradarscanner.data.network.BinanceFuturesClient
import com.siam.perpradarscanner.data.network.BinanceMarkPriceWsClient
import com.siam.perpradarscanner.data.network.MarketWsBatch
import com.siam.perpradarscanner.data.network.MarkPriceWsTick
import com.siam.perpradarscanner.data.network.MiniTickerWsTick
import com.siam.perpradarscanner.data.network.ScanCycleTelemetryCache
import com.siam.perpradarscanner.data.pref.ScannerPreferences
import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BulkTrajectoryExportResult
import com.siam.perpradarscanner.data.rule.CompilerBackendMode
import com.siam.perpradarscanner.data.rule.LiteRtRuleCompiler
import com.siam.perpradarscanner.data.rule.MarketContextSnapshot
import com.siam.perpradarscanner.data.rule.MultiTimeframeScheduler
import com.siam.perpradarscanner.data.rule.PaperBotAccountEpoch
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotPosition
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
import com.siam.perpradarscanner.data.rule.RuleCompileResult
import com.siam.perpradarscanner.data.rule.RuleCompilerStatus
import com.siam.perpradarscanner.data.rule.RuleEvaluationTrace
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.data.rule.RuleSkipStats
import com.siam.perpradarscanner.data.rule.RuleSkipTracker
import com.siam.perpradarscanner.data.rule.RuleStore
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryHistoryBuffer
import com.siam.perpradarscanner.data.rule.TelemetryRule
import com.siam.perpradarscanner.data.rule.TrackedOutcomeEvent
import com.siam.perpradarscanner.service.ScannerForegroundService
import com.siam.perpradarscanner.telemetry.TelemetryProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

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

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val SESSION_STALE_MS = 15 * 60_000L
        private const val MAX_TRANSITION_LOG = 100
        private const val MAX_CHART_KLINES = 50

        internal fun applyPriceTickToRow(
            existingRow: ScannerRowState,
            newPrice: Double,
            newQuoteVolume24h: Double = 0.0
        ): ScannerRowState? {
            val priceChanged = newPrice > 0.0 && existingRow.livePrice != newPrice
            if (!priceChanged) return null

            val updatedCard7 = if (existingRow.activeCandleOpen > 0.0) {
                val newDeltaPct = ((newPrice - existingRow.activeCandleOpen) / existingRow.activeCandleOpen) * 100.0
                existingRow.card7.copy(priceDeltaPct = newDeltaPct)
            } else {
                existingRow.card7
            }
            val updatedVol = if (newQuoteVolume24h > 0.0) newQuoteVolume24h else existingRow.quoteVolume24h
            val updatedKlines = if (existingRow.recentKlines.isNotEmpty()) {
                val last = existingRow.recentKlines.last()
                val updatedLast = last.copy(
                    close = newPrice,
                    high = maxOf(last.high, newPrice),
                    low = minOf(last.low, newPrice)
                )
                existingRow.recentKlines.dropLast(1) + updatedLast
            } else {
                existingRow.recentKlines
            }
            return existingRow.copy(
                livePrice = newPrice,
                quoteVolume24h = updatedVol,
                card7 = updatedCard7,
                recentKlines = updatedKlines
            )
        }
    }

    private val prefs = ScannerPreferences(application)
    private val alertNotifier = SignalAlertNotifier(application)
    private val client = BinanceFuturesClient()
    private val rateLimiter = client.rateLimiter
    private val wsClient = BinanceMarkPriceWsClient(scope = viewModelScope)
    private val sessions = ConcurrentHashMap<Pair<String, String>, SymbolSession>()
    private val symbolWindowHistories = ConcurrentHashMap<String, SymbolWindowHistory>()
    private val rowCache = ConcurrentHashMap<Pair<String, String>, ScannerRowState>()
    private val lastBgScanCompletedAtMs = ConcurrentHashMap<String, Long>()
    private val latestWsTicks = ConcurrentHashMap<String, MarkPriceWsTick>()
    private val latestLastPrices = ConcurrentHashMap<String, Double>()
    private val hysteresisTracker = StageHysteresisTracker()
    private val alertTracker = SignalAlertNotifier.TransitionAlertTracker()
    private val telemetryHistoryBuffer = TelemetryHistoryBuffer()
    private val ruleEvaluator = RuleEvaluator()
    private val ruleSkipTracker = RuleSkipTracker()
    private val ruleStore = RuleStore(application)
    private val ruleEventRecorder = RuleEventRecorder(application)
    private val paperBotEngine = PaperBotEngine(application, client.exchangeInfoCache)
    private val ruleCompiler = LiteRtRuleCompiler(application)
    private val mlHarvestStore = MlHarvestStore(
        baseDir = File(application.filesDir, "ml_harvest"),
        appVersion = resolveAppVersion(application)
    )

    private var scanJob: Job? = null
    private var detailExtraJob: Job? = null
    @Volatile
    private var lastLoggedLimiterState: LimiterState = LimiterState.NORMAL

    val rules: StateFlow<List<TelemetryRule>> = ruleStore.rules
    private val _ruleSkipStats = MutableStateFlow<Map<String, RuleSkipStats>>(emptyMap())
    val ruleSkipStats: StateFlow<Map<String, RuleSkipStats>> = _ruleSkipStats.asStateFlow()
    val recordedEvents: StateFlow<List<RecordedRuleEvent>> = ruleEventRecorder.recordedEvents
    val trackedOutcomes: StateFlow<List<TrackedOutcomeEvent>> = ruleEventRecorder.trackedOutcomes
    val evaluationTraces: StateFlow<List<RuleEvaluationTrace>> = ruleEventRecorder.evaluationTraces
    val openPaperPositions: StateFlow<List<PaperBotPosition>> = paperBotEngine.openPositions
    val closedPaperPositions: StateFlow<List<PaperBotPosition>> = paperBotEngine.closedPositions
    val paperEquityUsd: StateFlow<Double> = paperBotEngine.virtualEquityUsd
    val paperAccountEpoch: StateFlow<PaperBotAccountEpoch> = paperBotEngine.accountEpoch
    val paperBotLastSkipReason: StateFlow<String?> = paperBotEngine.lastSkipReason
    val compilerStatus: StateFlow<RuleCompilerStatus> = ruleCompiler.status
    private val _mlHarvestStatus = MutableStateFlow(mlHarvestStore.statusSnapshot())
    val mlHarvestStatus: StateFlow<MlHarvestStatusSnapshot> = _mlHarvestStatus.asStateFlow()

    private val _compiledDraftRule = MutableStateFlow<RuleCompileResult.Success?>(null)
    val compiledDraftRule: StateFlow<RuleCompileResult.Success?> = _compiledDraftRule.asStateFlow()

    private val _compilerError = MutableStateFlow<String?>(null)
    val compilerError: StateFlow<String?> = _compilerError.asStateFlow()

    private val _uiState = MutableStateFlow(
        run {
            val supported = Timeframe.entries.map { it.apiValue }
            val initialTf = prefs.getTimeframe().let { tf ->
                supported.firstOrNull { it.equals(tf, ignoreCase = true) } ?: Timeframe.TF_5M.apiValue
            }
            val initialActiveTfs = MultiTimeframeScheduler.computeActiveTimeframes(
                uiTimeframe = initialTf,
                rules = ruleStore.rules.value,
                openPositions = paperBotEngine.openPositions.value,
                trackedOutcomes = ruleEventRecorder.trackedOutcomes.value,
                harvestTimeframes = MultiTimeframeScheduler.computeHarvestTimeframes(mlHarvestStore.getConfig())
            )
            ScannerUiState(
                timeframe = initialTf,
                activeScanTimeframes = initialActiveTfs,
                preset = prefs.getPreset(),
                cadence = prefs.getCadence(),
                pinnedSymbols = prefs.getPinnedSymbols(),
                targetVolPct = prefs.getTargetVolPct(initialTf),
                valtMoveMode = prefs.getValtMoveMode(),
                alertsEnabled = prefs.isAlertsEnabled(),
                cleanSignalsOnly = prefs.getCleanSignalsOnly(),
                bgScanEnabled = prefs.isBgScanEnabled(),
                botMaxConcurrentPositions = prefs.getBotMaxConcurrentPositions(),
                botMaxOpenPositionsPerRule = prefs.getBotMaxOpenPositionsPerRule(),
                botDisableDca = prefs.isBotDisableDca()
            )
        }
    )
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    init {
        paperBotEngine.maxConcurrentPositions = _uiState.value.botMaxConcurrentPositions
        paperBotEngine.maxOpenPositionsPerRule = _uiState.value.botMaxOpenPositionsPerRule
        paperBotEngine.disableDca = _uiState.value.botDisableDca
        TelemetryProvider.registerLiveInstances(
            ruleStore = ruleStore,
            ruleEventRecorder = ruleEventRecorder,
            paperBotEngine = paperBotEngine
        )
        alertNotifier.ensureChannel()
        observeRateLimiter()
        observeWebSocketPrices()
        observeForegroundServiceState()
        observeActiveTimeframeDrivers()
        if (mlHarvestStore.getConfig().enabled) {
            viewModelScope.launch(Dispatchers.IO) {
                val snapshot = mlHarvestStore.catchUpAndSealCompletedDays()
                _mlHarvestStatus.value = snapshot
            }
        }
        wsClient.start()
        startCadenceTimerLoop()
        if (_uiState.value.bgScanEnabled) {
            val started = ScannerForegroundService.startOrUpdate(
                context = getApplication(),
                timeframe = _uiState.value.timeframe,
                cadenceLabel = _uiState.value.cadence.label,
                activeTimeframes = _uiState.value.activeScanTimeframes
            )
            if (!started) {
                prefs.setBgScanEnabled(false)
                _uiState.update { it.copy(bgScanEnabled = false) }
            }
        }
        triggerScanNow()
    }

    private fun resolveAppVersion(application: Application): String =
        runCatching {
            @Suppress("DEPRECATION")
            val info = application.packageManager.getPackageInfo(application.packageName, 0)
            info.versionName ?: "1.0"
        }.getOrElse { "1.0" }

    private fun observeActiveTimeframeDrivers() {
        viewModelScope.launch {
            combine(
                ruleStore.rules,
                paperBotEngine.openPositions,
                ruleEventRecorder.trackedOutcomes,
                _mlHarvestStatus
            ) { currentRules, openPos, outcomes, harvestSnap ->
                Quad(currentRules, openPos, outcomes, MultiTimeframeScheduler.computeHarvestTimeframes(harvestSnap.config))
            }.collect { (currentRules, openPos, outcomes, harvestTfs) ->
                val uiStateSnapshot = _uiState.value
                val updatedActiveTfs = MultiTimeframeScheduler.computeActiveTimeframes(
                    uiTimeframe = uiStateSnapshot.timeframe,
                    rules = currentRules,
                    openPositions = openPos,
                    trackedOutcomes = outcomes,
                    harvestTimeframes = harvestTfs
                )
                if (updatedActiveTfs != uiStateSnapshot.activeScanTimeframes) {
                    _uiState.update { state ->
                        val nextActive = MultiTimeframeScheduler.computeActiveTimeframes(
                            uiTimeframe = state.timeframe,
                            rules = currentRules,
                            openPositions = openPos,
                            trackedOutcomes = outcomes,
                            harvestTimeframes = harvestTfs
                        )
                        state.copy(activeScanTimeframes = nextActive)
                    }
                    if (_uiState.value.bgScanEnabled) {
                        val latest = _uiState.value
                        ScannerForegroundService.startOrUpdate(
                            context = getApplication(),
                            timeframe = latest.timeframe,
                            cadenceLabel = latest.cadence.label,
                            activeTimeframes = latest.activeScanTimeframes
                        )
                    }
                }
            }
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun observeForegroundServiceState() {
        viewModelScope.launch {
            ScannerForegroundService.isRunning.collect { running ->
                if (!running && !prefs.isBgScanEnabled() && _uiState.value.bgScanEnabled) {
                    _uiState.update { it.copy(bgScanEnabled = false) }
                }
            }
        }
    }

    private fun observeWebSocketPrices() {
        viewModelScope.launch {
            wsClient.connectionState.collect { wsState ->
                _uiState.update { it.copy(wsState = wsState) }
            }
        }
        viewModelScope.launch {
            wsClient.marketBatchFlow.collect { batch ->
                when (batch) {
                    is MarketWsBatch.MarkPrices -> applyLiveMarkPriceTicks(batch.ticks)
                    is MarketWsBatch.MiniTickers -> applyLiveMiniTickerTicks(batch.ticks)
                }
            }
        }
    }

    private fun applyLiveMarkPriceTicks(ticks: List<MarkPriceWsTick>) {
        val updatedSymbols = HashSet<String>()
        val dueOutcomePrices = ArrayList<Pair<String, Double>>()
        val openBotUpdates = ArrayList<Triple<String, Double, MarkPriceWsTick>>()
        val nowMs = System.currentTimeMillis()
        for (tick in ticks) {
            val hasOpenBot = paperBotEngine.hasOpenPosition(tick.symbol)
            val hasPendingOutcome = ruleEventRecorder.hasPendingOutcome(tick.symbol)
            val hasSymbolCache = hasCachedSymbol(tick.symbol)
            if (!hasSymbolCache &&
                !hasOpenBot &&
                !hasPendingOutcome
            ) {
                continue
            }
            latestWsTicks[tick.symbol] = tick
            val effectivePrice = latestLastPrices[tick.symbol]?.takeIf { it > 0.0 } ?: tick.markPrice
            val premiumResp = tick.toPremiumIndexResponse()
            for ((key, session) in sessions) {
                if (key.first == tick.symbol) {
                    session.livePrice = effectivePrice
                    session.premiumIndex = premiumResp
                }
            }
            if (effectivePrice > 0.0 && hasPendingOutcome) {
                dueOutcomePrices.add(tick.symbol to effectivePrice)
            }
            if (effectivePrice > 0.0 && hasOpenBot) {
                openBotUpdates.add(Triple(tick.symbol, effectivePrice, tick))
            }
            if (updateCachedRowPrice(tick.symbol, effectivePrice)) {
                updatedSymbols.add(tick.symbol)
            }
        }
        if (dueOutcomePrices.isNotEmpty() || openBotUpdates.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                for ((sym, price) in dueOutcomePrices) {
                    ruleEventRecorder.onLivePriceTick(sym, price, nowMs)
                }
                for ((sym, price, tick) in openBotUpdates) {
                    paperBotEngine.onLivePriceTick(
                        symbol = sym,
                        livePrice = price,
                        nowMs = nowMs,
                        lastFundingRate = tick.lastFundingRate,
                        nextFundingTimeMs = tick.nextFundingTimeMs
                    )
                }
            }
        }
        if (updatedSymbols.isNotEmpty()) {
            emitInPlacePriceUpdates(updatedSymbols)
        }
    }

    private fun applyLiveMiniTickerTicks(ticks: List<MiniTickerWsTick>) {
        val updatedSymbols = HashSet<String>()
        val dueOutcomePrices = ArrayList<Pair<String, Double>>()
        val openBotPrices = ArrayList<Pair<String, Double>>()
        val nowMs = System.currentTimeMillis()
        for (tick in ticks) {
            val hasOpenBot = paperBotEngine.hasOpenPosition(tick.symbol)
            val hasPendingOutcome = ruleEventRecorder.hasPendingOutcome(tick.symbol)
            val hasSymbolCache = hasCachedSymbol(tick.symbol)
            if (!hasSymbolCache &&
                !hasOpenBot &&
                !hasPendingOutcome
            ) {
                continue
            }
            latestLastPrices[tick.symbol] = tick.lastPrice
            for ((key, session) in sessions) {
                if (key.first == tick.symbol) {
                    session.livePrice = tick.lastPrice
                    if (tick.quoteVolume24h > 0.0) {
                        session.quoteVolume24h = tick.quoteVolume24h
                    }
                }
            }
            if (tick.lastPrice > 0.0 && hasPendingOutcome) {
                dueOutcomePrices.add(tick.symbol to tick.lastPrice)
            }
            if (tick.lastPrice > 0.0 && hasOpenBot) {
                openBotPrices.add(tick.symbol to tick.lastPrice)
            }
            if (updateCachedRowPrice(tick.symbol, tick.lastPrice, tick.quoteVolume24h)) {
                updatedSymbols.add(tick.symbol)
            }
        }
        if (dueOutcomePrices.isNotEmpty() || openBotPrices.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                for ((sym, price) in dueOutcomePrices) {
                    ruleEventRecorder.onLivePriceTick(sym, price, nowMs)
                }
                for ((sym, price) in openBotPrices) {
                    val (fundingRate, nextFundingTimeMs) = resolveFundingContext(sym)
                    paperBotEngine.onLivePriceTick(
                        symbol = sym,
                        livePrice = price,
                        nowMs = nowMs,
                        lastFundingRate = fundingRate,
                        nextFundingTimeMs = nextFundingTimeMs
                    )
                }
            }
        }
        if (updatedSymbols.isNotEmpty()) {
            emitInPlacePriceUpdates(updatedSymbols)
        }
    }

    private fun hasCachedSymbol(symbol: String): Boolean =
        rowCache.keys.any { it.first == symbol } || sessions.keys.any { it.first == symbol }

    private fun resolveFundingContext(symbol: String): Pair<Double?, Long?> {
        val wsTick = latestWsTicks[symbol]
        if (wsTick != null) {
            return wsTick.lastFundingRate to wsTick.nextFundingTimeMs
        }
        val uiTf = _uiState.value.timeframe
        val prem = sessions[symbol to uiTf]?.premiumIndex
            ?: sessions.entries.firstOrNull { it.key.first == symbol && it.value.premiumIndex != null }?.value?.premiumIndex
        if (prem != null && prem.nextFundingTime > 0L) {
            val rate = prem.lastFundingRate.toDoubleOrNull()?.takeIf { it.isFinite() }
            return rate to prem.nextFundingTime
        }
        return null to null
    }

    private fun updateCachedRowPrice(
        symbol: String,
        newPrice: Double,
        newQuoteVolume24h: Double = 0.0
    ): Boolean {
        val uiTf = _uiState.value.timeframe
        var uiRowUpdated = false
        for ((key, existingRow) in rowCache) {
            if (key.first != symbol) continue
            val updatedRow = applyPriceTickToRow(
                existingRow = existingRow,
                newPrice = newPrice,
                newQuoteVolume24h = newQuoteVolume24h
            ) ?: continue
            rowCache[key] = updatedRow
            if (key.second.equals(uiTf, ignoreCase = true)) {
                uiRowUpdated = true
            }
        }
        return uiRowUpdated
    }

    private fun emitInPlacePriceUpdates(updatedSymbols: Set<String>) {
        _uiState.update { state ->
            val tf = state.timeframe
            val updatedAll = state.allRows.map { row ->
                if (row.symbol in updatedSymbols) rowCache[row.symbol to tf] ?: row else row
            }
            val mappedFiltered = state.filteredRows.map { row ->
                if (row.symbol in updatedSymbols) rowCache[row.symbol to tf] ?: row else row
            }
            val updatedFiltered = if (state.sortColumn == SortColumn.PRICE) {
                sortRows(mappedFiltered, SortColumn.PRICE, state.sortAscending)
            } else {
                mappedFiltered
            }
            val updatedBullSpotlights = state.earlyBullSpotlights.map { row ->
                if (row.symbol in updatedSymbols) rowCache[row.symbol to tf] ?: row else row
            }
            val updatedBearSpotlights = state.earlyBearSpotlights.map { row ->
                if (row.symbol in updatedSymbols) rowCache[row.symbol to tf] ?: row else row
            }
            state.copy(
                allRows = updatedAll,
                filteredRows = updatedFiltered,
                earlyBullSpotlights = updatedBullSpotlights,
                earlyBearSpotlights = updatedBearSpotlights
            )
        }
    }

    private fun observeRateLimiter() {
        viewModelScope.launch {
            rateLimiter.telemetry.collect { telemetry ->
                val prev = lastLoggedLimiterState
                if (telemetry.state != prev) {
                    lastLoggedLimiterState = telemetry.state
                    if (telemetry.state != LimiterState.NORMAL && mlHarvestStore.getConfig().enabled) {
                        val nowMs = System.currentTimeMillis()
                        val utcDate = Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()
                        val detail = "state=${telemetry.state.name}, usedWeight=${telemetry.usedWeight1m}, http=${telemetry.lastHttpCode ?: "-"}"
                        viewModelScope.launch(Dispatchers.IO) {
                            _mlHarvestStatus.value = mlHarvestStore.logMetaEvents(
                                listOf(
                                    MlHarvestMetaEvent(
                                        tsMs = nowMs,
                                        utcDate = utcDate,
                                        eventType = MlHarvestMetaEventType.RATE_LIMIT_STATE,
                                        detail = detail
                                    )
                                )
                            )
                        }
                    }
                }
                val remainingSec = computePauseRemainingSec(telemetry)
                _uiState.update { state ->
                    state.copy(
                        rateLimit = telemetry,
                        rateLimitCountdownSec = remainingSec
                    )
                }
            }
        }
    }

    private fun startCadenceTimerLoop() {
        viewModelScope.launch {
            while (true) {
                delay(1_000L)
                rateLimiter.checkAndResetRolloverIfElapsed()
                val telemetry = rateLimiter.telemetry.value
                val pauseSec = computePauseRemainingSec(telemetry)
                val current = _uiState.value

                val nextCountdown = if (!current.isScanning &&
                    current.cadence != ScanCadence.MANUAL &&
                    pauseSec == 0
                ) {
                    if (current.nextScanCountdownSec <= 1) {
                        triggerScanNow()
                        current.cadence.seconds
                    } else {
                        current.nextScanCountdownSec - 1
                    }
                } else {
                    current.nextScanCountdownSec
                }

                _uiState.update { state ->
                    state.copy(
                        rateLimit = telemetry,
                        rateLimitCountdownSec = pauseSec,
                        nextScanCountdownSec = nextCountdown
                    )
                }
            }
        }
    }

    private fun computePauseRemainingSec(telemetry: RateLimitTelemetry): Int {
        if (telemetry.state != LimiterState.GLOBAL_PAUSE && telemetry.state != LimiterState.BACKOFF) {
            return 0
        }
        val diffMs = telemetry.pauseUntilMs - System.currentTimeMillis()
        return if (diffMs <= 0L) 0 else ((diffMs + 999L) / 1_000L).toInt()
    }

    fun triggerScanNow() {
        if (scanJob?.isActive == true) return
        val tl = rateLimiter.telemetry.value
        if ((tl.state == LimiterState.GLOBAL_PAUSE || tl.state == LimiterState.BACKOFF) &&
            System.currentTimeMillis() < tl.pauseUntilMs
        ) {
            return
        }
        launchScanCycle()
    }

    fun selectTimeframe(newTimeframe: String) {
        val supported = Timeframe.entries.map { it.apiValue }
        val canonicalTf = supported.firstOrNull { it.equals(newTimeframe, ignoreCase = true) } ?: return
        if (_uiState.value.timeframe == canonicalTf) return

        prefs.setTimeframe(canonicalTf)
        scanJob?.cancel()

        val warmRows = rowCache.entries
            .filter { it.key.second.equals(canonicalTf, ignoreCase = true) }
            .map { it.value }
        val updatedActiveTfs = MultiTimeframeScheduler.computeActiveTimeframes(
            uiTimeframe = canonicalTf,
            rules = ruleStore.rules.value,
            openPositions = paperBotEngine.openPositions.value,
            trackedOutcomes = ruleEventRecorder.trackedOutcomes.value,
            harvestTimeframes = MultiTimeframeScheduler.computeHarvestTimeframes(mlHarvestStore.getConfig())
        )

        _uiState.update { state ->
            recomputeDerivedLists(
                state.copy(
                    timeframe = canonicalTf,
                    activeScanTimeframes = updatedActiveTfs,
                    targetVolPct = prefs.getTargetVolPct(canonicalTf),
                    isScanning = false,
                    scanProgressCompleted = 0,
                    scanProgressTotal = 0,
                    allRows = warmRows
                )
            )
        }
        if (_uiState.value.bgScanEnabled) {
            ScannerForegroundService.startOrUpdate(
                context = getApplication(),
                timeframe = canonicalTf,
                cadenceLabel = _uiState.value.cadence.label,
                activeTimeframes = updatedActiveTfs
            )
        }
        launchScanCycle()
    }

    fun setUniverseSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isUniverseSheetOpen = open) }
    }

    fun setSortSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isSortSheetOpen = open) }
    }

    fun selectPreset(preset: UniversePreset) {
        if (_uiState.value.preset == preset) {
            _uiState.update { it.copy(isUniverseSheetOpen = false) }
            return
        }
        prefs.setPreset(preset)
        scanJob?.cancel()
        _uiState.update { state ->
            state.copy(
                preset = preset,
                isUniverseSheetOpen = false,
                isScanning = false
            )
        }
        launchScanCycle()
    }

    fun selectCadence(cadence: ScanCadence) {
        prefs.setCadence(cadence)
        _uiState.update { state ->
            state.copy(
                cadence = cadence,
                nextScanCountdownSec = if (cadence == ScanCadence.MANUAL) 0 else cadence.seconds
            )
        }
        if (_uiState.value.bgScanEnabled) {
            val latest = _uiState.value
            ScannerForegroundService.startOrUpdate(
                context = getApplication(),
                timeframe = latest.timeframe,
                cadenceLabel = cadence.label,
                activeTimeframes = latest.activeScanTimeframes
            )
        }
    }

    fun toggleAlertsEnabled() {
        val next = !_uiState.value.alertsEnabled
        prefs.setAlertsEnabled(next)
        _uiState.update { it.copy(alertsEnabled = next) }
    }

    fun toggleCleanSignalsOnly() {
        val next = !_uiState.value.cleanSignalsOnly
        prefs.setCleanSignalsOnly(next)
        _uiState.update { it.copy(cleanSignalsOnly = next) }
    }

    fun toggleBgScanEnabled() {
        setBgScanEnabled(!_uiState.value.bgScanEnabled)
    }

    fun setBgScanEnabled(enabled: Boolean) {
        if (enabled) {
            val state = _uiState.value
            val started = ScannerForegroundService.startOrUpdate(
                context = getApplication(),
                timeframe = state.timeframe,
                cadenceLabel = state.cadence.label,
                activeTimeframes = state.activeScanTimeframes
            )
            prefs.setBgScanEnabled(started)
            _uiState.update { it.copy(bgScanEnabled = started) }
        } else {
            prefs.setBgScanEnabled(false)
            ScannerForegroundService.stop(getApplication())
            _uiState.update { it.copy(bgScanEnabled = false) }
        }
    }

    fun selectFilter(filter: ScannerFilter) {
        _uiState.update { state ->
            val next = state.copy(selectedFilter = filter)
            recomputeDerivedLists(next)
        }
    }

    fun toggleSort(column: SortColumn) {
        _uiState.update { state ->
            val ascending = if (state.sortColumn == column) {
                !state.sortAscending
            } else {
                when (column) {
                    SortColumn.SYMBOL -> true
                    else -> false
                }
            }
            val next = state.copy(sortColumn = column, sortAscending = ascending)
            recomputeDerivedLists(next)
        }
    }

    fun selectSortFromSheet(column: SortColumn) {
        _uiState.update { state ->
            val ascending = if (state.sortColumn == column) {
                !state.sortAscending
            } else {
                when (column) {
                    SortColumn.SYMBOL -> true
                    else -> false
                }
            }
            val next = state.copy(
                sortColumn = column,
                sortAscending = ascending,
                isSortSheetOpen = false
            )
            recomputeDerivedLists(next)
        }
    }

    fun updateTargetVolPct(timeframe: String, value: Double) {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        val clamped = value.coerceIn(ValtEngine.MIN_TARGET_VOL_PCT, ValtEngine.MAX_TARGET_VOL_PCT)
        prefs.setTargetVolPct(canonicalTf, clamped)
        recomputeAllRowsValt(
            targetVolPct = if (_uiState.value.timeframe.equals(canonicalTf, ignoreCase = true)) clamped else _uiState.value.targetVolPct,
            moveMode = _uiState.value.valtMoveMode
        )
    }

    fun resetTargetVolPct(timeframe: String) {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        prefs.resetTargetVolPct(canonicalTf)
        val restoredDefault = prefs.getTargetVolPct(canonicalTf)
        recomputeAllRowsValt(
            targetVolPct = if (_uiState.value.timeframe.equals(canonicalTf, ignoreCase = true)) restoredDefault else _uiState.value.targetVolPct,
            moveMode = _uiState.value.valtMoveMode
        )
    }

    fun selectValtMoveMode(mode: ValtMoveMode) {
        if (_uiState.value.valtMoveMode == mode) return
        prefs.setValtMoveMode(mode)
        recomputeAllRowsValt(
            targetVolPct = _uiState.value.targetVolPct,
            moveMode = mode
        )
    }

    private fun recomputeRowValt(
        existing: ScannerRowState,
        targetVolPct: Double,
        moveMode: ValtMoveMode
    ): ScannerRowState {
        val session = sessions[existing.symbol to existing.timeframe]
        val newValt = if (session != null && session.klines.isNotEmpty()) {
            ValtEngine.evaluate(
                session = session,
                timeframe = existing.timeframe,
                targetVolPct = targetVolPct,
                moveMode = moveMode
            )
        } else {
            val spec = ValtEngine.defaultSpecForTimeframe(existing.timeframe)
            val safeTarget = targetVolPct.coerceIn(ValtEngine.MIN_TARGET_VOL_PCT, ValtEngine.MAX_TARGET_VOL_PCT)
            val newScale = (existing.valtState.rawIntensityYardstick / safeTarget).coerceIn(0.0, 1.0)
            existing.valtState.copy(
                moveMode = moveMode,
                targetVolPct = safeTarget,
                highIntensityPct = spec.highIntensityPct,
                volScaleFactor = newScale,
                isDeadMarket = newScale < 1.0,
                isHighIntensity = existing.valtState.rawIntensityYardstick >= spec.highIntensityPct
            )
        }

        val newFlags = ScannerEvaluator.computeWarningFlags(
            card6 = existing.card6,
            card7 = existing.card7,
            card8 = existing.card8,
            stageOverride = existing.confirmedStage,
            valtState = newValt
        )
        val newCleanBull = ScannerEvaluator.evaluateCleanEarlyBull(
            confirmedStage = existing.confirmedStage,
            card6 = existing.card6,
            card7 = existing.card7,
            card8 = existing.card8,
            warningFlags = newFlags,
            valtState = newValt,
            timeframe = existing.timeframe
        )
        val newCleanBear = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = existing.confirmedStage,
            card6 = existing.card6,
            card7 = existing.card7,
            card8 = existing.card8,
            warningFlags = newFlags,
            valtState = newValt,
            timeframe = existing.timeframe,
            confirmedBearSubStage = existing.confirmedBearSubStage
        )
        val newIsAPlusLong = ScannerEvaluator.evaluateAPlusLongSignal(
            confirmedStage = existing.confirmedStage,
            card6 = existing.card6,
            card7 = existing.card7,
            card8 = existing.card8,
            warningFlags = newFlags,
            valtState = newValt
        )
        val newIsAPlusShort = ScannerEvaluator.evaluateAPlusShortSignal(
            confirmedStage = existing.confirmedStage,
            confirmedBearSubStage = existing.confirmedBearSubStage,
            card6 = existing.card6,
            card7 = existing.card7,
            card8 = existing.card8,
            warningFlags = newFlags,
            valtState = newValt
        )
        return existing.copy(
            valtState = newValt,
            warningFlags = newFlags,
            cleanBullChecklist = newCleanBull,
            cleanBearChecklist = newCleanBear,
            isAPlusLongSignal = newIsAPlusLong,
            isAPlusShortSignal = newIsAPlusShort
        )
    }

    private fun recomputeAllRowsValt(targetVolPct: Double, moveMode: ValtMoveMode) {
        // Keep cached background TF rows aligned with updated VALT moveMode / per-TF target settings
        for ((key, existing) in rowCache) {
            if (!key.second.equals(_uiState.value.timeframe, ignoreCase = true)) {
                val tfTarget = prefs.getTargetVolPct(existing.timeframe)
                rowCache[key] = recomputeRowValt(existing, tfTarget, moveMode)
            }
        }
        _uiState.update { state ->
            val updatedRows = state.allRows.map { existing ->
                val updated = recomputeRowValt(existing, targetVolPct, moveMode)
                rowCache[existing.symbol to existing.timeframe] = updated
                updated
            }
            recomputeDerivedLists(
                state.copy(
                    targetVolPct = targetVolPct,
                    valtMoveMode = moveMode,
                    allRows = updatedRows
                )
            )
        }
    }

    fun togglePinSymbol(symbol: String) {
        val currentPinned = _uiState.value.pinnedSymbols
        val updatedPinned = if (symbol in currentPinned) {
            currentPinned - symbol
        } else {
            currentPinned + symbol
        }
        prefs.setPinnedSymbols(updatedPinned)

        for ((key, existing) in rowCache) {
            if (key.first == symbol) {
                rowCache[key] = existing.copy(isPinned = symbol in updatedPinned)
            }
        }

        _uiState.update { state ->
            val updatedRows = state.allRows.map { row ->
                if (row.symbol == symbol) row.copy(isPinned = symbol in updatedPinned) else row
            }
            val next = state.copy(
                pinnedSymbols = updatedPinned,
                allRows = updatedRows
            )
            recomputeDerivedLists(next)
        }
    }

    fun pinSymbolFromDialog(symbol: String) {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return
        val currentPinned = _uiState.value.pinnedSymbols
        if (clean !in currentPinned) {
            val updatedPinned = currentPinned + clean
            prefs.setPinnedSymbols(updatedPinned)
            for ((key, existing) in rowCache) {
                if (key.first == clean) {
                    rowCache[key] = existing.copy(isPinned = true)
                }
            }
            _uiState.update { state ->
                val updatedRows = state.allRows.map { row ->
                    if (row.symbol == clean) row.copy(isPinned = true) else row
                }
                recomputeDerivedLists(
                    state.copy(
                        pinnedSymbols = updatedPinned,
                        allRows = updatedRows,
                        isPinDialogOpen = false
                    )
                )
            }
            if (scanJob?.isActive != true) {
                launchScanCycle()
            }
        } else {
            _uiState.update { it.copy(isPinDialogOpen = false) }
        }
    }

    fun setPinDialogOpen(open: Boolean) {
        _uiState.update { it.copy(isPinDialogOpen = open) }
        if (open && _uiState.value.availableSymbols.isEmpty()) {
            viewModelScope.launch {
                runCatching { client.getPerpetualUsdtSymbols() }
                    .onSuccess { symbols ->
                        _uiState.update { it.copy(availableSymbols = symbols) }
                    }
            }
        }
    }

    fun toggleTransitionLogExpanded() {
        _uiState.update { it.copy(isTransitionLogExpanded = !it.isTransitionLogExpanded) }
    }

    fun clearTransitionLog() {
        _uiState.update { it.copy(transitionLog = emptyList()) }
    }

    fun openSymbolDetail(symbol: String) {
        _uiState.update {
            it.copy(
                selectedSymbolForDetail = symbol,
                detailExtra = null,
                isDetailExtraLoading = true
            )
        }
        detailExtraJob?.cancel()
        detailExtraJob = viewModelScope.launch {
            val tf = _uiState.value.timeframe
            val extra = runCatching { client.fetchDetailExtras(symbol, tf) }.getOrNull()
            _uiState.update { state ->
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
        _uiState.update {
            it.copy(
                selectedSymbolForDetail = null,
                detailExtra = null,
                isDetailExtraLoading = false
            )
        }
    }

    private fun launchScanCycle() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val tf = _uiState.value.timeframe
            val preset = _uiState.value.preset
            val pinned = _uiState.value.pinnedSymbols

            _uiState.update {
                it.copy(
                    isScanning = true,
                    scanProgressCompleted = 0,
                    scanProgressTotal = 0,
                    lastError = null
                )
            }

            try {
                val exchangeSymbols = client.getPerpetualUsdtSymbols()
                val validSymbolSet = exchangeSymbols.map { it.symbol }.toHashSet()
                val validPinned = pinned.filter { it in validSymbolSet }.sorted()

                val tickerBySymbol: Map<String, Ticker24hrResponse>
                val presetSymbols: List<String>

                if (preset == UniversePreset.PINNED_ONLY) {
                    tickerBySymbol = emptyMap()
                    presetSymbols = emptyList()
                } else {
                    val tickers = client.fetchTickers24hr()
                    tickerBySymbol = tickers.associateBy { it.symbol }
                    val validTickers = tickers.filter { it.symbol in validSymbolSet }
                    val premiumIndices = if (
                        preset == UniversePreset.EXTREME_POS_FUNDING ||
                        preset == UniversePreset.EXTREME_NEG_FUNDING
                    ) {
                        client.fetchAllPremiumIndex()
                    } else {
                        emptyList()
                    }
                    presetSymbols = UniverseResolver.resolvePresetSymbols(
                        preset = preset,
                        validTickers = validTickers,
                        premiumIndices = premiumIndices
                    )
                }

                val scanQueue = UniverseResolver.buildScanQueue(
                    pinnedSymbols = pinned,
                    validSymbolSet = validSymbolSet,
                    presetSymbols = presetSymbols
                )
                val uiScanSet = scanQueue.toHashSet()
                val mlConfig = mlHarvestStore.getConfig()
                val harvestTfs = MultiTimeframeScheduler.computeHarvestTimeframes(mlConfig)
                val needsBtcContext = mlConfig.enabled &&
                    mlConfig.ensureBtcContext &&
                    "BTCUSDT" in validSymbolSet &&
                    "BTCUSDT" !in uiScanSet
                val harvestBaseQueue = if (needsBtcContext) scanQueue + "BTCUSDT" else scanQueue

                fun sourceReasonFor(sym: String): String = when {
                    sym in validPinned -> "PINNED"
                    sym in uiScanSet -> "PRESET:${preset.name}"
                    else -> "BTC_CONTEXT"
                }

                _uiState.update {
                    it.copy(
                        availableSymbols = exchangeSymbols,
                        scanProgressTotal = harvestBaseQueue.size
                    )
                }

                val cycleStartMs = System.currentTimeMillis()
                val activeTfs = MultiTimeframeScheduler.computeActiveTimeframes(
                    uiTimeframe = tf,
                    rules = ruleStore.rules.value,
                    openPositions = paperBotEngine.openPositions.value,
                    trackedOutcomes = ruleEventRecorder.trackedOutcomes.value,
                    harvestTimeframes = harvestTfs
                )
                val dueBgTfs = activeTfs.filter { candidateTf ->
                    !candidateTf.equals(tf, ignoreCase = true) &&
                        MultiTimeframeScheduler.isBackgroundTimeframeDue(
                            timeframe = candidateTf,
                            lastCompletedAtMs = lastBgScanCompletedAtMs[candidateTf] ?: 0L,
                            nowMs = cycleStartMs
                        )
                }

                // Prune stale unpinned sessions unless protected by an open position/outcome or slower BG cadence
                val protectedKeys = buildSet {
                    paperBotEngine.openPositions.value.filter { it.isOpen }.forEach { add(it.symbol to it.timeframe) }
                    ruleEventRecorder.trackedOutcomes.value.filter { !it.isResolved }.forEach { add(it.symbol to it.timeframe) }
                }
                val staleKeys = sessions.entries
                    .filter { (key, sess) ->
                        val (sym, sessTf) = key
                        val staleCutoff = cycleStartMs - MultiTimeframeScheduler.staleCutoffForTimeframeMs(
                            timeframe = sessTf,
                            defaultStaleMs = SESSION_STALE_MS
                        )
                        sym !in validPinned &&
                            key !in protectedKeys &&
                            sess.lastSeenMs < staleCutoff
                    }
                    .map { it.key }
                staleKeys.forEach { key ->
                    sessions.remove(key)
                    rowCache.remove(key)
                }
                val activeHistorySymbols = sessions.keys.map { it.first }.toHashSet()
                symbolWindowHistories.keys.filter { it !in activeHistorySymbols }.forEach {
                    symbolWindowHistories.remove(it)
                }

                val cycleCache = ScanCycleTelemetryCache()

                // 1) Primary UI timeframe scan
                var completed = 0
                val progressLock = Any()
                val uiFailedSymbols = ConcurrentLinkedQueue<String>()

                coroutineScope {
                    val jobs = harvestBaseQueue.map { sym ->
                        launch {
                            val succeeded = rateLimiter.withSymbolSlot {
                                val stagger = rateLimiter.interSymbolStaggerMs()
                                if (stagger > 0L) delay(stagger)

                                val ticker = tickerBySymbol[sym]
                                scanSingleSymbol(
                                    symbol = sym,
                                    timeframe = tf,
                                    ticker = ticker,
                                    isPinned = sym in _uiState.value.pinnedSymbols,
                                    cycleCache = cycleCache,
                                    isUiTimeframe = true,
                                    isUiDisplaySymbol = sym in uiScanSet
                                )
                            }
                            if (!succeeded) {
                                uiFailedSymbols.add(sym)
                            }
                            synchronized(progressLock) {
                                completed++
                            }
                            _uiState.update { state ->
                                val activeRows = scanQueue.mapNotNull { rowCache[it to tf] }
                                val next = state.copy(
                                    scanProgressCompleted = completed,
                                    allRows = activeRows
                                )
                                recomputeDerivedLists(next)
                            }
                        }
                    }
                    jobs.forEach { it.join() }
                }

                val finalHarvestQueueSet = harvestBaseQueue.toHashSet()
                rowCache.keys
                    .filter { it.second.equals(tf, ignoreCase = true) && it.first !in finalHarvestQueueSet }
                    .forEach { rowCache.remove(it) }

                val completedAt = System.currentTimeMillis()
                val finalRows = scanQueue.mapNotNull { rowCache[it to tf] }
                val finalHarvestRows = harvestBaseQueue.mapNotNull { rowCache[it to tf] }
                _uiState.update { state ->
                    val cadenceSec = state.cadence.seconds
                    recomputeDerivedLists(
                        state.copy(
                            isScanning = false,
                            activeScanTimeframes = activeTfs,
                            lastScanCompletedAtMs = completedAt,
                            nextScanCountdownSec = if (state.cadence == ScanCadence.MANUAL) 0 else cadenceSec,
                            allRows = finalRows
                        )
                    )
                }
                withContext(Dispatchers.IO) {
                    evaluateTelemetryRulesForBatch(finalRows, uiTimeframe = tf)
                    if (mlConfig.enabled && tf.lowercase(Locale.US) in harvestTfs) {
                        recordMlHarvestBatch(
                            tf = tf,
                            rows = finalHarvestRows,
                            failedSymbols = uiFailedSymbols.toList(),
                            sourceReasonFor = ::sourceReasonFor
                        )
                    }
                }

                // 2) Secondary due background timeframe scans (isolated state, shared REST cycleCache)
                for (bgTf in dueBgTfs) {
                    if (computePauseRemainingSec(rateLimiter.telemetry.value) > 0) {
                        break
                    }
                    val bgQueue = MultiTimeframeScheduler.buildTimeframeScanQueue(
                        baseQueue = harvestBaseQueue,
                        timeframe = bgTf,
                        validSymbolSet = validSymbolSet,
                        openPositions = paperBotEngine.openPositions.value,
                        trackedOutcomes = ruleEventRecorder.trackedOutcomes.value
                    )
                    if (bgQueue.isEmpty()) continue
                    val bgFailedSymbols = ConcurrentLinkedQueue<String>()

                    coroutineScope {
                        val bgJobs = bgQueue.map { sym ->
                            launch {
                                val succeeded = rateLimiter.withSymbolSlot {
                                    val stagger = rateLimiter.interSymbolStaggerMs()
                                    if (stagger > 0L) delay(stagger)

                                    val ticker = tickerBySymbol[sym]
                                    scanSingleSymbol(
                                        symbol = sym,
                                        timeframe = bgTf,
                                        ticker = ticker,
                                        isPinned = sym in _uiState.value.pinnedSymbols,
                                        cycleCache = cycleCache,
                                        isUiTimeframe = false,
                                        isUiDisplaySymbol = sym in uiScanSet
                                    )
                                }
                                if (!succeeded) {
                                    bgFailedSymbols.add(sym)
                                }
                            }
                        }
                        bgJobs.forEach { it.join() }
                    }

                    val bgQueueSet = bgQueue.toHashSet()
                    rowCache.keys
                        .filter { it.second.equals(bgTf, ignoreCase = true) && it.first !in bgQueueSet }
                        .forEach { rowCache.remove(it) }

                    val bgHarvestRows = bgQueue.mapNotNull { rowCache[it to bgTf] }
                    val bgRuleRows = if (needsBtcContext) {
                        bgHarvestRows.filter {
                            it.symbol != "BTCUSDT" ||
                                it.symbol in uiScanSet ||
                                (it.symbol to bgTf) in protectedKeys
                        }
                    } else {
                        bgHarvestRows
                    }
                    lastBgScanCompletedAtMs[bgTf] = System.currentTimeMillis()
                    withContext(Dispatchers.IO) {
                        evaluateTelemetryRulesForBatch(bgRuleRows, uiTimeframe = tf)
                        if (mlConfig.enabled && bgTf.lowercase(Locale.US) in harvestTfs) {
                            recordMlHarvestBatch(
                                tf = bgTf,
                                rows = bgHarvestRows,
                                failedSymbols = bgFailedSymbols.toList(),
                                sourceReasonFor = ::sourceReasonFor
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { state ->
                    val cadenceSec = state.cadence.seconds
                    state.copy(
                        isScanning = false,
                        lastError = t.message ?: "Scan error",
                        nextScanCountdownSec = if (state.cadence == ScanCadence.MANUAL) 0 else cadenceSec
                    )
                }
            }
        }
    }

    private suspend fun scanSingleSymbol(
        symbol: String,
        timeframe: String,
        ticker: Ticker24hrResponse?,
        isPinned: Boolean,
        cycleCache: ScanCycleTelemetryCache,
        isUiTimeframe: Boolean,
        isUiDisplaySymbol: Boolean = true
    ): Boolean {
        val bundle = runCatching {
            client.fetchSymbolTelemetry(symbol = symbol, timeframe = timeframe, cycleCache = cycleCache)
        }.getOrNull() ?: return false
        val nowMs = System.currentTimeMillis()
        val wsTick = latestWsTicks[symbol]
        val liveLastPrice = latestLastPrices[symbol]
        val livePrice = liveLastPrice?.takeIf { it > 0.0 }
            ?: wsTick?.markPrice?.takeIf { it > 0.0 }
            ?: ticker?.lastPriceDouble?.takeIf { it > 0.0 }
            ?: bundle.premiumIndex?.markPriceDouble?.takeIf { it > 0.0 }
            ?: bundle.klines.lastOrNull()?.close
            ?: 0.0
        val effectivePremium = wsTick?.toPremiumIndexResponse() ?: bundle.premiumIndex

        val sharedWindowHistory = symbolWindowHistories.getOrPut(symbol) { SymbolWindowHistory() }
        val sessionKey = symbol to timeframe
        val session = sessions.getOrPut(sessionKey) { SymbolSession(symbol, sharedWindowHistory) }
        session.updateTelemetry(
            timeframe = timeframe,
            livePrice = livePrice,
            quoteVolume24h = ticker?.quoteVolumeDouble ?: session.quoteVolume24h,
            priceChange24hPct = ticker?.priceChangePercentDouble ?: session.priceChange24hPct,
            premiumIndex = effectivePremium,
            openInterestHist = bundle.openInterestHist,
            globalLongShort = bundle.globalLongShort,
            topTraderPosition = bundle.topTraderPosition,
            klines = bundle.klines,
            nowMs = nowMs
        )

        // Run exact PerpRadar V5 engines in order
        val smpeState = SmpeEngine.evaluate(session, nowMs)
        val ofState = OrderFlowWyckoffEngine.evaluate(session, timeframe)
        OiFlowRegimeEngine.seedAndAppendLiveSnapshot(
            session = session,
            liveOi = bundle.liveOpenInterest?.openInterestDouble,
            nowMs = nowMs
        )
        val oiState = OiFlowRegimeEngine.evaluate(
            session = session,
            timeframe = timeframe,
            smpeState = smpeState,
            ofState = ofState,
            nowMs = nowMs
        )
        val card8 = FlowConsensusEngine.evaluate(
            session = session,
            smpeState = smpeState,
            oiState = oiState,
            ofState = ofState,
            timeframe = timeframe
        )
        val currentState = _uiState.value
        val targetVolPct = prefs.getTargetVolPct(timeframe)
        val valtState = ValtEngine.evaluate(
            session = session,
            timeframe = timeframe,
            targetVolPct = targetVolPct,
            moveMode = currentState.valtMoveMode
        )

        val (row, transition) = ScannerEvaluator.buildRowState(
            symbol = symbol,
            timeframe = timeframe,
            livePrice = livePrice,
            activeCandleOpen = session.activeCandleOpen,
            priceChange24hPct = session.priceChange24hPct,
            quoteVolume24h = session.quoteVolume24h,
            isPinned = isPinned,
            card3 = smpeState,
            card6 = oiState,
            card7 = ofState,
            card8 = card8,
            valtState = valtState,
            recentKlines = session.klines.takeLast(MAX_CHART_KLINES),
            hysteresisTracker = hysteresisTracker,
            nowMs = nowMs
        )

        val previousRow = rowCache[sessionKey]
        rowCache[sessionKey] = row
        if (isUiTimeframe && isUiDisplaySymbol) {
            val uiSnapshot = _uiState.value
            val alertEvent = if (previousRow == null && transition == null) {
                alertTracker.markBaselineIfAlreadyClean(row)
                null
            } else {
                alertTracker.evaluateAlertEvent(
                    transition = transition,
                    row = row,
                    alertsEnabled = uiSnapshot.alertsEnabled,
                    cleanSignalsOnly = uiSnapshot.cleanSignalsOnly
                )
            }
            if (alertEvent != null) {
                alertNotifier.notifyTransition(alertEvent, row)
            }
            if (transition != null) {
                _uiState.update { state ->
                    val updatedLog = (listOf(transition) + state.transitionLog).take(MAX_TRANSITION_LOG)
                    state.copy(transitionLog = updatedLog)
                }
            }
        }
        return true
    }



    private fun recomputeDerivedLists(state: ScannerUiState): ScannerUiState {
        val rows = state.allRows

        val counts = ScannerFilter.entries.associateWith { filter ->
            rows.count { matchesFilter(it, filter) }
        }

        val filtered = rows.filter { matchesFilter(it, state.selectedFilter) }
        val sorted = sortRows(filtered, state.sortColumn, state.sortAscending)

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

        return state.copy(
            filteredRows = sorted,
            filterCounts = counts,
            earlyBullSpotlights = bullSpotlights,
            earlyBearSpotlights = bearSpotlights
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

    fun toggleRule(ruleId: String) {
        ruleStore.toggleRule(ruleId)
    }

    fun updateRuleTimeframeFilter(ruleId: String, timeframeFilter: String?) {
        ruleStore.updateTimeframeFilter(ruleId, timeframeFilter)
    }

    fun saveEditedRuleJson(originalRuleId: String, rawJson: String): String? {
        return when (val result = ruleCompiler.validateEditedRuleJson(originalRuleId, rawJson)) {
            is RuleCompileResult.Success -> {
                ruleStore.upsertRule(result.rule)
                null
            }
            is RuleCompileResult.Failure -> result.reason
        }
    }

    fun deleteRule(ruleId: String) {
        ruleStore.deleteRule(ruleId)
        ruleSkipTracker.removeRule(ruleId)
        _ruleSkipStats.value = ruleSkipTracker.snapshot()
    }

    fun openRuleHarvesterSheet() {
        _uiState.update { it.copy(isRuleHarvesterSheetOpen = true) }
    }

    fun closeRuleHarvesterSheet() {
        _uiState.update { it.copy(isRuleHarvesterSheetOpen = false) }
    }

    fun resetDefaultRules() {
        ruleStore.resetDefaults()
        ruleSkipTracker.clear()
        _ruleSkipStats.value = emptyMap()
    }

    fun exportRuleOutcomesCsv(): String = ruleEventRecorder.exportOutcomesCsv()

    fun exportSingleOutcomeCsv(outcomeId: String): String? =
        ruleEventRecorder.exportSingleOutcomeCsv(outcomeId)

    fun exportBulkTrajectoriesCsvToStream(outputStream: OutputStream): BulkTrajectoryExportResult =
        ruleEventRecorder.streamBulkTrajectoriesCsv(outputStream)

    fun exportTriggerPatternsJson(): String = ruleEventRecorder.exportTriggerPatternsJson()

    fun exportPaperBotTradesCsv(): String = paperBotEngine.exportClosedPositionsCsv()

    fun exportPaperBotLedgerJsonl(): String = paperBotEngine.exportAccountingLedgerJsonLines()

    fun readTotalPaperClosedTradesCount(): Int = paperBotEngine.readClosedTradeCount()

    fun closePaperPosition(positionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val sym = paperBotEngine.openPositions.value.firstOrNull { it.id == positionId }?.symbol
            val (fundingRate, nextFundingTimeMs) = if (sym != null) resolveFundingContext(sym) else (null to null)
            paperBotEngine.closePositionManually(
                positionId = positionId,
                lastFundingRate = fundingRate,
                nextFundingTimeMs = nextFundingTimeMs
            )
        }
    }

    fun resetPaperAccount() {
        viewModelScope.launch(Dispatchers.IO) {
            paperBotEngine.resetPaperAccount()
        }
    }

    fun setBotMaxConcurrentPositions(value: Int) {
        val clamped = value.coerceIn(1, PaperBotEngine.MAX_OPEN_POSITIONS)
        prefs.setBotMaxConcurrentPositions(clamped)
        paperBotEngine.maxConcurrentPositions = clamped
        _uiState.update { it.copy(botMaxConcurrentPositions = clamped) }
    }

    fun setBotMaxOpenPositionsPerRule(value: Int) {
        val clamped = value.coerceIn(0, PaperBotEngine.MAX_OPEN_POSITIONS)
        prefs.setBotMaxOpenPositionsPerRule(clamped)
        paperBotEngine.maxOpenPositionsPerRule = clamped
        _uiState.update { it.copy(botMaxOpenPositionsPerRule = clamped) }
    }

    fun setBotDisableDca(disabled: Boolean) {
        prefs.setBotDisableDca(disabled)
        paperBotEngine.disableDca = disabled
        _uiState.update { it.copy(botDisableDca = disabled) }
    }

    fun clearResolvedOutcomes() {
        viewModelScope.launch(Dispatchers.IO) {
            ruleEventRecorder.clearResolvedOutcomes()
        }
    }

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
        ruleStore.upsertRule(draft.rule)
        _compiledDraftRule.value = null
        _compilerError.value = null
        ruleCompiler.clearLastError()
    }

    fun discardCompiledRule() {
        _compiledDraftRule.value = null
        _compilerError.value = null
        ruleCompiler.clearLastError()
    }

    private fun evaluateTelemetryRulesForBatch(
        rows: List<ScannerRowState>,
        uiTimeframe: String
    ) {
        if (rows.isEmpty()) return
        val batchTf = rows.first().timeframe
        val allRules = ruleStore.rules.value
        val enabledRules = MultiTimeframeScheduler.selectRulesForBatch(
            batchTimeframe = batchTf,
            uiTimeframe = uiTimeframe,
            rules = allRules
        )
        val alertsEnabled = _uiState.value.alertsEnabled
        val marketContextByTf = telemetryHistoryBuffer.recordBatchMarketContext(rows)
        var anyRecorderMutation = false

        for (row in rows) {
            telemetryHistoryBuffer.record(row)
            val history = telemetryHistoryBuffer.history(row.symbol, row.timeframe)
            val extendedHistory = telemetryHistoryBuffer.extendedHistory(row.symbol, row.timeframe)
            val marketContext = marketContextByTf[row.timeframe]

            val (fundingRate, nextFundingTimeMs) = resolveFundingContext(row.symbol)
            paperBotEngine.evaluateScanCycleForRow(
                row = row,
                historySnapshots = history,
                rules = allRules,
                ruleEvaluator = ruleEvaluator,
                lastFundingRate = fundingRate,
                nextFundingTimeMs = nextFundingTimeMs
            )

            if (enabledRules.isEmpty()) continue
            for (rule in enabledRules) {
                val result = ruleEvaluator.evaluate(rule, history)
                ruleSkipTracker.record(result)
                if (!result.matched) continue
                if (result.suppressedByCooldown) {
                    ruleEventRecorder.recordEvaluationTrace(
                        rule = rule,
                        currentRow = row,
                        result = result,
                        marketContext = marketContext,
                        persistImmediately = false
                    )
                    anyRecorderMutation = true
                    continue
                }

                ruleEventRecorder.recordEvaluationTrace(
                    rule = rule,
                    currentRow = row,
                    result = result,
                    marketContext = marketContext,
                    persistImmediately = false
                )
                anyRecorderMutation = true

                val summaryText = result.matchedConditionsSummary.joinToString(" • ")
                val pairedTagPostScans = result.actionsToTrigger
                    .filterIsInstance<TagEventAction>()
                    .firstOrNull()
                    ?.postTriggerScans
                var triggerObservationId: String? = null
                var recordedExplicitSnapshot = false
                var hasTagAction = false
                var registeredNewOutcome = false
                for (action in result.actionsToTrigger) {
                    when (action) {
                        is AlertAction -> {
                            if (alertsEnabled) {
                                alertNotifier.notifyRuleAlert(
                                    ruleTitle = action.title,
                                    priority = action.priority,
                                    row = row,
                                    summary = summaryText
                                )
                            }
                        }
                        is RecordEventAction -> {
                            val recorded = ruleEventRecorder.recordSnapshotEvent(
                                rule = rule,
                                action = action,
                                historySnapshots = history,
                                matchedConditionsSummary = result.matchedConditionsSummary,
                                extendedHistorySnapshots = extendedHistory,
                                marketContext = marketContext,
                                triggerSource = "RECORD_ACTION",
                                persistImmediately = false,
                                postTriggerScansOverride = action.postTriggerScans ?: pairedTagPostScans
                            )
                            if (recorded != null) {
                                recordedExplicitSnapshot = true
                            }
                        }
                        is TagEventAction -> {
                            hasTagAction = true
                            val tracked = ruleEventRecorder.registerOutcomeTag(
                                rule = rule,
                                action = action,
                                currentRow = row,
                                extendedHistorySnapshots = extendedHistory,
                                marketContext = marketContext,
                                matchedConditionsSummary = result.matchedConditionsSummary,
                                persistImmediately = false
                            )
                            if (tracked != null) {
                                registeredNewOutcome = true
                                if (triggerObservationId == null) {
                                    triggerObservationId = tracked.id
                                }
                            }
                        }
                        is PaperBotAction -> Unit
                    }
                }
                if (!recordedExplicitSnapshot && (!hasTagAction || registeredNewOutcome)) {
                    val autoTag = result.actionsToTrigger
                        .filterIsInstance<TagEventAction>()
                        .firstOrNull()
                        ?.tag
                        ?: "RULE_TRIGGER"
                    ruleEventRecorder.recordSnapshotEvent(
                        rule = rule,
                        action = RecordEventAction(
                            tag = autoTag,
                            includeHistoryScans = TelemetryHistoryBuffer.MAX_HISTORY_SCANS,
                            postTriggerScans = pairedTagPostScans
                        ),
                        historySnapshots = history,
                        matchedConditionsSummary = result.matchedConditionsSummary,
                        extendedHistorySnapshots = extendedHistory,
                        marketContext = marketContext,
                        triggerSource = "AUTO_TRIGGER",
                        persistImmediately = false,
                        postTriggerScansOverride = pairedTagPostScans
                    )
                }
                for (action in result.actionsToTrigger) {
                    if (action is PaperBotAction) {
                        paperBotEngine.openPosition(
                            rule = rule,
                            action = action,
                            currentRow = row,
                            triggerObservationId = triggerObservationId,
                            marketContext = marketContext
                        )
                    }
                }
            }
        }

        _ruleSkipStats.value = ruleSkipTracker.snapshot()
        ruleEventRecorder.onScanBatch(
            rows = rows,
            marketContextByTimeframe = marketContextByTf,
            forcePersist = anyRecorderMutation
        )
    }

    fun setMlHarvestEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(enabled = enabled) }
            val snap = if (enabled) mlHarvestStore.catchUpAndSealCompletedDays() else mlHarvestStore.statusSnapshot()
            _mlHarvestStatus.value = snap
        }
    }

    fun setMlHarvest5m(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(harvest5m = enabled) }
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    fun setMlHarvest30m(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(harvest30m = enabled) }
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    fun setMlHarvestEnsureBtcContext(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(ensureBtcContext = enabled) }
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    fun sealMlHarvestPartialSnapshot(onComplete: (Result<MlHarvestArchiveInfo>) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = mlHarvestStore.sealPartialSnapshot()
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
            withContext(Dispatchers.Main) {
                onComplete(result)
            }
        }
    }

    fun exportMlHarvestArchiveToStream(archiveFile: File, outputStream: OutputStream): Result<Int> =
        runCatching {
            var totalBytes = 0
            FileInputStream(archiveFile).use { input ->
                val buffer = ByteArray(16_384)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    outputStream.write(buffer, 0, read)
                    totalBytes += read
                }
            }
            outputStream.flush()
            totalBytes
        }

    fun deleteMlHarvestArchive(archiveFile: File) {
        viewModelScope.launch(Dispatchers.IO) {
            mlHarvestStore.deleteArchive(archiveFile)
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    private fun recordMlHarvestBatch(
        tf: String,
        rows: List<ScannerRowState>,
        failedSymbols: List<String>,
        sourceReasonFor: (String) -> String
    ) {
        val capturedAtMs = System.currentTimeMillis()
        val utcDate = Instant.ofEpochMilli(capturedAtMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()
        val periodUsed = BinanceFuturesClient.futuresDataPeriodFor(tf)
        val metaEvents = ArrayList<MlHarvestMetaEvent>()

        for (failedSym in failedSymbols) {
            metaEvents.add(
                MlHarvestMetaEvent(
                    tsMs = capturedAtMs,
                    utcDate = utcDate,
                    eventType = MlHarvestMetaEventType.SYMBOL_FAILURE,
                    symbol = failedSym,
                    tf = tf,
                    detail = "fetchSymbolTelemetry failed"
                )
            )
        }

        val uiRows = rows.filter { sourceReasonFor(it.symbol) != "BTC_CONTEXT" }
        val baseContext = TelemetryHistoryBuffer.computeMarketContextSnapshot(
            timeframe = tf,
            rows = if (uiRows.isNotEmpty()) uiRows else rows
        )
        val btcRow = rows.firstOrNull { it.symbol == "BTCUSDT" }
        val marketContext: MarketContextSnapshot = if (btcRow != null && baseContext.btcLivePrice == null) {
            baseContext.copy(
                universeSize = uiRows.size,
                btcLivePrice = btcRow.livePrice.takeIf { it > 0.0 },
                btcConfirmedStage = btcRow.confirmedStage,
                btcFlowRegime = btcRow.card7.activeRegime,
                btcOiRegime = btcRow.card6.activeRegime,
                btcChange24hPct = btcRow.priceChange24hPct.takeIf { it.isFinite() },
                btcFundingRatePct = btcRow.card6.fundingRatePct.takeIf { it.isFinite() }
            )
        } else if (uiRows.isEmpty() && btcRow != null) {
            baseContext.copy(universeSize = 0)
        } else {
            baseContext
        }

        val inputs = ArrayList<MlHarvestRowInput>(rows.size)
        for (row in rows) {
            val latestClosed = row.recentKlines.lastOrNull { it.closeTime <= capturedAtMs }
            if (latestClosed == null) {
                metaEvents.add(
                    MlHarvestMetaEvent(
                        tsMs = capturedAtMs,
                        utcDate = utcDate,
                        eventType = MlHarvestMetaEventType.OPEN_CANDLE_SKIPPED,
                        symbol = row.symbol,
                        tf = tf,
                        detail = "no closed kline with closeTime <= capturedAtMs"
                    )
                )
                continue
            }
            val latestClosedIsLastCandle = row.recentKlines.lastOrNull()?.closeTime == latestClosed.closeTime
            val wsTick = latestWsTicks[row.symbol]
            val wsAgeMs = wsTick?.let { (capturedAtMs - it.eventTimeMs).coerceAtLeast(0L) }
            if (wsTick == null || (wsAgeMs != null && wsAgeMs > 60_000L)) {
                metaEvents.add(
                    MlHarvestMetaEvent(
                        tsMs = capturedAtMs,
                        utcDate = utcDate,
                        eventType = MlHarvestMetaEventType.STALE_OR_MISSING_WS,
                        symbol = row.symbol,
                        tf = tf,
                        detail = if (wsTick == null) "missing" else "ageMs=$wsAgeMs"
                    )
                )
            }
            val prem = sessions[row.symbol to tf]?.premiumIndex
            val markPrice = wsTick?.markPrice?.takeIf { it > 0.0 }
                ?: prem?.markPriceDouble?.takeIf { it > 0.0 }
            val indexPrice = wsTick?.indexPrice?.takeIf { it > 0.0 }
                ?: prem?.indexPriceDouble?.takeIf { it > 0.0 }
            val lastFundingRate = wsTick?.lastFundingRate
                ?: prem?.lastFundingRate?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val nextFundingTimeMs = wsTick?.nextFundingTimeMs
                ?: prem?.nextFundingTime?.takeIf { it > 0L }
            val hasFundingRate = lastFundingRate != null

            inputs.add(
                MlHarvestRowInput(
                    row = row,
                    closedCandle = latestClosed,
                    latestClosedIsLastCandle = latestClosedIsLastCandle,
                    futuresDataPeriodUsed = periodUsed,
                    sourceUniverseReason = sourceReasonFor(row.symbol),
                    capturedAtMs = capturedAtMs,
                    hasWsTick = wsTick != null,
                    wsTickAgeMs = wsAgeMs,
                    markPrice = markPrice,
                    indexPrice = indexPrice,
                    lastFundingRate = lastFundingRate,
                    nextFundingTimeMs = nextFundingTimeMs,
                    hasFundingRate = hasFundingRate
                )
            )
        }

        _mlHarvestStatus.value = mlHarvestStore.recordBatch(
            rows = inputs,
            marketContext = marketContext,
            metaEvents = metaEvents
        )
    }

    override fun onCleared() {
        super.onCleared()
        TelemetryProvider.unregisterLiveInstances(
            ruleStore = ruleStore,
            ruleEventRecorder = ruleEventRecorder,
            paperBotEngine = paperBotEngine
        )
        wsClient.stop()
        scanJob?.cancel()
        detailExtraJob?.cancel()
    }
}
