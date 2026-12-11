package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WarningFlag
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
        val clean = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            confirmedBearSubStage = BearSubStage.EARLY_BEAR,
            card6 = freshBearOi,
            card7 = bearFlow,
            card8 = card8,
            warningFlags = flags
        )
        assertTrue(clean.isClean)

        // Long exit must be rejected on Gate 2
        val longExitOi = Card6OiFlowRegimeState(
            activeRegime = "LONG EXIT",
            oiRegime20 = "NEW SHORT EXPANSION"
        )
        val rejectedExit = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            confirmedBearSubStage = BearSubStage.EARLY_BEAR,
            card6 = longExitOi,
            card7 = bearFlow,
            card8 = card8,
            warningFlags = flags
        )
        assertTrue(rejectedExit.gate1Passed)
        assertFalse(rejectedExit.gate2Passed)
        assertFalse(rejectedExit.isClean)

        // Long liquidation cascade on 20b must be rejected on Gate 2
        val liqCascadeOi = Card6OiFlowRegimeState(
            activeRegime = "NEW SHORTS",
            oiRegime20 = "LONG LIQUIDATION CASCADE"
        )
        val rejectedCascade = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            confirmedBearSubStage = BearSubStage.EARLY_BEAR,
            card6 = liqCascadeOi,
            card7 = bearFlow,
            card8 = card8,
            warningFlags = flags
        )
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

    @Test
    fun valtDeadMarket_emitsDeadMarketFlag_andBlocksCleanBullAndCleanBearGate3() {
        val deadValt = ValtVolatilityState(
            targetVolPct = 1.5,
            rawIntensityYardstick = 1.10,
            volScaleFactor = 1.10 / 1.5,
            latestRawMovePct = 1.0,
            intensityRatio = 0.91,
            isDeadMarket = true,
            isHighIntensity = false
        )
        val activeValt = ValtVolatilityState(
            targetVolPct = 1.5,
            rawIntensityYardstick = 1.65,
            volScaleFactor = 1.0,
            latestRawMovePct = 1.80,
            intensityRatio = 1.09,
            isDeadMarket = false,
            isHighIntensity = true
        )

        val bullOi = Card6OiFlowRegimeState(activeRegime = "NEW LONGS", oiRegime20 = "NEW LONG EXPANSION")
        val bullFlow = Card7OrderFlowRegimeState(activeRegime = "EXPANSIVE BUYING", deltaPct = 15.0)
        val bull8 = bullConsensus()

        val deadBullFlags = ScannerEvaluator.computeWarningFlags(bullOi, bullFlow, bull8, valtState = deadValt)
        assertTrue(WarningFlag.DEAD_MARKET in deadBullFlags)

        val deadBull = ScannerEvaluator.evaluateCleanEarlyBull(
            confirmedStage = "EARLY BULL",
            card6 = bullOi,
            card7 = bullFlow,
            card8 = bull8,
            warningFlags = deadBullFlags,
            valtState = deadValt,
            timeframe = "5m"
        )
        assertTrue(deadBull.gate1Passed)
        assertTrue(deadBull.gate2Passed)
        assertFalse(deadBull.gate3Passed)
        assertFalse(deadBull.isClean)

        val activeBullFlags = ScannerEvaluator.computeWarningFlags(bullOi, bullFlow, bull8, valtState = activeValt)
        assertFalse(WarningFlag.DEAD_MARKET in activeBullFlags)
        val activeBull = ScannerEvaluator.evaluateCleanEarlyBull(
            confirmedStage = "EARLY BULL",
            card6 = bullOi,
            card7 = bullFlow,
            card8 = bull8,
            warningFlags = activeBullFlags,
            valtState = activeValt,
            timeframe = "5m"
        )
        assertTrue(activeBull.gate3Passed)
        assertTrue(activeBull.isClean)

        val bearOi = Card6OiFlowRegimeState(activeRegime = "NEW SHORTS", oiRegime20 = "NEW SHORT EXPANSION")
        val bearFlow = Card7OrderFlowRegimeState(activeRegime = "EXPANSIVE SELLING", deltaPct = -15.0)
        val bear8 = bearConsensus()
        val deadBearFlags = ScannerEvaluator.computeWarningFlags(bearOi, bearFlow, bear8, valtState = deadValt)
        assertTrue(WarningFlag.DEAD_MARKET in deadBearFlags)

        val deadBear = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            confirmedBearSubStage = BearSubStage.EARLY_BEAR,
            card6 = bearOi,
            card7 = bearFlow,
            card8 = bear8,
            warningFlags = deadBearFlags,
            valtState = deadValt,
            timeframe = "5m"
        )
        assertTrue(deadBear.gate1Passed)
        assertTrue(deadBear.gate2Passed)
        assertFalse(deadBear.gate3Passed)
        assertFalse(deadBear.isClean)
    }

    @Test
    fun valtGate3_usesTimeframeScaledThresholdAndPassesActiveRange() {
        // On 15m (default 4.0% - 7.5%), < 4.0% is DEAD_MARKET and fails Gate 3
        val dead15m = ValtVolatilityState(
            targetVolPct = 4.0,
            highIntensityPct = 7.5,
            rawIntensityYardstick = 3.5,
            volScaleFactor = 3.5 / 4.0,
            isDeadMarket = true,
            isHighIntensity = false
        )
        val bearOi = Card6OiFlowRegimeState(activeRegime = "NEW SHORTS", oiRegime20 = "NEW SHORT EXPANSION")
        val bearFlow = Card7OrderFlowRegimeState(activeRegime = "EXPANSIVE SELLING", deltaPct = -15.0)
        val bear8 = bearConsensus()
        val dead15mFlags = ScannerEvaluator.computeWarningFlags(bearOi, bearFlow, bear8, valtState = dead15m)
        assertTrue(WarningFlag.DEAD_MARKET in dead15mFlags)
        assertFalse(ScannerEvaluator.isValtVolatilityGatePassed(dead15m, "15m"))

        // On 15m, >= 4.0% passes Gate 3 even before reaching 7.5% highIntensityPct
        val active15m = ValtVolatilityState(
            targetVolPct = 4.0,
            highIntensityPct = 7.5,
            rawIntensityYardstick = 4.5,
            volScaleFactor = 1.0,
            isDeadMarket = false,
            isHighIntensity = false
        )
        val active15mFlags = ScannerEvaluator.computeWarningFlags(bearOi, bearFlow, bear8, valtState = active15m)
        assertFalse(WarningFlag.DEAD_MARKET in active15mFlags)
        assertTrue(ScannerEvaluator.isValtVolatilityGatePassed(active15m, "15m"))
        val clean15mBear = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            confirmedBearSubStage = BearSubStage.EARLY_BEAR,
            card6 = bearOi,
            card7 = bearFlow,
            card8 = bear8,
            warningFlags = active15mFlags,
            valtState = active15m,
            timeframe = "15m"
        )
        assertTrue(clean15mBear.gate3Passed)
        assertTrue(clean15mBear.isClean)

        // On 5m (default 1.5% - 4.0%), >= 1.5% passes Gate 3 in active range
        val active5m = ValtVolatilityState(
            targetVolPct = 1.5,
            highIntensityPct = 4.0,
            rawIntensityYardstick = 2.0,
            volScaleFactor = 1.0,
            isDeadMarket = false,
            isHighIntensity = false
        )
        assertTrue(ScannerEvaluator.isValtVolatilityGatePassed(active5m, "5m"))
    }

    @Test
    fun aPlusLongSignal_passesWhenAll14ConditionsHold_andFailsOnSingleBoundaryBreach() {
        val baseOi = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS",
            oiRegime20 = "NEW LONG EXPANSION",
            oiDelta20Pct = 1.0
        )
        val baseFlow = Card7OrderFlowRegimeState(
            activeRegime = "THIN-ASK DRIFT",
            deltaPct = 12.0
        )
        val baseCard8 = bullConsensus(
            struct = 80,
            tact = 70,
            inv = 70,
            crowd = 35,
            trade = 70,
            stage = "EARLY BULL",
            standoff = false
        )
        val baseValt = ValtVolatilityState(
            targetVolPct = 0.75,
            highIntensityPct = 1.5,
            rawIntensityYardstick = 0.75,
            volScaleFactor = 1.0,
            latestRawMovePct = 2.0,
            isDeadMarket = false,
            isHighIntensity = true
        )
        val baseFlags = ScannerEvaluator.computeWarningFlags(baseOi, baseFlow, baseCard8, valtState = baseValt)

        // Exact boundary values for all 14 conditions pass
        assertTrue(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )

        // Allowed flow alternatives: EXPANSIVE BUYING and SHORT TRAP
        assertTrue(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow.copy(activeRegime = "EXPANSIVE BUYING"),
                card8 = baseCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertTrue(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow.copy(activeRegime = "SHORT TRAP"),
                card8 = baseCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )

        // Single-condition boundary breaches must fail
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "ESTABLISHED BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(structuralDirectionScore = 79),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(tacticalDirectionScore = 69),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(inventoryScore = 69),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(tradeabilityScore = 69),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(crowdingRiskScore = 36),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi.copy(activeRegime = "SHORT EXIT"),
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi.copy(oiDelta20Pct = 0.9),
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow.copy(activeRegime = "BID ABSORPTION"),
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt.copy(isDeadMarket = true, volScaleFactor = 0.99)
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt.copy(rawIntensityYardstick = 0.74)
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(isLeveragedStandoff = true),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = listOf(WarningFlag.LONG_TRAP),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = listOf(WarningFlag.SQUEEZE_RISK),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt.copy(latestRawMovePct = 2.1)
            )
        )

        // Path B (Persistent Long Expansion + Peak Alignment) when activeRegime != NEW LONGS
        val pathBOi = baseOi.copy(activeRegime = "NEUTRAL", oiDelta20Pct = 2.0)
        val pathBCard8 = baseCard8.copy(inventoryScore = 90, tradeabilityScore = 90)
        assertTrue(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        // Path B boundary failures
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi.copy(oiDelta20Pct = 1.99),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8.copy(inventoryScore = 89),
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8.copy(tradeabilityScore = 89),
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        // Path B still respects risk & extension guards (e.g. LONG_TRAP, SQUEEZE_RISK, latestRawMovePct > 2.0)
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = listOf(WarningFlag.LONG_TRAP),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt.copy(latestRawMovePct = 2.01)
            )
        )
        // Path B rejects wrong-direction OI
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi.copy(oiRegime20 = "NEW SHORT EXPANSION"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi.copy(activeRegime = "SHORT EXIT"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi.copy(activeRegime = "LONG EXIT"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = pathBOi.copy(activeRegime = "NEW SHORTS"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
    }

    @Test
    fun aPlusShortSignal_passesWhenAll14ConditionsHold_andFailsOnSingleBoundaryBreach() {
        val baseOi = Card6OiFlowRegimeState(
            activeRegime = "NEW SHORTS",
            oiRegime20 = "NEW SHORT EXPANSION",
            oiDelta20Pct = 1.0
        )
        val baseFlow = Card7OrderFlowRegimeState(
            activeRegime = "THIN-BID DROP",
            deltaPct = -12.0
        )
        val baseCard8 = bearConsensus(
            struct = 20,
            tact = 30,
            inv = 30,
            crowd = 35,
            trade = 70,
            stage = "EARLY / ESTABLISHED BEAR",
            standoff = false
        )
        val baseValt = ValtVolatilityState(
            targetVolPct = 0.75,
            highIntensityPct = 1.5,
            rawIntensityYardstick = 0.75,
            volScaleFactor = 1.0,
            latestRawMovePct = 2.0,
            isDeadMarket = false,
            isHighIntensity = true
        )
        val baseFlags = ScannerEvaluator.computeWarningFlags(baseOi, baseFlow, baseCard8, valtState = baseValt)

        // Exact boundary values for all 14 conditions pass
        assertTrue(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )

        // Allowed flow alternatives: EXPANSIVE SELLING and LONG TRAP
        assertTrue(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow.copy(activeRegime = "EXPANSIVE SELLING"),
                card8 = baseCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertTrue(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow.copy(activeRegime = "LONG TRAP"),
                card8 = baseCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )

        // Single-condition boundary breaches must fail
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.ESTABLISHED_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(structuralDirectionScore = 21),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(tacticalDirectionScore = 31),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(inventoryScore = 31),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(tradeabilityScore = 69),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(crowdingRiskScore = 36),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi.copy(activeRegime = "LONG EXIT"),
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi.copy(oiDelta20Pct = 0.9),
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow.copy(activeRegime = "ASK ABSORPTION"),
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt.copy(isDeadMarket = true, volScaleFactor = 0.99)
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt.copy(rawIntensityYardstick = 0.74)
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(isLeveragedStandoff = true),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = listOf(WarningFlag.SQUEEZE_RISK),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8.copy(consensusState = "SHORT TRAP"),
                warningFlags = baseFlags,
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = baseOi,
                card7 = baseFlow,
                card8 = baseCard8,
                warningFlags = baseFlags,
                valtState = baseValt.copy(latestRawMovePct = 2.1)
            )
        )

        // Path B (Persistent Short Expansion + Peak Bearish Alignment) when activeRegime != NEW SHORTS
        val pathBOi = baseOi.copy(activeRegime = "NEUTRAL", oiDelta20Pct = 2.0)
        val pathBCard8 = baseCard8.copy(inventoryScore = 10, tradeabilityScore = 90)
        assertTrue(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        // Path B boundary failures
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi.copy(oiDelta20Pct = 1.99),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8.copy(inventoryScore = 11),
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8.copy(tradeabilityScore = 89),
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        // Path B still respects risk & extension guards
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = listOf(WarningFlag.SQUEEZE_RISK),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi,
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt.copy(latestRawMovePct = 2.01)
            )
        )
        // Path B rejects wrong-direction OI
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi.copy(oiRegime20 = "NEW LONG EXPANSION"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi.copy(activeRegime = "LONG EXIT"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi.copy(activeRegime = "NEW LONGS"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
        assertFalse(
            ScannerEvaluator.evaluateAPlusShortSignal(
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                confirmedBearSubStage = BearSubStage.EARLY_BEAR,
                card6 = pathBOi.copy(activeRegime = "SHORT EXIT"),
                card7 = baseFlow,
                card8 = pathBCard8,
                warningFlags = emptyList(),
                valtState = baseValt
            )
        )
    }

    @Test
    fun earlyBullShortTrap_doesNotTriggerSqueezeRisk_andPassesCleanAndAPlusLong() {
        val oi = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS",
            oiRegime20 = "NEW LONG EXPANSION",
            oiDelta20Pct = 1.5
        )
        val shortTrapFlow = Card7OrderFlowRegimeState(
            activeRegime = "SHORT TRAP",
            deltaPct = 14.0,
            debugState = WyckoffDebugState(effortRatio = 1.40)
        )
        val card8 = bullConsensus(
            struct = 84,
            tact = 76,
            inv = 74,
            crowd = 28,
            trade = 78,
            stage = "EARLY BULL",
            standoff = false,
            consensus = "SHORT TRAP"
        )
        val valt = ValtVolatilityState(
            targetVolPct = 0.75,
            highIntensityPct = 1.5,
            rawIntensityYardstick = 1.10,
            volScaleFactor = 1.0,
            latestRawMovePct = 1.2,
            isDeadMarket = false,
            isHighIntensity = false
        )

        val earlyBullFlags = ScannerEvaluator.computeWarningFlags(
            card6 = oi,
            card7 = shortTrapFlow,
            card8 = card8,
            stageOverride = "EARLY BULL",
            valtState = valt
        )
        assertFalse(WarningFlag.SQUEEZE_RISK in earlyBullFlags)

        val cleanBull = ScannerEvaluator.evaluateCleanEarlyBull(
            confirmedStage = "EARLY BULL",
            card6 = oi,
            card7 = shortTrapFlow,
            card8 = card8,
            warningFlags = earlyBullFlags,
            valtState = valt
        )
        assertTrue(cleanBull.gate2Passed)
        assertTrue(cleanBull.isClean)

        assertTrue(
            ScannerEvaluator.evaluateAPlusLongSignal(
                confirmedStage = "EARLY BULL",
                card6 = oi,
                card7 = shortTrapFlow,
                card8 = card8,
                warningFlags = earlyBullFlags,
                valtState = valt
            )
        )

        // Late-stage or bear SHORT TRAP consensus still triggers SQUEEZE_RISK
        val lateBullFlags = ScannerEvaluator.computeWarningFlags(
            card6 = oi,
            card7 = shortTrapFlow,
            card8 = card8,
            stageOverride = "LATE-STAGE BULL",
            valtState = valt
        )
        assertTrue(WarningFlag.SQUEEZE_RISK in lateBullFlags)
    }

    @Test
    fun cleanEarlyBear_enforcesHysteresisBearSubStage_andAcceptsLongTrapFlow() {
        val bearOi = Card6OiFlowRegimeState(
            activeRegime = "NEW SHORTS",
            oiRegime20 = "NEW SHORT EXPANSION",
            oiDelta20Pct = 1.2
        )
        val longTrapFlow = Card7OrderFlowRegimeState(
            activeRegime = "LONG TRAP",
            deltaPct = -12.0,
            debugState = WyckoffDebugState(effortRatio = 1.35)
        )
        val card8 = bearConsensus(crowd = 25) // raw crowdingRiskScore < 40
        val flags = ScannerEvaluator.computeWarningFlags(
            card6 = bearOi,
            card7 = longTrapFlow,
            card8 = card8,
            stageOverride = "EARLY / ESTABLISHED BEAR"
        )

        // Rejects Gate 1 if hysteresis still holds ESTABLISHED_BEAR even though raw crowding < 40
        val rejectedHyst = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            card6 = bearOi,
            card7 = longTrapFlow,
            card8 = card8,
            warningFlags = flags,
            confirmedBearSubStage = BearSubStage.ESTABLISHED_BEAR
        )
        assertFalse(rejectedHyst.gate1Passed)
        assertTrue(rejectedHyst.gate2Passed)
        assertFalse(rejectedHyst.isClean)

        // Passes Gate 1 and Gate 2 (including LONG TRAP flow) once EARLY_BEAR is confirmed
        val passedHyst = ScannerEvaluator.evaluateCleanEarlyBear(
            confirmedStage = "EARLY / ESTABLISHED BEAR",
            card6 = bearOi,
            card7 = longTrapFlow,
            card8 = card8,
            warningFlags = flags,
            confirmedBearSubStage = BearSubStage.EARLY_BEAR
        )
        assertTrue(passedHyst.gate1Passed)
        assertTrue(passedHyst.gate2Passed)
        assertTrue(passedHyst.isClean)
    }
}
