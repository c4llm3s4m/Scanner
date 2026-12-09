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
import com.siam.perpradarscanner.data.model.ScannerRowState
import com.siam.perpradarscanner.data.model.StageTransitionEvent
import java.util.Locale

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

            val body = formatNotificationBody(transition, row)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("PerpRadar Signal • ${transition.toStage}")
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

    companion object {
        const val CHANNEL_ID = "perp_radar_signals"
        const val EXTRA_SYMBOL = "extra_signal_symbol"

        fun shouldTriggerTransitionAlert(
            transition: StageTransitionEvent?,
            row: ScannerRowState,
            alertsEnabled: Boolean
        ): Boolean {
            if (!alertsEnabled || transition == null) return false
            if (row.valtState.isDeadMarket) return false
            return transition.toStage == "EARLY BULL" || transition.toStage == "EARLY BEAR"
        }

        fun formatNotificationBody(
            transition: StageTransitionEvent,
            row: ScannerRowState
        ): String = "${row.symbol} (${row.timeframe}): ${transition.toStage} • " +
            "Trade ${transition.tradeabilityScore} (${transition.tradeabilityTier}) • " +
            "VolScale ${"%.2f".format(Locale.US, row.valtState.volScaleFactor)}x"
    }
}
