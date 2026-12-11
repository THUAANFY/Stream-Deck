package com.phi.usbdeck.dashboard

import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DashboardModelsTest {
    @Test fun batteryUsesScaleAndHandlesUnavailableOrOutOfRangeReadings() {
        fun percent(level: Int, scale: Int) = batteryFromValues(level, scale, -1, -1).percent
        assertEquals(25, percent(50, 200))
        assertEquals(33, percent(1, 3))
        assertEquals(0, percent(0, 100))
        assertEquals(100, percent(150, 100))
        assertNull(percent(-1, 100))
        assertNull(percent(50, 0))
        assertNull(percent(50, -1))
    }

    @Test fun pluggedPowerIsDifferentFromActivelyCharging() {
        fun charging(status: Int, plug: Int) = batteryFromValues(75, 100, status, plug).charging
        assertEquals(ChargingState.CHARGING, charging(BatteryManager.BATTERY_STATUS_CHARGING, 2))
        assertEquals(ChargingState.FULL, charging(BatteryManager.BATTERY_STATUS_FULL, 1))
        assertEquals(ChargingState.PLUGGED, charging(BatteryManager.BATTERY_STATUS_NOT_CHARGING, 1))
        assertEquals(ChargingState.NOT_CHARGING, charging(BatteryManager.BATTERY_STATUS_DISCHARGING, 0))
        assertEquals(ChargingState.UNKNOWN, charging(-1, -1))
    }

    @Test fun calendarStartsOnMondayAndIncludesLeapDay() {
        val weeks = calendarWeeks(YearMonth.of(2024, 2))
        assertTrue(weeks.all { it.size == 7 })
        assertNull(weeks.first()[0])
        assertNull(weeks.first()[1])
        assertNull(weeks.first()[2])
        assertEquals(LocalDate.of(2024, 2, 1), weeks.first()[3])
        assertEquals(29, weeks.flatten().filterNotNull().size)
        assertEquals(LocalDate.of(2024, 2, 29), weeks.last()[3])
    }

    @Test fun sundayStartAndSixWeekMonthsKeepSevenColumns() {
        val weeks = calendarWeeks(YearMonth.of(2023, 10))
        assertEquals(6, weeks.size)
        assertTrue(weeks.first().take(6).all { it == null })
        assertEquals(LocalDate.of(2023, 10, 1), weeks.first()[6])
        assertEquals(31, weeks.flatten().filterNotNull().size)
    }

    @Test fun monthNavigationCrossesYearAndKeepsUserChoiceOnNewDay() {
        val initial = CalendarView(YearMonth.of(2026, 12))
        val next = initial.moveMonths(1)
        assertEquals(YearMonth.of(2027, 1), next.month)
        assertEquals(YearMonth.of(2026, 12), next.moveMonths(-1).month)
        assertEquals(next, next.refresh(LocalDate.of(2027, 2, 1)))
        assertEquals(YearMonth.of(2027, 1), initial.refresh(LocalDate.of(2027, 1, 1)).month)
    }

    @Test fun weekdayNamesAreVietnamese() {
        assertEquals("Thứ Hai", vietnameseWeekday(LocalDate.of(2026, 12, 7)))
        assertEquals("Chủ Nhật", vietnameseWeekday(LocalDate.of(2026, 12, 13)))
    }

    @Test fun overviewDateKeepsVietnameseWeekdayAcrossDayAndYearChanges() {
        assertEquals("Thứ Sáu, 11 tháng 12 năm 2026", vietnameseLongDate(LocalDate.of(2026, 12, 11)))
        assertEquals("Thứ Sáu, 1 tháng 1 năm 2027", vietnameseLongDate(LocalDate.of(2026, 12, 31).plusDays(1)))
        assertEquals("Thứ Bảy, 12 tháng 12 năm 2026", vietnameseLongDate(LocalDate.of(2026, 12, 11).plusDays(1)))
    }
}
