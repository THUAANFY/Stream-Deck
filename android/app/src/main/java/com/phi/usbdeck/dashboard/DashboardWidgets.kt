package com.phi.usbdeck.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import com.phi.usbdeck.ui.theme.DeckFonts
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal val OverviewCorner = 14.dp
internal val ClockTextInset = 14.dp

@Composable
fun OverviewCard(modifier: Modifier = Modifier, padding: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier, shape = RoundedCornerShape(OverviewCorner), border = BorderStroke(1.dp, DeckStyle.Border),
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
        val dateHeight = minOf(22.dp, maxHeight * 0.22f)
        val gap = minOf(5.dp, maxHeight * 0.05f)
        val timeHeight = minOf(76.dp, (maxHeight - dateHeight - gap).coerceAtLeast(1.dp))
        val date = now.toLocalDate()
        Column(Modifier.fillMaxWidth().padding(start = ClockTextInset)) {
            ClockDate(vietnameseWeekday(date), date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese)),
                Modifier.fillMaxWidth().height(dateHeight).testTag("clock-date"))
            Spacer(Modifier.height(gap))
            Box(Modifier.fillMaxWidth().height(timeHeight)) {
                // Draw into the reserved gutter; both text rows keep the same Column origin.
                Box(Modifier.align(Alignment.CenterStart).offset(x = -ClockTextInset)
                    .width(2.dp).height(minOf(34.dp, timeHeight * 0.65f))
                    .background(Brush.verticalGradient(DeckStyle.MainGradient)).testTag("clock-accent"))
                AdaptiveText(now.format(DateTimeFormatter.ofPattern("HH:mm", Vietnamese)),
                    Modifier.fillMaxSize().semantics { contentDescription = "Đồng hồ" },
                    50.sp, DeckStyle.Text,
                    style = MaterialTheme.typography.displayLarge.copy(fontFamily = DeckFonts.Heading, letterSpacing = 0.sp),
                    allowFontLeading = true)
            }
        }
    }
}

/** Fit the complete Vietnamese date on narrow columns while keeping its two text colors. */
@Composable
private fun ClockDate(weekday: String, date: String, modifier: Modifier) {
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = DeckStyle.Accent.copy(alpha = 0.8f))) { append(weekday) }
        withStyle(SpanStyle(color = DeckStyle.SecondaryText)) { append(" · "); append(date) }
    }
    val style = MaterialTheme.typography.bodySmall.copy(fontFamily = DeckFonts.Content)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val font = remember(text, width, height, density, style) {
            var low = 1f
            var high = 12f
            repeat(10) {
                val candidate = (low + high) / 2f
                val layout = measurer.measure(text,
                    style.copy(fontSize = candidate.sp, lineHeight = (candidate * 1.35f).sp),
                    maxLines = 1, constraints = Constraints(maxWidth = width, maxHeight = height))
                if (layout.hasVisualOverflow) high = candidate else low = candidate
            }
            low.sp
        }
        Text(text, Modifier.fillMaxWidth(), style = style, fontSize = font,
            lineHeight = (font.value * 1.35f).sp, maxLines = 1)
    }
}

@Composable
internal fun UsbStatus(state: UsbUiState, connect: () -> Unit, modifier: Modifier) {
    val color = if (state.connection == UsbConnectionState.CONNECTED || state.connection == UsbConnectionState.CONNECTING)
        DeckStyle.Accent else DeckStyle.SecondaryText
    BoxWithConstraints(modifier.testTag("overview-usb")) {
        val buttonWidth = minOf(64.dp, maxWidth * 0.38f)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.weight(1f).fillMaxHeight().semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = listOfNotNull(state.connection.label, state.message).joinToString(". ")
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Lucide.Usb, null, Modifier.size(18.dp), tint = color)
                AdaptiveText(state.connection.label, Modifier.weight(1f).fillMaxHeight(), 12.sp, color)
            }
            Box(Modifier.width(buttonWidth).fillMaxHeight()) {
                if (state.canConnect) CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    Surface(onClick = connect, color = DeckStyle.Border.copy(alpha = 0.45f), shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.fillMaxSize().testTag("connect-usb").semantics { contentDescription = "Kết nối USB" }) {
                        AdaptiveText("Kết nối", Modifier.fillMaxSize().padding(horizontal = 3.dp), 11.sp, DeckStyle.Accent,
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
