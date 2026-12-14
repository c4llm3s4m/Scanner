package com.siam.perpradarscanner.data.network

import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.WsConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.min

@Serializable
private data class MarkPriceWsEventDto(
    val s: String = "",
    val p: String = "0",
    val i: String = "0",
    val r: String? = null,
    val T: Long = 0L,
    val E: Long = 0L,
    val st: Int? = null
)

@Serializable
private data class MiniTickerWsEventDto(
    val e: String = "",
    val s: String = "",
    val c: String = "0",
    val q: String = "0",
    val E: Long = 0L
)

@Serializable
private data class CombinedStreamEnvelope(
    val stream: String = "",
    val data: JsonElement? = null
)

data class MarkPriceWsTick(
    val symbol: String,
    val markPrice: Double,
    val indexPrice: Double,
    val fundingRate: Double,
    val nextFundingTime: Long,
    val eventTimeMs: Long,
    val rawMarkPrice: String,
    val rawIndexPrice: String,
    val rawFundingRate: String,
    val hasFundingRate: Boolean = true
) {
    val lastFundingRate: Double?
        get() = if (hasFundingRate && fundingRate.isFinite()) fundingRate else null

    val nextFundingTimeMs: Long?
        get() = nextFundingTime.takeIf { it > 0L }

    fun toPremiumIndexResponse(): PremiumIndexResponse = PremiumIndexResponse(
        symbol = symbol,
        markPrice = rawMarkPrice,
        indexPrice = rawIndexPrice,
        lastFundingRate = rawFundingRate,
        nextFundingTime = nextFundingTime
    )
}

data class MiniTickerWsTick(
    val symbol: String,
    val lastPrice: Double,
    val quoteVolume24h: Double,
    val eventTimeMs: Long
)

sealed interface MarketWsBatch {
    data class MarkPrices(val ticks: List<MarkPriceWsTick>) : MarketWsBatch
    data class MiniTickers(val ticks: List<MiniTickerWsTick>) : MarketWsBatch
}

class BinanceMarkPriceWsClient(
    private val scope: CoroutineScope,
    private val wsUrl: String = DEFAULT_WS_URL,
    okHttpClient: OkHttpClient? = null
) {
    companion object {
        const val DEFAULT_WS_URL =
            "wss://fstream.binance.com/market/stream?streams=!markPrice@arr@1s/!miniTicker@arr"
        private const val NORMAL_CLOSURE_CODE = 1000
        private const val BASE_RECONNECT_MS = 2_000L
        private const val MAX_RECONNECT_MS = 30_000L

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        private fun mapMarkPriceDtos(dtos: List<MarkPriceWsEventDto>): List<MarkPriceWsTick> =
            dtos.mapNotNull { dto ->
                if (dto.st != null && dto.st != 1) return@mapNotNull null
                val sym = dto.s
                val mark = dto.p.toDoubleOrNull() ?: 0.0
                if (sym.isEmpty() || mark <= 0.0) return@mapNotNull null
                val parsedFunding = dto.r?.toDoubleOrNull()
                MarkPriceWsTick(
                    symbol = sym,
                    markPrice = mark,
                    indexPrice = dto.i.toDoubleOrNull() ?: 0.0,
                    fundingRate = parsedFunding ?: 0.0,
                    nextFundingTime = dto.T,
                    eventTimeMs = dto.E,
                    rawMarkPrice = dto.p,
                    rawIndexPrice = dto.i,
                    rawFundingRate = dto.r ?: "0",
                    hasFundingRate = parsedFunding != null && parsedFunding.isFinite()
                )
            }

        private fun mapMiniTickerDtos(dtos: List<MiniTickerWsEventDto>): List<MiniTickerWsTick> =
            dtos.mapNotNull { dto ->
                val sym = dto.s
                val last = dto.c.toDoubleOrNull() ?: 0.0
                if (sym.isEmpty() || last <= 0.0) return@mapNotNull null
                MiniTickerWsTick(
                    symbol = sym,
                    lastPrice = last,
                    quoteVolume24h = dto.q.toDoubleOrNull() ?: 0.0,
                    eventTimeMs = dto.E
                )
            }

        fun parseMarkPriceArray(payload: String): List<MarkPriceWsTick> {
            val trimmed = payload.trim()
            if (trimmed.startsWith("[")) {
                val dtos = runCatching {
                    json.decodeFromString<List<MarkPriceWsEventDto>>(trimmed)
                }.getOrNull() ?: return emptyList()
                return mapMarkPriceDtos(dtos)
            }
            if (trimmed.startsWith("{")) {
                val envelope = runCatching {
                    json.decodeFromString<CombinedStreamEnvelope>(trimmed)
                }.getOrNull() ?: return emptyList()
                if (!envelope.stream.contains("markPrice", ignoreCase = true)) return emptyList()
                val arr = envelope.data as? JsonArray ?: return emptyList()
                val dtos = runCatching {
                    json.decodeFromJsonElement<List<MarkPriceWsEventDto>>(arr)
                }.getOrNull() ?: return emptyList()
                return mapMarkPriceDtos(dtos)
            }
            return emptyList()
        }

        fun parseMiniTickerArray(payload: String): List<MiniTickerWsTick> {
            val trimmed = payload.trim()
            if (trimmed.startsWith("[")) {
                val dtos = runCatching {
                    json.decodeFromString<List<MiniTickerWsEventDto>>(trimmed)
                }.getOrNull() ?: return emptyList()
                return mapMiniTickerDtos(dtos)
            }
            if (trimmed.startsWith("{")) {
                val envelope = runCatching {
                    json.decodeFromString<CombinedStreamEnvelope>(trimmed)
                }.getOrNull() ?: return emptyList()
                if (!envelope.stream.contains("miniTicker", ignoreCase = true)) return emptyList()
                val arr = envelope.data as? JsonArray ?: return emptyList()
                val dtos = runCatching {
                    json.decodeFromJsonElement<List<MiniTickerWsEventDto>>(arr)
                }.getOrNull() ?: return emptyList()
                return mapMiniTickerDtos(dtos)
            }
            return emptyList()
        }

        fun parseMarketBatch(payload: String): MarketWsBatch? {
            val trimmed = payload.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("{")) {
                val envelope = runCatching {
                    json.decodeFromString<CombinedStreamEnvelope>(trimmed)
                }.getOrNull() ?: return null
                val arr = envelope.data as? JsonArray ?: return null
                return when {
                    envelope.stream.contains("markPrice", ignoreCase = true) -> {
                        val dtos = runCatching {
                            json.decodeFromJsonElement<List<MarkPriceWsEventDto>>(arr)
                        }.getOrNull() ?: return null
                        val ticks = mapMarkPriceDtos(dtos)
                        if (ticks.isNotEmpty()) MarketWsBatch.MarkPrices(ticks) else null
                    }
                    envelope.stream.contains("miniTicker", ignoreCase = true) -> {
                        val dtos = runCatching {
                            json.decodeFromJsonElement<List<MiniTickerWsEventDto>>(arr)
                        }.getOrNull() ?: return null
                        val ticks = mapMiniTickerDtos(dtos)
                        if (ticks.isNotEmpty()) MarketWsBatch.MiniTickers(ticks) else null
                    }
                    else -> null
                }
            }
            if (trimmed.startsWith("[")) {
                val ticks = parseMarkPriceArray(trimmed)
                if (ticks.isNotEmpty()) return MarketWsBatch.MarkPrices(ticks)
            }
            return null
        }

        fun computeReconnectDelayMs(attempt: Int): Long {
            val shift = attempt.coerceIn(0, 4)
            return min(BASE_RECONNECT_MS * (1L shl shift), MAX_RECONNECT_MS)
        }
    }

    private val client: OkHttpClient = okHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    private val _markPriceFlow = MutableSharedFlow<List<MarkPriceWsTick>>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val markPriceFlow: SharedFlow<List<MarkPriceWsTick>> = _markPriceFlow.asSharedFlow()

    private val _marketBatchFlow = MutableSharedFlow<MarketWsBatch>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val marketBatchFlow: SharedFlow<MarketWsBatch> = _marketBatchFlow.asSharedFlow()

    private val lock = Any()
    private val latestTicksBySymbol = ConcurrentHashMap<String, MarkPriceWsTick>()
    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var isStarted = false
    private var reconnectAttempt = 0

    fun getLatestMarkPriceTick(symbol: String): MarkPriceWsTick? = latestTicksBySymbol[symbol]

    fun getLastFundingRate(symbol: String): Double? = latestTicksBySymbol[symbol]?.lastFundingRate

    fun getNextFundingTimeMs(symbol: String): Long? = latestTicksBySymbol[symbol]?.nextFundingTimeMs

    fun start() {
        synchronized(lock) {
            if (isStarted) return
            isStarted = true
            reconnectAttempt = 0
        }
        connectInternal()
    }

    fun stop() {
        val socketToClose: WebSocket?
        synchronized(lock) {
            isStarted = false
            reconnectJob?.cancel()
            reconnectJob = null
            socketToClose = activeSocket
            activeSocket = null
        }
        socketToClose?.close(NORMAL_CLOSURE_CODE, "Scanner stopped")
        _connectionState.value = WsConnectionState.DISCONNECTED
    }

    private fun connectInternal() {
        val request = Request.Builder().url(wsUrl).build()
        synchronized(lock) {
            if (!isStarted) return
            activeSocket?.cancel()
            activeSocket = null
            _connectionState.value = if (reconnectAttempt == 0) {
                WsConnectionState.CONNECTING
            } else {
                WsConnectionState.RECONNECTING
            }

            activeSocket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    synchronized(lock) {
                        if (!isStarted || activeSocket !== webSocket) {
                            webSocket.close(NORMAL_CLOSURE_CODE, "Stale socket")
                            return
                        }
                        reconnectAttempt = 0
                        _connectionState.value = WsConnectionState.CONNECTED
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (!isStarted) return
                    val batch = parseMarketBatch(text) ?: return
                    if (batch is MarketWsBatch.MarkPrices) {
                        for (tick in batch.ticks) {
                            latestTicksBySymbol[tick.symbol] = tick
                        }
                        _markPriceFlow.tryEmit(batch.ticks)
                    }
                    _marketBatchFlow.tryEmit(batch)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(NORMAL_CLOSURE_CODE, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    handleDisconnect(webSocket)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    handleDisconnect(webSocket)
                }
            })
        }
    }

    private fun handleDisconnect(webSocket: WebSocket) {
        val delayMs: Long
        synchronized(lock) {
            if (activeSocket !== webSocket) {
                if (!isStarted && activeSocket == null) {
                    _connectionState.value = WsConnectionState.DISCONNECTED
                }
                return
            }
            activeSocket = null
            if (!isStarted) {
                _connectionState.value = WsConnectionState.DISCONNECTED
                return
            }
            if (reconnectJob?.isActive == true) return
            delayMs = computeReconnectDelayMs(reconnectAttempt)
            reconnectAttempt++
            _connectionState.value = WsConnectionState.RECONNECTING
            reconnectJob = scope.launch {
                delay(delayMs)
                connectInternal()
            }
        }
    }
}
