package com.phi.usbdeck.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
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
    SystemControl("volume", Lucide.Volume2, "Âm lượng Windows", state.displayedLevel,
        state.canControlVolume, state.volumeError ?: state.volumeMessage ?:
            if (state.settlingVolume) "Đang đồng bộ…" else if (muted) "Đã tắt tiếng" else "Đầu ra mặc định",
        change, finish, onTouch, modifier) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(onClick = mute, enabled = state.canControlVolume && !state.mutePending,
                color = if (muted) DeckStyle.Accent.copy(alpha = 0.16f) else DeckStyle.Border.copy(alpha = 0.45f),
                contentColor = if (muted) DeckStyle.Accent else DeckStyle.Text, shape = RoundedCornerShape(7.dp),
                modifier = Modifier.fillMaxHeight().aspectRatio(1f).testTag("volume-mute").semantics {
                    contentDescription = if (muted) "Bật tiếng" else "Tắt tiếng"
                    stateDescription = if (muted) "Đã tắt tiếng" else "Đang bật tiếng"
                }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(if (muted) Lucide.VolumeX else Lucide.Volume2, null, Modifier.size(18.dp))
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
    SystemControl("brightness", Lucide.Sun, "Độ sáng Windows", state.displayedBrightness,
        state.canControlBrightness, detail, change, finish, onTouch, modifier)
}

@Composable
private fun SystemControl(tag: String, icon: ImageVector, label: String, level: Int?, enabled: Boolean,
    detail: String, change: (Int) -> Unit, finish: () -> Unit, onTouch: (Boolean) -> Unit,
    modifier: Modifier, trailing: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(modifier.testTag("$tag-panel")) {
        val headerHeight = minOf(36.dp, maxHeight * 0.34f)
        val detailHeight = minOf(28.dp, maxHeight * 0.28f)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, null, Modifier.size(18.dp), tint = DeckStyle.SecondaryText)
                AdaptiveText(label, Modifier.weight(1f).fillMaxHeight(), 14.sp,
                    style = MaterialTheme.typography.titleSmall)
                AdaptiveText(level?.let { "$it%" } ?: "—", Modifier.width(48.dp).fillMaxHeight().testTag("$tag-percent"),
                    18.sp, DeckStyle.Text, textAlign = TextAlign.End)
                trailing?.invoke()
            }
            ControlSlider(level ?: 0, enabled, change, finish, onTouch,
                Modifier.weight(1f).fillMaxWidth().testTag("$tag-slider"))
            AdaptiveText(detail, Modifier.fillMaxWidth().height(detailHeight).semantics {
                liveRegion = LiveRegionMode.Polite
            }, 11.sp, DeckStyle.SecondaryText, maxLines = 2)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlSlider(level: Int, enabled: Boolean, change: (Int) -> Unit, finish: () -> Unit,
    onTouch: (Boolean) -> Unit, modifier: Modifier) {
    val currentTouch by rememberUpdatedState(onTouch)
    val interactions = remember { MutableInteractionSource() }
    DisposableEffect(Unit) { onDispose { currentTouch(false) } }
    val gesture = if (enabled) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            currentTouch(true)
            try {
                do { val event = awaitPointerEvent(PointerEventPass.Final) }
                while (event.changes.any { it.pressed })
            } finally { currentTouch(false) }
        }
    } else Modifier
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Slider(value = level.toFloat(), onValueChange = { change(it.roundToInt()) },
            onValueChangeFinished = finish, valueRange = 0f..100f, enabled = enabled,
            interactionSource = interactions,
            thumb = { Box(Modifier.width(5.dp).height(22.dp).background(
                if (enabled) DeckStyle.Accent else DeckStyle.Border, RoundedCornerShape(3.dp))) },
            track = { slider ->
                Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                    val corner = CornerRadius(size.height / 2)
                    drawRoundRect(DeckStyle.Border, cornerRadius = corner)
                    clipRect(right = size.width * (slider.value / 100f).coerceIn(0f, 1f)) {
                        drawRoundRect(Brush.horizontalGradient(DeckStyle.MainGradient.map {
                            it.copy(alpha = if (enabled) 1f else 0.25f)
                        }), cornerRadius = corner)
                    }
                }
            }, modifier = modifier.then(gesture))
    }
}
