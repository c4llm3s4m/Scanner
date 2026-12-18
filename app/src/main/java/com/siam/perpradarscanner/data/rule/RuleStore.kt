package com.siam.perpradarscanner.data.rule

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class RuleStore(internal val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = Any()
    private val _rules = MutableStateFlow(loadInitialRules())
    val rules: StateFlow<List<TelemetryRule>> = _rules.asStateFlow()

    private fun loadInitialRules(): List<TelemetryRule> = synchronized(lock) {
        if (storageFile.exists()) {
            val loaded = runCatching {
                val raw = storageFile.readText(Charsets.UTF_8)
                if (raw.isBlank()) null else RuleJson.decodeRules(raw)
            }.getOrNull()
            if (loaded != null) {
                return@synchronized loaded
            }
        }
        val defaults = defaultPresets()
        writeAtomically(defaults)
        defaults
    }

    fun toggleRule(ruleId: String) {
        synchronized(lock) {
            val updated = _rules.value.map { rule ->
                if (rule.id == ruleId) rule.copy(enabled = !rule.enabled) else rule
            }
            _rules.value = updated
            writeAtomically(updated)
        }
    }

    fun updateTimeframeFilter(ruleId: String, timeframeFilter: String?) {
        val normalized = timeframeFilter
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("ANY", ignoreCase = true) }
            ?.let { tf ->
                com.siam.perpradarscanner.data.model.Timeframe.entries
                    .firstOrNull { it.apiValue.equals(tf, ignoreCase = true) }
                    ?.apiValue ?: tf
            }
        synchronized(lock) {
            var changed = false
            val updated = _rules.value.map { rule ->
                if (rule.id == ruleId) {
                    if (rule.timeframeFilter == normalized) {
                        rule
                    } else {
                        changed = true
                        rule.copy(timeframeFilter = normalized)
                    }
                } else {
                    rule
                }
            }
            if (changed) {
                _rules.value = updated
                writeAtomically(updated)
            }
        }
    }

    fun upsertRule(rule: TelemetryRule) {
        synchronized(lock) {
            val current = _rules.value
            val index = current.indexOfFirst { it.id == rule.id }
            val updated = if (index >= 0) {
                current.toMutableList().apply { this[index] = rule }
            } else {
                current + rule
            }
            _rules.value = updated
            writeAtomically(updated)
        }
    }

    fun deleteRule(ruleId: String) {
        synchronized(lock) {
            val updated = _rules.value.filterNot { it.id == ruleId }
            _rules.value = updated
            writeAtomically(updated)
        }
    }

    fun resetDefaults() {
        synchronized(lock) {
            val defaults = defaultPresets()
            _rules.value = defaults
            writeAtomically(defaults)
        }
    }

    private fun writeAtomically(rules: List<TelemetryRule>) {
        runCatching {
            val parent = storageFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tmpFile = File(parent, "${storageFile.name}.tmp")
            tmpFile.writeText(RuleJson.encodeRules(rules), Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                Files.move(
                    tmpFile.toPath(),
                    storageFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    companion object {
        const val FILE_NAME = "telemetry_rules.json"

        @Suppress("UNUSED_PARAMETER")
        fun isBuiltInRuleId(ruleId: String): Boolean = false

        fun defaultPresets(): List<TelemetryRule> = listOf(
            TelemetryRule(
                id = "preset_exhaustion_fade",
                name = "Overextended Exhaustion Recorder",
                enabled = true,
                timeframeFilter = null,
                cooldownScans = 3,
                conditions = ConditionGroup(
                    all = listOf(
                        NumericCondition(
                            field = NumericField.CHANGE_24H_PCT,
                            op = NumericOp.GTE,
                            value = 18.0
                        ),
                        NumericCondition(
                            field = NumericField.CROWD,
                            op = NumericOp.GTE,
                            value = 45.0
                        )
                    ),
                    any = listOf(
                        EnumCondition(
                            field = EnumField.OI_REGIME,
                            op = EnumOp.BECAME,
                            value = "LONG EXIT",
                            lookbackScans = 1
                        ),
                        EnumCondition(
                            field = EnumField.OI_REGIME,
                            op = EnumOp.BECAME,
                            value = "NEW SHORTS",
                            lookbackScans = 1
                        )
                    )
                ),
                actions = listOf(
                    RecordEventAction(tag = "EXHAUSTION_FADE", includeHistoryScans = 10),
                    TagEventAction(tag = "EXHAUSTION_FADE", trackOutcomeMinutes = 30)
                )
            ),
            TelemetryRule(
                id = "preset_aplus_long_harvester",
                name = "A+ Long Outcome Harvester",
                enabled = true,
                timeframeFilter = null,
                cooldownScans = 3,
                conditions = ConditionGroup(
                    all = listOf(
                        BooleanCondition(
                            field = BooleanField.IS_A_PLUS_LONG,
                            op = BooleanOp.IS,
                            value = true
                        )
                    )
                ),
                actions = listOf(
                    RecordEventAction(tag = "A_PLUS_LONG", includeHistoryScans = 10),
                    TagEventAction(tag = "A_PLUS_LONG", trackOutcomeMinutes = 30)
                )
            ),
            TelemetryRule(
                id = "preset_aplus_short_harvester",
                name = "A+ Short Outcome Harvester",
                enabled = true,
                timeframeFilter = null,
                cooldownScans = 3,
                conditions = ConditionGroup(
                    all = listOf(
                        BooleanCondition(
                            field = BooleanField.IS_A_PLUS_SHORT,
                            op = BooleanOp.IS,
                            value = true
                        )
                    )
                ),
                actions = listOf(
                    RecordEventAction(tag = "A_PLUS_SHORT", includeHistoryScans = 10),
                    TagEventAction(tag = "A_PLUS_SHORT", trackOutcomeMinutes = 30)
                )
            ),
            TelemetryRule(
                id = "preset_bull_trend_harvester",
                name = "Clean Bull Trend Harvester",
                enabled = true,
                timeframeFilter = null,
                cooldownScans = 3,
                conditions = ConditionGroup(
                    all = listOf(
                        BooleanCondition(
                            field = BooleanField.IS_DEAD_MARKET,
                            op = BooleanOp.IS,
                            value = false
                        ),
                        BooleanCondition(
                            field = BooleanField.IS_CLEAN_BULL,
                            op = BooleanOp.IS,
                            value = true
                        ),
                        NumericCondition(
                            field = NumericField.TRADE,
                            op = NumericOp.GTE,
                            value = 50.0
                        ),
                        NumericCondition(
                            field = NumericField.CROWD,
                            op = NumericOp.LTE,
                            value = 45.0
                        )
                    )
                ),
                actions = listOf(
                    RecordEventAction(tag = "BULL_TREND_LONG", includeHistoryScans = 10),
                    TagEventAction(tag = "BULL_TREND_LONG", trackOutcomeMinutes = 30)
                )
            ),
            TelemetryRule(
                id = "preset_short_trap_harvester",
                name = "Short Trap Squeeze Harvester",
                enabled = true,
                timeframeFilter = null,
                cooldownScans = 3,
                conditions = ConditionGroup(
                    all = listOf(
                        BooleanCondition(
                            field = BooleanField.IS_DEAD_MARKET,
                            op = BooleanOp.IS,
                            value = false
                        ),
                        NumericCondition(
                            field = NumericField.TRADE,
                            op = NumericOp.GTE,
                            value = 30.0
                        )
                    ),
                    any = listOf(
                        EnumCondition(
                            field = EnumField.FLOW_REGIME,
                            op = EnumOp.EQ,
                            value = "SHORT TRAP"
                        ),
                        EnumCondition(
                            field = EnumField.FLOW_REGIME,
                            op = EnumOp.EQ,
                            value = "BID ABSORPTION"
                        )
                    )
                ),
                actions = listOf(
                    RecordEventAction(tag = "SHORT_TRAP_LONG", includeHistoryScans = 10),
                    TagEventAction(tag = "SHORT_TRAP_LONG", trackOutcomeMinutes = 30)
                )
            ),
            TelemetryRule(
                id = "preset_oi_squeeze_flip",
                name = "OI Squeeze Flip Alert",
                enabled = false,
                timeframeFilter = null,
                cooldownScans = 3,
                conditions = ConditionGroup(
                    all = listOf(
                        EnumCondition(
                            field = EnumField.OI_REGIME,
                            op = EnumOp.CHANGED_FROM_TO,
                            fromValue = "NEW SHORTS",
                            value = "SHORT EXIT",
                            lookbackScans = 1
                        ),
                        NumericCondition(
                            field = NumericField.EFFORT_RATIO,
                            op = NumericOp.GTE,
                            value = 1.3
                        )
                    )
                ),
                actions = listOf(
                    AlertAction(title = "OI Squeeze Flip", priority = "HIGH"),
                    TagEventAction(tag = "OI_SQUEEZE_FLIP", trackOutcomeMinutes = 15)
                )
            ),
            TelemetryRule(
                id = "preset_distribution_fade_sniper",
                name = "Distribution Fade Sniper",
                enabled = false,
                timeframeFilter = null,
                cooldownScans = 4,
                conditions = ConditionGroup(
                    all = listOf(
                        EnumCondition(
                            field = EnumField.CONFIRMED_STAGE,
                            op = EnumOp.EQ,
                            value = "DISTRIBUTION"
                        ),
                        BooleanCondition(
                            field = BooleanField.IS_DEAD_MARKET,
                            op = BooleanOp.IS,
                            value = false
                        ),
                        NumericCondition(
                            field = NumericField.TRADE,
                            op = NumericOp.GTE,
                            value = 25.0
                        ),
                        NumericCondition(
                            field = NumericField.CHANGE_24H_PCT,
                            op = NumericOp.GTE,
                            value = 18.0
                        ),
                        NumericCondition(
                            field = NumericField.CROWD,
                            op = NumericOp.GTE,
                            value = 45.0
                        ),
                        EnumCondition(
                            field = EnumField.OI_REGIME,
                            op = EnumOp.BECAME,
                            value = "LONG EXIT",
                            lookbackScans = 1
                        )
                    )
                ),
                actions = listOf(
                    PaperBotAction(
                        side = "SHORT",
                        maxLeverage = 3,
                        stopLossPct = 2.0,
                        takeProfitPct = 3.0,
                        positionRiskPct = 1.0
                    ),
                    TagEventAction(tag = "DIST_FADE_SNIPER", trackOutcomeMinutes = 30)
                )
            )
        )
    }
}
