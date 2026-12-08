package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val CardBackground = Color(0xFF1C1C22)
private val ChargingGreen = Color(0xFF7AD6A3)

@Composable
fun DashboardCard(modifier: Modifier = Modifier, padding: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = CardBackground)) {
        Column(Modifier.fillMaxSize().padding(padding), content = content)
    }
}

/** System updates stay scoped here; USB and volume state do not tick with the clock. */
@Composable
fun ClockBatteryWidget(modifier: Modifier = Modifier) {
    val now by rememberMinuteClock()
    val battery by rememberPhoneBattery()
    BoxWithConstraints(modifier.testTag("clock-battery")) {
        val panelHeight = maxHeight
        val compact = maxHeight < 116.dp
        val pad = if (compact) 4.dp else 8.dp
        DashboardCard(Modifier.fillMaxSize(), pad) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
                Column(Modifier.weight(3f).fillMaxHeight()) {
                    AdaptiveText(now.format(DateTimeFormatter.ofPattern("HH:mm", Vietnamese)),
                        Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "Đồng hồ" },
                        86.sp, style = MaterialTheme.typography.displayLarge.copy(fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium))
                    AdaptiveText("${vietnameseWeekday(now.toLocalDate())} · ${now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese))}",
                        Modifier.fillMaxWidth().height(minOf(24.dp, panelHeight * 0.23f)), 15.sp,
                        MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AdaptiveText("Pin điện thoại", Modifier.weight(0.20f).fillMaxWidth(), 14.sp, MaterialTheme.colorScheme.onSurfaceVariant)
                    AdaptiveText(battery.percent?.let { "$it%" } ?: "—", Modifier.weight(0.46f).fillMaxWidth(),
                        38.sp, style = MaterialTheme.typography.headlineLarge)
                    val color = if (battery.charging == ChargingState.CHARGING || battery.charging == ChargingState.FULL) ChargingGreen else MaterialTheme.colorScheme.primary
                    if (battery.percent != null) LinearProgressIndicator(progress = { battery.percent!! / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = color)
                    else Box(Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.surfaceVariant))
                    Row(Modifier.weight(0.34f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (battery.charging == ChargingState.CHARGING) Icon(painterResource(R.drawable.ic_bolt), null,
                            Modifier.size(minOf(18.dp, panelHeight * 0.18f)), tint = ChargingGreen)
                        AdaptiveText(battery.charging.label, Modifier.weight(1f).fillMaxHeight(), 15.sp, color, maxLines = 2)
                    }
                }
            }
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
        val pad = if (compact) 4.dp else 8.dp
        val headerHeight = minOf(40.dp, maxHeight * 0.16f)
        val weekdayHeight = minOf(24.dp, maxHeight * 0.10f)
        val weeks = calendarWeeks(month)
        DashboardCard(Modifier.fillMaxSize(), pad) {
            Row(Modifier.fillMaxWidth().height(headerHeight), verticalAlignment = Alignment.CenterVertically) {
                IconButton(previous, Modifier.size(headerHeight)) { Icon(painterResource(R.drawable.ic_chevron_left), "Tháng trước") }
                AdaptiveText("Tháng ${month.monthValue}, ${month.year}", Modifier.weight(1f).fillMaxHeight(), 20.sp,
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                IconButton(next, Modifier.size(headerHeight)) { Icon(painterResource(R.drawable.ic_chevron_right), "Tháng sau") }
            }
            Row(Modifier.fillMaxWidth().height(weekdayHeight)) {
                listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN").forEach { day ->
                    AdaptiveText(day, Modifier.weight(1f).fillMaxHeight(), 13.sp, MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            // Always reserve six equal rows: a six-week month never changes the panel's height.
            repeat(6) { week ->
                Row(Modifier.weight(1f).fillMaxWidth().testTag("calendar-week-$week")) {
                    repeat(7) { column ->
                        val date = weeks.getOrNull(week)?.get(column)
                        val isToday = date == today
                        Box(Modifier.weight(1f).fillMaxHeight().padding(if (compact) 1.dp else 2.dp)
                            .clip(RoundedCornerShape(7.dp)).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clearAndSetSemantics {
                                if (date != null) {
                                    contentDescription = "${vietnameseWeekday(date)}, ${date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese))}${if (isToday) ", hôm nay" else ""}"
                                    selected = isToday
                                }
                            }) {
                            AdaptiveText(date?.dayOfMonth?.toString() ?: "", Modifier.fillMaxSize(), 17.sp,
                                if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
