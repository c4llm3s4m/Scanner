package com.siam.perpradarscanner

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.siam.perpradarscanner.data.alert.SignalAlertNotifier
import com.siam.perpradarscanner.ui.screens.ScannerScreen
import com.siam.perpradarscanner.ui.theme.PerpRadarScannerTheme
import com.siam.perpradarscanner.ui.viewmodel.ScannerViewModel

class MainActivity : ComponentActivity() {

    private var pendingSymbolFromNotification by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingSymbolFromNotification = intent?.getStringExtra(SignalAlertNotifier.EXTRA_SYMBOL)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            PerpRadarScannerTheme {
                val scannerViewModel: ScannerViewModel = viewModel()
                val symbolExtra = pendingSymbolFromNotification
                LaunchedEffect(symbolExtra) {
                    if (!symbolExtra.isNullOrBlank()) {
                        scannerViewModel.openSymbolDetail(symbolExtra)
                        pendingSymbolFromNotification = null
                    }
                }
                ScannerScreen(viewModel = scannerViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val symbol = intent.getStringExtra(SignalAlertNotifier.EXTRA_SYMBOL)
        if (!symbol.isNullOrBlank()) {
            pendingSymbolFromNotification = symbol
        }
    }
}
