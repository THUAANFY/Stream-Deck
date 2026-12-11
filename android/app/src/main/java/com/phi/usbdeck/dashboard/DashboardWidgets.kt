package com.phi.usbdeck.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@Composable
fun OverviewCard(modifier: Modifier = Modifier, padding: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, DeckStyle.Border),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = DeckStyle.Panel, contentColor = DeckStyle.Text)) {
        Column(Modifier.fillMaxSize().padding(padding), content = content)
    }
}

/** Only the clock subscribes to minute, date and time-zone changes. */
@Composable
fun ClockWidget(modifier: Modifier = Modifier) {
    val now by rememberMinuteClock()
    ClockStrip(now, modifier)
}

@Composable
internal fun ClockStrip(now: ZonedDateTime, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.testTag("clock-panel")) {
        val dateHeight = minOf(20.dp, maxHeight * 0.26f)
        val timeHeight = (maxHeight - dateHeight - 2.dp).coerceAtLeast(1.dp)
        val timeFont = if (maxHeight < 100.dp) 42.sp else 50.sp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            AdaptiveText(now.format(DateTimeFormatter.ofPattern("HH:mm", Vietnamese)),
                Modifier.fillMaxWidth().height(timeHeight).semantics { contentDescription = "Đồng hồ" },
                timeFont,
                style = MaterialTheme.typography.displayLarge, allowFontLeading = true)
            Spacer(Modifier.height(2.dp))
            AdaptiveText(vietnameseLongDate(now.toLocalDate()),
                Modifier.fillMaxWidth().height(dateHeight).testTag("clock-date"),
                12.sp, DeckStyle.SecondaryText)
        }
    }
}

@Composable
internal fun UsbStatus(state: UsbUiState, connect: () -> Unit, modifier: Modifier) {
    val color = if (state.connection == UsbConnectionState.CONNECTED) DeckStyle.Accent else DeckStyle.SecondaryText
    Row(modifier.testTag("overview-usb"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End) {
        Row(Modifier.weight(1f).fillMaxHeight().semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = listOfNotNull(state.connection.label, state.message).joinToString(". ")
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            Icon(Lucide.Usb, null, Modifier.size(16.dp), tint = color)
            Spacer(Modifier.width(4.dp))
            AdaptiveText(state.connection.label, Modifier.widthIn(max = 124.dp).fillMaxHeight(), 12.sp, color)
        }
        if (state.canConnect) {
            Spacer(Modifier.width(8.dp))
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Surface(onClick = connect, color = DeckStyle.Border.copy(alpha = 0.45f), shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.width(104.dp).fillMaxHeight().testTag("connect-usb")) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        AdaptiveText("Kết nối USB", Modifier.fillMaxSize(), 11.sp, DeckStyle.Accent,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
fun PhoneBatteryWidget(modifier: Modifier = Modifier) {
    val battery by rememberPhoneBattery()
    BatteryStrip(battery, modifier)
}

@Composable
internal fun BatteryStrip(battery: PhoneBattery, modifier: Modifier = Modifier) {
    val charging = battery.charging == ChargingState.CHARGING
    val color = if (charging || battery.charging == ChargingState.FULL) DeckStyle.Accent else DeckStyle.SecondaryText
    Row(modifier.testTag("phone-battery"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(if (charging) Lucide.BatteryCharging else Lucide.Battery, "Pin điện thoại", Modifier.size(18.dp), tint = color)
        AdaptiveText(battery.percent?.let { "$it%" } ?: "—", Modifier.width(48.dp).fillMaxHeight().testTag("battery-percent"),
            16.sp, DeckStyle.Text)
        AdaptiveText(battery.charging.label, Modifier.weight(1f).fillMaxHeight(), 11.sp, DeckStyle.SecondaryText)
    }
}

@Composable
internal fun MediaWidget(state: UsbUiState, modifier: Modifier = Modifier) {
    val media = state.media
    val active = state.connection == UsbConnectionState.CONNECTED && media?.playback == "playing"
    val title = when {
        state.mediaError != null -> state.mediaError
        media?.hasSession != true -> "Chưa có nội dung đang phát"
        media.title.isBlank() -> "Nội dung không có tiêu đề"
        else -> media.title
    }
    val status = if (state.connection != UsbConnectionState.CONNECTED) "Mất USB" else when (media?.playback) {
        "playing" -> "Đang phát"
        "paused" -> "Tạm dừng"
        "stopped" -> "Đã dừng"
        else -> ""
    }
    BoxWithConstraints(modifier.testTag("media-panel")) {
        val compact = maxHeight < 100.dp
        val artistHeight = minOf(20.dp, maxHeight * 0.22f)
        val sourceHeight = minOf(18.dp, maxHeight * 0.20f)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Lucide.Music2, null, Modifier.size(if (compact) 20.dp else 24.dp).padding(top = 2.dp),
                tint = if (active) DeckStyle.Accent else DeckStyle.SecondaryText)
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    Text(title, Modifier.fillMaxWidth().testTag("media-title"), style = MaterialTheme.typography.bodyMedium,
                        fontSize = if (compact) 14.sp else 17.sp, lineHeight = if (compact) 18.sp else 22.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, color = DeckStyle.Text)
                }
                AdaptiveText(if (media?.hasSession == true && state.mediaError == null) media.artist else "",
                    Modifier.fillMaxWidth().height(artistHeight).testTag("media-artist"), 12.sp, DeckStyle.SecondaryText)
                AdaptiveText(if (media?.hasSession == true && state.mediaError == null)
                    listOf(media.source, status).filter { it.isNotBlank() }.joinToString(" · ") else "",
                    Modifier.fillMaxWidth().height(sourceHeight).testTag("media-source"), 11.sp,
                    if (active) DeckStyle.Accent else DeckStyle.SecondaryText)
            }
        }
    }
}
