package com.siam.perpradarscanner

import com.siam.perpradarscanner.data.rule.AlertAction
import com.siam.perpradarscanner.data.rule.BooleanCondition
import com.siam.perpradarscanner.data.rule.BooleanField
import com.siam.perpradarscanner.data.rule.CompilerBackendMode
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
import com.siam.perpradarscanner.data.rule.TagEventAction
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LiteRtRuleCompilerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var compiler: LiteRtRuleCompiler

    @Before
    fun setUp() {
        compiler = LiteRtRuleCompiler(modelsDir = File(tempFolder.root, "models"))
    }

    @After
    fun tearDown() {
        compiler.release()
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

        val result = compiler.parseAndValidateRuleJson(fencedOutput, CompilerBackendMode.LITERT_LM)
        assertTrue(result is RuleCompileResult.Success)
        val success = result as RuleCompileResult.Success

        assertEquals(CompilerBackendMode.LITERT_LM, success.backend)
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
        assertFalse(compiler.status.value.isModelInstalled)
        assertFalse(compiler.status.value.isCompiling)

        // System prompt documents schema & limits concisely for ekv1280 without angle-bracket placeholders
        val sysPrompt = compiler.buildSystemPrompt()
        assertTrue("Expected sysPrompt.length < 1800, was ${sysPrompt.length}", sysPrompt.length < 1800)
        assertTrue("Expected sysPrompt.length < 2200, was ${sysPrompt.length}", sysPrompt.length < 2200)
        assertTrue(sysPrompt.contains("TelemetryRule"))
        assertTrue(sysPrompt.contains("paper_bot"))
        assertTrue(sysPrompt.contains("maxLeverage <= 5"))
        assertTrue(sysPrompt.contains("isolatedMarginOnly=true"))
        assertTrue(sysPrompt.contains("IS_A_PLUS_LONG"))
        assertTrue(sysPrompt.contains("DISTRIBUTION"))
        assertFalse(sysPrompt.contains("<NumericField>"))
        assertFalse(sysPrompt.contains("<EnumField>"))
        assertFalse(sysPrompt.contains("<BooleanField>"))
    }

    @Test
    fun compilePromptEmptySetsLastErrorAndClearLastErrorResetsIt() = runTest {
        val res = compiler.compilePrompt("   ")
        assertTrue(res is RuleCompileResult.Failure)
        assertFalse(compiler.status.value.lastError.isNullOrBlank())

        compiler.clearLastError()
        assertEquals(null, compiler.status.value.lastError)
    }
}
