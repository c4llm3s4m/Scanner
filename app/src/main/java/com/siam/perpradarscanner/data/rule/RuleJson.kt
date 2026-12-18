package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.json.Json

object RuleJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    val prettyJson: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        classDiscriminator = "type"
    }

    fun encodeRules(rules: List<TelemetryRule>): String =
        json.encodeToString(rules)

    fun encodeRulePretty(rule: TelemetryRule): String =
        prettyJson.encodeToString(rule)

    fun decodeRules(raw: String): List<TelemetryRule> =
        json.decodeFromString(raw)
}
