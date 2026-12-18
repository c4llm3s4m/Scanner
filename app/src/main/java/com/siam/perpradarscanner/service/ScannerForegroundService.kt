package com.siam.perpradarscanner.service

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.siam.perpradarscanner.MainActivity
import com.siam.perpradarscanner.PerpRadarApp
import com.siam.perpradarscanner.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class ScannerForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val runtime = PerpRadarApp.from(this).scannerRuntime

        if (intent?.action == ACTION_STOP) {
            runtime.onUserStopService()
            _isRunning.value = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent == null) {
            _isRunning.value = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val lifecycle = runtime.lifecycleState.value
        val bgEnabled = runtime.prefs.isBgScanEnabled() && lifecycle.bgScanEnabled
        val pausedByTimeout = lifecycle.pausedBySystemTimeout || runtime.prefs.isPausedBySystemTimeout()
        if (!bgEnabled || pausedByTimeout) {
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannels(this)
        val runtimeSnap = runtime.runtimeState.value
        val harvestSnap = runtime.mlHarvestStatus.value
        val tf = intent.getStringExtra(EXTRA_TIMEFRAME) ?: runtimeSnap.timeframe
        val cadenceLabel = intent.getStringExtra(EXTRA_CADENCE_LABEL) ?: runtimeSnap.cadence.label
        val activeTfs = intent.getStringArrayListExtra(EXTRA_ACTIVE_TIMEFRAMES)
            ?.filter { it.isNotBlank() }
            ?: runtimeSnap.activeScanTimeframes
        val mlRowsToday = harvestSnap.state.totalRowsTodayByTf.values.sum()
        val elapsedMs = lifecycle.approxDataSyncElapsedMs(System.currentTimeMillis())

        val notification = buildOngoingNotification(
            context = this,
            timeframe = tf,
            cadenceLabel = cadenceLabel,
            activeTimeframes = activeTfs,
            mlHarvestEnabled = harvestSnap.config.enabled,
            mlRowsToday = mlRowsToday,
            approxDataSyncElapsedMs = elapsedMs
        )

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }

        val startedForeground = try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            true
        } catch (t: Throwable) {
            if (isForegroundStartRestriction(t)) {
                false
            } else {
                throw t
            }
        }

        if (!startedForeground) {
            _isRunning.value = false
            runtime.onServiceStopped()
            stopSelf()
            return START_NOT_STICKY
        }

        cancelTimeoutNotification(this)
        _isRunning.value = true
        runtime.onServiceStarted()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        stopDueToSystemTimeout()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopDueToSystemTimeout()
    }

    private fun stopDueToSystemTimeout() {
        PerpRadarApp.from(this).scannerRuntime.onServiceTimeout()
        _isRunning.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        postTimeoutResumeNotification()
    }

    override fun onDestroy() {
        _isRunning.value = false
        PerpRadarApp.from(this).scannerRuntime.onServiceStopped()
        super.onDestroy()
    }

    private fun postTimeoutResumeNotification() {
        if (!hasNotificationPermission(this)) return
        ensureChannels(this)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val resumeIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_RESUME_BG_SCAN, true)
        }
        val resumePendingIntent = PendingIntent.getActivity(
            this,
            TIMEOUT_NOTIFICATION_ID,
            resumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, TIMEOUT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ML Harvesting Paused (6h Android Limit)")
            .setContentText("Tap to open PerpRadar and resume background ML harvesting.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(resumePendingIntent)
            .build()

        runCatching {
            manager.notify(TIMEOUT_NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "perp_radar_bg_scan"
        const val TIMEOUT_CHANNEL_ID = "perp_radar_bg_pause"
        const val NOTIFICATION_ID = 4101
        const val TIMEOUT_NOTIFICATION_ID = 4102
        const val ACTION_START = "com.siam.perpradarscanner.action.START_BG_SCAN"
        const val ACTION_STOP = "com.siam.perpradarscanner.action.STOP_BG_SCAN"
        const val EXTRA_TIMEFRAME = "extra_timeframe"
        const val EXTRA_CADENCE_LABEL = "extra_cadence_label"
        const val EXTRA_ACTIVE_TIMEFRAMES = "extra_active_timeframes"
        const val EXTRA_RESUME_BG_SCAN = "extra_resume_bg_scan"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun startIfAllowed(
            context: Context,
            timeframe: String,
            cadenceLabel: String,
            activeTimeframes: List<String> = emptyList()
        ): Boolean {
            return try {
                val intent = Intent(context, ScannerForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_TIMEFRAME, timeframe)
                    putExtra(EXTRA_CADENCE_LABEL, cadenceLabel)
                    putStringArrayListExtra(EXTRA_ACTIVE_TIMEFRAMES, ArrayList(activeTimeframes))
                }
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (t: Throwable) {
                if (isForegroundStartRestriction(t)) {
                    _isRunning.value = false
                    PerpRadarApp.from(context).scannerRuntime.onServiceStopped()
                    false
                } else {
                    throw t
                }
            }
        }

        fun updateNotificationIfRunning(
            context: Context,
            timeframe: String,
            cadenceLabel: String,
            activeTimeframes: List<String>,
            mlHarvestEnabled: Boolean,
            mlRowsToday: Int,
            approxDataSyncElapsedMs: Long
        ) {
            if (!_isRunning.value || !hasNotificationPermission(context)) return
            ensureChannels(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val notification = buildOngoingNotification(
                context = context,
                timeframe = timeframe,
                cadenceLabel = cadenceLabel,
                activeTimeframes = activeTimeframes,
                mlHarvestEnabled = mlHarvestEnabled,
                mlRowsToday = mlRowsToday,
                approxDataSyncElapsedMs = approxDataSyncElapsedMs
            )
            runCatching {
                manager.notify(NOTIFICATION_ID, notification)
            }
        }

        fun cancelTimeoutNotification(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            runCatching {
                manager.cancel(TIMEOUT_NOTIFICATION_ID)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ScannerForegroundService::class.java))
            }
            _isRunning.value = false
        }

        private fun isForegroundStartRestriction(t: Throwable): Boolean =
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t is ForegroundServiceStartNotAllowedException) ||
                t is SecurityException ||
                t is IllegalStateException

        private fun hasNotificationPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        private fun ensureChannels(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "PerpRadar Background Scan",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps Binance futures cadence scans & ML harvesting active"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(TIMEOUT_CHANNEL_ID) == null) {
                val pauseChannel = NotificationChannel(
                    TIMEOUT_CHANNEL_ID,
                    "PerpRadar Background Pause Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when Android dataSync 6-hour limit pauses background harvesting"
                    setShowBadge(true)
                }
                manager.createNotificationChannel(pauseChannel)
            }
        }

        private fun buildOngoingNotification(
            context: Context,
            timeframe: String,
            cadenceLabel: String,
            activeTimeframes: List<String>,
            mlHarvestEnabled: Boolean,
            mlRowsToday: Int,
            approxDataSyncElapsedMs: Long
        ): Notification {
            val bgTfs = activeTimeframes.filterNot { it.equals(timeframe, ignoreCase = true) }
            val tfSummary = if (bgTfs.isEmpty()) timeframe else "$timeframe + BG ${bgTfs.joinToString(",")}"
            val mlPart = if (mlHarvestEnabled) "ML ${mlRowsToday}r" else "Rules only"
            val uptimePart = formatShortDuration(approxDataSyncElapsedMs)

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val stopIntent = Intent(context, ScannerForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPendingIntent = PendingIntent.getService(
                context,
                1,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("PerpRadar Background Scanner")
                .setContentText("Harvesting ($tfSummary • $cadenceLabel • $mlPart • $uptimePart)")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openPendingIntent)
                .addAction(0, "Stop", stopPendingIntent)
                .build()
        }

        private fun formatShortDuration(elapsedMs: Long): String {
            val totalMin = (elapsedMs.coerceAtLeast(0L) / 60_000L).toInt()
            val hours = totalMin / 60
            val mins = totalMin % 60
            return String.format(Locale.US, "%dh%02dm", hours, mins)
        }
    }
}
