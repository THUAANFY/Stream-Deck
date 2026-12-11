package com.phi.usbdeck.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.controls.QuickControls
import com.phi.usbdeck.controls.MAX_VISIBLE_BUTTONS
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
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
    BoxWithConstraints(modifier.fillMaxSize().background(DeckStyle.Background).drawWithCache {
        val edgeLight = Brush.radialGradient(
            listOf(DeckStyle.Blue.copy(alpha = 0.18f), Color.Transparent),
            center = Offset(size.width * 1.08f, size.height * 0.30f), radius = size.width * 0.75f)
        onDrawBehind { drawRect(edgeLight) }
    }) {
        val compact = maxHeight < 320.dp
        val padding = if (compact) 6.dp else 12.dp
        val gap = if (compact) 4.dp else 8.dp
        Column(Modifier.fillMaxSize().padding(padding).testTag("deck-content"),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            val title = if (pager.currentPage == 0) "USB Deck" else
                if (state.buttons.size > MAX_VISIBLE_BUTTONS) "Điều khiển nhanh · $MAX_VISIBLE_BUTTONS/${state.buttons.size}" else "Điều khiển nhanh"
            ConnectionHeader(title, state, onConnect, Modifier.fillMaxWidth().height(if (compact) 32.dp else 40.dp))
            HorizontalPager(state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("deck-pager"),
                beyondViewportPageCount = 1, userScrollEnabled = !sliderLocked, key = { it }) { page ->
                if (page == 0) OverviewPage(state, onVolumeChange, onVolumeChangeFinished, onToggleMute, { sliderTouched = it })
                else QuickControls(state, onRunAction, Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth().height(if (compact) 28.dp else 32.dp).testTag("page-indicators"),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(2) { page ->
                    Box(Modifier.width(48.dp).fillMaxHeight()
                        .selectable(selected = pager.currentPage == page, enabled = !sliderLocked, role = Role.Tab,
                            onClick = { scope.launch { pager.animateScrollToPage(page) } })
                        .semantics { contentDescription = "Trang ${page + 1}" }, contentAlignment = Alignment.Center) {
                        val selected = pager.currentPage == page
                        Box(Modifier.width(if (selected) 26.dp else 7.dp).height(6.dp)
                            .background(if (selected) Brush.horizontalGradient(DeckStyle.MainGradient)
                                else Brush.horizontalGradient(listOf(DeckStyle.Border, DeckStyle.Border)), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewPage(state: UsbUiState, change: (Int) -> Unit,
    finish: () -> Unit, mute: () -> Unit, sliderTouch: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("overview-page")) {
        val compact = maxHeight < 270.dp
        val gap = if (compact) DeckStyle.CompactGap else DeckStyle.Gap
        val narrow = maxWidth < 720.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ClockWidget(Modifier.weight(if (narrow) 2.8f else 3f).fillMaxHeight())
            CalendarWidget(Modifier.weight(if (narrow) 5.2f else 5f).fillMaxHeight())
            DashboardCard(Modifier.weight(4f).fillMaxHeight().testTag("system-panel"), if (compact) 6.dp else 12.dp) {
                PhoneBatteryWidget(Modifier.weight(0.40f).fillMaxWidth())
                Spacer(Modifier.height(gap))
                HorizontalDivider(color = DeckStyle.Border.copy(alpha = 0.7f))
                Spacer(Modifier.height(gap))
                VolumeControls(state, change, finish, mute, sliderTouch, Modifier.weight(0.60f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ConnectionHeader(title: String, state: UsbUiState, connect: () -> Unit, modifier: Modifier) {
    val color = when (state.connection) {
        UsbConnectionState.CONNECTED -> DeckStyle.Accent
        UsbConnectionState.CONNECTING -> DeckStyle.Charging
        UsbConnectionState.LOST -> DeckStyle.Error
        else -> DeckStyle.SecondaryText
    }
    BoxWithConstraints(modifier.testTag("deck-header")) {
        val statusWidth = minOf(124.dp, maxWidth * 0.20f)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AdaptiveText(title, Modifier.weight(1f).fillMaxHeight(), 20.sp,
                style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxHeight().semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = listOfNotNull(state.connection.label, state.message).joinToString(". ")
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Lucide.Usb, null, Modifier.size(18.dp), tint = color)
                AdaptiveText(state.connection.label, Modifier.width(statusWidth).fillMaxHeight(), 13.sp, color)
            }
            if (state.canConnect) Surface(onClick = connect, shape = RoundedCornerShape(8.dp),
                color = DeckStyle.Blue.copy(alpha = 0.18f),
                modifier = Modifier.width(104.dp).fillMaxHeight().testTag("connect-usb")) {
                AdaptiveText("Kết nối USB", Modifier.fillMaxSize().padding(horizontal = 6.dp), 13.sp,
                    DeckStyle.Accent, textAlign = TextAlign.Center)
            }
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
    BoxWithConstraints(modifier.testTag("volume-panel")) {
        val labelHeight = minOf(20.dp, maxHeight * 0.17f)
        val headerHeight = minOf(40.dp, maxHeight * 0.34f)
        val messageHeight = minOf(18.dp, maxHeight * 0.16f)
        val sliderHeight = (maxHeight - labelHeight - headerHeight - messageHeight).coerceAtLeast(1.dp)
        Column(Modifier.fillMaxSize()) {
            AdaptiveText("Âm lượng Windows", Modifier.fillMaxWidth().height(labelHeight), 12.sp, DeckStyle.SecondaryText)
            Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Lucide.Volume2, null, Modifier.size(minOf(20.dp, headerHeight)), tint = DeckStyle.Accent)
                AdaptiveText(state.displayedLevel?.let { "$it%" } ?: "—", Modifier.weight(1f).fillMaxHeight(), 30.sp,
                    style = MaterialTheme.typography.headlineLarge)
                val muted = state.volume?.muted == true
                Surface(onClick = mute, enabled = state.canControlVolume && !state.mutePending,
                    color = if (muted) DeckStyle.Error.copy(alpha = 0.20f) else DeckStyle.Blue.copy(alpha = 0.16f),
                    contentColor = if (muted) DeckStyle.Error else DeckStyle.Accent,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.width(44.dp).fillMaxHeight().testTag("volume-mute").semantics {
                        contentDescription = if (muted) "Bật tiếng" else "Tắt tiếng"
                        stateDescription = if (muted) "Đã tắt tiếng" else "Đang bật tiếng"
                    }) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(if (muted) Lucide.VolumeX else Lucide.Volume2, null,
                            Modifier.size(minOf(22.dp, headerHeight)))
                    }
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
            Slider(value = (state.displayedLevel ?: 0).toFloat(), onValueChange = { change(it.roundToInt()) },
                onValueChangeFinished = finish, valueRange = 0f..100f, enabled = state.canControlVolume,
                interactionSource = interactions,
                thumb = { Box(Modifier.width(5.dp).height(minOf(26.dp, sliderHeight)).background(
                    if (state.canControlVolume) DeckStyle.Accent else DeckStyle.Border, RoundedCornerShape(3.dp))) },
                track = { slider ->
                    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                        val corner = CornerRadius(size.height / 2)
                        drawRoundRect(DeckStyle.Border, cornerRadius = corner)
                        clipRect(right = size.width * (slider.value / 100f).coerceIn(0f, 1f)) {
                            drawRoundRect(Brush.horizontalGradient(DeckStyle.MainGradient.map {
                                it.copy(alpha = if (state.canControlVolume) 1f else 0.25f)
                            }), cornerRadius = corner)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(sliderHeight).then(gesture).testTag("volume-slider"))
            val message = state.volumeError ?: state.volumeMessage ?: when {
                state.settlingVolume -> "Đang đồng bộ…"
                state.displayedLevel == null -> "Kết nối USB để điều khiển"
                else -> ""
            }
            AdaptiveText(message, Modifier.fillMaxWidth().height(messageHeight), 11.sp,
                if (state.volumeError != null) DeckStyle.Error else DeckStyle.SecondaryText, maxLines = 2)
        }
    }
}
