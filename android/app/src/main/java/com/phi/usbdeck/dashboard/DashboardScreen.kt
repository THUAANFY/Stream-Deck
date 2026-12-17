package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.controls.QuickControls
import com.phi.usbdeck.controls.MAX_VISIBLE_BUTTONS
import com.phi.usbdeck.controls.MusicShelf
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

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
    onWindowsShortcut: (String) -> Unit = {},
    onOpenMusic: (String) -> Unit = {},
    spectrum: SpectrumSignal? = null,
    onSpectrumVisibility: (Boolean) -> Unit = {},
    onDeviceAction: (String) -> Unit = {},
    onPerformanceVisibility: (Boolean) -> Unit = {}
) {
    val pager = rememberPagerState(initialPage = 0, pageCount = { 4 })
    var sliderTouched by remember { mutableStateOf(false) }
    val sliderLocked = sliderTouched || state.draggingVolume || state.draggingBrightness
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val overviewVisible = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        pager.currentPage == 0 && pager.targetPage == 0 && !pager.isScrollInProgress
    val musicTitlesVisible = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        pager.currentPage == 2 && pager.targetPage == 2 && !pager.isScrollInProgress
    val spectrumVisibilityCallback by rememberUpdatedState(onSpectrumVisibility)
    LaunchedEffect(overviewVisible) { spectrumVisibilityCallback(overviewVisible) }
    DisposableEffect(Unit) { onDispose { spectrumVisibilityCallback(false) } }
    val performanceVisible = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        pager.currentPage == 3 && pager.targetPage == 3 && !pager.isScrollInProgress
    val performanceVisibilityCallback by rememberUpdatedState(onPerformanceVisibility)
    LaunchedEffect(performanceVisible) { performanceVisibilityCallback(performanceVisible) }
    DisposableEffect(Unit) { onDispose { performanceVisibilityCallback(false) } }
    BoxWithConstraints(modifier.fillMaxSize().background(DeckStyle.Background)) {
        val compact = maxHeight < 320.dp
        val padding = if (compact) 6.dp else 12.dp
        val gap = if (compact) 4.dp else 8.dp
        Column(Modifier.fillMaxSize().padding(padding).testTag("deck-content"),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            HorizontalPager(state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("deck-pager"),
                pageSpacing = 14.dp, beyondViewportPageCount = 1, userScrollEnabled = !sliderLocked, key = { it }) { page ->
                if (page == 0) OverviewPage(state, onConnect, onVolumeChange, onVolumeChangeFinished,
                    onToggleMute, onBrightnessChange, onBrightnessChangeFinished, onMediaAction, onWindowsShortcut, { sliderTouched = it },
                    spectrum, overviewVisible, onDeviceAction)
                else if (page == 1) Box(Modifier.fillMaxSize().testTag("quick-controls-page")) {
                    val title = if (state.buttons.size > MAX_VISIBLE_BUTTONS) "Điều khiển nhanh · $MAX_VISIBLE_BUTTONS/${state.buttons.size}" else "Điều khiển nhanh"
                    QuickControls(state, onRunAction, Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        headerHeight = if (compact) 32.dp else 40.dp, headerSpacing = gap,
                        header = { headerModifier -> ConnectionHeader(title, state, onConnect, headerModifier) })
                }
                else if (page == 2) MusicShelf(state, onOpenMusic, Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    titlesActive = musicTitlesVisible,
                    header = { headerModifier, pagination ->
                        ConnectionHeader("Nhạc", state, onConnect, headerModifier, "music-header", pagination)
                    })
                else PerformancePage(state, Modifier.fillMaxSize().padding(horizontal = 14.dp)) { headerModifier ->
                    ConnectionHeader("Hiệu năng", state, onConnect, headerModifier, "performance-header")
                }
            }
            DeckPageNavigation(pager, enabled = !sliderLocked, compact = compact,
                modifier = Modifier.fillMaxWidth().height(if (compact) 28.dp else 32.dp))
        }
    }
}

@Composable
private fun OverviewPage(state: UsbUiState, connect: () -> Unit, change: (Int) -> Unit,
    finish: () -> Unit, mute: () -> Unit, brightnessChange: (Int) -> Unit,
    brightnessFinish: () -> Unit, mediaAction: (String, String) -> Unit, shortcut: (String) -> Unit, sliderTouch: (Boolean) -> Unit,
    spectrum: SpectrumSignal?, overviewVisible: Boolean, deviceAction: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("overview-page")) {
        val compact = maxHeight < 240.dp
        val gap = if (compact) 6.dp else 14.dp
        val pad = if (compact) 4.dp else 12.dp
        NeuBoard(Modifier.fillMaxSize().testTag("overview-board"), compact) {
            Row(Modifier.fillMaxSize().padding(pad), horizontalArrangement = Arrangement.spacedBy(gap)) {
                BoxWithConstraints(Modifier.weight(0.28f).fillMaxHeight().testTag("device-zone")) {
                    val topPadding = minOf(if (compact) 10.dp else 14.dp, maxHeight * 0.06f)
                    // Match the neighbouring shortcut row's bottom inset; spare height separates
                    // the clock from device status instead of pushing either group outside the board.
                    val bottomPadding = minOf(10.dp, maxHeight * 0.05f)
                    val bodyHeight = (maxHeight - topPadding - bottomPadding).coerceAtLeast(1.dp)
                    val batteryHeight = minOf(38.dp, bodyHeight * 0.22f)
                    val usbHeight = minOf(30.dp, bodyHeight * 0.17f)
                    val statusGap = minOf(6.dp, bodyHeight * 0.035f)
                    val minimumClockGap = minOf(12.dp, bodyHeight * 0.06f)
                    val clockHeight = minOf(112.dp,
                        (bodyHeight - batteryHeight - usbHeight - statusGap - minimumClockGap).coerceAtLeast(1.dp))
                    Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 6.dp else 12.dp)
                        .padding(top = topPadding, bottom = bottomPadding)) {
                        Box(Modifier.fillMaxWidth().height(clockHeight).testTag("clock-card")) {
                            ClockWidget(Modifier.fillMaxSize())
                        }
                        val spare = (bodyHeight - clockHeight - batteryHeight - usbHeight - statusGap).coerceAtLeast(0.dp)
                        val spectrumHeight = minOf(52.dp, (spare - minOf(8.dp, spare * 0.3f)).coerceAtLeast(0.dp))
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            // Visibility controls the draw loop; the client clears its signal on
                            // disconnect so the visible bars can finish falling without a jump.
                            AudioSpectrum(spectrum, overviewVisible,
                                Modifier.fillMaxWidth().height(spectrumHeight).align(Alignment.CenterStart))
                        }
                        PhoneBatteryWidget(Modifier.fillMaxWidth().height(batteryHeight))
                        Spacer(Modifier.height(statusGap))
                        UsbStatus(state, connect, Modifier.fillMaxWidth().height(usbHeight))
                    }
                }
                MediaWidget(state, Modifier.weight(0.40f).fillMaxHeight(), mediaAction, contentPadding = if (compact) 2.dp else 6.dp,
                    onShortcut = shortcut, onDeviceAction = deviceAction)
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
private fun ConnectionHeader(title: String, state: UsbUiState, connect: () -> Unit, modifier: Modifier, tag: String = "deck-header",
    titleAccessory: (@Composable () -> Unit)? = null) {
    val color = if (state.connection == UsbConnectionState.CONNECTED) DeckStyle.Accent else DeckStyle.SecondaryText
    BoxWithConstraints(modifier.testTag(tag)) {
        val statusWidth = minOf(124.dp, maxWidth * 0.20f)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (titleAccessory == null) AdaptiveText(title, Modifier.weight(1f).fillMaxHeight(), 20.sp,
                style = MaterialTheme.typography.titleMedium)
            else Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdaptiveText(title, Modifier.width(64.dp).fillMaxHeight(), 20.sp,
                    style = MaterialTheme.typography.titleMedium)
                titleAccessory()
            }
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
