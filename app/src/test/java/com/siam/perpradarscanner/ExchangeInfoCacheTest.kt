package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.network.BinanceRateLimiter
import com.siam.perpradarscanner.data.network.ExchangeInfoCache
import com.siam.perpradarscanner.data.network.SymbolTradingRules
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class ExchangeInfoCacheTest {

    private val sampleExchangeInfoJson = """
        {
          "symbols": [
            {
              "symbol": "BTCUSDT",
              "contractType": "PERPETUAL",
              "status": "TRADING",
              "quoteAsset": "USDT",
              "liquidationFee": "0.0125",
              "filters": [
                {"filterType": "PRICE_FILTER", "tickSize": "0.10"},
                {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                {"filterType": "MIN_NOTIONAL", "notional": "100"}
              ]
            },
            {
              "symbol": "ETHUSDT",
              "contractType": "PERPETUAL",
              "status": "SETTLING",
              "quoteAsset": "USDT",
              "liquidationFee": "0.0200",
              "filters": [
                {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                {"filterType": "MIN_NOTIONAL", "minNotional": "20"}
              ]
            },
            {
              "symbol": "BTCUSDT_260626",
              "contractType": "CURRENT_QUARTER",
              "status": "TRADING",
              "quoteAsset": "USDT",
              "filters": []
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parseExchangeInfo_extractsFiltersLiquidationFeeAndStatus_filteringNonPerpUsdt() {
        val parsed = ExchangeInfoCache.parseExchangeInfo(sampleExchangeInfoJson)
        assertEquals(2, parsed.size)
        assertNull(parsed["BTCUSDT_260626"])

        val btc = parsed["BTCUSDT"]
        assertNotNull(btc)
        requireNotNull(btc)
        assertEquals("TRADING", btc.status)
        assertEquals(100.0, btc.minNotional, 1e-9)
        assertEquals(0.001, btc.stepSize, 1e-9)
        assertEquals(0.001, btc.minQty, 1e-9)
        assertEquals(0.10, btc.tickSize, 1e-9)
        assertEquals(1.25, btc.liquidationFeePct, 1e-9)

        val eth = parsed["ETHUSDT"]
        assertNotNull(eth)
        requireNotNull(eth)
        assertEquals("SETTLING", eth.status)
        assertEquals(20.0, eth.minNotional, 1e-9)
        assertEquals(0.01, eth.tickSize, 1e-9)
        assertEquals(2.0, eth.liquidationFeePct, 1e-9)
    }

    @Test
    fun bigDecimalRoundingAndOrderSizingValidation_enforcesStepAndMinNotional() {
        assertEquals(0.123, ExchangeInfoCache.roundQtyToStep(0.12399, 0.001), 1e-12)
        assertEquals(123.4, ExchangeInfoCache.roundPriceToTick(123.44, 0.10), 1e-12)
        assertEquals(123.5, ExchangeInfoCache.roundPriceToTick(123.46, 0.10), 1e-12)

        val rules = SymbolTradingRules(
            symbol = "SOLUSDT",
            status = "TRADING",
            minNotional = 5.0,
            stepSize = 0.01,
            minQty = 0.01,
            tickSize = 0.01,
            liquidationFeePct = 1.5
        )

        // $1 margin * 3x = $3 notional < $5 minNotional -> invalid
        val tooSmall = ExchangeInfoCache.validateOrderSizing(
            marginUsd = 1.0,
            leverage = 3,
            entryPrice = 100.0,
            rules = rules
        )
        assertFalse(tooSmall.isValid)
        assertEquals(0.03, tooSmall.roundedQty, 1e-9)
        assertEquals(3.0, tooSmall.effectiveNotionalUsd, 1e-9)

        // Qty rounds down to 0.09 ($9 notional >= $5 minNotional) -> valid
        val valid = ExchangeInfoCache.validateOrderSizing(
            marginUsd = 3.0,
            leverage = 3,
            entryPrice = 99.0,
            rules = rules
        )
        assertTrue(valid.isValid)
        assertEquals(0.09, valid.roundedQty, 1e-9)
        assertEquals(8.91, valid.effectiveNotionalUsd, 1e-9)
    }

    @Test
    fun refreshIfNeeded_cachesFor30Minutes_andRetainsStaleCacheOnServerError() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody(sampleExchangeInfoJson))
            server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))

            val clock = AtomicLong(100_000L)
            val cache = ExchangeInfoCache(
                rateLimiter = BinanceRateLimiter(),
                baseUrl = server.url("/").toString().trimEnd('/'),
                clockMs = { clock.get() }
            )

            // Uncached fallback returns safe defaults
            val defaultRules = cache.getRulesOrDefault("ADAUSDT")
            assertEquals("TRADING", defaultRules.status)
            assertEquals(5.0, defaultRules.minNotional, 1e-9)

            // First fetch populates cache
            val first = cache.refreshIfNeeded()
            assertEquals(2, first.size)
            assertEquals(1, server.requestCount)

            // Within 30-min TTL -> no duplicate HTTP request
            clock.addAndGet(15 * 60_000L)
            val cached = cache.refreshIfNeeded()
            assertEquals(2, cached.size)
            assertEquals(1, server.requestCount)

            // Past 30-min TTL + HTTP 500 -> retains stale cache without crashing
            clock.addAndGet(20 * 60_000L)
            val retained = cache.refreshIfNeeded()
            assertEquals(2, retained.size)
            assertEquals(2, server.requestCount)
            assertEquals(100.0, cache.getRules("BTCUSDT")?.minNotional ?: 0.0, 1e-9)
        } finally {
            server.shutdown()
        }
    }
}
