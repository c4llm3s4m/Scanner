package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.json.Json

object RuleJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encodeRules(rules: List<TelemetryRule>): String =
        json.encodeToString(rules)

    fun decodeRules(raw: String): List<TelemetryRule> =
        json.decodeFromString(raw)
}
