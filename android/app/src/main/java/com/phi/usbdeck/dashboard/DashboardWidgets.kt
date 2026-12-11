package com.phi.usbdeck.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun DashboardCard(modifier: Modifier = Modifier, padding: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier, shape = RoundedCornerShape(DeckStyle.Radius),
        border = BorderStroke(DeckStyle.BorderWidth, DeckStyle.Border),
        colors = CardDefaults.cardColors(containerColor = DeckStyle.Panel)) {
        Column(Modifier.fillMaxSize().padding(padding), content = content)
    }
}

/** Local minute updates are isolated from USB, volume and the quick-control grid. */
@Composable
fun ClockWidget(modifier: Modifier = Modifier) {
    val now by rememberMinuteClock()
    BoxWithConstraints(modifier.testTag("clock-panel")) {
        val compact = maxHeight < 230.dp
        DashboardCard(Modifier.fillMaxSize(), if (compact) 8.dp else 14.dp) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val panelHeight = maxHeight
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(minOf(22.dp, panelHeight * 0.12f)),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Lucide.Clock, null, Modifier.size(16.dp), tint = DeckStyle.Accent)
                        AdaptiveText("Giờ địa phương", Modifier.weight(1f).fillMaxHeight(), 12.sp, DeckStyle.SecondaryText)
                    }
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                        Box(Modifier.width(36.dp).height(3.dp).background(
                            Brush.horizontalGradient(DeckStyle.MainGradient), RoundedCornerShape(2.dp)))
                        Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
                        AdaptiveText(now.format(DateTimeFormatter.ofPattern("HH:mm", Vietnamese)),
                            Modifier.fillMaxWidth().height(minOf(110.dp, panelHeight * 0.40f))
                                .semantics { contentDescription = "Đồng hồ" },
                            104.sp, style = MaterialTheme.typography.displayLarge)
                        AdaptiveText(vietnameseWeekday(now.toLocalDate()),
                            Modifier.fillMaxWidth().height(minOf(26.dp, panelHeight * 0.15f)), 17.sp,
                            style = MaterialTheme.typography.bodyLarge)
                        AdaptiveText(now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese)),
                            Modifier.fillMaxWidth().height(minOf(24.dp, panelHeight * 0.14f)), 15.sp, DeckStyle.SecondaryText)
                    }
                }
            }
        }
    }
}

/** Sticky battery receiver remains independent of the socket and the minute clock. */
@Composable
fun PhoneBatteryWidget(modifier: Modifier = Modifier) {
    val battery by rememberPhoneBattery()
    val charging = battery.charging == ChargingState.CHARGING
    val color = if (charging || battery.charging == ChargingState.FULL) DeckStyle.Charging else DeckStyle.Accent
    BoxWithConstraints(modifier.testTag("phone-battery")) {
        val headerHeight = minOf(38.dp, maxHeight * 0.43f)
        val statusHeight = minOf(24.dp, maxHeight * 0.32f)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (charging) Lucide.BatteryCharging else Lucide.Battery, null,
                    Modifier.size(minOf(20.dp, headerHeight)), tint = color)
                AdaptiveText("Pin điện thoại", Modifier.weight(1f).fillMaxHeight(), 12.sp, DeckStyle.SecondaryText)
                AdaptiveText(battery.percent?.let { "$it%" } ?: "—", Modifier.weight(0.9f).fillMaxHeight(), 28.sp,
                    style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.End)
            }
            Row(Modifier.fillMaxWidth().height(statusHeight), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (charging) Icon(Lucide.Zap, null, Modifier.size(minOf(14.dp, statusHeight)), tint = color)
                AdaptiveText(battery.charging.label, Modifier.weight(1f).fillMaxHeight(), 12.sp, color)
            }
            Spacer(Modifier.height(4.dp))
            if (battery.percent != null) LinearProgressIndicator(progress = { battery.percent!! / 100f },
                modifier = Modifier.fillMaxWidth().height(3.dp), color = color,
                trackColor = DeckStyle.Border, drawStopIndicator = {})
            else Box(Modifier.fillMaxWidth().height(3.dp).background(DeckStyle.Border))
        }
    }
}

private val CalendarViewSaver = listSaver<CalendarView, Any>(
    save = { listOf(it.month.year, it.month.monthValue, it.userSelected) },
    restore = { CalendarView(YearMonth.of(it[0] as Int, it[1] as Int), it[2] as Boolean) }
)

@Composable
fun CalendarWidget(modifier: Modifier = Modifier) {
    val today by rememberToday()
    var viewing by rememberSaveable(stateSaver = CalendarViewSaver) { mutableStateOf(CalendarView(YearMonth.from(today))) }
    LaunchedEffect(today) { viewing = viewing.refresh(today) }
    CalendarCard(viewing.month, today, { viewing = viewing.moveMonths(-1) }, { viewing = viewing.moveMonths(1) }, modifier)
}

@Composable
fun CalendarCard(month: YearMonth, today: LocalDate, previous: () -> Unit, next: () -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.testTag("month-calendar")) {
        val compact = maxHeight < 260.dp
        val weeks = calendarWeeks(month)
        DashboardCard(Modifier.fillMaxSize(), if (compact) 6.dp else 12.dp) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val headerHeight = minOf(44.dp, maxHeight * 0.22f)
                val weekdayHeight = minOf(26.dp, maxHeight * 0.11f)
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Lucide.CalendarDays, null, Modifier.size(minOf(20.dp, headerHeight)), tint = DeckStyle.Accent)
                        AdaptiveText("Tháng ${month.monthValue}, ${month.year}", Modifier.weight(1f).fillMaxHeight(), 20.sp,
                            style = MaterialTheme.typography.titleMedium)
                        MonthArrow(previous, Lucide.ChevronLeft, "Tháng trước", headerHeight)
                        MonthArrow(next, Lucide.ChevronRight, "Tháng sau", headerHeight)
                    }
                    Row(Modifier.fillMaxWidth().height(weekdayHeight)) {
                        listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN").forEach { day ->
                            AdaptiveText(day, Modifier.weight(1f).fillMaxHeight(), 12.sp,
                                MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                    repeat(6) { week ->
                        Row(Modifier.weight(1f).fillMaxWidth().testTag("calendar-week-$week")) {
                            repeat(7) { column ->
                                val date = weeks.getOrNull(week)?.get(column)
                                val isToday = date == today
                                val shape = RoundedCornerShape(7.dp)
                                Box(Modifier.weight(1f).fillMaxHeight().padding(if (compact) 1.dp else 2.dp)
                                    .then(if (isToday) Modifier.background(
                                        Brush.linearGradient(DeckStyle.MainGradient.map { it.copy(alpha = 0.25f) }), shape)
                                        .border(1.dp, Brush.linearGradient(DeckStyle.MainGradient.map { it.copy(alpha = 0.7f) }), shape) else Modifier)
                                    .clearAndSetSemantics {
                                        if (date != null) {
                                            contentDescription = "${vietnameseWeekday(date)}, ${date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese))}${if (isToday) ", hôm nay" else ""}"
                                            selected = isToday
                                        }
                                    }) {
                                    AdaptiveText(date?.dayOfMonth?.toString() ?: "", Modifier.fillMaxSize(), 18.sp,
                                        if (isToday) DeckStyle.Text else if (column == 6) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthArrow(click: () -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, height: Dp) {
    // Explicit bounds avoid minimum-touch-target expansion into neighboring calendar cells.
    Surface(onClick = click, shape = RoundedCornerShape(8.dp), color = DeckStyle.Tile,
        modifier = Modifier.size(height).semantics { contentDescription = label }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(minOf(20.dp, height)), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
