package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.ui.theme.USBDeckTheme
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    state: UsbUiState,
    onConnect: () -> Unit,
    onOpenNotepad: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 840.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DashboardHeader(state)
            PhoneWidgets()
            ConnectionControls(state, onConnect, onOpenNotepad)
            VolumeControls(state, onVolumeChange, onVolumeChangeFinished, onToggleMute)
            CalendarWidget()
        }
    }
}

@Composable
private fun DashboardHeader(state: UsbUiState) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth.value / fontScale < 320f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("USB Deck", style = MaterialTheme.typography.headlineSmall)
                ConnectionBadge(state)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("USB Deck", style = MaterialTheme.typography.headlineSmall)
                ConnectionBadge(state)
            }
        }
    }
}

@Composable
private fun ConnectionBadge(state: UsbUiState) {
    val color = if (state.connection == UsbConnectionState.CONNECTED || state.connection == UsbConnectionState.CONNECTING) {
        MaterialTheme.colorScheme.primary
    } else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = color.copy(alpha = 0.1f), shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(color, CircleShape))
            Text(state.connection.label, style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun ConnectionControls(state: UsbUiState, connect: () -> Unit, openNotepad: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth.value / fontScale >= 320f) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = connect, enabled = state.canConnect, modifier = Modifier.weight(1f)) { Text("Kết nối USB", textAlign = TextAlign.Center) }
                    OutlinedButton(onClick = openNotepad, enabled = state.canOpenNotepad, modifier = Modifier.weight(1f)) { Text("Mở Notepad", textAlign = TextAlign.Center) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = connect, enabled = state.canConnect, modifier = Modifier.fillMaxWidth()) { Text("Kết nối USB", textAlign = TextAlign.Center) }
                    OutlinedButton(onClick = openNotepad, enabled = state.canOpenNotepad, modifier = Modifier.fillMaxWidth()) { Text("Mở Notepad", textAlign = TextAlign.Center) }
                }
            }
        }
        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun VolumeControls(state: UsbUiState, change: (Int) -> Unit, finish: () -> Unit, mute: () -> Unit) {
    DashboardCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Âm lượng máy tính", style = MaterialTheme.typography.titleMedium)
            val level = state.displayedLevel
            if (level == null) {
                Text(if (state.connection == UsbConnectionState.CONNECTED) "Đang chờ đồng bộ…" else "Chưa đồng bộ",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("$level%", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Slider(
                    value = level.toFloat(),
                    onValueChange = { change(it.roundToInt()) },
                    onValueChangeFinished = finish,
                    valueRange = 0f..100f,
                    enabled = state.canControlVolume,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            FilledTonalButton(onClick = mute, enabled = state.canControlVolume && !state.mutePending, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.volume?.muted == true) "Bật tiếng" else "Tắt tiếng")
            }
            val message = state.volumeError ?: state.volumeMessage ?: if (state.settlingVolume) "Đang đồng bộ…" else null
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun DashboardPreview() {
    USBDeckTheme { DashboardScreen(UsbUiState(), {}, {}, {}, {}, {}) }
}
