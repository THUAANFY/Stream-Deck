package com.phi.usbdeck.dashboard

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle

/** Keep the footer height so metadata and media transport buttons stay in place. */
@Composable
internal fun DeviceControls(state: UsbUiState, run: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(state.deviceMessage) {
        state.deviceMessage?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
    }
    BoxWithConstraints(modifier.testTag("device-controls"), contentAlignment = Alignment.Center) {
        val width = minOf(130.dp, maxWidth)
        val iconSize = minOf(23.dp, maxHeight * 0.5f)
        val connected = state.connection == UsbConnectionState.CONNECTED
        val action = "toggle_microphone"
        val enabled = state.canControlDevice(action)
        val pending = action in state.pendingDeviceActions
        val interactions = remember { MutableInteractionSource() }
        val pressed by interactions.collectIsPressedAsState()
        val known = connected && state.microphone?.available == true && state.microphone.muted != null
        val active = known && state.microphone?.muted == false
        val icon = if (known && state.microphone?.muted == true) Lucide.MicOff else Lucide.Mic
        val status = when {
            !connected -> "Chưa kết nối USB"
            pending -> "Đang chờ Windows"
            known -> if (state.microphone?.muted == true) "Đã tắt mic" else "Mic đang bật"
            else -> state.microphone?.reason ?: "Chưa xác nhận"
        }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(onClick = { run(action) }, enabled = enabled, interactionSource = interactions,
                color = Color.Transparent, shape = RoundedCornerShape(7.dp),
                modifier = Modifier.width(width).fillMaxHeight().neuShortcutFace(pressed, enabled || pending)
                    .testTag("device:$action").semantics {
                        contentDescription = "Bật hoặc tắt tất cả mic Windows"
                        stateDescription = status
                    }) {
                Row(Modifier.fillMaxSize().padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    Icon(icon, null, Modifier.size(iconSize),
                        tint = if (active || pressed) DeckStyle.Accent else DeckStyle.Text.copy(alpha = if (enabled) 0.9f else 0.5f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text("Mic", style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp, lineHeight = 13.sp, color = DeckStyle.Text, maxLines = 1)
                        Text(status, style = MaterialTheme.typography.bodySmall, fontSize = 9.sp,
                            lineHeight = 10.sp, color = DeckStyle.SecondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
