package com.phi.usbdeck

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.phi.usbdeck.dashboard.DashboardScreen
import com.phi.usbdeck.ui.theme.USBDeckTheme
import com.phi.usbdeck.ui.theme.DeckStyle

class MainActivity : ComponentActivity() {
    private lateinit var usbClient: UsbDeckClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbClient = UsbDeckClient()
        enableEdgeToEdge()
        setContent {
            USBDeckTheme {
                // Status bars may appear transiently after a system gesture; their old inset must
                // not reserve a band. Camera/cutout, navigation and floating-window insets stay safe.
                val safeInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                    .union(WindowInsets.waterfall).union(WindowInsets.captionBar).union(WindowInsets.ime)
                Scaffold(modifier = Modifier.fillMaxSize(), contentWindowInsets = safeInsets,
                    containerColor = DeckStyle.Background) { innerPadding ->
                    DashboardScreen(
                        state = usbClient.state,
                        onConnect = usbClient::connect,
                        onVolumeChange = usbClient::changeVolume,
                        onVolumeChangeFinished = usbClient::finishVolumeChange,
                        onToggleMute = usbClient::toggleMute,
                        onRunAction = usbClient::runAction,
                        onBrightnessChange = usbClient::changeBrightness,
                        onBrightnessChangeFinished = usbClient::finishBrightnessChange,
                        onMediaAction = usbClient::runMediaAction,
                        onWindowsShortcut = usbClient::runWindowsShortcut,
                        onDeviceAction = usbClient::runDeviceAction,
                        onOpenMusic = usbClient::openMusic,
                        spectrum = usbClient.spectrum,
                        onSpectrumVisibility = usbClient::setSpectrumVisible,
                        onPerformanceVisibility = usbClient::setPerformanceVisible,
                        modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                    )
                }
            }
        }
    }

    private fun hideStatusBar() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
            show(WindowInsetsCompat.Type.navigationBars())
        }
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideStatusBar()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) hideStatusBar()
    }

    override fun onPause() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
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
