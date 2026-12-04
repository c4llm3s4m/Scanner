package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.model.LimiterState
import com.siam.perpradarscanner.data.network.BinanceRateLimiter
import org.junit.Assert.assertEquals
import org.junit.Test

class BinanceRateLimiterTest {

    @Test
    fun normal_softPacing_and_globalPause_minuteRollover() {
        var fakeNow = 120_000L // exact minute boundary: next rollover = 180_000 + 1_500 = 181_500
        val limiter = BinanceRateLimiter(clockMs = { fakeNow })

        limiter.onHttpResponse(200, usedWeightHeader = 1200, retryAfterSeconds = null)
        assertEquals(LimiterState.NORMAL, limiter.telemetry.value.state)
        assertEquals(2, limiter.maxConcurrentSymbols())
        assertEquals(120L, limiter.interSymbolStaggerMs())

        limiter.onHttpResponse(200, usedWeightHeader = 1850, retryAfterSeconds = null)
        assertEquals(LimiterState.SOFT_PACING, limiter.telemetry.value.state)
        assertEquals(1, limiter.maxConcurrentSymbols())
        assertEquals(450L, limiter.interSymbolStaggerMs())

        limiter.onHttpResponse(200, usedWeightHeader = 2050, retryAfterSeconds = null)
        assertEquals(LimiterState.GLOBAL_PAUSE, limiter.telemetry.value.state)
        assertEquals(181_500L, limiter.telemetry.value.pauseUntilMs)

        // Before rollover completes -> still paused
        fakeNow = 180_000L
        limiter.checkAndResetRolloverIfElapsed()
        assertEquals(LimiterState.GLOBAL_PAUSE, limiter.telemetry.value.state)

        // Past 1.5s safety buffer -> resets weight and resumes NORMAL
        fakeNow = 181_500L
        limiter.checkAndResetRolloverIfElapsed()
        assertEquals(LimiterState.NORMAL, limiter.telemetry.value.state)
        assertEquals(0, limiter.telemetry.value.usedWeight1m)
    }

    @Test
    fun http429And418_backoff_respectsRetryAfter_andExponentialCap() {
        var fakeNow = 1_000_000L
        val limiter = BinanceRateLimiter(clockMs = { fakeNow })

        // 429 with Retry-After header (seconds)
        limiter.onHttpResponse(429, usedWeightHeader = 2400, retryAfterSeconds = 25L)
        assertEquals(LimiterState.BACKOFF, limiter.telemetry.value.state)
        assertEquals(429, limiter.telemetry.value.lastHttpCode)
        assertEquals(fakeNow + 25_000L, limiter.telemetry.value.pauseUntilMs)

        // 429 without Retry-After -> exponential: 2nd error = 30s
        fakeNow += 26_000L
        limiter.onHttpResponse(429, usedWeightHeader = null, retryAfterSeconds = null)
        assertEquals(LimiterState.BACKOFF, limiter.telemetry.value.state)
        assertEquals(fakeNow + 30_000L, limiter.telemetry.value.pauseUntilMs)

        // 418 without Retry-After -> 3rd error = 60s, capped at 300s on high consecutive counts
        fakeNow += 31_000L
        limiter.onHttpResponse(418, usedWeightHeader = null, retryAfterSeconds = null)
        assertEquals(fakeNow + 60_000L, limiter.telemetry.value.pauseUntilMs)

        // Jump consecutive errors up to cap (300s for 418)
        repeat(4) {
            fakeNow += 310_000L
            limiter.onHttpResponse(418, usedWeightHeader = null, retryAfterSeconds = null)
        }
        assertEquals(fakeNow + 300_000L, limiter.telemetry.value.pauseUntilMs)
    }
}
