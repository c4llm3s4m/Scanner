package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanSetupEvaluatorTest {

    private fun bullConsensus(
        struct: Int = 72,
        tact: Int = 68,
        inv: Int = 65,
        crowd: Int = 20,
        trade: Int = 78,
        stage: String = "EARLY BULL",
        standoff: Boolean = false,
        invVsFlowBias: String = "STRONG BULLISH",
        consensus: String = "STRONG BULLISH CONTINUATION"
    ) = Card8FlowConsensusState(
        structuralDirectionScore = struct,
        tacticalDirectionScore = tact,
        inventoryScore = inv,
        crowdingRiskScore = crowd,
        tradeabilityScore = trade,
        tradeabilityTier = if (trade >= 81) "PREMIUM" else if (trade >= 61) "GOOD" else "CHOPPY",
        campaignStage = stage,
        isLeveragedStandoff = standoff,
        invVsFlowBias = invVsFlowBias,
        consensusState = consensus
    )

    private fun bearConsensus(
        struct: Int = 28,
        tact: Int = 30,
        inv: Int = 35,
        crowd: Int = 22,
        trade: Int = 76,
        stage: String = "EARLY / ESTABLISHED BEAR",
        standoff: Boolean = false,
        invVsFlowBias: String = "STRONG BEARISH",
        consensus: String = "STRONG BEARISH CONTINUATION"
    ) = Card8FlowConsensusState(
        structuralDirectionScore = struct,
        tacticalDirectionScore = tact,
        inventoryScore = inv,
        crowdingRiskScore = crowd,
        tradeabilityScore = trade,
        tradeabilityTier = if (trade >= 81) "PREMIUM" else if (trade >= 61) "GOOD" else "CHOPPY",
        campaignStage = stage,
        isLeveragedStandoff = standoff,
        invVsFlowBias = invVsFlowBias,
        consensusState = consensus
    )

    @Test
    fun cleanEarlyBull_passesWithFreshLongs_andRejectsShortCoveringOrShortExit() {
        val freshOi = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS",
            oiRegime20 = "NEW LONG EXPANSION"
        )
        val bullFlow = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE BUYING",
            deltaPct = 18.0,
            debugState = WyckoffDebugState(effortRatio = 1.45)
        )
        val card8 = bullConsensus()
        val flags = ScannerEvaluator.computeWarningFlags(freshOi, bullFlow, card8)
        val clean = ScannerEvaluator.evaluateCleanEarlyBull("EARLY BULL", freshOi, bullFlow, card8, flags)
        assertTrue(clean.isClean)

        // Short exit must be rejected on Gate 2
        val shortExitOi = Card6OiFlowRegimeState(
            activeRegime = "SHORT EXIT",
            oiRegime20 = "NEW LONG EXPANSION"
        )
        val flagsExit = ScannerEvaluator.computeWarningFlags(shortExitOi, bullFlow, card8)
        val rejectedExit = ScannerEvaluator.evaluateCleanEarlyBull("EARLY BULL", shortExitOi, bullFlow, card8, flagsExit)
        assertTrue(rejectedExit.gate1Passed)
        assertFalse(rejectedExit.gate2Passed)
        assertFalse(rejectedExit.isClean)

        // Short covering rally on 20b must be rejected on Gate 2 even if activeRegime == "NEW LONGS"
        val coveringOi = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS",
            oiRegime20 = "SHORT COVERING RALLY"
        )
        val rejectedCovering = ScannerEvaluator.evaluateCleanEarlyBull("EARLY BULL", coveringOi, bullFlow, card8, flags)
        assertFalse(rejectedCovering.gate2Passed)
        assertFalse(rejectedCovering.isClean)
    }

    @Test
    fun cleanEarlyBear_passesWithFreshShorts_andRejectsLongLiquidationOrLongExit() {
        val freshBearOi = Card6OiFlowRegimeState(
            activeRegime = "NEW SHORTS",
            oiRegime20 = "NEW SHORT EXPANSION"
        )
        val bearFlow = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE SELLING",
            deltaPct = -16.0,
            debugState = WyckoffDebugState(effortRatio = 1.50)
        )
        val card8 = bearConsensus()
        val flags = ScannerEvaluator.computeWarningFlags(freshBearOi, bearFlow, card8)
        val clean = ScannerEvaluator.evaluateCleanEarlyBear("EARLY / ESTABLISHED BEAR", freshBearOi, bearFlow, card8, flags)
        assertTrue(clean.isClean)

        // Long exit must be rejected on Gate 2
        val longExitOi = Card6OiFlowRegimeState(
            activeRegime = "LONG EXIT",
            oiRegime20 = "NEW SHORT EXPANSION"
        )
        val rejectedExit = ScannerEvaluator.evaluateCleanEarlyBear("EARLY / ESTABLISHED BEAR", longExitOi, bearFlow, card8, flags)
        assertTrue(rejectedExit.gate1Passed)
        assertFalse(rejectedExit.gate2Passed)
        assertFalse(rejectedExit.isClean)

        // Long liquidation cascade on 20b must be rejected on Gate 2
        val liqCascadeOi = Card6OiFlowRegimeState(
            activeRegime = "NEW SHORTS",
            oiRegime20 = "LONG LIQUIDATION CASCADE"
        )
        val rejectedCascade = ScannerEvaluator.evaluateCleanEarlyBear("EARLY / ESTABLISHED BEAR", liqCascadeOi, bearFlow, card8, flags)
        assertFalse(rejectedCascade.gate2Passed)
        assertFalse(rejectedCascade.isClean)
    }

    @Test
    fun nearEarlyBull_matchesBoundaryConditions_andRejectsTraps() {
        val oi = Card6OiFlowRegimeState(activeRegime = "NEW LONGS")

        // Case 1: structural 50..55, tactical >= 52
        val c1 = bullConsensus(struct = 53, tact = 54, crowd = 30, trade = 52, stage = "RANGEBOUND / ROTATION")
        assertTrue(ScannerEvaluator.isNearEarlyBull("RANGEBOUND / ROTATION", c1, emptyList()))

        // Case 2: structural > 55, tactical 48..54
        val c2 = bullConsensus(struct = 60, tact = 50, crowd = 30, trade = 55, stage = "RANGEBOUND / ROTATION")
        assertTrue(ScannerEvaluator.isNearEarlyBull("RANGEBOUND / ROTATION", c2, emptyList()))

        // Case 3: crowding 40..44 just above Early Bull crowding cap
        val c3 = bullConsensus(struct = 64, tact = 60, crowd = 43, trade = 60, stage = "RANGEBOUND / ROTATION")
        assertTrue(ScannerEvaluator.isNearEarlyBull("RANGEBOUND / ROTATION", c3, emptyList()))

        // Rejected if already EARLY BULL
        assertFalse(ScannerEvaluator.isNearEarlyBull("EARLY BULL", c3, emptyList()))

        // Rejected if LONG TRAP flag present
        val trapOf = Card7OrderFlowRegimeState(activeRegime = "LONG TRAP", deltaPct = 18.0)
        val trapFlags = ScannerEvaluator.computeWarningFlags(oi, trapOf, c2)
        assertFalse(ScannerEvaluator.isNearEarlyBull("RANGEBOUND / ROTATION", c2, trapFlags))
    }
}
