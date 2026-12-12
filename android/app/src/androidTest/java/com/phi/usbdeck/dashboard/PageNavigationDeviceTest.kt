package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageNavigationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun selectionTracksSlowDragReversalCancellationFastSwipeAndTabTaps() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        compose.setContent {
            USBDeckTheme {
                val pager = rememberPagerState(pageCount = { 2 })
                Column(Modifier.size(640.dp, 240.dp)) {
                    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("test-pager")) {
                        Box(Modifier.fillMaxSize())
                    }
                    DeckPageNavigation(pager, enabled = true, compact = true,
                        modifier = Modifier.fillMaxWidth().height(28.dp))
                }
            }
        }
        compose.onNodeWithText("Tổng quan").assertIsDisplayed()
        compose.onNodeWithText("Điều khiển nhanh").assertIsDisplayed()
        val firstTab = compose.onNodeWithTag("page-tab:0").getUnclippedBoundsInRoot()
        val secondTab = compose.onNodeWithTag("page-tab:1").getUnclippedBoundsInRoot()
        assertEquals(firstTab.right - firstTab.left, secondTab.right - secondTab.left)
        val start = compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("test-pager").performTouchInput {
            down(Offset(width * 0.85f, height * 0.5f))
            moveTo(Offset(width * 0.65f, height * 0.5f), 800)
        }
        val partial = compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot()
        assertTrue(partial.left > start.left && partial.left < secondTab.left)
        compose.onNodeWithTag("test-pager").performTouchInput { moveTo(Offset(width * 0.50f, height * 0.5f), 800) }
        val further = compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot()
        assertTrue(further.left > partial.left)
        compose.onNodeWithTag("test-pager").performTouchInput {
            moveTo(Offset(width * 0.75f, height * 0.5f), 800)
        }
        val reversed = compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot()
        assertTrue(reversed.left < partial.left)
        compose.onNodeWithTag("test-pager").performTouchInput { advanceEventTime(500); up() }
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        assertEquals(start, compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("test-pager").performTouchInput {
            swipe(Offset(width * 0.9f, height * 0.5f), Offset(width * 0.1f, height * 0.5f), 150)
        }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        val end = compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot()
        assertEquals((firstTab.right - firstTab.left).value, (end.left - start.left).value, 0.5f)
        repeat(4) { index ->
            val page = index % 2
            compose.onNodeWithTag("page-tab:$page").performTouchInput { click(Offset(width * 0.15f, height * 0.5f)) }
            compose.onNodeWithContentDescription("Trang ${page + 1}").assertIsSelected()
        }
        assertEquals(end, compose.onNodeWithTag("page-selection").getUnclippedBoundsInRoot())
    }
}
