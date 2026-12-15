package com.siam.perpradarscanner.data.rule

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

object PaperBotLegacyContract {
    const val LEGACY_METHODOLOGY_VERSION = "paperbot_legacy_accounting_v1"
    const val BACKUP_SCHEMA_VERSION = "paperbot_legacy_backup_v1"
    const val MANIFEST_VERSION = "paperbot_migration_manifest_v1"
    const val SOURCE_APPLICATION = "PerpRadarScanner"
    const val DEFAULT_SOURCE_COMMIT = "966e1a70741fe47efdf0e97615fdcfdbc9547120"

    @OptIn(ExperimentalSerializationApi::class)
    val strictArchiveJson: Json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = false
        prettyPrint = false
        classDiscriminator = "type"
    }

    val lenientLegacyJson: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }
}

@Serializable
enum class HistoryCompleteness {
    COMPLETE_HISTORY,
    BOUNDED_HISTORY,
    PARTIAL_HISTORY,
    UNKNOWN
}

@Serializable
enum class OpenPositionReviewStatus {
    NO_OPEN_POSITIONS,
    VERIFIED_OPEN_EVIDENCE,
    REQUIRES_HUMAN_REVIEW
}

@Serializable
enum class PaperBotMigrationState {
    NOT_STARTED,
    BACKUP_STAGED,
    BACKUP_VERIFIED,
    CHECKPOINT_CREATED,
    READY_FOR_HUMAN_REVIEW,
    REQUIRES_HUMAN_REVIEW,
    FAILED_RECOVERABLE
}

enum class RestoreTargetPolicy {
    ISOLATED_DESTINATION_ONLY,
    ACTIVE_ACCOUNT_WITH_QUIESCENCE
}

@Serializable
data class PaperBotLegacyMethodologySpec(
    val methodologyVersion: String = PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION,
    val marginReservedOnEntry: Boolean = true,
    val additionalMarginReservedOnDca: Boolean = true,
    val grossPnlCreditedAtClosing: Boolean = true,
    val netPnlStoredSeparately: Boolean = true,
    val feesAndFundingAccumulated: Boolean = true,
    val closedHistoryCap: Int = PaperBotEngine.MAX_CLOSED_POSITIONS,
    val openPositionCap: Int = PaperBotEngine.MAX_OPEN_POSITIONS,
    val activatesNewAccounting: Boolean = false
)

@Serializable
data class PaperBotLegacyArchivePayload(
    val virtualEquityUsd: Double = PaperBotEngine.INITIAL_EQUITY_USD,
    val openPositions: List<PaperBotPosition> = emptyList(),
    val closedPositions: List<PaperBotPosition> = emptyList()
)

@Serializable
data class PaperBotRawPositionEvidence(
    val positionId: String,
    val isOpenInSection: Boolean,
    val hasFeesPaidUsd: Boolean,
    val hasFundingPaidUsd: Boolean,
    val hasLastFundingSettledAtMs: Boolean,
    val hasTakerFeeRatePct: Boolean,
    val hasEntryCount: Boolean,
    val hasNetRealizedPnlUsd: Boolean,
    val hasNetRealizedPnlPct: Boolean
)

data class DecodedLegacyArchiveResult(
    val archive: PaperBotLegacyArchivePayload,
    val hasExplicitVirtualEquity: Boolean,
    val hasExplicitOpenPositions: Boolean,
    val hasExplicitClosedPositions: Boolean,
    val rawOpenEvidence: List<PaperBotRawPositionEvidence>,
    val rawClosedEvidence: List<PaperBotRawPositionEvidence>,
    val validationErrors: List<String> = emptyList()
) {
    val isValid: Boolean get() = validationErrors.isEmpty()
}

@Serializable
data class PaperBotLegacyHistorySummary(
    val retainedClosedCount: Int,
    val retainedOpenCount: Int,
    val retentionLimit: Int,
    val oldestRetainedClosedAtMs: Long?,
    val newestRetainedClosedAtMs: Long?,
    val historyCompleteness: HistoryCompleteness,
    val knownLimitations: List<String>
)

@Serializable
data class PaperBotLegacyOpenPositionSnapshot(
    val positionId: String,
    val ruleId: String,
    val ruleName: String,
    val symbol: String,
    val timeframe: String,
    val side: String,
    val leverage: Int,
    val isolatedMarginOnly: Boolean,
    val marginUsd: Double,
    val notionalUsd: Double,
    val entryPrice: Double,
    val currentPrice: Double,
    val entryCount: Int,
    val maxDcaEntries: Int,
    val minDcaStepPct: Double,
    val takerFeeRatePct: Double,
    val feesPaidUsd: Double,
    val fundingPaidUsd: Double,
    val lastFundingSettledAtMs: Long,
    val openedAtMs: Long,
    val stopLossPct: Double,
    val takeProfitPct: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val exitOnContradictoryFlags: Boolean,
    val invalidationThreshold: Int,
    val invalidationConfirmationScans: Int,
    val exitConditions: ConditionGroup? = null,
    val reviewFindings: List<String> = emptyList(),
    val requiresHumanReview: Boolean = false
)

@Serializable
data class PaperBotLegacyOpenPositionReview(
    val status: OpenPositionReviewStatus,
    val openPositionCount: Int,
    val positionsRequiringReviewCount: Int,
    val snapshots: List<PaperBotLegacyOpenPositionSnapshot>,
    val unverifiableDetails: List<String>
)

@Serializable
data class PaperBotLegacyCheckpoint(
    val checkpointId: String,
    val sourceBackupSha256: String,
    val legacyVirtualEquityUsd: Double,
    val openPositionCount: Int,
    val closedPositionCount: Int,
    val totalReservedMarginUsd: Double,
    val snapshotTimestampMs: Long,
    val legacyMethodologyVersion: String = PaperBotLegacyContract.LEGACY_METHODOLOGY_VERSION,
    val historyCompleteness: HistoryCompleteness,
    val openPositionReviewStatus: OpenPositionReviewStatus
)

@Serializable
data class PaperBotLegacyBackupRecord(
    val backupId: String,
    val backupSchemaVersion: String = PaperBotLegacyContract.BACKUP_SCHEMA_VERSION,
    val sourceFilename: String,
    val sourceByteLength: Long,
    val sourceSha256: String,
    val backupSha256: String,
    val backupTimestampMs: Long,
    val backupRelativePath: String,
    val verified: Boolean
)

data class PaperBotLegacyVerificationResult(
    val isValid: Boolean,
    val sourceSha256: String?,
    val backupSha256: String,
    val byteLength: Long,
    val archive: PaperBotLegacyArchivePayload?,
    val errors: List<String>
)

data class PaperBotLegacyRestoreResult(
    val success: Boolean,
    val targetPath: String,
    val restoredSha256: String?,
    val restoredByteLength: Long,
    val backupSha256: String,
    val errors: List<String>
)

class MigrationSimulatedCrashException(
    val stage: PaperBotMigrationState,
    message: String = "Simulated crash at $stage"
) : RuntimeException(message)

interface MigrationTestingHooks {
    fun onBackupStaged(stagingFile: File, sourceSha256: String) {}
    fun onBackupVerified(backupFile: File, sourceSha256: String) {}
    fun onBeforeCheckpointCreate(sourceSha256: String) {}
    fun onCheckpointWritten(checkpointFile: File, sourceSha256: String) {}
}
