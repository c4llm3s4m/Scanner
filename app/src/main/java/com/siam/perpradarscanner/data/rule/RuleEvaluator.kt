package com.siam.perpradarscanner.data.rule

import com.siam.perpradarscanner.data.model.ScannerRowState
import java.util.Locale
import kotlin.math.abs

class RuleEvaluator {
    private val cooldownRemaining = HashMap<Triple<String, String, String>, Int>()

    @Synchronized
    fun clearCooldowns() {
        cooldownRemaining.clear()
    }

    @Synchronized
    fun evaluate(
        rule: TelemetryRule,
        historySnapshots: List<ScannerRowState>
    ): RuleMatchResult {
        if (historySnapshots.isEmpty()) {
            return RuleMatchResult(
                ruleId = rule.id,
                ruleName = rule.name,
                symbol = "",
                timeframe = rule.timeframeFilter ?: "",
                matched = false,
                skipReason = RuleSkipReason.NONE
            )
        }

        val current = historySnapshots.last()
        val symbol = current.symbol
        val timeframe = current.timeframe

        if (!rule.enabled) {
            return RuleMatchResult(
                ruleId = rule.id,
                ruleName = rule.name,
                symbol = symbol,
                timeframe = timeframe,
                matched = false,
                evaluatedAtMs = current.updatedAtMs,
                skipReason = RuleSkipReason.DISABLED
            )
        }

        if (rule.timeframeFilter != null && !rule.timeframeFilter.equals(timeframe, ignoreCase = true)) {
            return RuleMatchResult(
                ruleId = rule.id,
                ruleName = rule.name,
                symbol = symbol,
                timeframe = timeframe,
                matched = false,
                evaluatedAtMs = current.updatedAtMs,
                skipReason = RuleSkipReason.TIMEFRAME_MISMATCH
            )
        }

        val (matched, summaries) = evaluateGroup(rule.conditions, historySnapshots)
        val cooldownKey = Triple(rule.id, symbol, timeframe)
        val remaining = cooldownRemaining[cooldownKey] ?: 0

        if (remaining > 0) {
            val nextRemaining = remaining - 1
            cooldownRemaining[cooldownKey] = nextRemaining
            return if (matched) {
                RuleMatchResult(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    symbol = symbol,
                    timeframe = timeframe,
                    matched = true,
                    suppressedByCooldown = true,
                    matchedConditionsSummary = summaries,
                    actionsToTrigger = emptyList(),
                    evaluatedAtMs = current.updatedAtMs,
                    cooldownRemainingAfter = nextRemaining,
                    skipReason = RuleSkipReason.COOLDOWN_ACTIVE
                )
            } else {
                RuleMatchResult(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    symbol = symbol,
                    timeframe = timeframe,
                    matched = false,
                    suppressedByCooldown = false,
                    evaluatedAtMs = current.updatedAtMs,
                    cooldownRemainingAfter = nextRemaining,
                    skipReason = RuleSkipReason.CONDITIONS_NOT_MET
                )
            }
        }

        if (!matched) {
            return RuleMatchResult(
                ruleId = rule.id,
                ruleName = rule.name,
                symbol = symbol,
                timeframe = timeframe,
                matched = false,
                suppressedByCooldown = false,
                evaluatedAtMs = current.updatedAtMs,
                cooldownRemainingAfter = 0,
                skipReason = RuleSkipReason.CONDITIONS_NOT_MET
            )
        }

        val armedCooldown = if (rule.cooldownScans > 0) {
            cooldownRemaining[cooldownKey] = rule.cooldownScans
            rule.cooldownScans
        } else {
            0
        }

        return RuleMatchResult(
            ruleId = rule.id,
            ruleName = rule.name,
            symbol = symbol,
            timeframe = timeframe,
            matched = true,
            suppressedByCooldown = false,
            matchedConditionsSummary = summaries,
            actionsToTrigger = rule.actions,
            evaluatedAtMs = current.updatedAtMs,
            cooldownRemainingAfter = armedCooldown,
            skipReason = RuleSkipReason.NONE
        )
    }

    fun evaluateConditions(
        conditions: ConditionGroup,
        historySnapshots: List<ScannerRowState>
    ): Boolean {
        if (historySnapshots.isEmpty()) return false
        return evaluateGroup(conditions, historySnapshots).first
    }

    private fun evaluateGroup(
        group: ConditionGroup,
        historySnapshots: List<ScannerRowState>
    ): Pair<Boolean, List<String>> {
        if (group.all.isEmpty() && group.any.isEmpty()) {
            return false to emptyList()
        }

        val matchedSummaries = mutableListOf<String>()

        for (condition in group.all) {
            val summary = evaluateCondition(condition, historySnapshots) ?: return false to emptyList()
            matchedSummaries.add(summary)
        }

        if (group.any.isNotEmpty()) {
            var anyMatched = false
            for (condition in group.any) {
                val summary = evaluateCondition(condition, historySnapshots)
                if (summary != null) {
                    anyMatched = true
                    matchedSummaries.add(summary)
                }
            }
            if (!anyMatched) {
                return false to emptyList()
            }
        }

        return true to matchedSummaries
    }

    private fun evaluateCondition(
        condition: RuleCondition,
        historySnapshots: List<ScannerRowState>
    ): String? = when (condition) {
        is NumericCondition -> evaluateNumeric(condition, historySnapshots)
        is EnumCondition -> evaluateEnum(condition, historySnapshots)
        is BooleanCondition -> evaluateBoolean(condition, historySnapshots)
    }

    private fun evaluateNumeric(
        condition: NumericCondition,
        historySnapshots: List<ScannerRowState>
    ): String? {
        if (!condition.value.isFinite()) return null
        val current = historySnapshots.last()
        return when (condition.op) {
            NumericOp.DELTA_GTE, NumericOp.DELTA_LTE -> {
                if (condition.lookbackScans <= 0) return null
                val past = snapshotAt(historySnapshots, condition.lookbackScans) ?: return null
                val curVal = TelemetryExtractor.readNumericOrNull(current, condition.field) ?: return null
                val pastVal = TelemetryExtractor.readNumericOrNull(past, condition.field) ?: return null
                val delta = curVal - pastVal
                if (!delta.isFinite()) return null
                val passed = if (condition.op == NumericOp.DELTA_GTE) {
                    delta >= condition.value
                } else {
                    delta <= condition.value
                }
                if (!passed) return null
                val opLabel = if (condition.op == NumericOp.DELTA_GTE) ">=" else "<="
                "${condition.field.label} Δ(${condition.lookbackScans}b)=${fmt(delta)} $opLabel ${fmt(condition.value)}"
            }

            else -> {
                val target = snapshotAt(historySnapshots, condition.lookbackScans) ?: return null
                val actual = TelemetryExtractor.readNumericOrNull(target, condition.field) ?: return null
                val (passed, opSymbol) = when (condition.op) {
                    NumericOp.GT -> (actual > condition.value) to ">"
                    NumericOp.GTE -> (actual >= condition.value) to ">="
                    NumericOp.LT -> (actual < condition.value) to "<"
                    NumericOp.LTE -> (actual <= condition.value) to "<="
                    NumericOp.EQ -> (abs(actual - condition.value) <= DOUBLE_EPSILON) to "=="
                    NumericOp.DELTA_GTE, NumericOp.DELTA_LTE -> return null
                }
                if (!passed) return null
                "${condition.field.label}=${fmt(actual)} $opSymbol ${fmt(condition.value)}"
            }
        }
    }

    private fun evaluateEnum(
        condition: EnumCondition,
        historySnapshots: List<ScannerRowState>
    ): String? {
        val currentVal = TelemetryExtractor.readEnum(historySnapshots.last(), condition.field)
        return when (condition.op) {
            EnumOp.EQ -> {
                if (currentVal == condition.value) "${condition.field.label} == $currentVal" else null
            }

            EnumOp.NEQ -> {
                if (currentVal != condition.value) "${condition.field.label} != ${condition.value} ($currentVal)" else null
            }

            EnumOp.BECAME -> {
                if (condition.lookbackScans <= 0) return null
                val past = snapshotAt(historySnapshots, condition.lookbackScans) ?: return null
                val prevVal = TelemetryExtractor.readEnum(past, condition.field)
                if (currentVal == condition.value && prevVal != condition.value) {
                    "${condition.field.label}: $prevVal -> $currentVal"
                } else {
                    null
                }
            }

            EnumOp.CHANGED_FROM_TO -> {
                if (condition.lookbackScans <= 0 || condition.fromValue == null) return null
                val past = snapshotAt(historySnapshots, condition.lookbackScans) ?: return null
                val prevVal = TelemetryExtractor.readEnum(past, condition.field)
                if (prevVal == condition.fromValue && currentVal == condition.value) {
                    "${condition.field.label}: $prevVal -> $currentVal"
                } else {
                    null
                }
            }
        }
    }

    private fun evaluateBoolean(
        condition: BooleanCondition,
        historySnapshots: List<ScannerRowState>
    ): String? {
        val currentVal = TelemetryExtractor.readBoolean(historySnapshots.last(), condition.field)
        return when (condition.op) {
            BooleanOp.IS -> {
                if (currentVal == condition.value) "${condition.field.label} == $currentVal" else null
            }

            BooleanOp.BECAME -> {
                if (condition.lookbackScans <= 0) return null
                val past = snapshotAt(historySnapshots, condition.lookbackScans) ?: return null
                val prevVal = TelemetryExtractor.readBoolean(past, condition.field)
                if (currentVal == condition.value && prevVal != condition.value) {
                    "${condition.field.label}: $prevVal -> $currentVal"
                } else {
                    null
                }
            }
        }
    }

    private fun snapshotAt(
        historySnapshots: List<ScannerRowState>,
        lookbackScans: Int
    ): ScannerRowState? {
        if (lookbackScans < 0 || lookbackScans >= historySnapshots.size) return null
        return historySnapshots[historySnapshots.size - 1 - lookbackScans]
    }

    private fun fmt(value: Double): String = "%.2f".format(Locale.US, value)

    private companion object {
        const val DOUBLE_EPSILON = 1e-9
    }
}

class RuleSkipTracker {
    private val lock = Any()
    private val counts = HashMap<String, RuleSkipStats>()

    fun record(result: RuleMatchResult) {
        when (result.skipReason) {
            RuleSkipReason.TIMEFRAME_MISMATCH -> synchronized(lock) {
                val prev = counts[result.ruleId] ?: RuleSkipStats()
                counts[result.ruleId] = prev.copy(skippedByTimeframe = prev.skippedByTimeframe + 1L)
            }
            RuleSkipReason.CONDITIONS_NOT_MET -> synchronized(lock) {
                val prev = counts[result.ruleId] ?: RuleSkipStats()
                counts[result.ruleId] = prev.copy(skippedByCondition = prev.skippedByCondition + 1L)
            }
            RuleSkipReason.NONE,
            RuleSkipReason.DISABLED,
            RuleSkipReason.COOLDOWN_ACTIVE -> Unit
        }
    }

    fun snapshot(): Map<String, RuleSkipStats> = synchronized(lock) {
        counts.toMap()
    }

    fun removeRule(ruleId: String) {
        synchronized(lock) {
            counts.remove(ruleId)
        }
    }

    fun clear() {
        synchronized(lock) {
            counts.clear()
        }
    }
}
