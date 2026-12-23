package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import com.siam.perpradarscanner.data.ml.MlHarvestColumnTiming
import com.siam.perpradarscanner.data.ml.MlHarvestConfig
import com.siam.perpradarscanner.data.ml.MlHarvestCsvSchema
import com.siam.perpradarscanner.data.ml.MlHarvestManifest
import com.siam.perpradarscanner.data.ml.MlHarvestMetaEvent
import com.siam.perpradarscanner.data.ml.MlHarvestMetaEventType
import com.siam.perpradarscanner.data.ml.MlHarvestRowInput
import com.siam.perpradarscanner.data.ml.MlHarvestSchemaAdapter
import com.siam.perpradarscanner.data.ml.MlHarvestSchemaColumn
import com.siam.perpradarscanner.data.ml.MlHarvestSchemaDoc
import com.siam.perpradarscanner.data.ml.MlHarvestStore
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.data.model.WyckoffDebugState
import com.siam.perpradarscanner.data.rule.MarketContextSnapshot
import com.siam.perpradarscanner.data.rule.MultiTimeframeScheduler
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipFile

class MlHarvestStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    private fun candle(
        openTime: Long,
        closeTime: Long,
        close: Double = 100.0
    ) = KlineCandle(
        openTime = openTime,
        open = 99.0,
        high = 102.0,
        low = 98.0,
        close = close,
        volume = 1000.0,
        closeTime = closeTime,
        quoteVolume = 100_000.0,
        trades = 250L,
        takerBuyBaseVolume = 550.0,
        takerBuyQuoteVolume = 55_000.0
    )

    private fun sampleRow(
        symbol: String = "SOLUSDT",
        timeframe: String = "5m",
        isDeadMarket: Boolean = true,
        isChoppy: Boolean = true,
        confirmedStage: String = "RANGEBOUND / ROTATION",
        effortVsResult: String = "HIGH EFFORT / \"EXPANSIVE\", RESULT",
        livePrice: Double = 100.5,
        card7SideStreak: Int = 4,
        klines: List<KlineCandle> = listOf(candle(1_700_000_000_000L, 1_700_000_299_999L))
    ): ScannerRowState = ScannerRowState(
        symbol = symbol,
        timeframe = timeframe,
        livePrice = livePrice,
        activeCandleOpen = 100.0,
        priceChange24hPct = 1.25,
        quoteVolume24h = 25_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(
            longAccountPct = 0.55,
            shortAccountPct = 0.45,
            totalNotionalOI = 1_000_000.0,
            longCapital = 550_000.0,
            shortCapital = 450_000.0
        ),
        card6 = Card6OiFlowRegimeState(
            activeRegime = "NEUTRAL",
            fundingRatePct = 0.01
        ),
        card7 = Card7OrderFlowRegimeState(
            activeRegime = "BALANCED FLOW",
            effortVsResult = effortVsResult,
            debugState = WyckoffDebugState(
                currentRegimeAgeBars = card7SideStreak
            )
        ),
        card8 = Card8FlowConsensusState(
            campaignStage = confirmedStage,
            tradeabilityScore = if (isChoppy) 50 else 72,
            tradeabilityTier = if (isChoppy) "CHOPPY" else "GOOD"
        ),
        valtState = ValtVolatilityState(
            isDeadMarket = isDeadMarket,
            volScaleFactor = if (isDeadMarket) 0.5 else 1.2
        ),
        confirmedStage = confirmedStage,
        confirmedBearSubStage = BearSubStage.NONE,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = if (isDeadMarket) listOf(WarningFlag.DEAD_MARKET) else emptyList(),
        isChoppy = isChoppy,
        cleanBullChecklist = CleanGateChecklist(),
        cleanBearChecklist = CleanGateChecklist(),
        isAPlusLongSignal = false,
        isAPlusShortSignal = false,
        isNearEarlyBull = false,
        recentKlines = klines,
        updatedAtMs = 1_700_000_310_000L
    )

    private fun rowInput(
        row: ScannerRowState,
        closedCandle: KlineCandle = row.recentKlines.first(),
        latestClosedIsLastCandle: Boolean = true,
        sourceUniverseReason: String = "PRESET:TOP_20_VOL",
        capturedAtMs: Long = closedCandle.closeTime + 10_000L,
        markPrice: Double? = 100.5,
        lastFundingRate: Double? = 0.0001
    ) = MlHarvestRowInput(
        row = row,
        closedCandle = closedCandle,
        latestClosedIsLastCandle = latestClosedIsLastCandle,
        futuresDataPeriodUsed = "5m",
        sourceUniverseReason = sourceUniverseReason,
        capturedAtMs = capturedAtMs,
        hasWsTick = markPrice != null,
        wsTickAgeMs = if (markPrice != null) 500L else null,
        markPrice = markPrice,
        indexPrice = 100.4,
        lastFundingRate = lastFundingRate,
        nextFundingTimeMs = null,
        hasFundingRate = lastFundingRate != null
    )

    @Test
    fun csvSchema_escapesRfc4180_andRendersNonFiniteAndNullAsEmpty() {
        val row = sampleRow(
            livePrice = Double.NaN,
            effortVsResult = "QUOTE \"TEST\", LINE\nBREAK"
        ).copy(
            priceChange24hPct = Double.POSITIVE_INFINITY,
            quoteVolume24h = Double.NEGATIVE_INFINITY
        )
        val input = rowInput(
            row = row,
            markPrice = Double.NaN,
            lastFundingRate = null
        )
        val line = MlHarvestCsvSchema.formatRow(
            utcDate = "2026-12-18",
            input = input,
            marketContext = MarketContextSnapshot(
                timeframe = "5m",
                capturedAtMs = input.capturedAtMs,
                universeSize = 20,
                btcLivePrice = Double.NaN
            )
        )

        assertFalse(line.contains("NaN"))
        assertFalse(line.contains("Infinity"))
        assertTrue(line.contains("\"QUOTE \"\"TEST\"\", LINE\nBREAK\""))

        val storeDir = tempFolder.newFolder("escape_test")
        val nowMs = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()
        val store = MlHarvestStore(storeDir, clockMs = { nowMs })
        store.recordBatch(listOf(input), marketContext = null)
        val csvText = File(storeDir, "spool/2026-12-18/bars_5m.csv").readText(Charsets.UTF_8)
        assertFalse(csvText.contains("NaN"))
        assertFalse(csvText.contains("Infinity"))
    }

    @Test
    fun closedBarSelection_andIdempotencyAcrossBatchAndReload() {
        val storeDir = tempFolder.newFolder("idempotency_test")
        val clock = AtomicLong(Instant.parse("2026-12-18T10:05:10Z").toEpochMilli())

        val closed = candle(
            openTime = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T10:04:59.999Z").toEpochMilli()
        )
        val forming = candle(
            openTime = Instant.parse("2026-12-18T10:05:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T10:09:59.999Z").toEpochMilli()
        )
        val klines = listOf(closed, forming)
        val latestClosed = klines.lastOrNull { it.closeTime <= clock.get() }
        assertEquals(closed.closeTime, latestClosed?.closeTime)
        val isLast = klines.lastOrNull()?.closeTime == latestClosed?.closeTime
        assertFalse(isLast)

        val row = sampleRow(symbol = "ETHUSDT", timeframe = "5m", klines = klines)
        val input1 = rowInput(
            row = row,
            closedCandle = latestClosed!!,
            latestClosedIsLastCandle = isLast,
            capturedAtMs = clock.get()
        )

        val store = MlHarvestStore(storeDir, clockMs = { clock.get() })
        val snap1 = store.recordBatch(listOf(input1, input1), marketContext = null)
        assertEquals(1, snap1.state.totalRowsTodayByTf["5m"])

        // Reload fresh MlHarvestStore instance from disk and replay same closed bar
        val reloaded = MlHarvestStore(storeDir, clockMs = { clock.get() })
        val snap2 = reloaded.recordBatch(listOf(input1), marketContext = null)
        assertEquals(1, snap2.state.totalRowsTodayByTf["5m"])

        val csvLines = File(storeDir, "spool/2026-12-18/bars_5m.csv").readLines(Charsets.UTF_8)
        assertEquals(2, csvLines.size) // 1 header + 1 data row
    }

    @Test
    fun unconditionalCapture_retainsDeadChoppyNeutralAndBtcContext() {
        val storeDir = tempFolder.newFolder("unconditional_test")
        val nowMs = Instant.parse("2026-12-18T11:05:10Z").toEpochMilli()
        val store = MlHarvestStore(storeDir, clockMs = { nowMs })

        val deadRow = sampleRow(
            symbol = "DOGEUSDT",
            isDeadMarket = true,
            isChoppy = true,
            confirmedStage = "RANGEBOUND / ROTATION"
        )
        val btcRow = sampleRow(
            symbol = "BTCUSDT",
            isDeadMarket = false,
            isChoppy = false,
            confirmedStage = "EARLY BULL"
        )
        val snap = store.recordBatch(
            rows = listOf(
                rowInput(deadRow, sourceUniverseReason = "PRESET:TOP_20_VOL", capturedAtMs = nowMs),
                rowInput(btcRow, sourceUniverseReason = "BTC_CONTEXT", capturedAtMs = nowMs)
            ),
            marketContext = MarketContextSnapshot(
                timeframe = "5m",
                capturedAtMs = nowMs,
                universeSize = 1,
                btcLivePrice = 100.5,
                btcConfirmedStage = "EARLY BULL"
            )
        )
        assertEquals(2, snap.state.totalRowsTodayByTf["5m"])
        val csvText = File(storeDir, "spool/2026-12-18/bars_5m.csv").readText(Charsets.UTF_8)
        assertTrue(csvText.contains("DOGEUSDT"))
        assertTrue(csvText.contains("BTCUSDT"))
        assertTrue(csvText.contains("BTC_CONTEXT"))
        assertTrue(csvText.contains("DEAD_MARKET"))

        val activeTfs = MultiTimeframeScheduler.computeActiveTimeframes(
            uiTimeframe = "1m",
            rules = emptyList(),
            openPositions = emptyList(),
            trackedOutcomes = emptyList(),
            harvestTimeframes = MultiTimeframeScheduler.computeHarvestTimeframes(
                MlHarvestConfig(enabled = true, harvest5m = true, harvest30m = true)
            )
        )
        assertEquals(listOf("1m", "5m", "30m"), activeTfs)
    }

    @Test
    fun midDaySchemaMismatch_rollsToVersionedFileWithoutCorruptingOriginal() {
        val storeDir = tempFolder.newFolder("schema_roll_test")
        val nowMs = Instant.parse("2026-12-18T14:05:10Z").toEpochMilli()
        val store1 = MlHarvestStore(storeDir, clockMs = { nowMs })
        val c1 = candle(1_700_000_000_000L, 1_700_000_299_999L)
        store1.recordBatch(
            rows = listOf(rowInput(sampleRow(symbol = "SOLUSDT", klines = listOf(c1)), closedCandle = c1, capturedAtMs = nowMs)),
            marketContext = null
        )

        val altCols = listOf(
            MlHarvestSchemaColumn("schemaVersion", "INT", "version", MlHarvestColumnTiming.CAPTURE_SNAPSHOT),
            MlHarvestSchemaColumn("symbol", "STRING", "ticker", MlHarvestColumnTiming.CLOSED_BAR),
            MlHarvestSchemaColumn("barCloseTimeMs", "LONG", "epoch_ms", MlHarvestColumnTiming.CLOSED_BAR)
        )
        val altAdapter = MlHarvestSchemaAdapter(
            schemaVersion = 1,
            headerLine = "schemaVersion,symbol,barCloseTimeMs",
            headerFingerprint = "alt-fingerprint-v2",
            schemaDoc = MlHarvestSchemaDoc(1, "alt-fingerprint-v2", 3, altCols),
            formatRow = { _, inp, _ -> "1,${inp.row.symbol},${inp.closedCandle.closeTime}" }
        )
        val c2 = candle(1_700_000_300_000L, 1_700_000_599_999L)
        val store2 = MlHarvestStore(storeDir, clockMs = { nowMs + 300_000L }, schemaAdapter = altAdapter)
        store2.recordBatch(
            rows = listOf(rowInput(sampleRow(symbol = "SOLUSDT", klines = listOf(c2)), closedCandle = c2, capturedAtMs = nowMs + 300_000L)),
            marketContext = null
        )

        val dayDir = File(storeDir, "spool/2026-12-18")
        assertTrue(File(dayDir, "bars_5m.csv").exists())
        assertTrue(File(dayDir, "bars_5m_s2.csv").exists())
        assertTrue(File(dayDir, "schema_v1_s2.json").exists())
        assertEquals(2, File(dayDir, "bars_5m.csv").readLines(Charsets.UTF_8).size)
        assertEquals(2, File(dayDir, "bars_5m_s2.csv").readLines(Charsets.UTF_8).size)

        val metaText = File(dayDir, "harvest_meta.jsonl").readText(Charsets.UTF_8)
        assertTrue(metaText.contains(MlHarvestMetaEventType.SCHEMA_ROLL.name))
    }

    @Test
    fun utcRollover_sealsVerifiedZip_deletesOldSpool_andPrunesRetention() {
        val storeDir = tempFolder.newFolder("rollover_test")
        val day1Clock = AtomicLong(Instant.parse("2026-12-18T23:55:10Z").toEpochMilli())
        val store = MlHarvestStore(storeDir, appVersion = "1.2.3", clockMs = { day1Clock.get() })
        store.updateConfig { it.copy(retentionDays = 2) }

        val c1 = candle(
            openTime = Instant.parse("2026-12-18T23:50:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T23:54:59.999Z").toEpochMilli()
        )
        store.recordBatch(
            rows = listOf(rowInput(sampleRow(symbol = "BTCUSDT", klines = listOf(c1)), closedCandle = c1, capturedAtMs = day1Clock.get())),
            marketContext = null,
            metaEvents = listOf(
                MlHarvestMetaEvent(
                    tsMs = day1Clock.get(),
                    utcDate = "2026-12-18",
                    eventType = MlHarvestMetaEventType.SYMBOL_FAILURE,
                    symbol = "XRPUSDT",
                    tf = "5m",
                    detail = "timeout"
                )
            )
        )

        // Create an older zip beyond retentionDays=2 relative to 2026-12-19 (cutoff 2026-12-17 -> 2026-12-15 expired)
        val expiredZip = File(storeDir, "archives/perp_radar_ml_2026-12-15.zip").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        assertTrue(expiredZip.exists())

        // Advance clock past UTC midnight into 2026-12-19
        day1Clock.set(Instant.parse("2026-12-19T00:05:10Z").toEpochMilli())
        val rolledSnap = store.catchUpAndSealCompletedDays()

        assertFalse(File(storeDir, "spool/2026-12-18").exists())
        assertFalse(expiredZip.exists())
        assertEquals("2026-12-19", rolledSnap.state.activeUtcDate)
        assertTrue(rolledSnap.state.totalRowsTodayByTf.isEmpty())
        assertEquals(0, rolledSnap.state.totalFailuresToday)

        val sealedZip = File(storeDir, "archives/perp_radar_ml_2026-12-18.zip")
        assertTrue(sealedZip.exists())

        ZipFile(sealedZip).use { zf ->
            assertNotNull(zf.getEntry("manifest.json"))
            assertNotNull(zf.getEntry("schema_v${MlHarvestCsvSchema.SCHEMA_VERSION}.json"))
            assertNotNull(zf.getEntry("bars_5m.csv"))
            assertNotNull(zf.getEntry("harvest_meta.jsonl"))

            val manifestJson = zf.getInputStream(zf.getEntry("manifest.json")).readBytes().toString(Charsets.UTF_8)
            val manifest = json.decodeFromString<MlHarvestManifest>(manifestJson)
            assertEquals("2026-12-18", manifest.utcDate)
            assertEquals("1.2.3", manifest.appVersion)
            assertFalse(manifest.isPartialSnapshot)
            assertEquals(1, manifest.rowCountsByTf["5m"])
            assertEquals(1, manifest.distinctSymbols)
            assertEquals(1, manifest.failureCount)
        }
    }

    @Test
    fun partialSnapshot_preservesSpoolAndAllowsContinuedAppends() {
        val storeDir = tempFolder.newFolder("partial_test")
        val clock = AtomicLong(Instant.parse("2026-12-18T08:05:10Z").toEpochMilli())
        val store = MlHarvestStore(storeDir, clockMs = { clock.get() })

        val c1 = candle(
            openTime = Instant.parse("2026-12-18T08:00:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T08:04:59.999Z").toEpochMilli()
        )
        store.recordBatch(
            rows = listOf(rowInput(sampleRow(symbol = "ADAUSDT", klines = listOf(c1)), closedCandle = c1, capturedAtMs = clock.get())),
            marketContext = null
        )

        val partialResult = store.sealPartialSnapshot()
        assertTrue(partialResult.isSuccess)
        val partialInfo = partialResult.getOrThrow()
        assertTrue(partialInfo.isPartialSnapshot)
        assertTrue(partialInfo.fileName.contains("_partial_"))
        assertTrue(partialInfo.file.exists())
        assertEquals(1, partialInfo.totalRows)

        // Spool remains intact and accepts next bar
        val activeCsv = File(storeDir, "spool/2026-12-18/bars_5m.csv")
        assertTrue(activeCsv.exists())
        clock.set(Instant.parse("2026-12-18T08:10:10Z").toEpochMilli())
        val c2 = candle(
            openTime = Instant.parse("2026-12-18T08:05:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T08:09:59.999Z").toEpochMilli()
        )
        val snapAfter = store.recordBatch(
            rows = listOf(rowInput(sampleRow(symbol = "ADAUSDT", klines = listOf(c2)), closedCandle = c2, capturedAtMs = clock.get())),
            marketContext = null
        )
        assertEquals(2, snapAfter.state.totalRowsTodayByTf["5m"])
        assertEquals(3, activeCsv.readLines(Charsets.UTF_8).size)
    }

    @Test
    fun lowDiskSpaceGuard_logsDiskLowAndSkipsCsvAppend() {
        val storeDir = tempFolder.newFolder("disk_low_test")
        val nowMs = Instant.parse("2026-12-18T09:05:10Z").toEpochMilli()
        val store = MlHarvestStore(
            baseDir = storeDir,
            clockMs = { nowMs },
            usableSpaceProvider = { 100L * 1024L * 1024L } // 100 MB < default 500 MB
        )

        val c1 = candle(1_700_000_000_000L, 1_700_000_299_999L)
        val snap = store.recordBatch(
            rows = listOf(rowInput(sampleRow(klines = listOf(c1)), closedCandle = c1, capturedAtMs = nowMs)),
            marketContext = null
        )

        assertFalse(File(storeDir, "spool/2026-12-18/bars_5m.csv").exists())
        assertTrue(snap.state.totalRowsTodayByTf.isEmpty())
        assertNotNull(snap.state.lastError)
        assertTrue(snap.state.lastError!!.contains("Low disk space"))
        val metaText = File(storeDir, "spool/2026-12-18/harvest_meta.jsonl").readText(Charsets.UTF_8)
        assertTrue(metaText.contains(MlHarvestMetaEventType.DISK_LOW.name))
    }

    @Test
    fun schemaDoc_usesCard7SideStreakBars_andNoMisleadingStageAgeBars() {
        val colNames = MlHarvestCsvSchema.columnNames
        assertTrue("card7SideStreakBars" in colNames)
        assertFalse("stageAgeBars" in colNames)
        assertFalse("currentRegimeAgeBars" in colNames)
        val sideStreakCol = MlHarvestCsvSchema.columns.first { it.name == "card7SideStreakBars" }
        assertTrue(sideStreakCol.notes.contains("NOT confirmed campaign stage age"))
        val volScaleCol = MlHarvestCsvSchema.columns.first { it.name == "valtVolScaleFactor" }
        assertTrue(volScaleCol.notes.contains("clamps flat at 1.0"))
        assertNull(colNames.firstOrNull { it.contains("forwardReturn", ignoreCase = true) })
        assertNull(colNames.firstOrNull { it.contains("mfe", ignoreCase = true) })
        assertNull(colNames.firstOrNull { it.contains("mae", ignoreCase = true) })
        assertEquals(MlHarvestCsvSchema.columns.size, MlHarvestCsvSchema.schemaDoc.columnCount)
    }

    @Test
    fun schemaV1ToV2Rollover_preserves181ColFile_writes185ColS2_andVerifiesZip() {
        assertEquals(4, MlHarvestCsvSchema.SCHEMA_VERSION)
        assertEquals(187, MlHarvestCsvSchema.columns.size)
        val colNames = MlHarvestCsvSchema.columnNames
        assertEquals(
            listOf(
                "barElapsedRatio",
                "effortPace",
                "closedEffortRatio",
                "oiDeltaStreakScans",
                "maxClosedEffortRatio20",
                "closedDeltaPct"
            ),
            colNames.takeLast(6)
        )
        assertFalse("buySharePct" in colNames)
        assertFalse("sellSharePct" in colNames)
        assertEquals("medianTradeability", colNames[180])

        val storeDir = tempFolder.newFolder("schema_v1_v2_roll_test")
        val clock = AtomicLong(Instant.parse("2026-12-18T14:05:10Z").toEpochMilli())
        val v1Cols = MlHarvestCsvSchema.columns.take(181)
        val v1Header = v1Cols.joinToString(",") { MlHarvestCsvSchema.escapeCsv(it.name) }
        val v1Adapter = MlHarvestSchemaAdapter(
            schemaVersion = 1,
            headerLine = v1Header,
            headerFingerprint = "legacy-schema-v1-181",
            schemaDoc = MlHarvestSchemaDoc(1, "legacy-schema-v1-181", 181, v1Cols),
            formatRow = { utcDate, inp, ctx ->
                MlHarvestCsvSchema.formatRow(utcDate, inp, ctx)
                    .split(",")
                    .take(181)
                    .joinToString(",")
            }
        )

        val c1 = candle(
            openTime = Instant.parse("2026-12-18T14:00:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T14:04:59.999Z").toEpochMilli()
        )
        val storeV1 = MlHarvestStore(storeDir, clockMs = { clock.get() }, schemaAdapter = v1Adapter)
        storeV1.recordBatch(
            rows = listOf(
                rowInput(
                    sampleRow(
                        symbol = "SOLUSDT",
                        effortVsResult = "HIGH EFFORT / EXPANSIVE RESULT",
                        klines = listOf(c1)
                    ),
                    closedCandle = c1,
                    capturedAtMs = clock.get()
                )
            ),
            marketContext = null
        )

        // Upgrade mid-day to current schema_v2 (185 columns) with null/NaN fields
        clock.set(Instant.parse("2026-12-18T14:10:10Z").toEpochMilli())
        val c2 = candle(
            openTime = Instant.parse("2026-12-18T14:05:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T14:09:59.999Z").toEpochMilli()
        )
        val v2Row = sampleRow(
            symbol = "SOLUSDT",
            effortVsResult = "HIGH EFFORT / EXPANSIVE RESULT",
            klines = listOf(c2)
        ).copy(
            barElapsedRatio = Double.NaN,
            effortPace = null,
            closedEffortRatio = Double.POSITIVE_INFINITY,
            oiDeltaStreakScans = -3
        )
        val v2Cols = MlHarvestCsvSchema.columns.take(185)
        val v2Header = v2Cols.joinToString(",") { MlHarvestCsvSchema.escapeCsv(it.name) }
        val v2Adapter = MlHarvestSchemaAdapter(
            schemaVersion = 2,
            headerLine = v2Header,
            headerFingerprint = "legacy-schema-v2-185",
            schemaDoc = MlHarvestSchemaDoc(2, "legacy-schema-v2-185", 185, v2Cols),
            formatRow = { utcDate, inp, ctx ->
                MlHarvestCsvSchema.formatRow(utcDate, inp, ctx)
                    .split(",")
                    .take(185)
                    .joinToString(",")
            }
        )
        val storeV2 = MlHarvestStore(storeDir, clockMs = { clock.get() }, schemaAdapter = v2Adapter)
        storeV2.recordBatch(
            rows = listOf(rowInput(v2Row, closedCandle = c2, capturedAtMs = clock.get())),
            marketContext = null
        )

        val dayDir = File(storeDir, "spool/2026-12-18")
        val s1File = File(dayDir, "bars_5m.csv")
        val s2File = File(dayDir, "bars_5m_s2.csv")
        assertTrue(s1File.exists())
        assertTrue(s2File.exists())
        assertTrue(File(dayDir, "schema_v1.json").exists())
        assertTrue(File(dayDir, "schema_v2.json").exists())
        assertTrue(File(dayDir, "schema_v2_s2.json").exists())

        val s1HeaderCols = s1File.readLines(Charsets.UTF_8).first().split(",")
        val s2Lines = s2File.readLines(Charsets.UTF_8)
        assertEquals(181, s1HeaderCols.size)
        assertEquals(185, s2Lines[0].split(",").size)
        assertEquals(185, s2Lines[1].split(",").size)
        assertFalse(s2Lines[1].contains("NaN"))
        assertFalse(s2Lines[1].contains("Infinity"))
        assertTrue(s2Lines[1].endsWith(",,,-3"))

        // Upgrade mid-day again to schema_v3 (186 columns, appending maxClosedEffortRatio20)
        clock.set(Instant.parse("2026-12-18T14:15:10Z").toEpochMilli())
        val c3 = candle(
            openTime = Instant.parse("2026-12-18T14:10:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T14:14:59.999Z").toEpochMilli()
        )
        val v3Row = v2Row.copy(maxClosedEffortRatio20 = 3.25)
        val v3Cols = MlHarvestCsvSchema.columns.take(186)
        val v3Header = v3Cols.joinToString(",") { MlHarvestCsvSchema.escapeCsv(it.name) }
        val v3Adapter = MlHarvestSchemaAdapter(
            schemaVersion = 3,
            headerLine = v3Header,
            headerFingerprint = "legacy-schema-v3-186",
            schemaDoc = MlHarvestSchemaDoc(3, "legacy-schema-v3-186", 186, v3Cols),
            formatRow = { utcDate, inp, ctx ->
                MlHarvestCsvSchema.formatRow(utcDate, inp, ctx)
                    .split(",")
                    .take(186)
                    .joinToString(",")
            }
        )
        val storeV3 = MlHarvestStore(storeDir, clockMs = { clock.get() }, schemaAdapter = v3Adapter)
        storeV3.recordBatch(
            rows = listOf(rowInput(v3Row, closedCandle = c3, capturedAtMs = clock.get())),
            marketContext = null
        )

        val s3File = File(dayDir, "bars_5m_s3.csv")
        assertTrue(s3File.exists())
        assertTrue(File(dayDir, "schema_v3.json").exists())
        assertTrue(File(dayDir, "schema_v3_s3.json").exists())
        val s3Lines = s3File.readLines(Charsets.UTF_8)
        assertEquals(186, s3Lines[0].split(",").size)
        assertEquals(186, s3Lines[1].split(",").size)
        assertEquals("maxClosedEffortRatio20", s3Lines[0].split(",").last())
        assertTrue(s3Lines[1].endsWith(",,,-3,3.25"))

        // Upgrade mid-day again to current schema_v4 (187 columns, appending closedDeltaPct)
        clock.set(Instant.parse("2026-12-18T14:20:10Z").toEpochMilli())
        val c4 = candle(
            openTime = Instant.parse("2026-12-18T14:15:00Z").toEpochMilli(),
            closeTime = Instant.parse("2026-12-18T14:19:59.999Z").toEpochMilli()
        )
        val v4Row = v3Row.copy(closedDeltaPct = -36.10)
        val storeV4 = MlHarvestStore(storeDir, clockMs = { clock.get() })
        storeV4.recordBatch(
            rows = listOf(rowInput(v4Row, closedCandle = c4, capturedAtMs = clock.get())),
            marketContext = null
        )

        val s4File = File(dayDir, "bars_5m_s4.csv")
        assertTrue(s4File.exists())
        assertTrue(File(dayDir, "schema_v4.json").exists())
        assertTrue(File(dayDir, "schema_v4_s4.json").exists())
        val s4Lines = s4File.readLines(Charsets.UTF_8)
        assertEquals(187, s4Lines[0].split(",").size)
        assertEquals(187, s4Lines[1].split(",").size)
        assertEquals("closedDeltaPct", s4Lines[0].split(",").last())
        assertTrue(s4Lines[1].endsWith(",,,-3,3.25,-36.1"))

        val metaText = File(dayDir, "harvest_meta.jsonl").readText(Charsets.UTF_8)
        assertTrue(metaText.contains(MlHarvestMetaEventType.SCHEMA_ROLL.name))

        // Seal on UTC rollover and confirm all 4 CSVs are readable in the verified zip
        clock.set(Instant.parse("2026-12-19T00:05:10Z").toEpochMilli())
        storeV4.catchUpAndSealCompletedDays()
        val zipFile = File(storeDir, "archives/perp_radar_ml_2026-12-18.zip")
        assertTrue(zipFile.exists())
        ZipFile(zipFile).use { zf ->
            val e1 = zf.getEntry("bars_5m.csv")
            val e2 = zf.getEntry("bars_5m_s2.csv")
            val e3 = zf.getEntry("bars_5m_s3.csv")
            val e4 = zf.getEntry("bars_5m_s4.csv")
            assertNotNull(e1)
            assertNotNull(e2)
            assertNotNull(e3)
            assertNotNull(e4)
            assertNotNull(zf.getEntry("schema_v2.json"))
            assertNotNull(zf.getEntry("schema_v3.json"))
            assertNotNull(zf.getEntry("schema_v4.json"))
            val z1Lines = zf.getInputStream(e1).bufferedReader().readLines()
            val z2Lines = zf.getInputStream(e2).bufferedReader().readLines()
            val z3Lines = zf.getInputStream(e3).bufferedReader().readLines()
            val z4Lines = zf.getInputStream(e4).bufferedReader().readLines()
            assertEquals(181, z1Lines.first().split(",").size)
            assertEquals(185, z2Lines.first().split(",").size)
            assertEquals(186, z3Lines.first().split(",").size)
            assertEquals(187, z4Lines.first().split(",").size)
            assertEquals(2, z1Lines.size)
            assertEquals(2, z2Lines.size)
            assertEquals(2, z3Lines.size)
            assertEquals(2, z4Lines.size)
        }
    }

    @Test
    fun perSymbolCapturedAtMs_preventsPreCloseFormingBarCommit_andMatchesClosedEffort() {
        val storeDir = tempFolder.newFolder("per_symbol_skew_test")
        val t0 = Instant.parse("2026-12-18T18:40:00Z").toEpochMilli()
        val bar1 = candle(openTime = t0, closeTime = t0 + 299_999L, close = 100.0) // vol = 1000.0
        val prevClosed = KlineCandle(
            openTime = t0 + 300_000L,
            open = 100.0,
            high = 103.0,
            low = 99.5,
            close = 102.0,
            volume = 2500.0,
            closeTime = t0 + 599_999L, // 18:44:59.999Z
            quoteVolume = 250_000.0,
            trades = 400L,
            takerBuyBaseVolume = 1500.0,
            takerBuyQuoteVolume = 150_000.0
        )
        val incompleteAtFetch = KlineCandle(
            openTime = t0 + 600_000L,
            open = 102.0,
            high = 104.0,
            low = 101.0,
            close = 103.5,
            volume = 9000.0,
            closeTime = t0 + 899_999L, // 18:49:59.999Z
            quoteVolume = 900_000.0,
            trades = 900L,
            takerBuyBaseVolume = 6000.0,
            takerBuyQuoteVolume = 600_000.0
        )
        val klines = listOf(bar1, prevClosed, incompleteAtFetch)

        // Symbol was fetched 3s BEFORE 18:49:59.999Z, while batch finished 9s AFTER
        val symbolFetchMs = incompleteAtFetch.closeTime - 3_000L
        val batchEndMs = incompleteAtFetch.closeTime + 9_000L
        val wsEventMs = symbolFetchMs - 400L

        val closedEffort = TelemetryDerivedMetrics.closedEffortRatio(
            klines = klines,
            capturedAtMs = symbolFetchMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        assertEquals(2.5, closedEffort!!, 1e-9) // 2500 / 1000 from prevClosed, NOT 9000

        val row = sampleRow(
            symbol = "ACEUSDT",
            timeframe = "5m",
            effortVsResult = "HIGH EFFORT / EXPANSIVE RESULT",
            klines = klines
        ).copy(
            closedEffortRatio = closedEffort,
            symbolCapturedAtMs = symbolFetchMs
        )

        val built = MlHarvestStore.buildRowInput(
            row = row,
            batchCapturedAtMs = batchEndMs,
            futuresDataPeriodUsed = "5m",
            sourceUniverseReason = "PRESET:TOP_GAINERS_24H",
            hasWsTick = true,
            wsEventTimeMs = wsEventMs,
            markPrice = 103.5,
            indexPrice = 103.4,
            lastFundingRate = 0.0001,
            nextFundingTimeMs = null
        )
        assertNotNull(built)
        val input = built!!
        assertEquals(prevClosed.closeTime, input.closedCandle.closeTime)
        assertEquals(symbolFetchMs, input.capturedAtMs)
        assertFalse(input.latestClosedIsLastCandle)
        assertEquals(400L, input.wsTickAgeMs)

        val store = MlHarvestStore(storeDir, clockMs = { batchEndMs })
        val snap1 = store.recordBatch(listOf(input), marketContext = null)
        assertEquals(1, snap1.state.totalRowsTodayByTf["5m"])
        assertEquals(prevClosed.closeTime, snap1.state.lastBarCloseMsByKey["ACEUSDT|5m"])

        // On the next scan well after 18:49:59.999Z, the newly closed 18:49:59.999Z bar IS captured
        val nextFetchMs = incompleteAtFetch.closeTime + 25_000L
        val nextClosedEffort = TelemetryDerivedMetrics.closedEffortRatio(
            klines = klines,
            capturedAtMs = nextFetchMs,
            closeSettleMarginMs = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        )
        val row2 = row.copy(
            closedEffortRatio = nextClosedEffort,
            symbolCapturedAtMs = nextFetchMs
        )
        val input2 = MlHarvestStore.buildRowInput(
            row = row2,
            batchCapturedAtMs = nextFetchMs + 2_000L,
            futuresDataPeriodUsed = "5m",
            sourceUniverseReason = "PRESET:TOP_GAINERS_24H",
            hasWsTick = true,
            wsEventTimeMs = nextFetchMs - 300L,
            markPrice = 103.5,
            indexPrice = 103.4,
            lastFundingRate = 0.0001,
            nextFundingTimeMs = null
        )!!
        assertEquals(incompleteAtFetch.closeTime, input2.closedCandle.closeTime)
        assertTrue(input2.latestClosedIsLastCandle)
        val snap2 = store.recordBatch(listOf(input2), marketContext = null)
        assertEquals(2, snap2.state.totalRowsTodayByTf["5m"])
        assertEquals(incompleteAtFetch.closeTime, snap2.state.lastBarCloseMsByKey["ACEUSDT|5m"])
    }

    @Test
    fun closeSettleMargin_andLegacyZeroSymbolTimestampFallback_behaveSafely() {
        val storeDir = tempFolder.newFolder("settle_margin_test")
        val t0 = Instant.parse("2026-12-18T19:00:00Z").toEpochMilli()
        val bar1 = candle(openTime = t0, closeTime = t0 + 299_999L)
        val bar2 = candle(openTime = t0 + 300_000L, closeTime = t0 + 599_999L)
        val klines = listOf(bar1, bar2)

        // Fetched only 1_000ms after bar2.closeTime (< CLOSE_SETTLE_MARGIN_MS = 2_000ms) -> selects bar1
        val barelyAfterCloseMs = bar2.closeTime + 1_000L
        val rowNearBoundary = sampleRow(symbol = "XRPUSDT", klines = klines).copy(
            symbolCapturedAtMs = barelyAfterCloseMs
        )
        val inputNear = MlHarvestStore.buildRowInput(
            row = rowNearBoundary,
            batchCapturedAtMs = bar2.closeTime + 10_000L,
            futuresDataPeriodUsed = "5m",
            sourceUniverseReason = "PINNED",
            hasWsTick = false,
            wsEventTimeMs = null,
            markPrice = null,
            indexPrice = null,
            lastFundingRate = null,
            nextFundingTimeMs = null
        )!!
        assertEquals(bar1.closeTime, inputNear.closedCandle.closeTime)

        // Legacy fixture with symbolCapturedAtMs = 0L falls back to batchCapturedAtMs
        val legacyRow = sampleRow(symbol = "DOGEUSDT", klines = klines).copy(symbolCapturedAtMs = 0L)
        val batchMs = bar2.closeTime + 10_000L
        val inputLegacy = MlHarvestStore.buildRowInput(
            row = legacyRow,
            batchCapturedAtMs = batchMs,
            futuresDataPeriodUsed = "5m",
            sourceUniverseReason = "PINNED",
            hasWsTick = false,
            wsEventTimeMs = null,
            markPrice = null,
            indexPrice = null,
            lastFundingRate = null,
            nextFundingTimeMs = null
        )!!
        assertEquals(batchMs, inputLegacy.capturedAtMs)
        assertEquals(bar2.closeTime, inputLegacy.closedCandle.closeTime)

        // Direct recordBatch guard also skips an unsettled candle inside the 2s settle margin
        val store = MlHarvestStore(storeDir, clockMs = { barelyAfterCloseMs })
        val unsettledDirect = rowInput(
            row = sampleRow(symbol = "SOLUSDT", klines = listOf(bar2)).copy(symbolCapturedAtMs = barelyAfterCloseMs),
            closedCandle = bar2,
            capturedAtMs = barelyAfterCloseMs
        )
        val snap = store.recordBatch(listOf(unsettledDirect), marketContext = null)
        assertTrue(snap.state.totalRowsTodayByTf.isEmpty())
    }
}
