package com.siam.perpradarscanner.data.ml

import com.siam.perpradarscanner.data.rule.MarketContextSnapshot
import java.security.MessageDigest
import java.util.Locale

object MlHarvestCsvSchema {

    const val SCHEMA_VERSION = 4

    private data class ColumnSpec(
        val meta: MlHarvestSchemaColumn,
        val extract: (utcDate: String, input: MlHarvestRowInput, marketContext: MarketContextSnapshot?) -> String
    )

    private fun col(
        name: String,
        type: String,
        unit: String,
        timing: MlHarvestColumnTiming,
        nullable: Boolean = false,
        notes: String = "",
        extract: (utcDate: String, input: MlHarvestRowInput, marketContext: MarketContextSnapshot?) -> String
    ): ColumnSpec = ColumnSpec(
        meta = MlHarvestSchemaColumn(
            name = name,
            type = type,
            unit = unit,
            timing = timing,
            nullable = nullable,
            notes = notes
        ),
        extract = extract
    )

    private fun num(v: Double?): String =
        if (v == null || !v.isFinite()) "" else v.toString()

    private fun lng(v: Long?): String =
        v?.toString() ?: ""

    private fun intStr(v: Int?): String =
        v?.toString() ?: ""

    private fun boolStr(v: Boolean): String =
        if (v) "true" else "false"

    private fun str(v: String?): String =
        if (v == null) "" else escapeCsv(v)

    fun escapeCsv(raw: String): String {
        val needsQuotes = raw.indexOfAny(charArrayOf(',', '"', '\r', '\n')) >= 0
        if (!needsQuotes) return raw
        val sb = StringBuilder(raw.length + 4)
        sb.append('"')
        for (ch in raw) {
            if (ch == '"') {
                sb.append("\"\"")
            } else {
                sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private val specs: List<ColumnSpec> = listOf(
        // 1) Timing & Hygiene (17 columns)
        col("schemaVersion", "INT", "version", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, _, _ ->
            SCHEMA_VERSION.toString()
        },
        col("utcDate", "STRING", "yyyy-MM-dd", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, notes = "UTC date of spool partition") { utcDate, _, _ ->
            str(utcDate)
        },
        col("symbol", "STRING", "ticker", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ ->
            str(input.row.symbol)
        },
        col("timeframe", "STRING", "tf", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ ->
            str(input.row.timeframe)
        },
        col("futuresDataPeriodUsed", "STRING", "tf", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, notes = "Binance /futures/data period (1m maps to 5m)") { _, input, _ ->
            str(input.futuresDataPeriodUsed)
        },
        col("sourceUniverseReason", "STRING", "tag", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, notes = "PINNED, PRESET:<name>, or BTC_CONTEXT") { _, input, _ ->
            str(input.sourceUniverseReason)
        },
        col("barOpenTimeMs", "LONG", "epoch_ms", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ ->
            lng(input.closedCandle.openTime)
        },
        col("barCloseTimeMs", "LONG", "epoch_ms", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ ->
            lng(input.closedCandle.closeTime)
        },
        col("capturedAtMs", "LONG", "epoch_ms", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ ->
            lng(input.capturedAtMs)
        },
        col("captureLagMs", "LONG", "ms", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, notes = "max(0, capturedAtMs - barCloseTimeMs)") { _, input, _ ->
            lng((input.capturedAtMs - input.closedCandle.closeTime).coerceAtLeast(0L))
        },
        col("latestClosedIsLastCandle", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ ->
            boolStr(input.latestClosedIsLastCandle)
        },
        col(
            "engineEvalIncludesOpenCandle",
            "BOOLEAN",
            "bool",
            MlHarvestColumnTiming.CAPTURE_SNAPSHOT,
            notes = "True when klines.last() is still open; OrderFlowWyckoffEngine & ValtEngine.latestRawMovePct read klines.last()"
        ) { _, input, _ ->
            boolStr(!input.latestClosedIsLastCandle)
        },
        col("klineCount", "INT", "bars", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ ->
            intStr(input.row.recentKlines.size)
        },
        col("isWarmupComplete", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, notes = "klineCount >= 20") { _, input, _ ->
            boolStr(input.row.recentKlines.size >= 20)
        },
        col("hasWsTick", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ ->
            boolStr(input.hasWsTick)
        },
        col("wsTickAgeMs", "LONG", "ms", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ ->
            lng(input.wsTickAgeMs)
        },
        col("hasFundingRate", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ ->
            boolStr(input.hasFundingRate)
        },

        // 2) Closed Kline OHLCV (12 columns)
        col("open", "DOUBLE", "quote", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.open) },
        col("high", "DOUBLE", "quote", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.high) },
        col("low", "DOUBLE", "quote", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.low) },
        col("close", "DOUBLE", "quote", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.close) },
        col("volume", "DOUBLE", "base", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.volume) },
        col("quoteVolume", "DOUBLE", "quote", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.quoteVolume) },
        col("trades", "LONG", "count", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> lng(input.closedCandle.trades) },
        col("takerBuyBaseVolume", "DOUBLE", "base", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.takerBuyBaseVolume) },
        col("takerBuyQuoteVolume", "DOUBLE", "quote", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.takerBuyQuoteVolume) },
        col("takerSellBaseVolume", "DOUBLE", "base", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.takerSellBaseVolume) },
        col("volumeDelta", "DOUBLE", "base", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.volumeDelta) },
        col("candlePriceChangePct", "DOUBLE", "pct", MlHarvestColumnTiming.CLOSED_BAR) { _, input, _ -> num(input.closedCandle.priceChangePct) },

        // 3) Market / Ticker / WS (9 columns)
        col("livePrice", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.livePrice) },
        col("activeCandleOpen", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.activeCandleOpen) },
        col("markPrice", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ -> num(input.markPrice) },
        col("indexPrice", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ -> num(input.indexPrice) },
        col("lastFundingRate", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ -> num(input.lastFundingRate) },
        col("nextFundingTimeMs", "LONG", "epoch_ms", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ -> lng(input.nextFundingTimeMs) },
        col("change24hPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.priceChange24hPct) },
        col("quoteVol24h", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.quoteVolume24h) },
        col("isPinned", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.isPinned) },

        // 4) Card 3 SMPE (14 columns)
        col("smpeLongAccountPct", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.longAccountPct) },
        col("smpeShortAccountPct", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.shortAccountPct) },
        col("smpeTotalNotionalOi", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.totalNotionalOI) },
        col("smpeLongCapital", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.longCapital) },
        col("smpeShortCapital", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.shortCapital) },
        col("smpeCapitalRatio", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.capitalRatio) },
        col("smpeNetInventory", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.netInventory) },
        col("smpeLongCapitalDeltaPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.longCapitalDeltaPct) },
        col("smpeShortCapitalDeltaPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.shortCapitalDeltaPct) },
        col("smpeInventoryMomentum", "DOUBLE", "pct_pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.inventoryMomentum) },
        col("smpePositioningSpread", "DOUBLE", "pct_pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.positioningSpread) },
        col("smpePriceDeltaPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card3.smpePriceDeltaPct) },
        col("smpeDominanceLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card3.dominanceLabel) },
        col("smpeRegimeLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card3.regimeLabel) },

        // 5) Card 6 OI Flow + ExitClassificationState (28 columns)
        col("oiActiveRegime", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card6.activeRegime) },
        col("oiStrengthLevel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card6.strengthLevel) },
        col("oiPriceDelta", "DOUBLE", "quote", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.priceDelta) },
        col("oiPriceDeltaPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.priceDeltaPct) },
        col("oiDelta", "DOUBLE", "contracts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.oiDelta) },
        col("oiDeltaPercent", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.oiDeltaPercent) },
        col("oiCvdDelta", "DOUBLE", "base", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.cvdDelta) },
        col("oiCvdConfirmation", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card6.cvdConfirmation) },
        col("passesFilter", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, notes = "Card6OiFlowRegimeState.passesFilter") { _, input, _ -> boolStr(input.row.card6.passesFilter) },
        col("oiAnchorAgeMs", "LONG", "ms", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> lng(input.row.card6.anchorAgeMs) },
        col("oiDelta20Pct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.oiDelta20Pct) },
        col("oiPriceDelta20Pct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.priceDelta20Pct) },
        col("oiRegime20", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card6.oiRegime20) },
        col("oiPercentile50", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.oiPercentile50) },
        col("oiFundingRatePct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.fundingRatePct) },
        col("oiMarkIndexBasisPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card6.markIndexBasisPct) },
        col("oiLeverageScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.leverageScore) },
        col("oiLeverageEnvironment", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card6.leverageEnvironment) },
        col("exitIsApplicable", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.card6.exitClassification.isApplicable) },
        col("exitClassification", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card6.exitClassification.classification) },
        col("exitConfidencePct", "INT", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.confidencePct) },
        col("exitViolenceScore", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.violenceScore) },
        col("exitPriceSeverity", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.priceSeverity) },
        col("exitOiSeverity", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.oiSeverity) },
        col("exitEffortSeverity", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.effortSeverity) },
        col("exitDeltaSeverity", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.deltaSeverity) },
        col("exitLeverageBonus", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.leverageBonus) },
        col("exitSmpeMitigation", "INT", "score", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card6.exitClassification.smpeMitigation) },

        // 6) Card 7 Order Flow Wyckoff + WyckoffDebugState (21 columns)
        col("ofActiveRegime", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card7.activeRegime) },
        col("ofNetDelta", "DOUBLE", "base", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.netDelta) },
        col("ofDeltaPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.deltaPct) },
        col("ofPriceDeltaPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.priceDeltaPct) },
        col("ofEffortVsResult", "STRING", "text", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card7.effortVsResult) },
        col("ofMomentumLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card7.momentumLabel) },
        col("ofDirectionalEfficiencyBias", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card7.directionalEfficiencyBias) },
        col("ofPersistenceLabel", "STRING", "text", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card7.persistenceLabel) },
        col("ofConvictionBullPct", "INT", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card7.convictionBullPct) },
        col("ofBuyVol", "DOUBLE", "base", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.buyVol) },
        col("ofSellVol", "DOUBLE", "base", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.sellVol) },
        col("ofTotalVol", "DOUBLE", "base", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.totalVol) },
        col("ofAvg20Vol", "DOUBLE", "base", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.avg20Vol) },
        col("ofEffortRatio", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.effortRatio) },
        col("ofFlowEfficiency", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.flowEfficiency) },
        col("ofFlowEffLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card7.debugState.flowEffLabel) },
        col("ofDirectionalEfficiency", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.directionalEfficiency) },
        col("ofEffSlope", "DOUBLE", "delta", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.effSlope) },
        col("ofVolSlope", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card7.debugState.volSlope) },
        col("ofPersistenceCount", "INT", "bars", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card7.debugState.persistenceCount) },
        col(
            "card7SideStreakBars",
            "INT",
            "bars",
            MlHarvestColumnTiming.CAPTURE_SNAPSHOT,
            notes = "Card 7 Wyckoff bull/bear side streak bars (WyckoffDebugState.currentRegimeAgeBars), NOT confirmed campaign stage age"
        ) { _, input, _ -> intStr(input.row.card7.debugState.currentRegimeAgeBars) },

        // 7) Card 8 FlowConsensusState + Unique Card8Breakdown fields (50 columns)
        col("invVsFlowLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.invVsFlowLabel) },
        col("invVsFlowBias", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.invVsFlowBias) },
        col("isLeveragedStandoff", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.card8.isLeveragedStandoff) },
        col("rawStructuralScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.rawStructuralScore) },
        col("structuralDirectionScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.structuralDirectionScore) },
        col("structuralDirectionLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.structuralDirectionLabel) },
        col("flowScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.flowScore) },
        col("flowLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.flowLabel) },
        col("rawTacticalScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.rawTacticalScore) },
        col("tacticalDirectionScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.tacticalDirectionScore) },
        col("tacticalDirectionLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.tacticalDirectionLabel) },
        col("inventoryScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.inventoryScore) },
        col("inventoryLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.inventoryLabel) },
        col("crowdingSide", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.crowdingSide) },
        col("crowdingRiskScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.crowdingRiskScore) },
        col("crowdingRiskLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.crowdingRiskLabel) },
        col("tradeabilityScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.tradeabilityScore) },
        col("tradeabilityTier", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.tradeabilityTier) },
        col("campaignStage", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.campaignStage) },
        col("intentState", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.intentState) },
        col("consensusState", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.consensusState) },
        col("totalConfidence", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.totalConfidence) },
        col("confidenceLabel", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.confidenceLabel) },
        col("tradeConviction", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.card8.tradeConviction) },
        col("brkSmpeRegimePts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.smpeRegimePts) },
        col("brkSmpeDomPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.smpeDomPts) },
        col("brkCvdTrendPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.cvdTrendPts) },
        col("brkWhalePosPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.whalePosPts) },
        col("brkCounterFlowBars", "INT", "bars", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.counterFlowBars) },
        col("brkDecayPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.decayPts) },
        col("brkFlowRegimePts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.flowRegimePts) },
        col("brkFlowEffPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.flowEffPts) },
        col("brkDirEffBiasPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.dirEffBiasPts) },
        col("brkPersistencePts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.persistencePts) },
        col("brkMomentumPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.momentumPts) },
        col("brkRawFlowScore", "INT", "score_0_100", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.rawFlowScore) },
        col("brkFlowDevPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.flowDevPts) },
        col("brkOiRegimePts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.oiRegimePts) },
        col("brkCapDeltaPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.capDeltaPts) },
        col("brkOi20RegimePts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.oi20RegimePts) },
        col("brkWhaleAlignPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.whaleAlignPts) },
        col("brkFundingMagPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.fundingMagPts) },
        col("brkBasisAlignPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.basisAlignPts) },
        col("brkSkewAlignPts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.skewAlignPts) },
        col("brkOiDivergencePts", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.oiDivergencePts) },
        col("brkGlobalLsRatio", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card8.breakdown.globalLsRatio) },
        col("brkDirectionalEdge", "DOUBLE", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card8.breakdown.directionalEdge) },
        col("brkIsAlignedWithCrowding", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.card8.breakdown.isAlignedWithCrowding) },
        col("brkCrowdingDeduction", "DOUBLE", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.card8.breakdown.crowdingDeduction) },
        col("brkStructuralFloor", "INT", "pts", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.card8.breakdown.structuralFloor) },

        // 8) VALT Volatility State (10 columns)
        col("valtMoveMode", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.valtState.moveMode.name) },
        col("valtPeriod", "INT", "bars", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.valtState.valtPeriod) },
        col("valtTargetVolPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.valtState.targetVolPct) },
        col("valtHighIntensityPct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.valtState.highIntensityPct) },
        col("valtRawIntensityYardstick", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.valtState.rawIntensityYardstick) },
        col(
            "valtVolScaleFactor",
            "DOUBLE",
            "ratio",
            MlHarvestColumnTiming.CAPTURE_SNAPSHOT,
            notes = "Clamped to [0.0, 1.0] via (rawIntensityYardstick / targetVolPct).coerceIn(0.0, 1.0); clamps flat at 1.0 above dead-market threshold (valtIsDeadMarket = volScaleFactor < 1.0)"
        ) { _, input, _ -> num(input.row.valtState.volScaleFactor) },
        col("valtLatestRawMovePct", "DOUBLE", "pct", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.valtState.latestRawMovePct) },
        col("valtIntensityRatio", "DOUBLE", "ratio", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> num(input.row.valtState.intensityRatio) },
        col("valtIsDeadMarket", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.valtState.isDeadMarket) },
        col("valtIsHighIntensity", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.valtState.isHighIntensity) },

        // 9) ScannerRowState Stage / Hysteresis / Flags (10 columns)
        col("confirmedStage", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.confirmedStage) },
        col("confirmedBearSubStage", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> str(input.row.confirmedBearSubStage.name) },
        col("pendingStage", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ -> str(input.row.pendingStage) },
        col("pendingBearSubStage", "STRING", "enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT, nullable = true) { _, input, _ -> str(input.row.pendingBearSubStage?.name) },
        col("pendingCount", "INT", "scans", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> intStr(input.row.pendingCount) },
        col("warningFlags", "STRING", "pipe_enum", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ ->
            str(input.row.warningFlags.joinToString("|") { it.name })
        },
        col("isChoppy", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.isChoppy) },
        col("isAPlusLongSignal", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.isAPlusLongSignal) },
        col("isAPlusShortSignal", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.isAPlusShortSignal) },
        col("isNearEarlyBull", "BOOLEAN", "bool", MlHarvestColumnTiming.CAPTURE_SNAPSHOT) { _, input, _ -> boolStr(input.row.isNearEarlyBull) },

        // 10) Passive MarketContextSnapshot Inline (10 columns)
        col("mktBtcLivePrice", "DOUBLE", "quote", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> num(ctx?.btcLivePrice) },
        col("mktBtcConfirmedStage", "STRING", "enum", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> str(ctx?.btcConfirmedStage) },
        col("mktBtcFlowRegime", "STRING", "enum", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> str(ctx?.btcFlowRegime) },
        col("mktBtcOiRegime", "STRING", "enum", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> str(ctx?.btcOiRegime) },
        col("mktBtcChange24hPct", "DOUBLE", "pct", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> num(ctx?.btcChange24hPct) },
        col("mktBtcFundingRatePct", "DOUBLE", "pct", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> num(ctx?.btcFundingRatePct) },
        col("universeSize", "INT", "symbols", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> intStr(ctx?.universeSize) },
        col("choppyCount", "INT", "symbols", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> intStr(ctx?.choppyCount) },
        col("squeezeRiskCount", "INT", "symbols", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> intStr(ctx?.squeezeRiskCount) },
        col("medianTradeability", "INT", "score_0_100", MlHarvestColumnTiming.PASSIVE_CONTEXT, nullable = true) { _, _, ctx -> intStr(ctx?.medianTradeability) },

        // 11) Derived Effort Pace & OI Streak (4 columns, appended in schema v2)
        col(
            "barElapsedRatio",
            "DOUBLE",
            "ratio_0_1",
            MlHarvestColumnTiming.CAPTURE_SNAPSHOT,
            nullable = true,
            notes = "Fraction [0, 1] of active bar duration elapsed at capture"
        ) { _, input, _ -> num(input.row.barElapsedRatio) },
        col(
            "effortPace",
            "DOUBLE",
            "x_baseline_per_full_bar",
            MlHarvestColumnTiming.CAPTURE_SNAPSHOT,
            nullable = true,
            notes = "null when barElapsedRatio < 0.15"
        ) { _, input, _ -> num(input.row.effortPace) },
        col(
            "closedEffortRatio",
            "DOUBLE",
            "x_baseline",
            MlHarvestColumnTiming.CLOSED_BAR,
            nullable = true,
            notes = "strictly closed bars using OrderFlowWyckoffEngine formula"
        ) { _, input, _ -> num(input.row.closedEffortRatio) },
        col(
            "oiDeltaStreakScans",
            "INT",
            "scans_signed",
            MlHarvestColumnTiming.CAPTURE_SNAPSHOT,
            nullable = false,
            notes = ">0 consecutive positive oiDeltaPercent scans; <0 consecutive negative; 0/null/NaN resets; in-memory per runtime"
        ) { _, input, _ -> intStr(input.row.oiDeltaStreakScans) },

        // 12) Peak Closed Effort Ratio over last 20 closed bars (1 column, appended in schema v3)
        col(
            "maxClosedEffortRatio20",
            "DOUBLE",
            "x_baseline",
            MlHarvestColumnTiming.CLOSED_BAR,
            nullable = true,
            notes = "max effort ratio over the last 20 strictly closed bars (each vs its preceding 20 closed bars); null if insufficient closed bars or zero/non-finite denominators"
        ) { _, input, _ -> num(input.row.maxClosedEffortRatio20) },

        // 13) Bounded net delta % on latest strictly closed bar (1 column, appended in schema v4; no collinear buy/sell share columns)
        col(
            "closedDeltaPct",
            "DOUBLE",
            "pct",
            MlHarvestColumnTiming.CLOSED_BAR,
            nullable = true,
            notes = "Bounded net delta pct [-100, +100] on the latest strictly closed bar (closeTime <= capturedAtMs - 2_000L); 0.0 if zero volume, null if no closed bar"
        ) { _, input, _ -> num(input.row.closedDeltaPct) }
    )

    val columns: List<MlHarvestSchemaColumn> = specs.map { it.meta }

    val columnNames: List<String> = columns.map { it.name }

    val headerLine: String = columnNames.joinToString(",") { escapeCsv(it) }

    val headerFingerprint: String = computeFingerprint(columns)

    val schemaDoc: MlHarvestSchemaDoc = MlHarvestSchemaDoc(
        schemaVersion = SCHEMA_VERSION,
        headerFingerprint = headerFingerprint,
        columnCount = columns.size,
        columns = columns
    )

    fun formatRow(
        utcDate: String,
        input: MlHarvestRowInput,
        marketContext: MarketContextSnapshot?
    ): String = specs.joinToString(",") { it.extract(utcDate, input, marketContext) }

    private fun computeFingerprint(cols: List<MlHarvestSchemaColumn>): String {
        val payload = cols.joinToString("|") { "${it.name}:${it.type}" }
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(Locale.US, it) }
    }
}
