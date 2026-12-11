package com.phi.usbdeck.dashboard

import android.os.BatteryManager
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt

enum class ChargingState(val label: String) {
    CHARGING("Đang sạc"), FULL("Đã đầy"), PLUGGED("Đã cắm nguồn"),
    NOT_CHARGING("Không sạc"), UNKNOWN("Chưa có dữ liệu")
}

data class PhoneBattery(val percent: Int? = null, val charging: ChargingState = ChargingState.UNKNOWN)

fun batteryFromValues(level: Int, scale: Int, status: Int, plugged: Int): PhoneBattery {
    val percent = if (level >= 0 && scale > 0) {
        (level.toDouble() / scale * 100).roundToInt().coerceIn(0, 100)
    } else null
    val charging = when {
        status == BatteryManager.BATTERY_STATUS_CHARGING -> ChargingState.CHARGING
        status == BatteryManager.BATTERY_STATUS_FULL -> ChargingState.FULL
        plugged > 0 -> ChargingState.PLUGGED
        plugged == 0 || status == BatteryManager.BATTERY_STATUS_DISCHARGING ||
            status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargingState.NOT_CHARGING
        else -> ChargingState.UNKNOWN
    }
    return PhoneBattery(percent, charging)
}

val Vietnamese: Locale = Locale.forLanguageTag("vi-VN")

// Android ICU and desktop JDK capitalize these differently; keep one spelling on all devices.
private val WeekdayNames = listOf("Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ Nhật")
fun vietnameseWeekday(date: LocalDate): String = WeekdayNames[date.dayOfWeek.value - 1]

fun vietnameseLongDate(date: LocalDate): String =
    "${vietnameseWeekday(date)}, ${date.dayOfMonth} tháng ${date.monthValue} năm ${date.year}"

data class CalendarView(val month: YearMonth, val userSelected: Boolean = false) {
    fun moveMonths(amount: Long) = CalendarView(month.plusMonths(amount), userSelected = true)
    fun refresh(today: LocalDate) = if (userSelected) this else copy(month = YearMonth.from(today))
}

/** Monday-first, complete seven-column rows. Blank cells are outside the viewed month. */
fun calendarWeeks(month: YearMonth): List<List<LocalDate?>> {
    val offset = month.atDay(1).dayOfWeek.value - 1
    val cells = ((offset + month.lengthOfMonth() + 6) / 7) * 7
    return List(cells) { index ->
        val day = index - offset + 1
        if (day in 1..month.lengthOfMonth()) month.atDay(day) else null
    }.chunked(7)
}
