package com.siam.perpradarscanner.data.model

import kotlinx.serialization.Serializable

enum class Timeframe(val apiValue: String, val label: String, val durationMs: Long) {
    TF_1M("1m", "1m", 60_000L),
    TF_5M("5m", "5m", 300_000L),
    TF_15M("15m", "15m", 900_000L),
    TF_30M("30m", "30m", 1_800_000L),
    TF_1H("1h", "1h", 3_600_000L),
    TF_4H("4h", "4h", 14_400_000L),
    TF_1D("1d", "1D", 86_400_000L);

    companion object {
        fun fromApi(value: String): Timeframe =
            entries.firstOrNull { it.apiValue.equals(value.trim(), ignoreCase = true) } ?: TF_5M

        fun durationMsFor(tf: String): Long = fromApi(tf).durationMs
    }
}

@Serializable
data class ExchangeInfoResponse(
    val symbols: List<ExchangeSymbolInfo> = emptyList()
)

@Serializable
data class ExchangeSymbolInfo(
    val symbol: String,
    val contractType: String = "",
    val status: String = "",
    val quoteAsset: String = "",
    val baseAsset: String = ""
)

@Serializable
data class Ticker24hrResponse(
    val symbol: String,
    val priceChangePercent: String = "0",
    val lastPrice: String = "0",
    val quoteVolume: String = "0",
    val volume: String = "0",
    val count: Long = 0L
) {
    val quoteVolumeDouble: Double get() = quoteVolume.toDoubleOrNull() ?: 0.0
    val priceChangePercentDouble: Double get() = priceChangePercent.toDoubleOrNull() ?: 0.0
    val lastPriceDouble: Double get() = lastPrice.toDoubleOrNull() ?: 0.0
}

@Serializable
data class PremiumIndexResponse(
    val symbol: String = "",
    val markPrice: String = "0",
    val indexPrice: String = "0",
    val lastFundingRate: String = "0",
    val nextFundingTime: Long = 0L
) {
    val markPriceDouble: Double get() = markPrice.toDoubleOrNull() ?: 0.0
    val indexPriceDouble: Double get() = indexPrice.toDoubleOrNull() ?: 0.0
    val fundingRateDouble: Double get() = lastFundingRate.toDoubleOrNull() ?: 0.0
}

@Serializable
data class OpenInterestResponse(
    val symbol: String = "",
    val openInterest: String = "0",
    val time: Long = 0L
) {
    val openInterestDouble: Double get() = openInterest.toDoubleOrNull() ?: 0.0
}

@Serializable
data class OpenInterestHistResponse(
    val symbol: String = "",
    val sumOpenInterest: String = "0",
    val sumOpenInterestValue: String = "0",
    val timestamp: Long = 0L
) {
    val oiContractsDouble: Double get() = sumOpenInterest.toDoubleOrNull() ?: 0.0
    val oiNotionalDouble: Double get() = sumOpenInterestValue.toDoubleOrNull() ?: 0.0
}

@Serializable
data class GlobalLongShortRatioResponse(
    val symbol: String = "",
    val longShortRatio: String = "1.0",
    val longAccount: String = "0.5",
    val shortAccount: String = "0.5",
    val timestamp: Long = 0L
) {
    val ratioDouble: Double get() = longShortRatio.toDoubleOrNull() ?: 1.0
}

@Serializable
data class TopTraderLongShortRatioResponse(
    val symbol: String = "",
    val longShortRatio: String = "1.0",
    val longAccount: String? = null,
    val shortAccount: String? = null,
    val longPosition: String? = null,
    val shortPosition: String? = null,
    val timestamp: Long = 0L
) {
    val ratioDouble: Double get() = longShortRatio.toDoubleOrNull() ?: 1.0
    val effectiveLong: Double
        get() = (longAccount ?: longPosition ?: "0.5").toDoubleOrNull() ?: 0.5
    val effectiveShort: Double
        get() = (shortAccount ?: shortPosition ?: "0.5").toDoubleOrNull() ?: 0.5
}

data class KlineCandle(
    val openTime: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val closeTime: Long,
    val quoteVolume: Double,
    val trades: Long,
    val takerBuyBaseVolume: Double,
    val takerBuyQuoteVolume: Double
) {
    val takerSellBaseVolume: Double = (volume - takerBuyBaseVolume).coerceAtLeast(0.0)
    val volumeDelta: Double = takerBuyBaseVolume - takerSellBaseVolume
    val priceChangePct: Double = if (open > 0.0) ((close - open) / open) * 100.0 else 0.0
}
