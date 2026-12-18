package com.siam.perpradarscanner.telemetry

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.siam.perpradarscanner.data.rule.BulkTrajectoryExportResult
import com.siam.perpradarscanner.data.rule.PaperBotEngine
import com.siam.perpradarscanner.data.rule.RuleEventRecorder
import com.siam.perpradarscanner.data.rule.RuleJson
import com.siam.perpradarscanner.data.rule.RuleStore
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream
import java.lang.ref.WeakReference
import java.net.URI

/**
 * Read-only, signature-protected [ContentProvider] exposing PerpRadarScanner's persisted
 * [com.siam.perpradarscanner.data.rule.TelemetryRule] definitions (`/rules`),
 * tracked outcome telemetry CSV (`/outcomes`), closed paper-bot trades CSV (`/bot_trades`),
 * paper-bot archive JSON (`/bot_archive`), and outcome trajectories CSV (`/trajectories`)
 * to trusted companion apps such as PerpRadarAnalyzer.
 */
class TelemetryProvider : ContentProvider() {

    private val uriMatcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(AUTHORITY, PATH_RULES, CODE_RULES)
        addURI(AUTHORITY, PATH_OUTCOMES, CODE_OUTCOMES)
        addURI(AUTHORITY, PATH_BOT_TRADES, CODE_BOT_TRADES)
        addURI(AUTHORITY, PATH_TRAJECTORIES, CODE_TRAJECTORIES)
        addURI(AUTHORITY, PATH_BOT_ARCHIVE, CODE_BOT_ARCHIVE)
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = when (uriMatcher.match(uri)) {
        CODE_RULES -> MIME_TYPE_JSON
        CODE_OUTCOMES -> MIME_TYPE_CSV
        CODE_BOT_TRADES -> MIME_TYPE_CSV
        CODE_TRAJECTORIES -> MIME_TYPE_CSV
        CODE_BOT_ARCHIVE -> MIME_TYPE_JSON
        else -> null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        validateReadMode(mode)

        val appContext = context?.applicationContext
            ?: throw FileNotFoundException("TelemetryProvider context is unavailable")

        val code = uriMatcher.match(uri)
        if (code == CODE_TRAJECTORIES) {
            val eventsFile = File(appContext.filesDir, RuleEventRecorder.FILE_NAME)
            return openPipeHelper(
                uri,
                MIME_TYPE_CSV,
                null,
                eventsFile
            ) { outputFd, _, _, _, fileArg ->
                runCatching {
                    ParcelFileDescriptor.AutoCloseOutputStream(outputFd).use { outputStream ->
                        if (fileArg != null) {
                            writeTrajectoriesCsvToStream(fileArg, outputStream)
                        }
                    }
                }
            }
        }

        val (mimeType, payload) = when (code) {
            CODE_RULES -> MIME_TYPE_JSON to readRulesJsonPayload(File(appContext.filesDir, RuleStore.FILE_NAME))
            CODE_OUTCOMES -> MIME_TYPE_CSV to readOutcomesCsvPayload(File(appContext.filesDir, RuleEventRecorder.FILE_NAME))
            CODE_BOT_TRADES -> MIME_TYPE_CSV to readClosedPositionsCsvPayload(File(appContext.filesDir, PaperBotEngine.FILE_NAME))
            CODE_BOT_ARCHIVE -> MIME_TYPE_JSON to readBotArchiveJsonPayload(File(appContext.filesDir, PaperBotEngine.FILE_NAME))
            else -> throw FileNotFoundException("Unknown telemetry URI: $uri")
        }

        return openPipeHelper(
            uri,
            mimeType,
            null,
            payload
        ) { outputFd, _, _, _, bytes ->
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(outputFd).use { outputStream ->
                    if (bytes != null) {
                        writePayloadToOutputStream(bytes, outputStream)
                    }
                }
            }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw UnsupportedOperationException("TelemetryProvider is read-only")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        throw UnsupportedOperationException("TelemetryProvider is read-only")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw UnsupportedOperationException("TelemetryProvider is read-only")
    }

    internal enum class TelemetryRoute(val code: Int, val mimeType: String) {
        RULES(CODE_RULES, MIME_TYPE_JSON),
        OUTCOMES(CODE_OUTCOMES, MIME_TYPE_CSV),
        BOT_TRADES(CODE_BOT_TRADES, MIME_TYPE_CSV),
        TRAJECTORIES(CODE_TRAJECTORIES, MIME_TYPE_CSV),
        BOT_ARCHIVE(CODE_BOT_ARCHIVE, MIME_TYPE_JSON)
    }

    companion object {
        const val AUTHORITY = "com.siam.perpradarscanner.telemetry"
        const val PATH_RULES = "rules"
        const val PATH_OUTCOMES = "outcomes"
        const val PATH_BOT_TRADES = "bot_trades"
        const val PATH_TRAJECTORIES = "trajectories"
        const val PATH_BOT_ARCHIVE = "bot_archive"

        const val MIME_TYPE_JSON = "application/json"
        const val MIME_TYPE_CSV = "text/csv"

        const val RULES_URI_STRING = "content://$AUTHORITY/$PATH_RULES"
        const val OUTCOMES_URI_STRING = "content://$AUTHORITY/$PATH_OUTCOMES"
        const val BOT_TRADES_URI_STRING = "content://$AUTHORITY/$PATH_BOT_TRADES"
        const val TRAJECTORIES_URI_STRING = "content://$AUTHORITY/$PATH_TRAJECTORIES"
        const val BOT_ARCHIVE_URI_STRING = "content://$AUTHORITY/$PATH_BOT_ARCHIVE"

        private const val CODE_RULES = 1
        private const val CODE_OUTCOMES = 2
        private const val CODE_BOT_TRADES = 3
        private const val CODE_TRAJECTORIES = 4
        private const val CODE_BOT_ARCHIVE = 5

        internal fun validateReadMode(mode: String) {
            if (mode != "r") {
                throw SecurityException("TelemetryProvider is read-only; mode '$mode' is rejected")
            }
        }

        internal fun resolveRoute(uriString: String): TelemetryRoute? {
            val parsed = runCatching { URI(uriString) }.getOrNull() ?: return null
            if (!"content".equals(parsed.scheme, ignoreCase = true)) return null
            if (parsed.authority != AUTHORITY) return null
            return when (parsed.path) {
                "/$PATH_RULES" -> TelemetryRoute.RULES
                "/$PATH_OUTCOMES" -> TelemetryRoute.OUTCOMES
                "/$PATH_BOT_TRADES" -> TelemetryRoute.BOT_TRADES
                "/$PATH_TRAJECTORIES" -> TelemetryRoute.TRAJECTORIES
                "/$PATH_BOT_ARCHIVE" -> TelemetryRoute.BOT_ARCHIVE
                else -> null
            }
        }

        internal fun getTypeForUriString(uriString: String): String? =
            resolveRoute(uriString)?.mimeType

        private val liveRegistryLock = Any()
        private var liveRuleStoreRef: WeakReference<RuleStore>? = null
        private var liveRecorderRef: WeakReference<RuleEventRecorder>? = null
        private var livePaperBotRef: WeakReference<PaperBotEngine>? = null

        internal fun registerLiveInstances(
            ruleStore: RuleStore,
            ruleEventRecorder: RuleEventRecorder,
            paperBotEngine: PaperBotEngine
        ) {
            synchronized(liveRegistryLock) {
                liveRuleStoreRef = WeakReference(ruleStore)
                liveRecorderRef = WeakReference(ruleEventRecorder)
                livePaperBotRef = WeakReference(paperBotEngine)
            }
        }

        internal fun unregisterLiveInstances(
            ruleStore: RuleStore,
            ruleEventRecorder: RuleEventRecorder,
            paperBotEngine: PaperBotEngine
        ) {
            synchronized(liveRegistryLock) {
                if (liveRuleStoreRef?.get() === ruleStore) {
                    liveRuleStoreRef = null
                }
                if (liveRecorderRef?.get() === ruleEventRecorder) {
                    liveRecorderRef = null
                }
                if (livePaperBotRef?.get() === paperBotEngine) {
                    livePaperBotRef = null
                }
            }
        }

        private fun matchesStorageFile(liveFile: File, targetFile: File): Boolean =
            runCatching { liveFile.canonicalFile == targetFile.canonicalFile }
                .getOrElse { liveFile.absoluteFile == targetFile.absoluteFile }

        internal fun readRulesJsonPayload(rulesFile: File): ByteArray {
            val liveStore = synchronized(liveRegistryLock) { liveRuleStoreRef?.get() }
                ?.takeIf { matchesStorageFile(it.storageFile, rulesFile) }
            val rules = liveStore?.rules?.value ?: RuleStore(rulesFile).rules.value
            return RuleJson.encodeRules(rules).toByteArray(Charsets.UTF_8)
        }

        internal fun readOutcomesCsvPayload(eventsFile: File): ByteArray {
            val liveRecorder = synchronized(liveRegistryLock) { liveRecorderRef?.get() }
                ?.takeIf { matchesStorageFile(it.storageFile, eventsFile) }
            val csv = liveRecorder?.exportOutcomesCsv()
                ?: RuleEventRecorder.exportOutcomesCsvFromFile(eventsFile)
            return csv.toByteArray(Charsets.UTF_8)
        }

        internal fun readClosedPositionsCsvPayload(positionsFile: File): ByteArray {
            val liveBot = synchronized(liveRegistryLock) { livePaperBotRef?.get() }
                ?.takeIf { matchesStorageFile(it.storageFile, positionsFile) }
            return if (liveBot != null) {
                liveBot.exportClosedPositionsCsv().toByteArray(Charsets.UTF_8)
            } else {
                PaperBotEngine.readClosedPositionsCsvPayload(positionsFile)
            }
        }

        internal fun readBotArchiveJsonPayload(positionsFile: File): ByteArray {
            val liveBot = synchronized(liveRegistryLock) { livePaperBotRef?.get() }
                ?.takeIf { matchesStorageFile(it.storageFile, positionsFile) }
            return if (liveBot != null) {
                liveBot.exportArchiveJson().toByteArray(Charsets.UTF_8)
            } else {
                PaperBotEngine.readArchiveJsonPayload(positionsFile)
            }
        }

        internal fun writeTrajectoriesCsvToStream(
            eventsFile: File,
            outputStream: OutputStream
        ): BulkTrajectoryExportResult {
            val liveRecorder = synchronized(liveRegistryLock) { liveRecorderRef?.get() }
                ?.takeIf { matchesStorageFile(it.storageFile, eventsFile) }
            return if (liveRecorder != null) {
                liveRecorder.streamBulkTrajectoriesCsv(outputStream)
            } else {
                RuleEventRecorder.streamBulkTrajectoriesCsvFromFile(eventsFile, outputStream)
            }
        }

        internal fun writePayloadToOutputStream(payload: ByteArray, outputStream: OutputStream) {
            outputStream.write(payload)
            outputStream.flush()
        }
    }
}
