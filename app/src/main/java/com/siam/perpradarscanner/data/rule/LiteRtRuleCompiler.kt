package com.siam.perpradarscanner.data.rule

import android.content.Context
import com.siam.perpradarscanner.data.model.Timeframe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import java.util.Locale

enum class CompilerBackendMode(val label: String) {
    DETERMINISTIC_FALLBACK("DETERMINISTIC")
}

sealed interface RuleCompileResult {
    data class Success(
        val rule: TelemetryRule,
        val rawJson: String,
        val backend: CompilerBackendMode
    ) : RuleCompileResult

    data class Failure(
        val reason: String,
        val rawOutput: String? = null
    ) : RuleCompileResult
}

data class RuleCompilerStatus(
    val isCompiling: Boolean = false,
    val lastError: String? = null
)

class LiteRtRuleCompiler() {

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    private val prettyRuleJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        classDiscriminator = "type"
    }

    private val _status = MutableStateFlow(RuleCompilerStatus())
    val status: StateFlow<RuleCompilerStatus> = _status.asStateFlow()

    fun clearLastError() {
        _status.update { it.copy(lastError = null) }
    }

    fun parseAndValidateRuleJson(
        rawOutput: String,
        backend: CompilerBackendMode = CompilerBackendMode.DETERMINISTIC_FALLBACK
    ): RuleCompileResult = parseAndValidateRuleJsonInternal(
        rawOutput = rawOutput,
        backend = backend,
        forcedRuleId = null,
        forceEnabled = true
    )

    fun validateEditedRuleJson(
        originalRuleId: String,
        rawOutput: String,
        backend: CompilerBackendMode = CompilerBackendMode.DETERMINISTIC_FALLBACK
    ): RuleCompileResult {
        val preservedId = originalRuleId.trim()
        if (preservedId.isEmpty()) {
            return RuleCompileResult.Failure("Cannot edit rule without a valid rule ID.", rawOutput)
        }
        return parseAndValidateRuleJsonInternal(
            rawOutput = rawOutput,
            backend = backend,
            forcedRuleId = preservedId,
            forceEnabled = false
        )
    }

    private fun parseAndValidateRuleJsonInternal(
        rawOutput: String,
        backend: CompilerBackendMode,
        forcedRuleId: String?,
        forceEnabled: Boolean
    ): RuleCompileResult {
        val candidate = extractJsonPayload(rawOutput)
            ?: return RuleCompileResult.Failure(
                reason = "No JSON object or array found in compiler output.",
                rawOutput = rawOutput
            )

        val decodedRule = runCatching {
            if (candidate.startsWith("[")) {
                val list = RuleJson.decodeRules(candidate)
                if (list.size != 1) {
                    return RuleCompileResult.Failure(
                        reason = "Expected exactly 1 TelemetryRule in JSON array, found ${list.size}.",
                        rawOutput = rawOutput
                    )
                }
                list.first()
            } else {
                RuleJson.json.decodeFromString<TelemetryRule>(candidate)
            }
        }.getOrElse { err ->
            return RuleCompileResult.Failure(
                reason = "Invalid TelemetryRule JSON: ${err.message ?: "decode error"}",
                rawOutput = rawOutput
            )
        }

        if (decodedRule.conditions.all.isEmpty() && decodedRule.conditions.any.isEmpty()) {
            return RuleCompileResult.Failure(
                reason = "Compiled rule must define at least one condition in 'all' or 'any'.",
                rawOutput = rawOutput
            )
        }
        if (decodedRule.actions.isEmpty()) {
            return RuleCompileResult.Failure(
                reason = "Compiled rule must define at least one action.",
                rawOutput = rawOutput
            )
        }

        val maxLookback = TelemetryHistoryBuffer.MAX_HISTORY_SCANS - 1
        val allConds = decodedRule.conditions.all + decodedRule.conditions.any
        for (cond in allConds) {
            when (cond) {
                is NumericCondition -> {
                    val minLb = if (cond.op == NumericOp.DELTA_GTE || cond.op == NumericOp.DELTA_LTE) 1 else 0
                    if (cond.lookbackScans !in minLb..maxLookback) {
                        return RuleCompileResult.Failure(
                            reason = "Unsupported numeric lookbackScans=${cond.lookbackScans} on ${cond.field.name}: supported range is $minLb..$maxLookback scans.",
                            rawOutput = rawOutput
                        )
                    }
                }
                is EnumCondition -> {
                    if ((cond.op == EnumOp.BECAME || cond.op == EnumOp.CHANGED_FROM_TO) &&
                        cond.lookbackScans !in 1..maxLookback
                    ) {
                        return RuleCompileResult.Failure(
                            reason = "Unsupported enum lookbackScans=${cond.lookbackScans} on ${cond.field.name}: supported range is 1..$maxLookback scans.",
                            rawOutput = rawOutput
                        )
                    }
                }
                is BooleanCondition -> {
                    if (cond.op == BooleanOp.BECAME && cond.lookbackScans !in 1..maxLookback) {
                        return RuleCompileResult.Failure(
                            reason = "Unsupported boolean lookbackScans=${cond.lookbackScans} on ${cond.field.name}: supported range is 1..$maxLookback scans.",
                            rawOutput = rawOutput
                        )
                    }
                }
            }
        }

        for (action in decodedRule.actions) {
            when (action) {
                is RecordEventAction -> {
                    action.preTriggerScans?.let { pre ->
                        if (pre !in 0..RuleEventRecorder.MAX_PRE_TRIGGER_SCANS) {
                            return RuleCompileResult.Failure(
                                reason = "Invalid preTriggerScans=$pre: supported range is 0..${RuleEventRecorder.MAX_PRE_TRIGGER_SCANS}.",
                                rawOutput = rawOutput
                            )
                        }
                    }
                    action.postTriggerScans?.let { post ->
                        if (post !in 0..RuleEventRecorder.MAX_POST_TRIGGER_SCANS) {
                            return RuleCompileResult.Failure(
                                reason = "Invalid postTriggerScans=$post: supported range is 0..${RuleEventRecorder.MAX_POST_TRIGGER_SCANS}.",
                                rawOutput = rawOutput
                            )
                        }
                    }
                }
                is TagEventAction -> {
                    if (action.trackOutcomeMinutes !in 1..RuleEventRecorder.MAX_TRACK_OUTCOME_MINUTES) {
                        return RuleCompileResult.Failure(
                            reason = "Invalid trackOutcomeMinutes=${action.trackOutcomeMinutes}: supported range is 1..${RuleEventRecorder.MAX_TRACK_OUTCOME_MINUTES}.",
                            rawOutput = rawOutput
                        )
                    }
                    action.postTriggerScans?.let { post ->
                        if (post !in 0..RuleEventRecorder.MAX_POST_TRIGGER_SCANS) {
                            return RuleCompileResult.Failure(
                                reason = "Invalid postTriggerScans=$post: supported range is 0..${RuleEventRecorder.MAX_POST_TRIGGER_SCANS}.",
                                rawOutput = rawOutput
                            )
                        }
                    }
                }
                is AlertAction, is PaperBotAction -> Unit
            }
        }

        val normalizedTimeframe = decodedRule.timeframeFilter
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { tf ->
                Timeframe.entries.firstOrNull { it.apiValue.equals(tf, ignoreCase = true) }?.apiValue
            }

        val normalizedRule = decodedRule.copy(
            id = forcedRuleId ?: decodedRule.id.trim().ifBlank { "custom_${System.currentTimeMillis()}" },
            name = decodedRule.name.trim().ifBlank { "Custom Telemetry Rule" },
            enabled = if (forceEnabled) true else decodedRule.enabled,
            timeframeFilter = normalizedTimeframe,
            cooldownScans = decodedRule.cooldownScans.coerceAtLeast(1)
        )

        val canonicalJson = prettyRuleJson.encodeToString(normalizedRule)
        return RuleCompileResult.Success(
            rule = normalizedRule,
            rawJson = canonicalJson,
            backend = backend
        )
    }

    fun compilePrompt(prompt: String): RuleCompileResult {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            val err = "Enter a natural-language trading rule prompt first."
            _status.update { it.copy(isCompiling = false, lastError = err) }
            return RuleCompileResult.Failure(err)
        }

        _status.update { it.copy(isCompiling = true, lastError = null) }
        val result = compileDeterministicFallback(trimmed)
        val err = (result as? RuleCompileResult.Failure)?.reason
        _status.update { it.copy(isCompiling = false, lastError = err) }
        return result
    }

    fun compileDeterministicFallback(prompt: String): RuleCompileResult {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            return RuleCompileResult.Failure("Prompt cannot be empty.")
        }

        val lower = trimmed.lowercase(Locale.US)
        val allConditions = ArrayList<RuleCondition>()

        // Timeframe detection
        val timeframe = Regex("""\b(1m|5m|15m|30m|1h|4h|1d)\b""", RegexOption.IGNORE_CASE)
            .find(trimmed)
            ?.groupValues
            ?.get(1)
            ?.let { tf -> if (tf.equals("1d", ignoreCase = true)) "1D" else tf.lowercase(Locale.US) }

        // Stage detection
        when {
            lower.contains("early bull") && !lower.contains("a+ long") && !lower.contains("clean early bull") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "EARLY BULL"))
            }
            lower.contains("established bull") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "ESTABLISHED BULL"))
            }
            lower.contains("late-stage bull") || lower.contains("late stage bull") || lower.contains("late bull") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "LATE-STAGE BULL"))
            }
            lower.contains("bull exhaustion") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "BULL EXHAUSTION"))
            }
            lower.contains("distribution") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "DISTRIBUTION"))
            }
            lower.contains("early bear") && !lower.contains("clean early bear") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "EARLY / ESTABLISHED BEAR"))
                allConditions.add(EnumCondition(EnumField.BEAR_SUB_STAGE, EnumOp.EQ, "EARLY_BEAR"))
            }
            lower.contains("established bear") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "EARLY / ESTABLISHED BEAR"))
                allConditions.add(EnumCondition(EnumField.BEAR_SUB_STAGE, EnumOp.EQ, "ESTABLISHED_BEAR"))
            }
            lower.contains("late-stage bear") || lower.contains("late stage bear") -> {
                allConditions.add(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "LATE-STAGE BEAR / SQUEEZE RISK"))
            }
        }

        // Boolean telemetry presets & gates
        if (lower.contains("a+ long") || lower.contains("a plus long")) {
            allConditions.add(BooleanCondition(BooleanField.IS_A_PLUS_LONG, BooleanOp.IS, true))
        }
        if (lower.contains("a+ short") || lower.contains("a plus short")) {
            allConditions.add(BooleanCondition(BooleanField.IS_A_PLUS_SHORT, BooleanOp.IS, true))
        }
        if (lower.contains("clean bull") || lower.contains("clean early bull")) {
            allConditions.add(BooleanCondition(BooleanField.IS_CLEAN_BULL, BooleanOp.IS, true))
        }
        if (lower.contains("clean bear") || lower.contains("clean early bear")) {
            allConditions.add(BooleanCondition(BooleanField.IS_CLEAN_BEAR, BooleanOp.IS, true))
        }
        if (lower.contains("near early bull")) {
            allConditions.add(BooleanCondition(BooleanField.IS_NEAR_EARLY_BULL, BooleanOp.IS, true))
        }
        if (lower.contains("active vol") || lower.contains("not dead market") || lower.contains("!dead")) {
            allConditions.add(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, false))
        } else if (lower.contains("dead market")) {
            allConditions.add(BooleanCondition(BooleanField.IS_DEAD_MARKET, BooleanOp.IS, true))
        }
        if (lower.contains("short trap")) {
            allConditions.add(BooleanCondition(BooleanField.SHORT_TRAP, BooleanOp.IS, true))
        }
        if (lower.contains("long trap")) {
            allConditions.add(BooleanCondition(BooleanField.LONG_TRAP, BooleanOp.IS, true))
        }

        // Reject unsupported historical lookbacks or ambiguous rolling stats rather than silently ignoring them
        val unsupportedStatKeyword = Regex("""\b(?:rolling\s+(?:avg|average|mean)|moving\s+average|sma|ema)\b""").find(lower)
        if (unsupportedStatKeyword != null) {
            return RuleCompileResult.Failure(
                reason = "Unsupported historical aggregation '${unsupportedStatKeyword.value}'. Use explicit scan-over-scan deltas (e.g., 'struct delta >= 15 over 5b') within 1..${TelemetryHistoryBuffer.MAX_HISTORY_SCANS - 1} scans."
            )
        }
        val maxLookback = TelemetryHistoryBuffer.MAX_HISTORY_SCANS - 1
        val lookbackRefRegex = Regex("""\b(?:over|within|past|last)\s+(-?\d+)\s*(?:b|bars?|scans?)\b|\bt\s*-\s*(\d+)\b""")
        for (lbMatch in lookbackRefRegex.findAll(lower)) {
            val rawLb = lbMatch.groupValues[1].ifEmpty { lbMatch.groupValues[2] }.toIntOrNull()
            if (rawLb != null && rawLb !in 1..maxLookback) {
                return RuleCompileResult.Failure(
                    reason = "Unsupported lookback ($rawLb scans): live evaluator supports 1..$maxLookback scans back (10-scan buffer)."
                )
            }
        }

        // Parse multi-scan numeric delta conditions BEFORE single-bar checks and mask matched spans
        var workingNumericLower = lower
        val deltaMatches = MULTI_SCAN_DELTA_REGEX.findAll(lower).toList()
        for (dm in deltaMatches) {
            val fieldToken = dm.groupValues[1].trim()
            val opToken = dm.groupValues[2].trim()
            val threshold = dm.groupValues[3].toDoubleOrNull()
                ?: return RuleCompileResult.Failure("Invalid numeric threshold in '${dm.value}'.")
            val lookback = dm.groupValues[4].toIntOrNull()
                ?: return RuleCompileResult.Failure("Invalid lookback scan count in '${dm.value}'.")
            if (lookback !in 1..maxLookback) {
                return RuleCompileResult.Failure(
                    reason = "Unsupported lookback ($lookback scans): live evaluator supports 1..$maxLookback scans back."
                )
            }
            val field = resolveDeltaField(fieldToken)
                ?: return RuleCompileResult.Failure("Unsupported delta field '$fieldToken' in '${dm.value}'.")
            val op = when (opToken) {
                ">=", "at least", "above", "rose by", "up" -> NumericOp.DELTA_GTE
                "<=", "below", "under", "fell by", "down" -> NumericOp.DELTA_LTE
                else -> return RuleCompileResult.Failure(
                    reason = "Unsupported delta operator '$opToken' in '${dm.value}'. Use '>=' or '<=' for multi-scan deltas."
                )
            }
            allConditions.add(NumericCondition(field = field, op = op, value = threshold, lookbackScans = lookback))
            val blank = " ".repeat(dm.value.length)
            workingNumericLower = workingNumericLower.replaceRange(dm.range, blank)
        }

        // Numeric field patterns
        extractNumericCondition(
            workingNumericLower,
            Regex("""(?:trade|tradeability)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.TRADE
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""(?:struct|structural)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.STRUCT
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""(?:tact|tactical)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.TACT
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""(?:inv|inventory)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.INV
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""(?:crowd|crowding)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.CROWD
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""(?:24h(?:\s*(?:change|chg))?|change\s*24h)\s*(>=|<=|>|<|==|=|at least|above|below|under)?\s*(-?\d+(?:\.\d+)?)\s*%?"""),
            NumericField.CHANGE_24H_PCT,
            defaultOp = NumericOp.GTE
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""effort(?:\s*ratio)?\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.EFFORT_RATIO
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""oi\s*(?:delta|chg)(?:\s*%)?\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)\s*%?"""),
            NumericField.OI_DELTA_PCT
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            workingNumericLower,
            Regex("""oi\s*20b(?:\s*%)?\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)\s*%?"""),
            NumericField.OI_20B_PCT
        )?.let { allConditions.add(it) }

        // Multi-scan boolean BECAME over N scans (e.g., "a+ long became true over 3b")
        val boolBecameMatches = Regex(
            """(a\+\s*long|a\s*plus\s*long|a\+\s*short|a\s*plus\s*short|clean\s+bull|clean\s+bear|short\s+trap|long\s+trap)\s+became\s+(true|false)(?:\s+(?:over|within|in)\s+(\d+)\s*(?:b|bars?|scans?))?"""
        ).findAll(lower)
        for (bm in boolBecameMatches) {
            val bField = when {
                bm.groupValues[1].contains("a+") || bm.groupValues[1].contains("a plus") ->
                    if (bm.groupValues[1].contains("short")) BooleanField.IS_A_PLUS_SHORT else BooleanField.IS_A_PLUS_LONG
                bm.groupValues[1].contains("clean bull") -> BooleanField.IS_CLEAN_BULL
                bm.groupValues[1].contains("clean bear") -> BooleanField.IS_CLEAN_BEAR
                bm.groupValues[1].contains("short trap") -> BooleanField.SHORT_TRAP
                else -> BooleanField.LONG_TRAP
            }
            val bVal = bm.groupValues[2] == "true"
            val lb = bm.groupValues[3].toIntOrNull() ?: 1
            if (lb !in 1..maxLookback) {
                return RuleCompileResult.Failure(
                    reason = "Unsupported lookback ($lb scans) on boolean BECAME: supported range is 1..$maxLookback scans."
                )
            }
            allConditions.removeAll { it is BooleanCondition && it.field == bField && it.op == BooleanOp.IS }
            allConditions.add(BooleanCondition(field = bField, op = BooleanOp.BECAME, value = bVal, lookbackScans = lb))
        }

        // OI Regime transitions & checks (optional "over/within Nb" lookback)
        val changedOiMatch = Regex(
            """oi(?:\s*regime)?\s*(?:changed\s+)?from\s+(new shorts|new longs|long exit|short exit|neutral)\s+to\s+(new shorts|new longs|long exit|short exit|neutral)(?:\s+(?:over|within|in)\s+(\d+)\s*(?:b|bars?|scans?))?"""
        ).find(lower)
        if (changedOiMatch != null) {
            val lb = changedOiMatch.groupValues[3].toIntOrNull() ?: 1
            if (lb !in 1..maxLookback) {
                return RuleCompileResult.Failure(
                    reason = "Unsupported lookback ($lb scans) on OI transition: supported range is 1..$maxLookback scans."
                )
            }
            allConditions.add(
                EnumCondition(
                    field = EnumField.OI_REGIME,
                    op = EnumOp.CHANGED_FROM_TO,
                    value = changedOiMatch.groupValues[2].uppercase(Locale.US),
                    fromValue = changedOiMatch.groupValues[1].uppercase(Locale.US),
                    lookbackScans = lb
                )
            )
        } else {
            val becameOiMatch = Regex(
                """oi(?:\s*regime)?\s*(?:became|flipped\s+to|->|to)\s*(long exit|short exit|new longs|new shorts|neutral)(?:\s+(?:over|within|in)\s+(\d+)\s*(?:b|bars?|scans?))?"""
            ).find(lower)
            if (becameOiMatch != null) {
                val lb = becameOiMatch.groupValues[2].toIntOrNull() ?: 1
                if (lb !in 1..maxLookback) {
                    return RuleCompileResult.Failure(
                        reason = "Unsupported lookback ($lb scans) on OI transition: supported range is 1..$maxLookback scans."
                    )
                }
                allConditions.add(
                    EnumCondition(
                        field = EnumField.OI_REGIME,
                        op = EnumOp.BECAME,
                        value = becameOiMatch.groupValues[1].uppercase(Locale.US),
                        lookbackScans = lb
                    )
                )
            } else {
                val eqOiMatch = Regex(
                    """oi(?:\s*regime)?\s*(?:is|==|=)\s*(long exit|short exit|new longs|new shorts|neutral)"""
                ).find(lower)
                if (eqOiMatch != null) {
                    allConditions.add(
                        EnumCondition(
                            field = EnumField.OI_REGIME,
                            op = EnumOp.EQ,
                            value = eqOiMatch.groupValues[1].uppercase(Locale.US)
                        )
                    )
                }
            }
        }

        if (allConditions.isEmpty()) {
            return RuleCompileResult.Failure(
                reason = "Could not recognize telemetry conditions. Try phrases like 'EARLY BULL', 'DISTRIBUTION', 'trade >= 70', 'struct delta >= 15 over 5b', 'OI became LONG EXIT', or 'A+ long'."
            )
        }

        // Actions & explicit recording directive validation (never silently clamp explicit recording directives)
        val actions = ArrayList<RuleAction>()
        val baseTag = buildTagFromPrompt(lower, allConditions)

        val explicitPreMatch = Regex("""\bpre(?:[-_\s]?trigger)?\s+(-?\d+)\s*(?:b|bars?|scans?)?\b""").find(lower)
            ?: Regex("""\brecord\s+(-?\d+)\s+pre(?:[-_\s]?trigger)?(?:\s+(?:b|bars?|scans?))?\b""").find(lower)
        val explicitPreScans: Int? = if (explicitPreMatch != null) {
            val n = explicitPreMatch.groupValues[1].toIntOrNull()
                ?: return RuleCompileResult.Failure("Invalid pre-trigger scan count in '${explicitPreMatch.value}'.")
            if (n !in 0..RuleEventRecorder.MAX_PRE_TRIGGER_SCANS) {
                return RuleCompileResult.Failure(
                    reason = "Invalid pre-trigger scan count ($n): supported range is 0..${RuleEventRecorder.MAX_PRE_TRIGGER_SCANS} scans."
                )
            }
            n
        } else {
            null
        }

        val explicitPostMatch = Regex("""\bpost(?:[-_\s]?trigger)?\s+(-?\d+)\s*(?:b|bars?|scans?)?\b""").find(lower)
        val explicitPostScans: Int? = if (explicitPostMatch != null) {
            val n = explicitPostMatch.groupValues[1].toIntOrNull()
                ?: return RuleCompileResult.Failure("Invalid post-trigger scan count in '${explicitPostMatch.value}'.")
            if (n !in 0..RuleEventRecorder.MAX_POST_TRIGGER_SCANS) {
                return RuleCompileResult.Failure(
                    reason = "Invalid post-trigger scan count ($n): supported range is 0..${RuleEventRecorder.MAX_POST_TRIGGER_SCANS} scans."
                )
            }
            n
        } else {
            null
        }

        val legacyRecordMatch = if (explicitPreMatch == null) {
            Regex("""\brecord(?:\s+(-?\d+)\s*(?:b|bars?|scans?))?\b""").find(lower)
        } else {
            null
        }
        val legacyRecordBars: Int? = if (legacyRecordMatch != null && legacyRecordMatch.groupValues[1].isNotEmpty()) {
            val n = legacyRecordMatch.groupValues[1].toIntOrNull()
                ?: return RuleCompileResult.Failure("Invalid record bar count in '${legacyRecordMatch.value}'.")
            if (n !in 1..RuleEventRecorder.MAX_PRE_TRIGGER_SCANS) {
                return RuleCompileResult.Failure(
                    reason = "Invalid record scan count ($n): supported range is 1..${RuleEventRecorder.MAX_PRE_TRIGGER_SCANS} scans."
                )
            }
            n
        } else {
            null
        }

        val explicitTrackMatch = Regex("""\b(?:tag|track(?:\s+outcome)?|outcome)\s*\+?(-?\d+)\s*m(?:in(?:utes?)?)?\b""").find(lower)
            ?: if (explicitPostMatch != null) Regex("""\bover\s+(-?\d+)\s*m(?:in(?:utes?)?)?\b""").find(lower) else null
        val trackMinutes: Int? = if (explicitTrackMatch != null) {
            val mins = explicitTrackMatch.groupValues[1].toIntOrNull()
                ?: return RuleCompileResult.Failure("Invalid track outcome duration in '${explicitTrackMatch.value}'.")
            if (mins !in 1..RuleEventRecorder.MAX_TRACK_OUTCOME_MINUTES) {
                return RuleCompileResult.Failure(
                    reason = "Invalid track outcome duration (${mins}m): supported range is 1..${RuleEventRecorder.MAX_TRACK_OUTCOME_MINUTES} minutes."
                )
            }
            mins
        } else {
            null
        }

        if (explicitPreScans != null || legacyRecordMatch != null) {
            actions.add(
                RecordEventAction(
                    tag = baseTag,
                    includeHistoryScans = legacyRecordBars ?: 10,
                    preTriggerScans = explicitPreScans,
                    postTriggerScans = explicitPostScans
                )
            )
        }

        if (trackMinutes != null || explicitPostScans != null) {
            actions.add(
                TagEventAction(
                    tag = baseTag,
                    trackOutcomeMinutes = trackMinutes ?: 30,
                    postTriggerScans = explicitPostScans
                )
            )
        }

        val explicitLev = Regex("""(\d+)\s*x\b""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        val explicitSl = Regex("""\b(?:sl|stop\s*loss)\s*[:=]?\s*(\d+(?:\.\d+)?)\s*%?""").find(lower)?.groupValues?.get(1)?.toDoubleOrNull()
        val explicitTp = Regex("""\b(?:tp|take\s*profit)\s*[:=]?\s*(\d+(?:\.\d+)?)\s*%?""").find(lower)?.groupValues?.get(1)?.toDoubleOrNull()
        val explicitRisk = Regex("""\brisk\s*[:=]?\s*(\d+(?:\.\d+)?)\s*%?""").find(lower)?.groupValues?.get(1)?.toDoubleOrNull()

        val wantsPaperBot = lower.contains("paper bot") ||
            lower.contains("paperbot") ||
            explicitLev != null ||
            explicitSl != null ||
            explicitTp != null

        if (wantsPaperBot) {
            val explicitSide = Regex("""(?:paper\s*bot\s+)?\b(long|short)\s+\d+x""").find(lower)?.groupValues?.get(1)
                ?: Regex("""\b(?:paper\s*bot|side)\s*[:=]?\s*(long|short)\b""").find(lower)?.groupValues?.get(1)
                ?: Regex("""^(?:go\s+)?(long|short)\b""").find(lower)?.groupValues?.get(1)

            val inferredSide = when {
                explicitSide != null -> explicitSide.uppercase(Locale.US)
                lower.contains("distribution") || lower.contains("fade") || lower.contains("bear") || lower.contains("a+ short") -> "SHORT"
                else -> "LONG"
            }
            actions.add(
                PaperBotAction(
                    side = inferredSide,
                    maxLeverage = explicitLev ?: 3,
                    stopLossPct = explicitSl ?: 2.0,
                    takeProfitPct = explicitTp ?: 3.0,
                    positionRiskPct = explicitRisk ?: PaperBotAction.MAX_POSITION_RISK_PCT
                )
            )
        }

        val ruleName = buildNameFromPrompt(trimmed, allConditions, actions)
        if (lower.contains("alert") || lower.contains("notify") || actions.isEmpty()) {
            val priority = if (lower.contains("high") || lower.contains("urgent")) "HIGH" else "NORMAL"
            actions.add(AlertAction(title = ruleName, priority = priority))
        }

        val draft = TelemetryRule(
            id = "custom_${System.currentTimeMillis()}",
            name = ruleName,
            enabled = true,
            timeframeFilter = timeframe,
            cooldownScans = 3,
            conditions = ConditionGroup(all = allConditions.distinct()),
            actions = actions
        )

        val encoded = RuleJson.json.encodeToString(draft)
        return parseAndValidateRuleJson(encoded, CompilerBackendMode.DETERMINISTIC_FALLBACK)
    }

    private fun extractNumericCondition(
        lowerPrompt: String,
        regex: Regex,
        field: NumericField,
        defaultOp: NumericOp? = null
    ): NumericCondition? {
        val match = regex.find(lowerPrompt) ?: return null
        val opStr = match.groupValues[1].trim()
        val value = match.groupValues[2].toDoubleOrNull() ?: return null
        val op = when (opStr) {
            ">" -> NumericOp.GT
            ">=", "at least", "above" -> NumericOp.GTE
            "<" -> NumericOp.LT
            "<=", "below", "under" -> NumericOp.LTE
            "=", "==" -> NumericOp.EQ
            "" -> defaultOp ?: return null
            else -> return null
        }
        return NumericCondition(field = field, op = op, value = value)
    }

    private fun buildTagFromPrompt(lower: String, conditions: List<RuleCondition>): String {
        return when {
            lower.contains("distribution") -> "DISTRIBUTION_FADE"
            lower.contains("a+ long") || lower.contains("a plus long") -> "A_PLUS_LONG"
            lower.contains("a+ short") || lower.contains("a plus short") -> "A_PLUS_SHORT"
            lower.contains("squeeze") -> "OI_SQUEEZE"
            lower.contains("exhaustion") -> "EXHAUSTION_FADE"
            else -> {
                val firstEnum = conditions.filterIsInstance<EnumCondition>().firstOrNull()
                firstEnum?.value?.replace(Regex("[^A-Za-z0-9]+"), "_")?.trim('_') ?: "CUSTOM_SIGNAL"
            }
        }
    }

    private fun buildNameFromPrompt(
        prompt: String,
        conditions: List<RuleCondition>,
        actions: List<RuleAction>
    ): String {
        val bot = actions.filterIsInstance<PaperBotAction>().firstOrNull()
        val stage = conditions.filterIsInstance<EnumCondition>()
            .firstOrNull { it.field == EnumField.CONFIRMED_STAGE }
            ?.value
        if (bot != null && stage != null) {
            return "$stage ${bot.side} ${bot.maxLeverage}x Bot"
        }
        val clean = prompt.replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= 42) clean else clean.take(39).trimEnd() + "..."
    }

    private fun extractJsonPayload(rawOutput: String): String? {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return null

        val unfenced = trimmed
            .replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "")
            .trim()

        val firstObj = unfenced.indexOf('{')
        val firstArr = unfenced.indexOf('[')
        val startIdx = when {
            firstObj >= 0 && firstArr >= 0 -> minOf(firstObj, firstArr)
            firstObj >= 0 -> firstObj
            firstArr >= 0 -> firstArr
            else -> return null
        }

        val endChar = if (unfenced[startIdx] == '[') ']' else '}'
        val endIdx = unfenced.lastIndexOf(endChar)
        if (endIdx <= startIdx) return null
        return unfenced.substring(startIdx, endIdx + 1).trim()
    }

    private fun resolveDeltaField(token: String): NumericField? = when (token.replace(Regex("\\s+"), " ").trim()) {
        "struct", "structural" -> NumericField.STRUCT
        "tact", "tactical" -> NumericField.TACT
        "inv", "inventory" -> NumericField.INV
        "crowd", "crowding" -> NumericField.CROWD
        "trade", "tradeability" -> NumericField.TRADE
        "effort", "effort ratio" -> NumericField.EFFORT_RATIO
        "oi", "oi delta", "oi chg" -> NumericField.OI_DELTA_PCT
        "oi 20b", "oi20b" -> NumericField.OI_20B_PCT
        "24h", "24h change", "24h chg", "change 24h" -> NumericField.CHANGE_24H_PCT
        else -> null
    }

    companion object {
        private val MULTI_SCAN_DELTA_REGEX = Regex(
            """\b(oi\s*20b|oi\s*(?:delta|chg)|oi|struct(?:ural)?|tact(?:ical)?|inv(?:entory)?|crowd(?:ing)?|trade(?:ability)?|effort(?:\s*ratio)?|24h(?:\s*(?:change|chg))?|change\s*24h)\s+(?:delta|chg|change)\s*(>=|<=|>|<|==|=|at least|above|below|under|rose by|fell by|up|down)\s*(-?\d+(?:\.\d+)?)\s*%?\s+(?:over|within|past|last)\s+(-?\d+)\s*(?:b|bars?|scans?)\b"""
        )
    }
}
