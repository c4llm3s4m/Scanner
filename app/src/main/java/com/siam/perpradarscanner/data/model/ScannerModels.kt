package com.siam.perpradarscanner.data.model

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
    EARLY_BULL_ONLY("EARLY BULL ONLY"),
    CLEAN_EARLY_BULL("CLEAN EARLY BULL"),
    NEAR_EARLY_BULL("NEAR EARLY BULL"),
    EARLY_BEAR_ONLY("EARLY BEAR ONLY"),
    CLEAN_EARLY_BEAR("CLEAN EARLY BEAR"),
    HIGH_TRADEABILITY("HIGH TRADEABILITY")
}

enum class SortColumn {
    PIN,
    SYMBOL,
    PRICE,
    STAGE,
    STRUCT,
    TACT,
    INV,
    CROWD,
    TRADE,
    OI_DELTA,
    EFFORT
}

enum class WarningFlag(val label: String) {
    LOW_TRADEABILITY("LOW TRADEABILITY"),
    LONG_TRAP("LONG TRAP"),
    SQUEEZE_RISK("SQUEEZE RISK"),
    LEVERAGED_STANDOFF("LEVERAGED STANDOFF")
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
    val priceChange24hPct: Double,
    val quoteVolume24h: Double,
    val isPinned: Boolean,
    val card3: Card3SmpeState,
    val card6: Card6OiFlowRegimeState,
    val card7: Card7OrderFlowRegimeState,
    val card8: Card8FlowConsensusState,
    val confirmedStage: String,
    val confirmedBearSubStage: BearSubStage,
    val pendingStage: String?,
    val pendingBearSubStage: BearSubStage?,
    val pendingCount: Int,
    val warningFlags: List<WarningFlag>,
    val isChoppy: Boolean,
    val cleanBullChecklist: CleanGateChecklist,
    val cleanBearChecklist: CleanGateChecklist,
    val isNearEarlyBull: Boolean,
    val updatedAtMs: Long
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
