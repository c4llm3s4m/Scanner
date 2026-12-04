package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.FlowConsensusEngine
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.GlobalLongShortRatioResponse
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OrderFlowSnapshot
import com.siam.perpradarscanner.data.model.PremiumIndexResponse
import com.siam.perpradarscanner.data.model.SymbolSession
import com.siam.perpradarscanner.data.model.TopTraderLongShortRatioResponse
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowConsensusEngineTest {

    private fun buildSession(
        cvdFirstDelta: Double = -10.0,
        cvdLastDelta: Double = 20.0,
        whalePosRatio: Double = 1.60,
        globalLsRatio: Double = 1.10,
        fundingRate: Double = 0.0001, // 0.01%
        markPrice: Double = 100.0,
        indexPrice: Double = 100.0,
        counter5mBars: Int = 0,
        counterBullBars: Boolean = false
    ): SymbolSession {
        val session = SymbolSession("BTCUSDT")
        session.livePrice = markPrice
        session.premiumIndex = PremiumIndexResponse(
            symbol = "BTCUSDT",
            markPrice = markPrice.toString(),
            indexPrice = indexPrice.toString(),
            lastFundingRate = fundingRate.toString(),
            nextFundingTime = 0L
        )
        session.globalLongShort = listOf(
            GlobalLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = globalLsRatio.toString(),
                timestamp = 1_000L
            )
        )
        session.topTraderPosition = listOf(
            TopTraderLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = whalePosRatio.toString(),
                longPosition = "0.60",
                shortPosition = "0.40",
                timestamp = 1_000L
            )
        )
        session.klines = listOf(
            candleWithDelta(1_000L, cvdFirstDelta),
            candleWithDelta(2_000L, cvdLastDelta)
        )
        for (i in 0 until counter5mBars) {
            val regime = if (counterBullBars) "EXPANSIVE BUYING" else "EXPANSIVE SELLING"
            val dPct = if (counterBullBars) 18.0 else -18.0
            session.appendTfWindowSnapshot(
                tf = "5m",
                snapshot = OrderFlowSnapshot(
                    timestampMs = (i + 1) * 300_000L,
                    deltaPct = dPct,
                    priceDeltaPct = if (counterBullBars) 0.25 else -0.25,
                    regimeStr = regime,
                    effortRatio = 1.5,
                    flowEfficiency = 0.15,
                    directionalEfficiency = 0.02
                ),
                dirEff = 0.02
            )
        }
        return session
    }

    private fun candleWithDelta(openTime: Long, delta: Double): KlineCandle {
        // total volume = 100, takerBuy = (100 + delta) / 2
        val vol = 100.0
        val buy = ((vol + delta) / 2.0).coerceIn(0.0, vol)
        return KlineCandle(
            openTime = openTime,
            open = 100.0,
            high = 101.0,
            low = 99.0,
            close = 100.5,
            volume = vol,
            closeTime = openTime + 299_999L,
            quoteVolume = 10_000.0,
            trades = 100L,
            takerBuyBaseVolume = buy,
            takerBuyQuoteVolume = buy * 100.0
        )
    }

    @Test
    fun exactScoringMath_and_earlyBull_premiumTier() {
        val session = buildSession(
            cvdFirstDelta = -10.0,
            cvdLastDelta = 25.0,
            whalePosRatio = 1.60, // +15 whalePosPts, +20 whaleAlignPts
            globalLsRatio = 1.20,
            fundingRate = 0.00005, // 0.005% -> 0 pts
            markPrice = 100.0,
            indexPrice = 100.0
        )
        val smpe = Card3SmpeState(
            regimeLabel = "ACCUMULATION", // +20
            capitalRatio = 3.5, // +20
            longCapitalDeltaPct = 0.40,
            shortCapitalDeltaPct = -0.10 // spread = +0.50 -> +20 capDeltaPts
        )
        val oi = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS", // +15 oiRegimePts
            oiRegime20 = "NEW LONG EXPANSION", // +15 oi20RegimePts
            leverageScore = 25
        )
        val of = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE BUYING", // +25
            netDelta = 20.0,
            deltaPct = 20.0,
            directionalEfficiencyBias = "BULLISH ALIGNED", // +20
            persistenceLabel = "ESTABLISHED (4w)", // +15
            momentumLabel = "STRENGTHENING ↑", // +10
            debugState = WyckoffDebugState(
                flowEfficiency = 0.30, // +20
                effortRatio = 1.6
            )
        )

        val result = FlowConsensusEngine.evaluate(session, smpe, oi, of, "5m")

        // rawStructuralScore = 50 + 20 + 20 + 15 + 15 = 120 -> clamped 100
        assertEquals(120, result.rawStructuralScore)
        assertEquals(100, result.structuralDirectionScore)
        assertEquals("STRONG BULLISH", result.structuralDirectionLabel)

        // rawFlowScore = 50 + 25 + 20 + 20 + 15 + 10 = 140 -> clamped 100
        assertEquals(100, result.flowScore)
        assertEquals("CONFIRMED BUYING", result.flowLabel)

        // flowDevPts = ((100-50)/50)*30 = 30; rawTactical = 50 + 30 + 15 + 10 = 105 -> 100
        assertEquals(100, result.tacticalDirectionScore)

        // inventoryScore = 50 + 20 + 15 + 20 = 105 -> 100
        assertEquals(100, result.inventoryScore)
        assertEquals(0, result.crowdingRiskScore)

        // directionalEdge = ((50+50+50)/3)*2 = 100; floor = +6 -> 106 -> clamped 100
        assertEquals(100, result.tradeabilityScore)
        assertEquals("PREMIUM", result.tradeabilityTier)
        assertEquals("EARLY BULL", result.campaignStage)
    }

    @Test
    fun v51CounterFlowDecay_and_tradeabilityDeduction_alignedVsCounter() {
        // Test bullish structural (50 + 20 + 5 + 15 + 0 = 90) vs bearish tactical (<45) with 5 counter bars (decay = 15)
        val sessionAligned = buildSession(
            cvdFirstDelta = -5.0,
            cvdLastDelta = 10.0, // +15
            whalePosRatio = 1.0, // 0
            globalLsRatio = 1.60, // +20 skewAlignPts when LONG crowding
            fundingRate = 0.0005, // 0.05% -> +50 fundingMagPts (LONG side)
            markPrice = 100.5,
            indexPrice = 100.0, // +0.50% -> +20 basisAlignPts
            counter5mBars = 5
        )
        val smpeBull = Card3SmpeState(
            regimeLabel = "ACCUMULATION", // +20
            capitalRatio = 1.2, // +5
            longCapitalDeltaPct = 0.05,
            shortCapitalDeltaPct = 0.0
        )
        val oiBearTact = Card6OiFlowRegimeState(
            activeRegime = "NEW SHORTS", // -15
            oiRegime20 = "BALANCED OI TRAJECTORY",
            leverageScore = 30
        )
        val ofBear = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE SELLING", // -25
            netDelta = -20.0,
            deltaPct = -20.0,
            directionalEfficiencyBias = "BEARISH ALIGNED", // -20
            persistenceLabel = "INITIAL (1w)",
            momentumLabel = "STRENGTHENING ↑", // isNetBuy=false -> -10
            debugState = WyckoffDebugState(flowEfficiency = 0.30) // isNetBuy=false -> -20
        )

        val alignedResult = FlowConsensusEngine.evaluate(sessionAligned, smpeBull, oiBearTact, ofBear, "5m")

        // rawStructuralScore = 50 + 20 + 5 + 15 + 0 = 90; tactical < 45; 5 counter bars -> decay = 15 -> 75
        assertEquals(90, alignedResult.rawStructuralScore)
        assertEquals(5, alignedResult.breakdown.counterFlowBars)
        assertEquals(15, alignedResult.breakdown.decayPts)
        assertEquals(75, alignedResult.structuralDirectionScore)
        // Crowding: 50 + 20 + 20 + 0 = 90 (LONG side, aligned with struct > 50 -> 0.28 * 90 = 25.2)
        assertEquals(90, alignedResult.crowdingRiskScore)
        assertEquals(true, alignedResult.breakdown.isAlignedWithCrowding)
        assertEquals(25.2, alignedResult.breakdown.crowdingDeduction, 0.01)
        // Structural floor = +6 because |75 - 50| = 25 >= 25
        assertEquals(6, alignedResult.breakdown.structuralFloor)

        // Now flip funding negative (SHORT crowding side -> counter to bullish structure -> 0.15x deduction)
        val sessionCounter = buildSession(
            cvdFirstDelta = -5.0,
            cvdLastDelta = 10.0,
            whalePosRatio = 1.0,
            globalLsRatio = 0.60, // <= 0.65 -> +20 skewAlignPts on SHORT side
            fundingRate = -0.0005, // -0.05% -> +50 fundingMagPts (SHORT side)
            markPrice = 99.5,
            indexPrice = 100.0, // -0.50% -> +20 basisAlignPts on SHORT side
            counter5mBars = 8 // 8 * 3 = 24 -> capped at 20!
        )
        val counterResult = FlowConsensusEngine.evaluate(sessionCounter, smpeBull, oiBearTact, ofBear, "5m")
        assertEquals(20, counterResult.breakdown.decayPts)
        assertEquals(70, counterResult.structuralDirectionScore)
        assertEquals(false, counterResult.breakdown.isAlignedWithCrowding)
        assertEquals(13.5, counterResult.breakdown.crowdingDeduction, 0.01) // 0.15 * 90
        assertEquals(0, counterResult.breakdown.structuralFloor) // |70 - 50| = 20 < 25
    }

    @Test
    fun allEightCampaignStages_exactPrecedenceBoundaries() {
        // 1. EARLY BULL: struct > 55, tact >= 55, crowd < 40
        assertEquals("EARLY BULL", evalStage(structBias = "BULL_MOD", tactBias = "BULL", funding = 0.0001).campaignStage)

        // 2. ESTABLISHED BULL: struct > 65, tact >= 50, crowd in 40..60
        assertEquals("ESTABLISHED BULL", evalStage(structBias = "BULL_STRONG", tactBias = "BULL", funding = 0.0005).campaignStage)

        // 3. LATE-STAGE BULL: struct > 65, tact >= 50, crowd > 60
        assertEquals("LATE-STAGE BULL", evalStage(structBias = "BULL_STRONG", tactBias = "BULL", funding = 0.0010).campaignStage)

        // 4. BULL EXHAUSTION: struct > 65, tact < 50, crowd > 70
        assertEquals("BULL EXHAUSTION", evalStage(structBias = "BULL_STRONG", tactBias = "BEAR", funding = 0.0015).campaignStage)

        // 5. DISTRIBUTION: struct in 45..65, inv < 45
        assertEquals("DISTRIBUTION", evalStage(structBias = "NEUTRAL_55", tactBias = "NEUTRAL", invLow = true, funding = 0.0001).campaignStage)

        // 6. EARLY / ESTABLISHED BEAR: struct < 45, tact <= 45, crowd < 60
        assertEquals("EARLY / ESTABLISHED BEAR", evalStage(structBias = "BEAR", tactBias = "BEAR", funding = -0.0001).campaignStage)

        // 7. LATE-STAGE BEAR / SQUEEZE RISK: struct < 45, crowd >= 60
        assertEquals("LATE-STAGE BEAR / SQUEEZE RISK", evalStage(structBias = "BEAR", tactBias = "BEAR", funding = -0.0010).campaignStage)

        // 8. RANGEBOUND / ROTATION: else
        assertEquals("RANGEBOUND / ROTATION", evalStage(structBias = "NEUTRAL_55", tactBias = "NEUTRAL", invLow = false, funding = 0.0001).campaignStage)
    }

    private fun evalStage(
        structBias: String,
        tactBias: String,
        invLow: Boolean = false,
        funding: Double = 0.0001
    ): com.siam.perpradarscanner.data.model.Card8FlowConsensusState {
        val (smpeRegime, capRatio, whaleRatio) = when (structBias) {
            "BULL_STRONG" -> Triple("SPONSORED_RALLY", 4.0, 1.60) // 50+25+20+15+15 = 125 (decays stay > 65)
            "BULL_MOD" -> Triple("ACCUMULATION", 2.0, 1.20) // 50+20+15+15+10 = 110 -> 100
            "BEAR" -> Triple("ABANDONMENT", 0.5, 0.70) // 50-25-15-15-15 = -20 -> 0
            else -> Triple("NEUTRAL", 1.1, 1.0) // 50+0+5+0+0 = 55
        }
        val session = buildSession(
            cvdFirstDelta = if (structBias == "BEAR") 10.0 else if (structBias == "NEUTRAL_55") 0.0 else -10.0,
            cvdLastDelta = if (structBias == "BEAR") -10.0 else if (structBias == "NEUTRAL_55") 0.0 else 10.0,
            whalePosRatio = whaleRatio,
            globalLsRatio = 1.0,
            fundingRate = funding,
            markPrice = 100.0,
            indexPrice = 100.0
        )
        val smpe = Card3SmpeState(
            regimeLabel = smpeRegime,
            capitalRatio = capRatio,
            longCapitalDeltaPct = if (invLow) -0.40 else if (structBias == "BEAR") -0.30 else 0.30,
            shortCapitalDeltaPct = if (invLow) 0.10 else 0.0
        )
        val oi = when (tactBias) {
            "BULL" -> Card6OiFlowRegimeState(activeRegime = "NEW LONGS", oiRegime20 = "NEW LONG EXPANSION")
            "BEAR" -> Card6OiFlowRegimeState(activeRegime = "NEW SHORTS", oiRegime20 = "NEW SHORT EXPANSION")
            else -> Card6OiFlowRegimeState(activeRegime = "NEUTRAL", oiRegime20 = if (invLow) "NEW SHORT EXPANSION" else "BALANCED OI TRAJECTORY")
        }
        val of = when (tactBias) {
            "BULL" -> Card7OrderFlowRegimeState(
                activeRegime = "EXPANSIVE BUYING",
                netDelta = 15.0,
                deltaPct = 15.0,
                directionalEfficiencyBias = "BULLISH ALIGNED",
                persistenceLabel = "ESTABLISHED (4w)",
                momentumLabel = "STRENGTHENING ↑",
                debugState = WyckoffDebugState(flowEfficiency = 0.28)
            )
            "BEAR" -> Card7OrderFlowRegimeState(
                activeRegime = "EXPANSIVE SELLING",
                netDelta = -15.0,
                deltaPct = -15.0,
                directionalEfficiencyBias = "BEARISH ALIGNED",
                persistenceLabel = "ESTABLISHED (4w)",
                momentumLabel = "STRENGTHENING ↑",
                debugState = WyckoffDebugState(flowEfficiency = 0.28)
            )
            else -> Card7OrderFlowRegimeState(
                activeRegime = "BALANCED FLOW",
                netDelta = 0.0,
                deltaPct = 0.0,
                directionalEfficiencyBias = "NEUTRAL",
                persistenceLabel = "INITIAL (1w)",
                momentumLabel = "STABLE →",
                debugState = WyckoffDebugState(flowEfficiency = 0.05)
            )
        }
        val state = FlowConsensusEngine.evaluate(session, smpe, oi, of, "5m")
        assertTrue(state.tradeabilityScore in 0..100)
        return state
    }
}
