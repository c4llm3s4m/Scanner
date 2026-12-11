package com.siam.perpradarscanner.data.alert

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.siam.perpradarscanner.MainActivity
import com.siam.perpradarscanner.R
import com.siam.perpradarscanner.data.model.BearSubStage
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class SignalAlertNotifier(private val context: Context) {

    init {
        ensureChannel()
    }

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "PerpRadar Clean Signals",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Confirmed EARLY BULL and EARLY BEAR stage transitions that pass VALT volatility"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun notifyTransition(
        transition: StageTransitionEvent,
        row: ScannerRowState
    ) {
        ensureChannel()

        val canPostNotification = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

        if (canPostNotification) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_SYMBOL, row.symbol)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                row.symbol.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val cleanPrefix = if (isCleanSetup(row, transition.toStage)) "CLEAN " else ""
            val body = formatNotificationBody(transition, row)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("PerpRadar Signal • $cleanPrefix${transition.toStage}")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            runCatching {
                NotificationManagerCompat.from(context)
                    .notify((row.symbol + row.timeframe).hashCode(), notification)
            }
        }

        playSubtleChimeAndHaptic()
    }

    fun notifyRuleAlert(
        ruleTitle: String,
        priority: String,
        row: ScannerRowState,
        summary: String
    ) {
        ensureChannel()

        val canPostNotification = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

        if (canPostNotification) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_SYMBOL, row.symbol)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                (ruleTitle + row.symbol).hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val body = if (summary.isNotBlank()) {
                "${row.symbol} (${row.timeframe}): $summary"
            } else {
                "${row.symbol} (${row.timeframe}) • ${row.confirmedStage}"
            }
            val notifPriority = if (priority.equals("HIGH", ignoreCase = true)) {
                NotificationCompat.PRIORITY_HIGH
            } else {
                NotificationCompat.PRIORITY_DEFAULT
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Rule Alert • $ruleTitle")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(notifPriority)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            runCatching {
                NotificationManagerCompat.from(context)
                    .notify((ruleTitle + row.symbol + row.timeframe).hashCode(), notification)
            }
        }

        if (priority.equals("HIGH", ignoreCase = true)) {
            playSubtleChimeAndHaptic()
        }
    }

    private fun playSubtleChimeAndHaptic() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = if (uri != null) RingtoneManager.getRingtone(context, uri) else null
            if (ringtone != null) {
                ringtone.play()
            } else {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
                tone.release()
            }
        }

        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
        }
    }

    class TransitionAlertTracker {
        private val alertedStageKeys = HashSet<Triple<String, String, String>>()
        private val syntheticIdCounter = AtomicLong(1_000_000L)

        @Synchronized
        fun markBaselineIfAlreadyClean(row: ScannerRowState) {
            val activeEarlyStage = activeEarlyStageLabel(row)
            if (activeEarlyStage != "EARLY BULL") {
                alertedStageKeys.remove(Triple(row.symbol, row.timeframe, "EARLY BULL"))
            }
            if (activeEarlyStage != "EARLY BEAR") {
                alertedStageKeys.remove(Triple(row.symbol, row.timeframe, "EARLY BEAR"))
            }
            if (activeEarlyStage != null && isCleanSetup(row, activeEarlyStage)) {
                alertedStageKeys.add(Triple(row.symbol, row.timeframe, activeEarlyStage))
            }
        }

        @Synchronized
        fun evaluateAlertEvent(
            transition: StageTransitionEvent?,
            row: ScannerRowState,
            alertsEnabled: Boolean,
            cleanSignalsOnly: Boolean = true
        ): StageTransitionEvent? {
            val activeEarlyStage = activeEarlyStageLabel(row)

            if (activeEarlyStage != "EARLY BULL") {
                alertedStageKeys.remove(Triple(row.symbol, row.timeframe, "EARLY BULL"))
            }
            if (activeEarlyStage != "EARLY BEAR") {
                alertedStageKeys.remove(Triple(row.symbol, row.timeframe, "EARLY BEAR"))
            }

            if (activeEarlyStage == null) return null

            val dedupKey = Triple(row.symbol, row.timeframe, activeEarlyStage)
            if (dedupKey in alertedStageKeys) return null

            val candidateEvent = when {
                transition != null && transition.toStage == activeEarlyStage -> transition
                isCleanSetup(row, activeEarlyStage) -> StageTransitionEvent(
                    id = syntheticIdCounter.getAndIncrement(),
                    timestampMs = row.updatedAtMs,
                    symbol = row.symbol,
                    timeframe = row.timeframe,
                    fromStage = activeEarlyStage,
                    toStage = activeEarlyStage,
                    tradeabilityScore = row.card8.tradeabilityScore,
                    tradeabilityTier = row.card8.tradeabilityTier,
                    price = row.livePrice
                )
                else -> null
            } ?: return null

            return if (
                shouldTriggerTransitionAlert(
                    transition = candidateEvent,
                    row = row,
                    alertsEnabled = alertsEnabled,
                    cleanSignalsOnly = cleanSignalsOnly
                )
            ) {
                alertedStageKeys.add(dedupKey)
                candidateEvent
            } else {
                null
            }
        }

        companion object {
            fun activeEarlyStageLabel(row: ScannerRowState): String? = when {
                row.confirmedStage == "EARLY BULL" -> "EARLY BULL"
                row.confirmedStage == "EARLY / ESTABLISHED BEAR" &&
                    row.confirmedBearSubStage == BearSubStage.EARLY_BEAR -> "EARLY BEAR"
                else -> null
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "perp_radar_signals"
        const val EXTRA_SYMBOL = "extra_signal_symbol"

        fun isCleanSetup(row: ScannerRowState, targetStage: String? = null): Boolean = when (targetStage) {
            "EARLY BULL" -> row.cleanBullChecklist.isClean
            "EARLY BEAR" -> row.cleanBearChecklist.isClean
            else -> row.cleanBullChecklist.isClean || row.cleanBearChecklist.isClean
        }

        fun shouldTriggerTransitionAlert(
            transition: StageTransitionEvent?,
            row: ScannerRowState,
            alertsEnabled: Boolean,
            cleanSignalsOnly: Boolean = true
        ): Boolean {
            if (!alertsEnabled || transition == null) return false
            if (row.valtState.isDeadMarket) return false
            if (transition.toStage != "EARLY BULL" && transition.toStage != "EARLY BEAR") return false
            if (!cleanSignalsOnly) return true
            return isCleanSetup(row, transition.toStage)
        }

        fun formatNotificationBody(
            transition: StageTransitionEvent,
            row: ScannerRowState
        ): String {
            val cleanPrefix = if (isCleanSetup(row)) "CLEAN " else ""
            return "${row.symbol} (${row.timeframe}): ${cleanPrefix}${transition.toStage} • " +
                "Trade ${transition.tradeabilityScore} (${transition.tradeabilityTier}) • " +
                "VolScale ${"%.2f".format(Locale.US, row.valtState.volScaleFactor)}x"
        }
    }
}
