package com.siam.perpradarscanner.data.network

import com.siam.perpradarscanner.data.model.ExchangeInfoResponse
import com.siam.perpradarscanner.data.model.ExchangeSymbolInfo
import com.siam.perpradarscanner.data.model.GlobalLongShortRatioResponse
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import com.siam.perpradarscanner.data.model.OpenInterestResponse
import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.SymbolDetailExtra
import com.siam.perpradarscanner.data.model.Ticker24hrResponse
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.TopTraderLongShortRatioResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class SymbolTelemetryBundle(
    val premiumIndex: PremiumIndexResponse?,
    val liveOpenInterest: OpenInterestResponse?,
    val openInterestHist: List<OpenInterestHistResponse>,
    val globalLongShort: List<GlobalLongShortRatioResponse>,
    val topTraderPosition: List<TopTraderLongShortRatioResponse>,
    val klines: List<KlineCandle>
)

/**
 * Scan-cycle scoped REST response cache that shares:
 * - TF-independent endpoints (`premiumIndex`, `openInterest`) across all active timeframes for a symbol
 * - `futures/data` history endpoints across active timeframes mapping to the same `futuresDataPeriodFor(tf)`
 */
class ScanCycleTelemetryCache {
    private val premiumIndexCache = ConcurrentHashMap<String, PremiumIndexResponse>()
    private val premiumIndexLocks = ConcurrentHashMap<String, Mutex>()

    private val openInterestCache = ConcurrentHashMap<String, OpenInterestResponse>()
    private val openInterestLocks = ConcurrentHashMap<String, Mutex>()

    private val oiHistCache = ConcurrentHashMap<Pair<String, String>, List<OpenInterestHistResponse>>()
    private val oiHistLocks = ConcurrentHashMap<Pair<String, String>, Mutex>()

    private val globalLsCache = ConcurrentHashMap<Pair<String, String>, List<GlobalLongShortRatioResponse>>()
    private val globalLsLocks = ConcurrentHashMap<Pair<String, String>, Mutex>()

    private val topPosCache = ConcurrentHashMap<Pair<String, String>, List<TopTraderLongShortRatioResponse>>()
    private val topPosLocks = ConcurrentHashMap<Pair<String, String>, Mutex>()

    suspend fun getOrFetchPremiumIndex(
        symbol: String,
        fetcher: suspend () -> PremiumIndexResponse
    ): PremiumIndexResponse = getOrFetch(premiumIndexCache, premiumIndexLocks, symbol, fetcher)

    suspend fun getOrFetchOpenInterest(
        symbol: String,
        fetcher: suspend () -> OpenInterestResponse
    ): OpenInterestResponse = getOrFetch(openInterestCache, openInterestLocks, symbol, fetcher)

    suspend fun getOrFetchOpenInterestHist(
        symbol: String,
        period: String,
        fetcher: suspend () -> List<OpenInterestHistResponse>
    ): List<OpenInterestHistResponse> = getOrFetch(oiHistCache, oiHistLocks, symbol to period, fetcher)

    suspend fun getOrFetchGlobalLongShort(
        symbol: String,
        period: String,
        fetcher: suspend () -> List<GlobalLongShortRatioResponse>
    ): List<GlobalLongShortRatioResponse> = getOrFetch(globalLsCache, globalLsLocks, symbol to period, fetcher)

    suspend fun getOrFetchTopTraderPosition(
        symbol: String,
        period: String,
        fetcher: suspend () -> List<TopTraderLongShortRatioResponse>
    ): List<TopTraderLongShortRatioResponse> = getOrFetch(topPosCache, topPosLocks, symbol to period, fetcher)

    private suspend fun <K : Any, V : Any> getOrFetch(
        cache: ConcurrentHashMap<K, V>,
        locks: ConcurrentHashMap<K, Mutex>,
        key: K,
        fetcher: suspend () -> V
    ): V {
        cache[key]?.let { return it }
        val lock = locks.getOrPut(key) { Mutex() }
        return lock.withLock {
            cache[key]?.let { return@withLock it }
            val fetched = fetcher()
            cache[key] = fetched
            fetched
        }
    }
}

@Serializable
private data class TakerLongShortRatioDto(
    val buySellRatio: String = "1.0"
)

class BinanceFuturesClient(
    val rateLimiter: BinanceRateLimiter = BinanceRateLimiter(),
    private val baseUrl: String = "https://fapi.binance.com",
    okHttpClient: OkHttpClient? = null
) {
    companion object {
        private const val EXCHANGE_INFO_TTL_MS = ExchangeInfoCache.TTL_MS
        const val KLINES_FETCH_LIMIT = 55

        fun futuresDataPeriodFor(timeframe: String): String {
            val normalized = timeframe.trim().lowercase(Locale.US)
            return when (normalized) {
                "1m" -> "5m"
                "5m", "15m", "30m", "1h", "4h", "1d" -> normalized
                else -> "5m"
            }
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client: OkHttpClient = okHttpClient ?: OkHttpClient.Builder()
        .addInterceptor(rateLimiter.interceptor)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    val exchangeInfoCache: ExchangeInfoCache = ExchangeInfoCache(
        rateLimiter = rateLimiter,
        baseUrl = baseUrl,
        okHttpClient = client
    )

    @Volatile
    private var cachedPerpSymbols: List<ExchangeSymbolInfo> = emptyList()

    @Volatile
    private var exchangeInfoFetchedAtMs: Long = 0L

    suspend fun getPerpetualUsdtSymbols(forceRefresh: Boolean = false): List<ExchangeSymbolInfo> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedPerpSymbols.isNotEmpty() &&
            (now - exchangeInfoFetchedAtMs) < EXCHANGE_INFO_TTL_MS &&
            exchangeInfoCache.hasCachedRules()
        ) {
            return cachedPerpSymbols
        }

        val body = executeGet("$baseUrl/fapi/v1/exchangeInfo")
        exchangeInfoCache.updateFromJson(body, now)
        val decoded = json.decodeFromString<ExchangeInfoResponse>(body)
        val filtered = decoded.symbols.filter {
            it.contractType == "PERPETUAL" &&
                it.status == "TRADING" &&
                it.quoteAsset == "USDT"
        }.sortedBy { it.symbol }

        cachedPerpSymbols = filtered
        exchangeInfoFetchedAtMs = now
        return filtered
    }

    suspend fun fetchTickers24hr(): List<Ticker24hrResponse> {
        val body = executeGet("$baseUrl/fapi/v1/ticker/24hr")
        return json.decodeFromString(body)
    }

    suspend fun fetchAllPremiumIndex(): List<PremiumIndexResponse> {
        val body = executeGet("$baseUrl/fapi/v1/premiumIndex")
        return json.decodeFromString(body)
    }

    suspend fun fetchSymbolTelemetry(
        symbol: String,
        timeframe: String,
        cycleCache: ScanCycleTelemetryCache? = null
    ): SymbolTelemetryBundle = coroutineScope {
        val period = futuresDataPeriodFor(timeframe)
        // 6 REST calls per symbol when cold; shared via cycleCache across TFs in the same cycle
        val premDeferred = async {
            cycleCache?.getOrFetchPremiumIndex(symbol) { fetchPremiumIndex(symbol) }
                ?: fetchPremiumIndex(symbol)
        }
        val oiDeferred = async {
            cycleCache?.getOrFetchOpenInterest(symbol) { fetchOpenInterest(symbol) }
                ?: fetchOpenInterest(symbol)
        }
        val prem = premDeferred.await()
        val oi = oiDeferred.await()

        val oiHistDeferred = async {
            cycleCache?.getOrFetchOpenInterestHist(symbol, period) { fetchOpenInterestHist(symbol, timeframe) }
                ?: fetchOpenInterestHist(symbol, timeframe)
        }
        val globalLsDeferred = async {
            cycleCache?.getOrFetchGlobalLongShort(symbol, period) { fetchGlobalLongShort(symbol, timeframe) }
                ?: fetchGlobalLongShort(symbol, timeframe)
        }
        val oiHist = oiHistDeferred.await()
        val globalLs = globalLsDeferred.await()

        val topPosDeferred = async {
            cycleCache?.getOrFetchTopTraderPosition(symbol, period) { fetchTopTraderPosition(symbol, timeframe) }
                ?: fetchTopTraderPosition(symbol, timeframe)
        }
        val klinesDeferred = async { fetchKlines(symbol, timeframe) }
        val topPos = topPosDeferred.await()
        val klines = klinesDeferred.await()

        SymbolTelemetryBundle(
            premiumIndex = prem,
            liveOpenInterest = oi,
            openInterestHist = oiHist,
            globalLongShort = globalLs,
            topTraderPosition = topPos,
            klines = klines
        )
    }

    suspend fun fetchDetailExtras(symbol: String, timeframe: String): SymbolDetailExtra = coroutineScope {
        val period = futuresDataPeriodFor(timeframe)
        val takerDeferred = async {
            runCatching {
                val body = executeGet("$baseUrl/futures/data/takerlongshortRatio?symbol=$symbol&period=$period&limit=1")
                json.decodeFromString<List<TakerLongShortRatioDto>>(body).lastOrNull()?.buySellRatio?.toDoubleOrNull()
            }.getOrNull()
        }
        val topAccDeferred = async {
            runCatching {
                val body = executeGet("$baseUrl/futures/data/topLongShortAccountRatio?symbol=$symbol&period=$period&limit=1")
                json.decodeFromString<List<TopTraderLongShortRatioResponse>>(body).lastOrNull()?.ratioDouble
            }.getOrNull()
        }
        SymbolDetailExtra(
            takerBuySellRatio = takerDeferred.await(),
            topAccountRatio = topAccDeferred.await(),
            fetchedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun fetchPremiumIndex(symbol: String): PremiumIndexResponse {
        val body = executeGet("$baseUrl/fapi/v1/premiumIndex?symbol=$symbol")
        return json.decodeFromString(body)
    }

    suspend fun fetchOpenInterest(symbol: String): OpenInterestResponse {
        val body = executeGet("$baseUrl/fapi/v1/openInterest?symbol=$symbol")
        return json.decodeFromString(body)
    }

    suspend fun fetchOpenInterestHist(symbol: String, timeframe: String): List<OpenInterestHistResponse> {
        val period = futuresDataPeriodFor(timeframe)
        val body = executeGet("$baseUrl/futures/data/openInterestHist?symbol=$symbol&period=$period&limit=50")
        return json.decodeFromString(body)
    }

    suspend fun fetchGlobalLongShort(symbol: String, timeframe: String): List<GlobalLongShortRatioResponse> {
        val period = futuresDataPeriodFor(timeframe)
        val body = executeGet("$baseUrl/futures/data/globalLongShortAccountRatio?symbol=$symbol&period=$period&limit=50")
        return json.decodeFromString(body)
    }

    suspend fun fetchTopTraderPosition(symbol: String, timeframe: String): List<TopTraderLongShortRatioResponse> {
        val period = futuresDataPeriodFor(timeframe)
        val body = executeGet("$baseUrl/futures/data/topLongShortPositionRatio?symbol=$symbol&period=$period&limit=50")
        return json.decodeFromString(body)
    }

    suspend fun fetchKlines(symbol: String, timeframe: String, limit: Int = KLINES_FETCH_LIMIT): List<KlineCandle> {
        val interval = Timeframe.fromApi(timeframe).apiValue
        val safeLimit = limit.coerceIn(1, 99)
        val body = executeGet("$baseUrl/fapi/v1/klines?symbol=$symbol&interval=$interval&limit=$safeLimit")
        val root: JsonArray = json.parseToJsonElement(body).jsonArray
        return root.mapNotNull { elem ->
            val arr = elem.jsonArray
            if (arr.size < 11) return@mapNotNull null
            KlineCandle(
                openTime = arr[0].jsonPrimitive.content.toLongOrNull() ?: 0L,
                open = arr[1].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                high = arr[2].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                low = arr[3].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                close = arr[4].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                volume = arr[5].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                closeTime = arr[6].jsonPrimitive.content.toLongOrNull() ?: 0L,
                quoteVolume = arr[7].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                trades = arr[8].jsonPrimitive.content.toLongOrNull() ?: 0L,
                takerBuyBaseVolume = arr[9].jsonPrimitive.content.toDoubleOrNull() ?: 0.0,
                takerBuyQuoteVolume = arr[10].jsonPrimitive.content.toDoubleOrNull() ?: 0.0
            )
        }
    }

    private suspend fun executeGet(url: String): String {
        var attempt = 0
        while (true) {
            rateLimiter.awaitDispatchGate()
            try {
                return withContext(Dispatchers.IO) {
                    val request = Request.Builder().url(url).get().build()
                    client.newCall(request).execute().use { response ->
                        val code = response.code
                        val bodyStr = response.body?.string().orEmpty()
                        if (code == 429 || code == 418) {
                            val retrySec = response.header("Retry-After")?.toLongOrNull() ?: 15L
                            throw RateLimitTriggeredException(
                                code = code,
                                retryAfterMs = retrySec * 1_000L,
                                message = "HTTP $code rate limited on $url"
                            )
                        }
                        if (!response.isSuccessful) {
                            throw IOException("HTTP $code on $url: $bodyStr")
                        }
                        bodyStr
                    }
                }
            } catch (e: RateLimitTriggeredException) {
                attempt++
                if (attempt > 1) throw e
            }
        }
    }
}
