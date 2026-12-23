package com.siam.perpradarscanner.data.runtime

import android.app.Application
import com.siam.perpradarscanner.data.alert.SignalAlertNotifier
import com.siam.perpradarscanner.data.engine.FlowConsensusEngine
import com.siam.perpradarscanner.data.engine.OiDeltaStreakTracker
import com.siam.perpradarscanner.data.engine.OiFlowRegimeEngine
import com.siam.perpradarscanner.data.engine.OrderFlowWyckoffEngine
import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.engine.SmpeEngine
import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import com.siam.perpradarscanner.data.engine.UniverseResolver
import com.siam.perpradarscanner.data.engine.ValtEngine
import com.siam.perpradarscanner.data.ml.BlendAbModel
import com.siam.perpradarscanner.data.ml.MlHarvestArchiveInfo
import com.siam.perpradarscanner.data.ml.MlHarvestMetaEvent
import com.siam.perpradarscanner.data.ml.MlHarvestMetaEventType
import com.siam.perpradarscanner.data.ml.MlHarvestRowInput
import com.siam.perpradarscanner.data.ml.MlHarvestStatusSnapshot
import com.siam.perpradarscanner.data.ml.MlHarvestStore
import com.siam.perpradarscanner.data.model.ExchangeSymbolInfo
import com.siam.perpradarscanner.data.model.LimiterState
import com.siam.perpradarscanner.data.model.RateLimitTelemetry
import com.siam.perpradarscanner.data.model.ScanCadence
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import com.siam.perpradarscanner.data.model.SymbolDetailExtra
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.SymbolWindowHistory
import com.siam.perpradarscanner.data.model.Ticker24hrResponse
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.UniversePreset
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.WsConnectionState
import com.siam.perpradarscanner.data.network.BinanceFuturesClient
import com.siam.perpradarscanner.data.network.BinanceMarkPriceWsClient
import com.siam.perpradarscanner.data.network.MarketWsBatch
import com.siam.perpradarscanner.data.network.MarkPriceWsTick
import com.siam.perpradarscanner.data.network.MiniTickerWsTick
import com.siam.perpradarscanner.data.network.ScanCycleTelemetryCache
import com.siam.perpradarscanner.data.pref.ScannerPreferences
import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BulkTrajectoryExportResult
import com.siam.perpradarscanner.data.rule.MarketContextSnapshot
import com.siam.perpradarscanner.data.rule.MultiTimeframeScheduler
import com.siam.perpradarscanner.data.rule.PaperBotAccountEpoch
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotPosition
import com.siam.perpradarscanner.data.rule.PaperBotSkipEntry
import com.siam.perpradarscanner.data.rule.PreTriggerBackfillResult
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RecordedRuleEvent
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

data class ScannerRuntimeState(
    val timeframe: String = "5m",
    val activeScanTimeframes: List<String> = listOf("5m"),
    val preset: UniversePreset = UniversePreset.TOP_20_VOL,
    val cadence: ScanCadence = ScanCadence.SEC_45,
    val pinnedSymbols: Set<String> = emptySet(),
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
    val transitionLog: List<StageTransitionEvent> = emptyList(),
    val availableSymbols: List<ExchangeSymbolInfo> = emptyList(),
    val targetVolPct: Double = ValtEngine.DEFAULT_TARGET_VOL_PCT,
    val valtMoveMode: ValtMoveMode = ValtMoveMode.FULL_CANDLE,
    val alertsEnabled: Boolean = true,
    val cleanSignalsOnly: Boolean = true,
    val bgScanEnabled: Boolean = false,
    val botMaxConcurrentPositions: Int = PaperBotEngine.DEFAULT_MAX_CONCURRENT_POSITIONS,
    val botMaxOpenPositionsPerRule: Int = PaperBotEngine.DEFAULT_MAX_POSITIONS_PER_RULE,
    val botDisableDca: Boolean = PaperBotEngine.DEFAULT_DISABLE_DCA
)

class ScannerRuntime(private val application: Application) {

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

    private val appContext = application.applicationContext
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val prefs = ScannerPreferences(appContext)
    private val alertNotifier = SignalAlertNotifier(appContext)
    val client = BinanceFuturesClient()
    val rateLimiter = client.rateLimiter
    val wsClient = BinanceMarkPriceWsClient(scope = runtimeScope)

    private val sessions = ConcurrentHashMap<Pair<String, String>, SymbolSession>()
    private val symbolWindowHistories = ConcurrentHashMap<String, SymbolWindowHistory>()
    private val rowCache = ConcurrentHashMap<Pair<String, String>, ScannerRowState>()
    private val lastBgScanCompletedAtMs = ConcurrentHashMap<String, Long>()
    private val latestWsTicks = ConcurrentHashMap<String, MarkPriceWsTick>()
    private val latestLastPrices = ConcurrentHashMap<String, Double>()
    private val hysteresisTracker = StageHysteresisTracker()
    private val oiDeltaStreakTracker = OiDeltaStreakTracker()
    private val alertTracker = SignalAlertNotifier.TransitionAlertTracker()
    private val telemetryHistoryBuffer = TelemetryHistoryBuffer()
    private val ruleEvaluator = RuleEvaluator()
    private val ruleSkipTracker = RuleSkipTracker()

    val ruleStore = RuleStore(appContext)
    val ruleEventRecorder = RuleEventRecorder(appContext)
    val paperBotEngine = PaperBotEngine(appContext, client.exchangeInfoCache)
    val mlHarvestStore = MlHarvestStore(
        baseDir = File(appContext.filesDir, "ml_harvest"),
        appVersion = resolveAppVersion(application)
    )
    private val blendAbModel: BlendAbModel? by lazy {
        BlendAbModel.getOrLoadCached { appContext.assets.open(BlendAbModel.ASSET_FILE_NAME) }
    }

    private val lifecycleCoordinator = RuntimeLifecycleCoordinator(
        RuntimeLifecycleState(
            bgScanEnabled = prefs.isBgScanEnabled(),
            pausedBySystemTimeout = prefs.isPausedBySystemTimeout(),
            timeoutAtMs = prefs.getTimeoutAtMs(),
            dataSyncElapsedMsToday = prefs.getDataSyncElapsedMsToday(),
            quotaDateUtc = prefs.getDataSyncQuotaDateUtc()
        )
    )
    val lifecycleState: StateFlow<RuntimeLifecycleState> = lifecycleCoordinator.state

    private val activeLoopLock = Any()
    private var activeLoopRunning = false
    private var cadenceJob: Job? = null
    private var scanJob: Job? = null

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
    val paperBotSkipLog: StateFlow<List<PaperBotSkipEntry>> = paperBotEngine.skipLog

    private val _mlHarvestStatus = MutableStateFlow(mlHarvestStore.statusSnapshot())
    val mlHarvestStatus: StateFlow<MlHarvestStatusSnapshot> = _mlHarvestStatus.asStateFlow()

    private val _runtimeState = MutableStateFlow(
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
            ScannerRuntimeState(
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
    val runtimeState: StateFlow<ScannerRuntimeState> = _runtimeState.asStateFlow()

    init {
        paperBotEngine.maxConcurrentPositions = _runtimeState.value.botMaxConcurrentPositions
        paperBotEngine.maxOpenPositionsPerRule = _runtimeState.value.botMaxOpenPositionsPerRule
        paperBotEngine.disableDca = _runtimeState.value.botDisableDca
        alertNotifier.ensureChannel()
        observeRateLimiter()
        observeWebSocketPrices()
        observeActiveTimeframeDrivers()
        if (mlHarvestStore.getConfig().enabled) {
            runtimeScope.launch(Dispatchers.IO) {
                val snapshot = mlHarvestStore.catchUpAndSealCompletedDays()
                _mlHarvestStatus.value = snapshot
            }
        }
    }

    private fun resolveAppVersion(application: Application): String =
        runCatching {
            @Suppress("DEPRECATION")
            val info = application.packageManager.getPackageInfo(application.packageName, 0)
            info.versionName ?: "1.0"
        }.getOrElse { "1.0" }

    fun onUiAttached() {
        val transition = lifecycleCoordinator.onUiAttached()
        applyLifecycleTransition(transition, persistPrefs = false)
    }

    fun onUiDetached() {
        val transition = lifecycleCoordinator.onUiDetached()
        applyLifecycleTransition(transition, persistPrefs = false)
    }

    fun onServiceStarted() {
        val transition = lifecycleCoordinator.onServiceStarted()
        applyLifecycleTransition(transition, persistPrefs = true)
    }

    fun onServiceStopped() {
        val transition = lifecycleCoordinator.onServiceStopped()
        applyLifecycleTransition(transition, persistPrefs = true)
    }

    fun onUserStopService() {
        val transition = lifecycleCoordinator.onUserStopService()
        applyLifecycleTransition(transition, persistPrefs = true)
    }

    fun onServiceTimeout() {
        val transition = lifecycleCoordinator.onServiceTimeout()
        applyLifecycleTransition(transition, persistPrefs = true)
    }

    fun onAppForegrounded(foregroundContext: android.content.Context = appContext): LifecycleTransition {
        val transition = lifecycleCoordinator.onAppForegrounded()
        applyLifecycleTransition(transition, persistPrefs = true)
        ScannerForegroundService.cancelTimeoutNotification(foregroundContext)
        if (transition.shouldResumeServiceOnForeground) {
            val st = _runtimeState.value
            val started = ScannerForegroundService.startIfAllowed(
                context = foregroundContext,
                timeframe = st.timeframe,
                cadenceLabel = st.cadence.label,
                activeTimeframes = st.activeScanTimeframes
            )
            if (!started) {
                val fallback = lifecycleCoordinator.onBgScanToggled(false)
                applyLifecycleTransition(fallback, persistPrefs = true)
            }
        }
        return transition
    }

    fun toggleBgScanEnabled() {
        setBgScanEnabled(!_runtimeState.value.bgScanEnabled)
    }

    fun setBgScanEnabled(enabled: Boolean) {
        if (enabled) {
            val transition = lifecycleCoordinator.onBgScanToggled(true)
            applyLifecycleTransition(transition, persistPrefs = true)
            ScannerForegroundService.cancelTimeoutNotification(appContext)
            val state = _runtimeState.value
            val started = ScannerForegroundService.startIfAllowed(
                context = appContext,
                timeframe = state.timeframe,
                cadenceLabel = state.cadence.label,
                activeTimeframes = state.activeScanTimeframes
            )
            if (!started) {
                val rollback = lifecycleCoordinator.onBgScanToggled(false)
                applyLifecycleTransition(rollback, persistPrefs = true)
            }
        } else {
            val transition = lifecycleCoordinator.onBgScanToggled(false)
            applyLifecycleTransition(transition, persistPrefs = true)
            ScannerForegroundService.cancelTimeoutNotification(appContext)
            ScannerForegroundService.stop(appContext)
        }
    }

    fun resumeBgHarvestFromUi() {
        setBgScanEnabled(true)
    }

    private fun applyLifecycleTransition(
        transition: LifecycleTransition,
        persistPrefs: Boolean
    ) {
        val st = transition.state
        if (persistPrefs) {
            prefs.setBgScanEnabled(st.bgScanEnabled)
            prefs.setPausedBySystemTimeout(st.pausedBySystemTimeout)
            prefs.setTimeoutAtMs(st.timeoutAtMs)
            prefs.setDataSyncElapsedMsToday(st.dataSyncElapsedMsToday)
            prefs.setDataSyncQuotaDateUtc(st.quotaDateUtc)
        }
        _runtimeState.update { it.copy(bgScanEnabled = st.bgScanEnabled) }

        synchronized(activeLoopLock) {
            if (transition.shouldRunActiveLoop && !activeLoopRunning) {
                activeLoopRunning = true
                wsClient.start()
                startCadenceTimerLoop()
                if (scanJob?.isActive != true && _runtimeState.value.lastScanCompletedAtMs == 0L) {
                    triggerScanNow()
                }
            } else if (!transition.shouldRunActiveLoop && activeLoopRunning) {
                activeLoopRunning = false
                wsClient.stop()
                cadenceJob?.cancel()
                cadenceJob = null
                scanJob?.cancel()
                scanJob = null
                _runtimeState.update { it.copy(isScanning = false) }
            }
        }
    }

    private fun observeActiveTimeframeDrivers() {
        runtimeScope.launch {
            combine(
                ruleStore.rules,
                paperBotEngine.openPositions,
                ruleEventRecorder.trackedOutcomes,
                _mlHarvestStatus
            ) { currentRules, openPos, outcomes, harvestSnap ->
                Quad(currentRules, openPos, outcomes, MultiTimeframeScheduler.computeHarvestTimeframes(harvestSnap.config))
            }.collect { (currentRules, openPos, outcomes, harvestTfs) ->
                val stateSnapshot = _runtimeState.value
                val updatedActiveTfs = MultiTimeframeScheduler.computeActiveTimeframes(
                    uiTimeframe = stateSnapshot.timeframe,
                    rules = currentRules,
                    openPositions = openPos,
                    trackedOutcomes = outcomes,
                    harvestTimeframes = harvestTfs
                )
                if (updatedActiveTfs != stateSnapshot.activeScanTimeframes) {
                    _runtimeState.update { state ->
                        val nextActive = MultiTimeframeScheduler.computeActiveTimeframes(
                            uiTimeframe = state.timeframe,
                            rules = currentRules,
                            openPositions = openPos,
                            trackedOutcomes = outcomes,
                            harvestTimeframes = harvestTfs
                        )
                        state.copy(activeScanTimeframes = nextActive)
                    }
                    refreshRunningServiceNotification()
                }
            }
        }
    }

    private fun refreshRunningServiceNotification() {
        val nowMs = System.currentTimeMillis()
        val lifecycle = lifecycleCoordinator.checkpointActiveServiceElapsed(nowMs)
        prefs.setDataSyncElapsedMsToday(lifecycle.dataSyncElapsedMsToday)
        prefs.setDataSyncQuotaDateUtc(lifecycle.quotaDateUtc)
        if (lifecycle.serviceRunning && lifecycle.bgScanEnabled) {
            val latest = _runtimeState.value
            val mlRows = _mlHarvestStatus.value.state.totalRowsTodayByTf.values.sum()
            ScannerForegroundService.updateNotificationIfRunning(
                context = appContext,
                timeframe = latest.timeframe,
                cadenceLabel = latest.cadence.label,
                activeTimeframes = latest.activeScanTimeframes,
                mlHarvestEnabled = _mlHarvestStatus.value.config.enabled,
                mlRowsToday = mlRows,
                approxDataSyncElapsedMs = lifecycle.approxDataSyncElapsedMs(nowMs)
            )
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun observeWebSocketPrices() {
        runtimeScope.launch {
            wsClient.connectionState.collect { wsState ->
                _runtimeState.update { it.copy(wsState = wsState) }
            }
        }
        runtimeScope.launch {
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
            runtimeScope.launch(Dispatchers.IO) {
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
            runtimeScope.launch(Dispatchers.IO) {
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
        val uiTf = _runtimeState.value.timeframe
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
        val uiTf = _runtimeState.value.timeframe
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
        _runtimeState.update { state ->
            val tf = state.timeframe
            val updatedAll = state.allRows.map { row ->
                if (row.symbol in updatedSymbols) rowCache[row.symbol to tf] ?: row else row
            }
            state.copy(allRows = updatedAll)
        }
    }

    private fun observeRateLimiter() {
        runtimeScope.launch {
            rateLimiter.telemetry.collect { telemetry ->
                val prev = lastLoggedLimiterState
                if (telemetry.state != prev) {
                    lastLoggedLimiterState = telemetry.state
                    if (telemetry.state != LimiterState.NORMAL && mlHarvestStore.getConfig().enabled) {
                        val nowMs = System.currentTimeMillis()
                        val utcDate = Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()
                        val detail = "state=${telemetry.state.name}, usedWeight=${telemetry.usedWeight1m}, http=${telemetry.lastHttpCode ?: "-"}"
                        runtimeScope.launch(Dispatchers.IO) {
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
                _runtimeState.update { state ->
                    state.copy(
                        rateLimit = telemetry,
                        rateLimitCountdownSec = remainingSec
                    )
                }
            }
        }
    }

    private fun startCadenceTimerLoop() {
        cadenceJob?.cancel()
        cadenceJob = runtimeScope.launch {
            while (true) {
                delay(1_000L)
                rateLimiter.checkAndResetRolloverIfElapsed()
                val telemetry = rateLimiter.telemetry.value
                val pauseSec = computePauseRemainingSec(telemetry)
                val current = _runtimeState.value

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

                _runtimeState.update { state ->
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
        if (!lifecycleCoordinator.currentState.shouldRunActiveLoop) return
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
        if (_runtimeState.value.timeframe == canonicalTf) return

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

        _runtimeState.update { state ->
            state.copy(
                timeframe = canonicalTf,
                activeScanTimeframes = updatedActiveTfs,
                targetVolPct = prefs.getTargetVolPct(canonicalTf),
                isScanning = false,
                scanProgressCompleted = 0,
                scanProgressTotal = 0,
                allRows = warmRows
            )
        }
        refreshRunningServiceNotification()
        launchScanCycle()
    }

    fun selectPreset(preset: UniversePreset) {
        if (_runtimeState.value.preset == preset) return
        prefs.setPreset(preset)
        scanJob?.cancel()
        _runtimeState.update { state ->
            state.copy(
                preset = preset,
                isScanning = false
            )
        }
        launchScanCycle()
    }

    fun selectCadence(cadence: ScanCadence) {
        prefs.setCadence(cadence)
        _runtimeState.update { state ->
            state.copy(
                cadence = cadence,
                nextScanCountdownSec = if (cadence == ScanCadence.MANUAL) 0 else cadence.seconds
            )
        }
        refreshRunningServiceNotification()
    }

    fun toggleAlertsEnabled() {
        val next = !_runtimeState.value.alertsEnabled
        prefs.setAlertsEnabled(next)
        _runtimeState.update { it.copy(alertsEnabled = next) }
    }

    fun toggleCleanSignalsOnly() {
        val next = !_runtimeState.value.cleanSignalsOnly
        prefs.setCleanSignalsOnly(next)
        _runtimeState.update { it.copy(cleanSignalsOnly = next) }
    }

    fun updateTargetVolPct(timeframe: String, value: Double) {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        val clamped = value.coerceIn(ValtEngine.MIN_TARGET_VOL_PCT, ValtEngine.MAX_TARGET_VOL_PCT)
        prefs.setTargetVolPct(canonicalTf, clamped)
        recomputeAllRowsValt(
            targetVolPct = if (_runtimeState.value.timeframe.equals(canonicalTf, ignoreCase = true)) clamped else _runtimeState.value.targetVolPct,
            moveMode = _runtimeState.value.valtMoveMode
        )
    }

    fun resetTargetVolPct(timeframe: String) {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        prefs.resetTargetVolPct(canonicalTf)
        val restoredDefault = prefs.getTargetVolPct(canonicalTf)
        recomputeAllRowsValt(
            targetVolPct = if (_runtimeState.value.timeframe.equals(canonicalTf, ignoreCase = true)) restoredDefault else _runtimeState.value.targetVolPct,
            moveMode = _runtimeState.value.valtMoveMode
        )
    }

    fun selectValtMoveMode(mode: ValtMoveMode) {
        if (_runtimeState.value.valtMoveMode == mode) return
        prefs.setValtMoveMode(mode)
        recomputeAllRowsValt(
            targetVolPct = _runtimeState.value.targetVolPct,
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
        for ((key, existing) in rowCache) {
            if (!key.second.equals(_runtimeState.value.timeframe, ignoreCase = true)) {
                val tfTarget = prefs.getTargetVolPct(existing.timeframe)
                rowCache[key] = recomputeRowValt(existing, tfTarget, moveMode)
            }
        }
        _runtimeState.update { state ->
            val updatedRows = state.allRows.map { existing ->
                val updated = recomputeRowValt(existing, targetVolPct, moveMode)
                rowCache[existing.symbol to existing.timeframe] = updated
                updated
            }
            state.copy(
                targetVolPct = targetVolPct,
                valtMoveMode = moveMode,
                allRows = updatedRows
            )
        }
    }

    fun togglePinSymbol(symbol: String) {
        val currentPinned = _runtimeState.value.pinnedSymbols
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

        _runtimeState.update { state ->
            val updatedRows = state.allRows.map { row ->
                if (row.symbol == symbol) row.copy(isPinned = symbol in updatedPinned) else row
            }
            state.copy(
                pinnedSymbols = updatedPinned,
                allRows = updatedRows
            )
        }
    }

    fun pinSymbol(symbol: String) {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return
        val currentPinned = _runtimeState.value.pinnedSymbols
        if (clean !in currentPinned) {
            val updatedPinned = currentPinned + clean
            prefs.setPinnedSymbols(updatedPinned)
            for ((key, existing) in rowCache) {
                if (key.first == clean) {
                    rowCache[key] = existing.copy(isPinned = true)
                }
            }
            _runtimeState.update { state ->
                val updatedRows = state.allRows.map { row ->
                    if (row.symbol == clean) row.copy(isPinned = true) else row
                }
                state.copy(
                    pinnedSymbols = updatedPinned,
                    allRows = updatedRows
                )
            }
            if (scanJob?.isActive != true) {
                launchScanCycle()
            }
        }
    }

    fun ensureAvailableSymbolsLoaded() {
        if (_runtimeState.value.availableSymbols.isEmpty()) {
            runtimeScope.launch {
                runCatching { client.getPerpetualUsdtSymbols() }
                    .onSuccess { symbols ->
                        _runtimeState.update { it.copy(availableSymbols = symbols) }
                    }
            }
        }
    }

    fun clearTransitionLog() {
        _runtimeState.update { it.copy(transitionLog = emptyList()) }
    }

    suspend fun fetchDetailExtras(symbol: String, timeframe: String): SymbolDetailExtra? =
        runCatching { client.fetchDetailExtras(symbol, timeframe) }.getOrNull()

    private fun launchScanCycle() {
        if (!lifecycleCoordinator.currentState.shouldRunActiveLoop) return
        scanJob?.cancel()
        scanJob = runtimeScope.launch {
            val tf = _runtimeState.value.timeframe
            val preset = _runtimeState.value.preset
            val pinned = _runtimeState.value.pinnedSymbols

            _runtimeState.update {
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

                _runtimeState.update {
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
                                    isPinned = sym in _runtimeState.value.pinnedSymbols,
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
                            _runtimeState.update { state ->
                                val activeRows = scanQueue.mapNotNull { rowCache[it to tf] }
                                state.copy(
                                    scanProgressCompleted = completed,
                                    allRows = activeRows
                                )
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
                _runtimeState.update { state ->
                    val cadenceSec = state.cadence.seconds
                    state.copy(
                        isScanning = false,
                        activeScanTimeframes = activeTfs,
                        lastScanCompletedAtMs = completedAt,
                        nextScanCountdownSec = if (state.cadence == ScanCadence.MANUAL) 0 else cadenceSec,
                        allRows = finalRows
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
                                        isPinned = sym in _runtimeState.value.pinnedSymbols,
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
                refreshRunningServiceNotification()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _runtimeState.update { state ->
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
        val currentState = _runtimeState.value
        val targetVolPct = prefs.getTargetVolPct(timeframe)
        val valtState = ValtEngine.evaluate(
            session = session,
            timeframe = timeframe,
            targetVolPct = targetVolPct,
            moveMode = currentState.valtMoveMode
        )

        val (baseRow, transition) = ScannerEvaluator.buildRowState(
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
        val activeCandle = baseRow.recentKlines.lastOrNull()
        val barElapsed = TelemetryDerivedMetrics.barElapsedRatio(
            openTimeMs = activeCandle?.openTime,
            closeTimeMs = activeCandle?.closeTime,
            capturedAtMs = nowMs,
            fallbackTfDurationMs = Timeframe.durationMsFor(timeframe)
        )
        val effortPaceVal = TelemetryDerivedMetrics.effortPace(
            effortRatio = baseRow.card7.debugState.effortRatio,
            barElapsedRatio = barElapsed
        )
        val closedEffortVal = TelemetryDerivedMetrics.closedEffortRatio(
            klines = session.klines,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val closedDeltaVal = TelemetryDerivedMetrics.closedDeltaPct(
            klines = session.klines,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val maxClosedEffort20Val = TelemetryDerivedMetrics.maxClosedEffortRatio20(
            klines = session.klines,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        // Use full fetched bundle.klines (>=50 strictly closed bars available without raising session/chart cap)
        val srRangePos50Val = TelemetryDerivedMetrics.srRangePos50(
            klines = bundle.klines,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val srRangePos20Val = TelemetryDerivedMetrics.srRangePos20(
            klines = bundle.klines,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val srDistToLow20PctVal = TelemetryDerivedMetrics.srDistToLow20Pct(
            klines = bundle.klines,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val is5m = timeframe.equals("5m", ignoreCase = true)
        val closed5mSrRangePos50Val = if (is5m) {
            TelemetryDerivedMetrics.closed5mSrRangePos50(
                klines = bundle.klines,
                capturedAtMs = nowMs,
                closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
            )
        } else {
            null
        }
        val closed5mSrDistToLow20PctVal = if (is5m) {
            TelemetryDerivedMetrics.closed5mSrDistToLow20Pct(
                klines = bundle.klines,
                capturedAtMs = nowMs,
                closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
            )
        } else {
            null
        }
        val rangeWidth20PctVal = if (is5m) {
            TelemetryDerivedMetrics.closed5mRangeWidth20Pct(
                klines = bundle.klines,
                capturedAtMs = nowMs,
                closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
            )
        } else {
            null
        }
        val ret1PctVal = if (is5m) {
            TelemetryDerivedMetrics.closed5mRet1Pct(
                klines = bundle.klines,
                capturedAtMs = nowMs,
                closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
            )
        } else {
            null
        }
        val closed5mOiDeltaPctVal = if (is5m) {
            TelemetryDerivedMetrics.closed5mOiDeltaPct(
                klines = bundle.klines,
                oiHist = bundle.openInterestHist,
                capturedAtMs = nowMs,
                closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
            )
        } else {
            null
        }
        val closed5mOiDelta20PctVal = if (is5m) {
            TelemetryDerivedMetrics.closed5mOiDelta20Pct(
                klines = bundle.klines,
                oiHist = bundle.openInterestHist,
                capturedAtMs = nowMs,
                closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
            )
        } else {
            null
        }
        val pazBlendAbVal = blendAbModel?.evaluateLive(
            timeframe = timeframe,
            klines = bundle.klines,
            openInterestHist = bundle.openInterestHist,
            topTraderPosition = bundle.topTraderPosition,
            globalLongShort = bundle.globalLongShort,
            capturedAtMs = nowMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val oiStreak = oiDeltaStreakTracker.updateAndGet(
            symbol = symbol,
            timeframe = timeframe,
            oiDeltaPct = baseRow.card6.oiDeltaPercent
        )
        val row = baseRow.copy(
            barElapsedRatio = barElapsed,
            effortPace = effortPaceVal,
            closedEffortRatio = closedEffortVal,
            maxClosedEffortRatio20 = maxClosedEffort20Val,
            srRangePos50 = srRangePos50Val,
            srRangePos20 = srRangePos20Val,
            srDistToLow20Pct = srDistToLow20PctVal,
            closed5mSrRangePos50 = closed5mSrRangePos50Val,
            closed5mSrDistToLow20Pct = closed5mSrDistToLow20PctVal,
            rangeWidth20Pct = rangeWidth20PctVal,
            ret1Pct = ret1PctVal,
            closed5mOiDeltaPct = closed5mOiDeltaPctVal,
            closed5mOiDelta20Pct = closed5mOiDelta20PctVal,
            closedDeltaPct = closedDeltaVal,
            pazBlendAb = pazBlendAbVal,
            oiDeltaStreakScans = oiStreak,
            symbolCapturedAtMs = nowMs
        )

        val previousRow = rowCache[sessionKey]
        rowCache[sessionKey] = row
        if (isUiTimeframe && isUiDisplaySymbol) {
            val stateSnapshot = _runtimeState.value
            val alertEvent = if (previousRow == null && transition == null) {
                alertTracker.markBaselineIfAlreadyClean(row)
                null
            } else {
                alertTracker.evaluateAlertEvent(
                    transition = transition,
                    row = row,
                    alertsEnabled = stateSnapshot.alertsEnabled,
                    cleanSignalsOnly = stateSnapshot.cleanSignalsOnly
                )
            }
            if (alertEvent != null) {
                alertNotifier.notifyTransition(alertEvent, row)
            }
            if (transition != null) {
                _runtimeState.update { state ->
                    val updatedLog = (listOf(transition) + state.transitionLog).take(MAX_TRANSITION_LOG)
                    state.copy(transitionLog = updatedLog)
                }
            }
        }
        return true
    }

    fun toggleRule(ruleId: String) {
        ruleStore.toggleRule(ruleId)
    }

    fun updateRuleTimeframeFilter(ruleId: String, timeframeFilter: String?) {
        ruleStore.updateTimeframeFilter(ruleId, timeframeFilter)
    }

    fun upsertRule(rule: TelemetryRule) {
        ruleStore.upsertRule(rule)
    }

    fun deleteRule(ruleId: String) {
        ruleStore.deleteRule(ruleId)
        ruleSkipTracker.removeRule(ruleId)
        _ruleSkipStats.value = ruleSkipTracker.snapshot()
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

    fun backfillPreTriggerPointsFromCsv(inputStream: InputStream): PreTriggerBackfillResult =
        ruleEventRecorder.backfillPreTriggerPointsFromCsv(inputStream)

    fun exportTriggerPatternsJson(): String = ruleEventRecorder.exportTriggerPatternsJson()

    fun exportPaperBotTradesCsv(): String = paperBotEngine.exportClosedPositionsCsv()

    fun exportPaperBotLedgerJsonl(): String = paperBotEngine.exportAccountingLedgerJsonLines()

    fun readTotalPaperClosedTradesCount(): Int = paperBotEngine.readClosedTradeCount()

    fun closePaperPosition(positionId: String) {
        runtimeScope.launch(Dispatchers.IO) {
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
        runtimeScope.launch(Dispatchers.IO) {
            paperBotEngine.resetPaperAccount()
        }
    }

    fun setBotMaxConcurrentPositions(value: Int) {
        val clamped = value.coerceIn(1, PaperBotEngine.MAX_OPEN_POSITIONS)
        prefs.setBotMaxConcurrentPositions(clamped)
        paperBotEngine.maxConcurrentPositions = clamped
        _runtimeState.update { it.copy(botMaxConcurrentPositions = clamped) }
    }

    fun setBotMaxOpenPositionsPerRule(value: Int) {
        val clamped = value.coerceIn(0, PaperBotEngine.MAX_OPEN_POSITIONS)
        prefs.setBotMaxOpenPositionsPerRule(clamped)
        paperBotEngine.maxOpenPositionsPerRule = clamped
        _runtimeState.update { it.copy(botMaxOpenPositionsPerRule = clamped) }
    }

    fun setBotDisableDca(disabled: Boolean) {
        prefs.setBotDisableDca(disabled)
        paperBotEngine.disableDca = disabled
        _runtimeState.update { it.copy(botDisableDca = disabled) }
    }

    fun clearPaperBotSkipLog() {
        runtimeScope.launch(Dispatchers.IO) {
            paperBotEngine.clearSkipLog()
        }
    }

    fun clearResolvedOutcomes() {
        runtimeScope.launch(Dispatchers.IO) {
            ruleEventRecorder.clearResolvedOutcomes()
        }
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
        val alertsEnabled = _runtimeState.value.alertsEnabled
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
                            preTriggerScans = (TelemetryHistoryBuffer.MAX_HISTORY_SCANS - 1).coerceAtLeast(0),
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
        runtimeScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(enabled = enabled) }
            val snap = if (enabled) mlHarvestStore.catchUpAndSealCompletedDays() else mlHarvestStore.statusSnapshot()
            _mlHarvestStatus.value = snap
        }
    }

    fun setMlHarvest5m(enabled: Boolean) {
        runtimeScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(harvest5m = enabled) }
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    fun setMlHarvest30m(enabled: Boolean) {
        runtimeScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(harvest30m = enabled) }
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    fun setMlHarvestEnsureBtcContext(enabled: Boolean) {
        runtimeScope.launch(Dispatchers.IO) {
            mlHarvestStore.updateConfig { it.copy(ensureBtcContext = enabled) }
            _mlHarvestStatus.value = mlHarvestStore.statusSnapshot()
        }
    }

    fun sealMlHarvestPartialSnapshot(onComplete: (Result<MlHarvestArchiveInfo>) -> Unit = {}) {
        runtimeScope.launch(Dispatchers.IO) {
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
        runtimeScope.launch(Dispatchers.IO) {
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
            val effectiveCapturedAtMs = MlHarvestStore.effectiveCapturedAtMs(row, capturedAtMs)
            val wsTick = latestWsTicks[row.symbol]
            val wsAgeMs = wsTick?.let { (effectiveCapturedAtMs - it.eventTimeMs).coerceAtLeast(0L) }
            if (wsTick == null || (wsAgeMs != null && wsAgeMs > 60_000L)) {
                metaEvents.add(
                    MlHarvestMetaEvent(
                        tsMs = effectiveCapturedAtMs,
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

            val rowInput = MlHarvestStore.buildRowInput(
                row = row,
                batchCapturedAtMs = capturedAtMs,
                futuresDataPeriodUsed = periodUsed,
                sourceUniverseReason = sourceReasonFor(row.symbol),
                hasWsTick = wsTick != null,
                wsEventTimeMs = wsTick?.eventTimeMs,
                markPrice = markPrice,
                indexPrice = indexPrice,
                lastFundingRate = lastFundingRate,
                nextFundingTimeMs = nextFundingTimeMs
            )
            if (rowInput == null) {
                metaEvents.add(
                    MlHarvestMetaEvent(
                        tsMs = effectiveCapturedAtMs,
                        utcDate = utcDate,
                        eventType = MlHarvestMetaEventType.OPEN_CANDLE_SKIPPED,
                        symbol = row.symbol,
                        tf = tf,
                        detail = "no closed kline with closeTime <= effectiveCapturedAtMs(${effectiveCapturedAtMs}) - ${MlHarvestStore.CLOSE_SETTLE_MARGIN_MS}"
                    )
                )
                continue
            }
            inputs.add(rowInput)
        }

        _mlHarvestStatus.value = mlHarvestStore.recordBatch(
            rows = inputs,
            marketContext = marketContext,
            metaEvents = metaEvents
        )
    }
}
