package com.siam.perpradarscanner.data.engine

import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8Breakdown
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.MarketStateSummary
import com.siam.perpradarscanner.data.model.SymbolSession
import kotlin.math.abs
import kotlin.math.roundToInt

object FlowConsensusEngine {

    private val bearCounterFlowRegimes = setOf(
        "EXPANSIVE SELLING",
        "BID ABSORPTION",
        "LONG TRAP",
        "THIN-BID DROP"
    )

    private val bullCounterFlowRegimes = setOf(
        "EXPANSIVE BUYING",
        "ASK ABSORPTION",
        "SHORT TRAP",
        "THIN-ASK DRIFT"
    )

    fun evaluate(
        session: SymbolSession,
        smpeState: Card3SmpeState,
        oiState: Card6OiFlowRegimeState,
        ofState: Card7OrderFlowRegimeState,
        timeframe: String = session.activeTimeframe
    ): Card8FlowConsensusState {
        // Core Booleans
        val flowBuying = ofState.deltaPct >= 3.0
        val flowSelling = ofState.deltaPct <= -3.0
        val inventoryIncreasing = smpeState.longCapitalDeltaPct >= 0.15
        val inventoryDecreasing = smpeState.longCapitalDeltaPct <= -0.15
        val isLeveragedStandoff = smpeState.longCapitalDeltaPct >= 0.50 &&
            smpeState.shortCapitalDeltaPct >= 0.50

        // 1) Inventory vs Flow Conflict
        val (invVsFlowLabel, invVsFlowBias) = when {
            flowSelling && inventoryIncreasing ->
                "PROFIT TAKING INSIDE BULLISH CAMPAIGN" to "BULLISH"
            flowBuying && inventoryDecreasing ->
                "BUYING INTO DISTRIBUTION" to "BEARISH"
            flowBuying && inventoryIncreasing ->
                "CONFIRMED EXPANSION" to "STRONG BULLISH"
            flowSelling && inventoryDecreasing ->
                "CONFIRMED DISTRIBUTION" to "STRONG BEARISH"
            else ->
                "ALIGNED / BALANCED" to "NEUTRAL"
        }

        // 2) Structural Direction Score (base = 50)
        val smpeRegimePts = when (smpeState.regimeLabel) {
            "SPONSORED_RALLY" -> 25
            "ACCUMULATION" -> 20
            "DISTRIBUTION" -> -20
            "ABANDONMENT" -> -25
            else -> 0
        }

        val smpeDomPts = when {
            smpeState.capitalRatio > 5.0 -> 25
            smpeState.capitalRatio >= 3.0 -> 20
            smpeState.capitalRatio >= 1.5 -> 15
            smpeState.capitalRatio >= 1.0 -> 5
            else -> -15
        }

        val cvdPoints = session.klines.takeLast(50)
        val cvdFirst = cvdPoints.firstOrNull()?.volumeDelta ?: 0.0
        val cvdLast = cvdPoints.lastOrNull()?.volumeDelta ?: 0.0
        val cvdTrendPts = when {
            cvdLast > cvdFirst -> 15
            cvdLast < cvdFirst -> -15
            else -> 0
        }

        val whalePosRatio = session.topTraderPosition.lastOrNull()?.ratioDouble ?: 1.0
        val whalePosPts = when {
            whalePosRatio > 1.50 -> 15
            whalePosRatio >= 1.10 -> 10
            whalePosRatio >= 0.90 -> 0
            else -> -15
        }

        val rawStructuralScore = 50 + smpeRegimePts + smpeDomPts + cvdTrendPts + whalePosPts

        // 3) Flow Score & Tactical Direction Score (0..100)
        val flowRegimePts = when (ofState.activeRegime) {
            "EXPANSIVE BUYING" -> 25
            "THIN-ASK DRIFT" -> 10
            "THIN-BID DROP" -> -10
            "EXPANSIVE SELLING" -> -25
            else -> 0
        }

        val isNetBuy = ofState.netDelta >= 0.0
        val flowEff = ofState.debugState.flowEfficiency
        val flowEffPts = when {
            flowEff > 0.25 -> if (isNetBuy) 20 else -20
            flowEff >= 0.12 -> if (isNetBuy) 10 else -10
            flowEff >= 0.04 -> 0
            else -> if (isNetBuy) -10 else 10
        }

        val dirEffBiasPts = when (ofState.directionalEfficiencyBias) {
            "BULLISH ALIGNED" -> 20
            "BEARISH ALIGNED" -> -20
            "DIVERGENT / ABSORBED" -> if (isNetBuy) -10 else 10
            else -> 0
        }

        val persistencePts = if (ofState.persistenceLabel.contains("ESTABLISHED")) {
            if (isNetBuy) 15 else -15
        } else {
            0
        }

        val momentumPts = when {
            ofState.momentumLabel.contains("STRENGTHENING") ->
                if (isNetBuy) 10 else -10
            ofState.momentumLabel.contains("WEAKENING") || ofState.momentumLabel.contains("EXHAUSTING") ->
                if (isNetBuy) -10 else 10
            else -> 0
        }

        val rawFlowScore = (50 + flowRegimePts + flowEffPts + dirEffBiasPts + persistencePts + momentumPts)
            .coerceIn(0, 100)
        val flowScore = rawFlowScore
        val flowLabel = when {
            flowScore >= 65 -> "CONFIRMED BUYING"
            flowScore >= 55 -> "MILD BUYING"
            flowScore >= 45 -> "NEUTRAL FLOW"
            flowScore >= 36 -> "MILD SELLING"
            else -> "CONFIRMED SELLING"
        }

        val flowDevPts = (((rawFlowScore - 50) / 50.0) * 30.0).roundToInt()

        val oiRegimePts = when (oiState.activeRegime) {
            "NEW LONGS" -> 15
            "SHORT COVERING" -> 5
            "LONG LIQUIDATIONS" -> -15
            "NEW SHORTS" -> -15
            else -> when (oiState.oiRegime20) {
                "NEW LONG EXPANSION" -> 15
                "SHORT COVERING RALLY" -> 5
                "LONG LIQUIDATION CASCADE" -> -15
                "NEW SHORT EXPANSION" -> -15
                else -> 0
            }
        }

        val rawTacticalScore = (50 + flowDevPts + oiRegimePts + momentumPts).coerceIn(0, 100)
        val tacticalDirectionScore = rawTacticalScore
        val tacticalDirectionLabel = directionLabelFor(tacticalDirectionScore)

        // 4) V5.1 Structural Decay on Tactical Divergence
        val closed5mSnapshots = session.getTfWindowSnapshots("5m").ifEmpty {
            session.getTfWindowSnapshots(timeframe)
        }
        var counterFlowBars = 0
        if (rawStructuralScore > 55) {
            for (snap in closed5mSnapshots.asReversed()) {
                if (snap.regimeStr in bearCounterFlowRegimes || snap.deltaPct <= -3.0) {
                    counterFlowBars++
                } else {
                    break
                }
            }
        } else if (rawStructuralScore < 45) {
            for (snap in closed5mSnapshots.asReversed()) {
                if (snap.regimeStr in bullCounterFlowRegimes || snap.deltaPct >= 3.0) {
                    counterFlowBars++
                } else {
                    break
                }
            }
        }

        val decayPts = (counterFlowBars * 3).coerceAtMost(20)
        val structuralDirectionScore = when {
            rawStructuralScore > 55 && rawTacticalScore < 45 ->
                (rawStructuralScore - decayPts).coerceIn(0, 100)
            rawStructuralScore < 45 && rawTacticalScore > 55 ->
                (rawStructuralScore + decayPts).coerceIn(0, 100)
            else ->
                rawStructuralScore.coerceIn(0, 100)
        }
        val structuralDirectionLabel = directionLabelFor(structuralDirectionScore)

        // 5) Inventory Score & Leveraged Standoff (0..100, base = 50)
        val capDeltaSpread = smpeState.longCapitalDeltaPct - smpeState.shortCapitalDeltaPct
        val capDeltaPts = when {
            capDeltaSpread >= 0.15 -> 20
            capDeltaSpread <= -0.15 -> -20
            else -> ((capDeltaSpread / 0.15) * 20.0).roundToInt()
        }

        val oi20RegimePts = when (oiState.oiRegime20) {
            "NEW LONG EXPANSION" -> 15
            "SHORT COVERING RALLY" -> 5
            "LONG LIQUIDATION CASCADE" -> -15
            "NEW SHORT EXPANSION" -> -15
            else -> 0
        }

        val whaleAlignPts = when {
            whalePosRatio > 1.50 -> 20
            whalePosRatio >= 1.15 -> 10
            whalePosRatio >= 0.85 -> 0
            else -> -20
        }

        val inventoryScore = (50 + capDeltaPts + oi20RegimePts + whaleAlignPts).coerceIn(0, 100)
        val inventoryLabel = if (isLeveragedStandoff) {
            "LEVERAGED STANDOFF"
        } else {
            when {
                inventoryScore >= 65 -> "ACCUMULATION"
                inventoryScore >= 55 -> "MILD ACCUMULATION"
                inventoryScore >= 45 -> "BALANCED"
                inventoryScore >= 36 -> "MILD DISTRIBUTION"
                else -> "DISTRIBUTION"
            }
        }

        // 6) Crowding Risk Score (0..100)
        val prem = session.premiumIndex
        val fundingRatePct = (prem?.fundingRateDouble ?: 0.0) * 100.0
        val crowdingSide = if (fundingRatePct >= 0.0) "LONG" else "SHORT"
        val absFunding = abs(fundingRatePct)
        val fundingMagPts = when {
            absFunding >= 0.20 -> 95
            absFunding >= 0.10 -> 75
            absFunding >= 0.05 -> 50
            absFunding >= 0.03 -> 30
            absFunding >= 0.01 -> 10
            else -> 0
        }

        val mark = prem?.markPriceDouble ?: 0.0
        val index = prem?.indexPriceDouble ?: 0.0
        val markIndexBasisPct = if (index > 0.0) ((mark - index) / index) * 100.0 else 0.0
        val basisAligned = (crowdingSide == "LONG" && markIndexBasisPct > 0.0) ||
            (crowdingSide == "SHORT" && markIndexBasisPct < 0.0)
        val absBasis = abs(markIndexBasisPct)
        val basisAlignPts = if (basisAligned) {
            when {
                absBasis >= 0.80 -> 35
                absBasis >= 0.40 -> 20
                absBasis >= 0.20 -> 10
                else -> 0
            }
        } else {
            0
        }

        val globalLsRatio = session.globalLongShort.lastOrNull()?.ratioDouble ?: 1.0
        val skewAlignPts = if ((crowdingSide == "LONG" && globalLsRatio >= 1.5) ||
            (crowdingSide == "SHORT" && globalLsRatio <= 0.65)
        ) {
            20
        } else {
            0
        }

        val oiDivergencePts = if (oiState.activeRegime in listOf(
                "SHORT COVERING",
                "LONG LIQUIDATIONS",
                "SHORT EXIT",
                "LONG EXIT"
            ) || oiState.leverageScore >= 60
        ) {
            20
        } else {
            0
        }

        val crowdingRiskScore = (fundingMagPts + basisAlignPts + skewAlignPts + oiDivergencePts)
            .coerceIn(0, 100)
        val crowdingRiskLabel = when {
            crowdingRiskScore >= 75 -> "EXTREME"
            crowdingRiskScore >= 60 -> "HIGH"
            crowdingRiskScore >= 40 -> "ELEVATED"
            else -> "LOW"
        }

        // 7) V5.1 Tradeability Score & Operational Tiers (0..100)
        val directionalEdge = ((abs(structuralDirectionScore - 50) +
            abs(tacticalDirectionScore - 50) +
            abs(inventoryScore - 50)) / 3.0) * 2.0

        val isAlignedWithCrowding = (structuralDirectionScore > 50 && crowdingSide == "LONG") ||
            (structuralDirectionScore < 50 && crowdingSide == "SHORT")

        val crowdingDeduction = if (isAlignedWithCrowding) {
            0.28 * crowdingRiskScore
        } else {
            0.15 * crowdingRiskScore
        }

        val structuralFloor = if (abs(structuralDirectionScore - 50) >= 25) 6 else 0
        val tradeabilityScore = (directionalEdge - crowdingDeduction + structuralFloor)
            .roundToInt()
            .coerceIn(0, 100)

        val tradeabilityTier = when (tradeabilityScore) {
            in 81..100 -> "PREMIUM"
            in 61..80 -> "GOOD"
            in 41..60 -> "CHOPPY"
            in 21..40 -> "VERY POOR"
            else -> "DO NOT TOUCH"
        }

        // 8) Master CampaignStage Classification (EXACT top-to-bottom precedence)
        val campaignStage = when {
            structuralDirectionScore > 55 && tacticalDirectionScore >= 55 && crowdingRiskScore < 40 ->
                "EARLY BULL"
            structuralDirectionScore > 65 && tacticalDirectionScore >= 50 && crowdingRiskScore in 40..60 ->
                "ESTABLISHED BULL"
            structuralDirectionScore > 65 && tacticalDirectionScore >= 50 && crowdingRiskScore > 60 ->
                "LATE-STAGE BULL"
            structuralDirectionScore > 65 && tacticalDirectionScore < 50 && crowdingRiskScore > 70 ->
                "BULL EXHAUSTION"
            structuralDirectionScore in 45..65 && inventoryScore < 45 ->
                "DISTRIBUTION"
            structuralDirectionScore < 45 && tacticalDirectionScore <= 45 && crowdingRiskScore < 60 ->
                "EARLY / ESTABLISHED BEAR"
            structuralDirectionScore < 45 && crowdingRiskScore >= 60 ->
                "LATE-STAGE BEAR / SQUEEZE RISK"
            else ->
                "RANGEBOUND / ROTATION"
        }

        // 9) Intent Engine, Consensus Synthesis, Confidence & Conviction
        val ofRegime = ofState.activeRegime
        val oiRegime = oiState.activeRegime
        val exitClass = oiState.exitClassification

        val (initIntentKey, initIntentColor) = when {
            (ofRegime in listOf("THIN-ASK DRIFT", "EXPANSIVE BUYING")) &&
                (oiRegime == "SHORT COVERING" ||
                    (oiRegime == "SHORT EXIT" &&
                        exitClass.classification in listOf("SHORT SQUEEZE", "CAPITULATION") &&
                        exitClass.confidencePct >= 60)) ->
                "SHORT SQUEEZE" to 0xFF22C55E
            (ofRegime in listOf("THIN-BID DROP", "EXPANSIVE SELLING")) &&
                (oiRegime == "LONG LIQUIDATIONS" ||
                    (oiRegime == "LONG EXIT" &&
                        exitClass.classification in listOf("LIQUIDATION CASCADE", "CAPITULATION") &&
                        exitClass.confidencePct >= 60)) ->
                "LONG LIQUIDATION" to 0xFFEF4444
            (ofRegime == "ASK ABSORPTION" && oiRegime == "NEW LONGS") || ofRegime == "LONG TRAP" ->
                "BULL TRAP FORMING" to 0xFFFF9100
            (ofRegime == "BID ABSORPTION" && oiRegime == "NEW SHORTS") || ofRegime == "SHORT TRAP" ->
                "BEAR TRAP FORMING" to 0xFF00E5FF
            ofRegime == "EXPANSIVE BUYING" && oiRegime == "NEW LONGS" ->
                "INITIATIVE BUYING" to 0xFF00C853
            ofRegime == "EXPANSIVE SELLING" && oiRegime == "NEW SHORTS" ->
                "INITIATIVE SHORTING" to 0xFFFF5252
            else ->
                "NEUTRAL AUCTION" to 0xFF9CA3AF
        }

        val (intentState, intentColorHex) = when {
            isLeveragedStandoff && ofState.debugState.effortRatio >= 1.10 ->
                "INVENTORY TRANSFER" to 0xFFEAB308
            rawStructuralScore > 60 && rawTacticalScore < 45 && oiState.oiDeltaPercent <= 0.10 ->
                "PROFIT TAKING" to 0xFF38BDF8
            rawStructuralScore < 45 && rawTacticalScore > 55 && oiState.oiDeltaPercent < -0.10 ->
                "SHORT COVERING" to 0xFF22C55E
            initIntentKey == "NEUTRAL AUCTION" || oiRegime == "NEUTRAL" -> when {
                ofRegime in listOf("EXPANSIVE BUYING", "THIN-ASK DRIFT") && ofState.deltaPct >= 3.0 ->
                    "INITIATIVE BUYING (UNCONFIRMED)" to 0xFF66BB6A
                ofRegime in listOf("EXPANSIVE SELLING", "THIN-BID DROP") && ofState.deltaPct <= -3.0 ->
                    "INITIATIVE SHORTING (UNCONFIRMED)" to 0xFFEF5350
                else -> initIntentKey to initIntentColor
            }
            else -> initIntentKey to initIntentColor
        }

        // Consensus Synthesis
        val isSmpeOverride = smpeState.regimeLabel == "SPONSORED_RALLY" &&
            oiRegime in listOf("NEW LONGS", "SHORT COVERING", "SHORT EXIT") &&
            (ofRegime == "EXPANSIVE SELLING" || flowSelling) &&
            abs(ofState.deltaPct) < 25.0

        val qualifiedLongExit = oiRegime == "LONG EXIT" &&
            exitClass.isApplicable &&
            exitClass.classification in listOf("LIQUIDATION CASCADE", "CAPITULATION") &&
            exitClass.confidencePct >= 60
        val qualifiedShortExit = oiRegime == "SHORT EXIT" &&
            exitClass.isApplicable &&
            exitClass.classification in listOf("SHORT SQUEEZE", "CAPITULATION") &&
            exitClass.confidencePct >= 60

        val (consensusState, consensusColorHex) = when {
            isSmpeOverride ->
                "SMART MONEY DOMINANCE" to 0xFF10B981
            ofRegime == "LONG TRAP" ->
                "LONG TRAP" to 0xFFF97316
            ofRegime == "SHORT TRAP" ->
                "SHORT TRAP" to 0xFFF59E0B
            ofRegime == "BID ABSORPTION" && oiRegime == "NEW SHORTS" ->
                "BULLISH ABSORPTION TRAP" to 0xFF00C853
            ofRegime == "ASK ABSORPTION" && (oiRegime == "NEW LONGS" || smpeState.regimeLabel == "DISTRIBUTION") ->
                "BEARISH DISTRIBUTION WALL" to 0xFFFF9100
            oiRegime == "NEW LONGS" && flowBuying ->
                "STRONG BULLISH CONTINUATION" to 0xFF10B981
            oiRegime == "NEW SHORTS" && flowSelling ->
                "STRONG BEARISH CONTINUATION" to 0xFFEF4444
            oiRegime == "NEW SHORTS" && flowBuying ->
                "SHORT TRAP" to 0xFFF59E0B
            oiRegime == "NEW LONGS" && flowSelling ->
                "LONG TRAP" to 0xFFF97316
            (oiRegime == "LONG LIQUIDATIONS" || qualifiedLongExit) && flowSelling ->
                "LONG LIQUIDATION CASCADE" to 0xFFEF4444
            (oiRegime == "LONG LIQUIDATIONS" || oiRegime == "LONG EXIT") && flowBuying ->
                "CAPITULATION REVERSAL" to 0xFFEAB308
            (oiRegime == "SHORT COVERING" || qualifiedShortExit) && flowBuying ->
                "SHORT SQUEEZE" to 0xFF22C55E
            oiRegime == "NEW LONGS" && ofRegime == "BALANCED FLOW" && ofState.priceDeltaPct < 0.0 ->
                "DISTRIBUTION" to 0xFFF97316
            oiRegime == "NEW SHORTS" && ofRegime == "BALANCED FLOW" && ofState.priceDeltaPct > 0.0 ->
                "ACCUMULATION" to 0xFF3B82F6
            else ->
                "NEUTRAL" to 0xFF9CA3AF
        }

        // Confidence & Conviction
        val totalConfidence = ((abs(structuralDirectionScore - 50) +
            abs(tacticalDirectionScore - 50) +
            abs(inventoryScore - 50)) * 1.25).toInt().coerceIn(0, 100)

        val confidenceLabel = when {
            totalConfidence >= 75 -> "HIGH"
            totalConfidence >= 45 -> "MEDIUM"
            else -> "LOW"
        }

        val tradeConviction = when (tradeabilityTier) {
            "PREMIUM", "GOOD" -> "HIGH"
            "CHOPPY" -> "MEDIUM"
            else -> "LOW"
        }

        val intentDescription = buildIntentDescription(intentState)
        val marketStateSummary = buildMarketSummary(campaignStage, consensusState, isLeveragedStandoff, crowdingRiskLabel)
        val narrative = buildNarrative(
            campaignStage = campaignStage,
            structuralScore = structuralDirectionScore,
            tacticalScore = tacticalDirectionScore,
            inventoryScore = inventoryScore,
            crowdingRiskScore = crowdingRiskScore,
            tradeabilityScore = tradeabilityScore,
            tradeabilityTier = tradeabilityTier,
            oiRegime = oiRegime,
            oiRegime20 = oiState.oiRegime20,
            ofRegime = ofRegime
        )

        val breakdown = Card8Breakdown(
            smpeRegimePts = smpeRegimePts,
            smpeDomPts = smpeDomPts,
            cvdTrendPts = cvdTrendPts,
            whalePosPts = whalePosPts,
            rawStructuralScore = rawStructuralScore,
            counterFlowBars = counterFlowBars,
            decayPts = decayPts,
            structuralDirectionScore = structuralDirectionScore,
            flowRegimePts = flowRegimePts,
            flowEffPts = flowEffPts,
            dirEffBiasPts = dirEffBiasPts,
            persistencePts = persistencePts,
            momentumPts = momentumPts,
            rawFlowScore = rawFlowScore,
            flowDevPts = flowDevPts,
            oiRegimePts = oiRegimePts,
            rawTacticalScore = rawTacticalScore,
            capDeltaPts = capDeltaPts,
            oi20RegimePts = oi20RegimePts,
            whaleAlignPts = whaleAlignPts,
            inventoryScore = inventoryScore,
            longCapitalDeltaPct = smpeState.longCapitalDeltaPct,
            shortCapitalDeltaPct = smpeState.shortCapitalDeltaPct,
            fundingMagPts = fundingMagPts,
            basisAlignPts = basisAlignPts,
            skewAlignPts = skewAlignPts,
            oiDivergencePts = oiDivergencePts,
            crowdingRiskScore = crowdingRiskScore,
            crowdingSide = crowdingSide,
            fundingRatePct = fundingRatePct,
            markIndexBasisPct = markIndexBasisPct,
            globalLsRatio = globalLsRatio,
            leverageScore = oiState.leverageScore,
            directionalEdge = directionalEdge,
            isAlignedWithCrowding = isAlignedWithCrowding,
            crowdingDeduction = crowdingDeduction,
            structuralFloor = structuralFloor,
            tradeabilityScore = tradeabilityScore,
            tradeabilityTier = tradeabilityTier
        )

        return Card8FlowConsensusState(
            invVsFlowLabel = invVsFlowLabel,
            invVsFlowBias = invVsFlowBias,
            isLeveragedStandoff = isLeveragedStandoff,
            rawStructuralScore = rawStructuralScore,
            structuralDirectionScore = structuralDirectionScore,
            structuralDirectionLabel = structuralDirectionLabel,
            flowScore = flowScore,
            flowLabel = flowLabel,
            rawTacticalScore = rawTacticalScore,
            tacticalDirectionScore = tacticalDirectionScore,
            tacticalDirectionLabel = tacticalDirectionLabel,
            inventoryScore = inventoryScore,
            inventoryLabel = inventoryLabel,
            crowdingSide = crowdingSide,
            crowdingRiskScore = crowdingRiskScore,
            crowdingRiskLabel = crowdingRiskLabel,
            tradeabilityScore = tradeabilityScore,
            tradeabilityTier = tradeabilityTier,
            campaignStage = campaignStage,
            intentState = intentState,
            intentColorHex = intentColorHex,
            intentDescription = intentDescription,
            consensusState = consensusState,
            consensusColorHex = consensusColorHex,
            totalConfidence = totalConfidence,
            confidenceLabel = confidenceLabel,
            tradeConviction = tradeConviction,
            marketStateSummary = marketStateSummary,
            narrative = narrative,
            breakdown = breakdown
        )
    }

    private fun directionLabelFor(score: Int): String = when {
        score > 70 -> "STRONG BULLISH"
        score > 55 -> "BULLISH"
        score >= 45 -> "BALANCED"
        score >= 30 -> "BEARISH"
        else -> "STRONG BEARISH"
    }

    private fun buildIntentDescription(intentState: String): String = when (intentState) {
        "SHORT SQUEEZE" -> "Aggressive upside flow paired with short position closures driving forced buybacks."
        "LONG LIQUIDATION" -> "Downside flow accompanied by long OI contraction indicating forced deleveraging."
        "BULL TRAP FORMING" -> "Aggressive buyer effort hitting overhead supply or failing to advance price."
        "BEAR TRAP FORMING" -> "Aggressive seller effort absorbed by passive bid liquidity or failing to drop price."
        "INITIATIVE BUYING" -> "Expansive taker buying supported by fresh long open interest build-up."
        "INITIATIVE SHORTING" -> "Expansive taker selling supported by fresh short open interest build-up."
        "INVENTORY TRANSFER" -> "Both long and short smart money capital expanding simultaneously under elevated volume."
        "PROFIT TAKING" -> "Bullish structural backdrop pausing as tactical flow cools without OI expansion."
        "SHORT COVERING" -> "Bearish structural backdrop seeing tactical bounce on contracting open interest."
        "INITIATIVE BUYING (UNCONFIRMED)" -> "Expansive buyer flow without sufficient OI expansion confirmation yet."
        "INITIATIVE SHORTING (UNCONFIRMED)" -> "Expansive seller flow without sufficient OI expansion confirmation yet."
        else -> "Balanced two-way auction without forced open interest participation."
    }

    private fun buildMarketSummary(
        stage: String,
        consensus: String,
        isStandoff: Boolean,
        crowdingLabel: String
    ): MarketStateSummary {
        if (isStandoff) {
            return MarketStateSummary(
                headline = "Leveraged Standoff ($stage)",
                expectedBehavior = "Both long and short whale inventory expanding; expect sharp stop-hunts before resolution."
            )
        }
        return when (stage) {
            "EARLY BULL" -> MarketStateSummary(
                headline = "Early Bullish Campaign • $consensus",
                expectedBehavior = "Structural & tactical control aligned with low crowding ($crowdingLabel); favors trend continuation."
            )
            "ESTABLISHED BULL" -> MarketStateSummary(
                headline = "Established Bull Trend • $consensus",
                expectedBehavior = "Strong control with moderate crowding ($crowdingLabel); favor pullbacks over chasing breakouts."
            )
            "LATE-STAGE BULL" -> MarketStateSummary(
                headline = "Late-Stage Bull • Crowding $crowdingLabel",
                expectedBehavior = "Elevated long crowding raises long-squeeze vulnerability on momentum stalls."
            )
            "BULL EXHAUSTION" -> MarketStateSummary(
                headline = "Bull Exhaustion Warning",
                expectedBehavior = "Tactical flow rolled over against extreme crowding; high risk of long unwind."
            )
            "DISTRIBUTION" -> MarketStateSummary(
                headline = "Distribution Phase",
                expectedBehavior = "Whale inventory thinning while price hovers; watch for breakdown confirmation."
            )
            "EARLY / ESTABLISHED BEAR" -> MarketStateSummary(
                headline = "Bearish Campaign • $consensus",
                expectedBehavior = "Downside structural & tactical alignment without extreme crowding; favors bearish continuation."
            )
            "LATE-STAGE BEAR / SQUEEZE RISK" -> MarketStateSummary(
                headline = "Late-Stage Bear • Squeeze Risk",
                expectedBehavior = "Bearish structure paired with high crowding ($crowdingLabel); vulnerable to violent short-covering snaps."
            )
            else -> MarketStateSummary(
                headline = "Rangebound / Rotation",
                expectedBehavior = "Mixed structural and tactical signals; await fresh OI + flow alignment."
            )
        }
    }

    private fun buildNarrative(
        campaignStage: String,
        structuralScore: Int,
        tacticalScore: Int,
        inventoryScore: Int,
        crowdingRiskScore: Int,
        tradeabilityScore: Int,
        tradeabilityTier: String,
        oiRegime: String,
        oiRegime20: String,
        ofRegime: String
    ): String {
        return "$campaignStage | Struct $structuralScore, Tact $tacticalScore, Inv $inventoryScore, " +
            "Crowd $crowdingRiskScore | Trade $tradeabilityScore ($tradeabilityTier). " +
            "OI: $oiRegime (20b: $oiRegime20) • Flow: $ofRegime."
    }
}
