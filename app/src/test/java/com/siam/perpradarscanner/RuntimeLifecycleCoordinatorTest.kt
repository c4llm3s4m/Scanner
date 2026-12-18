package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.runtime.BackgroundHarvestStatus
import com.siam.perpradarscanner.data.runtime.RuntimeLifecycleCoordinator
import com.siam.perpradarscanner.data.runtime.RuntimeLifecycleState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RuntimeLifecycleCoordinatorTest {

    @Test
    fun uiAttachDetach_withServiceOff_togglesLoopAndClampsCountAtZero() {
        val coordinator = RuntimeLifecycleCoordinator()

        val initialDetach = coordinator.onUiDetached()
        assertEquals(0, initialDetach.state.uiAttachedCount)
        assertFalse(initialDetach.shouldRunActiveLoop)

        val attach = coordinator.onUiAttached()
        assertEquals(1, attach.state.uiAttachedCount)
        assertTrue(attach.shouldRunActiveLoop)

        val detach = coordinator.onUiDetached()
        assertEquals(0, detach.state.uiAttachedCount)
        assertFalse(detach.shouldRunActiveLoop)

        val extraDetach = coordinator.onUiDetached()
        assertEquals(0, extraDetach.state.uiAttachedCount)
        assertFalse(extraDetach.shouldRunActiveLoop)
    }

    @Test
    fun uiDetach_withServiceOn_keepsLoopActiveHeadlessly() {
        val nowMs = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()
        val coordinator = RuntimeLifecycleCoordinator()

        coordinator.onUiAttached()
        coordinator.onBgScanToggled(true, nowMs)
        val started = coordinator.onServiceStarted(nowMs + 1_000L)
        assertTrue(started.state.serviceRunning)
        assertEquals(BackgroundHarvestStatus.RUNNING, started.state.backgroundStatus)
        assertTrue(started.shouldRunActiveLoop)

        val detached = coordinator.onUiDetached()
        assertEquals(0, detached.state.uiAttachedCount)
        assertTrue(detached.state.serviceRunning)
        assertTrue(detached.shouldRunActiveLoop)
    }

    @Test
    fun userStopService_clearsBgScanAndRespectsUiAttachment() {
        val nowMs = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()

        // Case A: UI detached -> stops active loop
        val detachedCoord = RuntimeLifecycleCoordinator()
        detachedCoord.onBgScanToggled(true, nowMs)
        detachedCoord.onServiceStarted(nowMs)
        val stoppedDetached = detachedCoord.onUserStopService(nowMs + 60_000L)
        assertFalse(stoppedDetached.state.bgScanEnabled)
        assertFalse(stoppedDetached.state.serviceRunning)
        assertFalse(stoppedDetached.state.pausedBySystemTimeout)
        assertTrue(stoppedDetached.shouldStopService)
        assertFalse(stoppedDetached.shouldRunActiveLoop)
        assertEquals(BackgroundHarvestStatus.STOPPED, stoppedDetached.state.backgroundStatus)

        // Case B: UI attached -> clears bgScanEnabled/serviceRunning while keeping UI loop running
        val attachedCoord = RuntimeLifecycleCoordinator()
        attachedCoord.onUiAttached()
        attachedCoord.onBgScanToggled(true, nowMs)
        attachedCoord.onServiceStarted(nowMs)
        val stoppedAttached = attachedCoord.onUserStopService(nowMs + 60_000L)
        assertFalse(stoppedAttached.state.bgScanEnabled)
        assertFalse(stoppedAttached.state.serviceRunning)
        assertTrue(stoppedAttached.shouldStopService)
        assertTrue(stoppedAttached.shouldRunActiveLoop)
    }

    @Test
    fun serviceTimeout_preservesBgScan_pausesAndResumesOnForeground() {
        val nowMs = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()

        // Detached UI: timeout pauses and tears down active loop
        val detachedCoord = RuntimeLifecycleCoordinator()
        detachedCoord.onBgScanToggled(true, nowMs)
        detachedCoord.onServiceStarted(nowMs)
        val timeoutDetached = detachedCoord.onServiceTimeout(nowMs + RuntimeLifecycleCoordinator.DATA_SYNC_SOFT_LIMIT_MS)
        assertTrue(timeoutDetached.state.bgScanEnabled)
        assertTrue(timeoutDetached.state.pausedBySystemTimeout)
        assertFalse(timeoutDetached.state.serviceRunning)
        assertEquals(nowMs + RuntimeLifecycleCoordinator.DATA_SYNC_SOFT_LIMIT_MS, timeoutDetached.state.timeoutAtMs)
        assertFalse(timeoutDetached.shouldRunActiveLoop)
        assertTrue(timeoutDetached.shouldStopService)
        assertEquals(BackgroundHarvestStatus.PAUSED_DATA_SYNC_TIMEOUT, timeoutDetached.state.backgroundStatus)

        val fgResume = detachedCoord.onAppForegrounded(nowMs + RuntimeLifecycleCoordinator.DATA_SYNC_SOFT_LIMIT_MS + 30_000L)
        assertTrue(fgResume.shouldResumeServiceOnForeground)
        assertFalse(fgResume.state.pausedBySystemTimeout)

        // Attached UI: timeout keeps UI active loop running
        val attachedCoord = RuntimeLifecycleCoordinator()
        attachedCoord.onUiAttached()
        attachedCoord.onBgScanToggled(true, nowMs)
        attachedCoord.onServiceStarted(nowMs)
        val timeoutAttached = attachedCoord.onServiceTimeout(nowMs + 3_600_000L)
        assertTrue(timeoutAttached.state.bgScanEnabled)
        assertTrue(timeoutAttached.state.pausedBySystemTimeout)
        assertFalse(timeoutAttached.state.serviceRunning)
        assertTrue(timeoutAttached.shouldRunActiveLoop)
    }

    @Test
    fun appForegrounded_clearsTimeoutPauseAndResetsDataSyncSessionWindowAndRollover() {
        val day1Start = Instant.parse("2026-12-18T22:00:00Z").toEpochMilli()
        val coordinator = RuntimeLifecycleCoordinator()

        coordinator.onBgScanToggled(true, day1Start)
        coordinator.onServiceStarted(day1Start)
        coordinator.onServiceTimeout(day1Start + 3_600_000L)
        assertEquals(3_600_000L, coordinator.currentState.approxDataSyncElapsedMs(day1Start + 3_600_000L))
        assertEquals("2026-12-18", coordinator.currentState.quotaDateUtc)

        // Foregrounded on next UTC day resets elapsed counter and clears timeout pause
        val day2Fg = Instant.parse("2026-12-19T01:00:00Z").toEpochMilli()
        val fg = coordinator.onAppForegrounded(day2Fg)
        assertFalse(fg.state.pausedBySystemTimeout)
        assertNull(fg.state.timeoutAtMs)
        assertEquals(0L, fg.state.dataSyncElapsedMsToday)
        assertEquals("2026-12-19", fg.state.quotaDateUtc)
        assertTrue(fg.shouldResumeServiceOnForeground)
    }

    @Test
    fun explicitDisable_clearsPausedBySystemTimeout_preventingAutoResume() {
        val nowMs = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()
        val coordinator = RuntimeLifecycleCoordinator()

        coordinator.onBgScanToggled(true, nowMs)
        coordinator.onServiceStarted(nowMs)
        coordinator.onServiceTimeout(nowMs + 120_000L)
        assertTrue(coordinator.currentState.pausedBySystemTimeout)

        val disabled = coordinator.onBgScanToggled(false, nowMs + 180_000L)
        assertFalse(disabled.state.bgScanEnabled)
        assertFalse(disabled.state.pausedBySystemTimeout)
        assertNull(disabled.state.timeoutAtMs)

        val reopened = coordinator.onAppForegrounded(nowMs + 240_000L)
        assertFalse(reopened.shouldResumeServiceOnForeground)
        assertFalse(reopened.state.bgScanEnabled)
    }

    @Test
    fun dataSyncElapsedAccumulation_acrossMultipleSessions_remainsFiniteAndNonNegative() {
        val t0 = Instant.parse("2026-12-18T02:00:00Z").toEpochMilli()
        val coordinator = RuntimeLifecycleCoordinator(
            RuntimeLifecycleState(bgScanEnabled = true, quotaDateUtc = "2026-12-18")
        )

        // Session 1: 45 minutes
        coordinator.onServiceStarted(t0)
        assertEquals(15 * 60_000L, coordinator.currentState.approxDataSyncElapsedMs(t0 + 15 * 60_000L))
        coordinator.onServiceStopped(t0 + 45 * 60_000L)
        assertEquals(45 * 60_000L, coordinator.currentState.dataSyncElapsedMsToday)

        // Clock skew / earlier timestamp guard remains non-negative
        coordinator.onServiceStarted(t0 + 50 * 60_000L)
        assertEquals(45 * 60_000L, coordinator.currentState.approxDataSyncElapsedMs(t0 + 49 * 60_000L))

        // Session 2: +30 minutes -> 75 minutes total
        val stopped2 = coordinator.onServiceStopped(t0 + 80 * 60_000L)
        assertEquals(75 * 60_000L, stopped2.state.dataSyncElapsedMsToday)
        assertEquals(75 * 60_000L, stopped2.state.approxDataSyncElapsedMs(t0 + 90 * 60_000L))
    }

    @Test
    fun appForegrounded_sameUtcDay_preservesActiveSessionAndAccumulatedElapsed() {
        val t0 = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli()
        val coordinator = RuntimeLifecycleCoordinator(
            RuntimeLifecycleState(bgScanEnabled = true, quotaDateUtc = "2026-12-18")
        )

        // While service is actively running, foregrounding Activity must NOT reset sessionStart or elapsedToday
        coordinator.onServiceStarted(t0)
        val fgWhileRunning = coordinator.onAppForegrounded(t0 + 25 * 60_000L)
        assertFalse(fgWhileRunning.shouldResumeServiceOnForeground)
        assertEquals(t0, fgWhileRunning.state.dataSyncSessionStartMs)
        assertEquals(25 * 60_000L, fgWhileRunning.state.approxDataSyncElapsedMs(t0 + 25 * 60_000L))

        // After stopping on the same UTC day, reopening the app preserves today's accumulated runtime
        coordinator.onServiceStopped(t0 + 40 * 60_000L)
        val fgAfterStop = coordinator.onAppForegrounded(t0 + 45 * 60_000L)
        assertTrue(fgAfterStop.shouldResumeServiceOnForeground)
        assertEquals(40 * 60_000L, fgAfterStop.state.dataSyncElapsedMsToday)
        assertEquals(40 * 60_000L, fgAfterStop.state.approxDataSyncElapsedMs(t0 + 45 * 60_000L))
    }

    @Test
    fun checkpointActiveServiceElapsed_persistsWithoutDoubleCounting_andRollsUtcMidnight() {
        val preMidnight = Instant.parse("2026-12-18T23:55:00Z").toEpochMilli()
        val coordinator = RuntimeLifecycleCoordinator(
            RuntimeLifecycleState(bgScanEnabled = true, quotaDateUtc = "2026-12-18")
        )

        coordinator.onServiceStarted(preMidnight)
        val cp1 = coordinator.checkpointActiveServiceElapsed(preMidnight + 120_000L)
        assertEquals(120_000L, cp1.dataSyncElapsedMsToday)
        assertEquals(preMidnight + 120_000L, cp1.dataSyncSessionStartMs)
        assertEquals(150_000L, cp1.approxDataSyncElapsedMs(preMidnight + 150_000L))

        // Cross UTC midnight -> only post-midnight portion remains in dataSyncElapsedMsToday
        val afterMidnight = Instant.parse("2026-12-19T00:02:00Z").toEpochMilli()
        val cp2 = coordinator.checkpointActiveServiceElapsed(afterMidnight)
        assertEquals("2026-12-19", cp2.quotaDateUtc)
        assertEquals(120_000L, cp2.dataSyncElapsedMsToday)
        assertEquals(afterMidnight, cp2.dataSyncSessionStartMs)
        assertEquals(180_000L, cp2.approxDataSyncElapsedMs(afterMidnight + 60_000L))
    }
}
