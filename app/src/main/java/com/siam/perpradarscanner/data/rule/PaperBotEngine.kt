package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.ScannerRowState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@Serializable
data class PaperBotPosition(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val side: String,
    val leverage: Int,
    val isolatedMarginOnly: Boolean = true,
    val marginUsd: Double,
    val notionalUsd: Double,
    val entryPrice: Double,
    val currentPrice: Double,
    val stopLossPct: Double,
    val takeProfitPct: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val unrealizedPnlPct: Double,
    val unrealizedPnlUsd: Double,
    val openedAtMs: Long,
    val closedAtMs: Long? = null,
    val exitPrice: Double? = null,
    val exitReason: String? = null,
    val realizedPnlPct: Double? = null,
    val realizedPnlUsd: Double? = null,
    val isOpen: Boolean = true
)

@Serializable
private data class PaperBotArchive(
    val virtualEquityUsd: Double = PaperBotEngine.INITIAL_EQUITY_USD,
    val openPositions: List<PaperBotPosition> = emptyList(),
    val closedPositions: List<PaperBotPosition> = emptyList()
)

class PaperBotEngine(private val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = Any()
    private val idCounter = AtomicLong(1L)
    private val openSymbols = ConcurrentHashMap.newKeySet<String>()

    private val _virtualEquityUsd = MutableStateFlow(INITIAL_EQUITY_USD)
    val virtualEquityUsd: StateFlow<Double> = _virtualEquityUsd.asStateFlow()

    private val _openPositions = MutableStateFlow<List<PaperBotPosition>>(emptyList())
    val openPositions: StateFlow<List<PaperBotPosition>> = _openPositions.asStateFlow()

    private val _closedPositions = MutableStateFlow<List<PaperBotPosition>>(emptyList())
    val closedPositions: StateFlow<List<PaperBotPosition>> = _closedPositions.asStateFlow()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() = synchronized(lock) {
        if (!storageFile.exists()) return@synchronized
        val archive = runCatching {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) null else RuleJson.json.decodeFromString<PaperBotArchive>(raw)
        }.getOrNull() ?: return@synchronized

        val safeEquity = archive.virtualEquityUsd.takeIf { it.isFinite() && it >= 0.0 } ?: INITIAL_EQUITY_USD
        val safeOpen = archive.openPositions
            .take(MAX_OPEN_POSITIONS)
            .map { pos ->
                pos.copy(
                    leverage = pos.leverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE),
                    isolatedMarginOnly = true,
                    isOpen = true
                )
            }
        val safeClosed = archive.closedPositions
            .take(MAX_CLOSED_POSITIONS)
            .map { pos ->
                pos.copy(
                    leverage = pos.leverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE),
                    isolatedMarginOnly = true,
                    isOpen = false
                )
            }

        _virtualEquityUsd.value = safeEquity
        _openPositions.value = safeOpen
        _closedPositions.value = safeClosed
        rebuildOpenSymbolIndex(safeOpen)
    }

    private fun rebuildOpenSymbolIndex(positions: List<PaperBotPosition>) {
        openSymbols.clear()
        for (pos in positions) {
            if (pos.isOpen) {
                openSymbols.add(pos.symbol)
            }
        }
    }

    fun hasOpenPosition(symbol: String): Boolean = symbol in openSymbols

    fun openPosition(
        rule: TelemetryRule,
        action: PaperBotAction,
        currentRow: ScannerRowState
    ): PaperBotPosition? = synchronized(lock) {
        val entryPrice = currentRow.livePrice
        if (!entryPrice.isFinite() || entryPrice <= 0.0) return@synchronized null

        val safeSide = action.side.trim().uppercase()
        if (safeSide != SIDE_LONG && safeSide != SIDE_SHORT) return@synchronized null

        val currentOpen = _openPositions.value
        if (currentOpen.size >= MAX_OPEN_POSITIONS) return@synchronized null

        val alreadyOpen = currentOpen.any {
            it.ruleId == rule.id &&
                it.symbol == currentRow.symbol &&
                it.timeframe == currentRow.timeframe
        }
        if (alreadyOpen) return@synchronized null

        val equity = _virtualEquityUsd.value
        if (!equity.isFinite() || equity <= 0.0) return@synchronized null

        val safeLeverage = action.maxLeverage.coerceIn(1, PaperBotAction.MAX_LEVERAGE)
        val safeSlPct = action.stopLossPct.coerceIn(PaperBotAction.MIN_SL_PCT, PaperBotAction.MAX_SL_PCT)
        val safeTpPct = action.takeProfitPct.coerceAtLeast(PaperBotAction.MIN_TP_PCT)
        val safeRiskPct = action.positionRiskPct.coerceIn(
            PaperBotAction.MIN_POSITION_RISK_PCT,
            PaperBotAction.MAX_POSITION_RISK_PCT
        )

        val riskUsd = equity * (safeRiskPct / 100.0)
        val marginUsd = (riskUsd / (safeSlPct / 100.0)).coerceAtMost(equity * MAX_SINGLE_MARGIN_FRACTION)
        if (!marginUsd.isFinite() || marginUsd <= 0.0) return@synchronized null

        val notionalUsd = marginUsd * safeLeverage
        val stopLossPrice = if (safeSide == SIDE_LONG) {
            entryPrice * (1.0 - safeSlPct / 100.0)
        } else {
            entryPrice * (1.0 + safeSlPct / 100.0)
        }
        val takeProfitPrice = if (safeSide == SIDE_LONG) {
            entryPrice * (1.0 + safeTpPct / 100.0)
        } else {
            entryPrice * (1.0 - safeTpPct / 100.0)
        }

        val openedAt = if (currentRow.updatedAtMs > 0L) currentRow.updatedAtMs else System.currentTimeMillis()
        val position = PaperBotPosition(
            id = "bot_${openedAt}_${idCounter.getAndIncrement()}",
            ruleId = rule.id,
            ruleName = rule.name,
            symbol = currentRow.symbol,
            timeframe = currentRow.timeframe,
            side = safeSide,
            leverage = safeLeverage,
            isolatedMarginOnly = true,
            marginUsd = marginUsd,
            notionalUsd = notionalUsd,
            entryPrice = entryPrice,
            currentPrice = entryPrice,
            stopLossPct = safeSlPct,
            takeProfitPct = safeTpPct,
            stopLossPrice = stopLossPrice,
            takeProfitPrice = takeProfitPrice,
            unrealizedPnlPct = 0.0,
            unrealizedPnlUsd = 0.0,
            openedAtMs = openedAt,
            isOpen = true
        )

        _virtualEquityUsd.value = (equity - marginUsd).coerceAtLeast(0.0)
        val updatedOpen = (listOf(position) + currentOpen).take(MAX_OPEN_POSITIONS)
        _openPositions.value = updatedOpen
        rebuildOpenSymbolIndex(updatedOpen)
        persistAtomically()
        position
    }

    fun onLivePriceTick(
        symbol: String,
        livePrice: Double,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (!livePrice.isFinite() || livePrice <= 0.0 || !hasOpenPosition(symbol)) return 0

        return synchronized(lock) {
            if (!hasOpenPosition(symbol)) return@synchronized 0

            val currentOpen = _openPositions.value
            val remainingOpen = ArrayList<PaperBotPosition>(currentOpen.size)
            val newlyClosed = ArrayList<PaperBotPosition>()
            var equityDelta = 0.0
            var anyPriceChanged = false

            for (pos in currentOpen) {
                if (pos.symbol != symbol) {
                    remainingOpen.add(pos)
                    continue
                }

                val triggerReason = evaluateTriggerReason(pos, livePrice)
                if (triggerReason != null) {
                    val (roePct, pnlUsd) = computeIsolatedPnl(pos, livePrice)
                    val closedPos = pos.copy(
                        currentPrice = livePrice,
                        unrealizedPnlPct = roePct,
                        unrealizedPnlUsd = pnlUsd,
                        closedAtMs = nowMs,
                        exitPrice = livePrice,
                        exitReason = triggerReason,
                        realizedPnlPct = roePct,
                        realizedPnlUsd = pnlUsd,
                        isOpen = false
                    )
                    newlyClosed.add(closedPos)
                    equityDelta += (pos.marginUsd + pnlUsd).coerceAtLeast(0.0)
                    anyPriceChanged = true
                } else {
                    if (pos.currentPrice != livePrice) {
                        anyPriceChanged = true
                    }
                    val (roePct, pnlUsd) = computeIsolatedPnl(pos, livePrice)
                    remainingOpen.add(
                        pos.copy(
                            currentPrice = livePrice,
                            unrealizedPnlPct = roePct,
                            unrealizedPnlUsd = pnlUsd
                        )
                    )
                }
            }

            if (newlyClosed.isNotEmpty()) {
                _virtualEquityUsd.value = (_virtualEquityUsd.value + equityDelta).coerceAtLeast(0.0)
                _openPositions.value = remainingOpen
                _closedPositions.value = (newlyClosed + _closedPositions.value).take(MAX_CLOSED_POSITIONS)
                rebuildOpenSymbolIndex(remainingOpen)
                persistAtomically()
            } else if (anyPriceChanged) {
                _openPositions.value = remainingOpen
            }

            newlyClosed.size
        }
    }

    fun closePositionManually(
        positionId: String,
        nowMs: Long = System.currentTimeMillis()
    ): PaperBotPosition? = synchronized(lock) {
        val currentOpen = _openPositions.value
        val target = currentOpen.firstOrNull { it.id == positionId } ?: return@synchronized null

        val exitPrice = target.currentPrice.takeIf { it.isFinite() && it > 0.0 } ?: target.entryPrice
        val (roePct, pnlUsd) = computeIsolatedPnl(target, exitPrice)
        val closed = target.copy(
            currentPrice = exitPrice,
            unrealizedPnlPct = roePct,
            unrealizedPnlUsd = pnlUsd,
            closedAtMs = nowMs,
            exitPrice = exitPrice,
            exitReason = REASON_MANUAL_CLOSE,
            realizedPnlPct = roePct,
            realizedPnlUsd = pnlUsd,
            isOpen = false
        )

        val remainingOpen = currentOpen.filterNot { it.id == positionId }
        _virtualEquityUsd.value = (_virtualEquityUsd.value + (target.marginUsd + pnlUsd).coerceAtLeast(0.0))
            .coerceAtLeast(0.0)
        _openPositions.value = remainingOpen
        _closedPositions.value = (listOf(closed) + _closedPositions.value).take(MAX_CLOSED_POSITIONS)
        rebuildOpenSymbolIndex(remainingOpen)
        persistAtomically()
        closed
    }

    fun resetPaperAccount() = synchronized(lock) {
        _virtualEquityUsd.value = INITIAL_EQUITY_USD
        _openPositions.value = emptyList()
        _closedPositions.value = emptyList()
        openSymbols.clear()
        persistAtomically()
    }

    private fun evaluateTriggerReason(pos: PaperBotPosition, livePrice: Double): String? =
        if (pos.side == SIDE_LONG) {
            when {
                livePrice <= pos.stopLossPrice -> REASON_STOP_LOSS
                livePrice >= pos.takeProfitPrice -> REASON_TAKE_PROFIT
                else -> null
            }
        } else {
            when {
                livePrice >= pos.stopLossPrice -> REASON_STOP_LOSS
                livePrice <= pos.takeProfitPrice -> REASON_TAKE_PROFIT
                else -> null
            }
        }

    private fun computeIsolatedPnl(pos: PaperBotPosition, price: Double): Pair<Double, Double> {
        if (pos.entryPrice <= 0.0 || price <= 0.0) return 0.0 to 0.0
        val rawReturnPct = if (pos.side == SIDE_LONG) {
            ((price - pos.entryPrice) / pos.entryPrice) * 100.0
        } else {
            ((pos.entryPrice - price) / pos.entryPrice) * 100.0
        }
        val roePct = (rawReturnPct * pos.leverage).coerceAtLeast(-100.0)
        val pnlUsd = (pos.marginUsd * (roePct / 100.0)).coerceAtLeast(-pos.marginUsd)
        return roePct to pnlUsd
    }

    private fun persistAtomically() {
        runCatching {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val payload = RuleJson.json.encodeToString(
                PaperBotArchive(
                    virtualEquityUsd = _virtualEquityUsd.value,
                    openPositions = _openPositions.value,
                    closedPositions = _closedPositions.value
                )
            )
            val tmpFile = File(parent, "${storageFile.name}.tmp")
            tmpFile.writeText(payload, Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    companion object {
        const val FILE_NAME = "paper_bot_positions.json"
        const val INITIAL_EQUITY_USD = 1000.0
        const val MAX_SINGLE_MARGIN_FRACTION = 0.25
        const val MAX_OPEN_POSITIONS = 100
        const val MAX_CLOSED_POSITIONS = 250

        const val SIDE_LONG = "LONG"
        const val SIDE_SHORT = "SHORT"
        const val REASON_TAKE_PROFIT = "TAKE_PROFIT"
        const val REASON_STOP_LOSS = "STOP_LOSS"
        const val REASON_MANUAL_CLOSE = "MANUAL_CLOSE"
    }
}
