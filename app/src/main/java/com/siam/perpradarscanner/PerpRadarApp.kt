package com.siam.perpradarscanner

import android.app.Application
import android.content.Context
import com.siam.perpradarscanner.data.runtime.ScannerRuntime
import com.siam.perpradarscanner.telemetry.TelemetryProvider

class PerpRadarApp : Application() {

    lateinit var scannerRuntime: ScannerRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        scannerRuntime = ScannerRuntime(this)
        TelemetryProvider.registerLiveInstances(
            ruleStore = scannerRuntime.ruleStore,
            ruleEventRecorder = scannerRuntime.ruleEventRecorder,
            paperBotEngine = scannerRuntime.paperBotEngine
        )
    }

    companion object {
        fun from(context: Context): PerpRadarApp =
            context.applicationContext as PerpRadarApp
    }
}
