package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import kotlin.math.abs

object PaperBotLegacyIntegrityVerifier {

    const val DEFAULT_MAX_SOURCE_BYTES: Long = 32L * 1024L * 1024L
    private const val IO_BUFFER_SIZE = 8192

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.toHexString()
    }

    fun sha256File(file: File, maxBytes: Long = DEFAULT_MAX_SOURCE_BYTES): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var totalRead = 0L
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                totalRead += read
                require(totalRead <= maxBytes) {
                    "File exceeds max allowed byte limit ($maxBytes): ${file.absolutePath}"
                }
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexString()
    }

    fun readBoundedBytes(file: File, maxBytes: Long = DEFAULT_MAX_SOURCE_BYTES): ByteArray {
        val reportedLength = file.length()
        require(reportedLength <= maxBytes) {
            "File size $reportedLength exceeds bounded limit $maxBytes: ${file.name}"
        }
        val out = ByteArrayOutputStream(reportedLength.coerceIn(0L, 1_048_576L).toInt())
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var total = 0L
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) {
                    "Streamed byte count exceeded bounded limit $maxBytes: ${file.name}"
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    fun decodeLosslessArchive(bytes: ByteArray): DecodedLegacyArchiveResult {
        if (bytes.isEmpty()) {
            return invalidDecodeResult("Source payload is empty")
        }
        val utf8Text = runCatching {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse { err ->
            return invalidDecodeResult("Invalid UTF-8 encoding: ${err.message ?: "malformed"}")
        }

        if (utf8Text.isBlank()) {
            return invalidDecodeResult("Source JSON text is blank")
        }

        val rootElement: JsonElement = runCatching {
            Json.parseToJsonElement(utf8Text)
        }.getOrElse { err ->
            return invalidDecodeResult("Malformed JSON payload: ${err.message ?: "parse error"}")
        }

        val rootObj = rootElement as? JsonObject
            ?: return invalidDecodeResult("Legacy PaperBot archive root must be a JSON object")

        val errors = mutableListOf<String>()
        val hasEquity = rootObj.containsKey("virtualEquityUsd")
        val hasOpen = rootObj.containsKey("openPositions")
        val hasClosed = rootObj.containsKey("closedPositions")
        if (!hasEquity && !hasOpen && !hasClosed) {
            errors += "JSON object does not contain any recognized PaperBotArchive fields"
        }

        val equityPrimitive = rootObj["virtualEquityUsd"]
        if (equityPrimitive != null) {
            val parsedEq = (equityPrimitive as? JsonPrimitive)?.doubleOrNull
            if (parsedEq == null || !parsedEq.isFinite() || parsedEq < 0.0) {
                errors += "Invalid virtualEquityUsd value in legacy archive"
            }
        }

        val openArray = rootObj["openPositions"]?.let { elem ->
            elem as? JsonArray ?: run {
                errors += "openPositions must be a JSON array"
                null
            }
        }
        val closedArray = rootObj["closedPositions"]?.let { elem ->
            elem as? JsonArray ?: run {
                errors += "closedPositions must be a JSON array"
                null
            }
        }

        if (errors.isNotEmpty()) {
            return DecodedLegacyArchiveResult(
                archive = PaperBotLegacyArchivePayload(),
                hasExplicitVirtualEquity = hasEquity,
                hasExplicitOpenPositions = hasOpen,
                hasExplicitClosedPositions = hasClosed,
                rawOpenEvidence = emptyList(),
                rawClosedEvidence = emptyList(),
                validationErrors = errors
            )
        }

        val decoded = runCatching {
            PaperBotLegacyContract.lenientLegacyJson.decodeFromString<PaperBotLegacyArchivePayload>(utf8Text)
        }.getOrElse { err ->
            return invalidDecodeResult("Failed to decode legacy PaperBotArchive schema: ${err.message ?: "decode error"}")
        }

        if (!decoded.virtualEquityUsd.isFinite() || decoded.virtualEquityUsd < 0.0) {
            errors += "Decoded virtualEquityUsd is not finite or negative: ${decoded.virtualEquityUsd}"
        }

        val openIds = decoded.openPositions.map { it.id }
        val closedIds = decoded.closedPositions.map { it.id }
        if (openIds.any { it.isBlank() } || closedIds.any { it.isBlank() }) {
            errors += "Position record contains blank id"
        }
        if (openIds.size != openIds.toSet().size) {
            errors += "Duplicate trade id detected within openPositions"
        }
        if (closedIds.size != closedIds.toSet().size) {
            errors += "Duplicate trade id detected within closedPositions"
        }

        val rawOpenEvidence = extractRawPositionEvidence(openArray, decoded.openPositions, isOpenSection = true)
        val rawClosedEvidence = extractRawPositionEvidence(closedArray, decoded.closedPositions, isOpenSection = false)

        return DecodedLegacyArchiveResult(
            archive = decoded,
            hasExplicitVirtualEquity = hasEquity,
            hasExplicitOpenPositions = hasOpen,
            hasExplicitClosedPositions = hasClosed,
            rawOpenEvidence = rawOpenEvidence,
            rawClosedEvidence = rawClosedEvidence,
            validationErrors = errors
        )
    }

    fun verifyBackupFile(
        backupFile: File,
        expectedSourceSha256: String,
        expectedByteLength: Long,
        expectedArchive: PaperBotLegacyArchivePayload? = null
    ): PaperBotLegacyVerificationResult {
        val errors = mutableListOf<String>()
        if (!backupFile.exists() || !backupFile.isFile) {
            return PaperBotLegacyVerificationResult(
                isValid = false,
                sourceSha256 = expectedSourceSha256,
                backupSha256 = "",
                byteLength = 0L,
                archive = null,
                errors = listOf("Backup file does not exist: ${backupFile.absolutePath}")
            )
        }

        val backupBytes = runCatching {
            readBoundedBytes(backupFile)
        }.getOrElse { err ->
            return PaperBotLegacyVerificationResult(
                isValid = false,
                sourceSha256 = expectedSourceSha256,
                backupSha256 = "",
                byteLength = backupFile.length(),
                archive = null,
                errors = listOf("Failed reading backup file: ${err.message}")
            )
        }

        val actualByteLength = backupBytes.size.toLong()
        if (actualByteLength != expectedByteLength) {
            errors += "Byte length mismatch: expected=$expectedByteLength actual=$actualByteLength"
        }

        val actualSha256 = sha256Hex(backupBytes)
        if (actualSha256 != expectedSourceSha256) {
            errors += "SHA-256 mismatch: expected=$expectedSourceSha256 actual=$actualSha256"
        }

        val decodedResult = decodeLosslessArchive(backupBytes)
        if (!decodedResult.isValid) {
            errors += decodedResult.validationErrors
        }

        if (decodedResult.isValid && expectedArchive != null) {
            val actualArchive = decodedResult.archive
            if (java.lang.Double.compare(actualArchive.virtualEquityUsd, expectedArchive.virtualEquityUsd) != 0) {
                errors += "virtualEquityUsd mismatch: expected=${expectedArchive.virtualEquityUsd} actual=${actualArchive.virtualEquityUsd}"
            }
            if (actualArchive.openPositions.size != expectedArchive.openPositions.size) {
                errors += "openPositions count mismatch: expected=${expectedArchive.openPositions.size} actual=${actualArchive.openPositions.size}"
            }
            if (actualArchive.closedPositions.size != expectedArchive.closedPositions.size) {
                errors += "closedPositions count mismatch: expected=${expectedArchive.closedPositions.size} actual=${actualArchive.closedPositions.size}"
            }
            val expectedOpenIds = expectedArchive.openPositions.map { it.id }
            val actualOpenIds = actualArchive.openPositions.map { it.id }
            if (expectedOpenIds != actualOpenIds) {
                errors += "Open trade IDs mismatch"
            }
            val expectedClosedIds = expectedArchive.closedPositions.map { it.id }
            val actualClosedIds = actualArchive.closedPositions.map { it.id }
            if (expectedClosedIds != actualClosedIds) {
                errors += "Closed trade IDs mismatch"
            }
        }

        return PaperBotLegacyVerificationResult(
            isValid = errors.isEmpty(),
            sourceSha256 = expectedSourceSha256,
            backupSha256 = actualSha256,
            byteLength = actualByteLength,
            archive = if (decodedResult.isValid) decodedResult.archive else null,
            errors = errors
        )
    }

    fun classifyHistory(decoded: DecodedLegacyArchiveResult): PaperBotLegacyHistorySummary {
        val archive = decoded.archive
        val closed = archive.closedPositions
        val open = archive.openPositions
        val closedTimestamps = closed.mapNotNull { it.closedAtMs }
        val oldestClosedAt = closedTimestamps.minOrNull()
        val newestClosedAt = closedTimestamps.maxOrNull()

        val limitations = mutableListOf<String>()
        limitations += "Scanner retains at most ${PaperBotEngine.MAX_CLOSED_POSITIONS} closed trades and ${PaperBotEngine.MAX_OPEN_POSITIONS} open positions; rotated-out history is not retained."
        limitations += "Prior account resets via resetPaperAccount() cannot be ruled out from paper_bot_positions.json alone."

        val missingClosedTimestamps = closed.count { it.closedAtMs == null }
        if (missingClosedTimestamps > 0) {
            limitations += "$missingClosedTimestamps retained closed positions lack closedAtMs."
        }
        if (closed.size >= PaperBotEngine.MAX_CLOSED_POSITIONS) {
            limitations += "Closed position count reached retention limit (${PaperBotEngine.MAX_CLOSED_POSITIONS}); older trades may have been rotated out."
        }
        if (open.size >= PaperBotEngine.MAX_OPEN_POSITIONS) {
            limitations += "Open position count reached retention limit (${PaperBotEngine.MAX_OPEN_POSITIONS})."
        }
        if (!decoded.hasExplicitClosedPositions || !decoded.hasExplicitOpenPositions) {
            limitations += "One or more top-level archive arrays were omitted in legacy JSON."
        }

        val completeness = when {
            !decoded.hasExplicitVirtualEquity && !decoded.hasExplicitClosedPositions -> HistoryCompleteness.UNKNOWN
            !decoded.hasExplicitClosedPositions || missingClosedTimestamps > 0 -> HistoryCompleteness.PARTIAL_HISTORY
            else -> HistoryCompleteness.BOUNDED_HISTORY
        }

        return PaperBotLegacyHistorySummary(
            retainedClosedCount = closed.size,
            retainedOpenCount = open.size,
            retentionLimit = PaperBotEngine.MAX_CLOSED_POSITIONS,
            oldestRetainedClosedAtMs = oldestClosedAt,
            newestRetainedClosedAtMs = newestClosedAt,
            historyCompleteness = completeness,
            knownLimitations = limitations
        )
    }

    fun reviewOpenPositions(decoded: DecodedLegacyArchiveResult): PaperBotLegacyOpenPositionReview {
        val openPositions = decoded.archive.openPositions
        if (openPositions.isEmpty()) {
            return PaperBotLegacyOpenPositionReview(
                status = OpenPositionReviewStatus.NO_OPEN_POSITIONS,
                openPositionCount = 0,
                positionsRequiringReviewCount = 0,
                snapshots = emptyList(),
                unverifiableDetails = emptyList()
            )
        }

        val evidenceById = decoded.rawOpenEvidence.associateBy { it.positionId }
        val snapshots = ArrayList<PaperBotLegacyOpenPositionSnapshot>(openPositions.size)
        val allFindings = mutableListOf<String>()

        for (pos in openPositions) {
            val evidence = evidenceById[pos.id]
            val findings = mutableListOf<String>()

            if (!pos.marginUsd.isFinite() || pos.marginUsd <= 0.0) {
                findings += "${pos.id}: non-positive or non-finite marginUsd=${pos.marginUsd}"
            }
            if (!pos.notionalUsd.isFinite() || pos.notionalUsd <= 0.0) {
                findings += "${pos.id}: non-positive or non-finite notionalUsd=${pos.notionalUsd}"
            }
            if (!pos.entryPrice.isFinite() || pos.entryPrice <= 0.0) {
                findings += "${pos.id}: non-positive or non-finite entryPrice=${pos.entryPrice}"
            }
            if (!pos.currentPrice.isFinite() || pos.currentPrice <= 0.0) {
                findings += "${pos.id}: non-positive or non-finite currentPrice=${pos.currentPrice}"
            }
            if (pos.entryCount > 1) {
                findings += "${pos.id}: entryCount=${pos.entryCount} reflects multi-tranche DCA without per-tranche fill timestamps, prices, or margins"
            }
            if (!pos.fundingPaidUsd.isFinite() || pos.fundingPaidUsd != 0.0) {
                findings += "${pos.id}: non-zero or non-finite cumulative fundingPaidUsd=${pos.fundingPaidUsd} without per-interval funding rate ledger"
            }
            if (pos.lastFundingSettledAtMs <= 0L || pos.lastFundingSettledAtMs > pos.openedAtMs) {
                findings += "${pos.id}: lastFundingSettledAtMs=${pos.lastFundingSettledAtMs} vs openedAtMs=${pos.openedAtMs} lacks per-interval settlement audit trail"
            }
            if (evidence != null && (!evidence.hasFeesPaidUsd || !evidence.hasFundingPaidUsd || !evidence.hasLastFundingSettledAtMs || !evidence.hasTakerFeeRatePct)) {
                findings += "${pos.id}: legacy schema omits explicit fee/funding accounting fields"
            }
            if (!pos.feesPaidUsd.isFinite() || (pos.feesPaidUsd <= 0.0 && pos.notionalUsd > 0.0)) {
                findings += "${pos.id}: feesPaidUsd=${pos.feesPaidUsd} cannot verify entry taker fee transition"
            }
            if (pos.marginUsd.isFinite() && pos.notionalUsd.isFinite() && pos.leverage > 0) {
                val expectedNotional = pos.marginUsd * pos.leverage
                if (abs(pos.notionalUsd - expectedNotional) > 1e-4) {
                    findings += "${pos.id}: notionalUsd=${pos.notionalUsd} differs from marginUsd * leverage ($expectedNotional)"
                }
            }

            val requiresReview = findings.isNotEmpty()
            allFindings += findings
            snapshots += PaperBotLegacyOpenPositionSnapshot(
                positionId = pos.id,
                ruleId = pos.ruleId,
                ruleName = pos.ruleName,
                symbol = pos.symbol,
                timeframe = pos.timeframe,
                side = pos.side,
                leverage = pos.leverage,
                isolatedMarginOnly = pos.isolatedMarginOnly,
                marginUsd = pos.marginUsd,
                notionalUsd = pos.notionalUsd,
                entryPrice = pos.entryPrice,
                currentPrice = pos.currentPrice,
                entryCount = pos.entryCount,
                maxDcaEntries = pos.maxDcaEntries,
                minDcaStepPct = pos.minDcaStepPct,
                takerFeeRatePct = pos.takerFeeRatePct,
                feesPaidUsd = pos.feesPaidUsd,
                fundingPaidUsd = pos.fundingPaidUsd,
                lastFundingSettledAtMs = pos.lastFundingSettledAtMs,
                openedAtMs = pos.openedAtMs,
                stopLossPct = pos.stopLossPct,
                takeProfitPct = pos.takeProfitPct,
                stopLossPrice = pos.stopLossPrice,
                takeProfitPrice = pos.takeProfitPrice,
                exitOnContradictoryFlags = pos.exitOnContradictoryFlags,
                invalidationThreshold = pos.invalidationThreshold,
                invalidationConfirmationScans = pos.invalidationConfirmationScans,
                exitConditions = pos.exitConditions,
                reviewFindings = findings,
                requiresHumanReview = requiresReview
            )
        }

        val needingReviewCount = snapshots.count { it.requiresHumanReview }
        val status = if (needingReviewCount > 0) {
            OpenPositionReviewStatus.REQUIRES_HUMAN_REVIEW
        } else {
            OpenPositionReviewStatus.VERIFIED_OPEN_EVIDENCE
        }

        return PaperBotLegacyOpenPositionReview(
            status = status,
            openPositionCount = snapshots.size,
            positionsRequiringReviewCount = needingReviewCount,
            snapshots = snapshots,
            unverifiableDetails = allFindings
        )
    }

    private fun extractRawPositionEvidence(
        array: JsonArray?,
        decoded: List<PaperBotPosition>,
        isOpenSection: Boolean
    ): List<PaperBotRawPositionEvidence> {
        if (array == null || array.size != decoded.size) {
            return decoded.map { pos ->
                PaperBotRawPositionEvidence(
                    positionId = pos.id,
                    isOpenInSection = isOpenSection,
                    hasFeesPaidUsd = false,
                    hasFundingPaidUsd = false,
                    hasLastFundingSettledAtMs = false,
                    hasTakerFeeRatePct = false,
                    hasEntryCount = false,
                    hasNetRealizedPnlUsd = false,
                    hasNetRealizedPnlPct = false
                )
            }
        }
        return decoded.mapIndexed { index, pos ->
            val obj = array[index] as? JsonObject
            PaperBotRawPositionEvidence(
                positionId = pos.id,
                isOpenInSection = isOpenSection,
                hasFeesPaidUsd = obj?.containsKey("feesPaidUsd") == true &&
                    (obj["feesPaidUsd"] as? JsonPrimitive)?.doubleOrNull != null,
                hasFundingPaidUsd = obj?.containsKey("fundingPaidUsd") == true &&
                    (obj["fundingPaidUsd"] as? JsonPrimitive)?.doubleOrNull != null,
                hasLastFundingSettledAtMs = obj?.containsKey("lastFundingSettledAtMs") == true &&
                    (obj["lastFundingSettledAtMs"] as? JsonPrimitive)?.doubleOrNull != null,
                hasTakerFeeRatePct = obj?.containsKey("takerFeeRatePct") == true &&
                    (obj["takerFeeRatePct"] as? JsonPrimitive)?.doubleOrNull != null,
                hasEntryCount = obj?.containsKey("entryCount") == true &&
                    (obj["entryCount"] as? JsonPrimitive)?.doubleOrNull != null,
                hasNetRealizedPnlUsd = obj?.containsKey("netRealizedPnlUsd") == true &&
                    (obj["netRealizedPnlUsd"] as? JsonPrimitive)?.booleanOrNull == null,
                hasNetRealizedPnlPct = obj?.containsKey("netRealizedPnlPct") == true &&
                    (obj["netRealizedPnlPct"] as? JsonPrimitive)?.booleanOrNull == null
            )
        }
    }

    private fun invalidDecodeResult(reason: String): DecodedLegacyArchiveResult =
        DecodedLegacyArchiveResult(
            archive = PaperBotLegacyArchivePayload(),
            hasExplicitVirtualEquity = false,
            hasExplicitOpenPositions = false,
            hasExplicitClosedPositions = false,
            rawOpenEvidence = emptyList(),
            rawClosedEvidence = emptyList(),
            validationErrors = listOf(reason)
        )

    private fun ByteArray.toHexString(): String = buildString(size * 2) {
        for (byte in this@toHexString) {
            val v = byte.toInt() and 0xff
            if (v < 16) append('0')
            append(v.toString(16))
        }
    }
}
