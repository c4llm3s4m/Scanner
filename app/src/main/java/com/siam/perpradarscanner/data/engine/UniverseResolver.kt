package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.Ticker24hrResponse
import com.siam.perpradarscanner.data.model.UniversePreset
import kotlin.math.abs

object UniverseResolver {
    const val MIN_LIQUIDITY_USDT = 5_000_000.0

    fun resolvePresetSymbols(
        preset: UniversePreset,
        validTickers: List<Ticker24hrResponse>,
        premiumIndices: List<PremiumIndexResponse> = emptyList()
    ): List<String> = when (preset) {
        UniversePreset.TOP_20_VOL -> validTickers
            .sortedByDescending { it.quoteVolumeDouble }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.TOP_30_VOL -> validTickers
            .sortedByDescending { it.quoteVolumeDouble }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.MID_CAP_ACTIVE -> validTickers
            .sortedByDescending { it.quoteVolumeDouble }
            .drop(30)
            .take(50)
            .filter { it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
            .sortedByDescending { abs(it.priceChangePercentDouble) }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.TOP_GAINERS_24H -> validTickers
            .filter { it.priceChangePercentDouble > 0.0 && it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
            .sortedByDescending { it.priceChangePercentDouble }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.TOP_LOSERS_24H -> validTickers
            .filter { it.priceChangePercentDouble < 0.0 && it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
            .sortedBy { it.priceChangePercentDouble }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.TOP_MOVERS_24H -> validTickers
            .filter { it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
            .sortedByDescending { abs(it.priceChangePercentDouble) }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.TOP_TRADES_24H -> validTickers
            .filter { it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
            .sortedByDescending { it.count }
            .take(preset.maxSymbols)
            .map { it.symbol }

        UniversePreset.EXTREME_POS_FUNDING -> {
            val liquidSymbols = validTickers
                .filter { it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
                .map { it.symbol }
                .toHashSet()
            premiumIndices
                .filter { it.symbol in liquidSymbols }
                .sortedByDescending { it.fundingRateDouble }
                .take(preset.maxSymbols)
                .map { it.symbol }
        }

        UniversePreset.EXTREME_NEG_FUNDING -> {
            val liquidSymbols = validTickers
                .filter { it.quoteVolumeDouble >= MIN_LIQUIDITY_USDT }
                .map { it.symbol }
                .toHashSet()
            premiumIndices
                .filter { it.symbol in liquidSymbols }
                .sortedBy { it.fundingRateDouble }
                .take(preset.maxSymbols)
                .map { it.symbol }
        }

        UniversePreset.PINNED_ONLY -> emptyList()
    }

    fun buildScanQueue(
        pinnedSymbols: Set<String>,
        validSymbolSet: Set<String>,
        presetSymbols: List<String>
    ): List<String> {
        val validPinned = pinnedSymbols.filter { it in validSymbolSet }.sorted()
        return (validPinned + presetSymbols).distinct()
    }
}
