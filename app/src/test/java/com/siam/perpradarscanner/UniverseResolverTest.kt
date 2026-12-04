package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.UniverseResolver
import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.Ticker24hrResponse
import com.siam.perpradarscanner.data.model.UniversePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniverseResolverTest {

    private fun buildSampleTickers(): List<Ticker24hrResponse> {
        val list = mutableListOf<Ticker24hrResponse>()
        // Create 90 liquid symbols (rank 1..90 by quoteVolume)
        for (i in 1..90) {
            val vol = (100 - i) * 10_000_000.0 // 990M down to 100M
            val chg = when {
                i == 45 -> 38.0 // Mid-cap active mover (e.g. BLUAIUSDT equivalent)
                i == 50 -> -31.0
                i % 2 == 0 -> (i % 15).toDouble()
                else -> -((i % 12) + 1).toDouble()
            }
            list.add(
                Ticker24hrResponse(
                    symbol = "SYM${i}USDT",
                    priceChangePercent = chg.toString(),
                    lastPrice = "10.0",
                    quoteVolume = vol.toString(),
                    count = (100_000L - i * 500L)
                )
            )
        }
        // Add an illiquid outlier with huge % move and huge funding (< 5M vol)
        list.add(
            Ticker24hrResponse(
                symbol = "ILLIQUIDUSDT",
                priceChangePercent = "95.0",
                lastPrice = "0.01",
                quoteVolume = "2000000.0",
                count = 999_999L
            )
        )
        return list
    }

    @Test
    fun topVolPresets_respectMaxSymbols() {
        val tickers = buildSampleTickers()
        val top20 = UniverseResolver.resolvePresetSymbols(UniversePreset.TOP_20_VOL, tickers)
        assertEquals(20, top20.size)
        assertEquals("SYM1USDT", top20.first())
        assertEquals("SYM20USDT", top20.last())

        val top30 = UniverseResolver.resolvePresetSymbols(UniversePreset.TOP_30_VOL, tickers)
        assertEquals(30, top30.size)
        assertEquals("SYM1USDT", top30.first())
        assertEquals("SYM30USDT", top30.last())
    }

    @Test
    fun midCapActive_slicesRank31To80_andOrdersByAbsMove() {
        val tickers = buildSampleTickers()
        val midCaps = UniverseResolver.resolvePresetSymbols(UniversePreset.MID_CAP_ACTIVE, tickers)

        assertEquals(30, midCaps.size)
        assertEquals("SYM45USDT", midCaps[0]) // +38%
        assertEquals("SYM50USDT", midCaps[1]) // -31%
        assertFalse(midCaps.contains("SYM1USDT"))
        assertFalse(midCaps.contains("SYM30USDT"))
        assertFalse(midCaps.contains("SYM85USDT"))
        assertFalse(midCaps.contains("ILLIQUIDUSDT"))
    }

    @Test
    fun gainersLosersMoversTrades_filterLiquidityAndSortCorrectly() {
        val tickers = buildSampleTickers()

        val gainers = UniverseResolver.resolvePresetSymbols(UniversePreset.TOP_GAINERS_24H, tickers)
        assertEquals(25, gainers.size)
        assertEquals("SYM45USDT", gainers.first())
        assertFalse(gainers.contains("ILLIQUIDUSDT"))

        val losers = UniverseResolver.resolvePresetSymbols(UniversePreset.TOP_LOSERS_24H, tickers)
        assertEquals(25, losers.size)
        assertEquals("SYM50USDT", losers.first())

        val movers = UniverseResolver.resolvePresetSymbols(UniversePreset.TOP_MOVERS_24H, tickers)
        assertEquals(25, movers.size)
        assertEquals(listOf("SYM45USDT", "SYM50USDT"), movers.take(2))
        assertFalse(movers.contains("ILLIQUIDUSDT"))

        val trades = UniverseResolver.resolvePresetSymbols(UniversePreset.TOP_TRADES_24H, tickers)
        assertEquals(25, trades.size)
        assertEquals("SYM1USDT", trades.first())
        assertFalse(trades.contains("ILLIQUIDUSDT"))
    }

    @Test
    fun fundingPresets_rankExtremePositiveAndNegative_excludingIlliquid() {
        val tickers = buildSampleTickers()
        val premList = listOf(
            PremiumIndexResponse(symbol = "ILLIQUIDUSDT", lastFundingRate = "0.0200"),
            PremiumIndexResponse(symbol = "SYM10USDT", lastFundingRate = "0.0085"),
            PremiumIndexResponse(symbol = "SYM20USDT", lastFundingRate = "0.0040"),
            PremiumIndexResponse(symbol = "SYM30USDT", lastFundingRate = "-0.0095"),
            PremiumIndexResponse(symbol = "SYM40USDT", lastFundingRate = "-0.0030")
        )

        val pos = UniverseResolver.resolvePresetSymbols(UniversePreset.EXTREME_POS_FUNDING, tickers, premList)
        assertFalse(pos.contains("ILLIQUIDUSDT"))
        assertEquals("SYM10USDT", pos.first())

        val neg = UniverseResolver.resolvePresetSymbols(UniversePreset.EXTREME_NEG_FUNDING, tickers, premList)
        assertFalse(neg.contains("ILLIQUIDUSDT"))
        assertEquals("SYM30USDT", neg.first())
    }

    @Test
    fun pinnedOnly_and_scanQueue_prioritizePinnedFirstWithoutDuplicates() {
        val tickers = buildSampleTickers()
        val pinnedPreset = UniverseResolver.resolvePresetSymbols(UniversePreset.PINNED_ONLY, tickers)
        assertTrue(pinnedPreset.isEmpty())

        val validSet = tickers.map { it.symbol }.toSet()
        val queue = UniverseResolver.buildScanQueue(
            pinnedSymbols = setOf("SYM88USDT", "SYM1USDT", "INVALIDUSDT"),
            validSymbolSet = validSet,
            presetSymbols = listOf("SYM1USDT", "SYM2USDT", "SYM3USDT")
        )
        assertEquals(listOf("SYM1USDT", "SYM88USDT", "SYM2USDT", "SYM3USDT"), queue)
    }
}
