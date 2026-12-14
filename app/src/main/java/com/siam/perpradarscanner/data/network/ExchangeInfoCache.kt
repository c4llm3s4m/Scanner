package com.siam.perpradarscanner.data.network

import com.siam.perpradarscanner.data.model.LimiterState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class SymbolTradingRules(
    val symbol: String,
    val status: String = STATUS_TRADING,
    val minNotional: Double = DEFAULT_MIN_NOTIONAL,
    val stepSize: Double = DEFAULT_STEP_SIZE,
    val minQty: Double = DEFAULT_MIN_QTY,
    val tickSize: Double = DEFAULT_TICK_SIZE,
    val liquidationFeePct: Double = DEFAULT_LIQUIDATION_FEE_PCT
) {
    companion object {
        const val STATUS_TRADING = "TRADING"
        const val DEFAULT_MIN_NOTIONAL = 5.0
        const val DEFAULT_STEP_SIZE = 0.001
        const val DEFAULT_MIN_QTY = 0.001
        const val DEFAULT_TICK_SIZE = 0.0001
        const val DEFAULT_LIQUIDATION_FEE_PCT = 1.50

        fun defaults(symbol: String, status: String = STATUS_TRADING): SymbolTradingRules =
            SymbolTradingRules(symbol = symbol.trim().uppercase(Locale.US), status = status)
    }
}

data class OrderSizingValidation(
    val isValid: Boolean,
    val roundedQty: Double,
    val effectiveNotionalUsd: Double,
    val reason: String? = null
)

@Serializable
private data class ExchangeInfoMetaPayload(
    val symbols: List<ExchangeSymbolMetaDto> = emptyList()
)

@Serializable
private data class ExchangeSymbolMetaDto(
    val symbol: String = "",
    val contractType: String = "",
    val status: String = "",
    val quoteAsset: String = "",
    val liquidationFee: String? = null,
    val filters: List<ExchangeFilterDto> = emptyList()
)

@Serializable
private data class ExchangeFilterDto(
    val filterType: String = "",
    val tickSize: String? = null,
    val stepSize: String? = null,
    val minQty: String? = null,
    val notional: String? = null,
    val minNotional: String? = null
)

class ExchangeInfoCache(
    private val rateLimiter: BinanceRateLimiter = BinanceRateLimiter(),
    private val baseUrl: String = "https://fapi.binance.com",
    okHttpClient: OkHttpClient? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val refreshMutex = Mutex()
    private val cache = ConcurrentHashMap<String, SymbolTradingRules>()

    @Volatile
    private var lastFetchedAtMs: Long = 0L

    private val client: OkHttpClient = okHttpClient ?: OkHttpClient.Builder()
        .addInterceptor(rateLimiter.interceptor)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    fun getRules(symbol: String): SymbolTradingRules? {
        val key = symbol.trim().uppercase(Locale.US)
        if (key.isEmpty()) return null
        return cache[key]
    }

    fun getRulesOrDefault(symbol: String): SymbolTradingRules {
        val key = symbol.trim().uppercase(Locale.US)
        return cache[key] ?: SymbolTradingRules.defaults(key)
    }

    fun hasCachedRules(): Boolean = cache.isNotEmpty()

    fun snapshot(): Map<String, SymbolTradingRules> = cache.toMap()

    fun updateFromJson(rawJson: String, nowMs: Long = clockMs()): Map<String, SymbolTradingRules> {
        val parsed = parseExchangeInfo(rawJson)
        if (parsed.isNotEmpty()) {
            cache.clear()
            cache.putAll(parsed)
            lastFetchedAtMs = nowMs
        }
        return cache.toMap()
    }

    internal fun putRulesForTesting(rules: SymbolTradingRules, nowMs: Long = clockMs()) {
        cache[rules.symbol.trim().uppercase(Locale.US)] = rules
        lastFetchedAtMs = nowMs
    }

    suspend fun refreshIfNeeded(forceRefresh: Boolean = false): Map<String, SymbolTradingRules> {
        val initialNow = clockMs()
        if (!forceRefresh && cache.isNotEmpty() && (initialNow - lastFetchedAtMs) < TTL_MS) {
            return cache.toMap()
        }

        return refreshMutex.withLock {
            val now = clockMs()
            if (!forceRefresh && cache.isNotEmpty() && (now - lastFetchedAtMs) < TTL_MS) {
                return@withLock cache.toMap()
            }

            rateLimiter.checkAndResetRolloverIfElapsed()
            val limiterSnap = rateLimiter.telemetry.value
            if ((limiterSnap.state == LimiterState.GLOBAL_PAUSE || limiterSnap.state == LimiterState.BACKOFF) &&
                now < limiterSnap.pauseUntilMs
            ) {
                return@withLock cache.toMap()
            }

            val body = runCatching {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("$baseUrl/fapi/v1/exchangeInfo")
                        .get()
                        .build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            return@withContext null
                        }
                        response.body?.string()
                    }
                }
            }.getOrNull()

            if (!body.isNullOrBlank()) {
                val parsed = runCatching { parseExchangeInfo(body) }.getOrDefault(emptyMap())
                if (parsed.isNotEmpty()) {
                    cache.clear()
                    cache.putAll(parsed)
                    lastFetchedAtMs = clockMs()
                }
            }
            cache.toMap()
        }
    }

    companion object {
        const val TTL_MS = 30 * 60 * 1_000L
        const val EXCHANGE_INFO_WEIGHT = 1
        private const val EPSILON = 1e-9

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun parseExchangeInfo(rawJson: String): Map<String, SymbolTradingRules> {
            val decoded = runCatching {
                json.decodeFromString<ExchangeInfoMetaPayload>(rawJson)
            }.getOrNull() ?: return emptyMap()

            val result = LinkedHashMap<String, SymbolTradingRules>(decoded.symbols.size)
            for (dto in decoded.symbols) {
                val symbol = dto.symbol.trim().uppercase(Locale.US)
                if (symbol.isEmpty()) continue
                if (dto.contractType.isNotEmpty() && !dto.contractType.equals("PERPETUAL", ignoreCase = true)) {
                    continue
                }
                if (dto.quoteAsset.isNotEmpty() && !dto.quoteAsset.equals("USDT", ignoreCase = true)) {
                    continue
                }

                var minNotional = SymbolTradingRules.DEFAULT_MIN_NOTIONAL
                var stepSize = SymbolTradingRules.DEFAULT_STEP_SIZE
                var minQty = SymbolTradingRules.DEFAULT_MIN_QTY
                var tickSize = SymbolTradingRules.DEFAULT_TICK_SIZE

                for (filter in dto.filters) {
                    when (filter.filterType.uppercase(Locale.US)) {
                        "MIN_NOTIONAL" -> {
                            val parsed = (filter.notional ?: filter.minNotional)
                                ?.toDoubleOrNull()
                                ?.takeIf { it.isFinite() && it > 0.0 }
                            if (parsed != null) minNotional = parsed
                        }
                        "LOT_SIZE" -> {
                            val parsedStep = filter.stepSize
                                ?.toDoubleOrNull()
                                ?.takeIf { it.isFinite() && it > 0.0 }
                            val parsedMinQty = filter.minQty
                                ?.toDoubleOrNull()
                                ?.takeIf { it.isFinite() && it > 0.0 }
                            if (parsedStep != null) stepSize = parsedStep
                            if (parsedMinQty != null) minQty = parsedMinQty
                        }
                        "PRICE_FILTER" -> {
                            val parsedTick = filter.tickSize
                                ?.toDoubleOrNull()
                                ?.takeIf { it.isFinite() && it > 0.0 }
                            if (parsedTick != null) tickSize = parsedTick
                        }
                    }
                }

                val liqFeePct = dto.liquidationFee
                    ?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it >= 0.0 }
                    ?.times(100.0)
                    ?: SymbolTradingRules.DEFAULT_LIQUIDATION_FEE_PCT

                val status = dto.status.trim().ifEmpty { SymbolTradingRules.STATUS_TRADING }
                result[symbol] = SymbolTradingRules(
                    symbol = symbol,
                    status = status,
                    minNotional = minNotional,
                    stepSize = stepSize,
                    minQty = minQty,
                    tickSize = tickSize,
                    liquidationFeePct = liqFeePct
                )
            }
            return result
        }

        fun roundToStep(
            value: Double,
            step: Double,
            roundingMode: RoundingMode = RoundingMode.HALF_UP
        ): Double {
            if (!value.isFinite()) return value
            if (!step.isFinite() || step <= 0.0) return value
            val bdValue = BigDecimal.valueOf(value)
            val bdStep = BigDecimal.valueOf(step)
            if (bdStep.compareTo(BigDecimal.ZERO) <= 0) return value
            val units = bdValue.divide(bdStep, 0, roundingMode)
            return units.multiply(bdStep).stripTrailingZeros().toDouble()
        }

        fun roundPriceToTick(price: Double, tickSize: Double): Double =
            roundToStep(price, tickSize, RoundingMode.HALF_UP)

        fun roundQtyToStep(qty: Double, stepSize: Double): Double =
            roundToStep(qty, stepSize, RoundingMode.DOWN)

        fun validateOrderSizing(
            marginUsd: Double,
            leverage: Int,
            entryPrice: Double,
            rules: SymbolTradingRules
        ): OrderSizingValidation {
            if (!marginUsd.isFinite() || marginUsd <= 0.0 ||
                leverage <= 0 ||
                !entryPrice.isFinite() || entryPrice <= 0.0
            ) {
                return OrderSizingValidation(
                    isValid = false,
                    roundedQty = 0.0,
                    effectiveNotionalUsd = 0.0,
                    reason = "Invalid margin/leverage/price inputs"
                )
            }

            val rawNotional = marginUsd * leverage
            val rawQty = rawNotional / entryPrice
            val qty = roundQtyToStep(rawQty, rules.stepSize)
            val effectiveNotional = qty * entryPrice

            if (!qty.isFinite() || qty <= 0.0 || qty + EPSILON < rules.minQty) {
                return OrderSizingValidation(
                    isValid = false,
                    roundedQty = qty,
                    effectiveNotionalUsd = effectiveNotional,
                    reason = "Qty ${formatDecimal(qty)} < minQty ${formatDecimal(rules.minQty)}"
                )
            }
            if (!effectiveNotional.isFinite() || effectiveNotional + EPSILON < rules.minNotional) {
                return OrderSizingValidation(
                    isValid = false,
                    roundedQty = qty,
                    effectiveNotionalUsd = effectiveNotional,
                    reason = "Notional ${"%.2f".format(Locale.US, effectiveNotional)} < minNotional ${"%.2f".format(Locale.US, rules.minNotional)}"
                )
            }

            return OrderSizingValidation(
                isValid = true,
                roundedQty = qty,
                effectiveNotionalUsd = effectiveNotional,
                reason = null
            )
        }

        private fun formatDecimal(value: Double): String =
            if (!value.isFinite()) "0" else BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }
}
