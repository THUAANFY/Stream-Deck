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
            compose.onNodeWithTag("clock-time").assertIsDisplayed()
            compose.onNodeWithTag("brightness-slider").assertIsDisplayed()
            val content = compose.onNodeWithTag("overview-page").fetchSemanticsNode().boundsInRoot
            val dots = compose.onNodeWithTag("page-indicators").fetchSemanticsNode().boundsInRoot
            assertTrue(content.bottom <= dots.top)
        } finally {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        }
    }

    @Test fun landscapeHasFourPagesAndMediaBrightnessWithoutCalendar() {
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, compose.activity.requestedOrientation)
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        compose.onNodeWithContentDescription("Trang 4").assertExists()
        compose.onNodeWithContentDescription("Trang 5").assertDoesNotExist()
        compose.onNodeWithTag("clock-time").assertIsDisplayed()
        compose.onNodeWithTag("phone-battery").assertIsDisplayed()
        compose.onNodeWithText("Mở Notepad").assertDoesNotExist()
        compose.onNodeWithTag("month-calendar").assertDoesNotExist()
        val today = LocalDate.now()
        compose.onNodeWithText(vietnameseWeekday(today), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("${today.dayOfMonth} tháng ${today.monthValue}, ${today.year}", useUnmergedTree = true).assertIsDisplayed()
        val connect = compose.onNodeWithTag("connect-usb").fetchSemanticsNode().boundsInRoot
        android.util.Log.i("UsbDeckLive", "CONNECT_POINT:${connect.center.x.toInt()},${connect.center.y.toInt()}")
        compose.onNodeWithTag("media-panel").assertIsDisplayed()
        compose.onNodeWithTag("brightness-slider").assertIsDisplayed()
        val indicators = compose.onNodeWithTag("page-indicators").fetchSemanticsNode().boundsInRoot
        for (tag in listOf("device-zone", "clock-card", "media-panel", "mixer-zone", "volume-panel", "brightness-panel")) {
            val bounds = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.bottom <= indicators.top)
        }

        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.96f), Offset(width * 0.15f, height * 0.96f), 350)
        }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.96f), Offset(width * 0.15f, height * 0.96f), 350)
        }
        compose.onNodeWithContentDescription("Trang 3").assertIsSelected() // Independent music page.
        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.85f, height * 0.96f), Offset(width * 0.15f, height * 0.96f), 350)
        }
        compose.onNodeWithContentDescription("Trang 4").assertIsSelected()
        compose.onNodeWithTag("metric-card:CPU").assertIsDisplayed()
        clickDescription("Trang 3")
        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.15f, height * 0.96f), Offset(width * 0.85f, height * 0.96f), 350)
        }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        clickDescription("Trang 1")
        compose.onNodeWithTag("media-panel").assertIsDisplayed()
        clickDescription("Trang 2")
        clickDescription("Trang 1")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("media-panel").assertIsDisplayed()
    }
}
