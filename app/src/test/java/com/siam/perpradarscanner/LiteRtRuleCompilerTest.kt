package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanField
import com.siam.perpradarscanner.data.rule.CompilerBackendMode
import com.siam.perpradarscanner.data.rule.ConditionGroup
import com.siam.perpradarscanner.data.rule.EnumCondition
import com.siam.perpradarscanner.data.rule.EnumField
import com.siam.perpradarscanner.data.rule.EnumOp
import com.siam.perpradarscanner.data.rule.LiteRtRuleCompiler
import com.siam.perpradarscanner.data.rule.NumericCondition
import com.siam.perpradarscanner.data.rule.NumericField
import com.siam.perpradarscanner.data.rule.NumericOp
import com.siam.perpradarscanner.data.rule.PaperBotAction
import com.siam.perpradarscanner.data.rule.RecordEventAction
import com.siam.perpradarscanner.data.rule.RuleCompileResult
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.TagEventAction
import com.siam.perpradarscanner.data.rule.TelemetryRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LiteRtRuleCompilerTest {

    private lateinit var compiler: LiteRtRuleCompiler

    @Before
    fun setUp() {
        compiler = LiteRtRuleCompiler()
    }

    @Test
    fun parseAndValidateRuleJson_handlesFencedObject_array_andClampsMaliciousBot() {
        val fencedOutput = """
            Here is your compiled rule:
            ```json
            {
              "id": "",
              "name": "",
              "enabled": false,
              "timeframeFilter": "15m",
              "cooldownScans": 0,
              "conditions": {
                "all": [
                  {"type": "enum", "field": "CONFIRMED_STAGE", "op": "EQ", "value": "EARLY BULL"},
                  {"type": "numeric", "field": "TRADE", "op": "GTE", "value": 75.0}
                ]
              },
              "actions": [
                {
                  "type": "paper_bot",
                  "side": "long",
                  "maxLeverage": 25,
                  "stopLossPct": 0.1,
                  "takeProfitPct": 4.5,
                  "positionRiskPct": 9.0,
                  "isolatedMarginOnly": false
                }
              ]
            }
            ```
        """.trimIndent()

        val result = compiler.parseAndValidateRuleJson(fencedOutput)
        assertTrue(result is RuleCompileResult.Success)
        val success = result as RuleCompileResult.Success

        assertEquals(CompilerBackendMode.DETERMINISTIC_FALLBACK, success.backend)
        assertTrue(success.rule.id.startsWith("custom_"))
        assertEquals("Custom Telemetry Rule", success.rule.name)
        assertTrue(success.rule.enabled)
        assertEquals("15m", success.rule.timeframeFilter)
        assertEquals(1, success.rule.cooldownScans)

        val bot = success.rule.actions.single() as PaperBotAction
        assertEquals("LONG", bot.side)
        assertEquals(PaperBotAction.MAX_LEVERAGE, bot.maxLeverage)
        assertEquals(PaperBotAction.MIN_SL_PCT, bot.stopLossPct, 1e-9)
        assertEquals(PaperBotAction.MAX_POSITION_RISK_PCT, bot.positionRiskPct, 1e-9)
        assertTrue(bot.isolatedMarginOnly)

        // Single-element JSON array also decodes cleanly
        val arrayJson = """
            [
              {
                "id": "arr_rule_1",
                "name": "Array Wrapped Rule",
                "conditions": {
                  "any": [{"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "IS", "value": true}]
                },
                "actions": [{"type": "alert", "title": "A+ Long!", "priority": "HIGH"}]
              }
            ]
        """.trimIndent()
        val arrayResult = compiler.parseAndValidateRuleJson(arrayJson)
        assertTrue(arrayResult is RuleCompileResult.Success)
        assertEquals("arr_rule_1", (arrayResult as RuleCompileResult.Success).rule.id)
    }

    @Test
    fun parseAndValidateRuleJson_rejectsMalformedEmptyConditionsOrEmptyActions() {
        assertTrue(compiler.parseAndValidateRuleJson("not json at all") is RuleCompileResult.Failure)

        val emptyConditions = """
            {
              "id": "empty_conds",
              "name": "No Conds",
              "conditions": {"all": [], "any": []},
              "actions": [{"type": "alert", "title": "Alert"}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(emptyConditions) is RuleCompileResult.Failure)

        val emptyActions = """
            {
              "id": "empty_acts",
              "name": "No Actions",
              "conditions": {"all": [{"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "IS", "value": true}]},
              "actions": []
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(emptyActions) is RuleCompileResult.Failure)
    }

    @Test
    fun compileDeterministicFallback_parsesBullish_distributionFade_andClampedPaperBotPrompts() = runTest {
        val bullishPrompt = "Alert and record 8b when 15m EARLY BULL, trade >= 75, crowd <= 35, active vol, tag +45m"
        val bullResult = compiler.compilePrompt(bullishPrompt)
        assertTrue(bullResult is RuleCompileResult.Success)
        val bullRule = (bullResult as RuleCompileResult.Success).rule
        assertEquals(CompilerBackendMode.DETERMINISTIC_FALLBACK, bullResult.backend)
        assertEquals("15m", bullRule.timeframeFilter)

        assertTrue(bullRule.conditions.all.contains(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "EARLY BULL")))
        assertTrue(bullRule.conditions.all.contains(NumericCondition(NumericField.TRADE, NumericOp.GTE, 75.0)))
        assertTrue(bullRule.conditions.all.contains(NumericCondition(NumericField.CROWD, NumericOp.LTE, 35.0)))
        assertTrue(bullRule.conditions.all.contains(BooleanCondition(BooleanField.IS_DEAD_MARKET, com.siam.perpradarscanner.data.rule.BooleanOp.IS, false)))

        val rec = bullRule.actions.filterIsInstance<RecordEventAction>().single()
        val tag = bullRule.actions.filterIsInstance<TagEventAction>().single()
        val alert = bullRule.actions.filterIsInstance<AlertAction>().single()
        assertEquals(8, rec.includeHistoryScans)
        assertEquals(45, tag.trackOutcomeMinutes)
        assertTrue(alert.title.isNotBlank())

        val fadePrompt = "Short 3x when DISTRIBUTION, trade >= 30, crowd >= 50, 24h change >= 18%, OI became LONG EXIT, SL 2%, TP 3%"
        val fadeResult = compiler.compileDeterministicFallback(fadePrompt)
        assertTrue(fadeResult is RuleCompileResult.Success)
        val fadeRule = (fadeResult as RuleCompileResult.Success).rule
        assertTrue(fadeRule.conditions.all.contains(EnumCondition(EnumField.CONFIRMED_STAGE, EnumOp.EQ, "DISTRIBUTION")))
        assertTrue(fadeRule.conditions.all.contains(NumericCondition(NumericField.CHANGE_24H_PCT, NumericOp.GTE, 18.0)))
        assertTrue(fadeRule.conditions.all.contains(EnumCondition(EnumField.OI_REGIME, EnumOp.BECAME, "LONG EXIT", lookbackScans = 1)))

        val bot = fadeRule.actions.filterIsInstance<PaperBotAction>().single()
        assertEquals("SHORT", bot.side)
        assertEquals(3, bot.maxLeverage)
        assertEquals(2.0, bot.stopLossPct, 1e-9)
        assertEquals(3.0, bot.takeProfitPct, 1e-9)

        // Unsafe leverage & SL requested via prompt still get clamped
        val unsafeBotPrompt = "Paper bot long 20x when A+ long, sl 0.2%, tp 4%"
        val clampedResult = compiler.compileDeterministicFallback(unsafeBotPrompt) as RuleCompileResult.Success
        val clampedBot = clampedResult.rule.actions.filterIsInstance<PaperBotAction>().single()
        assertEquals("LONG", clampedBot.side)
        assertEquals(PaperBotAction.MAX_LEVERAGE, clampedBot.maxLeverage)
        assertEquals(PaperBotAction.MIN_SL_PCT, clampedBot.stopLossPct, 1e-9)

        // Gibberish prompt fails cleanly
        val failResult = compiler.compileDeterministicFallback("hello world nothing matches")
        assertTrue(failResult is RuleCompileResult.Failure)
        assertFalse(compiler.status.value.isCompiling)
    }

    @Test
    fun compilePromptEmptySetsLastErrorAndClearLastErrorResetsIt() = runTest {
        val res = compiler.compilePrompt("   ")
        assertTrue(res is RuleCompileResult.Failure)
        assertFalse(compiler.status.value.lastError.isNullOrBlank())

        compiler.clearLastError()
        assertEquals(null, compiler.status.value.lastError)
    }

    @Test
    fun compileDeterministicFallback_parsesPrePostTrackDirectives_andRejectsOutOfRangeWithoutClamping() {
        val preZero = compiler.compileDeterministicFallback("Alert when 15m EARLY BULL, pre 0b")
            as RuleCompileResult.Success
        val preZeroRec = preZero.rule.actions.filterIsInstance<RecordEventAction>().single()
        assertEquals(0, preZeroRec.preTriggerScans)
        assertEquals(null, preZeroRec.postTriggerScans)
        assertTrue(preZero.rule.actions.none { it is TagEventAction })

        val preFive = compiler.compileDeterministicFallback("Alert when 15m EARLY BULL, pre 5b")
            as RuleCompileResult.Success
        assertEquals(5, preFive.rule.actions.filterIsInstance<RecordEventAction>().single().preTriggerScans)

        val recordTenPre = compiler.compileDeterministicFallback(
            "When 5m A+ long, record 10 pre-trigger scans, track outcome 60m"
        ) as RuleCompileResult.Success
        assertEquals(10, recordTenPre.rule.actions.filterIsInstance<RecordEventAction>().single().preTriggerScans)
        assertEquals(60, recordTenPre.rule.actions.filterIsInstance<TagEventAction>().single().trackOutcomeMinutes)

        val postOver = compiler.compileDeterministicFallback("Alert when 5m EARLY BULL, post 12b over 30m")
            as RuleCompileResult.Success
        assertTrue(postOver.rule.actions.none { it is RecordEventAction })
        val postTag = postOver.rule.actions.filterIsInstance<TagEventAction>().single()
        assertEquals(30, postTag.trackOutcomeMinutes)
        assertEquals(12, postTag.postTriggerScans)

        val postDefaultHorizon = compiler.compileDeterministicFallback("Alert when 5m EARLY BULL, post 8b")
            as RuleCompileResult.Success
        val postDefaultTag = postDefaultHorizon.rule.actions.filterIsInstance<TagEventAction>().single()
        assertEquals(30, postDefaultTag.trackOutcomeMinutes)
        assertEquals(8, postDefaultTag.postTriggerScans)

        val combined = compiler.compileDeterministicFallback("Alert when 15m EARLY BULL, pre 5b, post 15b over 45m")
            as RuleCompileResult.Success
        val combRec = combined.rule.actions.filterIsInstance<RecordEventAction>().single()
        val combTag = combined.rule.actions.filterIsInstance<TagEventAction>().single()
        assertEquals(5, combRec.preTriggerScans)
        assertEquals(15, combRec.postTriggerScans)
        assertEquals(45, combTag.trackOutcomeMinutes)
        assertEquals(15, combTag.postTriggerScans)

        // Explicit out-of-range directives MUST fail cleanly (never silently clamp)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, pre 31b") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, pre -1b") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Record 50b when EARLY BULL") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, post 16b") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, post -1b") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, track outcome 2000m") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, track outcome 0m") is RuleCompileResult.Failure)
    }

    @Test
    fun compileDeterministicFallback_parsesMultiScanHistoricalComparisons_andRejectsUnsupportedLookbacks() {
        val deltaPrompt = "Alert when 15m EARLY BULL, struct delta >= 15 over 5b, oi delta <= -1.5 over 4 scans"
        val deltaRes = compiler.compileDeterministicFallback(deltaPrompt) as RuleCompileResult.Success
        val conds = deltaRes.rule.conditions.all
        assertTrue(conds.contains(NumericCondition(NumericField.STRUCT, NumericOp.DELTA_GTE, 15.0, lookbackScans = 5)))
        assertTrue(conds.contains(NumericCondition(NumericField.OI_DELTA_PCT, NumericOp.DELTA_LTE, -1.5, lookbackScans = 4)))
        // Ensure multi-scan "oi delta <= -1.5 over 4 scans" was masked before single-bar OI_DELTA_PCT extraction
        assertEquals(1, conds.count { it is NumericCondition && it.field == NumericField.OI_DELTA_PCT })
        // Multi-scan historical conditions must NOT force pre-trigger persistence
        assertTrue(deltaRes.rule.actions.none { it is RecordEventAction })

        val becamePrompt = "Alert when 5m OI became LONG EXIT within 3b, a+ long became true over 3b"
        val becameRes = compiler.compileDeterministicFallback(becamePrompt) as RuleCompileResult.Success
        val becameConds = becameRes.rule.conditions.all
        assertTrue(becameConds.contains(EnumCondition(EnumField.OI_REGIME, EnumOp.BECAME, "LONG EXIT", lookbackScans = 3)))
        assertTrue(
            becameConds.contains(
                BooleanCondition(
                    BooleanField.IS_A_PLUS_LONG,
                    com.siam.perpradarscanner.data.rule.BooleanOp.BECAME,
                    true,
                    lookbackScans = 3
                )
            )
        )
        assertEquals(
            1,
            becameConds.count { it is BooleanCondition && it.field == BooleanField.IS_A_PLUS_LONG }
        )

        // Unsupported lookbacks & ambiguous rolling stats must be rejected
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, struct delta >= 10 over 15b") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, trade >= 70, t-12") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, struct rolling average >= 70") is RuleCompileResult.Failure)
        assertTrue(compiler.compileDeterministicFallback("Alert when EARLY BULL, struct delta > 15 over 5b") is RuleCompileResult.Failure)
    }

    @Test
    fun parseAndValidateRuleJson_rejectsOutOfRangeRecordingOverridesAndLookbacks() {
        val badPreJson = """
            {
              "id": "bad_pre",
              "name": "Bad Pre",
              "conditions": {"all": [{"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "IS", "value": true}]},
              "actions": [{"type": "record_event", "tag": "X", "preTriggerScans": 31}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(badPreJson) is RuleCompileResult.Failure)

        val badPostJson = """
            {
              "id": "bad_post",
              "name": "Bad Post",
              "conditions": {"all": [{"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "IS", "value": true}]},
              "actions": [{"type": "tag_event", "tag": "X", "trackOutcomeMinutes": 30, "postTriggerScans": 16}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(badPostJson) is RuleCompileResult.Failure)

        val badTrackJson = """
            {
              "id": "bad_track",
              "name": "Bad Track",
              "conditions": {"all": [{"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "IS", "value": true}]},
              "actions": [{"type": "tag_event", "tag": "X", "trackOutcomeMinutes": 1441}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(badTrackJson) is RuleCompileResult.Failure)

        val badNumericLookback = """
            {
              "id": "bad_lb_num",
              "name": "Bad Num LB",
              "conditions": {"all": [{"type": "numeric", "field": "STRUCT", "op": "DELTA_GTE", "value": 5.0, "lookbackScans": 10}]},
              "actions": [{"type": "alert", "title": "Alert"}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(badNumericLookback) is RuleCompileResult.Failure)

        val badEnumLookback = """
            {
              "id": "bad_lb_enum",
              "name": "Bad Enum LB",
              "conditions": {"all": [{"type": "enum", "field": "OI_REGIME", "op": "BECAME", "value": "LONG EXIT", "lookbackScans": 0}]},
              "actions": [{"type": "alert", "title": "Alert"}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(badEnumLookback) is RuleCompileResult.Failure)

        val badBoolLookback = """
            {
              "id": "bad_lb_bool",
              "name": "Bad Bool LB",
              "conditions": {"all": [{"type": "boolean", "field": "IS_A_PLUS_LONG", "op": "BECAME", "value": true, "lookbackScans": 10}]},
              "actions": [{"type": "alert", "title": "Alert"}]
            }
        """.trimIndent()
        assertTrue(compiler.parseAndValidateRuleJson(badBoolLookback) is RuleCompileResult.Failure)
    }

    @Test
    fun validateEditedRuleJson_preservesOriginalIdAndEnabledFlag_acrossRoundTrip() {
        val original = TelemetryRule(
            id = "keep_outcome_history_id",
            name = "Original Rule",
            enabled = false,
            timeframeFilter = "5m",
            cooldownScans = 6,
            conditions = ConditionGroup(
                all = listOf(
                    NumericCondition(field = NumericField.TRADE, op = NumericOp.GTE, value = 25.0)
                )
            ),
            actions = listOf(
                TagEventAction(tag = "KEEP_TAG", trackOutcomeMinutes = 30)
            )
        )

        val serialized = RuleJson.encodeRulePretty(original)
        val edited = serialized
            .replace("\"id\": \"keep_outcome_history_id\"", "\"id\": \"attempted_rename_id\"")
            .replace("\"name\": \"Original Rule\"", "\"name\": \"Edited Rule Name\"")
            .replace("\"timeframeFilter\": \"5m\"", "\"timeframeFilter\": \"1m\"")
            .replace("25.0", "40.0")

        val result = compiler.validateEditedRuleJson(original.id, edited)
        assertTrue(result is RuleCompileResult.Success)
        val saved = (result as RuleCompileResult.Success).rule
        assertEquals("keep_outcome_history_id", saved.id)
        assertEquals("Edited Rule Name", saved.name)
        assertFalse(saved.enabled)
        assertEquals("1m", saved.timeframeFilter)
        assertEquals(6, saved.cooldownScans)
        val cond = saved.conditions.all.single() as NumericCondition
        assertEquals(40.0, cond.value, 1e-9)

        // Switching timeframeFilter to null ("ANY") preserves ID and clears filter
        val clearedTfJson = RuleJson.encodeRulePretty(saved)
            .replace("\"timeframeFilter\": \"1m\"", "\"timeframeFilter\": null")
        val clearedResult = compiler.validateEditedRuleJson(original.id, clearedTfJson)
        assertTrue(clearedResult is RuleCompileResult.Success)
        val clearedRule = (clearedResult as RuleCompileResult.Success).rule
        assertEquals("keep_outcome_history_id", clearedRule.id)
        assertEquals(null, clearedRule.timeframeFilter)

        // Invalid edited JSON returns Failure without throwing
        val badEdit = compiler.validateEditedRuleJson(original.id, "{\"conditions\": {\"all\": []}}")
        assertTrue(badEdit is RuleCompileResult.Failure)
    }
}
