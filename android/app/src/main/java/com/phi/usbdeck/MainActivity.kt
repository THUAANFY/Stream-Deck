package com.phi.usbdeck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.phi.usbdeck.dashboard.DashboardScreen
import com.phi.usbdeck.ui.theme.USBDeckTheme

class MainActivity : ComponentActivity() {
    private lateinit var usbClient: UsbDeckClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbClient = UsbDeckClient()
        enableEdgeToEdge()
        setContent {
            USBDeckTheme {
                Scaffold(modifier = Modifier.fillMaxSize(), contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    DashboardScreen(
                        state = usbClient.state,
                        onConnect = usbClient::connect,
                        onVolumeChange = usbClient::changeVolume,
                        onVolumeChangeFinished = usbClient::finishVolumeChange,
                        onToggleMute = usbClient::toggleMute,
                        onRunAction = usbClient::runAction,
                        modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                    )
                }
            }
        }
    }

    override fun onStop() {
        usbClient.disconnectForBackground()
        super.onStop()
    }

    override fun onDestroy() {
        usbClient.close()
        super.onDestroy()
    }
}
