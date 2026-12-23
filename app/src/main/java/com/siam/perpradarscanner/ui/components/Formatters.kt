package com.siam.perpradarscanner.ui.components

import androidx.compose.ui.graphics.Color
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.WarningFlag
import com.siam.perpradarscanner.ui.theme.AmberWarning
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.EmeraldBull
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.GreenPositive
import com.siam.perpradarscanner.ui.theme.OrangeTrap
import com.siam.perpradarscanner.ui.theme.RedBear
import com.siam.perpradarscanner.ui.theme.SkyExit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object TelemetryFormat {

    fun price(value: Double): String {
        if (value <= 0.0) return "$0.00"
        val decimals = when {
            value >= 1000.0 -> 2
            value >= 10.0 -> 3
            value >= 1.0 -> 4
            value >= 0.01 -> 6
            else -> 7
        }
        return "$" + "%.${decimals}f".format(Locale.US, value)
    }

    fun signedPct(value: Double, decimals: Int = 2): String {
        val sign = if (value > 0.0) "+" else ""
        return "$sign%.${decimals}f%%".format(Locale.US, value)
    }

    fun compactUsd(value: Double): String {
        val a = abs(value)
        val sign = if (value < 0.0) "-" else ""
        return when {
            a >= 1_000_000_000.0 -> "$sign$%.2fB".format(Locale.US, a / 1_000_000_000.0)
            a >= 1_000_000.0 -> "$sign$%.1fM".format(Locale.US, a / 1_000_000.0)
            a >= 1_000.0 -> "$sign$%.1fK".format(Locale.US, a / 1_000.0)
            else -> "$sign$%.0f".format(Locale.US, a)
        }
    }

    fun compactVol(value: Double): String {
        if (!value.isFinite()) return "0.00"
        val a = abs(value)
        val sign = if (value < 0.0) "-" else ""
        return when {
            a >= 1_000_000_000.0 -> "$sign%.2fB".format(Locale.US, a / 1_000_000_000.0)
            a >= 1_000_000.0 -> "$sign%.2fM".format(Locale.US, a / 1_000_000.0)
            a >= 1_000.0 -> "$sign%.2fK".format(Locale.US, a / 1_000.0)
            else -> "$sign%.2f".format(Locale.US, a)
        }
    }

    fun effort(ratio: Double): String = "%.2fx".format(Locale.US, ratio)

    fun timeHms(timestampMs: Long): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return fmt.format(Date(timestampMs))
    }

    fun stageColor(stage: String, bearSub: BearSubStage = BearSubStage.NONE): Color = when (stage) {
        "EARLY BULL" -> GreenPositive
        "ESTABLISHED BULL" -> EmeraldBull
        "LATE-STAGE BULL" -> GoldNeutral
        "BULL EXHAUSTION" -> OrangeTrap
        "DISTRIBUTION" -> AmberWarning
        "EARLY / ESTABLISHED BEAR" -> if (bearSub == BearSubStage.EARLY_BEAR) CoralNegative else RedBear
        "LATE-STAGE BEAR / SQUEEZE RISK" -> OrangeTrap
        else -> GrayText
    }

    fun stageDisplayName(stage: String, bearSub: BearSubStage): String =
        if (stage == "EARLY / ESTABLISHED BEAR" && bearSub != BearSubStage.NONE) {
            bearSub.label
        } else {
            stage
        }

    fun directionScoreColor(score: Int): Color = when {
        score > 70 -> GreenPositive
        score > 55 -> EmeraldBull
        score >= 45 -> GrayText
        score >= 30 -> OrangeTrap
        else -> CoralNegative
    }

    fun crowdingColor(score: Int): Color = when {
        score >= 75 -> CoralNegative
        score >= 60 -> OrangeTrap
        score >= 40 -> GoldNeutral
        else -> EmeraldBull
    }

    fun tradeabilityColor(tier: String): Color = when (tier) {
        "PREMIUM" -> GreenPositive
        "GOOD" -> EmeraldBull
        "CHOPPY" -> GoldNeutral
        "VERY POOR" -> OrangeTrap
        else -> CoralNegative
    }

    fun warningFlagColor(flag: WarningFlag): Color = when (flag) {
        WarningFlag.LOW_TRADEABILITY -> CoralNegative
        WarningFlag.LONG_TRAP -> OrangeTrap
        WarningFlag.SQUEEZE_RISK -> AmberWarning
        WarningFlag.LEVERAGED_STANDOFF -> SkyExit
        WarningFlag.DEAD_MARKET -> AmberWarning
    }

    fun valtScaleColor(volScaleFactor: Double, isHighIntensity: Boolean = false): Color = when {
        volScaleFactor >= 1.0 && isHighIntensity -> GreenPositive
        volScaleFactor >= 1.0 -> GreenPositive
        volScaleFactor >= 0.65 -> AmberWarning
        else -> CoralNegative
    }
}
