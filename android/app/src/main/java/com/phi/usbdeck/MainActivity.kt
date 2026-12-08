package com.phi.usbdeck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.phi.usbdeck.ui.theme.USBDeckTheme

class MainActivity : ComponentActivity() {
    private lateinit var usbClient: UsbDeckClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbClient = UsbDeckClient()
        enableEdgeToEdge()
        setContent {
            USBDeckTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ReadyScreen(
                        state = usbClient.state,
                        onConnect = usbClient::connect,
                        onOpenNotepad = usbClient::openNotepad,
                        onVolumeChange = usbClient::changeVolume,
                        onVolumeChangeFinished = usbClient::finishVolumeChange,
                        onToggleMute = usbClient::toggleMute,
                        modifier = Modifier.padding(innerPadding)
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

@Composable
fun ReadyScreen(
    state: UsbUiState,
    onConnect: () -> Unit,
    onOpenNotepad: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        Text(
            stringResource(R.string.ready_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Text(state.connection.label, color = MaterialTheme.colorScheme.primary)
        Button(onClick = onConnect, enabled = state.canConnect) {
            Text("Kết nối USB")
        }
        Button(onClick = onOpenNotepad, enabled = state.canOpenNotepad) {
            Text("Mở Notepad")
        }
        HorizontalDivider()
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Âm lượng máy tính", style = MaterialTheme.typography.titleLarge)
            val level = state.displayedLevel
            if (level == null) {
                Text(if (state.connection == UsbConnectionState.CONNECTED) "Đang chờ đồng bộ…" else "Chưa đồng bộ")
            } else {
                Text("$level%", style = MaterialTheme.typography.headlineSmall)
                Slider(
                    value = level.toFloat(),
                    onValueChange = { onVolumeChange(kotlin.math.round(it).toInt()) },
                    onValueChangeFinished = onVolumeChangeFinished,
                    valueRange = 0f..100f,
                    enabled = state.canControlVolume,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Button(onClick = onToggleMute, enabled = state.canControlVolume && !state.mutePending) {
                Text(if (state.volume?.muted == true) "Bật tiếng" else "Tắt tiếng")
            }
            Text(
                state.volumeError ?: state.volumeMessage ?: if (state.settlingVolume) "Đang đồng bộ…" else "",
                modifier = Modifier.heightIn(min = 48.dp),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
        state.message?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReadyScreenPreview() {
    USBDeckTheme { ReadyScreen(UsbUiState(), {}, {}, {}, {}, {}) }
}
