package com.phi.usbdeck.dashboard

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
class DashboardDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun localWidgetsAndCalendarWorkWithoutWindowsAndKeepSelectedMonthOnRecreation() {
        compose.onNodeWithText("Chưa kết nối").assertExists()
        compose.onNodeWithText("Đồng hồ").assertExists()
        compose.onNodeWithText("Pin điện thoại").assertExists()
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val description = "${vietnameseWeekday(today)}, ${today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese))}, hôm nay"
        compose.onNodeWithContentDescription(description).assertIsSelected()
        val forward = 13 - month.monthValue
        repeat(forward) {
            compose.onNodeWithContentDescription("Tháng sau").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        }
        val nextYear = "Tháng 1, ${month.year + 1}"
        compose.onNodeWithText(nextYear).assertExists()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText(nextYear).assertExists()
        repeat(forward) {
            compose.onNodeWithContentDescription("Tháng trước").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        }
        compose.onNodeWithText("Tháng ${month.monthValue}, ${month.year}").assertExists()
        compose.onNodeWithContentDescription(description).assertIsSelected()
    }
}
