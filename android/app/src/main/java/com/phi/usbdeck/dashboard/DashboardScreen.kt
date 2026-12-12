package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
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

@Composable
fun DashboardScreen(
    state: UsbUiState,
    onConnect: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    onRunAction: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBrightnessChange: (Int) -> Unit = {},
    onBrightnessChangeFinished: () -> Unit = {},
    onMediaAction: (String, String) -> Unit = { _, _ -> },
    onWindowsShortcut: (String) -> Unit = {}
) {
    val pager = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var sliderTouched by remember { mutableStateOf(false) }
    val sliderLocked = sliderTouched || state.draggingVolume || state.draggingBrightness
    BoxWithConstraints(modifier.fillMaxSize().background(DeckStyle.Background)) {
        val compact = maxHeight < 320.dp
        val padding = if (compact) 6.dp else 12.dp
        val gap = if (compact) 4.dp else 8.dp
        Column(Modifier.fillMaxSize().padding(padding).testTag("deck-content"),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            HorizontalPager(state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("deck-pager"),
                beyondViewportPageCount = 1, userScrollEnabled = !sliderLocked, key = { it }) { page ->
                if (page == 0) OverviewPage(state, onConnect, onVolumeChange, onVolumeChangeFinished,
                    onToggleMute, onBrightnessChange, onBrightnessChangeFinished, onMediaAction, onWindowsShortcut, { sliderTouched = it })
                else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    val title = if (state.buttons.size > MAX_VISIBLE_BUTTONS) "Điều khiển nhanh · $MAX_VISIBLE_BUTTONS/${state.buttons.size}" else "Điều khiển nhanh"
                    ConnectionHeader(title, state, onConnect, Modifier.fillMaxWidth().height(if (compact) 32.dp else 40.dp))
                    QuickControls(state, onRunAction, Modifier.weight(1f).fillMaxWidth())
                }
            }
            Row(Modifier.fillMaxWidth().height(if (compact) 28.dp else 32.dp).testTag("page-indicators"),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(2) { page ->
                    Box(Modifier.width(48.dp).fillMaxHeight()
                        .selectable(selected = pager.currentPage == page, enabled = !sliderLocked, role = Role.Tab,
                            onClick = { scope.launch { pager.animateScrollToPage(page) } })
                        .semantics { contentDescription = "Trang ${page + 1}" }, contentAlignment = Alignment.Center) {
                        val selected = pager.currentPage == page
                        val indicatorColors = DeckStyle.MainGradient
                        val inactive = DeckStyle.Border
                        Box(Modifier.width(if (selected) 26.dp else 7.dp).height(6.dp)
                            .background(if (selected) Brush.horizontalGradient(indicatorColors)
                                else Brush.horizontalGradient(listOf(inactive, inactive)), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewPage(state: UsbUiState, connect: () -> Unit, change: (Int) -> Unit,
    finish: () -> Unit, mute: () -> Unit, brightnessChange: (Int) -> Unit,
    brightnessFinish: () -> Unit, mediaAction: (String, String) -> Unit, shortcut: (String) -> Unit, sliderTouch: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("overview-page")) {
        val compact = maxHeight < 240.dp
        val gap = if (compact) 6.dp else 14.dp
        val pad = if (compact) 4.dp else 12.dp
        NeuBoard(Modifier.fillMaxSize().testTag("overview-board"), compact) {
            Row(Modifier.fillMaxSize().padding(pad), horizontalArrangement = Arrangement.spacedBy(gap)) {
                BoxWithConstraints(Modifier.weight(0.28f).fillMaxHeight().testTag("device-zone")) {
                    val topPadding = minOf(if (compact) 10.dp else 14.dp, maxHeight * 0.06f)
                    val bodyHeight = (maxHeight - topPadding).coerceAtLeast(1.dp)
                    val batteryHeight = minOf(28.dp, bodyHeight * 0.16f)
                    val usbHeight = minOf(30.dp, bodyHeight * 0.17f)
                    val clockGap = minOf(14.dp, bodyHeight * 0.09f)
                    val statusGap = minOf(7.dp, bodyHeight * 0.045f)
                    val trailingSpace = minOf(12.dp, bodyHeight * 0.08f)
                    val clockBudget = (bodyHeight - batteryHeight - usbHeight - clockGap - statusGap - trailingSpace).coerceAtLeast(1.dp)
                    Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 6.dp else 12.dp)
                        .padding(top = topPadding)) {
                        Box(Modifier.fillMaxWidth().heightIn(max = clockBudget).testTag("clock-card")) {
                            ClockWidget(Modifier.fillMaxWidth())
                        }
                        Spacer(Modifier.height(clockGap))
                        PhoneBatteryWidget(Modifier.padding(start = ClockTextInset).fillMaxWidth().height(batteryHeight))
                        Spacer(Modifier.height(statusGap))
                        UsbStatus(state, connect, Modifier.padding(start = ClockTextInset).fillMaxWidth().height(usbHeight))
                    }
                }
                MediaWidget(state, Modifier.weight(0.40f).fillMaxHeight(), mediaAction, contentPadding = if (compact) 2.dp else 6.dp,
                    onShortcut = shortcut)
                Row(Modifier.weight(0.32f).fillMaxHeight().testTag("mixer-zone"),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp)) {
                    VolumeControls(state, change, finish, mute, sliderTouch, Modifier.weight(1f).fillMaxHeight())
                    BrightnessControls(state, brightnessChange, brightnessFinish, sliderTouch, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun ConnectionHeader(title: String, state: UsbUiState, connect: () -> Unit, modifier: Modifier) {
    val color = if (state.connection == UsbConnectionState.CONNECTED) DeckStyle.Accent else DeckStyle.SecondaryText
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
                color = DeckStyle.Accent.copy(alpha = 0.10f),
                modifier = Modifier.width(104.dp).fillMaxHeight().testTag("connect-usb-quick")) {
                AdaptiveText("Kết nối USB", Modifier.fillMaxSize().padding(horizontal = 6.dp), 13.sp,
                    DeckStyle.Accent, textAlign = TextAlign.Center)
            }
        }
    }
}
