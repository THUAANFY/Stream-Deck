package com.phi.usbdeck.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import kotlin.math.roundToInt

@Composable
internal fun VolumeControls(state: UsbUiState, change: (Int) -> Unit, finish: () -> Unit, mute: () -> Unit,
    onTouch: (Boolean) -> Unit, modifier: Modifier) {
    val muted = state.volume?.muted == true
    SystemControl("volume", Lucide.Volume2, "Âm lượng", "Âm lượng Windows", state.displayedLevel,
        state.canControlVolume, state.volumeError ?: state.volumeMessage ?:
            if (state.settlingVolume) "Đang đồng bộ…" else if (muted) "Đã tắt tiếng" else "Đầu ra mặc định",
        change, finish, onTouch, modifier) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(onClick = mute, enabled = state.canControlVolume && !state.mutePending,
                color = if (muted) DeckStyle.Accent.copy(alpha = 0.16f) else NeuStyle.Well,
                contentColor = if (muted) DeckStyle.Accent else DeckStyle.Text, shape = CircleShape,
                modifier = Modifier.size(30.dp).testTag("volume-mute").semantics {
                    contentDescription = if (muted) "Bật tiếng" else "Tắt tiếng"
                    stateDescription = if (muted) "Đã tắt tiếng" else "Đang bật tiếng"
                }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(if (muted) Lucide.VolumeX else Lucide.Volume2, null, Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
internal fun BrightnessControls(state: UsbUiState, change: (Int) -> Unit, finish: () -> Unit,
    onTouch: (Boolean) -> Unit, modifier: Modifier) {
    val detail = state.brightnessError ?: state.brightnessMessage ?: when {
        state.connection != UsbConnectionState.CONNECTED -> "Kết nối USB để chỉnh độ sáng"
        state.brightness == null -> "Đang đọc màn hình chính…"
        !state.brightness.supported -> state.brightness.reason ?: "Màn hình này không hỗ trợ chỉnh độ sáng"
        state.settlingBrightness -> "Đang đồng bộ…"
        else -> state.brightness.monitor.ifBlank { "Màn hình chính" }
    }
    SystemControl("brightness", Lucide.Sun, "Độ sáng", "Độ sáng Windows", if (state.brightnessError == null) state.displayedBrightness else null,
        state.canControlBrightness, detail, change, finish, onTouch, modifier)
}

@Composable
private fun SystemControl(tag: String, icon: ImageVector, label: String, accessibilityLabel: String,
    level: Int?, enabled: Boolean, detail: String, change: (Int) -> Unit, finish: () -> Unit,
    onTouch: (Boolean) -> Unit, modifier: Modifier, leading: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(modifier.testTag("$tag-panel")) {
        val percentHeight = minOf(28.dp, maxHeight * 0.13f)
        val labelHeight = minOf(34.dp, maxHeight * 0.17f)
        val detailHeight = minOf(34.dp, maxHeight * 0.17f)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            AdaptiveText(level?.let { "$it%" } ?: "—",
                Modifier.fillMaxWidth().height(percentHeight).testTag("$tag-percent"),
                18.sp, DeckStyle.Text, textAlign = TextAlign.Center)
            VerticalFader(level ?: 0, enabled, accessibilityLabel, change, finish, onTouch,
                Modifier.weight(1f).fillMaxWidth().testTag("$tag-slider"))
            Row(Modifier.fillMaxWidth().height(labelHeight), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally)) {
                if (leading != null) leading() else Icon(icon, null, Modifier.size(18.dp), tint = DeckStyle.SecondaryText)
                AdaptiveText(label, Modifier.weight(1f, fill = false).fillMaxHeight(), 13.sp,
                    style = MaterialTheme.typography.titleSmall)
            }
            AdaptiveText(detail, Modifier.fillMaxWidth().height(detailHeight).semantics {
                liveRegion = LiveRegionMode.Polite
            }, 11.sp, DeckStyle.SecondaryText, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

/** A broad vertical gesture field around a narrow recessed mixer groove. */
@Composable
private fun VerticalFader(level: Int, enabled: Boolean, label: String, change: (Int) -> Unit,
    finish: () -> Unit, onTouch: (Boolean) -> Unit, modifier: Modifier) {
    val currentTouch by rememberUpdatedState(onTouch)
    val currentChange by rememberUpdatedState(change)
    val currentFinish by rememberUpdatedState(finish)
    DisposableEffect(Unit) { onDispose { currentTouch(false) } }
    val gesture = if (enabled) Modifier.pointerInput(enabled) {
        fun update(y: Float) {
            val inset = minOf(14.dp.toPx(), size.height * 0.12f)
            val span = (size.height - inset * 2).coerceAtLeast(1f)
            currentChange(((1f - (y - inset) / span) * 100).roundToInt().coerceIn(0, 100))
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Consume at Initial before the pager's horizontal detector can claim this gesture.
            currentTouch(true)
            down.consume()
            try {
                update(down.position.y)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    pointer.consume()
                    if (!pointer.pressed) break
                    update(pointer.position.y)
                }
            } finally {
                currentFinish()
                currentTouch(false)
            }
        }
    } else Modifier
    Canvas(modifier.then(gesture).semantics {
        contentDescription = label
        stateDescription = if (enabled) "$level%" else "Không khả dụng"
        progressBarRangeInfo = ProgressBarRangeInfo(level.toFloat(), 0f..100f, 99)
        if (!enabled) disabled()
        setProgress { value ->
            if (!enabled || !value.isFinite()) false else {
                currentChange(value.roundToInt().coerceIn(0, 100))
                currentFinish()
                true
            }
        }
    }.focusable(enabled)) {
        val inset = minOf(14.dp.toPx(), size.height * 0.12f)
        val span = (size.height - inset * 2).coerceAtLeast(1f)
        val grooveWidth = minOf(26.dp.toPx(), size.width * 0.34f)
        val left = (size.width - grooveWidth) / 2
        val groove = Rect(left, inset, left + grooveWidth, size.height - inset)
        val grooveCorner = 3.dp.toPx().coerceAtMost(grooveWidth / 2)
        drawNeuWell(groove, grooveCorner, 5.dp.toPx())
        val y = inset + (1f - level.coerceIn(0, 100) / 100f) * span
        val innerWidth = (grooveWidth - 6.dp.toPx()).coerceAtLeast(1f)
        val fillTop = Offset(left + 3.dp.toPx(), inset + 3.dp.toPx())
        val fillHeight = (span - 6.dp.toPx()).coerceAtLeast(1f)
        clipRect(top = y, bottom = size.height) {
            drawRoundRect(Brush.verticalGradient(DeckStyle.MainGradient.reversed().map {
                it.copy(alpha = if (enabled) 0.92f else 0.14f)
            }, inset, size.height - inset), fillTop, Size(innerWidth, fillHeight), CornerRadius(grooveCorner))
        }
        val thumbWidth = minOf(36.dp.toPx(), size.width * 0.72f)
        val thumbHeight = minOf(12.dp.toPx(), size.height * 0.15f)
        val thumb = Offset((size.width - thumbWidth) / 2, y - thumbHeight / 2)
        val thumbSize = Size(thumbWidth, thumbHeight)
        val corner = CornerRadius(4.dp.toPx())
        drawRoundRect(NeuStyle.Dark.copy(alpha = 0.6f), thumb + Offset(2.dp.toPx(), 3.dp.toPx()), thumbSize, corner)
        drawRoundRect(Brush.linearGradient(if (enabled) NeuStyle.Raised else listOf(NeuStyle.Face, NeuStyle.Well),
            thumb, thumb + Offset(thumbWidth, thumbHeight)), thumb, thumbSize, corner)
        drawRoundRect(Brush.linearGradient(NeuStyle.Edge, thumb, thumb + Offset(thumbWidth, thumbHeight)),
            thumb, thumbSize, corner, style = Stroke(1.dp.toPx()))
        drawLine(NeuStyle.Light.copy(alpha = if (enabled) 0.85f else 0.35f),
            thumb + Offset(4.dp.toPx(), 1.dp.toPx()), thumb + Offset(thumbWidth - 4.dp.toPx(), 1.dp.toPx()), 1.dp.toPx())
        drawLine(if (enabled) DeckStyle.Accent else DeckStyle.Border,
            Offset(size.width / 2 - 6.dp.toPx(), y), Offset(size.width / 2 + 6.dp.toPx(), y), 1.dp.toPx())
    }
}
