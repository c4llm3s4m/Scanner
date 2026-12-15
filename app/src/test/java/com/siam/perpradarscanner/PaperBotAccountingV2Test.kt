package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.ScannerEvaluator
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.network.ExchangeInfoCache
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanField
import com.siam.perpradarscanner.data.rule.BooleanOp
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumField
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.PaperBotAccountingLedger
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.PaperBotDcaEvent
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.PaperBotLedgerEventType
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.TelemetryRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PaperBotAccountingV2Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class SimulatedSettlementCrash : RuntimeException("Simulated settlement crash")

    private fun sampleRow(
        symbol: String = "ETHUSDT",
        timeframe: String = "5m",
        livePrice: Double = 100.0,
        stage: String = "DISTRIBUTION",
        oiRegime: String = "LONG EXIT",
        flowRegime: String = "EXPANSIVE SELLING",
        tradeability: Int = 65,
        crowd: Int = 55,
        updatedAtMs: Long = 1_700_000_000_000L
    ): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = timeframe,
        livePrice = livePrice,
        activeCandleOpen = livePrice * 0.99,
        priceChange24hPct = 18.5,
        quoteVolume24h = 400_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(capitalRatio = 1.25),
        card6 = Card6OiFlowRegimeState(
            activeRegime = oiRegime,
            oiDeltaPercent = -0.8,
            oiDelta20Pct = -1.4,
            oiRegime20 = oiRegime
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = flowRegime,
            deltaPct = -7.5,
            debugState = WyckoffDebugState(effortRatio = 1.32)
        ),
        card8 = Card8FlowConsensusState(
            isLeveragedStandoff = false,
            structuralDirectionScore = 40,
            tacticalDirectionScore = 36,
            inventoryScore = 42,
            crowdingRiskScore = crowd,
            tradeabilityScore = tradeability,
            tradeabilityTier = "GOOD",
            campaignStage = stage
        ),
        valtState = ValtVolatilityState(
            volScaleFactor = 1.1,
            rawIntensityYardstick = 1.5,
            latestRawMovePct = 0.9,
            isDeadMarket = false
        ),
        confirmedStage = stage,
        confirmedBearSubStage = BearSubStage.NONE,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = emptyList(),
        isChoppy = false,
        cleanBullChecklist = CleanGateChecklist(isClean = false),
        cleanBearChecklist = CleanGateChecklist(isClean = false),
        isAPlusLongSignal = false,
        isAPlusShortSignal = false,
        isNearEarlyBull = false,
        updatedAtMs = updatedAtMs
    )

    private fun simpleRule(
        id: String = "rule_v2",
        side: String = "LONG",
        leverage: Int = 4,
        slPct: Double = 2.0,
        tpPct: Double = 5.0,
        riskPct: Double = 1.0,
        maxDca: Int = 1,
        minDcaStepPct: Double = 1.0,
        dcaRiskPct: Double = 0.5,
        exitConditions: ConditionGroup? = null
    ): TelemetryRule = TelemetryRule(
        id = id,
        name = "V2 Test Rule $id",
        enabled = true,
        conditions = ConditionGroup(
            all = listOf(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
        ),
        actions = listOf(
            PaperBotAction(
                side = side,
                maxLeverage = leverage,
                stopLossPct = slPct,
                takeProfitPct = tpPct,
                positionRiskPct = riskPct,
                maxDcaEntries = maxDca,
                minDcaStepPct = minDcaStepPct,
                dcaRiskPct = dcaRiskPct,
                exitConditions = exitConditions
            )
        )
    )

    // 1. Fresh $1,000 account baseline
    @Test
    fun t01_fresh1000Baseline_createsEpochAndAccountOpenedLedgerEvent() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)

        assertEquals(1000.0, engine.virtualEquityUsd.value, 1e-9)
        assertTrue(engine.openPositions.value.isEmpty())
        assertTrue(engine.closedPositions.value.isEmpty())
        assertNull(engine.preUpgradeBackupMetadata)

        val epoch = engine.accountEpoch.value
        assertEquals(1000.0, epoch.openingBalanceUsd, 1e-9)
        assertEquals(PaperBotEngine.ACCOUNTING_METHODOLOGY_NET_V2, epoch.accountingMethodologyVersion)
        assertEquals(PaperBotEngine.PAPERBOT_CONFIG_VERSION, epoch.configVersion)
        assertEquals("FRESH_BASELINE", epoch.reason)

        val events = engine.readLedgerEvents()
        assertEquals(1, events.size)
        assertEquals(PaperBotLedgerEventType.ACCOUNT_OPENED, events.single().eventType)
        assertEquals(1000.0, events.single().amountUsd, 1e-9)
        assertEquals(1000.0, events.single().equityDeltaUsd, 1e-9)

        val report = engine.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-9)
        assertEquals(1000.0, report.freeEquityUsd, 1e-9)
    }

    // 2. Existing account data preservation
    @Test
    fun t02_existingAccountPreservation_createsVerifiedBackupWithoutRewritingHistoricalTrades() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val legacyPayload = """
            {
              "virtualEquityUsd": 1011.2940,
              "openPositions": [],
              "closedPositions": [
                {
                  "id": "legacy_trade_1",
                  "ruleId": "preset_distribution_fade_sniper",
                  "ruleName": "Distribution Fade Sniper",
                  "symbol": "ETHUSDT",
                  "timeframe": "5m",
                  "side": "SHORT",
                  "leverage": 3,
                  "isolatedMarginOnly": true,
                  "marginUsd": 125.0,
                  "notionalUsd": 375.0,
                  "entryPrice": 2000.0,
                  "currentPrice": 1939.77,
                  "stopLossPct": 2.0,
                  "takeProfitPct": 3.0,
                  "stopLossPrice": 2040.0,
                  "takeProfitPrice": 1940.0,
                  "unrealizedPnlPct": 9.0352,
                  "unrealizedPnlUsd": 11.2940,
                  "openedAtMs": 1700000000000,
                  "closedAtMs": 1700000060000,
                  "exitPrice": 1939.77,
                  "exitReason": "TAKE_PROFIT",
                  "realizedPnlPct": 9.0352,
                  "realizedPnlUsd": 11.2940,
                  "isOpen": false,
                  "feesPaidUsd": 0.3750,
                  "fundingPaidUsd": -0.0500,
                  "netRealizedPnlUsd": 10.9690,
                  "netRealizedPnlPct": 8.7752
                }
              ]
            }
        """.trimIndent()
        val originalBytes = legacyPayload.toByteArray(Charsets.UTF_8)
        file.writeBytes(originalBytes)

        val engine = PaperBotEngine(file)
        assertNotNull(engine.preUpgradeBackupMetadata)
        val meta = engine.preUpgradeBackupMetadata!!
        val expectedSha = PaperBotAccountingLedger.sha256Hex(originalBytes)
        assertEquals(expectedSha, meta.sourceSha256)
        assertEquals(originalBytes.size.toLong(), meta.sourceByteLength)

        val backupFile = File(tempFolder.root, meta.backupFilename)
        assertTrue(backupFile.exists())
        assertTrue(originalBytes.contentEquals(backupFile.readBytes()))

        // Historical trade and virtualEquityUsd must NOT be rewritten
        assertTrue(originalBytes.contentEquals(file.readBytes()))
        assertEquals(1011.2940, engine.virtualEquityUsd.value, 1e-9)
        assertEquals(11.2940, engine.closedPositions.value.single().realizedPnlUsd ?: 0.0, 1e-9)
        assertEquals("UPGRADE_PRESERVE_EXISTING", engine.accountEpoch.value.reason)

        // Second restart must remain idempotent (no duplicate ACCOUNT_OPENED or backup overwrite)
        val reloaded = PaperBotEngine(file)
        assertEquals(1, reloaded.readLedgerEvents().size)
        assertTrue(reloaded.verifyAccountingIntegrity().ledgerChainValid)
    }

    // 3. Entry margin reservation
    @Test
    fun t03_entryMarginReservation_debitsFreeEquityAndRecordsLedgerEvent() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, riskPct = 1.0, maxDca = 1)
        val pos = engine.openPosition(rule, rule.actions.first() as PaperBotAction, sampleRow(livePrice = 100.0))!!

        // $1000 * 1% / 2% = $500 raw -> 25% cap = $250 margin; $1000 notional -> $0.50 entry fee
        assertEquals(250.0, pos.marginUsd, 1e-9)
        assertEquals(1000.0, pos.notionalUsd, 1e-9)
        assertEquals(750.0, engine.virtualEquityUsd.value, 1e-9)
        assertEquals(0.50, pos.feesPaidUsd, 1e-9)

        val events = engine.readLedgerEvents()
        assertEquals(3, events.size)
        assertEquals(PaperBotLedgerEventType.ACCOUNT_OPENED, events[0].eventType)
        assertEquals(PaperBotLedgerEventType.MARGIN_RESERVED, events[1].eventType)
        assertEquals(-250.0, events[1].equityDeltaUsd, 1e-9)
        assertEquals(PaperBotLedgerEventType.FEE_CHARGED, events[2].eventType)
        assertEquals(0.50, events[2].amountUsd, 1e-9)
        assertEquals(0.0, events[2].equityDeltaUsd, 1e-9)

        val report = engine.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-9)
        assertEquals(250.0, report.lockedOpenMarginUsd, 1e-9)
    }

    // 4. DCA margin accounting
    @Test
    fun t04_dcaMarginAccounting_recordsTrancheEventsFeesAndReconcilesEquity() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 2, slPct = 5.0, tpPct = 6.0, maxDca = 2, minDcaStepPct = 1.0, dcaRiskPct = 0.5)
        val action = rule.actions.first() as PaperBotAction

        val t1 = engine.openPosition(rule, action, sampleRow(symbol = "SOLUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L))!!
        assertEquals(100.0, t1.marginUsd, 1e-9)
        assertEquals(0.10, t1.feesPaidUsd, 1e-9) // $200 * 0.05%

        // Tick to 98.0 so unrealized PnL updates (-4% ROE = -$4), free=900, openEq=96 -> total=996 -> addMargin=99.6
        assertEquals(0, engine.onLivePriceTick("SOLUSDT", 98.0, nowMs = 1_025_000L))
        val t2 = engine.openPosition(rule, action, sampleRow(symbol = "SOLUSDT", livePrice = 98.0, updatedAtMs = 1_030_000L))!!
        val addMargin = 99.6
        val addNotional = addMargin * 2.0
        val addFee = addNotional * 0.0005 // 0.0996
        assertEquals(2, t2.entryCount)
        assertEquals(100.0 + addMargin, t2.marginUsd, 1e-6)
        assertEquals(0.10 + addFee, t2.feesPaidUsd, 1e-6)
        assertEquals(1, t2.dcaEvents.size)
        assertEquals(2, t2.dcaEvents.single().trancheNumber)
        assertEquals(addMargin, t2.dcaEvents.single().addedMarginUsd, 1e-6)

        // Close via manual close at 98.0
        val closed = engine.closePositionManually(t2.id, nowMs = 1_060_000L)!!
        val exitFee = closed.notionalUsd * 0.0005
        val expectedFees = 0.10 + addFee + exitFee
        assertEquals(expectedFees, closed.feesPaidUsd, 1e-6)
        val expectedNet = closed.realizedPnlUsd!! - expectedFees
        assertEquals(expectedNet, closed.netRealizedPnlUsd!!, 1e-6)
        assertEquals(1000.0 + expectedNet, engine.virtualEquityUsd.value, 1e-6)

        val report = engine.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-6)
        assertTrue(engine.readLedgerEvents().any { it.eventType == PaperBotLedgerEventType.DCA_MARGIN_ADDED })
    }

    // 5, 6, 7, 10. Gross vs net settlement, entry fee once, exit fee once, take-profit settlement
    @Test
    fun t05_t06_t07_t10_grossVsNetAndEntryExitFeesCountedExactlyOnceOnTakeProfit() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, riskPct = 1.0, maxDca = 1)
        val action = rule.actions.first() as PaperBotAction

        engine.openPosition(rule, action, sampleRow(symbol = "ADAUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L))!!
        // Margin $250, notional $1000, entry fee $0.50. Hit TP at 105.0 -> +5% * 4 = +20% gross ROE (+$50 gross)
        assertEquals(1, engine.onLivePriceTick("ADAUSDT", 105.0, nowMs = 1_050_000L))
        val closed = engine.closedPositions.value.single()

        assertEquals(50.0, closed.realizedPnlUsd!!, 1e-9)
        assertEquals(20.0, closed.realizedPnlPct!!, 1e-9)
        assertEquals(1.0, closed.feesPaidUsd, 1e-9) // $0.50 entry + $0.50 exit
        assertEquals(49.0, closed.netRealizedPnlUsd!!, 1e-9)
        assertEquals(19.6, closed.netRealizedPnlPct!!, 1e-9)
        // Equity credited by margin + netPnl = $1,049.00 (fees affected equity ONCE, not 0 times and not 2 times)
        assertEquals(1049.0, engine.virtualEquityUsd.value, 1e-9)

        val report = engine.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-9)
        assertEquals(report.openingBalanceUsd + report.closedNetPnlUsd, report.freeEquityUsd + report.lockedOpenMarginUsd, 1e-9)
    }

    // 8. Funding paid and received
    @Test
    fun t08_fundingPaidAndReceived_settlesNetCashEquityInBothDirections() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val shortRule = simpleRule(id = "f_short", side = "SHORT", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)
        val longRule = simpleRule(id = "f_long", side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)

        // Trade 1: SHORT $250 margin / $1000 notional receives +0.10% funding rebate = -$1.00 cost (+$1.00 credit)
        val pShort = engine.openPosition(shortRule, shortRule.actions.first() as PaperBotAction, sampleRow("BTCUSDT", livePrice = 100.0, updatedAtMs = 1_000_000L))!!
        engine.onLivePriceTick("BTCUSDT", 100.0, nowMs = 1_500_000L, lastFundingRate = 0.001, nextFundingTimeMs = 1_500_000L)
        val closedShort = engine.closePositionManually(pShort.id, nowMs = 1_510_000L)!!
        // Gross = $0, Fees = $1.00, Funding = -$1.00 -> Net = $0.00 -> Equity = $1,000.00
        assertEquals(-1.0, closedShort.fundingPaidUsd, 1e-9)
        assertEquals(0.0, closedShort.netRealizedPnlUsd!!, 1e-9)
        assertEquals(1000.0, engine.virtualEquityUsd.value, 1e-9)

        // Trade 2: LONG $250 margin / $1000 notional pays +0.10% funding = +$1.00 cost
        val pLong = engine.openPosition(longRule, longRule.actions.first() as PaperBotAction, sampleRow("ETHUSDT", livePrice = 100.0, updatedAtMs = 2_000_000L))!!
        engine.onLivePriceTick("ETHUSDT", 100.0, nowMs = 2_500_000L, lastFundingRate = 0.001, nextFundingTimeMs = 2_500_000L)
        val closedLong = engine.closePositionManually(pLong.id, nowMs = 2_510_000L)!!
        // Gross = $0, Fees = $1.00, Funding = +$1.00 -> Net = -$2.00 -> Equity = $998.00
        assertEquals(1.0, closedLong.fundingPaidUsd, 1e-9)
        assertEquals(-2.0, closedLong.netRealizedPnlUsd!!, 1e-9)
        assertEquals(998.0, engine.virtualEquityUsd.value, 1e-9)

        val fundingEvents = engine.readLedgerEvents().filter { it.eventType == PaperBotLedgerEventType.FUNDING_SETTLED }
        assertEquals(2, fundingEvents.size)
        assertEquals(0.0, engine.verifyAccountingIntegrity().equityDriftUsd, 1e-9)
    }

    // 9. Stop-loss settlement
    @Test
    fun t09_stopLossSettlement_creditsMarginPlusNetLoss() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)
        engine.openPosition(rule, rule.actions.first() as PaperBotAction, sampleRow(symbol = "XRPUSDT", livePrice = 100.0))!!

        // SL hit at 98.0 (-2% * 4x = -8% gross ROE = -$20.00, fees = $1.00 -> net = -$21.00)
        assertEquals(1, engine.onLivePriceTick("XRPUSDT", 98.0, nowMs = 2_000_000L))
        val closed = engine.closedPositions.value.single()
        assertEquals(PaperBotEngine.REASON_STOP_LOSS, closed.exitReason)
        assertEquals(-20.0, closed.realizedPnlUsd!!, 1e-9)
        assertEquals(-21.0, closed.netRealizedPnlUsd!!, 1e-9)
        assertEquals(979.0, engine.virtualEquityUsd.value, 1e-9)
        assertEquals(0.0, engine.verifyAccountingIntegrity().equityDriftUsd, 1e-9)
    }

    // 11. Signal invalidation & rule exit
    @Test
    fun t11_signalInvalidation_andRuleExit_useCentralizedNetSettlement() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val invRule = simpleRule(id = "inv_rule", side = "LONG", leverage = 4, slPct = 5.0, tpPct = 10.0, maxDca = 1)
        val entryRow = sampleRow(symbol = "BTCUSDT", livePrice = 100.0, stage = "EARLY BULL", flowRegime = "EXPANSIVE BUYING", updatedAtMs = 1_000_000L)
        engine.openPosition(invRule, invRule.actions.first() as PaperBotAction, entryRow)!!

        val scan1 = sampleRow(symbol = "BTCUSDT", livePrice = 101.0, stage = "DISTRIBUTION", flowRegime = "EXPANSIVE SELLING", updatedAtMs = 1_030_000L)
        val scan2 = scan1.copy(livePrice = 101.0, updatedAtMs = 1_060_000L)
        assertEquals(0, engine.evaluateScanCycleForRow(scan1, rules = listOf(invRule)))
        assertEquals(1, engine.evaluateScanCycleForRow(scan2, rules = listOf(invRule)))

        // Margin = $1000*1%/5% = $200, notional = $800 -> +1% * 4x = +4% gross (+$8.00), -$0.80 fees = +$7.20 net -> equity = $1,007.20
        val closedInv = engine.closedPositions.value.first()
        assertEquals(PaperBotEngine.REASON_SIGNAL_INVALIDATED, closedInv.exitReason)
        assertEquals(7.2, closedInv.netRealizedPnlUsd!!, 1e-9)
        assertEquals(1007.2, engine.virtualEquityUsd.value, 1e-9)

        // Rule exit test on same net formula
        val exitRule = simpleRule(
            id = "rexit_rule",
            side = "SHORT",
            leverage = 2,
            slPct = 5.0,
            tpPct = 10.0,
            maxDca = 1,
            exitConditions = ConditionGroup(all = listOf(EnumCondition(EnumField.OI_REGIME, EnumOp.EQ, "NEW LONGS")))
        )
        val rEntry = sampleRow(symbol = "SOLUSDT", livePrice = 100.0, oiRegime = "LONG EXIT", updatedAtMs = 2_000_000L)
        engine.openPosition(exitRule, exitRule.actions.first() as PaperBotAction, rEntry)!!
        val rExit = sampleRow(symbol = "SOLUSDT", livePrice = 99.0, oiRegime = "NEW LONGS", updatedAtMs = 2_030_000L)
        assertEquals(1, engine.evaluateScanCycleForRow(rExit, listOf(rEntry, rExit), listOf(exitRule), RuleEvaluator()))
        val closedRuleExit = engine.closedPositions.value.first()
        assertEquals(PaperBotEngine.REASON_RULE_EXIT, closedRuleExit.exitReason)
        assertEquals(0.0, engine.verifyAccountingIntegrity().equityDriftUsd, 1e-6)
    }

    // 12. Manual close
    @Test
    fun t12_manualClose_usesCentralizedNetSettlementAndReleasesMargin() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)
        val pos = engine.openPosition(rule, rule.actions.first() as PaperBotAction, sampleRow(livePrice = 100.0))!!
        assertEquals(0, engine.onLivePriceTick("ETHUSDT", 102.0, nowMs = 1_500_000L))
        val closed = engine.closePositionManually(pos.id, nowMs = 1_600_000L)!!

        assertEquals(PaperBotEngine.REASON_MANUAL_CLOSE, closed.exitReason)
        // +2% * 4x = +8% gross (+$20.00), -$1.00 fees = +$19.00 net -> equity = $1,019.00
        assertEquals(20.0, closed.realizedPnlUsd!!, 1e-9)
        assertEquals(19.0, closed.netRealizedPnlUsd!!, 1e-9)
        assertEquals(1019.0, engine.virtualEquityUsd.value, 1e-9)
        assertEquals(0.0, engine.verifyAccountingIntegrity().equityDriftUsd, 1e-9)
    }

    // 13. Liquidation / loss-floor behavior
    @Test
    fun t13_liquidationLossFloor_clampsNetLossToMarginWithoutNegativeEquity() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val cache = ExchangeInfoCache()
        cache.updateFromJson(
            """
            {
              "symbols": [
                {
                  "symbol": "AVAXUSDT",
                  "contractType": "PERPETUAL",
                  "status": "TRADING",
                  "quoteAsset": "USDT",
                  "liquidationFee": "0.015",
                  "filters": [
                    {"filterType": "PRICE_FILTER", "tickSize": "0.01"},
                    {"filterType": "LOT_SIZE", "minQty": "0.001", "stepSize": "0.001"},
                    {"filterType": "MIN_NOTIONAL", "notional": "5.0"}
                  ]
                }
              ]
            }
            """.trimIndent(),
            nowMs = 1_000_000L
        )
        val engine = PaperBotEngine(file, cache)
        val rule = simpleRule(side = "LONG", leverage = 5, slPct = 5.0, tpPct = 10.0, riskPct = 1.0, maxDca = 1)
        val pos = engine.openPosition(rule, rule.actions.first() as PaperBotAction, sampleRow("AVAXUSDT", livePrice = 100.0))!!
        // Margin $200, free equity $800, notional $1000
        assertEquals(200.0, pos.marginUsd, 1e-9)
        assertEquals(800.0, engine.virtualEquityUsd.value, 1e-9)

        // -25% drop -> -125% raw -> clamped to -100% isolated floor -> $0 returned, $800 free preserved
        assertEquals(1, engine.onLivePriceTick("AVAXUSDT", 75.0, nowMs = 2_000_000L))
        val closed = engine.closedPositions.value.single()
        assertEquals(-200.0, closed.netRealizedPnlUsd!!, 1e-9)
        assertEquals(-100.0, closed.netRealizedPnlPct!!, 1e-9)
        assertEquals(16.0, closed.feesPaidUsd, 1e-9) // $0.50 + $0.50 + $15.00 liq fee
        assertEquals(800.0, engine.virtualEquityUsd.value, 1e-9)
        assertEquals(0.0, engine.verifyAccountingIntegrity().equityDriftUsd, 1e-9)
    }

    // 14. Restart persistence
    @Test
    fun t14_restartPersistence_preservesEpochLedgerHashChainAndOpenClosedState() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine1 = PaperBotEngine(file)
        val r1 = simpleRule(id = "r1", side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)
        val r2 = simpleRule(id = "r2", side = "SHORT", leverage = 3, slPct = 2.0, tpPct = 5.0, maxDca = 1)

        engine1.openPosition(r1, r1.actions.first() as PaperBotAction, sampleRow("ETHUSDT", livePrice = 100.0))!!
        engine1.onLivePriceTick("ETHUSDT", 105.0, nowMs = 2_000_000L)
        engine1.openPosition(r2, r2.actions.first() as PaperBotAction, sampleRow("BTCUSDT", livePrice = 100.0))!!

        val epochIdBefore = engine1.accountEpoch.value.epochId
        val eqBefore = engine1.virtualEquityUsd.value
        val eventsBefore = engine1.readLedgerEvents().size

        val engine2 = PaperBotEngine(file)
        assertEquals(epochIdBefore, engine2.accountEpoch.value.epochId)
        assertEquals(eqBefore, engine2.virtualEquityUsd.value, 1e-9)
        assertEquals(1, engine2.openPositions.value.size)
        assertEquals(1, engine2.closedPositions.value.size)
        assertEquals(eventsBefore, engine2.readLedgerEvents().size)
        val report = engine2.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-9)
    }

    // 15. Duplicate event prevention
    @Test
    fun t15_duplicateEventPrevention_rejectsDuplicateIdsWithoutDoubleBalanceMutation() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val epochId = engine.accountEpoch.value.epochId
        val ledger = PaperBotAccountingLedger(file)

        val draft = PaperBotAccountingLedger.DraftLedgerEvent(
            eventId = "dup_evt_1",
            epochId = epochId,
            eventType = PaperBotLedgerEventType.POSITION_CLOSED,
            positionId = "pos_dup",
            symbol = "ETHUSDT",
            timestampMs = 1_700_000_100_000L,
            amountUsd = 10.0,
            equityDeltaUsd = 10.0,
            sourceEventRef = "dup_test"
        )
        val first = ledger.appendEvents(listOf(draft))
        val second = ledger.appendEvents(listOf(draft))
        assertEquals(1, first.size)
        assertEquals(0, second.size)

        // Fresh ledger instance from disk must also reject the already-persisted eventId
        val freshLedger = PaperBotAccountingLedger(file)
        assertTrue(freshLedger.hasEventId("dup_evt_1"))
        val third = freshLedger.appendEvents(listOf(draft))
        assertEquals(0, third.size)
        assertTrue(freshLedger.verifyChainIntegrity())
        assertEquals(1010.0, freshLedger.computeEpochEquityDeltaSum(epochId), 1e-9)
    }

    // 16. Crash during settlement
    @Test
    fun t16_crashDuringSettlement_recoversIdempotentlyAcrossAllThreeWalPhases() {
        for (phase in PaperBotEngine.SettlementCrashPhase.entries) {
            val dir = File(tempFolder.root, "crash_${phase.name}").apply { mkdirs() }
            val file = File(dir, "paper_bot_positions.json")
            val engine1 = PaperBotEngine(file)
            val rule = simpleRule(side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)
            engine1.openPosition(rule, rule.actions.first() as PaperBotAction, sampleRow("ETHUSDT", livePrice = 100.0))!!

            engine1.settlementCrashHookForTesting = { hitPhase ->
                if (hitPhase == phase) throw SimulatedSettlementCrash()
            }

            try {
                engine1.onLivePriceTick("ETHUSDT", 105.0, nowMs = 2_000_000L)
                fail("Expected SimulatedSettlementCrash at $phase")
            } catch (_: SimulatedSettlementCrash) {
                // Expected crash mid-settlement
            }

            // Restart must recover cleanly from WAL without double credit or duplicate ledger entries
            val recovered = PaperBotEngine(file)
            assertTrue("Open positions should be cleared after recovery for $phase", recovered.openPositions.value.isEmpty())
            assertEquals(1, recovered.closedPositions.value.size)
            assertEquals(1049.0, recovered.virtualEquityUsd.value, 1e-9)
            assertFalse(File(dir, "paper_bot_positions_pending_settlement.json").exists())

            val report = recovered.verifyAccountingIntegrity()
            assertTrue("Hash chain must remain valid for $phase", report.ledgerChainValid)
            assertEquals("Equity drift must be 0 for $phase", 0.0, report.equityDriftUsd, 1e-9)
        }
    }

    // 17. Account reset epoch handling
    @Test
    fun t17_accountResetEpochHandling_createsNewEpochPreservingPriorLedgerHistory() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val firstEpoch = engine.accountEpoch.value
        val rule = simpleRule(side = "LONG", leverage = 4, slPct = 2.0, tpPct = 5.0, maxDca = 1)

        engine.openPosition(rule, rule.actions.first() as PaperBotAction, sampleRow("ETHUSDT", livePrice = 100.0))!!
        engine.onLivePriceTick("ETHUSDT", 105.0, nowMs = 2_000_000L)
        assertEquals(1049.0, engine.virtualEquityUsd.value, 1e-9)
        val eventsBeforeReset = engine.readLedgerEvents().size

        engine.resetPaperAccount(nowMs = 3_000_000L)
        val secondEpoch = engine.accountEpoch.value
        assertNotEquals(firstEpoch.epochId, secondEpoch.epochId)
        assertEquals("ACCOUNT_RESET", secondEpoch.reason)
        assertEquals(1000.0, engine.virtualEquityUsd.value, 1e-9)
        assertTrue(engine.closedPositions.value.isEmpty())

        // Prior epoch ledger events and closed history remain intact on disk
        val eventsAfterReset = engine.readLedgerEvents()
        assertEquals(eventsBeforeReset + 1, eventsAfterReset.size)
        assertEquals(PaperBotLedgerEventType.ACCOUNT_RESET, eventsAfterReset.last().eventType)
        assertEquals(1, engine.readClosedTradeCount(includeAllEpochs = true))
        assertEquals(0, engine.readClosedTradeCount(includeAllEpochs = false))

        val report = engine.verifyAccountingIntegrity()
        assertTrue(report.ledgerChainValid)
        assertEquals(0.0, report.equityDriftUsd, 1e-9)
    }

    // 18. History beyond 1,000 trades
    @Test
    fun t18_historyBeyond1000Trades_capsDisplayCacheAt1000WhileExportingAllTrades() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 2, slPct = 5.0, tpPct = 10.0, riskPct = 0.2, maxDca = 1)
        val action = rule.actions.first() as PaperBotAction

        val totalTrades = 1005
        for (i in 1..totalTrades) {
            val ts = 1_700_000_000_000L + i * 1000L
            val sym = "SYM${i}USDT"
            val opened = engine.openPosition(rule, action, sampleRow(symbol = sym, livePrice = 100.0, updatedAtMs = ts))
            assertNotNull("Failed opening trade #$i", opened)
            assertEquals(1, engine.onLivePriceTick(sym, 110.0, nowMs = ts + 500L))
        }

        // Display cache stays capped at 1,000 for fast UI responsiveness
        assertEquals(1000, engine.closedPositions.value.size)
        // Durable history & CSV export retain all 1,005 trades without loss
        assertEquals(totalTrades, engine.readClosedTradeCount())
        val csvLines = engine.exportClosedPositionsCsv().trimEnd().lines()
        assertEquals(totalTrades + 1, csvLines.size)

        // Reload from disk also exports all 1,005 trades
        val reloaded = PaperBotEngine(file)
        assertEquals(1000, reloaded.closedPositions.value.size)
        assertEquals(totalTrades, reloaded.readClosedTradeCount())
        assertEquals(totalTrades + 1, reloaded.exportClosedPositionsCsv().trimEnd().lines().size)
        assertEquals(0.0, reloaded.verifyAccountingIntegrity().equityDriftUsd, 1e-5)
    }

    // 19. Export completeness
    @Test
    fun t19_exportCompleteness_includesAll37ColumnsDcaEventsAndExplicitNullProvenance() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "LONG", leverage = 2, slPct = 5.0, tpPct = 6.0, maxDca = 2, minDcaStepPct = 1.0, dcaRiskPct = 0.5)
        val action = rule.actions.first() as PaperBotAction

        // Open with explicit observationId, then DCA, then close
        engine.openPosition(
            rule = rule,
            action = action,
            currentRow = sampleRow(symbol = "ETHUSDT", timeframe = "15m", livePrice = 100.0, updatedAtMs = 1_700_001_000_000L),
            triggerObservationId = "out_1700001000000_7"
        )!!
        engine.openPosition(
            rule = rule,
            action = action,
            currentRow = sampleRow(symbol = "ETHUSDT", timeframe = "15m", livePrice = 98.0, updatedAtMs = 1_700_001_030_000L)
        )!!
        assertEquals(1, engine.onLivePriceTick("ETHUSDT", 106.0, nowMs = 1_700_001_060_000L))

        val csv = engine.exportClosedPositionsCsv()
        val lines = csv.trimEnd().lines()
        assertEquals(2, lines.size)
        val headers = lines[0].split(",")
        assertEquals(37, headers.size)
        assertTrue(headers.containsAll(listOf(
            "id", "ruleId", "ruleName", "symbol", "timeframe", "side", "leverage", "marginUsd",
            "entryPrice", "exitPrice", "exitReason", "realizedPnlPct", "realizedPnlUsd",
            "maxAdverseExcursionPct", "maxFavorableExcursionPct", "entryCount", "feesPaidUsd",
            "fundingPaidUsd", "netRealizedPnlPct", "finalNotionalUsd", "netRealizedPnlUsd",
            "dcaEventsJson", "accountingMethodologyVersion", "accountEpochId",
            "triggerObservationId", "signalTimestampMs", "triggerStage", "triggerOiRegime",
            "triggerFlowRegime", "paperBotConfigVersion", "exportSchemaVersion"
        )))
        assertTrue(lines[1].contains("out_1700001000000_7"))
        assertTrue(lines[1].contains("paperbot_net_v2"))
        assertTrue(lines[1].contains("paperbot_cfg_v2"))
        assertTrue(lines[1].endsWith(",paperbot_trades_v2"))

        val closed = engine.closedPositions.value.single()
        val dcaEncoded = RuleJson.json.decodeFromString<List<PaperBotDcaEvent>>(
            RuleJson.json.encodeToString(closed.dcaEvents)
        )
        assertEquals(1, dcaEncoded.size)
        assertEquals(2, dcaEncoded.single().trancheNumber)
    }

    // 20. Rule-to-trade provenance & existing Scanner telemetry regression
    @Test
    fun t20_ruleToTradeProvenance_keepsMissingObservationIdNullAndPreservesScannerBehavior() {
        val file = File(tempFolder.root, "paper_bot_positions.json")
        val engine = PaperBotEngine(file)
        val rule = simpleRule(side = "SHORT", leverage = 3, slPct = 2.0, tpPct = 4.0, maxDca = 1)
        val action = rule.actions.first() as PaperBotAction

        // Open WITHOUT TagEventAction -> triggerObservationId MUST remain explicitly null (never inferred)
        val posNoTag = engine.openPosition(
            rule = rule,
            action = action,
            currentRow = sampleRow(symbol = "LINKUSDT", livePrice = 15.0, updatedAtMs = 1_700_002_000_000L),
            triggerObservationId = null
        )!!
        assertNull(posNoTag.triggerObservationId)
        assertEquals(1_700_002_000_000L, posNoTag.signalTimestampMs)
        assertEquals("DISTRIBUTION", posNoTag.entryThesis.stage)
        assertEquals("LONG EXIT", posNoTag.triggerOiRegime)
        assertEquals("EXPANSIVE SELLING", posNoTag.entryThesis.flowRegime)
        assertNotNull(posNoTag.triggerTelemetry)
        assertEquals(PaperBotEngine.PAPERBOT_CONFIG_VERSION, posNoTag.paperBotConfigVersion)

        // Open WITH TagEventAction -> triggerObservationId preserved
        val posWithTag = engine.openPosition(
            rule = rule,
            action = action,
            currentRow = sampleRow(symbol = "UNIUSDT", livePrice = 10.0, updatedAtMs = 1_700_003_000_000L),
            triggerObservationId = "out_1700003000000_1"
        )!!
        assertEquals("out_1700003000000_1", posWithTag.triggerObservationId)

        // Verify ScannerEvaluator remains deterministic & unaffected
        val bullRow = sampleRow(
            symbol = "BTCUSDT",
            stage = "EARLY BULL",
            oiRegime = "NEW LONGS",
            flowRegime = "EXPANSIVE BUYING",
            tradeability = 65,
            crowd = 30
        ).let { base ->
            base.copy(
                card8 = base.card8.copy(
                    structuralDirectionScore = 70,
                    tacticalDirectionScore = 65,
                    inventoryScore = 60,
                    crowdingRiskScore = 30,
                    tradeabilityScore = 65,
                    campaignStage = "EARLY BULL"
                )
            )
        }
        val bullChecklist = ScannerEvaluator.evaluateCleanEarlyBull(
            confirmedStage = bullRow.confirmedStage,
            card6 = bullRow.card6,
            card7 = bullRow.card7,
            card8 = bullRow.card8,
            warningFlags = bullRow.warningFlags,
            valtState = bullRow.valtState,
            timeframe = bullRow.timeframe
        )
        assertTrue(bullChecklist.isClean)
    }
}
