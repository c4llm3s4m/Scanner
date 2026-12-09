package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.alert.DiagnosticReportFormatter
import com.siam.perpradarscanner.data.alert.SignalAlertNotifier
import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalAlertAndReportTest {

    private fun sampleRow(isDeadMarket: Boolean = false) = ScannerEvaluator.buildRowState(
        symbol = "SOLUSDT",
        timeframe = "5m",
        livePrice = 152.345,
        priceChange24hPct = 4.25,
        quoteVolume24h = 250_000_000.0,
        isPinned = true,
        card3 = Card3SmpeState(
            regimeLabel = "ACCUMULATION",
            capitalRatio = 1.85
        ),
        card6 = Card6OiFlowRegimeState(
            activeRegime = "NEW LONGS",
            oiDeltaPercent = 2.40,
            oiRegime20 = "NEW LONG EXPANSION",
            oiDelta20Pct = 6.10
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = "EXPANSIVE BUYING",
            deltaPct = 18.5,
            persistenceLabel = "20w HIGH CONVICTION",
            debugState = WyckoffDebugState(effortRatio = 1.65)
        ),
        card8 = Card8FlowConsensusState(
            structuralDirectionScore = 76,
            tacticalDirectionScore = 71,
            inventoryScore = 68,
            crowdingRiskScore = 18,
            tradeabilityScore = 82,
            tradeabilityTier = "PREMIUM",
            campaignStage = "EARLY BULL",
            consensusState = "STRONG BULLISH CONTINUATION",
            intentState = "TREND INITIATION",
            invVsFlowBias = "STRONG BULLISH"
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

    @Test
    fun shouldTriggerTransitionAlert_respectsAlertsEnabledDeadMarketAndTargetStage() {
        val activeRow = sampleRow(isDeadMarket = false)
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

        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, activeRow, alertsEnabled = true))
        assertTrue(SignalAlertNotifier.shouldTriggerTransitionAlert(earlyBearTransition, activeRow, alertsEnabled = true))

        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, activeRow, alertsEnabled = false))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(bullTransition, deadRow, alertsEnabled = true))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(lateBullTransition, activeRow, alertsEnabled = true))
        assertFalse(SignalAlertNotifier.shouldTriggerTransitionAlert(null, activeRow, alertsEnabled = true))

        assertEquals(
            "SOLUSDT (5m): EARLY BULL • Trade 82 (PREMIUM) • VolScale 1.00x",
            SignalAlertNotifier.formatNotificationBody(bullTransition, activeRow)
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
}
