package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.StageHysteresisTracker
import com.siam.perpradarscanner.data.model.BearSubStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StageHysteresisTrackerTest {

    @Test
    fun twoCycleDwell_requiresTwoConsecutiveObservations_beforeFlippingAndLogging() {
        val tracker = StageHysteresisTracker()

        // Cycle 1: initializes confirmedStage immediately with no transition event
        val (s1, ev1) = tracker.update(
            symbol = "BTCUSDT",
            timeframe = "5m",
            rawStage = "RANGEBOUND / ROTATION",
            crowdingRiskScore = 20,
            tradeabilityScore = 45,
            tradeabilityTier = "CHOPPY",
            price = 90_000.0,
            nowMs = 1_000L
        )
        assertEquals("RANGEBOUND / ROTATION", s1.confirmedStage)
        assertNull(s1.pendingStage)
        assertEquals(0, s1.pendingCount)
        assertNull(ev1)

        // Cycle 2: 1st flip to EARLY BULL -> stays RANGEBOUND, pending (1/2), no log event
        val (s2, ev2) = tracker.update(
            symbol = "BTCUSDT",
            timeframe = "5m",
            rawStage = "EARLY BULL",
            crowdingRiskScore = 20,
            tradeabilityScore = 72,
            tradeabilityTier = "GOOD",
            price = 90_200.0,
            nowMs = 2_000L
        )
        assertEquals("RANGEBOUND / ROTATION", s2.confirmedStage)
        assertEquals("EARLY BULL", s2.pendingStage)
        assertEquals(1, s2.pendingCount)
        assertNull(ev2)

        // Cycle 3: 2nd consecutive EARLY BULL -> commits transition & emits StageTransitionEvent
        val (s3, ev3) = tracker.update(
            symbol = "BTCUSDT",
            timeframe = "5m",
            rawStage = "EARLY BULL",
            crowdingRiskScore = 22,
            tradeabilityScore = 76,
            tradeabilityTier = "GOOD",
            price = 90_500.0,
            nowMs = 3_000L
        )
        assertEquals("EARLY BULL", s3.confirmedStage)
        assertNull(s3.pendingStage)
        assertEquals(0, s3.pendingCount)
        assertNotNull(ev3)
        assertEquals("RANGEBOUND / ROTATION", ev3!!.fromStage)
        assertEquals("EARLY BULL", ev3.toStage)
        assertEquals(76, ev3.tradeabilityScore)
    }

    @Test
    fun singleCycleFlicker_clearsPendingWithoutFlipping() {
        val tracker = StageHysteresisTracker()

        tracker.update("ETHUSDT", "5m", "EARLY BULL", 20, 70, "GOOD", 3000.0, 1_000L)
        val (s2, ev2) = tracker.update("ETHUSDT", "5m", "ESTABLISHED BULL", 45, 65, "GOOD", 3010.0, 2_000L)
        assertEquals("EARLY BULL", s2.confirmedStage)
        assertEquals("ESTABLISHED BULL", s2.pendingStage)
        assertEquals(1, s2.pendingCount)
        assertNull(ev2)

        // Reverts back to EARLY BULL on next cycle -> clears pending
        val (s3, ev3) = tracker.update("ETHUSDT", "5m", "EARLY BULL", 25, 72, "GOOD", 3005.0, 3_000L)
        assertEquals("EARLY BULL", s3.confirmedStage)
        assertNull(s3.pendingStage)
        assertEquals(0, s3.pendingCount)
        assertNull(ev3)
    }

    @Test
    fun bearSubStageSplit_obeysTwoCycleDwell() {
        val tracker = StageHysteresisTracker()

        val (s1, _) = tracker.update(
            symbol = "SOLUSDT",
            timeframe = "15m",
            rawStage = "EARLY / ESTABLISHED BEAR",
            crowdingRiskScore = 30, // EARLY_BEAR
            tradeabilityScore = 70,
            tradeabilityTier = "GOOD",
            price = 180.0,
            nowMs = 1_000L
        )
        assertEquals(BearSubStage.EARLY_BEAR, s1.confirmedBearSubStage)

        // 1st cycle at crowding 45 (ESTABLISHED_BEAR) -> stays EARLY_BEAR pending 1/2
        val (s2, ev2) = tracker.update(
            symbol = "SOLUSDT",
            timeframe = "15m",
            rawStage = "EARLY / ESTABLISHED BEAR",
            crowdingRiskScore = 45,
            tradeabilityScore = 66,
            tradeabilityTier = "GOOD",
            price = 178.0,
            nowMs = 2_000L
        )
        assertEquals(BearSubStage.EARLY_BEAR, s2.confirmedBearSubStage)
        assertEquals(BearSubStage.ESTABLISHED_BEAR, s2.pendingBearSubStage)
        assertNull(ev2)

        // 2nd cycle -> flips to ESTABLISHED_BEAR and logs
        val (s3, ev3) = tracker.update(
            symbol = "SOLUSDT",
            timeframe = "15m",
            rawStage = "EARLY / ESTABLISHED BEAR",
            crowdingRiskScore = 48,
            tradeabilityScore = 65,
            tradeabilityTier = "GOOD",
            price = 177.0,
            nowMs = 3_000L
        )
        assertEquals(BearSubStage.ESTABLISHED_BEAR, s3.confirmedBearSubStage)
        assertNotNull(ev3)
        assertEquals("EARLY BEAR", ev3!!.fromStage)
        assertEquals("ESTABLISHED BEAR", ev3.toStage)
    }
}
