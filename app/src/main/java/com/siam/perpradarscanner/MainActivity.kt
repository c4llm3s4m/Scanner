package com.siam.perpradarscanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.siam.perpradarscanner.ui.screens.ScannerScreen
import com.siam.perpradarscanner.ui.theme.PerpRadarScannerTheme
import com.siam.perpradarscanner.ui.viewmodel.ScannerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            PerpRadarScannerTheme {
                val scannerViewModel: ScannerViewModel = viewModel()
                ScannerScreen(viewModel = scannerViewModel)
            }
        }
    }
}
