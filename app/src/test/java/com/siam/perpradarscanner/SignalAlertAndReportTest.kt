package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.alert.DiagnosticReportFormatter
import com.siam.perpradarscanner.data.alert.SignalAlertNotifier
import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.ui.viewmodel.ScannerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalAlertAndReportTest {

    private fun sampleRow(
        isDeadMarket: Boolean = false,
        tradeabilityScore: Int = 82,
        tradeabilityTier: String = "PREMIUM",
        campaignStage: String = "EARLY BULL",
        crowdingRiskScore: Int = 18,
        structuralDirectionScore: Int = 76,
        tacticalDirectionScore: Int = 71,
        inventoryScore: Int = 68,
        oiActiveRegime: String = "NEW LONGS",
        ofActiveRegime: String = "EXPANSIVE BUYING"
    ) = ScannerEvaluator.buildRowState(
        symbol = "SOLUSDT",
        timeframe = "5m",
        livePrice = 152.345,
        priceChange24hPct = 4.25,
        quoteVolume24h = 250_000_000.0,
        isPinned = true,
        card3 = Card3SmpeState(
            regimeLabel = if (campaignStage == "EARLY BULL") "ACCUMULATION" else "DISTRIBUTION",
            capitalRatio = 1.85
        ),
        card6 = Card6OiFlowRegimeState(
            activeRegime = oiActiveRegime,
            oiDeltaPercent = 2.40,
            oiRegime20 = if (campaignStage == "EARLY BULL") "NEW LONG EXPANSION" else "NEW SHORT EXPANSION",
            oiDelta20Pct = 6.10
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = ofActiveRegime,
            deltaPct = if (campaignStage == "EARLY BULL") 18.5 else -18.5,
            persistenceLabel = "20w HIGH CONVICTION",
            debugState = WyckoffDebugState(effortRatio = 1.65)
        ),
        card8 = Card8FlowConsensusState(
            structuralDirectionScore = structuralDirectionScore,
            tacticalDirectionScore = tacticalDirectionScore,
            inventoryScore = inventoryScore,
            crowdingRiskScore = crowdingRiskScore,
            tradeabilityScore = tradeabilityScore,
            tradeabilityTier = tradeabilityTier,
            campaignStage = campaignStage,
            consensusState = if (campaignStage == "EARLY BULL") "STRONG BULLISH CONTINUATION" else "STRONG BEARISH CONTINUATION",
            intentState = "TREND INITIATION",
            invVsFlowBias = if (campaignStage == "EARLY BULL") "STRONG BULLISH" else "STRONG BEARISH"
        ),
        valtState = ValtVolatilityState(
            moveMode = ValtMoveMode.FULL_CANDLE,
            targetVolPct = 1.5,
            highIntensityPct = 4.0,
            rawIntensityYardstick = if (isDeadMarket) 1.0 else 2.2,
            volScaleFactor = if (isDeadMarket) 1.0 / 1.5 else 1.0,
            latestRawMovePct = 2.5,
            intensityRatio = 1.14,
            isDeadMarket = isDeadMarket,
            isHighIntensity = false
        ),
        hysteresisTracker = StageHysteresisTracker(),
        nowMs = 1_000_000L
    ).first

    private fun sampleCleanEarlyBearRow(
        isDeadMarket: Boolean = false,
        tradeabilityScore: Int = 78,
        tradeabilityTier: String = "HIGH",
        crowdingRiskScore: Int = 22
    ) = sampleRow(
        isDeadMarket = isDeadMarket,
        tradeabilityScore = tradeabilityScore,
        tradeabilityTier = tradeabilityTier,
        campaignStage = "EARLY / ESTABLISHED BEAR",
        crowdingRiskScore = crowdingRiskScore,
        structuralDirectionScore = 24,
        tacticalDirectionScore = 28,
        inventoryScore = 30,
        oiActiveRegime = "NEW SHORTS",
        ofActiveRegime = "EXPANSIVE SELLING"
    )

    @Test
    fun shouldTriggerTransitionAlert_defaultsToCleanSignalsOnlyAndRespectsToggle() {
        val cleanBullRow = sampleRow(isDeadMarket = false)
        val cleanBearRow = sampleCleanEarlyBearRow(isDeadMarket = false)
        val lowTradeBullRow = sampleRow(tradeabilityScore = 33, tradeabilityTier = "LOW")
        val trapBullRow = sampleRow(ofActiveRegime = "LONG TRAP")
        val lowTradeBearRow = sampleCleanEarlyBearRow(tradeabilityScore = 35, tradeabilityTier = "LOW")
        val deadRow = sampleRow(isDeadMarket = true)

        val bullTransition = StageTransitionEvent(
            id = 1L,
            timestampMs = 1_000_000L,
            symbol = "SOLUSDT",
            timeframe = "5m",
            fromStage = "RANGEBOUND / ROTATION",
            toStage = "EARLY BULL",
            tradeabilityScore = 82,
            tradeabilityTier = "PREMIUM",
            price = 152.345
        )
        val earlyBearTransition = bullTransition.copy(toStage = "EARLY BEAR")
        val lateBullTransition = bullTransition.copy(toStage = "LATE-STAGE BULL")

        assertTrue(cleanBullRow.cleanBullChecklist.isClean)
        assertTrue(cleanBearRow.cleanBearChecklist.isClean)
        assertFalse(lowTradeBullRow.cleanBullChecklist.isClean)
        assertFalse(trapBullRow.cleanBullChecklist.isClean)
        assertFalse(lowTradeBearRow.cleanBearChecklist.isClean)

        // Default cleanSignalsOnly = true: permits 3-gate CLEAN setups only
        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, cleanBullRow, alertsEnabled = true))
        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(earlyBearTransition, cleanBearRow, alertsEnabled = true))

        // Suppresses non-clean Early Bull/Bear transitions when cleanSignalsOnly = true
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, lowTradeBullRow, alertsEnabled = true, cleanSignalsOnly = true))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, trapBullRow, alertsEnabled = true, cleanSignalsOnly = true))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(earlyBearTransition, lowTradeBearRow, alertsEnabled = true, cleanSignalsOnly = true))

        // Optional All Early mode (cleanSignalsOnly = false) allows non-clean active-volatility transitions
        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, lowTradeBullRow, alertsEnabled = true, cleanSignalsOnly = false))
        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, trapBullRow, alertsEnabled = true, cleanSignalsOnly = false))
        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(earlyBearTransition, lowTradeBearRow, alertsEnabled = true, cleanSignalsOnly = false))

        // Always blocks disabled alerts, dead market, non-Early stages, and null transitions
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, cleanBullRow, alertsEnabled = false, cleanSignalsOnly = false))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, deadRow, alertsEnabled = true, cleanSignalsOnly = false))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(lateBullTransition, cleanBullRow, alertsEnabled = true, cleanSignalsOnly = false))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(null, cleanBullRow, alertsEnabled = true, cleanSignalsOnly = false))

        assertEquals(
            "SOLUSDT (5m): CLEAN EARLY BULL • Trade 82 (PREMIUM) • VolScale 1.00x",
            SignalAlertNotifier.formatNotificationBody(bullTransition, cleanBullRow)
        )
        assertEquals(
            "SOLUSDT (5m): EARLY BULL • Trade 33 (LOW) • VolScale 1.00x",
            SignalAlertNotifier.formatNotificationBody(
                bullTransition.copy(tradeabilityScore = 33, tradeabilityTier = "LOW"),
                lowTradeBullRow
            )
        )
    }

    @Test
    fun transitionAlertTracker_firesOnceOnDelayedGate3CompletionAndResetsAfterLeavingStage() {
        val tracker = SignalAlertNotifier.TransitionAlertTracker()
        val bullTransition = StageTransitionEvent(
            id = 1L,
            timestampMs = 1_000_000L,
            symbol = "SOLUSDT",
            timeframe = "5m",
            fromStage = "RANGEBOUND / ROTATION",
            toStage = "EARLY BULL",
            tradeabilityScore = 45,
            tradeabilityTier = "LOW",
            price = 152.345
        )
        val gate2Of3DeadRow = sampleRow(isDeadMarket = true)
        val cleanBullRow = sampleRow(isDeadMarket = false)
        val trendingBullRow = sampleRow(campaignStage = "TRENDING BULL")

        // 1) Enters EARLY BULL while still DEAD MKT (Gate 2/3) -> suppressed
        assertNull(
            tracker.evaluateAlertEvent(
                transition = bullTransition,
                row = gate2Of3DeadRow,
                alertsEnabled = true,
                cleanSignalsOnly = true
            )
        )

        // 2) Stays in EARLY BULL (transition == null) and clears Gate 3 -> fires once!
        val delayedEvent = tracker.evaluateAlertEvent(
            transition = null,
            row = cleanBullRow,
            alertsEnabled = true,
            cleanSignalsOnly = true
        )
        assertNotNull(delayedEvent)
        assertEquals("EARLY BULL", delayedEvent!!.toStage)

        // 3) Next scan cycle still in CLEAN EARLY BULL -> deduplicated (no duplicate ping)
        assertNull(
            tracker.evaluateAlertEvent(
                transition = null,
                row = cleanBullRow,
                alertsEnabled = true,
                cleanSignalsOnly = true
            )
        )

        // 4) Leaves EARLY BULL -> deduplication key clears
        assertNull(
            tracker.evaluateAlertEvent(
                transition = null,
                row = trendingBullRow,
                alertsEnabled = true,
                cleanSignalsOnly = true
            )
        )

        // 5) Re-enters CLEAN EARLY BULL later -> fires again cleanly
        assertNotNull(
            tracker.evaluateAlertEvent(
                transition = bullTransition.copy(tradeabilityScore = 82, tradeabilityTier = "PREMIUM"),
                row = cleanBullRow,
                alertsEnabled = true,
                cleanSignalsOnly = true
            )
        )
    }

    @Test
    fun diagnosticReportFormatter_includesAllKeyFieldsAndGates() {
        val row = sampleRow(isDeadMarket = false)
        val report = DiagnosticReportFormatter.format(row)

        assertTrue(report.contains("SOLUSDT (5m)"))
        assertTrue(report.contains("$152.345"))
        assertTrue(report.contains("Confirmed Stage: EARLY BULL"))
        assertTrue(report.contains("Consensus: STRONG BULLISH CONTINUATION | Intent: TREND INITIATION"))
        assertTrue(report.contains("Struct 76 | Tact 71 | Inv 68 | Crowd 18 | Trade 82 (PREMIUM)"))
        assertTrue(report.contains("NEW LONGS (+2.40%)"))
        assertTrue(report.contains("NEW LONG EXPANSION (+6.10%)"))
        assertTrue(report.contains("Wyckoff: EXPANSIVE BUYING"))
        assertTrue(report.contains("1.65x"))
        assertTrue(report.contains("VALT (Full Candle): VolScale 1.00x | Raw 2.20%"))
        assertTrue(report.contains("Active Range 1.50%–4.00% | Gate3=PASS"))
        assertTrue(report.contains("CLEAN EARLY BULL: ALL 3 GATES PASSED"))
        assertTrue(report.contains("CLEAN EARLY BEAR: INCOMPLETE"))
    }

    @Test
    fun applyPriceTickToRow_updatesFormingCandleCloseHighLowWithoutMutatingHistoricalCandles() {
        val bar0 = KlineCandle(
            openTime = 1_000L,
            open = 150.0,
            high = 151.5,
            low = 149.2,
            close = 151.0,
            volume = 1_000.0,
            closeTime = 2_000L,
            quoteVolume = 151_000.0,
            trades = 50L,
            takerBuyBaseVolume = 600.0,
            takerBuyQuoteVolume = 90_600.0
        )
        val bar1 = KlineCandle(
            openTime = 2_000L,
            open = 151.0,
            high = 152.0,
            low = 150.5,
            close = 151.8,
            volume = 1_200.0,
            closeTime = 3_000L,
            quoteVolume = 182_000.0,
            trades = 60L,
            takerBuyBaseVolume = 700.0,
            takerBuyQuoteVolume = 106_000.0
        )
        val initialRow = sampleRow().copy(
            livePrice = 151.8,
            activeCandleOpen = 151.0,
            recentKlines = listOf(bar0, bar1)
        )

        val higherTickRow = ScannerViewModel.applyPriceTickToRow(
            existingRow = initialRow,
            newPrice = 154.0,
            newQuoteVolume24h = 260_000_000.0
        )
        assertNotNull(higherTickRow)
        assertEquals(154.0, higherTickRow!!.livePrice, 0.0001)
        assertEquals(260_000_000.0, higherTickRow.quoteVolume24h, 0.01)
        assertEquals(2, higherTickRow.recentKlines.size)
        // Historical bar0 remains unchanged
        assertEquals(bar0, higherTickRow.recentKlines[0])
        // Forming bar1 updates close & high while preserving low and open
        val updatedBar1High = higherTickRow.recentKlines[1]
        assertEquals(151.0, updatedBar1High.open, 0.0001)
        assertEquals(154.0, updatedBar1High.close, 0.0001)
        assertEquals(154.0, updatedBar1High.high, 0.0001)
        assertEquals(150.5, updatedBar1High.low, 0.0001)

        val lowerTickRow = ScannerViewModel.applyPriceTickToRow(
            existingRow = higherTickRow,
            newPrice = 148.5
        )
        assertNotNull(lowerTickRow)
        assertEquals(bar0, lowerTickRow!!.recentKlines[0])
        val updatedBar1Low = lowerTickRow.recentKlines[1]
        assertEquals(148.5, updatedBar1Low.close, 0.0001)
        assertEquals(154.0, updatedBar1Low.high, 0.0001)
        assertEquals(148.5, updatedBar1Low.low, 0.0001)

        // Same price tick produces no redundant row copy
        assertNull(ScannerViewModel.applyPriceTickToRow(lowerTickRow, 148.5))
    }
}
