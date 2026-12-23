package com.siam.perpradarscanner.data.model

import kotlinx.serialization.Serializable

enum class UniversePreset(val label: String, val maxSymbols: Int) {
    TOP_20_VOL("Top 20 by Vol (24h)", 20),
    TOP_30_VOL("Top 30 by Vol (24h)", 30),
    MID_CAP_ACTIVE("Mid-Cap Active (Rank 31–80 Vol)", 30),
    TOP_GAINERS_24H("Top 25 Gainers (24h%)", 25),
    TOP_LOSERS_24H("Top 25 Losers (24h%)", 25),
    TOP_MOVERS_24H("Top 25 Movers (|24h%|)", 25),
    TOP_TRADES_24H("Top 25 Trade Activity (24h)", 25),
    EXTREME_POS_FUNDING("Top 25 High +Funding", 25),
    EXTREME_NEG_FUNDING("Top 25 Deep -Funding", 25),
    PINNED_ONLY("Pinned Symbols Only", Int.MAX_VALUE)
}

enum class ScanCadence(val seconds: Int, val label: String) {
    SEC_30(30, "30s"),
    SEC_45(45, "45s"),
    SEC_60(60, "60s"),
    MANUAL(0, "Manual")
}

enum class ScannerFilter(val label: String) {
    ALL("ALL"),
    PINNED_ONLY("PINNED ONLY"),
    VOL_ACTIVE("VOL ACTIVE (≥1.0x)"),
    EARLY_BULL_ONLY("EARLY BULL ONLY"),
    CLEAN_EARLY_BULL("CLEAN EARLY BULL"),
    A_PLUS_LONG("A+ LONG"),
    NEAR_EARLY_BULL("NEAR EARLY BULL"),
    EARLY_BEAR_ONLY("EARLY BEAR ONLY"),
    CLEAN_EARLY_BEAR("CLEAN EARLY BEAR"),
    A_PLUS_SHORT("A+ SHORT"),
    HIGH_TRADEABILITY("HIGH TRADEABILITY")
}

enum class SortColumn(val label: String, val subtitle: String) {
    TRADE("Tradeability", "Card 8 directional edge minus crowding risk"),
    VALT_VOL_SCALE("Vol Scale / Intensity", "VALT 20-bar volatility scale & raw candle intensity"),
    STAGE("Campaign Stage", "Hysteresis-confirmed V5 flow campaign stage"),
    STRUCT("Structural", "Longer-horizon positioning & SMPE direction"),
    TACT("Tactical", "Short-term flow deviation & OI reaction"),
    INV("Inventory", "Capital delta & 20-bar OI expansion alignment"),
    CROWD("Crowding Risk", "Funding, mark/index basis & retail skew"),
    OI_DELTA("OI Δ% / 20b", "Short-term open interest change"),
    EFFORT("Vol / Flow", "Wyckoff effort ratio vs 20-bar average"),
    PRICE("Price / TF Δ%", "Live mark price & active timeframe delta"),
    PIN("Pinned", "Starred / pinned symbols first"),
    SYMBOL("Symbol", "Alphabetical contract ticker")
}

@Serializable
enum class WarningFlag(val label: String, val detailLabel: String = label) {
    LOW_TRADEABILITY("LOW TRADEABILITY"),
    LONG_TRAP("LONG TRAP"),
    SQUEEZE_RISK("SQUEEZE RISK"),
    LEVERAGED_STANDOFF("LEVERAGED STANDOFF"),
    DEAD_MARKET("DEAD MKT", "DEAD MARKET (VolScale < 1.0x)")
}

enum class BearSubStage(val label: String) {
    NONE(""),
    EARLY_BEAR("EARLY BEAR"),
    ESTABLISHED_BEAR("ESTABLISHED BEAR")
}

data class GateCheckItem(
    val label: String,
    val passed: Boolean,
    val detail: String
)

data class CleanGateChecklist(
    val isClean: Boolean = false,
    val gate1Passed: Boolean = false,
    val gate2Passed: Boolean = false,
    val gate3Passed: Boolean = false,
    val gates: List<GateCheckItem> = emptyList()
)

data class StageHysteresisState(
    val confirmedStage: String,
    val confirmedBearSubStage: BearSubStage = BearSubStage.NONE,
    val pendingStage: String? = null,
    val pendingBearSubStage: BearSubStage? = null,
    val pendingCount: Int = 0
)

data class StageTransitionEvent(
    val id: Long,
    val timestampMs: Long,
    val symbol: String,
    val timeframe: String,
    val fromStage: String,
    val toStage: String,
    val tradeabilityScore: Int,
    val tradeabilityTier: String,
    val price: Double
)

data class ScannerRowState(
    val symbol: String,
    val timeframe: String,
    val livePrice: Double,
    val activeCandleOpen: Double = 0.0,
    val priceChange24hPct: Double,
    val quoteVolume24h: Double,
    val isPinned: Boolean,
    val card3: Card3SmpeState,
    val card6: Card6OiFlowRegimeState,
    val card7: Card7OrderFlowRegimeState,
    val card8: Card8FlowConsensusState,
    val valtState: ValtVolatilityState = ValtVolatilityState(),
    val confirmedStage: String,
    val confirmedBearSubStage: BearSubStage,
    val pendingStage: String?,
    val pendingBearSubStage: BearSubStage?,
    val pendingCount: Int,
    val warningFlags: List<WarningFlag>,
    val isChoppy: Boolean,
    val cleanBullChecklist: CleanGateChecklist,
    val cleanBearChecklist: CleanGateChecklist,
    val isAPlusLongSignal: Boolean = false,
    val isAPlusShortSignal: Boolean = false,
    val isNearEarlyBull: Boolean,
    val recentKlines: List<KlineCandle> = emptyList(),
    val updatedAtMs: Long,
    val barElapsedRatio: Double? = null,
    val effortPace: Double? = null,
    val closedEffortRatio: Double? = null,
    val maxClosedEffortRatio20: Double? = null,
    val srRangePos50: Double? = null,
    val srRangePos20: Double? = null,
    val srDistToLow20Pct: Double? = null,
    val closed5mSrRangePos50: Double? = null,
    val closed5mSrDistToLow20Pct: Double? = null,
    val rangeWidth20Pct: Double? = null,
    val ret1Pct: Double? = null,
    val closed5mOiDeltaPct: Double? = null,
    val closed5mOiDelta20Pct: Double? = null,
    val closedDeltaPct: Double? = null,
    val pazBlendAb: Double? = null,
    val oiDeltaStreakScans: Int = 0,
    val symbolCapturedAtMs: Long = 0L
)

enum class LimiterState {
    NORMAL,
    SOFT_PACING,
    GLOBAL_PAUSE,
    BACKOFF
}

enum class WsConnectionState(val label: String) {
    DISCONNECTED("WS: OFF"),
    CONNECTING("WS: CONNECTING"),
    CONNECTED("WS: LIVE"),
    RECONNECTING("WS: RECONNECT")
}

data class RateLimitTelemetry(
    val usedWeight1m: Int = 0,
    val limit1m: Int = 2400,
    val state: LimiterState = LimiterState.NORMAL,
    val pauseUntilMs: Long = 0L,
    val lastHttpCode: Int? = null,
    val consecutiveRateErrors: Int = 0
)

data class SymbolDetailExtra(
    val takerBuySellRatio: Double? = null,
    val topAccountRatio: Double? = null,
    val fetchedAtMs: Long = 0L
)
