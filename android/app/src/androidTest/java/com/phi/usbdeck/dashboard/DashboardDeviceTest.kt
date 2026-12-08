package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@RunWith(AndroidJUnit4::class)
class DashboardDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun clickDescription(label: String) {
        compose.onNodeWithContentDescription(label).performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
    }

    @Test fun bothLandscapeDirectionsKeepContentAboveIndicators() {
        @Suppress("DEPRECATION")
        val currentRotation = compose.activity.windowManager.defaultDisplay.rotation
        val landscapeNow = compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val naturalLandscape = ((currentRotation == Surface.ROTATION_0 || currentRotation == Surface.ROTATION_180) == landscapeNow)
        val firstRotation = if (naturalLandscape) Surface.ROTATION_0 else Surface.ROTATION_90
        val reverseRotation = (firstRotation + 2) % 4
        try {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(10000) {
                @Suppress("DEPRECATION")
                val rotation = compose.activity.windowManager.defaultDisplay.rotation
                rotation == firstRotation && compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            compose.waitForIdle()
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE }
            compose.waitUntil(10000) {
                @Suppress("DEPRECATION")
                val rotation = compose.activity.windowManager.defaultDisplay.rotation
                rotation == reverseRotation && compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            compose.onNodeWithContentDescription("Đồng hồ").assertIsDisplayed()
            compose.onNodeWithTag("calendar-week-5").assertIsDisplayed()
            val content = compose.onNodeWithTag("overview-page").fetchSemanticsNode().boundsInRoot
            val dots = compose.onNodeWithTag("page-indicators").fetchSemanticsNode().boundsInRoot
            assertTrue(content.bottom <= dots.top)
        } finally {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        }
    }

    @Test fun landscapeHasExactlyTwoPagesAndFullSixWeekCalendarWithoutWindows() {
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, compose.activity.requestedOrientation)
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        compose.onNodeWithContentDescription("Trang 3").assertDoesNotExist()
        compose.onNodeWithContentDescription("Đồng hồ").assertIsDisplayed()
        compose.onNodeWithText("Pin điện thoại").assertIsDisplayed()
        compose.onNodeWithText("Mở Notepad").assertDoesNotExist()
        val today = LocalDate.now()
        val description = "${vietnameseWeekday(today)}, ${today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Vietnamese))}, hôm nay"
        compose.onNodeWithContentDescription(description).assertIsSelected()
        val target = YearMonth.of(2026, 3) // Sunday start + 31 days = six complete grid rows.
        val delta = ChronoUnit.MONTHS.between(YearMonth.from(today), target).toInt()
        repeat(kotlin.math.abs(delta)) { clickDescription(if (delta > 0) "Tháng sau" else "Tháng trước") }
        compose.onNodeWithText("Tháng 3, 2026").assertIsDisplayed()
        val calendar = compose.onNodeWithTag("month-calendar").fetchSemanticsNode().boundsInRoot
        val indicators = compose.onNodeWithTag("page-indicators").fetchSemanticsNode().boundsInRoot
        val last = compose.onNodeWithTag("calendar-week-5").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(last.height > 0 && last.bottom <= calendar.bottom && calendar.bottom <= indicators.top)
        val first = compose.onNodeWithTag("calendar-week-0").fetchSemanticsNode().boundsInRoot
        assertEquals(first.height, last.height, 1f)

        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.18f), Offset(width * 0.15f, height * 0.18f), 350)
        }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.18f), Offset(width * 0.15f, height * 0.18f), 350)
        }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected() // No third page.
        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.15f, height * 0.18f), Offset(width * 0.85f, height * 0.18f), 350)
        }
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        compose.onNodeWithText("Tháng 3, 2026").assertIsDisplayed()
        clickDescription("Trang 2")
        clickDescription("Trang 1")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Tháng 3, 2026").assertIsDisplayed()
    }
}
