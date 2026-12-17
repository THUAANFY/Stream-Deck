package com.phi.usbdeck.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.mediaControlKey
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaWidget(state: UsbUiState, modifier: Modifier = Modifier,
    onAction: (sessionId: String, action: String) -> Unit = { _, _ -> }, contentPadding: Dp? = null,
    onShortcut: (String) -> Unit = {}, onDeviceAction: (String) -> Unit = {}) {
    val media = state.media
    // Existing bounded artwork cache decodes off the main thread and drops cancelled loads.
    val thumbnail = rememberMediaArtwork(if (state.connection == UsbConnectionState.CONNECTED && media?.hasSession == true)
        media.thumbnail else null)
    val playing = state.displayedMediaPlayback == "playing"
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
        val preferredControlsHeight = minOf(66.dp, availableHeight * 0.34f)
        val infoBudget = (availableHeight - noticeHeight - preferredControlsHeight - infoToControlsGap - 4.dp).coerceAtLeast(1.dp)
        val subtitleHeight = minOf(18.dp, infoBudget * 0.25f)
        val textGap = minOf(5.dp, infoBudget * 0.07f)
        val titleHeight = (infoBudget - subtitleHeight - textGap).coerceAtLeast(1.dp)
        val buttonGap = minOf(12.dp, maxWidth * 0.03f)
        val density = LocalDensity.current
        val fontScale = density.fontScale
        val baseTitleSize = minOf(16f, titleHeight.value / (2f * 1.25f * fontScale)).coerceAtLeast(1f)
        val titleFont = minOf(baseTitleSize + 2.5f, titleHeight.value / (2f * fontScale))
            .coerceAtLeast(baseTitleSize).sp
        // Keep the existing line slots and compensate the top padding in the gap below.
        val titleLineHeight = (baseTitleSize * 1.25f).sp
        val titleInset = minOf(5.dp, infoToControlsGap * 0.4f)
        val subtitleFont = minOf(12f, subtitleHeight.value / (1.35f * fontScale)).coerceAtLeast(1f).sp
        val bottomPadding = maxOf(10.dp, pad)
        val contentHeight = (maxHeight - pad - topInset - bottomPadding).coerceAtLeast(1.dp)
        val contentWidth = (maxWidth - pad * 2).coerceAtLeast(1.dp)
        val shortcutGap = minOf(6.dp, contentWidth * 0.015f)
        val shortcutHeight = minOf(52.dp, (contentWidth - shortcutGap * 4) / 5, contentHeight * 0.28f).coerceAtLeast(0.dp)
        val minimumControlsHeight = minOf(44.dp, contentHeight * 0.28f)
        val minimumSeparation = minOf(8.dp, contentHeight * 0.025f)
        val controlsGap = (infoToControlsGap - titleInset + minOf(8.dp, contentHeight * 0.04f)).coerceAtLeast(0.dp)
        val infoLimit = (contentHeight - shortcutHeight - minimumControlsHeight - minimumSeparation - controlsGap).coerceAtLeast(1.dp)
        val titleStyle = MaterialTheme.typography.bodyMedium
        val subtitleStyle = MaterialTheme.typography.bodySmall
        val measurer = rememberTextMeasurer()
        // Retain the heading's height budget so thumbnail and title changes never move the controls.
        val (textScale, infoHeight) = remember(infoLimit, contentWidth, density, titleStyle, subtitleStyle,
            titleFont, titleLineHeight, subtitleFont, titleInset, textGap) {
            val width = with(density) { contentWidth.roundToPx() }
            fun heightAt(scale: Float): Dp {
                val heading = measurer.measure(AnnotatedString("A\nA"), titleStyle.copy(
                    fontSize = (titleFont.value * scale).sp, lineHeight = (titleLineHeight.value * scale).sp),
                    maxLines = 2, constraints = Constraints(maxWidth = width)).size.height
                val source = measurer.measure(AnnotatedString("A"), subtitleStyle.copy(
                    fontSize = (subtitleFont.value * scale).sp, lineHeight = (subtitleFont.value * 1.35f * scale).sp),
                    maxLines = 1, constraints = Constraints(maxWidth = width)).size.height
                return titleInset + textGap + with(density) { (heading + source).toDp() }
            }
            var low = 0.01f
            var high = 1f
            if (heightAt(high) <= infoLimit) low = 1f
            else repeat(12) {
                val candidate = (low + high) / 2f
                if (heightAt(candidate) > infoLimit) high = candidate else low = candidate
            }
            low to minOf(heightAt(low), infoLimit)
        }
        val controlsHeight = minOf(preferredControlsHeight,
            (contentHeight - infoHeight - controlsGap - shortcutHeight - minimumSeparation).coerceAtLeast(0.dp))
        val middleSize = minOf(controlsHeight, maxWidth * 0.26f)
        val sideSize = minOf(50.dp, middleSize * 0.78f)
        Column(Modifier.fillMaxSize().padding(start = pad, end = pad, top = pad + topInset, bottom = bottomPadding)) {
            Box(Modifier.fillMaxWidth().height(infoHeight).testTag("media-info")) {
                Row(Modifier.fillMaxWidth().padding(top = titleInset), verticalAlignment = Alignment.CenterVertically) {
                    if (thumbnail != null) {
                        val aspectRatio = thumbnail.width.toFloat() / thumbnail.height
                        val imageHeightLimit = minOf(64.dp, (infoHeight - titleInset).coerceAtLeast(1.dp))
                        val imageWidth = minOf(104.dp, contentWidth * 0.40f, imageHeightLimit * aspectRatio)
                        Image(thumbnail, null,
                            Modifier.size(imageWidth, imageWidth / aspectRatio)
                                .clip(RoundedCornerShape(5.dp)).testTag("media-thumbnail"),
                            contentScale = ContentScale.Fit)
                        Spacer(Modifier.width(9.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        key(media?.sessionId, title) {
                            Text(title.replace('\n', ' ').replace('\r', ' '),
                                Modifier.fillMaxWidth().testTag("media-title").clipToBounds().basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = 900,
                                    repeatDelayMillis = 900,
                                    spacing = MarqueeSpacing(28.dp),
                                    velocity = 28.dp
                                ), style = titleStyle, fontSize = (titleFont.value * textScale).sp,
                                lineHeight = (titleLineHeight.value * textScale).sp,
                                color = DeckStyle.Text, softWrap = false, maxLines = 1, overflow = TextOverflow.Clip)
                        }
                        if (subtitle.isNotEmpty()) {
                            Spacer(Modifier.height(textGap))
                            Text(subtitle, Modifier.fillMaxWidth().testTag("media-subtitle"),
                                style = MaterialTheme.typography.bodySmall, fontSize = (subtitleFont.value * textScale).sp,
                                lineHeight = (subtitleFont.value * 1.35f * textScale).sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = DeckStyle.SecondaryText)
                        }
                    }
                }
            }
            Spacer(Modifier.height(controlsGap))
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
                val feedbackHeight = minOf(noticeHeight, maxHeight)
                if (notice != null) {
                        AdaptiveText(notice, Modifier.align(Alignment.Center).fillMaxWidth().height(feedbackHeight).testTag("media-status")
                            .semantics { liveRegion = LiveRegionMode.Polite }, 11.sp, DeckStyle.SecondaryText)
                } else if (maxHeight >= 18.dp) {
                    Canvas(Modifier.align(Alignment.Center).fillMaxWidth(0.6f).height(3.dp).testTag("media-divider")) {
                        val centerY = size.height / 2f
                        drawLine(Brush.horizontalGradient(listOf(Color.Transparent,
                            DeckStyle.AccentDeep.copy(alpha = 0.4f), Color.Transparent)),
                            Offset(0f, centerY), Offset(size.width, centerY), strokeWidth = 1.dp.toPx())
                        drawCircle(DeckStyle.AccentDeep.copy(alpha = 0.5f), radius = 1.5.dp.toPx(), center = Offset(size.width / 2f, centerY))
                    }
                }
            }
            DeviceControls(state, onDeviceAction, Modifier.fillMaxWidth().height(shortcutHeight))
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
