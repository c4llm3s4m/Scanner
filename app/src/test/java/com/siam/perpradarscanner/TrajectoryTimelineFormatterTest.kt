package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.rule.RecordedScanPoint
import com.siam.perpradarscanner.data.rule.TrajectoryStepPhase
import com.siam.perpradarscanner.data.rule.TrajectoryTimelineFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrajectoryTimelineFormatterTest {

    private fun scanPoint(
        timestampMs: Long,
        livePrice: Double = 0.03355,
        struct: Int = 75,
        tact: Int = 80,
        inv: Int = 60,
        crowd: Int = 35,
        trade: Int = 72,
        oiDeltaPct: Double = 0.42,
        deltaPct: Double = -6.3,
        buySharePct: Double? = null,
        sellSharePct: Double? = null,
        confirmedStage: String = "LATE-STAGE BEAR / SQUEEZE RISK",
        bearSubStage: String = "",
        oiRegime: String = "NEW SHORTS",
        flowRegime: String = "BALANCED FLOW",
        consensusState: String = "SHORT TRAP",
        tradeabilityTier: String = "GOOD",
        intentState: String = "PROFIT TAKING",
        exitClassification: String = ""
    ): RecordedScanPoint = RecordedScanPoint(
        timestampMs = timestampMs,
        livePrice = livePrice,
        struct = struct,
        tact = tact,
        inv = inv,
        crowd = crowd,
        trade = trade,
        oiDeltaPct = oiDeltaPct,
        oi20bPct = 1.0,
        effortRatio = 1.2,
        volScale = 1.0,
        change24hPct = 2.0,
        confirmedStage = confirmedStage,
        oiRegime = oiRegime,
        flowRegime = flowRegime,
        bearSubStage = bearSubStage,
        deltaPct = deltaPct,
        buySharePct = buySharePct,
        sellSharePct = sellSharePct,
        consensusState = consensusState,
        tradeabilityTier = tradeabilityTier,
        intentState = intentState,
        exitClassification = exitClassification
    )

    @Test
    fun buildRows_formatsStepsDeltaStepPriceScoresFlowAndExitFlag() {
        val base = 1_797_600_000_000L
        val pts = listOf(
            scanPoint(timestampMs = base, livePrice = 0.03355, deltaPct = -6.3),
            scanPoint(
                timestampMs = base + 41_100L,
                livePrice = 1.2345,
                oiDeltaPct = -1.25,
                deltaPct = 20.0,
                buySharePct = 60.0,
                sellSharePct = 40.0,
                confirmedStage = "EARLY / ESTABLISHED BEAR",
                bearSubStage = "EARLY_BEAR",
                exitClassification = "DELEVERAGING"
            ),
            scanPoint(
                timestampMs = base + 41_100L + 135_000L,
                livePrice = 65_432.10,
                oiDeltaPct = 0.0,
                deltaPct = 0.0,
                exitClassification = "NONE",
                intentState = "SHORT COVERING"
            )
        )

        val rows = TrajectoryTimelineFormatter.buildRows(pts, triggerIndex = 1)
        assertEquals(3, rows.size)

        // Row 0: t-1 (pre-trigger), derived B/S shares, intent fallback for exit flag
        val r0 = rows[0]
        assertEquals("t-1", r0.stepLabel)
        assertEquals(TrajectoryStepPhase.PRE_TRIGGER, r0.phase)
        assertEquals("--", r0.deltaStepText)
        assertEquals("0.03355", r0.priceText)
        assertEquals("+0.42%", r0.oiDeltaText)
        assertEquals("-6.3%", r0.flowDeltaText)
        assertEquals("46.9%B / 53.1%S", r0.flowShareText)
        assertEquals("LATE-STAGE BEAR / SQUEEZE RISK", r0.stageText)
        assertEquals("NEW SHORTS", r0.oiRegimeText)
        assertEquals("BALANCED FLOW", r0.flowRegimeText)
        assertEquals("SHORT TRAP", r0.consensusText)
        assertEquals("GOOD", r0.tierText)
        assertEquals("PROFIT TAKING", r0.exitFlagText)
        assertFalse(r0.isExitClassification)

        // Row 1: t0 (trigger), persisted shares, exitClassification takes priority
        val r1 = rows[1]
        assertEquals("t0", r1.stepLabel)
        assertEquals(TrajectoryStepPhase.TRIGGER, r1.phase)
        assertEquals("41.1s", r1.deltaStepText)
        assertEquals("1.2345", r1.priceText)
        assertEquals("-1.25%", r1.oiDeltaText)
        assertEquals("+20.0%", r1.flowDeltaText)
        assertEquals("60.0%B / 40.0%S", r1.flowShareText)
        assertEquals("EARLY BEAR", r1.stageText)
        assertEquals("DELEVERAGING", r1.exitFlagText)
        assertTrue(r1.isExitClassification)

        // Row 2: t+1 (post-trigger), 2m15s delta, NONE exit falls back to intentState
        val r2 = rows[2]
        assertEquals("t+1", r2.stepLabel)
        assertEquals(TrajectoryStepPhase.POST_TRIGGER, r2.phase)
        assertEquals("2m15s", r2.deltaStepText)
        assertEquals("65432.10", r2.priceText)
        assertEquals("0.00%", r2.oiDeltaText)
        assertEquals("0.0%", r2.flowDeltaText)
        assertEquals("50.0%B / 50.0%S", r2.flowShareText)
        assertEquals("SHORT COVERING", r2.exitFlagText)
        assertFalse(r2.isExitClassification)
    }

    @Test
    fun buildRows_handlesSparseBackfillAndMissingFieldsGracefully() {
        val sparse = scanPoint(
            timestampMs = 1_797_600_000_000L,
            livePrice = Double.NaN,
            oiDeltaPct = Double.NaN,
            deltaPct = Double.POSITIVE_INFINITY,
            confirmedStage = "",
            oiRegime = "  ",
            flowRegime = "",
            consensusState = "",
            tradeabilityTier = "",
            intentState = "NONE",
            exitClassification = ""
        )
        val rows = TrajectoryTimelineFormatter.buildRows(listOf(sparse), triggerIndex = 99)
        assertEquals(1, rows.size)
        val r = rows.single()
        assertEquals("t0", r.stepLabel)
        assertEquals(TrajectoryStepPhase.TRIGGER, r.phase)
        assertEquals("--", r.deltaStepText)
        assertEquals("--", r.priceText)
        assertNull(r.oiDeltaPct)
        assertEquals("--", r.oiDeltaText)
        assertNull(r.flowDeltaPct)
        assertEquals("--", r.flowDeltaText)
        assertEquals("--", r.flowShareText)
        assertEquals("--", r.stageText)
        assertEquals("--", r.oiRegimeText)
        assertEquals("--", r.flowRegimeText)
        assertEquals("--", r.consensusText)
        assertEquals("--", r.tierText)
        assertEquals("--", r.exitFlagText)
        assertFalse(r.isExitClassification)
    }

    @Test
    fun deltaStepAndCompactPrice_edgeCases() {
        assertEquals("--", TrajectoryTimelineFormatter.formatDeltaStep(null, 100_000L))
        assertEquals("--", TrajectoryTimelineFormatter.formatDeltaStep(100_000L, 90_000L))
        assertEquals("0.0s", TrajectoryTimelineFormatter.formatDeltaStep(100_000L, 100_000L))
        assertEquals("41.1s", TrajectoryTimelineFormatter.formatDeltaStep(100_000L, 141_100L))
        assertEquals("2m05s", TrajectoryTimelineFormatter.formatDeltaStep(100_000L, 225_000L))
        assertEquals("1h05m", TrajectoryTimelineFormatter.formatDeltaStep(100_000L, 4_000_000L))

        assertEquals("--", TrajectoryTimelineFormatter.formatCompactPrice(0.0))
        assertEquals("--", TrajectoryTimelineFormatter.formatCompactPrice(-1.0))
        assertEquals("0.0004125", TrajectoryTimelineFormatter.formatCompactPrice(0.0004125))
        assertEquals("0.03355", TrajectoryTimelineFormatter.formatCompactPrice(0.03355))
        assertEquals("1.2345", TrajectoryTimelineFormatter.formatCompactPrice(1.2345))
        assertEquals("152.340", TrajectoryTimelineFormatter.formatCompactPrice(152.34))
        assertEquals("65432.10", TrajectoryTimelineFormatter.formatCompactPrice(65_432.1))
        assertTrue(TrajectoryTimelineFormatter.buildRows(emptyList(), 0).isEmpty())
    }
}
