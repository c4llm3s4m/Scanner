package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.network.BinanceMarkPriceWsClient
import com.siam.perpradarscanner.data.network.MarketWsBatch
import com.siam.perpradarscanner.ui.components.TelemetryFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BinanceMarkPriceWsTest {

    @Test
    fun parseMarkPriceArray_parsesValidBinanceEvents_andSkipsInvalidEntries() {
        val samplePayload = """
            [
              {
                "e": "markPriceUpdate",
                "E": 1733320000000,
                "s": "BTCUSDT",
                "p": "98542.15",
                "i": "98510.00",
                "P": "98520.00",
                "r": "0.00012500",
                "T": 1733328000000,
                "st": 1
              },
              {
                "e": "markPriceUpdate",
                "E": 1733320000000,
                "s": "BTCUSD_PERP",
                "p": "98550.00",
                "i": "98510.00",
                "r": "0.00010000",
                "T": 1733328000000,
                "st": 2
              },
              {
                "e": "markPriceUpdate",
                "E": 1733320000000,
                "s": "ETHUSDT",
                "p": "3845.50",
                "i": "3844.10",
                "r": "-0.00005000",
                "T": 1733328000000
              },
              {
                "e": "markPriceUpdate",
                "E": 1733320000000,
                "s": "",
                "p": "100.0"
              },
              {
                "e": "markPriceUpdate",
                "E": 1733320000000,
                "s": "BADUSDT",
                "p": "0"
              }
            ]
        """.trimIndent()

        assertEquals(
            "wss://fstream.binance.com/market/stream?streams=!markPrice@arr@1s/!miniTicker@arr",
            BinanceMarkPriceWsClient.DEFAULT_WS_URL
        )

        val ticks = BinanceMarkPriceWsClient.parseMarkPriceArray(samplePayload)
        assertEquals(2, ticks.size)

        val btc = ticks[0]
        assertEquals("BTCUSDT", btc.symbol)
        assertEquals(98542.15, btc.markPrice, 0.0001)
        assertEquals(98510.00, btc.indexPrice, 0.0001)
        assertEquals(0.000125, btc.fundingRate, 0.0000001)
        assertEquals(1733328000000L, btc.nextFundingTime)

        val premDto = btc.toPremiumIndexResponse()
        assertEquals("BTCUSDT", premDto.symbol)
        assertEquals(98542.15, premDto.markPriceDouble, 0.0001)
        assertEquals(0.000125, premDto.fundingRateDouble, 0.0000001)

        val eth = ticks[1]
        assertEquals("ETHUSDT", eth.symbol)
        assertEquals(3845.50, eth.markPrice, 0.0001)
        assertEquals(-0.00005, eth.fundingRate, 0.0000001)
    }

    @Test
    fun parseMarketBatch_parsesCombinedStreamMarkPriceWrapper() {
        val wrapperPayload = """
            {
              "stream": "!markPrice@arr@1s",
              "data": [
                {
                  "e": "markPriceUpdate",
                  "E": 1733320001000,
                  "s": "SOLUSDT",
                  "p": "234.56",
                  "i": "234.50",
                  "r": "0.00010000",
                  "T": 1733328000000,
                  "st": 1
                },
                {
                  "e": "markPriceUpdate",
                  "E": 1733320001000,
                  "s": "SETTLING",
                  "p": "10.00",
                  "st": 2
                }
              ]
            }
        """.trimIndent()

        val batch = BinanceMarkPriceWsClient.parseMarketBatch(wrapperPayload)
        assertNotNull(batch)
        assertTrue(batch is MarketWsBatch.MarkPrices)
        val markTicks = (batch as MarketWsBatch.MarkPrices).ticks
        assertEquals(1, markTicks.size)
        assertEquals("SOLUSDT", markTicks[0].symbol)
        assertEquals(234.56, markTicks[0].markPrice, 0.0001)
        assertEquals(234.50, markTicks[0].indexPrice, 0.0001)
        assertEquals(0.0001, markTicks[0].fundingRate, 0.000001)
        assertEquals(1733320001000L, markTicks[0].eventTimeMs)

        // Also works through parseMarkPriceArray for combined wrapper payloads
        assertEquals(1, BinanceMarkPriceWsClient.parseMarkPriceArray(wrapperPayload).size)
    }

    @Test
    fun parseMarketBatch_parsesCombinedStreamMiniTickerWrapper() {
        val miniTickerPayload = """
            {
              "stream": "!miniTicker@arr",
              "data": [
                {
                  "e": "24hrMiniTicker",
                  "E": 1733320002000,
                  "s": "SKYAIUSDT",
                  "c": "0.054321",
                  "o": "0.050000",
                  "h": "0.056000",
                  "l": "0.049000",
                  "v": "15000000",
                  "q": "812345.67"
                },
                {
                  "e": "24hrMiniTicker",
                  "E": 1733320002000,
                  "s": "BADUSDT",
                  "c": "0"
                }
              ]
            }
        """.trimIndent()

        val batch = BinanceMarkPriceWsClient.parseMarketBatch(miniTickerPayload)
        assertNotNull(batch)
        assertTrue(batch is MarketWsBatch.MiniTickers)
        val miniTicks = (batch as MarketWsBatch.MiniTickers).ticks
        assertEquals(1, miniTicks.size)
        assertEquals("SKYAIUSDT", miniTicks[0].symbol)
        assertEquals(0.054321, miniTicks[0].lastPrice, 0.0000001)
        assertEquals(812345.67, miniTicks[0].quoteVolume24h, 0.01)
        assertEquals(1733320002000L, miniTicks[0].eventTimeMs)
        assertEquals(1, BinanceMarkPriceWsClient.parseMiniTickerArray(miniTickerPayload).size)
    }

    @Test
    fun parseMarkPriceArray_handlesNonArrayOrMalformedJsonSafely() {
        assertTrue(BinanceMarkPriceWsClient.parseMarkPriceArray("{}").isEmpty())
        assertTrue(BinanceMarkPriceWsClient.parseMarkPriceArray("not json").isEmpty())
        assertTrue(BinanceMarkPriceWsClient.parseMarkPriceArray("").isEmpty())
        assertNull(BinanceMarkPriceWsClient.parseMarketBatch("{}"))
        assertNull(BinanceMarkPriceWsClient.parseMarketBatch("not json"))
    }

    @Test
    fun priceFormatter_usesSixDecimalsBetweenCentAndDollar_andSevenBelowCent() {
        assertEquals("$98542.15", TelemetryFormat.price(98542.15))
        assertEquals("$123.456", TelemetryFormat.price(123.456))
        assertEquals("$1.2345", TelemetryFormat.price(1.2345))
        assertEquals("$0.054321", TelemetryFormat.price(0.054321))
        assertEquals("$0.0012345", TelemetryFormat.price(0.0012345))
    }

    @Test
    fun parseMarkPriceArray_setsNullLastFundingRateWhenROmittedOrNonNumeric() {
        val payload = """
            [
              {
                "e": "markPriceUpdate",
                "E": 1733320000000,
                "s": "NOFUNDUSDT",
                "p": "12.34",
                "i": "12.33",
                "T": 1733328000000
              }
            ]
        """.trimIndent()
        val ticks = BinanceMarkPriceWsClient.parseMarkPriceArray(payload)
        assertEquals(1, ticks.size)
        assertEquals(false, ticks[0].hasFundingRate)
        assertNull(ticks[0].lastFundingRate)
        assertEquals(1733328000000L, ticks[0].nextFundingTimeMs)
    }

    @Test
    fun reconnectBackoff_scalesExponentiallyAndCapsAt30Seconds() {
        assertEquals(2_000L, BinanceMarkPriceWsClient.computeReconnectDelayMs(0))
        assertEquals(4_000L, BinanceMarkPriceWsClient.computeReconnectDelayMs(1))
        assertEquals(8_000L, BinanceMarkPriceWsClient.computeReconnectDelayMs(2))
        assertEquals(16_000L, BinanceMarkPriceWsClient.computeReconnectDelayMs(3))
        assertEquals(30_000L, BinanceMarkPriceWsClient.computeReconnectDelayMs(4))
        assertEquals(30_000L, BinanceMarkPriceWsClient.computeReconnectDelayMs(10))
    }
}
