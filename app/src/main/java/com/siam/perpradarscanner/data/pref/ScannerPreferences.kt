package com.siam.perpradarscanner.data.pref

import android.content.Context
import androidx.core.content.edit
import com.siam.perpradarscanner.data.model.ScanCadence
import com.siam.perpradarscanner.data.model.UniversePreset

class ScannerPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPinnedSymbols(): Set<String> =
        prefs.getStringSet(KEY_PINNED_SYMBOLS, emptySet())?.toSet() ?: emptySet()

    fun setPinnedSymbols(symbols: Set<String>) {
        prefs.edit {
            putStringSet(KEY_PINNED_SYMBOLS, symbols.toSet())
        }
    }

    fun getTimeframe(): String =
        prefs.getString(KEY_TIMEFRAME, "5m") ?: "5m"

    fun setTimeframe(tf: String) {
        prefs.edit {
            putString(KEY_TIMEFRAME, tf)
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

    companion object {
        private const val PREFS_NAME = "perp_radar_scanner_prefs"
        private const val KEY_PINNED_SYMBOLS = "pinned_symbols"
        private const val KEY_TIMEFRAME = "timeframe"
        private const val KEY_PRESET = "universe_preset"
        private const val KEY_CADENCE = "scan_cadence"
    }
}
