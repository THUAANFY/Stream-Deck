package com.phi.usbdeck.dashboard

import android.graphics.Paint
import android.graphics.Rect
import androidx.core.content.res.ResourcesCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.R
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import com.phi.usbdeck.ui.theme.DeckFonts
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal val OverviewCorner = 14.dp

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
        val clockHeight = minOf(112.dp, maxHeight)
        val gap = minOf(4.dp, clockHeight * 0.035f)
        val weekdayHeight = minOf(22.dp, clockHeight * 0.23f)
        val dateHeight = minOf(22.dp, clockHeight * 0.23f)
        val timeHeight = (clockHeight - weekdayHeight - dateHeight - gap * 2).coerceAtLeast(1.dp)
        val date = now.toLocalDate()
        Column(Modifier.fillMaxWidth().height(clockHeight), verticalArrangement = Arrangement.spacedBy(gap)) {
            ClockReadout(vietnameseWeekday(date), Modifier.fillMaxWidth().height(weekdayHeight).testTag("clock-weekday"),
                15f, 1.2f, MaterialTheme.typography.bodySmall.copy(fontFamily = DeckFonts.Content),
                DeckStyle.Accent.copy(alpha = 0.8f), LineHeightStyle.Alignment.Center)
            Box(Modifier.fillMaxWidth().height(timeHeight).testTag("clock-time").semantics {
                contentDescription = "${now.hour} giờ ${now.minute.toString().padStart(2, '0')} phút"
            }) {
                ClockReadout(now.format(DateTimeFormatter.ofPattern("HH:mm", Vietnamese)),
                    Modifier.fillMaxSize().testTag("clock-readout").semantics { hideFromAccessibility() },
                    56f, 0.82f, MaterialTheme.typography.displayLarge.copy(fontFamily = DeckFonts.Heading, letterSpacing = 0.sp),
                    DeckStyle.Text, LineHeightStyle.Alignment.Center, listOf("00:00", "23:59", "88:88"))
            }
            ClockReadout("${date.dayOfMonth} tháng ${date.monthValue}, ${date.year}",
                Modifier.fillMaxWidth().height(dateHeight).testTag("clock-date"), 13f, 1.2f,
                MaterialTheme.typography.bodySmall.copy(fontFamily = DeckFonts.Content), DeckStyle.SecondaryText,
                LineHeightStyle.Alignment.Center)
        }
    }
}

/** Fit stable readouts and center actual glyph ink, excluding the local fonts' oversized leading. */
@Composable
private fun ClockReadout(text: String, modifier: Modifier, maxFont: Float, lineHeight: Float, textStyle: TextStyle,
    color: Color, alignment: LineHeightStyle.Alignment, samples: List<String> = listOf(text)) {
    val style = textStyle.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(alignment, LineHeightStyle.Trim.None), textAlign = TextAlign.Start)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val context = LocalContext.current
    val fontResource = if (textStyle.fontFamily == DeckFonts.Heading) R.font.lc_valor_display_regular else R.font.faculty_glyphic_vn_regular
    val typeface = remember(context, fontResource) { ResourcesCompat.getFont(context, fontResource) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val font = remember(width, height, density, style, maxFont, lineHeight, samples) {
            var low = 1f
            var high = minOf(maxFont, with(density) { height.toDp().toSp().value } / lineHeight)
            repeat(10) {
                val candidate = (low + high) / 2f
                val fits = samples.all { sample ->
                    !measurer.measure(AnnotatedString(sample),
                        style.copy(fontSize = candidate.sp, lineHeight = (candidate * lineHeight).sp),
                        maxLines = 1, constraints = Constraints(maxWidth = width)).hasVisualOverflow
                }
                if (fits) low = candidate else high = candidate
            }
            low.sp
        }
        val inkCenter = remember(text, font, density, typeface) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = with(density) { font.toPx() }
            }
            val bounds = Rect()
            paint.getTextBounds(text, 0, text.length, bounds)
            (bounds.top + bounds.bottom) / 2f
        }
        Text(text, Modifier.fillMaxWidth().layout { measurable, constraints ->
            // Only empty font leading may extend outside this fixed slot; the visible ink stays centered.
            val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            val slotHeight = constraints.maxHeight
            layout(placeable.width, slotHeight) {
                placeable.placeRelative(0, (slotHeight / 2f - inkCenter - placeable[FirstBaseline]).roundToInt())
            }
        }, style = style, fontSize = font, color = color,
            lineHeight = (font.value * lineHeight).sp, maxLines = 1)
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
    val percent = battery.percent?.coerceIn(0, 100)
    Column(modifier.testTag("phone-battery"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth().testTag("battery-row"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(if (charging) Lucide.BatteryCharging else Lucide.Battery, "Pin điện thoại", Modifier.size(18.dp), tint = color)
            AdaptiveText(percent?.let { "$it%" } ?: "—", Modifier.width(48.dp).fillMaxHeight().testTag("battery-percent"),
                16.sp, DeckStyle.Text)
            AdaptiveText(battery.charging.label, Modifier.weight(1f).fillMaxHeight(), 11.sp, DeckStyle.SecondaryText,
                textAlign = TextAlign.End)
        }
        Box(Modifier.fillMaxWidth().height(3.dp).testTag("battery-level")
            .semantics {
                progressBarRangeInfo = percent?.let { ProgressBarRangeInfo(it / 100f, 0f..1f) }
                    ?: ProgressBarRangeInfo.Indeterminate
            }.background(DeckStyle.Border, RoundedCornerShape(2.dp))) {
            if (percent != null && percent > 0) {
                Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().testTag("battery-fill")
                    .background(Brush.horizontalGradient(DeckStyle.MainGradient), RoundedCornerShape(2.dp)))
            }
        }
    }
}
