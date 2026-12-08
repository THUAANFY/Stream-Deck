package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val CardBackground = Color(0xFF1C1C22)
private val ChargingGreen = Color(0xFF7AD6A3)

@Composable
fun DashboardCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}

@Composable
fun PhoneWidgets() {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth.value / fontScale >= 320f) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ClockWidget(Modifier.weight(1f))
                BatteryWidget(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ClockWidget(Modifier.fillMaxWidth())
                BatteryWidget(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ClockWidget(modifier: Modifier) {
    val now by rememberMinuteClock()
    ClockCard(now, modifier)
}

@Composable
fun ClockCard(now: ZonedDateTime, modifier: Modifier = Modifier) {
    DashboardCard(modifier.heightIn(min = 188.dp)) {
        Text("Đồng hồ", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm", Vietnamese)),
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium
            )
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(vietnameseWeekday(now.toLocalDate()), style = MaterialTheme.typography.bodyMedium)
            Text(now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BatteryWidget(modifier: Modifier) {
    val battery by rememberPhoneBattery()
    BatteryCard(battery, modifier)
}

@Composable
fun BatteryCard(battery: PhoneBattery, modifier: Modifier = Modifier) {
    val charging = battery.charging == ChargingState.CHARGING
    val activeColor = if (charging || battery.charging == ChargingState.FULL) ChargingGreen else MaterialTheme.colorScheme.primary
    DashboardCard(modifier.heightIn(min = 188.dp)) {
        Text("Pin điện thoại", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(battery.percent?.let { "$it%" } ?: "—", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Medium)
        if (battery.percent != null) {
            LinearProgressIndicator(
                progress = { battery.percent / 100f },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = activeColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        } else {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (charging) Icon(painterResource(R.drawable.ic_bolt), contentDescription = null, tint = ChargingGreen, modifier = Modifier.size(18.dp))
            Text(battery.charging.label, style = MaterialTheme.typography.bodyMedium, color = activeColor)
        }
    }
}

private val CalendarViewSaver = listSaver<CalendarView, Any>(
    save = { listOf(it.month.year, it.month.monthValue, it.userSelected) },
    restore = { CalendarView(YearMonth.of(it[0] as Int, it[1] as Int), it[2] as Boolean) }
)

@Composable
fun CalendarWidget() {
    val today by rememberToday()
    var viewing by rememberSaveable(stateSaver = CalendarViewSaver) { mutableStateOf(CalendarView(YearMonth.from(today))) }
    LaunchedEffect(today) { viewing = viewing.refresh(today) }
    CalendarCard(viewing.month, today, { viewing = viewing.moveMonths(-1) }, { viewing = viewing.moveMonths(1) })
}

@Composable
fun CalendarCard(month: YearMonth, today: LocalDate, previous: () -> Unit, next: () -> Unit) {
    DashboardCard(Modifier.fillMaxWidth()) {
        Text("Lịch tháng", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = previous) {
                Icon(painterResource(R.drawable.ic_chevron_left), "Tháng trước")
            }
            Text("Tháng ${month.monthValue}, ${month.year}", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = next) {
                Icon(painterResource(R.drawable.ic_chevron_right), "Tháng sau")
            }
        }
        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Keep all seven columns visible even with large system text on narrow screens.
            val cellFont = minOf(12f, (maxWidth.value / 7f - 4f) / (1.2f * fontScale)).sp
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN").forEach { day ->
                        Text(day, Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center, fontSize = cellFont, lineHeight = (cellFont.value * 1.5f).sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                calendarWeeks(month).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { date ->
                            val isToday = date == today
                            Box(
                                Modifier.weight(1f).padding(2.dp)
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .clearAndSetSemantics {
                                        if (date != null) {
                                            contentDescription = "${vietnameseWeekday(date)}, ${date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese))}${if (isToday) ", hôm nay" else ""}"
                                            selected = isToday
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(date?.dayOfMonth?.toString() ?: "", fontSize = cellFont, lineHeight = (cellFont.value * 1.5f).sp, fontFamily = FontFamily.Monospace,
                                    color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    }
}
