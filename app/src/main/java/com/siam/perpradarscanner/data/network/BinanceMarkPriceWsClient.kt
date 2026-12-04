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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.math.min

@Serializable
private data class MarkPriceWsEventDto(
    val s: String = "",
    val p: String = "0",
    val i: String = "0",
    val r: String = "0",
    val T: Long = 0L,
    val E: Long = 0L,
    val st: Int? = null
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
    val rawFundingRate: String
) {
    fun toPremiumIndexResponse(): PremiumIndexResponse = PremiumIndexResponse(
        symbol = symbol,
        markPrice = rawMarkPrice,
        indexPrice = rawIndexPrice,
        lastFundingRate = rawFundingRate,
        nextFundingTime = nextFundingTime
    )
}

class BinanceMarkPriceWsClient(
    private val scope: CoroutineScope,
    private val wsUrl: String = DEFAULT_WS_URL,
    okHttpClient: OkHttpClient? = null
) {
    companion object {
        const val DEFAULT_WS_URL = "wss://fstream.binance.com/market/ws/!markPrice@arr@1s"
        private const val NORMAL_CLOSURE_CODE = 1000
        private const val BASE_RECONNECT_MS = 2_000L
        private const val MAX_RECONNECT_MS = 30_000L

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun parseMarkPriceArray(payload: String): List<MarkPriceWsTick> {
            val trimmed = payload.trim()
            if (!trimmed.startsWith("[")) return emptyList()
            val dtos = runCatching {
                json.decodeFromString<List<MarkPriceWsEventDto>>(trimmed)
            }.getOrNull() ?: return emptyList()

            return dtos.mapNotNull { dto ->
                if (dto.st != null && dto.st != 1) return@mapNotNull null
                val sym = dto.s
                val mark = dto.p.toDoubleOrNull() ?: 0.0
                if (sym.isEmpty() || mark <= 0.0) return@mapNotNull null
                MarkPriceWsTick(
                    symbol = sym,
                    markPrice = mark,
                    indexPrice = dto.i.toDoubleOrNull() ?: 0.0,
                    fundingRate = dto.r.toDoubleOrNull() ?: 0.0,
                    nextFundingTime = dto.T,
                    eventTimeMs = dto.E,
                    rawMarkPrice = dto.p,
                    rawIndexPrice = dto.i,
                    rawFundingRate = dto.r
                )
            }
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
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val markPriceFlow: SharedFlow<List<MarkPriceWsTick>> = _markPriceFlow.asSharedFlow()

    private val lock = Any()
    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var isStarted = false
    private var reconnectAttempt = 0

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
                    val ticks = parseMarkPriceArray(text)
                    if (ticks.isNotEmpty()) {
                        _markPriceFlow.tryEmit(ticks)
                    }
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
