package com.siam.perpradarscanner.data.pref

import android.content.Context
import androidx.core.content.edit
import com.siam.perpradarscanner.data.engine.ValtEngine
import com.siam.perpradarscanner.data.model.ScanCadence
import com.siam.perpradarscanner.data.model.Timeframe
import com.siam.perpradarscanner.data.model.UniversePreset
import com.siam.perpradarscanner.data.model.ValtMoveMode
import com.siam.perpradarscanner.data.rule.PaperBotEngine

class ScannerPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPinnedSymbols(): Set<String> =
        prefs.getStringSet(KEY_PINNED_SYMBOLS, emptySet())?.toSet() ?: emptySet()

    fun setPinnedSymbols(symbols: Set<String>) {
        prefs.edit {
            putStringSet(KEY_PINNED_SYMBOLS, symbols.toSet())
        }
    }

    fun getTimeframe(): String {
        val raw = prefs.getString(KEY_TIMEFRAME, Timeframe.TF_5M.apiValue)
        return Timeframe.entries.firstOrNull {
            it.apiValue.equals(raw, ignoreCase = true)
        }?.apiValue ?: Timeframe.TF_5M.apiValue
    }

    fun setTimeframe(tf: String) {
        val valid = Timeframe.entries.firstOrNull {
            it.apiValue.equals(tf, ignoreCase = true)
        }?.apiValue ?: Timeframe.TF_5M.apiValue
        prefs.edit {
            putString(KEY_TIMEFRAME, valid)
        }
    }

    fun getPreset(): UniversePreset {
        val raw = prefs.getString(KEY_PRESET, UniversePreset.TOP_20_VOL.name)
        return runCatching { UniversePreset.valueOf(raw ?: "") }
            .getOrDefault(UniversePreset.TOP_20_VOL)
    }

    fun setPreset(preset: UniversePreset) {
        prefs.edit {
            putString(KEY_PRESET, preset.name)
        }
    }

    fun getCadence(): ScanCadence {
        val raw = prefs.getString(KEY_CADENCE, ScanCadence.SEC_45.name)
        return runCatching { ScanCadence.valueOf(raw ?: "") }
            .getOrDefault(ScanCadence.SEC_45)
    }

    fun setCadence(cadence: ScanCadence) {
        prefs.edit {
            putString(KEY_CADENCE, cadence.name)
        }
    }

    fun getTargetVolPct(timeframe: String): Double {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        val key = "${KEY_TARGET_VOL_PREFIX}$canonicalTf"
        val defaultVal = ValtEngine.defaultSpecForTimeframe(canonicalTf).minTargetVolPct
        if (!prefs.contains(key)) {
            return defaultVal
        }
        val raw = prefs.getFloat(key, defaultVal.toFloat())
        return raw.toDouble().coerceIn(ValtEngine.MIN_TARGET_VOL_PCT, ValtEngine.MAX_TARGET_VOL_PCT)
    }

    fun setTargetVolPct(timeframe: String, value: Double) {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        val clamped = value.coerceIn(ValtEngine.MIN_TARGET_VOL_PCT, ValtEngine.MAX_TARGET_VOL_PCT)
        prefs.edit {
            putFloat("${KEY_TARGET_VOL_PREFIX}$canonicalTf", clamped.toFloat())
        }
    }

    fun resetTargetVolPct(timeframe: String) {
        val canonicalTf = Timeframe.fromApi(timeframe).apiValue
        prefs.edit {
            remove("${KEY_TARGET_VOL_PREFIX}$canonicalTf")
        }
    }

    fun getValtMoveMode(): ValtMoveMode {
        val raw = prefs.getString(KEY_VALT_MOVE_MODE, ValtMoveMode.FULL_CANDLE.name)
        return runCatching { ValtMoveMode.valueOf(raw ?: "") }
            .getOrDefault(ValtMoveMode.FULL_CANDLE)
    }

    fun setValtMoveMode(mode: ValtMoveMode) {
        prefs.edit {
            putString(KEY_VALT_MOVE_MODE, mode.name)
        }
    }

    fun isAlertsEnabled(): Boolean = prefs.getBoolean(KEY_ALERTS_ENABLED, true)

    fun setAlertsEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_ALERTS_ENABLED, enabled)
        }
    }

    fun getCleanSignalsOnly(): Boolean = prefs.getBoolean(KEY_CLEAN_SIGNALS_ONLY, true)

    fun setCleanSignalsOnly(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_CLEAN_SIGNALS_ONLY, enabled)
        }
    }

    fun isBgScanEnabled(): Boolean = prefs.getBoolean(KEY_BG_SCAN_ENABLED, false)

    fun setBgScanEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_BG_SCAN_ENABLED, enabled)
        }
    }

    fun isPausedBySystemTimeout(): Boolean =
        prefs.getBoolean(KEY_PAUSED_BY_SYSTEM_TIMEOUT, false)

    fun setPausedBySystemTimeout(paused: Boolean) {
        prefs.edit {
            putBoolean(KEY_PAUSED_BY_SYSTEM_TIMEOUT, paused)
        }
    }

    fun getTimeoutAtMs(): Long? {
        val raw = prefs.getLong(KEY_TIMEOUT_AT_MS, -1L)
        return if (raw > 0L) raw else null
    }

    fun setTimeoutAtMs(timeoutAtMs: Long?) {
        prefs.edit {
            if (timeoutAtMs == null || timeoutAtMs <= 0L) {
                remove(KEY_TIMEOUT_AT_MS)
            } else {
                putLong(KEY_TIMEOUT_AT_MS, timeoutAtMs)
            }
        }
    }

    fun getDataSyncElapsedMsToday(): Long =
        prefs.getLong(KEY_DATA_SYNC_ELAPSED_MS_TODAY, 0L).coerceAtLeast(0L)

    fun setDataSyncElapsedMsToday(elapsedMs: Long) {
        prefs.edit {
            putLong(KEY_DATA_SYNC_ELAPSED_MS_TODAY, elapsedMs.coerceAtLeast(0L))
        }
    }

    fun getDataSyncQuotaDateUtc(): String =
        prefs.getString(KEY_DATA_SYNC_QUOTA_DATE_UTC, "") ?: ""

    fun setDataSyncQuotaDateUtc(dateUtc: String) {
        prefs.edit {
            putString(KEY_DATA_SYNC_QUOTA_DATE_UTC, dateUtc)
        }
    }

    fun getBotMaxConcurrentPositions(): Int =
        prefs.getInt(KEY_BOT_MAX_CONCURRENT, PaperBotEngine.DEFAULT_MAX_CONCURRENT_POSITIONS)
            .coerceIn(1, PaperBotEngine.MAX_OPEN_POSITIONS)

    fun setBotMaxConcurrentPositions(value: Int) {
        prefs.edit {
            putInt(KEY_BOT_MAX_CONCURRENT, value.coerceIn(1, PaperBotEngine.MAX_OPEN_POSITIONS))
        }
    }

    fun getBotMaxOpenPositionsPerRule(): Int =
        prefs.getInt(KEY_BOT_MAX_PER_RULE, PaperBotEngine.DEFAULT_MAX_POSITIONS_PER_RULE)
            .coerceIn(0, PaperBotEngine.MAX_OPEN_POSITIONS)

    fun setBotMaxOpenPositionsPerRule(value: Int) {
        prefs.edit {
            putInt(KEY_BOT_MAX_PER_RULE, value.coerceIn(0, PaperBotEngine.MAX_OPEN_POSITIONS))
        }
    }

    fun isBotDisableDca(): Boolean =
        prefs.getBoolean(KEY_BOT_DISABLE_DCA, PaperBotEngine.DEFAULT_DISABLE_DCA)

    fun setBotDisableDca(disabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_BOT_DISABLE_DCA, disabled)
        }
    }

    companion object {
        private const val PREFS_NAME = "perp_radar_scanner_prefs"
        private const val KEY_PINNED_SYMBOLS = "pinned_symbols"
        private const val KEY_TIMEFRAME = "timeframe"
        private const val KEY_PRESET = "universe_preset"
        private const val KEY_CADENCE = "scan_cadence"
        private const val KEY_TARGET_VOL_PREFIX = "valt_target_vol_"
        private const val KEY_VALT_MOVE_MODE = "valt_move_mode"
        private const val KEY_ALERTS_ENABLED = "alerts_enabled"
        private const val KEY_CLEAN_SIGNALS_ONLY = "clean_signals_only"
        private const val KEY_BG_SCAN_ENABLED = "bg_scan_enabled"
        private const val KEY_PAUSED_BY_SYSTEM_TIMEOUT = "bg_scan_paused_by_timeout"
        private const val KEY_TIMEOUT_AT_MS = "bg_scan_timeout_at_ms"
        private const val KEY_DATA_SYNC_ELAPSED_MS_TODAY = "data_sync_elapsed_ms_today"
        private const val KEY_DATA_SYNC_QUOTA_DATE_UTC = "data_sync_quota_date_utc"
        private const val KEY_BOT_MAX_CONCURRENT = "bot_max_concurrent_positions"
        private const val KEY_BOT_MAX_PER_RULE = "bot_max_open_positions_per_rule"
        private const val KEY_BOT_DISABLE_DCA = "bot_disable_dca"
    }
}
