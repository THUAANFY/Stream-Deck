package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.ComputerVolume
import com.phi.usbdeck.ComputerBrightness
import com.phi.usbdeck.ComputerMedia
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.controls.QuickButton
import com.phi.usbdeck.ui.theme.DeckFonts
import com.phi.usbdeck.ui.theme.DeckStyle
import com.phi.usbdeck.ui.theme.USBDeckTheme
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverviewDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }

    @Test fun twoRegionsLongMediaFullPercentUnsupportedDisplayAndLostUsbStayInsidePage() {
        val longTitle = "Tiêu đề video tiếng Việt rất dài để kiểm tra vùng media không làm các thanh điều khiển thay đổi vị trí ".repeat(4)
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED,
            volume = ComputerVolume(9, false, 1), brightness = ComputerBrightness(true, 9, "Màn hình chính", null, 1),
            media = ComputerMedia(true, longTitle, "Kênh thử", "Google Chrome", "playing", 1)))
        var reconnect = false
        compose.setContent {
            USBDeckTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                    DashboardScreen(state.value, { reconnect = true }, {}, {}, {}, {}, Modifier.size(640.dp, 240.dp))
                }
            }
        }
        val left = compose.onNodeWithTag("clock-media-panel").getUnclippedBoundsInRoot()
        val right = compose.onNodeWithTag("system-panel").getUnclippedBoundsInRoot()
        assertTrue(left.right < right.left)
        assertEquals(left.top.value, right.top.value, 0.6f)
        assertEquals(left.bottom.value, right.bottom.value, 0.6f)
        assertTrue(left.right - left.left > right.right - right.left)
        val volume = compose.onNodeWithTag("volume-panel").getUnclippedBoundsInRoot()
        val brightness = compose.onNodeWithTag("brightness-panel").getUnclippedBoundsInRoot()
        assertTrue(volume.bottom < brightness.top)
        val media = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        val percent = compose.onNodeWithTag("volume-percent").getUnclippedBoundsInRoot()
        val slider = compose.onNodeWithTag("brightness-slider").getUnclippedBoundsInRoot()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("media-title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.single().lineCount <= 2)
        assertTrue(layouts.single().isLineEllipsized(layouts.single().lineCount - 1))
        compose.runOnIdle { state.value = state.value.copy(volume = ComputerVolume(100, false, 2),
            brightness = ComputerBrightness(true, 100, "Màn hình chính", null, 2)) }
        compose.onNodeWithTag("volume-percent").onChild().assertTextEquals("100%")
        compose.onNodeWithTag("brightness-percent").onChild().assertTextEquals("100%")
        assertEquals(percent, compose.onNodeWithTag("volume-percent").getUnclippedBoundsInRoot())
        assertEquals(slider, compose.onNodeWithTag("brightness-slider").getUnclippedBoundsInRoot())
        compose.runOnIdle { state.value = state.value.copy(brightness = ComputerBrightness(false, null, "Màn hình thử", "Màn hình này không hỗ trợ chỉnh độ sáng", 3),
            media = ComputerMedia(false, "", "", "", "unknown", 3)) }
        compose.onNodeWithText("Màn hình này không hỗ trợ chỉnh độ sáng", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("brightness-slider").assertIsNotEnabled()
        compose.onNodeWithText("Chưa có nội dung đang phát").assertIsDisplayed()
        assertEquals(media, compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot())
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST) }
        compose.onNodeWithTag("volume-slider").assertIsNotEnabled()
        compose.onNodeWithTag("connect-usb").performClick()
        compose.runOnIdle { assertTrue(reconnect) }
        val page = compose.onNodeWithTag("overview-page").getUnclippedBoundsInRoot()
        val dots = compose.onNodeWithTag("page-indicators").getUnclippedBoundsInRoot()
        for (tag in listOf("clock-panel", "media-panel", "volume-panel", "brightness-panel", "phone-battery", "overview-usb")) {
            val bounds = compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag: $bounds", bounds.left >= page.left && bounds.right <= page.right && bounds.top >= page.top && bounds.bottom <= dots.top)
        }
        compose.onNodeWithTag("month-calendar").assertDoesNotExist()
    }

    @Test fun dayChangeAndBothPagesKeepTheirFontsAndQuickGrid() {
        val now = mutableStateOf(ZonedDateTime.parse("2026-12-11T23:59:00+07:00[Asia/Ho_Chi_Minh]"))
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize().padding(24.dp)) {
                    ClockStrip(now.value, Modifier.size(320.dp, 100.dp))
                }
            }
        }
        compose.onNodeWithText("Thứ Sáu, 11 tháng 12 năm 2026", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { now.value = now.value.plusMinutes(1) }
        compose.onNodeWithText("Thứ Bảy, 12 tháng 12 năm 2026", useUnmergedTree = true).assertIsDisplayed()
        val hour = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("00:00", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(hour) }
        assertEquals(DeckFonts.Content, hour.single().layoutInput.style.fontFamily)
    }

    @Test fun bothPagesUseSharedGreenPaletteAndQuickControlsRetainTheirFonts() {
        compose.setContent {
            USBDeckTheme {
                DashboardScreen(UsbUiState(connection = UsbConnectionState.CONNECTED,
                    volume = ComputerVolume(100, false, 1), buttons = listOf(QuickButton("one", "Phím thử", "app", 0))),
                    {}, {}, {}, {}, {}, Modifier.size(640.dp, 280.dp))
            }
        }
        compose.onNodeWithTag("month-calendar").assertDoesNotExist()
        compose.onNodeWithContentDescription("Trang 2").performClick()
        compose.onNodeWithTag("quick-button:one").assertIsDisplayed()
        val label = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Phím thử", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(label) }
        assertEquals(DeckStyle.Text, label.single().layoutInput.style.color)
        assertEquals(DeckFonts.Content, label.single().layoutInput.style.fontFamily)
        compose.onNodeWithTag("quick-placeholder:23").assertIsDisplayed()
        compose.onNodeWithContentDescription("Trang 3").assertDoesNotExist()
    }
}
