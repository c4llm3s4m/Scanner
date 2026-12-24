package com.siam.perpradarscanner.data.ml

import com.siam.perpradarscanner.data.engine.TelemetryDerivedMetrics
import com.siam.perpradarscanner.data.model.GlobalLongShortRatioResponse
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.OpenInterestHistResponse
import com.siam.perpradarscanner.data.model.TopTraderLongShortRatioResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure-Kotlin evaluator for the exported `blend_ab_v1.json` LightGBM A+B ensemble.
 * Zero Android dependencies so JVM unit tests run without Robolectric.
 */
data class BlendAbEvaluation(
    val rawA: Double,
    val rawB: Double,
    val ecdfA: Double,
    val ecdfB: Double,
    val blendAB: Double
)

data class FundingRatePoint(
    val fundingTimeMs: Long,
    val fundingRatePct: Double
)

data class BlendAbFeatureVector(
    val featuresA: List<Double?>,
    val featuresB: List<Double?>
)

class BlendAbModel private constructor(
    val modelVersion: String,
    val schemaVersion: Int,
    val weightA: Double,
    val weightB: Double,
    val thresholdS2: Double,
    private val modelA: ParsedLgbmModel,
    private val modelB: ParsedLgbmModel
) {
    val featuresA: List<String> get() = modelA.features
    val featuresB: List<String> get() = modelB.features

    /**
     * Evaluates raw feature vectors directly against Model A + Model B and their ECDF tables.
     * Follows each split node's `missingType` (`"NaN"`, `"Zero"`, `"None"`) and `defaultLeft`
     * verbatim, matching LightGBM C++ and the Python golden-vector exporter.
     */
    fun evaluateRaw(
        featuresA: List<Double?>,
        featuresB: List<Double?>
    ): BlendAbEvaluation? {
        if (featuresA.size != modelA.features.size || featuresB.size != modelB.features.size) {
            return null
        }
        val rawA = evalModel(modelA, featuresA)
        val rawB = evalModel(modelB, featuresB)
        if (!rawA.isFinite() || !rawB.isFinite()) return null

        val ecdfA = evalEcdf(modelA.ecdfSortedTrainScores, rawA)
        val ecdfB = evalEcdf(modelB.ecdfSortedTrainScores, rawB)
        if (!ecdfA.isFinite() || !ecdfB.isFinite()) return null

        val blend = weightA * ecdfA + weightB * ecdfB
        if (!blend.isFinite()) return null

        return BlendAbEvaluation(
            rawA = rawA,
            rawB = rawB,
            ecdfA = ecdfA,
            ecdfB = ecdfB,
            blendAB = blend
        )
    }

    /**
     * Evaluates strictly closed 5m bars + causal telemetry series for live scanning.
     * Returns `null` for non-5m timeframes, insufficient contiguous closed history (<50 bars),
     * or missing/non-finite required live features.
     */
    fun evaluateLive(
        timeframe: String,
        klines: List<KlineCandle>,
        openInterestHist: List<OpenInterestHistResponse>,
        topTraderPosition: List<TopTraderLongShortRatioResponse>,
        globalLongShort: List<GlobalLongShortRatioResponse>,
        capturedAtMs: Long,
        fundingHistory: List<FundingRatePoint> = emptyList(),
        closeSettleMarginMs: Long = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
    ): Double? {
        if (!timeframe.equals("5m", ignoreCase = true)) return null
        val vector = extractFeatures5m(
            klines = klines,
            openInterestHist = openInterestHist,
            topTraderPosition = topTraderPosition,
            globalLongShort = globalLongShort,
            capturedAtMs = capturedAtMs,
            fundingHistory = fundingHistory,
            closeSettleMarginMs = closeSettleMarginMs
        ) ?: return null

        // Reject missing/non-finite required features (flat-bar rangePos/closeLoc are allowed null;
        // oi_delta_20_pct, funding_d6, and funding_z20 follow LightGBM missingValuePolicy).
        for (idx in REQUIRED_MODEL_A_INDICES) {
            if (vector.featuresA[idx]?.isFinite() != true) return null
        }
        for (idx in REQUIRED_MODEL_B_INDICES) {
            if (vector.featuresB[idx]?.isFinite() != true) return null
        }
        return evaluateRaw(vector.featuresA, vector.featuresB)?.blendAB
    }

    private sealed class TreeNode {
        data class Leaf(val value: Double) : TreeNode()
        data class Split(
            val featureIndex: Int,
            val threshold: Double,
            val defaultLeft: Boolean,
            val missingType: MissingType,
            val left: TreeNode,
            val right: TreeNode
        ) : TreeNode()
    }

    private enum class MissingType {
        NAN,
        ZERO,
        NONE
    }

    private class ParsedLgbmModel(
        val features: List<String>,
        val baseValue: Double,
        val ecdfSortedTrainScores: DoubleArray,
        val trees: List<TreeNode>
    )

    private fun evalModel(model: ParsedLgbmModel, values: List<Double?>): Double {
        var total = model.baseValue
        for (tree in model.trees) {
            total += evalTree(tree, values)
        }
        return total
    }

    private fun evalTree(root: TreeNode, values: List<Double?>): Double {
        var cur = root
        while (cur is TreeNode.Split) {
            val raw = values[cur.featureIndex]
            val isMissing = raw == null || raw.isNaN()
            val v: Double = when (cur.missingType) {
                MissingType.NAN -> {
                    if (isMissing) {
                        cur = if (cur.defaultLeft) cur.left else cur.right
                        continue
                    }
                    raw
                }
                MissingType.ZERO -> {
                    if (isMissing || raw == 0.0) {
                        cur = if (cur.defaultLeft) cur.left else cur.right
                        continue
                    }
                    raw
                }
                MissingType.NONE -> if (isMissing) 0.0 else raw
            }
            cur = if (v <= cur.threshold) cur.left else cur.right
        }
        return (cur as TreeNode.Leaf).value
    }

    @Serializable
    private data class ArtifactDto(
        val schemaVersion: Int = 1,
        val modelVersion: String = "",
        val blend: BlendConfigDto,
        val modelA: ModelBlockDto,
        val modelB: ModelBlockDto
    )

    @Serializable
    private data class BlendConfigDto(
        val weightA: Double,
        val weightB: Double,
        val thresholdS2: Double = 0.30
    )

    @Serializable
    private data class ModelBlockDto(
        val modelType: String = "",
        val features: List<String>,
        val baseValue: Double = 0.0,
        val treeCount: Int = 0,
        val ecdfKnotCount: Int = 0,
        val ecdfSortedTrainScores: List<Double>,
        val trees: List<JsonObject>
    )

    companion object {
        const val ASSET_FILE_NAME = "blend_ab_v1.json"
        const val STEP_5M_MS = 300_000L
        const val STEP_TOL_MS = 1_000L
        const val ASOF_TOLERANCE_5M_MS = 600_000L
        const val FUNDING_TOLERANCE_MS = 12L * 3_600L * 1_000L
        const val MIN_CONTIGUOUS_BARS_FOR_LIVE = 50

        val EXPECTED_FEATURES_A: List<String> = listOf(
            "sr_range_pos_20",
            "sr_range_pos_50",
            "sr_dist_to_low_20_pct",
            "sr_dist_to_high_20_pct",
            "bar_close_loc",
            "bar_body_pct",
            "bar_range_pct",
            "ret_1_pct",
            "ret_3_pct",
            "ret_6_pct",
            "norm_move",
            "range_width_20_pct"
        )

        val EXPECTED_FEATURES_B: List<String> = listOf(
            "delta_pct",
            "effort_ratio",
            "signed_effort",
            "oi_delta_pct",
            "oi_delta_20_pct",
            "long_acct_d6",
            "global_ls_d6",
            "funding_d6",
            "funding_z20"
        )

        // All non-zero-range Model A features must be finite on live evaluation.
        // Indices 0 (sr_range_pos_20), 1 (sr_range_pos_50), and 4 (bar_close_loc) may legitimately be null on flat bars.
        private val REQUIRED_MODEL_A_INDICES = intArrayOf(2, 3, 5, 6, 7, 8, 9, 10, 11)

        // Core live Model B features required non-null; oi_delta_20_pct (4), funding_d6 (7), and funding_z20 (8)
        // are allowed null per model missingValuePolicy when funding settlement history or 21 OI bars aren't available.
        private val REQUIRED_MODEL_B_INDICES = intArrayOf(0, 1, 2, 3, 5, 6)

        private val parserJson = Json { ignoreUnknownKeys = true }
        private val cacheLock = Any()

        @Volatile
        private var cachedModel: BlendAbModel? = null

        @Volatile
        private var loadAttempted: Boolean = false

        fun getOrLoadCached(openStream: () -> InputStream): BlendAbModel? {
            if (loadAttempted) return cachedModel
            synchronized(cacheLock) {
                if (loadAttempted) return cachedModel
                cachedModel = runCatching {
                    openStream().use { stream ->
                        loadFromInputStream(stream)
                    }
                }.getOrNull()
                loadAttempted = true
                return cachedModel
            }
        }

        internal fun resetCacheForTests() {
            synchronized(cacheLock) {
                cachedModel = null
                loadAttempted = false
            }
        }

        fun loadFromInputStream(stream: InputStream): BlendAbModel? = runCatching {
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            loadFromJson(text)
        }.getOrNull()

        fun loadFromJson(jsonText: String): BlendAbModel? = runCatching {
            val dto = parserJson.decodeFromString<ArtifactDto>(jsonText)
            if (!dto.blend.weightA.isFinite() || !dto.blend.weightB.isFinite()) return null
            if (!dto.blend.thresholdS2.isFinite()) return null
            val modelA = parseModelBlock(dto.modelA, EXPECTED_FEATURES_A) ?: return null
            val modelB = parseModelBlock(dto.modelB, EXPECTED_FEATURES_B) ?: return null
            BlendAbModel(
                modelVersion = dto.modelVersion,
                schemaVersion = dto.schemaVersion,
                weightA = dto.blend.weightA,
                weightB = dto.blend.weightB,
                thresholdS2 = dto.blend.thresholdS2,
                modelA = modelA,
                modelB = modelB
            )
        }.getOrNull()

        private fun parseModelBlock(
            block: ModelBlockDto,
            expectedFeatures: List<String>
        ): ParsedLgbmModel? {
            if (block.features != expectedFeatures) return null
            if (!block.baseValue.isFinite()) return null
            if (block.trees.isEmpty() || block.ecdfSortedTrainScores.size < 2) return null

            val knots = DoubleArray(block.ecdfSortedTrainScores.size)
            for (i in block.ecdfSortedTrainScores.indices) {
                val k = block.ecdfSortedTrainScores[i]
                if (!k.isFinite()) return null
                if (i > 0 && k < knots[i - 1]) return null
                knots[i] = k
            }

            val parsedTrees = ArrayList<TreeNode>(block.trees.size)
            for (treeObj in block.trees) {
                val node = parseTreeNode(treeObj, expectedFeatures.size) ?: return null
                parsedTrees.add(node)
            }

            return ParsedLgbmModel(
                features = block.features,
                baseValue = block.baseValue,
                ecdfSortedTrainScores = knots,
                trees = parsedTrees
            )
        }

        private fun parseTreeNode(obj: JsonObject, featureCount: Int): TreeNode? {
            val leafElem = obj["leafValue"]
            if (leafElem != null) {
                val leafVal = leafElem.jsonPrimitive.doubleOrNull ?: return null
                if (!leafVal.isFinite()) return null
                return TreeNode.Leaf(leafVal)
            }

            val featureIdx = obj["featureIndex"]?.jsonPrimitive?.intOrNull ?: return null
            if (featureIdx !in 0 until featureCount) return null
            val threshold = obj["threshold"]?.jsonPrimitive?.doubleOrNull ?: return null
            if (!threshold.isFinite()) return null
            val defaultLeft = obj["defaultLeft"]?.jsonPrimitive?.booleanOrNull ?: return null
            val missingType = when (obj["missingType"]?.jsonPrimitive?.content ?: "None") {
                "NaN" -> MissingType.NAN
                "Zero" -> MissingType.ZERO
                else -> MissingType.NONE
            }
            val leftObj = obj["left"]?.jsonObject ?: return null
            val rightObj = obj["right"]?.jsonObject ?: return null
            val left = parseTreeNode(leftObj, featureCount) ?: return null
            val right = parseTreeNode(rightObj, featureCount) ?: return null

            return TreeNode.Split(
                featureIndex = featureIdx,
                threshold = threshold,
                defaultLeft = defaultLeft,
                missingType = missingType,
                left = left,
                right = right
            )
        }

        /**
         * Linearly interpolated ECDF mapped to [-0.5, +0.5], matching Python `eval_json_ecdf`
         * verbatim including duplicate/flat knot plateaus.
         */
        internal fun evalEcdf(sortedKnots: DoubleArray, rawScore: Double): Double {
            val m = sortedKnots.size
            if (m < 2) return 0.0
            if (rawScore < sortedKnots[0]) return -0.5
            if (rawScore == sortedKnots[0]) {
                return ((bisectRight(sortedKnots, rawScore) - 1).toDouble() / (m - 1).toDouble()) - 0.5
            }
            if (rawScore >= sortedKnots[m - 1]) return 0.5

            val hi = bisectRight(sortedKnots, rawScore)
            val lo = hi - 1
            val loVal = sortedKnots[lo]
            val hiVal = sortedKnots[hi]
            val frac = if (hiVal <= loVal) 0.0 else (rawScore - loVal) / (hiVal - loVal)
            return ((lo.toDouble() + frac) / (m - 1).toDouble()) - 0.5
        }

        private fun bisectRight(sorted: DoubleArray, value: Double): Int {
            var lo = 0
            var hi = sorted.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (sorted[mid] <= value) {
                    lo = mid + 1
                } else {
                    hi = mid
                }
            }
            return lo
        }

        /**
         * Computes the exact 12 Model A + 9 Model B features from strictly closed 5m candles
         * (`closeTime <= capturedAtMs - closeSettleMarginMs`), matching `paz_ablation_backfill.py`
         * and `backfill_binance_5m.py` verbatim.
         *
         * Note parity difference vs Phase 1 `TelemetryDerivedMetrics.srDistToLow20Pct`:
         * - `blend_ab_v1` `sr_dist_to_low_20_pct` divides by `close`: `((close - minLow20) / close) * 100.0`
         * - `blend_ab_v1` `effort_ratio` uses 20-bar inclusive quote-volume median.
         */
        fun extractFeatures5m(
            klines: List<KlineCandle>,
            openInterestHist: List<OpenInterestHistResponse>,
            topTraderPosition: List<TopTraderLongShortRatioResponse>,
            globalLongShort: List<GlobalLongShortRatioResponse>,
            capturedAtMs: Long,
            fundingHistory: List<FundingRatePoint> = emptyList(),
            closeSettleMarginMs: Long = TelemetryDerivedMetrics.CLOSE_SETTLE_MARGIN_MS
        ): BlendAbFeatureVector? {
            if (klines.isEmpty()) return null
            val cutoffMs = capturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)

            // Deduplicate by closeTime (keep last) and sort ascending, matching backfill_binance_5m.py
            val deduped = LinkedHashMap<Long, KlineCandle>()
            for (k in klines) {
                if (k.closeTime <= cutoffMs && k.closeTime > 0L) {
                    deduped[k.closeTime] = k
                }
            }
            if (deduped.size < MIN_CONTIGUOUS_BARS_FOR_LIVE) return null
            val closed = deduped.values.sortedBy { it.closeTime }
            if (!isValidBar(closed.last())) return null

            // Trailing contiguous 5m segment ending at the latest closed bar
            var segStart = closed.size - 1
            while (segStart > 0) {
                val cur = closed[segStart]
                val prev = closed[segStart - 1]
                val diff = cur.closeTime - prev.closeTime
                if (isValidBar(prev) && abs(diff - STEP_5M_MS) <= STEP_TOL_MS) {
                    segStart--
                } else {
                    break
                }
            }
            val seg = closed.subList(segStart, closed.size)
            val n = seg.size
            if (n < MIN_CONTIGUOUS_BARS_FOR_LIVE) return null

            val last = seg[n - 1]
            val hlSpan = last.high - last.low
            val barCloseLoc = if (hlSpan.isFinite() && hlSpan > 0.0) {
                ((last.close - last.low) / hlSpan).finiteOrNull()
            } else {
                null
            }
            val barBodyPct = if (last.open.isFinite() && last.open > 0.0) {
                (((last.close - last.open) / last.open) * 100.0).finiteOrNull()
            } else {
                null
            }
            val barRangePct = if (last.open.isFinite() && last.open > 0.0) {
                ((hlSpan / last.open) * 100.0).finiteOrNull()
            } else {
                null
            }

            // 20-bar inclusive window for S/R geometry, mean bar_range_pct, and median quoteVolume
            var minLow20 = Double.POSITIVE_INFINITY
            var maxHigh20 = Double.NEGATIVE_INFINITY
            var rangeSum20 = 0.0
            var allRange20Valid = true
            val qvol20 = DoubleArray(20)
            var allQvol20Valid = true
            val w20Start = n - 20
            for (i in 0 until 20) {
                val k = seg[w20Start + i]
                if (k.low < minLow20) minLow20 = k.low
                if (k.high > maxHigh20) maxHigh20 = k.high
                val br = if (k.open.isFinite() && k.open > 0.0) {
                    ((k.high - k.low) / k.open) * 100.0
                } else {
                    Double.NaN
                }
                if (br.isFinite()) {
                    rangeSum20 += br
                } else {
                    allRange20Valid = false
                }
                if (k.quoteVolume.isFinite()) {
                    qvol20[i] = k.quoteVolume
                } else {
                    allQvol20Valid = false
                }
            }

            val denom20 = maxHigh20 - minLow20
            val srRangePos20 = if (denom20.isFinite() && denom20 > 0.0) {
                ((last.close - minLow20) / denom20).finiteOrNull()
            } else {
                null
            }
            val srDistToLow20Pct = (((last.close - minLow20) / last.close) * 100.0).finiteOrNull()
            val srDistToHigh20Pct = (((maxHigh20 - last.close) / last.close) * 100.0).finiteOrNull()
            val rangeWidth20Pct = ((denom20 / last.close) * 100.0).finiteOrNull()

            // 50-bar inclusive window for sr_range_pos_50
            var minLow50 = Double.POSITIVE_INFINITY
            var maxHigh50 = Double.NEGATIVE_INFINITY
            for (i in (n - 50) until n) {
                val k = seg[i]
                if (k.low < minLow50) minLow50 = k.low
                if (k.high > maxHigh50) maxHigh50 = k.high
            }
            val denom50 = maxHigh50 - minLow50
            val srRangePos50 = if (denom50.isFinite() && denom50 > 0.0) {
                ((last.close - minLow50) / denom50).finiteOrNull()
            } else {
                null
            }

            // Close-to-close returns (contiguous 5m segment)
            val ret1Pct = (((last.close / seg[n - 2].close) - 1.0) * 100.0).finiteOrNull()
            val ret3Pct = (((last.close / seg[n - 4].close) - 1.0) * 100.0).finiteOrNull()
            val ret6Pct = (((last.close / seg[n - 7].close) - 1.0) * 100.0).finiteOrNull()
            val yard20 = if (allRange20Valid) (rangeSum20 / 20.0).finiteOrNull() else null
            val normMove = if (ret1Pct != null && yard20 != null) {
                (ret1Pct / maxOf(yard20, 1e-6)).finiteOrNull()
            } else {
                null
            }

            // Model B: single-bar quote delta & 20-bar inclusive median quote effort
            val deltaPct = if (last.quoteVolume.isFinite() && last.quoteVolume > 0.0 && last.takerBuyQuoteVolume.isFinite()) {
                (((2.0 * last.takerBuyQuoteVolume - last.quoteVolume) / last.quoteVolume) * 100.0).finiteOrNull()
            } else {
                null
            }
            val qmed20 = if (allQvol20Valid) median(qvol20) else null
            val effortRatio = if (qmed20 != null && qmed20 > 0.0 && last.quoteVolume.isFinite()) {
                (last.quoteVolume / qmed20).finiteOrNull()
            } else {
                null
            }
            val signedEffort = if (effortRatio != null && deltaPct != null) {
                (effortRatio * (deltaPct / 100.0)).finiteOrNull()
            } else {
                null
            }

            // Backward as-of aligned series
            val oiSeries = prepareTimedSeries(openInterestHist) { p ->
                if (p.timestamp > 0L) p.timestamp to p.sumOpenInterest.toDoubleOrNull()?.takeIf { it.isFinite() } else null
            }
            val oiCur = asofBackward(oiSeries, seg[n - 1].closeTime, ASOF_TOLERANCE_5M_MS)
            val oiPrev1 = asofBackward(oiSeries, seg[n - 2].closeTime, ASOF_TOLERANCE_5M_MS)
            val oiPrev20 = asofBackward(oiSeries, seg[n - 21].closeTime, ASOF_TOLERANCE_5M_MS)
            val oiDeltaPct = if (oiCur != null && oiPrev1 != null && oiPrev1 > 0.0) {
                (((oiCur / oiPrev1) - 1.0) * 100.0).finiteOrNull()
            } else {
                null
            }
            val oiDelta20Pct = if (oiCur != null && oiPrev20 != null && oiPrev20 > 0.0) {
                (((oiCur / oiPrev20) - 1.0) * 100.0).finiteOrNull()
            } else {
                null
            }

            val topLongSeries = prepareTimedSeries(topTraderPosition) { p ->
                val rawLong = p.longAccount ?: p.longPosition
                if (p.timestamp > 0L) p.timestamp to rawLong?.toDoubleOrNull()?.takeIf { it.isFinite() } else null
            }
            val laCur = asofBackward(topLongSeries, seg[n - 1].closeTime, ASOF_TOLERANCE_5M_MS)
            val laPrev6 = asofBackward(topLongSeries, seg[n - 7].closeTime, ASOF_TOLERANCE_5M_MS)
            val longAcctD6 = if (laCur != null && laPrev6 != null) (laCur - laPrev6).finiteOrNull() else null

            val globalLsSeries = prepareTimedSeries(globalLongShort) { p ->
                if (p.timestamp > 0L) p.timestamp to p.longShortRatio.toDoubleOrNull()?.takeIf { it.isFinite() } else null
            }
            val glCur = asofBackward(globalLsSeries, seg[n - 1].closeTime, ASOF_TOLERANCE_5M_MS)
            val glPrev6 = asofBackward(globalLsSeries, seg[n - 7].closeTime, ASOF_TOLERANCE_5M_MS)
            val globalLsD6 = if (glCur != null && glPrev6 != null) (glCur - glPrev6).finiteOrNull() else null

            val fundingSeries = prepareTimedSeries(fundingHistory) { p ->
                if (p.fundingTimeMs > 0L) p.fundingTimeMs to p.fundingRatePct.takeIf { it.isFinite() } else null
            }
            val fnCur = asofBackward(fundingSeries, seg[n - 1].closeTime, FUNDING_TOLERANCE_MS)
            val fnPrev6 = asofBackward(fundingSeries, seg[n - 7].closeTime, FUNDING_TOLERANCE_MS)
            val fundingD6 = if (fnCur != null && fnPrev6 != null) (fnCur - fnPrev6).finiteOrNull() else null

            val fundingZ20: Double? = if (fnCur != null && fundingSeries.isNotEmpty()) {
                var count = 0
                var sum = 0.0
                val vals = DoubleArray(20)
                for (i in (n - 20) until n) {
                    val fv = asofBackward(fundingSeries, seg[i].closeTime, FUNDING_TOLERANCE_MS)
                    if (fv != null && fv.isFinite()) {
                        vals[count] = fv
                        sum += fv
                        count++
                    }
                }
                if (count >= 10) {
                    val mean = sum / count.toDouble()
                    var sqSum = 0.0
                    for (i in 0 until count) {
                        val d = vals[i] - mean
                        sqSum += d * d
                    }
                    val std = sqrt(sqSum / count.toDouble())
                    if (std.isFinite() && std > 1e-12) ((fnCur - mean) / std).finiteOrNull() else null
                } else {
                    null
                }
            } else {
                null
            }

            return BlendAbFeatureVector(
                featuresA = listOf(
                    srRangePos20,
                    srRangePos50,
                    srDistToLow20Pct,
                    srDistToHigh20Pct,
                    barCloseLoc,
                    barBodyPct,
                    barRangePct,
                    ret1Pct,
                    ret3Pct,
                    ret6Pct,
                    normMove,
                    rangeWidth20Pct
                ),
                featuresB = listOf(
                    deltaPct,
                    effortRatio,
                    signedEffort,
                    oiDeltaPct,
                    oiDelta20Pct,
                    longAcctD6,
                    globalLsD6,
                    fundingD6,
                    fundingZ20
                )
            )
        }

        private fun isValidBar(k: KlineCandle): Boolean =
            k.closeTime > 0L &&
                k.high.isFinite() &&
                k.low.isFinite() &&
                k.close.isFinite() &&
                k.close > 0.0

        private fun median(values: DoubleArray): Double? {
            if (values.isEmpty()) return null
            val sorted = values.copyOf()
            sorted.sort()
            val mid = sorted.size ushr 1
            return if (sorted.size % 2 == 1) {
                sorted[mid].finiteOrNull()
            } else {
                ((sorted[mid - 1] + sorted[mid]) / 2.0).finiteOrNull()
            }
        }

        private data class TimedValue(val timestampMs: Long, val value: Double?)

        private fun <T> prepareTimedSeries(
            raw: List<T>,
            extractor: (T) -> Pair<Long, Double?>?
        ): List<TimedValue> {
            if (raw.isEmpty()) return emptyList()
            val dedup = LinkedHashMap<Long, Double?>()
            for (item in raw) {
                val pair = extractor(item) ?: continue
                dedup[pair.first] = pair.second
            }
            if (dedup.isEmpty()) return emptyList()
            return dedup.entries
                .map { TimedValue(it.key, it.value) }
                .sortedBy { it.timestampMs }
        }

        private fun asofBackward(
            sorted: List<TimedValue>,
            targetTsMs: Long,
            toleranceMs: Long
        ): Double? {
            if (sorted.isEmpty()) return null
            var lo = 0
            var hi = sorted.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (sorted[mid].timestampMs <= targetTsMs) {
                    lo = mid + 1
                } else {
                    hi = mid
                }
            }
            val idx = lo - 1
            if (idx < 0) return null
            val candidate = sorted[idx]
            if (targetTsMs - candidate.timestampMs > toleranceMs) return null
            return candidate.value?.takeIf { it.isFinite() }
        }

        private fun Double.finiteOrNull(): Double? = if (this.isFinite()) this else null
    }
}
