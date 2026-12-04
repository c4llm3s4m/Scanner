package com.siam.perpradarscanner.data.network

import com.siam.perpradarscanner.data.model.LimiterState
import com.siam.perpradarscanner.data.model.RateLimitTelemetry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import okhttp3.Response
import kotlin.math.min

class RateLimitTriggeredException(
    val code: Int,
    val retryAfterMs: Long,
    message: String
) : Exception(message)

class BinanceRateLimiter(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val LIMIT_1M = 2400
        const val SOFT_PACING_THRESHOLD = 1800
        const val GLOBAL_PAUSE_THRESHOLD = 2000
        const val NORMAL_STAGGER_MS = 120L
        const val SOFT_PACING_STAGGER_MS = 450L
        const val ROLLOVER_SAFETY_BUFFER_MS = 1_500L
        const val BACKOFF_BASE_SECONDS = 15L
        const val BACKOFF_429_MAX_SECONDS = 120L
        const val BACKOFF_418_MAX_SECONDS = 300L
    }

    private val stateLock = Any()
    private val slotMutex = Mutex()
    private var activeSymbolSlots = 0

    private val _telemetry = MutableStateFlow(RateLimitTelemetry())
    val telemetry: StateFlow<RateLimitTelemetry> = _telemetry.asStateFlow()

    val interceptor = Interceptor { chain ->
        val response: Response = chain.proceed(chain.request())
        val usedWeight = response.header("X-MBX-USED-WEIGHT-1M")?.toIntOrNull()
        val retryAfterSec = response.header("Retry-After")?.toLongOrNull()
        onHttpResponse(
            statusCode = response.code,
            usedWeightHeader = usedWeight,
            retryAfterSeconds = retryAfterSec
        )
        response
    }

    fun onHttpResponse(
        statusCode: Int,
        usedWeightHeader: Int?,
        retryAfterSeconds: Long?
    ) {
        val now = clockMs()
        synchronized(stateLock) {
            val current = _telemetry.value

            if (statusCode == 429 || statusCode == 418) {
                val nextErrors = current.consecutiveRateErrors + 1
                val backoffSeconds = if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
                    if (statusCode == 418) min(retryAfterSeconds, BACKOFF_418_MAX_SECONDS)
                    else retryAfterSeconds
                } else {
                    val shift = (nextErrors - 1).coerceIn(0, 5)
                    val exp = BACKOFF_BASE_SECONDS * (1L shl shift)
                    val cap = if (statusCode == 418) BACKOFF_418_MAX_SECONDS else BACKOFF_429_MAX_SECONDS
                    min(exp, cap)
                }
                val pauseUntil = now + (backoffSeconds * 1_000L)
                _telemetry.value = current.copy(
                    usedWeight1m = usedWeightHeader ?: current.usedWeight1m,
                    state = LimiterState.BACKOFF,
                    pauseUntilMs = maxOf(current.pauseUntilMs, pauseUntil),
                    lastHttpCode = statusCode,
                    consecutiveRateErrors = nextErrors
                )
                return
            }

            // Successful or non-rate-limit response
            val updatedWeight = usedWeightHeader ?: current.usedWeight1m
            val effectiveWeight = if (current.pauseUntilMs > 0L && now >= current.pauseUntilMs) {
                usedWeightHeader ?: 0
            } else {
                updatedWeight
            }

            // If we are still inside an active BACKOFF window, keep BACKOFF until it expires
            if (current.state == LimiterState.BACKOFF && now < current.pauseUntilMs) {
                _telemetry.value = current.copy(
                    usedWeight1m = effectiveWeight,
                    lastHttpCode = statusCode
                )
                return
            }

            val nextState = when {
                effectiveWeight >= GLOBAL_PAUSE_THRESHOLD -> LimiterState.GLOBAL_PAUSE
                effectiveWeight >= SOFT_PACING_THRESHOLD -> LimiterState.SOFT_PACING
                else -> LimiterState.NORMAL
            }

            val nextPauseUntil = if (nextState == LimiterState.GLOBAL_PAUSE) {
                computeMinuteRolloverMs(now)
            } else {
                0L
            }

            _telemetry.value = RateLimitTelemetry(
                usedWeight1m = effectiveWeight,
                limit1m = LIMIT_1M,
                state = nextState,
                pauseUntilMs = nextPauseUntil,
                lastHttpCode = statusCode,
                consecutiveRateErrors = 0
            )
        }
    }

    fun computeMinuteRolloverMs(nowMs: Long = clockMs()): Long {
        return ((nowMs / 60_000L) + 1L) * 60_000L + ROLLOVER_SAFETY_BUFFER_MS
    }

    fun checkAndResetRolloverIfElapsed() {
        val now = clockMs()
        synchronized(stateLock) {
            val current = _telemetry.value
            if ((current.state == LimiterState.GLOBAL_PAUSE || current.state == LimiterState.BACKOFF) &&
                now >= current.pauseUntilMs
            ) {
                _telemetry.value = current.copy(
                    usedWeight1m = if (current.state == LimiterState.GLOBAL_PAUSE) 0 else current.usedWeight1m,
                    state = if (current.state == LimiterState.GLOBAL_PAUSE) LimiterState.NORMAL else {
                        if (current.usedWeight1m >= SOFT_PACING_THRESHOLD) LimiterState.SOFT_PACING else LimiterState.NORMAL
                    },
                    pauseUntilMs = 0L
                )
            }
        }
    }

    fun maxConcurrentSymbols(): Int {
        checkAndResetRolloverIfElapsed()
        return when (_telemetry.value.state) {
            LimiterState.NORMAL -> 2
            LimiterState.SOFT_PACING -> 1
            LimiterState.GLOBAL_PAUSE, LimiterState.BACKOFF -> 1
        }
    }

    fun interSymbolStaggerMs(): Long {
        checkAndResetRolloverIfElapsed()
        return when (_telemetry.value.state) {
            LimiterState.NORMAL -> NORMAL_STAGGER_MS
            LimiterState.SOFT_PACING -> SOFT_PACING_STAGGER_MS
            LimiterState.GLOBAL_PAUSE, LimiterState.BACKOFF -> SOFT_PACING_STAGGER_MS
        }
    }

    suspend fun awaitDispatchGate() {
        while (true) {
            checkAndResetRolloverIfElapsed()
            val snap = _telemetry.value
            val now = clockMs()
            if ((snap.state == LimiterState.GLOBAL_PAUSE || snap.state == LimiterState.BACKOFF) &&
                now < snap.pauseUntilMs
            ) {
                val waitMs = (snap.pauseUntilMs - now).coerceIn(100L, 1_000L)
                delay(waitMs)
            } else {
                if (snap.state == LimiterState.SOFT_PACING) {
                    delay(120L)
                }
                return
            }
        }
    }

    suspend fun <T> withSymbolSlot(block: suspend () -> T): T {
        while (true) {
            awaitDispatchGate()
            val acquired = slotMutex.withLock {
                val cap = maxConcurrentSymbols()
                if (activeSymbolSlots < cap) {
                    activeSymbolSlots++
                    true
                } else {
                    false
                }
            }
            if (acquired) break
            delay(40L)
        }

        return try {
            block()
        } finally {
            slotMutex.withLock {
                activeSymbolSlots = (activeSymbolSlots - 1).coerceAtLeast(0)
            }
        }
    }
}
