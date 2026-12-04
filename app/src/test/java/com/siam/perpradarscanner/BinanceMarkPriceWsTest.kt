package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.network.BinanceMarkPriceWsClient
import org.junit.Assert.assertEquals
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
            "wss://fstream.binance.com/market/ws/!markPrice@arr@1s",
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
    fun parseMarkPriceArray_handlesNonArrayOrMalformedJsonSafely() {
        assertTrue(BinanceMarkPriceWsClient.parseMarkPriceArray("{}").isEmpty())
        assertTrue(BinanceMarkPriceWsClient.parseMarkPriceArray("not json").isEmpty())
        assertTrue(BinanceMarkPriceWsClient.parseMarkPriceArray("").isEmpty())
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
