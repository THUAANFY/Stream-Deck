package com.phi.usbdeck.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.mediaControlKey
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle

@Composable
internal fun MediaWidget(state: UsbUiState, modifier: Modifier = Modifier,
    onAction: (sessionId: String, action: String) -> Unit = { _, _ -> }, contentPadding: Dp? = null,
    onShortcut: (String) -> Unit = {}) {
    val media = state.media
    val playing = media?.playback == "playing"
    val middleAction = if (playing) "pause" else "play"
    val title = when {
        state.connection != UsbConnectionState.CONNECTED -> "Chưa kết nối USB"
        media?.hasSession == true -> media.title.ifBlank {
            if (media.status == "loading") "Đang đồng bộ media" else "Không có thông tin tiêu đề"
        }
        state.mediaError != null -> "Lỗi đọc media"
        media == null || media.status == "loading" -> "Đang đồng bộ media"
        else -> "Chưa có nội dung đang phát"
    }
    val subtitle = if (media?.hasSession == true) listOf(media.artist, media.source)
        .filter { it.isNotBlank() }.distinct().joinToString(" · ") else ""
    val notice = when {
        state.connection != UsbConnectionState.CONNECTED -> null // Already shown in the title.
        state.mediaMessage != null -> state.mediaMessage
        state.mediaError != null -> state.mediaError
        else -> null
    }
    BoxWithConstraints(modifier.testTag("media-panel")) {
        val compact = maxHeight < 180.dp
        val pad = contentPadding ?: if (compact) 4.dp else 8.dp
        val topInset = minOf(6.dp, maxHeight * 0.025f)
        val availableHeight = (maxHeight - pad * 2 - topInset).coerceAtLeast(1.dp)
        val infoToControlsGap = minOf(if (compact) 12.dp else 16.dp, availableHeight * 0.08f)
        // Budget for a possible error without moving the controls when it appears.
        val noticeHeight = minOf(17.dp, availableHeight * 0.10f)
        val controlsHeight = minOf(66.dp, availableHeight * 0.34f)
        val middleSize = minOf(controlsHeight, maxWidth * 0.26f)
        val sideSize = minOf(50.dp, middleSize * 0.78f)
        val infoBudget = (availableHeight - noticeHeight - controlsHeight - infoToControlsGap - 4.dp).coerceAtLeast(1.dp)
        val subtitleHeight = minOf(18.dp, infoBudget * 0.25f)
        val textGap = minOf(5.dp, infoBudget * 0.07f)
        val titleHeight = (infoBudget - subtitleHeight - textGap).coerceAtLeast(1.dp)
        val buttonGap = minOf(12.dp, maxWidth * 0.03f)
        val density = LocalDensity.current
        val fontScale = density.fontScale
        var connectedInfoHeight by remember { mutableIntStateOf(0) }
        val heldInfoHeight = if (state.connection != UsbConnectionState.CONNECTED)
            with(density) { connectedInfoHeight.toDp() } else 0.dp
        val baseTitleSize = minOf(16f, titleHeight.value / (2f * 1.25f * fontScale)).coerceAtLeast(1f)
        val titleFont = minOf(baseTitleSize + 2.5f, titleHeight.value / (2f * fontScale))
            .coerceAtLeast(baseTitleSize).sp
        // Keep the existing line slots and compensate the top padding in the gap below.
        val titleLineHeight = (baseTitleSize * 1.25f).sp
        val titleInset = minOf(5.dp, infoToControlsGap * 0.4f)
        val subtitleFont = minOf(12f, subtitleHeight.value / (1.35f * fontScale)).coerceAtLeast(1f).sp
        Column(Modifier.fillMaxSize().padding(pad).padding(top = topInset)) {
            Box(Modifier.fillMaxWidth().heightIn(min = heldInfoHeight).onSizeChanged {
                if (state.connection == UsbConnectionState.CONNECTED) connectedInfoHeight = it.height
            }) {
                Column(Modifier.fillMaxWidth().padding(top = titleInset)) {
                    Text(title, Modifier.fillMaxWidth().testTag("media-title"), style = MaterialTheme.typography.bodyMedium,
                        fontSize = titleFont, lineHeight = titleLineHeight,
                        color = DeckStyle.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotEmpty()) {
                        Spacer(Modifier.height(textGap))
                        Text(subtitle, Modifier.fillMaxWidth().testTag("media-subtitle"),
                            style = MaterialTheme.typography.bodySmall, fontSize = subtitleFont,
                            lineHeight = (subtitleFont.value * 1.35f).sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = DeckStyle.SecondaryText)
                    }
                }
            }
            Spacer(Modifier.height(infoToControlsGap - titleInset))
            Row(Modifier.fillMaxWidth().height(controlsHeight).testTag("media-controls"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(buttonGap, Alignment.CenterHorizontally)) {
                MediaButton("previous", Lucide.SkipBack, "Bài trước", sideSize, state, false) {
                    media?.sessionId?.let { onAction(it, "previous") }
                }
                MediaButton(middleAction, if (playing) Lucide.Pause else Lucide.Play,
                    if (playing) "Tạm dừng" else "Phát", middleSize, state, true) {
                    media?.sessionId?.let { onAction(it, middleAction) }
                }
                MediaButton("next", Lucide.SkipForward, "Bài tiếp theo", sideSize, state, false) {
                    media?.sessionId?.let { onAction(it, "next") }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val shortcutGap = minOf(14.dp, maxHeight * 0.3f)
                val feedbackHeight = if (notice != null) minOf(noticeHeight, maxHeight * 0.2f) else 0.dp
                val shortcutHeight = (maxHeight - shortcutGap - feedbackHeight - if (notice != null) 4.dp else 0.dp).coerceAtLeast(0.dp)
                Column(Modifier.fillMaxSize().padding(top = shortcutGap)) {
                    WindowsShortcuts(state, onShortcut, Modifier.fillMaxWidth().height(minOf(52.dp, shortcutHeight)))
                    if (notice != null) {
                        Spacer(Modifier.height(4.dp))
                        AdaptiveText(notice, Modifier.fillMaxWidth().height(feedbackHeight).testTag("media-status")
                            .semantics { liveRegion = LiveRegionMode.Polite }, 11.sp, DeckStyle.SecondaryText)
                    }
                }
            }
        }
    }

}

@Composable
private fun MediaButton(action: String, icon: ImageVector, label: String, size: Dp,
    state: UsbUiState, primary: Boolean, click: () -> Unit) {
    val enabled = state.canControlMedia(action)
    val pending = mediaControlKey(action) in state.pendingMediaControls
    val key = if (primary) "play-pause" else action
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val active = enabled || pending
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(onClick = click, enabled = enabled, shape = CircleShape,
            interactionSource = interactions,
            color = Color.Transparent,
            shadowElevation = 0.dp,
            modifier = Modifier.size(size).neuMediaFace(pressed, active).testTag("media-$key").semantics {
                contentDescription = label
                if (pending) stateDescription = "Đang chờ Windows"
            }) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(minOf(if (primary) 27.dp else 21.dp, size * 0.55f)),
                    tint = if (primary) DeckStyle.Accent.copy(alpha = if (active) 1f else 0.48f)
                        else DeckStyle.Text.copy(alpha = if (enabled) 1f else 0.48f))
                if (pending) CircularProgressIndicator(Modifier.size(minOf(9.dp, size * 0.22f)).align(Alignment.TopEnd).padding(1.dp),
                    strokeWidth = 1.dp, color = DeckStyle.Accent)
            }
        }
    }
}
