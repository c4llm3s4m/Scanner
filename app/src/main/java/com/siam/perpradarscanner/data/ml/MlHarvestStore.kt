package com.siam.perpradarscanner.data.ml

import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.rule.MarketContextSnapshot
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal data class MlHarvestSchemaAdapter(
    val schemaVersion: Int = MlHarvestCsvSchema.SCHEMA_VERSION,
    val headerLine: String = MlHarvestCsvSchema.headerLine,
    val headerFingerprint: String = MlHarvestCsvSchema.headerFingerprint,
    val schemaDoc: MlHarvestSchemaDoc = MlHarvestCsvSchema.schemaDoc,
    val formatRow: (String, MlHarvestRowInput, MarketContextSnapshot?) -> String = MlHarvestCsvSchema::formatRow
)

class MlHarvestStore internal constructor(
    private val baseDir: File,
    private val appVersion: String = "PerpRadarScanner",
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val usableSpaceProvider: (File) -> Long = { dir -> dir.usableSpace },
    private val schemaAdapter: MlHarvestSchemaAdapter = MlHarvestSchemaAdapter()
) {
    constructor(
        baseDir: File,
        appVersion: String = "PerpRadarScanner"
    ) : this(
        baseDir = baseDir,
        appVersion = appVersion,
        clockMs = { System.currentTimeMillis() },
        usableSpaceProvider = { dir -> dir.usableSpace },
        schemaAdapter = MlHarvestSchemaAdapter()
    )

    private val lock = Any()
    private val spoolDir = File(baseDir, "spool")
    private val archivesDir = File(baseDir, "archives")
    private val configFile = File(baseDir, "config.json")
    private val stateFile = File(baseDir, "state.json")

    private val jsonPretty = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val jsonCompact = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val archiveManifestCache = ConcurrentHashMap<String, Pair<String, MlHarvestManifest>>()

    private var config: MlHarvestConfig
    private var state: MlHarvestState

    init {
        baseDir.mkdirs()
        spoolDir.mkdirs()
        archivesDir.mkdirs()
        config = loadConfigLocked()
        state = loadStateLocked()
    }

    fun getConfig(): MlHarvestConfig = synchronized(lock) { config }

    fun getState(): MlHarvestState = synchronized(lock) { state }

    fun updateConfig(transform: (MlHarvestConfig) -> MlHarvestConfig): MlHarvestConfig = synchronized(lock) {
        val next = transform(config)
        val sanitized = next.copy(
            retentionDays = next.retentionDays.coerceAtLeast(1),
            minFreeSpaceMb = next.minFreeSpaceMb.coerceAtLeast(10L)
        )
        config = sanitized
        saveConfigLocked(sanitized)
        sanitized
    }

    fun catchUpAndSealCompletedDays(): MlHarvestStatusSnapshot = synchronized(lock) {
        val nowMs = clockMs()
        rolloverAndCatchUpIfNeededLocked(nowMs)
        buildStatusSnapshotLocked()
    }

    fun recordBatch(
        rows: List<MlHarvestRowInput>,
        marketContext: MarketContextSnapshot?,
        metaEvents: List<MlHarvestMetaEvent> = emptyList()
    ): MlHarvestStatusSnapshot = synchronized(lock) {
        val nowMs = clockMs()
        rolloverAndCatchUpIfNeededLocked(nowMs)

        val currentDate = state.activeUtcDate.ifBlank { utcDateFor(nowMs) }
        if (!config.enabled) {
            return@synchronized buildStatusSnapshotLocked()
        }

        val dayDir = File(spoolDir, currentDate)
        val minBytes = config.minFreeSpaceMb * 1024L * 1024L
        val availableBytes = usableSpaceProvider(baseDir)
        if (availableBytes < minBytes) {
            val detail = "availableMb=${availableBytes / (1024L * 1024L)}, requiredMb=${config.minFreeSpaceMb}"
            dayDir.mkdirs()
            runCatching {
                appendMetaEventsLocked(
                    dayDir = dayDir,
                    events = metaEvents + MlHarvestMetaEvent(
                        tsMs = nowMs,
                        utcDate = currentDate,
                        eventType = MlHarvestMetaEventType.DISK_LOW,
                        detail = detail
                    )
                )
            }
            val addedFailures = metaEvents.count { it.eventType == MlHarvestMetaEventType.SYMBOL_FAILURE }
            val addedRateLimits = metaEvents.count { it.eventType == MlHarvestMetaEventType.RATE_LIMIT_STATE }
            state = state.copy(
                activeUtcDate = currentDate,
                totalFailuresToday = state.totalFailuresToday + addedFailures,
                totalRateLimitEventsToday = state.totalRateLimitEventsToday + addedRateLimits,
                lastError = "Low disk space ($detail)"
            )
            runCatching { saveStateLocked(state) }
            return@synchronized buildStatusSnapshotLocked()
        }

        dayDir.mkdirs()
        ensureSchemaDocFileLocked(dayDir, "schema_v${schemaAdapter.schemaVersion}.json")

        val extraMeta = ArrayList<MlHarvestMetaEvent>(metaEvents.size + 2)
        extraMeta.addAll(metaEvents)

        val updatedLastClose = state.lastBarCloseMsByKey.toMutableMap()
        val updatedRowsToday = state.totalRowsTodayByTf.toMutableMap()

        val seenBatchClose = updatedLastClose.toMutableMap()
        val rowsByTf = LinkedHashMap<String, MutableList<MlHarvestRowInput>>()
        for (input in rows) {
            val effectiveCapturedAtMs = effectiveCapturedAtMs(input.row, input.capturedAtMs)
            if (input.closedCandle.closeTime > effectiveCapturedAtMs - CLOSE_SETTLE_MARGIN_MS) {
                extraMeta.add(
                    MlHarvestMetaEvent(
                        tsMs = effectiveCapturedAtMs,
                        utcDate = currentDate,
                        eventType = MlHarvestMetaEventType.OPEN_CANDLE_SKIPPED,
                        symbol = input.row.symbol,
                        tf = input.row.timeframe.lowercase(Locale.US),
                        detail = "closedCandle closeTime=${input.closedCandle.closeTime} within settle margin of effectiveCapturedAtMs=$effectiveCapturedAtMs"
                    )
                )
                continue
            }
            val sym = input.row.symbol
            val tf = input.row.timeframe.lowercase(Locale.US)
            val key = "$sym|$tf"
            val prevCloseMs = seenBatchClose[key] ?: 0L
            if (input.closedCandle.closeTime <= prevCloseMs) {
                continue
            }
            seenBatchClose[key] = input.closedCandle.closeTime
            rowsByTf.getOrPut(tf) { ArrayList() }.add(input)
        }

        var wroteAnyRows = false
        for ((tf, tfRows) in rowsByTf) {
            if (tfRows.isEmpty()) continue
            val csvFile = resolveTargetCsvFileLocked(
                dayDir = dayDir,
                tf = tf,
                nowMs = nowMs,
                utcDate = currentDate,
                extraMeta = extraMeta
            )
            BufferedWriter(OutputStreamWriter(FileOutputStream(csvFile, true), Charsets.UTF_8)).use { writer ->
                for (input in tfRows) {
                    val line = schemaAdapter.formatRow(currentDate, input, marketContext)
                    writer.write(line)
                    writer.newLine()
                    val key = "${input.row.symbol}|${input.row.timeframe.lowercase(Locale.US)}"
                    val prevClose = updatedLastClose[key] ?: 0L
                    if (input.closedCandle.closeTime > prevClose) {
                        updatedLastClose[key] = input.closedCandle.closeTime
                    }
                    updatedRowsToday[tf] = (updatedRowsToday[tf] ?: 0) + 1
                    wroteAnyRows = true
                }
                writer.flush()
            }
        }

        if (extraMeta.isNotEmpty()) {
            appendMetaEventsLocked(dayDir, extraMeta)
        }

        val addedFailures = extraMeta.count { it.eventType == MlHarvestMetaEventType.SYMBOL_FAILURE }
        val addedRateLimits = extraMeta.count { it.eventType == MlHarvestMetaEventType.RATE_LIMIT_STATE }
        if (wroteAnyRows || extraMeta.isNotEmpty() || state.activeUtcDate != currentDate) {
            state = state.copy(
                lastBarCloseMsByKey = updatedLastClose,
                activeUtcDate = currentDate,
                totalRowsTodayByTf = updatedRowsToday,
                totalFailuresToday = state.totalFailuresToday + addedFailures,
                totalRateLimitEventsToday = state.totalRateLimitEventsToday + addedRateLimits,
                lastCaptureAtMs = if (wroteAnyRows) nowMs else state.lastCaptureAtMs,
                lastError = null
            )
            saveStateLocked(state)
        }

        buildStatusSnapshotLocked()
    }

    fun logMetaEvents(events: List<MlHarvestMetaEvent>): MlHarvestStatusSnapshot = synchronized(lock) {
        if (events.isEmpty()) return@synchronized buildStatusSnapshotLocked()
        val nowMs = clockMs()
        rolloverAndCatchUpIfNeededLocked(nowMs)
        val currentDate = state.activeUtcDate.ifBlank { utcDateFor(nowMs) }
        val dayDir = File(spoolDir, currentDate).apply { mkdirs() }
        appendMetaEventsLocked(dayDir, events)
        val addedFailures = events.count { it.eventType == MlHarvestMetaEventType.SYMBOL_FAILURE }
        val addedRateLimits = events.count { it.eventType == MlHarvestMetaEventType.RATE_LIMIT_STATE }
        if (addedFailures > 0 || addedRateLimits > 0) {
            state = state.copy(
                totalFailuresToday = state.totalFailuresToday + addedFailures,
                totalRateLimitEventsToday = state.totalRateLimitEventsToday + addedRateLimits
            )
            saveStateLocked(state)
        }
        buildStatusSnapshotLocked()
    }

    fun sealPartialSnapshot(utcDate: String? = null): Result<MlHarvestArchiveInfo> = synchronized(lock) {
        runCatching {
            val nowMs = clockMs()
            val targetDate = utcDate?.takeIf { DATE_REGEX.matches(it) }
                ?: state.activeUtcDate.takeIf { it.isNotBlank() }
                ?: utcDateFor(nowMs)
            val dayDir = File(spoolDir, targetDate)
            if (!dayDir.exists() || !dayDir.isDirectory) {
                error("No active spool directory for $targetDate")
            }
            val csvFiles = dayDir.listFiles { f -> f.isFile && f.name.startsWith("bars_") && f.name.endsWith(".csv") }
                .orEmpty()
            if (csvFiles.isEmpty()) {
                error("No harvested CSV files in spool for $targetDate yet")
            }
            val archiveFile = sealSpoolDirectoryLocked(
                dayDir = dayDir,
                utcDate = targetDate,
                isPartialSnapshot = true,
                nowMs = nowMs
            )
            appendMetaEventsLocked(
                dayDir = dayDir,
                events = listOf(
                    MlHarvestMetaEvent(
                        tsMs = nowMs,
                        utcDate = targetDate,
                        eventType = MlHarvestMetaEventType.SEAL_COMPLETED,
                        detail = "partialArchive=${archiveFile.name}"
                    )
                )
            )
            buildArchiveInfo(archiveFile)
        }
    }

    fun deleteArchive(archiveFile: File): Boolean = synchronized(lock) {
        val canonicalArchives = archivesDir.canonicalFile
        val target = archiveFile.canonicalFile
        if (target.parentFile != canonicalArchives) return@synchronized false
        val deleted = target.delete()
        if (deleted) {
            archiveManifestCache.remove(target.name)
        }
        deleted
    }

    fun statusSnapshot(): MlHarvestStatusSnapshot = synchronized(lock) {
        buildStatusSnapshotLocked()
    }

    private fun rolloverAndCatchUpIfNeededLocked(nowMs: Long) {
        val currentDate = utcDateFor(nowMs)
        val dayDirs = spoolDir.listFiles { file ->
            file.isDirectory && DATE_REGEX.matches(file.name) && file.name < currentDate
        }?.sortedBy { it.name }.orEmpty()

        for (oldDir in dayDirs) {
            val oldDate = oldDir.name
            val sealResult = runCatching {
                sealSpoolDirectoryLocked(
                    dayDir = oldDir,
                    utcDate = oldDate,
                    isPartialSnapshot = false,
                    nowMs = nowMs
                )
            }
            sealResult.onSuccess { sealedFile ->
                oldDir.deleteRecursively()
                val todayDir = File(spoolDir, currentDate).apply { mkdirs() }
                runCatching {
                    appendMetaEventsLocked(
                        dayDir = todayDir,
                        events = listOf(
                            MlHarvestMetaEvent(
                                tsMs = nowMs,
                                utcDate = currentDate,
                                eventType = MlHarvestMetaEventType.SEAL_COMPLETED,
                                detail = "sealedDate=$oldDate archive=${sealedFile.name}"
                            )
                        )
                    )
                }
            }.onFailure { err ->
                runCatching {
                    appendMetaEventsLocked(
                        dayDir = oldDir,
                        events = listOf(
                            MlHarvestMetaEvent(
                                tsMs = nowMs,
                                utcDate = oldDate,
                                eventType = MlHarvestMetaEventType.SEAL_FAILED,
                                detail = err.message ?: "Seal failed"
                            )
                        )
                    )
                }
                state = state.copy(lastError = "Seal failed for $oldDate: ${err.message}")
                saveStateLocked(state)
            }
        }

        if (state.activeUtcDate != currentDate) {
            state = state.copy(
                activeUtcDate = currentDate,
                totalRowsTodayByTf = emptyMap(),
                totalFailuresToday = 0,
                totalRateLimitEventsToday = 0
            )
            saveStateLocked(state)
        }

        pruneExpiredArchivesLocked(currentDate)
    }

    private fun pruneExpiredArchivesLocked(currentDate: String) {
        val retentionDays = config.retentionDays
        if (retentionDays <= 0) return
        val cutoff = LocalDate.parse(currentDate).minusDays(retentionDays.toLong())
        archivesDir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }?.forEach { file ->
            val match = ARCHIVE_NAME_REGEX.matchEntire(file.name) ?: return@forEach
            val fileDate = runCatching { LocalDate.parse(match.groupValues[1]) }.getOrNull() ?: return@forEach
            if (fileDate.isBefore(cutoff)) {
                if (file.delete()) {
                    archiveManifestCache.remove(file.name)
                }
            }
        }
    }

    private fun resolveTargetCsvFileLocked(
        dayDir: File,
        tf: String,
        nowMs: Long,
        utcDate: String,
        extraMeta: MutableList<MlHarvestMetaEvent>
    ): File {
        val baseFile = File(dayDir, "bars_${tf}.csv")
        if (!baseFile.exists()) {
            writeCsvHeader(baseFile)
            return baseFile
        }
        val baseHeader = readFirstLine(baseFile)
        if (baseHeader == schemaAdapter.headerLine) {
            return baseFile
        }

        var version = 2
        while (true) {
            val candidate = File(dayDir, "bars_${tf}_s${version}.csv")
            if (!candidate.exists()) {
                writeCsvHeader(candidate)
                ensureSchemaDocFileLocked(dayDir, "schema_v${schemaAdapter.schemaVersion}_s${version}.json")
                extraMeta.add(
                    MlHarvestMetaEvent(
                        tsMs = nowMs,
                        utcDate = utcDate,
                        eventType = MlHarvestMetaEventType.SCHEMA_ROLL,
                        tf = tf,
                        detail = "rolledTo=${candidate.name} fingerprint=${schemaAdapter.headerFingerprint}"
                    )
                )
                return candidate
            }
            if (readFirstLine(candidate) == schemaAdapter.headerLine) {
                return candidate
            }
            version++
        }
    }

    private fun writeCsvHeader(file: File) {
        file.parentFile?.mkdirs()
        BufferedWriter(OutputStreamWriter(FileOutputStream(file, false), Charsets.UTF_8)).use { writer ->
            writer.write(schemaAdapter.headerLine)
            writer.newLine()
            writer.flush()
        }
    }

    private fun readFirstLine(file: File): String? =
        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8)).use { reader ->
            reader.readLine()
        }

    private fun ensureSchemaDocFileLocked(dayDir: File, fileName: String): File {
        val file = File(dayDir, fileName)
        if (!file.exists()) {
            writeTextAtomic(file, jsonPretty.encodeToString(schemaAdapter.schemaDoc))
        }
        return file
    }

    private fun appendMetaEventsLocked(dayDir: File, events: List<MlHarvestMetaEvent>) {
        if (events.isEmpty()) return
        val metaFile = File(dayDir, "harvest_meta.jsonl")
        metaFile.parentFile?.mkdirs()
        BufferedWriter(OutputStreamWriter(FileOutputStream(metaFile, true), Charsets.UTF_8)).use { writer ->
            for (event in events) {
                writer.write(jsonCompact.encodeToString(event))
                writer.newLine()
            }
            writer.flush()
        }
    }

    private fun sealSpoolDirectoryLocked(
        dayDir: File,
        utcDate: String,
        isPartialSnapshot: Boolean,
        nowMs: Long
    ): File {
        archivesDir.mkdirs()
        ensureSchemaDocFileLocked(dayDir, "schema_v${schemaAdapter.schemaVersion}.json")

        val rowCountsByTf = linkedMapOf<String, Int>()
        val distinctSymbols = hashSetOf<String>()
        var firstBarCloseMs: Long? = null
        var lastBarCloseMs: Long? = null

        val csvFiles = dayDir.listFiles { f ->
            f.isFile && f.name.startsWith("bars_") && f.name.endsWith(".csv")
        }?.sortedBy { it.name }.orEmpty()

        for (csvFile in csvFiles) {
            val tfMatch = BAR_FILE_TF_REGEX.matchEntire(csvFile.name) ?: continue
            val tf = tfMatch.groupValues[1]
            val records = readCsvRecords(csvFile)
            if (records.isEmpty()) continue
            val header = records.first()
            val symbolIdx = header.indexOf("symbol")
            val barCloseIdx = header.indexOf("barCloseTimeMs")
            val dataRows = records.drop(1)
            if (dataRows.isNotEmpty()) {
                rowCountsByTf[tf] = (rowCountsByTf[tf] ?: 0) + dataRows.size
            }
            for (row in dataRows) {
                if (symbolIdx in row.indices) {
                    val sym = row[symbolIdx].trim()
                    if (sym.isNotEmpty()) distinctSymbols.add(sym)
                }
                if (barCloseIdx in row.indices) {
                    val closeMs = row[barCloseIdx].trim().toLongOrNull()
                    if (closeMs != null && closeMs > 0L) {
                        firstBarCloseMs = minOfNullable(firstBarCloseMs, closeMs)
                        lastBarCloseMs = maxOfNullable(lastBarCloseMs, closeMs)
                    }
                }
            }
        }

        var failureCount = 0
        var rateLimitEventCount = 0
        val metaFile = File(dayDir, "harvest_meta.jsonl")
        if (metaFile.exists() && metaFile.isFile) {
            metaFile.forEachLine(Charsets.UTF_8) { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@forEachLine
                val event = runCatching { jsonCompact.decodeFromString<MlHarvestMetaEvent>(trimmed) }.getOrNull()
                    ?: return@forEachLine
                when (event.eventType) {
                    MlHarvestMetaEventType.SYMBOL_FAILURE -> failureCount++
                    MlHarvestMetaEventType.RATE_LIMIT_STATE -> rateLimitEventCount++
                    else -> Unit
                }
            }
        }

        val manifest = MlHarvestManifest(
            schemaVersion = schemaAdapter.schemaVersion,
            utcDate = utcDate,
            appVersion = appVersion,
            calculatorTag = "V5-ClosedBar-Harvest-v1",
            headerFingerprint = schemaAdapter.headerFingerprint,
            rowCountsByTf = rowCountsByTf,
            distinctSymbols = distinctSymbols.size,
            firstBarCloseTimeMs = firstBarCloseMs,
            lastBarCloseTimeMs = lastBarCloseMs,
            failureCount = failureCount,
            rateLimitEventCount = rateLimitEventCount,
            sealedAtMs = nowMs,
            isPartialSnapshot = isPartialSnapshot
        )
        val manifestJson = jsonPretty.encodeToString(manifest)

        val finalName = if (isPartialSnapshot) {
            "perp_radar_ml_${utcDate}_partial_${nowMs}.zip"
        } else {
            "perp_radar_ml_${utcDate}.zip"
        }
        val finalZip = File(archivesDir, finalName)
        val tmpZip = File(archivesDir, "$finalName.tmp")
        if (tmpZip.exists()) {
            tmpZip.delete()
        }

        val schemaFiles = dayDir.listFiles { f ->
            f.isFile && f.name.startsWith("schema_v") && f.name.endsWith(".json")
        }?.sortedBy { it.name }.orEmpty()

        val expectedEntries = LinkedHashSet<String>()
        ZipOutputStream(FileOutputStream(tmpZip)).use { zos ->
            // manifest.json
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            expectedEntries.add("manifest.json")

            // schema json files
            for (sf in schemaFiles) {
                zos.putNextEntry(ZipEntry(sf.name))
                FileInputStream(sf).use { it.copyTo(zos) }
                zos.closeEntry()
                expectedEntries.add(sf.name)
            }

            // csv files
            for (cf in csvFiles) {
                zos.putNextEntry(ZipEntry(cf.name))
                FileInputStream(cf).use { it.copyTo(zos) }
                zos.closeEntry()
                expectedEntries.add(cf.name)
            }

            // harvest_meta.jsonl (always include if present, or empty entry if none)
            zos.putNextEntry(ZipEntry("harvest_meta.jsonl"))
            if (metaFile.exists() && metaFile.isFile) {
                FileInputStream(metaFile).use { it.copyTo(zos) }
            }
            zos.closeEntry()
            expectedEntries.add("harvest_meta.jsonl")
        }

        verifyZipArchive(tmpZip, expectedEntries, manifest)
        moveAtomicWithFallback(tmpZip, finalZip)
        archiveManifestCache[finalZip.name] = "${finalZip.lastModified()}:${finalZip.length()}" to manifest
        return finalZip
    }

    private fun verifyZipArchive(
        zipFile: File,
        expectedEntries: Set<String>,
        expectedManifest: MlHarvestManifest
    ) {
        ZipFile(zipFile).use { zf ->
            val actualEntries = LinkedHashSet<String>()
            val enumeration = zf.entries()
            val buffer = ByteArray(8192)
            while (enumeration.hasMoreElements()) {
                val entry = enumeration.nextElement()
                actualEntries.add(entry.name)
                zf.getInputStream(entry).use { input ->
                    while (input.read(buffer) != -1) {
                        // Drain entry completely to validate zip stream integrity
                    }
                }
            }
            check(actualEntries.size == expectedEntries.size && actualEntries.containsAll(expectedEntries)) {
                "Zip entry mismatch: expected=$expectedEntries actual=$actualEntries"
            }
            val manifestEntry = zf.getEntry("manifest.json")
                ?: error("Missing manifest.json in verified zip")
            val manifestBytes = zf.getInputStream(manifestEntry).use { it.readBytes() }
            check(manifestBytes.isNotEmpty()) { "Empty manifest.json in verified zip" }
            val decoded = jsonPretty.decodeFromString<MlHarvestManifest>(manifestBytes.toString(Charsets.UTF_8))
            check(decoded.utcDate == expectedManifest.utcDate && decoded.rowCountsByTf == expectedManifest.rowCountsByTf) {
                "Manifest content verification failed"
            }
        }
    }

    private fun buildStatusSnapshotLocked(): MlHarvestStatusSnapshot {
        val activeSpoolSizeBytes = computeDirSize(spoolDir)
        val archives = archivesDir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
            ?.sortedWith(
                compareByDescending<File> { file ->
                    ARCHIVE_NAME_REGEX.matchEntire(file.name)?.groupValues?.getOrNull(1) ?: ""
                }.thenByDescending { it.lastModified() }
                    .thenByDescending { it.name }
            )
            ?.map { buildArchiveInfo(it) }
            .orEmpty()
        return MlHarvestStatusSnapshot(
            config = config,
            state = state,
            activeSpoolSizeBytes = activeSpoolSizeBytes,
            archives = archives
        )
    }

    private fun buildArchiveInfo(file: File): MlHarvestArchiveInfo {
        val match = ARCHIVE_NAME_REGEX.matchEntire(file.name)
        val dateToken = match?.groupValues?.getOrNull(1) ?: ""
        val isPartial = file.name.contains("_partial_")
        val sizeBytes = file.length()
        val lastModifiedMs = file.lastModified()
        val cacheKey = "$lastModifiedMs:$sizeBytes"
        val cached = archiveManifestCache[file.name]
        val manifest = if (cached != null && cached.first == cacheKey) {
            cached.second
        } else {
            val loaded = runCatching {
                ZipFile(file).use { zf ->
                    val entry = zf.getEntry("manifest.json") ?: return@use null
                    val raw = zf.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    jsonPretty.decodeFromString<MlHarvestManifest>(raw)
                }
            }.getOrNull()
            if (loaded != null) {
                archiveManifestCache[file.name] = cacheKey to loaded
            }
            loaded
        }
        return MlHarvestArchiveInfo(
            file = file,
            fileName = file.name,
            utcDate = manifest?.utcDate ?: dateToken,
            isPartialSnapshot = manifest?.isPartialSnapshot ?: isPartial,
            sizeBytes = sizeBytes,
            lastModifiedMs = lastModifiedMs,
            totalRows = manifest?.rowCountsByTf?.values?.sum(),
            rowCountsByTf = manifest?.rowCountsByTf ?: emptyMap(),
            distinctSymbols = manifest?.distinctSymbols
        )
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    private fun loadConfigLocked(): MlHarvestConfig {
        if (!configFile.exists()) return MlHarvestConfig()
        return runCatching {
            jsonPretty.decodeFromString<MlHarvestConfig>(configFile.readText(Charsets.UTF_8))
        }.getOrElse { MlHarvestConfig() }
    }

    private fun saveConfigLocked(cfg: MlHarvestConfig) {
        writeTextAtomic(configFile, jsonPretty.encodeToString(cfg))
    }

    private fun loadStateLocked(): MlHarvestState {
        if (!stateFile.exists()) return MlHarvestState(activeUtcDate = utcDateFor(clockMs()))
        return runCatching {
            jsonPretty.decodeFromString<MlHarvestState>(stateFile.readText(Charsets.UTF_8))
        }.getOrElse { MlHarvestState(activeUtcDate = utcDateFor(clockMs())) }
    }

    private fun saveStateLocked(nextState: MlHarvestState) {
        writeTextAtomic(stateFile, jsonPretty.encodeToString(nextState))
    }

    private fun writeTextAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(text.toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
        moveAtomicWithFallback(tmp, target)
    }

    private fun moveAtomicWithFallback(src: File, dst: File) {
        try {
            Files.move(
                src.toPath(),
                dst.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                src.toPath(),
                dst.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: Exception) {
            Files.move(
                src.toPath(),
                dst.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun utcDateFor(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()

    private fun readCsvRecords(file: File): List<List<String>> {
        val text = file.readText(Charsets.UTF_8)
        if (text.isEmpty()) return emptyList()
        val records = ArrayList<List<String>>()
        var currentRow = ArrayList<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        currentCell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    currentCell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.setLength(0)
                    }
                    '\r' -> Unit
                    '\n' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.setLength(0)
                        if (currentRow.size > 1 || currentRow[0].isNotEmpty()) {
                            records.add(currentRow)
                        }
                        currentRow = ArrayList()
                    }
                    else -> currentCell.append(ch)
                }
            }
            i++
        }
        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentCell.toString())
            if (currentRow.size > 1 || currentRow[0].isNotEmpty()) {
                records.add(currentRow)
            }
        }
        return records
    }

    private fun minOfNullable(a: Long?, b: Long): Long = if (a == null) b else minOf(a, b)

    private fun maxOfNullable(a: Long?, b: Long): Long = if (a == null) b else maxOf(a, b)

    companion object {
        const val CLOSE_SETTLE_MARGIN_MS: Long = 2_000L

        private val DATE_REGEX = Regex("""\d{4}-\d{2}-\d{2}""")
        private val BAR_FILE_TF_REGEX = Regex("""bars_([a-z0-9]+?)(?:_s\d+)?\.csv""")
        private val ARCHIVE_NAME_REGEX = Regex("""perp_radar_ml_(\d{4}-\d{2}-\d{2})(?:_partial_\d+)?\.zip""")

        fun effectiveCapturedAtMs(row: ScannerRowState, batchCapturedAtMs: Long): Long =
            if (row.symbolCapturedAtMs > 0L) row.symbolCapturedAtMs else batchCapturedAtMs

        fun selectLatestClosedCandle(
            klines: List<KlineCandle>,
            effectiveCapturedAtMs: Long,
            closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
        ): KlineCandle? {
            val cutoffMs = effectiveCapturedAtMs - closeSettleMarginMs.coerceAtLeast(0L)
            return klines.lastOrNull { it.closeTime <= cutoffMs }
        }

        fun buildRowInput(
            row: ScannerRowState,
            batchCapturedAtMs: Long,
            futuresDataPeriodUsed: String,
            sourceUniverseReason: String,
            hasWsTick: Boolean,
            wsEventTimeMs: Long?,
            markPrice: Double?,
            indexPrice: Double?,
            lastFundingRate: Double?,
            nextFundingTimeMs: Long?,
            closeSettleMarginMs: Long = CLOSE_SETTLE_MARGIN_MS
        ): MlHarvestRowInput? {
            val effectiveTs = effectiveCapturedAtMs(row, batchCapturedAtMs)
            val latestClosed = selectLatestClosedCandle(
                klines = row.recentKlines,
                effectiveCapturedAtMs = effectiveTs,
                closeSettleMarginMs = closeSettleMarginMs
            ) ?: return null
            val latestClosedIsLastCandle = row.recentKlines.lastOrNull()?.closeTime == latestClosed.closeTime
            val wsAgeMs = if (hasWsTick && wsEventTimeMs != null) {
                (effectiveTs - wsEventTimeMs).coerceAtLeast(0L)
            } else {
                null
            }
            return MlHarvestRowInput(
                row = row,
                closedCandle = latestClosed,
                latestClosedIsLastCandle = latestClosedIsLastCandle,
                futuresDataPeriodUsed = futuresDataPeriodUsed,
                sourceUniverseReason = sourceUniverseReason,
                capturedAtMs = effectiveTs,
                hasWsTick = hasWsTick,
                wsTickAgeMs = wsAgeMs,
                markPrice = markPrice,
                indexPrice = indexPrice,
                lastFundingRate = lastFundingRate,
                nextFundingTimeMs = nextFundingTimeMs,
                hasFundingRate = lastFundingRate != null
            )
        }
    }
}
