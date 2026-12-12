package com.siam.perpradarscanner.data.rule

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.siam.perpradarscanner.data.model.Timeframe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.Executors

enum class CompilerBackendMode(val label: String) {
    LITERT_LM("LITERT-LM"),
    DETERMINISTIC_FALLBACK("FALLBACK")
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
    val isModelInstalled: Boolean,
    val modelFileName: String?,
    val isCompiling: Boolean = false,
    val lastError: String? = null
)

class LiteRtRuleCompiler(
    private val modelsDir: File,
    private val cacheDir: File? = null,
    private val contentResolver: ContentResolver? = null
) {

    constructor(context: Context) : this(
        modelsDir = File(context.filesDir, MODELS_DIR_NAME),
        cacheDir = context.cacheDir,
        contentResolver = context.contentResolver
    )

    private val engineExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LiteRtRuleCompilerThread").apply { isDaemon = true }
    }
    private val engineDispatcher = engineExecutor.asCoroutineDispatcher()
    private val engineMutex = Mutex()
    private var loadedEngine: Engine? = null
    private var loadedModelPath: String? = null

    private val prettyRuleJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        classDiscriminator = "type"
    }

    private val _status = MutableStateFlow(discoverModelStatus())
    val status: StateFlow<RuleCompilerStatus> = _status.asStateFlow()

    private fun discoverModelFile(): File? {
        if (!modelsDir.exists() || !modelsDir.isDirectory) return null
        return modelsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(MODEL_EXTENSION, ignoreCase = true) && it.length() > 0L }
            ?.maxByOrNull { it.lastModified() }
    }

    private fun discoverModelStatus(lastError: String? = null): RuleCompilerStatus {
        val model = discoverModelFile()
        return RuleCompilerStatus(
            isModelInstalled = model != null,
            modelFileName = model?.name,
            isCompiling = false,
            lastError = lastError
        )
    }

    suspend fun importModelFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = contentResolver
                ?: throw IllegalStateException("ContentResolver is unavailable in this environment.")

            if (!modelsDir.exists()) {
                modelsDir.mkdirs()
            }

            val rawName = queryDisplayName(resolver, uri)
                ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
                ?.takeIf { it.isNotBlank() }
                ?: "rule_model_${System.currentTimeMillis()}$MODEL_EXTENSION"

            val targetName = if (rawName.endsWith(MODEL_EXTENSION, ignoreCase = true)) {
                rawName
            } else {
                "$rawName$MODEL_EXTENSION"
            }

            val tmpFile = File(modelsDir, "$targetName.tmp")
            val targetFile = File(modelsDir, targetName)

            val bytesCopied = resolver.openInputStream(uri)?.use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalArgumentException("Unable to open selected .litertlm file.")

            if (bytesCopied <= 0L) {
                tmpFile.delete()
                throw IllegalArgumentException("Selected .litertlm file is empty.")
            }

            modelsDir.listFiles()
                ?.filter {
                    it.isFile &&
                        it.name.endsWith(MODEL_EXTENSION, ignoreCase = true) &&
                        it.absolutePath != targetFile.absolutePath
                }
                ?.forEach { it.delete() }

            try {
                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }

            releaseEngineOnOwnerThread()
            _status.value = RuleCompilerStatus(
                isModelInstalled = true,
                modelFileName = targetFile.name,
                isCompiling = false,
                lastError = null
            )
            targetFile.name
        }.onFailure { err ->
            _status.update {
                it.copy(
                    isCompiling = false,
                    lastError = err.message ?: "Failed to import .litertlm model."
                )
            }
        }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (col >= 0 && cursor.moveToFirst()) cursor.getString(col) else null
            }
        }.getOrNull()
    }

    fun buildSystemPrompt(): String = buildString {
        appendLine("You are PerpRadarScanner's JSON Rule Compiler.")
        appendLine("Output ONLY one valid TelemetryRule JSON object using exact enum names from the lists below. Never output prose, markdown fences, or placeholder names.")
        appendLine()
        appendLine("Allowed enum values:")
        appendLine("- timeframeFilter: null, \"1m\", \"5m\", \"15m\", \"30m\", \"1h\", \"4h\", \"1D\"")
        appendLine("- NumericField: ${NumericField.entries.joinToString(", ") { it.name }}")
        appendLine("- NumericOp: ${NumericOp.entries.joinToString(", ") { it.name }}")
        appendLine("- EnumField: ${EnumField.entries.joinToString(", ") { it.name }}")
        appendLine("- EnumOp: ${EnumOp.entries.joinToString(", ") { it.name }}")
        appendLine("- CONFIRMED_STAGE values: \"EARLY BULL\", \"ESTABLISHED BULL\", \"LATE-STAGE BULL\", \"BULL EXHAUSTION\", \"DISTRIBUTION\", \"EARLY / ESTABLISHED BEAR\", \"LATE-STAGE BEAR / SQUEEZE RISK\"")
        appendLine("- BEAR_SUB_STAGE values: \"NONE\", \"EARLY_BEAR\", \"ESTABLISHED_BEAR\"")
        appendLine("- OI_REGIME values: \"NEW LONGS\", \"NEW SHORTS\", \"LONG EXIT\", \"SHORT EXIT\", \"NEUTRAL\"")
        appendLine("- FLOW_REGIME values: \"EXPANSIVE BUYING\", \"THIN-ASK DRIFT\", \"BID ABSORPTION\", \"SHORT TRAP\", \"EXPANSIVE SELLING\", \"THIN-BID DROP\", \"ASK ABSORPTION\", \"LONG TRAP\"")
        appendLine("- BooleanField: ${BooleanField.entries.joinToString(", ") { it.name }}")
        appendLine("- BooleanOp: ${BooleanOp.entries.joinToString(", ") { it.name }}")
        appendLine("- RuleAction types: \"alert\" (title, priority: NORMAL or HIGH), \"record_event\" (tag, includeHistoryScans), \"tag_event\" (tag, trackOutcomeMinutes), \"paper_bot\" (side: LONG or SHORT, maxLeverage <= 5, stopLossPct in 0.5..10.0, takeProfitPct >= 0.1, positionRiskPct <= 1.0, isolatedMarginOnly: true)")
        appendLine()
        appendLine("Example 1 (A+ Long Paper Bot):")
        appendLine("Prompt: Long 3x on 15m when A+ long, trade >= 75, crowd <= 35, SL 1.5%, TP 4%, alert")
        appendLine("JSON:")
        appendLine("""{"id":"custom_aplus_long","name":"A+ Long 3x Bot","enabled":true,"timeframeFilter":"15m","cooldownScans":3,"conditions":{"all":[{"type":"boolean","field":"IS_A_PLUS_LONG","op":"IS","value":true},{"type":"numeric","field":"TRADE","op":"GTE","value":75.0},{"type":"numeric","field":"CROWD","op":"LTE","value":35.0}]},"actions":[{"type":"paper_bot","side":"LONG","maxLeverage":3,"stopLossPct":1.5,"takeProfitPct":4.0,"positionRiskPct":1.0,"isolatedMarginOnly":true},{"type":"alert","title":"A+ Long 3x Bot","priority":"HIGH"}]}""")
        appendLine()
        appendLine("Example 2 (DISTRIBUTION Short Paper Bot):")
        appendLine("Prompt: Short 3x when DISTRIBUTION, not dead market, trade >= 30, 24h change >= 18%, crowd >= 50, OI became LONG EXIT, SL 2%, TP 3%, record 10b")
        appendLine("JSON:")
        appendLine("""{"id":"custom_dist_fade","name":"DISTRIBUTION SHORT 3x Bot","enabled":true,"timeframeFilter":null,"cooldownScans":4,"conditions":{"all":[{"type":"enum","field":"CONFIRMED_STAGE","op":"EQ","value":"DISTRIBUTION"},{"type":"boolean","field":"IS_DEAD_MARKET","op":"IS","value":false},{"type":"numeric","field":"TRADE","op":"GTE","value":30.0},{"type":"numeric","field":"CHANGE_24H_PCT","op":"GTE","value":18.0},{"type":"numeric","field":"CROWD","op":"GTE","value":50.0},{"type":"enum","field":"OI_REGIME","op":"BECAME","value":"LONG EXIT","lookbackScans":1}]},"actions":[{"type":"paper_bot","side":"SHORT","maxLeverage":3,"stopLossPct":2.0,"takeProfitPct":3.0,"positionRiskPct":1.0,"isolatedMarginOnly":true},{"type":"record_event","tag":"DISTRIBUTION_FADE","includeHistoryScans":10}]}""")
    }

    fun parseAndValidateRuleJson(
        rawOutput: String,
        backend: CompilerBackendMode = CompilerBackendMode.LITERT_LM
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

        val normalizedTimeframe = decodedRule.timeframeFilter
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { tf ->
                Timeframe.entries.firstOrNull { it.apiValue.equals(tf, ignoreCase = true) }?.apiValue
            }

        val normalizedRule = decodedRule.copy(
            id = decodedRule.id.trim().ifBlank { "custom_${System.currentTimeMillis()}" },
            name = decodedRule.name.trim().ifBlank { "Custom Telemetry Rule" },
            enabled = true,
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

    suspend fun compilePrompt(prompt: String): RuleCompileResult {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            val err = "Enter a natural-language trading rule prompt first."
            _status.update { it.copy(isCompiling = false, lastError = err) }
            return RuleCompileResult.Failure(err)
        }

        _status.update { it.copy(isCompiling = true, lastError = null) }

        val modelFile = discoverModelFile()
        if (modelFile == null) {
            val fallback = compileDeterministicFallback(trimmed)
            val err = (fallback as? RuleCompileResult.Failure)?.reason
            _status.update { it.copy(isModelInstalled = false, modelFileName = null, isCompiling = false, lastError = err) }
            return fallback
        }

        val litertOutcome = runLiteRtInference(modelFile, trimmed)
        val finalResult = when (litertOutcome) {
            is RuleCompileResult.Success -> {
                _status.update {
                    it.copy(
                        isModelInstalled = true,
                        modelFileName = modelFile.name,
                        isCompiling = false,
                        lastError = null
                    )
                }
                litertOutcome
            }
            is RuleCompileResult.Failure -> {
                val fallback = compileDeterministicFallback(trimmed)
                val note = "LiteRT-LM fallback (${litertOutcome.reason})"
                _status.update {
                    it.copy(
                        isModelInstalled = true,
                        modelFileName = modelFile.name,
                        isCompiling = false,
                        lastError = if (fallback is RuleCompileResult.Failure) fallback.reason else note
                    )
                }
                fallback
            }
        }
        return finalResult
    }

    private suspend fun runLiteRtInference(
        modelFile: File,
        userPrompt: String
    ): RuleCompileResult = withContext(engineDispatcher) {
        engineMutex.withLock {
            try {
                val engine = ensureEngineInitializedLocked(modelFile)
                val config = ConversationConfig(
                    systemInstruction = Contents.of(buildSystemPrompt()),
                    samplerConfig = SamplerConfig(
                        topK = 20,
                        topP = 0.9,
                        temperature = 0.1
                    )
                )
                val rawResponse = engine.createConversation(config).use { conversation ->
                    val responseMessage = conversation.sendMessage(userPrompt)
                    val textParts = responseMessage.contents.contents
                        .filterIsInstance<Content.Text>()
                        .joinToString(separator = "") { it.text }
                    textParts.ifBlank { responseMessage.toString() }
                }
                parseAndValidateRuleJson(rawResponse, CompilerBackendMode.LITERT_LM)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                RuleCompileResult.Failure(
                    reason = t.message ?: "LiteRT-LM inference failed."
                )
            }
        }
    }

    private fun ensureEngineInitializedLocked(modelFile: File): Engine {
        val currentEngine = loadedEngine
        if (currentEngine != null && loadedModelPath == modelFile.absolutePath && currentEngine.isInitialized()) {
            return currentEngine
        }

        closeLoadedEngineLocked()

        val cachePath = cacheDir?.absolutePath
        val gpuEngine = runCatching {
            val candidate = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.GPU(),
                    cacheDir = cachePath
                )
            )
            candidate.initialize()
            candidate
        }.getOrNull()

        val initialized = gpuEngine ?: run {
            val cpuCandidate = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = cachePath
                )
            )
            cpuCandidate.initialize()
            cpuCandidate
        }

        loadedEngine = initialized
        loadedModelPath = modelFile.absolutePath
        return initialized
    }

    private fun closeLoadedEngineLocked() {
        val existing = loadedEngine
        loadedEngine = null
        loadedModelPath = null
        if (existing != null) {
            runCatching { existing.close() }
        }
    }

    private suspend fun releaseEngineOnOwnerThread() {
        withContext(engineDispatcher) {
            engineMutex.withLock {
                closeLoadedEngineLocked()
            }
        }
    }

    fun release() {
        engineExecutor.execute {
            closeLoadedEngineLocked()
            engineExecutor.shutdown()
        }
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

        // Numeric field patterns
        extractNumericCondition(
            lower,
            Regex("""(?:trade|tradeability)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.TRADE
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""(?:struct|structural)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.STRUCT
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""(?:tact|tactical)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.TACT
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""(?:inv|inventory)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.INV
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""(?:crowd|crowding)\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.CROWD
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""(?:24h(?:\s*(?:change|chg))?|change\s*24h)\s*(>=|<=|>|<|==|=|at least|above|below|under)?\s*(-?\d+(?:\.\d+)?)\s*%?"""),
            NumericField.CHANGE_24H_PCT,
            defaultOp = NumericOp.GTE
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""effort(?:\s*ratio)?\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)"""),
            NumericField.EFFORT_RATIO
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""oi\s*(?:delta|chg)(?:\s*%)?\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)\s*%?"""),
            NumericField.OI_DELTA_PCT
        )?.let { allConditions.add(it) }

        extractNumericCondition(
            lower,
            Regex("""oi\s*20b(?:\s*%)?\s*(>=|<=|>|<|==|=|at least|above|below|under)\s*(-?\d+(?:\.\d+)?)\s*%?"""),
            NumericField.OI_20B_PCT
        )?.let { allConditions.add(it) }

        // OI Regime transitions & checks
        val changedOiMatch = Regex(
            """oi(?:\s*regime)?\s*(?:changed\s+)?from\s+(new shorts|new longs|long exit|short exit|neutral)\s+to\s+(new shorts|new longs|long exit|short exit|neutral)"""
        ).find(lower)
        if (changedOiMatch != null) {
            allConditions.add(
                EnumCondition(
                    field = EnumField.OI_REGIME,
                    op = EnumOp.CHANGED_FROM_TO,
                    value = changedOiMatch.groupValues[2].uppercase(Locale.US),
                    fromValue = changedOiMatch.groupValues[1].uppercase(Locale.US),
                    lookbackScans = 1
                )
            )
        } else {
            val becameOiMatch = Regex(
                """oi(?:\s*regime)?\s*(?:became|flipped\s+to|->|to)\s*(long exit|short exit|new longs|new shorts|neutral)"""
            ).find(lower)
            if (becameOiMatch != null) {
                allConditions.add(
                    EnumCondition(
                        field = EnumField.OI_REGIME,
                        op = EnumOp.BECAME,
                        value = becameOiMatch.groupValues[1].uppercase(Locale.US),
                        lookbackScans = 1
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
                reason = "Could not recognize telemetry conditions. Try phrases like 'EARLY BULL', 'DISTRIBUTION', 'trade >= 70', 'crowd <= 35', 'OI became LONG EXIT', or 'A+ long'."
            )
        }

        // Actions detection
        val actions = ArrayList<RuleAction>()
        val baseTag = buildTagFromPrompt(lower, allConditions)

        val recordMatch = Regex("""\brecord(?:\s+(\d+)\s*b(?:ars?)?)?\b""").find(lower)
        if (recordMatch != null) {
            val bars = recordMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 10) ?: 10
            actions.add(RecordEventAction(tag = baseTag, includeHistoryScans = bars))
        }

        val tagMatch = Regex("""\b(?:tag|track|outcome)\s*\+?(\d+)\s*m\b""").find(lower)
        if (tagMatch != null) {
            val mins = tagMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 1440) ?: 30
            actions.add(TagEventAction(tag = baseTag, trackOutcomeMinutes = mins))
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

    companion object {
        const val MODELS_DIR_NAME = "models"
        const val MODEL_EXTENSION = ".litertlm"
    }
}
