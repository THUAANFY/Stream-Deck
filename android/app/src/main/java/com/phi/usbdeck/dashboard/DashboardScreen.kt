package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.controls.QuickControls
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    state: UsbUiState,
    onConnect: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    onRunAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val pager = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var sliderTouched by remember { mutableStateOf(false) }
    val sliderLocked = sliderTouched || state.draggingVolume
    BoxWithConstraints(modifier.fillMaxSize()) {
        val padding = if (maxHeight < 360.dp) 6.dp else 12.dp
        Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("deck-pager"),
                beyondViewportPageCount = 1,
                userScrollEnabled = !sliderLocked,
                key = { it }
            ) { page ->
                if (page == 0) OverviewPage(state, onConnect, onVolumeChange, onVolumeChangeFinished,
                    onToggleMute, { sliderTouched = it })
                else QuickControls(state, onRunAction, Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth().height(32.dp).testTag("page-indicators"),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(2) { page ->
                    Box(
                        Modifier.width(48.dp).fillMaxHeight()
                            .selectable(selected = pager.currentPage == page, enabled = !sliderLocked, role = Role.Tab,
                                onClick = { scope.launch { pager.animateScrollToPage(page) } })
                            .semantics { contentDescription = "Trang ${page + 1}" },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(if (pager.currentPage == page) 9.dp else 7.dp).background(
                            if (pager.currentPage == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewPage(state: UsbUiState, connect: () -> Unit, change: (Int) -> Unit,
    finish: () -> Unit, mute: () -> Unit, sliderTouch: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("overview-page")) {
        val compact = maxHeight < 320.dp
        val gap = if (compact) 6.dp else 10.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            ConnectionHeader(state, connect, Modifier.fillMaxWidth().height(if (compact) 34.dp else 40.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    val volumeHeight = (maxHeight * 0.48f).coerceIn(96.dp, 136.dp).coerceAtMost(maxHeight * 0.66f)
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        ClockBatteryWidget(Modifier.weight(1f).fillMaxWidth())
                        VolumeControls(state, change, finish, mute, sliderTouch, Modifier.fillMaxWidth().height(volumeHeight))
                    }
                }
                CalendarWidget(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun ConnectionHeader(state: UsbUiState, connect: () -> Unit, modifier: Modifier) {
    val connected = state.connection == UsbConnectionState.CONNECTED || state.connection == UsbConnectionState.CONNECTING
    val color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AdaptiveText("USB Deck", Modifier.weight(1f).fillMaxHeight(), maxFontSize = 22.sp, style = MaterialTheme.typography.titleLarge)
        Surface(Modifier.weight(1f).fillMaxHeight(), color = color.copy(alpha = 0.1f), shape = RoundedCornerShape(50)) {
            Row(Modifier.padding(horizontal = 10.dp).semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = listOfNotNull(state.connection.label, state.message).joinToString(". ")
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).background(color, CircleShape))
                AdaptiveText(state.connection.label, Modifier.weight(1f).fillMaxHeight(), 14.sp, color)
            }
        }
        if (state.canConnect) FilledTonalButton(onClick = connect, contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.width(128.dp).fillMaxHeight().testTag("connect-usb")) {
            AdaptiveText("Kết nối USB", Modifier.fillMaxSize(), 14.sp, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeControls(state: UsbUiState, change: (Int) -> Unit, finish: () -> Unit, mute: () -> Unit,
    onTouch: (Boolean) -> Unit, modifier: Modifier) {
    val currentTouch by rememberUpdatedState(onTouch)
    val interactions = remember { MutableInteractionSource() }
    DisposableEffect(Unit) { onDispose { currentTouch(false) } }
    BoxWithConstraints(modifier) {
        val compact = maxHeight < 116.dp
        DashboardCard(Modifier.fillMaxSize(), if (compact) 4.dp else 8.dp) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val panelWidth = maxWidth
                val headerHeight = minOf(32.dp, maxHeight * 0.36f)
                val messageHeight = minOf(16.dp, maxHeight * 0.18f)
                val gap = if (compact) 0.dp else 3.dp
                val sliderHeight = (maxHeight - headerHeight - messageHeight - gap * 2).coerceAtLeast(1.dp)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdaptiveText("Âm lượng Windows", Modifier.weight(1f).fillMaxHeight(), 15.sp)
                        AdaptiveText(state.displayedLevel?.let { "$it%" } ?: "—", Modifier.width(panelWidth * 0.16f).fillMaxHeight(),
                            22.sp, MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                        FilledTonalButton(onClick = mute, enabled = state.canControlVolume && !state.mutePending,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.width(panelWidth * 0.29f).fillMaxHeight().testTag("volume-mute")) {
                            AdaptiveText(if (state.volume?.muted == true) "Bật tiếng" else "Tắt tiếng",
                                Modifier.fillMaxSize(), 14.sp, textAlign = TextAlign.Center)
                        }
                    }
                    val gesture = if (state.canControlVolume) Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            currentTouch(true)
                            try {
                                do { val event = awaitPointerEvent(PointerEventPass.Final) }
                                while (event.changes.any { it.pressed })
                            } finally { currentTouch(false) }
                        }
                    } else Modifier
                    Slider(
                        value = (state.displayedLevel ?: 0).toFloat(), onValueChange = { change(it.roundToInt()) },
                        onValueChangeFinished = finish, valueRange = 0f..100f, enabled = state.canControlVolume,
                        interactionSource = interactions,
                        thumb = { Box(Modifier.width(4.dp).height(minOf(40.dp, sliderHeight)).background(
                            if (state.canControlVolume) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            RoundedCornerShape(3.dp))) },
                        modifier = Modifier.fillMaxWidth().height(sliderHeight).then(gesture).testTag("volume-slider")
                    )
                    val message = state.volumeError ?: state.volumeMessage ?: when {
                        state.settlingVolume -> "Đang đồng bộ…"
                        state.displayedLevel == null -> "Chưa đồng bộ"
                        else -> ""
                    }
                    AdaptiveText(message, Modifier.fillMaxWidth().height(messageHeight), 12.sp,
                        MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
            }
        }
    }
}
