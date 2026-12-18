package com.siam.perpradarscanner.data.ml

import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.data.model.ScannerRowState
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class MlHarvestConfig(
    val enabled: Boolean = true,
    val harvest5m: Boolean = true,
    val harvest30m: Boolean = false,
    val ensureBtcContext: Boolean = true,
    val retentionDays: Int = 90,
    val minFreeSpaceMb: Long = 500L
)

@Serializable
data class MlHarvestState(
    val lastBarCloseMsByKey: Map<String, Long> = emptyMap(),
    val activeUtcDate: String = "",
    val totalRowsTodayByTf: Map<String, Int> = emptyMap(),
    val totalFailuresToday: Int = 0,
    val totalRateLimitEventsToday: Int = 0,
    val lastCaptureAtMs: Long? = null,
    val lastError: String? = null
)

@Serializable
data class MlHarvestManifest(
    val schemaVersion: Int = 1,
    val utcDate: String,
    val appVersion: String = "PerpRadarScanner",
    val calculatorTag: String = "V5-ClosedBar-Harvest-v1",
    val headerFingerprint: String = "",
    val rowCountsByTf: Map<String, Int> = emptyMap(),
    val distinctSymbols: Int = 0,
    val firstBarCloseTimeMs: Long? = null,
    val lastBarCloseTimeMs: Long? = null,
    val failureCount: Int = 0,
    val rateLimitEventCount: Int = 0,
    val sealedAtMs: Long,
    val isPartialSnapshot: Boolean = false
)

@Serializable
enum class MlHarvestColumnTiming {
    CLOSED_BAR,
    CAPTURE_SNAPSHOT,
    PASSIVE_CONTEXT
}

@Serializable
data class MlHarvestSchemaColumn(
    val name: String,
    val type: String,
    val unit: String,
    val timing: MlHarvestColumnTiming,
    val nullable: Boolean = false,
    val notes: String = ""
)

@Serializable
data class MlHarvestSchemaDoc(
    val schemaVersion: Int = 1,
    val headerFingerprint: String,
    val columnCount: Int,
    val columns: List<MlHarvestSchemaColumn>
)

@Serializable
enum class MlHarvestMetaEventType {
    SYMBOL_FAILURE,
    RATE_LIMIT_STATE,
    STALE_OR_MISSING_WS,
    OPEN_CANDLE_SKIPPED,
    DISK_LOW,
    SEAL_COMPLETED,
    SEAL_FAILED,
    SCHEMA_ROLL
}

@Serializable
data class MlHarvestMetaEvent(
    val tsMs: Long,
    val utcDate: String,
    val eventType: MlHarvestMetaEventType,
    val symbol: String? = null,
    val tf: String? = null,
    val detail: String = ""
)

data class MlHarvestRowInput(
    val row: ScannerRowState,
    val closedCandle: KlineCandle,
    val latestClosedIsLastCandle: Boolean,
    val futuresDataPeriodUsed: String,
    val sourceUniverseReason: String,
    val capturedAtMs: Long,
    val hasWsTick: Boolean,
    val wsTickAgeMs: Long?,
    val markPrice: Double?,
    val indexPrice: Double?,
    val lastFundingRate: Double?,
    val nextFundingTimeMs: Long?,
    val hasFundingRate: Boolean
)

data class MlHarvestArchiveInfo(
    val file: File,
    val fileName: String,
    val utcDate: String,
    val isPartialSnapshot: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val totalRows: Int? = null,
    val rowCountsByTf: Map<String, Int> = emptyMap(),
    val distinctSymbols: Int? = null
)

data class MlHarvestStatusSnapshot(
    val config: MlHarvestConfig = MlHarvestConfig(),
    val state: MlHarvestState = MlHarvestState(),
    val activeSpoolSizeBytes: Long = 0L,
    val archives: List<MlHarvestArchiveInfo> = emptyList()
)
