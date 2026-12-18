package com.siam.perpradarscanner.data.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

enum class BackgroundHarvestStatus {
    RUNNING,
    STOPPED,
    PAUSED_DATA_SYNC_TIMEOUT
}

data class RuntimeLifecycleState(
    val uiAttachedCount: Int = 0,
    val serviceRunning: Boolean = false,
    val bgScanEnabled: Boolean = false,
    val pausedBySystemTimeout: Boolean = false,
    val timeoutAtMs: Long? = null,
    val dataSyncSessionStartMs: Long? = null,
    val dataSyncElapsedMsToday: Long = 0L,
    val quotaDateUtc: String = ""
) {
    val shouldRunActiveLoop: Boolean
        get() = uiAttachedCount > 0 || serviceRunning

    val backgroundStatus: BackgroundHarvestStatus
        get() = when {
            pausedBySystemTimeout && bgScanEnabled -> BackgroundHarvestStatus.PAUSED_DATA_SYNC_TIMEOUT
            serviceRunning && bgScanEnabled -> BackgroundHarvestStatus.RUNNING
            else -> BackgroundHarvestStatus.STOPPED
        }

    fun approxDataSyncElapsedMs(nowMs: Long): Long {
        val base = dataSyncElapsedMsToday.coerceAtLeast(0L)
        val active = if (serviceRunning && dataSyncSessionStartMs != null) {
            (nowMs - dataSyncSessionStartMs).coerceAtLeast(0L)
        } else {
            0L
        }
        return (base + active).coerceAtLeast(0L)
    }
}

data class LifecycleTransition(
    val state: RuntimeLifecycleState,
    val shouldRunActiveLoop: Boolean,
    val shouldResumeServiceOnForeground: Boolean = false,
    val shouldStopService: Boolean = false
)

class RuntimeLifecycleCoordinator(
    initialState: RuntimeLifecycleState = RuntimeLifecycleState()
) {
    private val lock = Any()
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<RuntimeLifecycleState> = _state.asStateFlow()

    val currentState: RuntimeLifecycleState
        get() = synchronized(lock) { _state.value }

    fun onUiAttached(): LifecycleTransition = synchronized(lock) {
        val cur = _state.value
        val next = cur.copy(uiAttachedCount = cur.uiAttachedCount + 1)
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop
        )
    }

    fun onUiDetached(): LifecycleTransition = synchronized(lock) {
        val cur = _state.value
        val next = cur.copy(uiAttachedCount = (cur.uiAttachedCount - 1).coerceAtLeast(0))
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop
        )
    }

    fun onServiceStarted(nowMs: Long = System.currentTimeMillis()): LifecycleTransition = synchronized(lock) {
        val cur = rollQuotaDateIfNeededLocked(_state.value, nowMs)
        val sessionStart = if (cur.serviceRunning && cur.dataSyncSessionStartMs != null) {
            cur.dataSyncSessionStartMs
        } else {
            nowMs
        }
        val next = cur.copy(
            serviceRunning = true,
            pausedBySystemTimeout = false,
            timeoutAtMs = null,
            dataSyncSessionStartMs = sessionStart
        )
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop
        )
    }

    fun onServiceStopped(nowMs: Long = System.currentTimeMillis()): LifecycleTransition = synchronized(lock) {
        val cur = settleSessionElapsedLocked(_state.value, nowMs)
        val next = cur.copy(
            serviceRunning = false,
            dataSyncSessionStartMs = null
        )
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop
        )
    }

    fun onUserStopService(nowMs: Long = System.currentTimeMillis()): LifecycleTransition = synchronized(lock) {
        val cur = settleSessionElapsedLocked(_state.value, nowMs)
        val next = cur.copy(
            serviceRunning = false,
            bgScanEnabled = false,
            pausedBySystemTimeout = false,
            timeoutAtMs = null,
            dataSyncSessionStartMs = null
        )
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop,
            shouldStopService = true
        )
    }

    fun onServiceTimeout(nowMs: Long = System.currentTimeMillis()): LifecycleTransition = synchronized(lock) {
        val cur = settleSessionElapsedLocked(_state.value, nowMs)
        val next = cur.copy(
            serviceRunning = false,
            bgScanEnabled = true,
            pausedBySystemTimeout = true,
            timeoutAtMs = nowMs,
            dataSyncSessionStartMs = null
        )
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop,
            shouldStopService = true
        )
    }

    fun onAppForegrounded(nowMs: Long = System.currentTimeMillis()): LifecycleTransition = synchronized(lock) {
        val cur = rollQuotaDateIfNeededLocked(_state.value, nowMs)
        val todayUtc = utcDateFor(nowMs)
        val shouldResume = cur.bgScanEnabled && (cur.pausedBySystemTimeout || !cur.serviceRunning)
        val next = cur.copy(
            pausedBySystemTimeout = false,
            timeoutAtMs = null,
            quotaDateUtc = todayUtc
        )
        _state.value = next
        LifecycleTransition(
            state = next,
            shouldRunActiveLoop = next.shouldRunActiveLoop,
            shouldResumeServiceOnForeground = shouldResume
        )
    }

    fun checkpointActiveServiceElapsed(nowMs: Long = System.currentTimeMillis()): RuntimeLifecycleState =
        synchronized(lock) {
            val cur = _state.value
            if (!cur.serviceRunning || cur.dataSyncSessionStartMs == null) {
                val rolled = rollQuotaDateIfNeededLocked(cur, nowMs)
                _state.value = rolled
                return@synchronized rolled
            }
            val settled = settleSessionElapsedLocked(cur, nowMs)
            val next = settled.copy(
                dataSyncSessionStartMs = maxOf(settled.dataSyncSessionStartMs ?: nowMs, nowMs)
            )
            _state.value = next
            next
        }

    fun onBgScanToggled(enabled: Boolean, nowMs: Long = System.currentTimeMillis()): LifecycleTransition =
        synchronized(lock) {
            if (enabled) {
                val cur = rollQuotaDateIfNeededLocked(_state.value, nowMs)
                val next = cur.copy(
                    bgScanEnabled = true,
                    pausedBySystemTimeout = false,
                    timeoutAtMs = null
                )
                _state.value = next
                LifecycleTransition(
                    state = next,
                    shouldRunActiveLoop = next.shouldRunActiveLoop,
                    shouldResumeServiceOnForeground = !next.serviceRunning
                )
            } else {
                val cur = settleSessionElapsedLocked(_state.value, nowMs)
                val next = cur.copy(
                    serviceRunning = false,
                    bgScanEnabled = false,
                    pausedBySystemTimeout = false,
                    timeoutAtMs = null,
                    dataSyncSessionStartMs = null
                )
                _state.value = next
                LifecycleTransition(
                    state = next,
                    shouldRunActiveLoop = next.shouldRunActiveLoop,
                    shouldStopService = true
                )
            }
        }

    private fun rollQuotaDateIfNeededLocked(
        state: RuntimeLifecycleState,
        nowMs: Long
    ): RuntimeLifecycleState {
        val todayUtc = utcDateFor(nowMs)
        if (state.quotaDateUtc.isBlank()) {
            return state.copy(quotaDateUtc = todayUtc)
        }
        if (state.quotaDateUtc == todayUtc) {
            return state
        }
        val midnightMs = LocalDate.parse(todayUtc).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val rolledSessionStart = if (state.serviceRunning && state.dataSyncSessionStartMs != null) {
            maxOf(state.dataSyncSessionStartMs, midnightMs).coerceAtMost(nowMs)
        } else {
            null
        }
        return state.copy(
            quotaDateUtc = todayUtc,
            dataSyncElapsedMsToday = 0L,
            dataSyncSessionStartMs = rolledSessionStart
        )
    }

    private fun settleSessionElapsedLocked(
        state: RuntimeLifecycleState,
        nowMs: Long
    ): RuntimeLifecycleState {
        val rolled = rollQuotaDateIfNeededLocked(state, nowMs)
        val delta = if (rolled.serviceRunning && rolled.dataSyncSessionStartMs != null) {
            (nowMs - rolled.dataSyncSessionStartMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val updatedElapsed = (rolled.dataSyncElapsedMsToday.coerceAtLeast(0L) + delta).coerceAtLeast(0L)
        return rolled.copy(dataSyncElapsedMsToday = updatedElapsed)
    }

    companion object {
        const val DATA_SYNC_SOFT_LIMIT_MS = 21_600_000L // 6 hours

        fun utcDateFor(epochMs: Long): String =
            Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()
    }
}
