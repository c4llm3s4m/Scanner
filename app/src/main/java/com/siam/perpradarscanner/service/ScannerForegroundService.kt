package com.siam.perpradarscanner.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.siam.perpradarscanner.MainActivity
import com.siam.perpradarscanner.R
import com.siam.perpradarscanner.data.pref.ScannerPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ScannerForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ScannerPreferences(applicationContext).setBgScanEnabled(false)
            _isRunning.value = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val tf = intent?.getStringExtra(EXTRA_TIMEFRAME)
            ?: ScannerPreferences(applicationContext).getTimeframe()
        val cadenceLabel = intent?.getStringExtra(EXTRA_CADENCE_LABEL)
            ?: ScannerPreferences(applicationContext).getCadence().label
        val activeTfs = intent?.getStringArrayListExtra(EXTRA_ACTIVE_TIMEFRAMES)
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val bgTfs = activeTfs.filterNot { it.equals(tf, ignoreCase = true) }
        val tfSummary = if (bgTfs.isEmpty()) {
            tf
        } else {
            "$tf + BG ${bgTfs.joinToString(",")}"
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScannerForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("PerpRadar Background Scanner")
            .setContentText("Active scanning ($tfSummary • cadence $cadenceLabel)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Stop", stopPendingIntent)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        _isRunning.value = true
        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        stopDueToSystemTimeout()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopDueToSystemTimeout()
    }

    private fun stopDueToSystemTimeout() {
        ScannerPreferences(applicationContext).setBgScanEnabled(false)
        _isRunning.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        super.onDestroy()
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "PerpRadar Background Scan",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Binance futures cadence scans active while screen dims or split-screened"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "perp_radar_bg_scan"
        const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.siam.perpradarscanner.action.START_BG_SCAN"
        const val ACTION_STOP = "com.siam.perpradarscanner.action.STOP_BG_SCAN"
        const val EXTRA_TIMEFRAME = "extra_timeframe"
        const val EXTRA_CADENCE_LABEL = "extra_cadence_label"
        const val EXTRA_ACTIVE_TIMEFRAMES = "extra_active_timeframes"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun startOrUpdate(
            context: Context,
            timeframe: String,
            cadenceLabel: String,
            activeTimeframes: List<String> = emptyList()
        ): Boolean = runCatching {
            val intent = Intent(context, ScannerForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TIMEFRAME, timeframe)
                putExtra(EXTRA_CADENCE_LABEL, cadenceLabel)
                putStringArrayListExtra(EXTRA_ACTIVE_TIMEFRAMES, ArrayList(activeTimeframes))
            }
            ContextCompat.startForegroundService(context, intent)
            true
        }.getOrElse { false }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ScannerForegroundService::class.java))
            }
            _isRunning.value = false
        }
    }
}
