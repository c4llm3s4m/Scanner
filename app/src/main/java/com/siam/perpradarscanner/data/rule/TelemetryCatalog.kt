package com.siam.perpradarscanner.data.rule

import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.WarningFlag
import kotlinx.serialization.Serializable

sealed interface TelemetryField {
    val label: String
}

@Serializable
enum class NumericField(override val label: String) : TelemetryField {
    LIVE_PRICE("Live Price"),
    STRUCT("Structural Score"),
    TACT("Tactical Score"),
    INV("Inventory Score"),
    CROWD("Crowding Risk"),
    TRADE("Tradeability Score"),
    OI_DELTA_PCT("OI Δ%"),
    OI_20B_PCT("OI 20b Δ%"),
    SMPE_RATIO("SMPE Capital Ratio"),
    DELTA_PCT("Order Flow Δ%"),
    CLOSED_DELTA_PCT("Closed Order Flow Δ%"),
    EFFORT_RATIO("Effort Ratio"),
    VOL_SCALE("VALT Vol Scale"),
    RAW_INTENSITY("VALT Raw Intensity %"),
    LATEST_MOVE_PCT("Latest Raw Move %"),
    CHANGE_24H_PCT("24h Change %"),
    QUOTE_VOL_24H("24h Quote Volume"),
    BAR_ELAPSED_RATIO("Bar Elapsed Ratio"),
    EFFORT_PACE("Effort Pace"),
    CLOSED_EFFORT_RATIO("Closed Effort Ratio"),
    MAX_CLOSED_EFFORT_RATIO_20("Max Closed Effort Ratio (20b)"),
    SR_RANGE_POS_50("S/R Range Pos (50b)"),
    SR_RANGE_POS_20("S/R Range Pos (20b)"),
    SR_DIST_TO_LOW_20_PCT("Dist to Low (20b) %"),
    CLOSED_5M_SR_RANGE_POS_50("S/R Range Pos 50b (5m)"),
    CLOSED_5M_SR_DIST_TO_LOW_20_PCT("Dist to Low 20b / Close % (5m)"),
    RANGE_WIDTH_20_PCT("Range Width 20b % (5m)"),
    RET_1_PCT("Closed 1-Bar Return % (5m)"),
    CLOSED_5M_OI_DELTA_PCT("Closed OI Δ% (5m)"),
    CLOSED_5M_OI_20B_PCT("Closed OI 20b Δ% (5m)"),
    PAZ_BLEND_AB("PAZ Blend A+B"),
    OI_DELTA_STREAK_SCANS("OI Δ Streak (Scans)"),
    MARK_INDEX_BASIS("Mark/Index Basis %"),
    FUNDING_RATE("Funding Rate %")
}

@Serializable
enum class EnumField(override val label: String) : TelemetryField {
    CONFIRMED_STAGE("Confirmed Stage"),
    BEAR_SUB_STAGE("Bear Sub-Stage"),
    OI_REGIME("OI Active Regime"),
    OI_20B_REGIME("OI 20b Regime"),
    FLOW_REGIME("Order Flow Regime"),
    CONSENSUS("Flow Consensus"),
    INTENT("Market Intent"),
    TRADEABILITY_TIER("Tradeability Tier")
}

@Serializable
enum class BooleanField(override val label: String) : TelemetryField {
    IS_CLEAN_BULL("Clean Early Bull"),
    IS_CLEAN_BEAR("Clean Early Bear"),
    IS_A_PLUS_LONG("A+ Long Signal"),
    IS_A_PLUS_SHORT("A+ Short Signal"),
    IS_NEAR_EARLY_BULL("Near Early Bull"),
    IS_CHOPPY("Choppy Market"),
    IS_DEAD_MARKET("VALT Dead Market"),
    LONG_TRAP("Long Trap Flag"),
    SHORT_TRAP("Short Trap Regime/Consensus"),
    LEVERAGED_STANDOFF("Leveraged Standoff"),
    SQUEEZE_RISK("Squeeze Risk Flag"),
    IS_LEVERAGED_STANDOFF("Leveraged Standoff (Card8)"),
    HAS_SQUEEZE_RISK("Has Squeeze Risk")
}

object TelemetryExtractor {

    fun readNumericOrNull(row: ScannerRowState, field: NumericField): Double? {
        val raw = when (field) {
            NumericField.LIVE_PRICE -> row.livePrice
            NumericField.STRUCT -> row.card8.structuralDirectionScore.toDouble()
            NumericField.TACT -> row.card8.tacticalDirectionScore.toDouble()
            NumericField.INV -> row.card8.inventoryScore.toDouble()
            NumericField.CROWD -> row.card8.crowdingRiskScore.toDouble()
            NumericField.TRADE -> row.card8.tradeabilityScore.toDouble()
            NumericField.OI_DELTA_PCT -> row.card6.oiDeltaPercent
            NumericField.OI_20B_PCT -> row.card6.oiDelta20Pct
            NumericField.SMPE_RATIO -> row.card3.capitalRatio
            NumericField.DELTA_PCT -> row.card7.deltaPct
            NumericField.CLOSED_DELTA_PCT -> row.closedDeltaPct
            NumericField.EFFORT_RATIO -> row.card7.debugState.effortRatio
            NumericField.VOL_SCALE -> row.valtState.volScaleFactor
            NumericField.RAW_INTENSITY -> row.valtState.rawIntensityYardstick
            NumericField.LATEST_MOVE_PCT -> row.valtState.latestRawMovePct
            NumericField.CHANGE_24H_PCT -> row.priceChange24hPct
            NumericField.QUOTE_VOL_24H -> row.quoteVolume24h
            NumericField.BAR_ELAPSED_RATIO -> row.barElapsedRatio
            NumericField.EFFORT_PACE -> row.effortPace
            NumericField.CLOSED_EFFORT_RATIO -> row.closedEffortRatio
            NumericField.MAX_CLOSED_EFFORT_RATIO_20 -> row.maxClosedEffortRatio20
            NumericField.SR_RANGE_POS_50 -> row.srRangePos50
            NumericField.SR_RANGE_POS_20 -> row.srRangePos20
            NumericField.SR_DIST_TO_LOW_20_PCT -> row.srDistToLow20Pct
            NumericField.CLOSED_5M_SR_RANGE_POS_50 -> row.closed5mSrRangePos50
            NumericField.CLOSED_5M_SR_DIST_TO_LOW_20_PCT -> row.closed5mSrDistToLow20Pct
            NumericField.RANGE_WIDTH_20_PCT -> row.rangeWidth20Pct
            NumericField.RET_1_PCT -> row.ret1Pct
            NumericField.CLOSED_5M_OI_DELTA_PCT -> row.closed5mOiDeltaPct
            NumericField.CLOSED_5M_OI_20B_PCT -> row.closed5mOiDelta20Pct
            NumericField.PAZ_BLEND_AB -> row.pazBlendAb
            NumericField.OI_DELTA_STREAK_SCANS -> row.oiDeltaStreakScans.toDouble()
            NumericField.MARK_INDEX_BASIS -> row.card6.markIndexBasisPct
            NumericField.FUNDING_RATE -> row.card6.fundingRatePct
        }
        return raw?.takeIf { it.isFinite() }
    }

    fun readNumeric(row: ScannerRowState, field: NumericField): Double =
        readNumericOrNull(row, field) ?: Double.NaN

    fun readEnum(row: ScannerRowState, field: EnumField): String = when (field) {
        EnumField.CONFIRMED_STAGE -> row.confirmedStage
        EnumField.BEAR_SUB_STAGE -> row.confirmedBearSubStage.name
        EnumField.OI_REGIME -> row.card6.activeRegime
        EnumField.OI_20B_REGIME -> row.card6.oiRegime20
        EnumField.FLOW_REGIME -> row.card7.activeRegime
        EnumField.CONSENSUS -> row.card8.consensusState
        EnumField.INTENT -> row.card8.intentState
        EnumField.TRADEABILITY_TIER -> row.card8.tradeabilityTier
    }

    fun readBoolean(row: ScannerRowState, field: BooleanField): Boolean = when (field) {
        BooleanField.IS_CLEAN_BULL -> row.cleanBullChecklist.isClean
        BooleanField.IS_CLEAN_BEAR -> row.cleanBearChecklist.isClean
        BooleanField.IS_A_PLUS_LONG -> row.isAPlusLongSignal
        BooleanField.IS_A_PLUS_SHORT -> row.isAPlusShortSignal
        BooleanField.IS_NEAR_EARLY_BULL -> row.isNearEarlyBull
        BooleanField.IS_CHOPPY -> row.isChoppy
        BooleanField.IS_DEAD_MARKET -> row.valtState.isDeadMarket
        BooleanField.LONG_TRAP -> WarningFlag.LONG_TRAP in row.warningFlags
        BooleanField.SHORT_TRAP ->
            row.card8.consensusState == "SHORT TRAP" || row.card7.activeRegime == "SHORT TRAP"
        BooleanField.LEVERAGED_STANDOFF ->
            row.card8.isLeveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in row.warningFlags
        BooleanField.SQUEEZE_RISK -> WarningFlag.SQUEEZE_RISK in row.warningFlags
        BooleanField.IS_LEVERAGED_STANDOFF -> row.card8.isLeveragedStandoff
        BooleanField.HAS_SQUEEZE_RISK -> WarningFlag.SQUEEZE_RISK in row.warningFlags
    }
}
