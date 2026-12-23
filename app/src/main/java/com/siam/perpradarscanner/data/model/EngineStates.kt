package com.siam.perpradarscanner.data.model

data class Card3SmpeState(
    val longAccountPct: Double = 0.5,
    val shortAccountPct: Double = 0.5,
    val totalNotionalOI: Double = 0.0,
    val longCapital: Double = 0.0,
    val shortCapital: Double = 0.0,
    val capitalRatio: Double = 1.0,
    val netInventory: Double = 0.0,
    val longCapitalDeltaPct: Double = 0.0,
    val shortCapitalDeltaPct: Double = 0.0,
    val inventoryMomentum: Double = 0.0,
    val positioningSpread: Double = 0.0,
    val smpePriceDeltaPct: Double = 0.0,
    val dominanceLabel: String = "BALANCED",
    val dominanceColorHex: Long = 0xFF9CA3AF,
    val regimeLabel: String = "NEUTRAL",
    val regimeColorHex: Long = 0xFF9CA3AF
)

data class ExitClassificationState(
    val isApplicable: Boolean = false,
    val classification: String = "NONE",
    val confidencePct: Int = 0,
    val violenceScore: Int = 0,
    val priceSeverity: Int = 0,
    val oiSeverity: Int = 0,
    val effortSeverity: Int = 0,
    val deltaSeverity: Int = 0,
    val leverageBonus: Int = 0,
    val smpeMitigation: Int = 0
)

data class Card6OiFlowRegimeState(
    val activeRegime: String = "NEUTRAL",
    val activeRegimeColorHex: Long = 0xFF9CA3AF,
    val strengthLevel: String = "LOW",
    val priceDelta: Double = 0.0,
    val priceDeltaPct: Double = 0.0,
    val oiDelta: Double = 0.0,
    val oiDeltaPercent: Double = 0.0,
    val cvdDelta: Double = 0.0,
    val cvdConfirmation: String = "NEUTRAL",
    val passesFilter: Boolean = false,
    val anchorAgeMs: Long = 0L,
    val oiDelta20Pct: Double = 0.0,
    val priceDelta20Pct: Double = 0.0,
    val oiRegime20: String = "BALANCED OI TRAJECTORY",
    val oiRegime20ColorHex: Long = 0xFF9CA3AF,
    val oiPercentile50: Double = 50.0,
    val fundingRatePct: Double = 0.0,
    val markIndexBasisPct: Double = 0.0,
    val leverageScore: Int = 0,
    val leverageEnvironment: String = "LOW",
    val exitClassification: ExitClassificationState = ExitClassificationState()
)

data class WyckoffDebugState(
    val buyVol: Double = 0.0,
    val sellVol: Double = 0.0,
    val totalVol: Double = 0.0,
    val avg20Vol: Double = 0.0,
    val effortRatio: Double = 1.0,
    val flowEfficiency: Double = 0.0,
    val flowEffLabel: String = "NORMAL_AUCTION",
    val directionalEfficiency: Double = 0.0,
    val effSlope: Double = 0.0,
    val volSlope: Double = 0.0,
    val persistenceCount: Int = 1,
    val currentRegimeAgeBars: Int = 1
)

data class Card7OrderFlowRegimeState(
    val activeRegime: String = "BALANCED FLOW",
    val activeRegimeColorHex: Long = 0xFF9CA3AF,
    val netDelta: Double = 0.0,
    val deltaPct: Double = 0.0,
    val buySharePct: Double = 50.0,
    val sellSharePct: Double = 50.0,
    val priceDeltaPct: Double = 0.0,
    val effortVsResult: String = "NORMAL EFFORT / AUCTION",
    val momentumLabel: String = "STABLE →",
    val directionalEfficiencyBias: String = "NEUTRAL",
    val persistenceLabel: String = "INITIAL (1w)",
    val convictionBullPct: Int = 50,
    val debugState: WyckoffDebugState = WyckoffDebugState()
)

data class Card8Breakdown(
    val smpeRegimePts: Int = 0,
    val smpeDomPts: Int = 0,
    val cvdTrendPts: Int = 0,
    val whalePosPts: Int = 0,
    val rawStructuralScore: Int = 50,
    val counterFlowBars: Int = 0,
    val decayPts: Int = 0,
    val structuralDirectionScore: Int = 50,

    val flowRegimePts: Int = 0,
    val flowEffPts: Int = 0,
    val dirEffBiasPts: Int = 0,
    val persistencePts: Int = 0,
    val momentumPts: Int = 0,
    val rawFlowScore: Int = 50,

    val flowDevPts: Int = 0,
    val oiRegimePts: Int = 0,
    val rawTacticalScore: Int = 50,

    val capDeltaPts: Int = 0,
    val oi20RegimePts: Int = 0,
    val whaleAlignPts: Int = 0,
    val inventoryScore: Int = 50,
    val longCapitalDeltaPct: Double = 0.0,
    val shortCapitalDeltaPct: Double = 0.0,

    val fundingMagPts: Int = 0,
    val basisAlignPts: Int = 0,
    val skewAlignPts: Int = 0,
    val oiDivergencePts: Int = 0,
    val crowdingRiskScore: Int = 0,
    val crowdingSide: String = "LONG",
    val fundingRatePct: Double = 0.0,
    val markIndexBasisPct: Double = 0.0,
    val globalLsRatio: Double = 1.0,
    val leverageScore: Int = 0,

    val directionalEdge: Double = 0.0,
    val isAlignedWithCrowding: Boolean = false,
    val crowdingDeduction: Double = 0.0,
    val structuralFloor: Int = 0,
    val tradeabilityScore: Int = 0,
    val tradeabilityTier: String = "DO NOT TOUCH"
)

data class MarketStateSummary(
    val headline: String = "Balanced Rotation",
    val expectedBehavior: String = "Expect two-way auctioning around mean value until flow or inventory breaks."
)

data class Card8FlowConsensusState(
    val invVsFlowLabel: String = "ALIGNED / BALANCED",
    val invVsFlowBias: String = "NEUTRAL",
    val isLeveragedStandoff: Boolean = false,
    val rawStructuralScore: Int = 50,
    val structuralDirectionScore: Int = 50,
    val structuralDirectionLabel: String = "BALANCED",
    val flowScore: Int = 50,
    val flowLabel: String = "NEUTRAL FLOW",
    val rawTacticalScore: Int = 50,
    val tacticalDirectionScore: Int = 50,
    val tacticalDirectionLabel: String = "BALANCED",
    val inventoryScore: Int = 50,
    val inventoryLabel: String = "BALANCED",
    val crowdingSide: String = "LONG",
    val crowdingRiskScore: Int = 0,
    val crowdingRiskLabel: String = "LOW",
    val tradeabilityScore: Int = 0,
    val tradeabilityTier: String = "DO NOT TOUCH",
    val campaignStage: String = "RANGEBOUND / ROTATION",
    val intentState: String = "NEUTRAL AUCTION",
    val intentColorHex: Long = 0xFF9CA3AF,
    val intentDescription: String = "Order flow and open interest are balanced without forced positioning.",
    val consensusState: String = "NEUTRAL",
    val consensusColorHex: Long = 0xFF9CA3AF,
    val totalConfidence: Int = 0,
    val confidenceLabel: String = "LOW",
    val tradeConviction: String = "LOW",
    val marketStateSummary: MarketStateSummary = MarketStateSummary(),
    val narrative: String = "",
    val breakdown: Card8Breakdown = Card8Breakdown()
)

enum class ValtMoveMode(val label: String) {
    BODY_ONLY("Body Only"),
    FULL_CANDLE("Full Candle")
}

data class ValtVolatilityState(
    val moveMode: ValtMoveMode = ValtMoveMode.BODY_ONLY,
    val valtPeriod: Int = 20,
    val targetVolPct: Double = 1.5,
    val highIntensityPct: Double = 4.0,
    val rawIntensityYardstick: Double = 0.0,
    val volScaleFactor: Double = 0.0,
    val latestRawMovePct: Double = 0.0,
    val intensityRatio: Double = 0.0,
    val isDeadMarket: Boolean = true,
    val isHighIntensity: Boolean = false
) {
    companion object {
        fun activeDefault(
            targetVolPct: Double = 1.5,
            rawIntensityYardstick: Double = 1.5,
            highIntensityPct: Double = 4.0,
            moveMode: ValtMoveMode = ValtMoveMode.BODY_ONLY
        ): ValtVolatilityState {
            val safeTarget = targetVolPct.coerceAtLeast(0.01)
            val scale = (rawIntensityYardstick / safeTarget).coerceIn(0.0, 1.0)
            return ValtVolatilityState(
                moveMode = moveMode,
                valtPeriod = 20,
                targetVolPct = safeTarget,
                highIntensityPct = highIntensityPct,
                rawIntensityYardstick = rawIntensityYardstick,
                volScaleFactor = scale,
                latestRawMovePct = rawIntensityYardstick,
                intensityRatio = if (rawIntensityYardstick > 0.0) 1.0 else 0.0,
                isDeadMarket = scale < 1.0,
                isHighIntensity = rawIntensityYardstick >= highIntensityPct
            )
        }
    }
}
