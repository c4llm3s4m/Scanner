package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
enum class NumericOp {
    GT,
    GTE,
    LT,
    LTE,
    EQ,
    DELTA_GTE,
    DELTA_LTE
}

@Serializable
enum class EnumOp {
    EQ,
    NEQ,
    BECAME,
    CHANGED_FROM_TO
}

@Serializable
enum class BooleanOp {
    IS,
    BECAME
}

@Serializable
sealed interface RuleCondition

@Serializable
@SerialName("numeric")
data class NumericCondition(
    val field: NumericField,
    val op: NumericOp,
    val value: Double,
    val lookbackScans: Int = 0
) : RuleCondition

@Serializable
@SerialName("enum")
data class EnumCondition(
    val field: EnumField,
    val op: EnumOp,
    val value: String,
    val fromValue: String? = null,
    val lookbackScans: Int = 1
) : RuleCondition

@Serializable
@SerialName("boolean")
data class BooleanCondition(
    val field: BooleanField,
    val op: BooleanOp,
    val value: Boolean,
    val lookbackScans: Int = 1
) : RuleCondition

@Serializable
data class ConditionGroup(
    val all: List<RuleCondition> = emptyList(),
    val any: List<RuleCondition> = emptyList()
)

@Serializable
sealed interface RuleAction

@Serializable
@SerialName("alert")
data class AlertAction(
    val title: String,
    val priority: String = "NORMAL"
) : RuleAction

@Serializable
@SerialName("record_event")
data class RecordEventAction(
    val tag: String,
    val includeHistoryScans: Int = 10,
    val preTriggerScans: Int? = null,
    val postTriggerScans: Int? = null
) : RuleAction

@Serializable
@SerialName("tag_event")
data class TagEventAction(
    val tag: String,
    val trackOutcomeMinutes: Int = 30,
    val postTriggerScans: Int? = null
) : RuleAction

@Serializable
private data class PaperBotActionSurrogate(
    val side: String = "LONG",
    val maxLeverage: Int = 3,
    val stopLossPct: Double = 1.5,
    val takeProfitPct: Double = 3.0,
    val positionRiskPct: Double = PaperBotAction.MAX_POSITION_RISK_PCT,
    val isolatedMarginOnly: Boolean = true,
    @SerialName("exitOnContradictoryFlags")
    val exitOnContradictoryFlags: Boolean = true,
    @SerialName("exitConditions")
    val exitConditions: ConditionGroup? = null,
    @SerialName("invalidationThreshold")
    val invalidationThreshold: Int = PaperBotAction.DEFAULT_INVALIDATION_THRESHOLD,
    @SerialName("invalidationConfirmationScans")
    val invalidationConfirmationScans: Int = PaperBotAction.DEFAULT_INVALIDATION_CONFIRMATION_SCANS,
    @SerialName("maxDcaEntries")
    val maxDcaEntries: Int = PaperBotAction.DEFAULT_MAX_DCA_ENTRIES,
    @SerialName("minDcaStepPct")
    val minDcaStepPct: Double = PaperBotAction.DEFAULT_MIN_DCA_STEP_PCT,
    @SerialName("dcaRiskPct")
    val dcaRiskPct: Double = PaperBotAction.DEFAULT_DCA_RISK_PCT,
    @SerialName("maxHoldMinutes")
    val maxHoldMinutes: Int? = null
)

object PaperBotActionSerializer : KSerializer<PaperBotAction> {
    override val descriptor: SerialDescriptor =
        SerialDescriptor("paper_bot", PaperBotActionSurrogate.serializer().descriptor)

    override fun serialize(encoder: Encoder, value: PaperBotAction) {
        val surrogate = PaperBotActionSurrogate(
            side = value.side,
            maxLeverage = value.maxLeverage,
            stopLossPct = value.stopLossPct,
            takeProfitPct = value.takeProfitPct,
            positionRiskPct = value.positionRiskPct,
            isolatedMarginOnly = value.isolatedMarginOnly,
            exitOnContradictoryFlags = value.exitOnContradictoryFlags,
            exitConditions = value.exitConditions,
            invalidationThreshold = value.invalidationThreshold,
            invalidationConfirmationScans = value.invalidationConfirmationScans,
            maxDcaEntries = value.maxDcaEntries,
            minDcaStepPct = value.minDcaStepPct,
            dcaRiskPct = value.dcaRiskPct,
            maxHoldMinutes = value.maxHoldMinutes
        )
        encoder.encodeSerializableValue(PaperBotActionSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): PaperBotAction {
        val surrogate = decoder.decodeSerializableValue(PaperBotActionSurrogate.serializer())
        return PaperBotAction(
            side = surrogate.side,
            maxLeverage = surrogate.maxLeverage,
            stopLossPct = surrogate.stopLossPct,
            takeProfitPct = surrogate.takeProfitPct,
            positionRiskPct = surrogate.positionRiskPct,
            exitOnContradictoryFlags = surrogate.exitOnContradictoryFlags,
            exitConditions = surrogate.exitConditions,
            invalidationThreshold = surrogate.invalidationThreshold,
            invalidationConfirmationScans = surrogate.invalidationConfirmationScans,
            maxDcaEntries = surrogate.maxDcaEntries,
            minDcaStepPct = surrogate.minDcaStepPct,
            dcaRiskPct = surrogate.dcaRiskPct,
            maxHoldMinutes = surrogate.maxHoldMinutes
        )
    }
}

@Serializable(with = PaperBotActionSerializer::class)
@SerialName("paper_bot")
class PaperBotAction(
    side: String,
    maxLeverage: Int = 3,
    stopLossPct: Double = 1.5,
    takeProfitPct: Double = 3.0,
    positionRiskPct: Double = MAX_POSITION_RISK_PCT,
    val exitOnContradictoryFlags: Boolean = true,
    val exitConditions: ConditionGroup? = null,
    invalidationThreshold: Int = DEFAULT_INVALIDATION_THRESHOLD,
    invalidationConfirmationScans: Int = DEFAULT_INVALIDATION_CONFIRMATION_SCANS,
    maxDcaEntries: Int = DEFAULT_MAX_DCA_ENTRIES,
    minDcaStepPct: Double = DEFAULT_MIN_DCA_STEP_PCT,
    dcaRiskPct: Double = DEFAULT_DCA_RISK_PCT,
    maxHoldMinutes: Int? = null
) : RuleAction {
    val side: String = side.trim().uppercase()
    val maxLeverage: Int = maxLeverage.coerceIn(1, MAX_LEVERAGE)
    val stopLossPct: Double = stopLossPct.coerceIn(MIN_SL_PCT, MAX_SL_PCT)
    val takeProfitPct: Double = takeProfitPct.coerceAtLeast(MIN_TP_PCT)
    val positionRiskPct: Double = positionRiskPct.coerceIn(MIN_POSITION_RISK_PCT, MAX_POSITION_RISK_PCT)
    val isolatedMarginOnly: Boolean = true
    val invalidationThreshold: Int = invalidationThreshold.coerceAtLeast(1)
    val invalidationConfirmationScans: Int = invalidationConfirmationScans.coerceAtLeast(1)
    val maxDcaEntries: Int = maxDcaEntries.coerceIn(MIN_DCA_ENTRIES, MAX_DCA_ENTRIES)
    val minDcaStepPct: Double = (if (minDcaStepPct.isFinite()) minDcaStepPct else DEFAULT_MIN_DCA_STEP_PCT)
        .coerceIn(MIN_DCA_STEP_PCT, MAX_DCA_STEP_PCT)
    val dcaRiskPct: Double = (if (dcaRiskPct.isFinite()) dcaRiskPct else DEFAULT_DCA_RISK_PCT)
        .coerceIn(MIN_POSITION_RISK_PCT, MAX_POSITION_RISK_PCT)
    val maxHoldMinutes: Int? = maxHoldMinutes?.coerceIn(1, MAX_HOLD_MINUTES)

    fun copy(
        side: String = this.side,
        maxLeverage: Int = this.maxLeverage,
        stopLossPct: Double = this.stopLossPct,
        takeProfitPct: Double = this.takeProfitPct,
        positionRiskPct: Double = this.positionRiskPct,
        exitOnContradictoryFlags: Boolean = this.exitOnContradictoryFlags,
        exitConditions: ConditionGroup? = this.exitConditions,
        invalidationThreshold: Int = this.invalidationThreshold,
        invalidationConfirmationScans: Int = this.invalidationConfirmationScans,
        maxDcaEntries: Int = this.maxDcaEntries,
        minDcaStepPct: Double = this.minDcaStepPct,
        dcaRiskPct: Double = this.dcaRiskPct,
        maxHoldMinutes: Int? = this.maxHoldMinutes
    ): PaperBotAction = PaperBotAction(
        side = side,
        maxLeverage = maxLeverage,
        stopLossPct = stopLossPct,
        takeProfitPct = takeProfitPct,
        positionRiskPct = positionRiskPct,
        exitOnContradictoryFlags = exitOnContradictoryFlags,
        exitConditions = exitConditions,
        invalidationThreshold = invalidationThreshold,
        invalidationConfirmationScans = invalidationConfirmationScans,
        maxDcaEntries = maxDcaEntries,
        minDcaStepPct = minDcaStepPct,
        dcaRiskPct = dcaRiskPct,
        maxHoldMinutes = maxHoldMinutes
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PaperBotAction) return false
        return side == other.side &&
            maxLeverage == other.maxLeverage &&
            stopLossPct == other.stopLossPct &&
            takeProfitPct == other.takeProfitPct &&
            positionRiskPct == other.positionRiskPct &&
            isolatedMarginOnly == other.isolatedMarginOnly &&
            exitOnContradictoryFlags == other.exitOnContradictoryFlags &&
            exitConditions == other.exitConditions &&
            invalidationThreshold == other.invalidationThreshold &&
            invalidationConfirmationScans == other.invalidationConfirmationScans &&
            maxDcaEntries == other.maxDcaEntries &&
            minDcaStepPct == other.minDcaStepPct &&
            dcaRiskPct == other.dcaRiskPct &&
            maxHoldMinutes == other.maxHoldMinutes
    }

    override fun hashCode(): Int {
        var result = side.hashCode()
        result = 31 * result + maxLeverage
        result = 31 * result + stopLossPct.hashCode()
        result = 31 * result + takeProfitPct.hashCode()
        result = 31 * result + positionRiskPct.hashCode()
        result = 31 * result + isolatedMarginOnly.hashCode()
        result = 31 * result + exitOnContradictoryFlags.hashCode()
        result = 31 * result + (exitConditions?.hashCode() ?: 0)
        result = 31 * result + invalidationThreshold
        result = 31 * result + invalidationConfirmationScans
        result = 31 * result + maxDcaEntries
        result = 31 * result + minDcaStepPct.hashCode()
        result = 31 * result + dcaRiskPct.hashCode()
        result = 31 * result + (maxHoldMinutes ?: 0)
        return result
    }

    override fun toString(): String =
        "PaperBotAction(side=$side, maxLeverage=$maxLeverage, stopLossPct=$stopLossPct, " +
            "takeProfitPct=$takeProfitPct, positionRiskPct=$positionRiskPct, " +
            "isolatedMarginOnly=$isolatedMarginOnly, exitOnContradictoryFlags=$exitOnContradictoryFlags, " +
            "exitConditions=$exitConditions, invalidationThreshold=$invalidationThreshold, " +
            "invalidationConfirmationScans=$invalidationConfirmationScans, maxDcaEntries=$maxDcaEntries, " +
            "minDcaStepPct=$minDcaStepPct, dcaRiskPct=$dcaRiskPct, maxHoldMinutes=$maxHoldMinutes)"

    companion object {
        const val MAX_LEVERAGE = 5
        const val MIN_SL_PCT = 0.5
        const val MAX_SL_PCT = 10.0
        const val MIN_TP_PCT = 0.1
        const val MIN_POSITION_RISK_PCT = 0.1
        const val MAX_POSITION_RISK_PCT = 1.0
        const val DEFAULT_INVALIDATION_THRESHOLD = 50
        const val DEFAULT_INVALIDATION_CONFIRMATION_SCANS = 2
        const val MIN_DCA_ENTRIES = 1
        const val MAX_DCA_ENTRIES = 4
        const val DEFAULT_MAX_DCA_ENTRIES = 2
        const val MAX_HOLD_MINUTES = 10_080
        const val MIN_DCA_STEP_PCT = 0.1
        const val MAX_DCA_STEP_PCT = 10.0
        const val DEFAULT_MIN_DCA_STEP_PCT = 0.8
        const val DEFAULT_DCA_RISK_PCT = 0.5
    }
}

@Serializable
data class MarketContextSnapshot(
    val timeframe: String,
    val capturedAtMs: Long,
    val universeSize: Int,
    val deadMarketCount: Int = 0,
    val choppyCount: Int = 0,
    val bullStageCount: Int = 0,
    val bearStageCount: Int = 0,
    val rotationStageCount: Int = 0,
    val aPlusLongCount: Int = 0,
    val aPlusShortCount: Int = 0,
    val cleanBullCount: Int = 0,
    val cleanBearCount: Int = 0,
    val squeezeRiskCount: Int = 0,
    val longTrapCount: Int = 0,
    val leveragedStandoffCount: Int = 0,
    val medianTradeability: Int = 0,
    val medianCrowding: Int = 0,
    val medianVolScale: Double = 0.0,
    val medianChange24hPct: Double = 0.0,
    val btcLivePrice: Double? = null,
    val btcConfirmedStage: String? = null,
    val btcFlowRegime: String? = null,
    val btcOiRegime: String? = null,
    val btcChange24hPct: Double? = null,
    val btcFundingRatePct: Double? = null
)

@Serializable
data class TrajectoryContextSummary(
    val scanCount: Int,
    val windowDurationMs: Long = 0L,
    val priceChangeOverWindowPct: Double = 0.0,
    val structDelta: Int = 0,
    val tactDelta: Int = 0,
    val invDelta: Int = 0,
    val crowdDelta: Int = 0,
    val tradeDelta: Int = 0,
    val oiDeltaAccumPct: Double = 0.0,
    val volScaleDelta: Double = 0.0,
    val stageTransitionCount: Int = 0,
    val minTradeability: Int = 0,
    val maxCrowding: Int = 0,
    val maxEffortRatio: Double = 0.0
)

@Serializable
data class TelemetryRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val timeframeFilter: String? = null,
    val cooldownScans: Int = 3,
    val conditions: ConditionGroup,
    val actions: List<RuleAction>
)

enum class RuleSkipReason {
    NONE,
    DISABLED,
    TIMEFRAME_MISMATCH,
    CONDITIONS_NOT_MET,
    COOLDOWN_ACTIVE
}

data class RuleSkipStats(
    val skippedByTimeframe: Long = 0L,
    val skippedByCondition: Long = 0L
)

data class RuleMatchResult(
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val matched: Boolean,
    val suppressedByCooldown: Boolean = false,
    val matchedConditionsSummary: List<String> = emptyList(),
    val actionsToTrigger: List<RuleAction> = emptyList(),
    val evaluatedAtMs: Long = 0L,
    val cooldownRemainingAfter: Int = 0,
    val skipReason: RuleSkipReason = RuleSkipReason.NONE
)
