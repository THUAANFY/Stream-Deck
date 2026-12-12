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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.WindowsShortcut
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle

@Composable
internal fun WindowsShortcuts(state: UsbUiState, run: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(state.shortcutMessage) {
        state.shortcutMessage?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
    }
    BoxWithConstraints(modifier.testTag("windows-shortcuts")) {
        val gap = minOf(6.dp, maxWidth * 0.015f)
        val side = minOf(52.dp, (maxWidth - gap * 4) / 5, maxHeight).coerceAtLeast(0.dp)
        val labels = side >= 50.dp && LocalDensity.current.fontScale <= 1.2f
        Row(Modifier.fillMaxWidth().height(side), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
            WindowsShortcut.entries.forEach { shortcut ->
                val interactions = remember { MutableInteractionSource() }
                val pressed by interactions.collectIsPressedAsState()
                val pending = shortcut.actionId in state.pendingShortcutIds
                val connected = state.connection == UsbConnectionState.CONNECTED
                val icon = when (shortcut) {
                    WindowsShortcut.TAB_PREVIOUS -> Lucide.ChevronLeft
                    WindowsShortcut.TAB_NEXT -> Lucide.ChevronRight
                    WindowsShortcut.SWITCH_WINDOW -> Lucide.AppWindow
                    WindowsShortcut.TASK_VIEW -> Lucide.LayoutGrid
                    WindowsShortcut.SHOW_DESKTOP -> Lucide.Monitor
                }
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    Surface(onClick = { run(shortcut.actionId) }, enabled = connected && !pending,
                        interactionSource = interactions, shape = RoundedCornerShape(7.dp), color = Color.Transparent,
                        modifier = Modifier.size(side).neuShortcutFace(pressed, connected).testTag("shortcut:${shortcut.actionId}")
                            .semantics {
                                contentDescription = "${shortcut.label}, ${shortcut.keys}"
                                if (pending) stateDescription = "Đang chờ Windows"
                            }) {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(icon, null, Modifier.size(minOf(22.dp, side * 0.48f)),
                                    tint = if (pressed || pending) DeckStyle.Accent else DeckStyle.Text.copy(alpha = if (connected) 0.9f else 0.4f))
                                if (pending) CircularProgressIndicator(Modifier.size(minOf(11.dp, side * 0.25f)),
                                    strokeWidth = 1.dp, color = DeckStyle.Accent)
                            }
                            if (labels) {
                                Spacer(Modifier.height(3.dp))
                                Text(if (shortcut == WindowsShortcut.SHOW_DESKTOP) "Desktop" else shortcut.label,
                                    style = MaterialTheme.typography.bodySmall, fontSize = 9.sp, lineHeight = 11.sp,
                                    color = DeckStyle.SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
