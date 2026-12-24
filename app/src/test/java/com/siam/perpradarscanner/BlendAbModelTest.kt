package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.ml.BlendAbModel
import com.siam.perpradarscanner.data.ml.FundingRatePoint
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.Card3SmpeState
import com.siam.perpradarscanner.data.model.Card6OiFlowRegimeState
import com.siam.perpradarscanner.data.model.Card7OrderFlowRegimeState
import com.siam.perpradarscanner.data.model.Card8FlowConsensusState
import com.siam.perpradarscanner.data.model.CleanGateChecklist
import com.siam.perpradarscanner.data.model.GlobalLongShortRatioResponse
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.TopTraderLongShortRatioResponse
import com.siam.perpradarscanner.data.model.ValtVolatilityState
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.RuleEvaluator
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryExtractor
import com.siam.perpradarscanner.data.rule.TelemetryRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.abs

class BlendAbModelTest {

    @Serializable
    private data class GoldenFile(
        val schemaVersion: Int,
        val modelVersion: String,
        val vectorCount: Int,
        val vectors: List<GoldenVector>
    )

    @Serializable
    private data class GoldenVector(
        val id: Int,
        val category: String,
        val source: String,
        val featuresA: List<Double?>,
        val featuresB: List<Double?>,
        val rawA: Double,
        val rawB: Double,
        val ecdfA: Double,
        val ecdfB: Double,
        val blendAB: Double
    )

    private val json = Json { ignoreUnknownKeys = true }

    private fun loadModelAsset(): BlendAbModel {
        val candidates = listOf(
            File("src/main/assets/${BlendAbModel.ASSET_FILE_NAME}"),
            File("app/src/main/assets/${BlendAbModel.ASSET_FILE_NAME}")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Missing asset ${BlendAbModel.ASSET_FILE_NAME} in ${candidates.map { it.path }}")
        return file.inputStream().use { BlendAbModel.loadFromInputStream(it) }
            ?: error("Failed to parse ${file.path}")
    }

    private fun loadGoldenVectors(): GoldenFile {
        val stream = javaClass.classLoader?.getResourceAsStream("blend_ab_golden_vectors.json")
            ?: error("Missing test resource blend_ab_golden_vectors.json")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return json.decodeFromString(text)
    }

    private fun sampleRow(pazBlendAb: Double?): ScannerRowState = ScannerRowState(
        symbol = "BTCUSDT",
        timeframe = "5m",
        livePrice = 65_000.0,
        activeCandleOpen = 64_900.0,
        priceChange24hPct = 1.5,
        quoteVolume24h = 500_000_000.0,
        isPinned = false,
        card3 = Card3SmpeState(),
        card6 = Card6OiFlowRegimeState(),
        card7 = Card7OrderFlowRegimeState(),
        card8 = Card8FlowConsensusState(),
        valtState = ValtVolatilityState(),
        confirmedStage = "EARLY BULL",
        confirmedBearSubStage = BearSubStage.NONE,
        pendingStage = null,
        pendingBearSubStage = null,
        pendingCount = 0,
        warningFlags = emptyList(),
        isChoppy = false,
        cleanBullChecklist = CleanGateChecklist(),
        cleanBearChecklist = CleanGateChecklist(),
        isNearEarlyBull = false,
        pazBlendAb = pazBlendAb,
        updatedAtMs = 1_000L
    )

    private fun buildSynthetic5mKlines(count: Int, startOpenMs: Long = 1_700_000_100_000L): List<KlineCandle> =
        (0 until count).map { idx ->
            val openTime = startOpenMs + idx * BlendAbModel.STEP_5M_MS
            val closeTime = openTime + BlendAbModel.STEP_5M_MS - 1L
            val base = 100.0 + idx * 0.5
            val qvol = 1000.0 + (idx % 5) * 200.0
            KlineCandle(
                openTime = openTime,
                open = base,
                high = base + 2.0,
                low = base - 1.0,
                close = base + 1.0,
                volume = qvol / base,
                closeTime = closeTime,
                quoteVolume = qvol,
                trades = 100L,
                takerBuyBaseVolume = (qvol * 0.6) / base,
                takerBuyQuoteVolume = qvol * 0.6
            )
        }

    @Test
    fun goldenVectors_matchPythonWithinTolerance() {
        val model = loadModelAsset()
        val golden = loadGoldenVectors()
        assertEquals("blend_ab_v1", model.modelVersion)
        assertEquals(20, golden.vectorCount)
        assertEquals(20, golden.vectors.size)

        var maxRawA = 0.0
        var maxRawB = 0.0
        var maxEcdfA = 0.0
        var maxEcdfB = 0.0
        var maxBlend = 0.0

        val tolerance = 1e-4
        for (vec in golden.vectors) {
            val actual = model.evaluateRaw(vec.featuresA, vec.featuresB)
            assertNotNull("Vector #${vec.id} (${vec.category}) returned null", actual)
            actual!!

            val errRawA = abs(actual.rawA - vec.rawA)
            val errRawB = abs(actual.rawB - vec.rawB)
            val errEcdfA = abs(actual.ecdfA - vec.ecdfA)
            val errEcdfB = abs(actual.ecdfB - vec.ecdfB)
            val errBlend = abs(actual.blendAB - vec.blendAB)

            maxRawA = maxOf(maxRawA, errRawA)
            maxRawB = maxOf(maxRawB, errRawB)
            maxEcdfA = maxOf(maxEcdfA, errEcdfA)
            maxEcdfB = maxOf(maxEcdfB, errEcdfB)
            maxBlend = maxOf(maxBlend, errBlend)

            assertTrue("Vector #${vec.id} rawA diff=$errRawA", errRawA <= tolerance)
            assertTrue("Vector #${vec.id} rawB diff=$errRawB", errRawB <= tolerance)
            assertTrue("Vector #${vec.id} ecdfA diff=$errEcdfA", errEcdfA <= tolerance)
            assertTrue("Vector #${vec.id} ecdfB diff=$errEcdfB", errEcdfB <= tolerance)
            assertTrue("Vector #${vec.id} blendAB diff=$errBlend", errBlend <= tolerance)
        }

        println(
            "GOLDEN_MAX_DIFF rawA=$maxRawA rawB=$maxRawB ecdfA=$maxEcdfA ecdfB=$maxEcdfB blendAB=$maxBlend"
        )
        assertTrue(maxBlend <= 1e-12)
    }

    @Test
    fun missingPolicyAndBadAsset_handledSafely() {
        BlendAbModel.resetCacheForTests()
        val missing = BlendAbModel.getOrLoadCached {
            ByteArrayInputStream("{not valid json".toByteArray(Charsets.UTF_8))
        }
        assertNull(missing)
        BlendAbModel.resetCacheForTests()

        val model = loadModelAsset()
        // Wrong vector length -> null
        assertNull(model.evaluateRaw(emptyList(), emptyList()))
        assertNull(model.evaluateRaw(List(11) { 0.0 }, List(9) { 0.0 }))

        // Minimal synthetic model covering missingType "NaN", "Zero", and "None" with defaultLeft
        val featuresAJson = BlendAbModel.EXPECTED_FEATURES_A.joinToString(",") { "\"$it\"" }
        val featuresBJson = BlendAbModel.EXPECTED_FEATURES_B.joinToString(",") { "\"$it\"" }
        val syntheticJson = """
            {
              "schemaVersion": 1,
              "modelVersion": "synthetic_missing_test",
              "blend": { "weightA": 1.0, "weightB": 0.0, "thresholdS2": 0.3 },
              "modelA": {
                "modelType": "lightgbm_gbdt_regression",
                "features": [$featuresAJson],
                "baseValue": 0.0,
                "treeCount": 1,
                "ecdfKnotCount": 3,
                "ecdfSortedTrainScores": [0.0, 10.0, 20.0],
                "trees": [
                  {
                    "featureIndex": 0,
                    "threshold": 0.5,
                    "defaultLeft": false,
                    "missingType": "NaN",
                    "left": {
                      "featureIndex": 1,
                      "threshold": 0.5,
                      "defaultLeft": true,
                      "missingType": "Zero",
                      "left": { "leafValue": 0.0 },
                      "right": { "leafValue": 10.0 }
                    },
                    "right": {
                      "featureIndex": 2,
                      "threshold": 0.5,
                      "defaultLeft": false,
                      "missingType": "None",
                      "left": { "leafValue": 15.0 },
                      "right": { "leafValue": 20.0 }
                    }
                  }
                ]
              },
              "modelB": {
                "modelType": "lightgbm_gbdt_regression",
                "features": [$featuresBJson],
                "baseValue": 0.0,
                "treeCount": 1,
                "ecdfKnotCount": 2,
                "ecdfSortedTrainScores": [0.0, 1.0],
                "trees": [ { "leafValue": 0.0 } ]
              }
            }
        """.trimIndent()
        val syn = BlendAbModel.loadFromJson(syntheticJson)
        assertNotNull(syn)
        syn!!

        val fB = List<Double?>(9) { 0.0 }
        // NaN on feat[0] with defaultLeft=false -> right; null on feat[2] missingType="None" -> 0.0 <= 0.5 -> left (15.0)
        assertEquals(15.0, syn.evaluateRaw(listOf(null, 1.0, null, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), fB)!!.rawA, 1e-12)
        // NaN on feat[0] -> right; feat[2]=0.8 > 0.5 -> right (20.0)
        assertEquals(20.0, syn.evaluateRaw(listOf(Double.NaN, 1.0, 0.8, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), fB)!!.rawA, 1e-12)
        // feat[0]=0.2 <= 0.5 -> left; feat[1]=0.0 with missingType="Zero" & defaultLeft=true -> left (0.0)
        assertEquals(0.0, syn.evaluateRaw(listOf(0.2, 0.0, 0.8, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), fB)!!.rawA, 1e-12)
        // feat[0]=0.2 <= 0.5 -> left; feat[1]=0.8 > 0.5 -> right (10.0)
        assertEquals(10.0, syn.evaluateRaw(listOf(0.2, 0.8, 0.8, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), fB)!!.rawA, 1e-12)
    }

    @Test
    fun extractFeaturesAndEvaluateLive_enforceClosedBarsAndGuards() {
        val model = loadModelAsset()
        val klines55 = buildSynthetic5mKlines(count = 55)
        // 54 closed bars, 55th bar still open at capturedAtMs
        val lastClosed = klines55[53]
        val capturedAtMs = lastClosed.closeTime + 5_000L

        val oiHist = klines55.mapIndexed { idx, k ->
            OpenInterestHistResponse(
                symbol = "BTCUSDT",
                sumOpenInterest = (1_000.0 + idx * 10.0).toString(),
                timestamp = k.openTime
            )
        }
        val topPos = klines55.mapIndexed { idx, k ->
            TopTraderLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = "1.2",
                longAccount = (0.50 + idx * 0.001).toString(),
                timestamp = k.openTime
            )
        }
        val globalLs = klines55.mapIndexed { idx, k ->
            GlobalLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = (1.0 + idx * 0.01).toString(),
                timestamp = k.openTime
            )
        }

        // Open forming candle with extreme close must be ignored completely
        val spiked = klines55.dropLast(1) + klines55.last().copy(
            high = 999_999.0,
            close = 999_999.0,
            quoteVolume = 999_999_999.0
        )
        val vecClean = BlendAbModel.extractFeatures5m(
            klines = klines55,
            openInterestHist = oiHist,
            topTraderPosition = topPos,
            globalLongShort = globalLs,
            capturedAtMs = capturedAtMs
        )
        val vecSpiked = BlendAbModel.extractFeatures5m(
            klines = spiked,
            openInterestHist = oiHist,
            topTraderPosition = topPos,
            globalLongShort = globalLs,
            capturedAtMs = capturedAtMs
        )
        assertNotNull(vecClean)
        assertEquals(vecClean, vecSpiked)

        // Verify Python parity for sr_dist_to_low_20_pct (divides by close, not minLow20)
        val w20 = klines55.subList(34, 54)
        val minLow20 = w20.minOf { it.low }
        val expectedDistLow = ((lastClosed.close - minLow20) / lastClosed.close) * 100.0
        assertEquals(expectedDistLow, vecClean!!.featuresA[2]!!, 1e-12)

        // Verify funding_d6 & funding_z20 remain null when fundingHistory is empty (never silently 0.0)
        assertNull(vecClean.featuresB[7])
        assertNull(vecClean.featuresB[8])

        // Non-5m timeframe -> null
        assertNull(model.evaluateLive("15m", klines55, oiHist, topPos, globalLs, capturedAtMs))

        // Insufficient closed bars (only 49 closed + 1 open = 50 total) -> null
        assertNull(
            model.evaluateLive("5m", klines55.take(50), oiHist, topPos, globalLs, klines55[48].closeTime + 5_000L)
        )

        // Missing OI / positioning data -> null (prevents all-null artifact scoring +0.497)
        assertNull(model.evaluateLive("5m", klines55, emptyList(), topPos, globalLs, capturedAtMs))
        assertNull(model.evaluateLive("5m", klines55, oiHist, emptyList(), globalLs, capturedAtMs))
        assertNull(model.evaluateLive("5m", klines55, oiHist, topPos, emptyList(), capturedAtMs))

        // Complete live 5m input scores cleanly and matches evaluateRaw
        val liveScore = model.evaluateLive("5m", klines55, oiHist, topPos, globalLs, capturedAtMs)
        assertNotNull(liveScore)
        assertEquals(model.evaluateRaw(vecClean.featuresA, vecClean.featuresB)!!.blendAB, liveScore!!, 1e-12)

        // Optional funding history populates funding_d6 and funding_z20 verbatim
        val fundingHist = klines55.mapIndexed { idx, k ->
            FundingRatePoint(
                fundingTimeMs = k.openTime,
                fundingRatePct = if (idx < 48) 0.01 else 0.03
            )
        }
        val vecWithFunding = BlendAbModel.extractFeatures5m(
            klines = klines55,
            openInterestHist = oiHist,
            topTraderPosition = topPos,
            globalLongShort = globalLs,
            capturedAtMs = capturedAtMs,
            fundingHistory = fundingHist
        )!!
        assertEquals(0.02, vecWithFunding.featuresB[7]!!, 1e-12)
        assertNotNull(vecWithFunding.featuresB[8])
    }

    @Test
    fun evaluateLive_supportsBinanceLongPositionFieldAndRejectsBothMissing() {
        val model = loadModelAsset()
        val klines55 = buildSynthetic5mKlines(count = 55)
        val capturedAtMs = klines55[53].closeTime + 5_000L

        val oiHist = klines55.mapIndexed { idx, k ->
            OpenInterestHistResponse(
                symbol = "BTCUSDT",
                sumOpenInterest = (1_000.0 + idx * 10.0).toString(),
                timestamp = k.openTime
            )
        }
        val globalLs = klines55.mapIndexed { idx, k ->
            GlobalLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = (1.0 + idx * 0.01).toString(),
                timestamp = k.openTime
            )
        }
        // Real Binance /futures/data/topLongShortPositionRatio returns longPosition/shortPosition (longAccount == null)
        val topPosBinance = klines55.mapIndexed { idx, k ->
            TopTraderLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = "1.2",
                longAccount = null,
                longPosition = (0.50 + idx * 0.001).toString(),
                shortPosition = (0.50 - idx * 0.001).toString(),
                timestamp = k.openTime
            )
        }
        val topPosLegacyAccount = klines55.mapIndexed { idx, k ->
            TopTraderLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = "1.2",
                longAccount = (0.50 + idx * 0.001).toString(),
                longPosition = null,
                timestamp = k.openTime
            )
        }
        val topPosMissingBoth = klines55.map { k ->
            TopTraderLongShortRatioResponse(
                symbol = "BTCUSDT",
                longShortRatio = "1.2",
                longAccount = null,
                longPosition = null,
                timestamp = k.openTime
            )
        }

        val scoreFromPosition = model.evaluateLive("5m", klines55, oiHist, topPosBinance, globalLs, capturedAtMs)
        val scoreFromAccount = model.evaluateLive("5m", klines55, oiHist, topPosLegacyAccount, globalLs, capturedAtMs)
        assertNotNull(scoreFromPosition)
        assertNotNull(scoreFromAccount)
        assertEquals(scoreFromAccount!!, scoreFromPosition!!, 1e-12)

        // When both longAccount and longPosition are null, keep missing (never silently coerce to 0.5)
        assertNull(model.evaluateLive("5m", klines55, oiHist, topPosMissingBoth, globalLs, capturedAtMs))
    }

    @Test
    fun ruleJsonAndEvaluator_supportPazBlendAbWithNullSafety() {
        val rulesJson = """
            [
              {
                "id": "paz_s2_long_5m",
                "name": "PAZ S2 Long",
                "enabled": true,
                "timeframeFilter": "5m",
                "cooldownScans": 3,
                "conditions": {
                  "all": [
                    { "type": "numeric", "field": "PAZ_BLEND_AB", "op": "GTE", "value": 0.30 }
                  ]
                },
                "actions": [
                  { "type": "tag_event", "tag": "S2_BLEND", "trackOutcomeMinutes": 120 }
                ]
              }
            ]
        """.trimIndent()
        val parsedRule = RuleJson.decodeRules(rulesJson).single()
        val evaluator = RuleEvaluator()

        assertEquals("PAZ Blend A+B", NumericField.PAZ_BLEND_AB.label)
        assertEquals(0.35, TelemetryExtractor.readNumeric(sampleRow(0.35), NumericField.PAZ_BLEND_AB), 1e-12)
        assertTrue(evaluator.evaluate(parsedRule, listOf(sampleRow(0.30))).matched)
        assertFalse(evaluator.evaluate(parsedRule, listOf(sampleRow(0.299))).matched)

        // Null / NaN / Infinity never crash and always return false across numeric operators
        for (badVal in listOf(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val row = sampleRow(badVal)
            assertFalse(evaluator.evaluate(parsedRule, listOf(row)).matched)
            for (op in listOf(NumericOp.GT, NumericOp.GTE, NumericOp.LT, NumericOp.LTE, NumericOp.EQ)) {
                val r = TelemetryRule(
                    id = "null-${op.name}",
                    name = "Null check",
                    conditions = ConditionGroup(all = listOf(NumericCondition(NumericField.PAZ_BLEND_AB, op, 0.5))),
                    actions = listOf(TagEventAction(tag = "X"))
                )
                assertFalse(evaluator.evaluate(r, listOf(row)).matched)
            }
        }
    }
}
