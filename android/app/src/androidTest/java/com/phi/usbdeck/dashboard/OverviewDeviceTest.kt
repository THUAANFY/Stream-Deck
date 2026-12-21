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

    @Test fun threeZonesKeepLongMediaFullPercentUnsupportedDisplayAndLostUsbInsideBoard() {
        val longTitle = "Tiêu đề video tiếng Việt rất dài để kiểm tra vùng media không làm các thanh điều khiển thay đổi vị trí ".repeat(4)
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED,
            volume = ComputerVolume(0, false, 1), brightness = ComputerBrightness(true, 0, "Màn hình chính", null, 1),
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
        val cardTags = listOf("device-zone", "media-panel", "mixer-zone", "clock-card", "volume-panel", "brightness-panel")
        val originalCards = cardTags.associateWith { compose.onNodeWithTag(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        val device = originalCards.getValue("device-zone")
        val mediaCard = originalCards.getValue("media-panel")
        val mixer = originalCards.getValue("mixer-zone")
        assertTrue(device.right < mediaCard.left && mediaCard.right < mixer.left)
        for (zone in listOf(mediaCard, mixer)) {
            assertEquals(device.top.value, zone.top.value, 0.6f)
            assertEquals(device.bottom.value, zone.bottom.value, 0.6f)
        }
        assertTrue((mediaCard.right - mediaCard.left) > (device.right - device.left) && (mediaCard.right - mediaCard.left) > (mixer.right - mixer.left))
        val battery = compose.onNodeWithTag("phone-battery").getUnclippedBoundsInRoot()
        val usb = compose.onNodeWithTag("overview-usb").getUnclippedBoundsInRoot()
        assertTrue(originalCards.getValue("clock-card").bottom < battery.top && battery.bottom < usb.top)
        val dateBounds = compose.onNodeWithTag("clock-date").getUnclippedBoundsInRoot()
        val clockBounds = originalCards.getValue("clock-card")
        val timeBounds = compose.onNodeWithTag("clock-time").getUnclippedBoundsInRoot()
        assertEquals(clockBounds.left.value, timeBounds.left.value, 0.6f)
        assertEquals(battery.left.value, usb.left.value, 0.6f)
        assertEquals(clockBounds.left.value, dateBounds.left.value, 0.6f)
        assertEquals(clockBounds.left.value, battery.left.value, 0.6f)
        assertTrue(dateBounds.top > timeBounds.bottom && dateBounds.bottom <= clockBounds.bottom)
        assertTrue((battery.top - clockBounds.bottom).value >= 8f)
        assertTrue((usb.top - battery.bottom).value in 4f..7f)
        val shortcuts = compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot()
        assertEquals(shortcuts.bottom.value, usb.bottom.value, 1f)
        val batteryBar = compose.onNodeWithTag("battery-level").getUnclippedBoundsInRoot()
        assertEquals(battery.left, batteryBar.left)
        assertEquals(battery.right, batteryBar.right)
        assertTrue(batteryBar.bottom < usb.top)
        val volumeCard = originalCards.getValue("volume-panel")
        val brightnessCard = originalCards.getValue("brightness-panel")
        assertTrue(volumeCard.right < brightnessCard.left)
        assertEquals((volumeCard.right - volumeCard.left).value, (brightnessCard.right - brightnessCard.left).value, 0.6f)
        assertEquals(volumeCard.top.value, brightnessCard.top.value, 0.6f)
        assertEquals(volumeCard.bottom.value, brightnessCard.bottom.value, 0.6f)
        val volumeTrack = compose.onNodeWithTag("volume-slider").getUnclippedBoundsInRoot()
        val brightnessTrack = compose.onNodeWithTag("brightness-slider").getUnclippedBoundsInRoot()
        assertEquals(volumeTrack.top.value, brightnessTrack.top.value, 0.6f)
        assertEquals(volumeTrack.bottom.value, brightnessTrack.bottom.value, 0.6f)
        val mediaControls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val mediaTitle = compose.onNodeWithTag("media-title").getUnclippedBoundsInRoot()
        assertTrue(mediaTitle.bottom <= mediaControls.top)
        val media = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        val percent = compose.onNodeWithTag("volume-percent").getUnclippedBoundsInRoot()
        val slider = compose.onNodeWithTag("brightness-slider").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("volume-percent").onChild().assertTextEquals("0%")
        compose.onNodeWithTag("brightness-percent").onChild().assertTextEquals("0%")
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("media-title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0)) // The existing title uses marquee, not ellipsis.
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
        for ((tag, bounds) in originalCards) assertEquals(bounds, compose.onNodeWithTag(tag).getUnclippedBoundsInRoot())
        compose.onNodeWithTag("month-calendar").assertDoesNotExist()
    }

    @Test fun dayChangeAndBothPagesKeepTheirFontsAndQuickGrid() {
        val now = mutableStateOf(ZonedDateTime.parse("2026-12-13T09:05:00+07:00[Asia/Ho_Chi_Minh]"))
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize().padding(24.dp)) {
                    ClockStrip(now.value, Modifier.size(220.dp, 112.dp))
                }
            }
        }
        fun layoutFor(tag: String): TextLayoutResult {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithTag(tag, useUnmergedTree = true).onChild()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single()
        }
        compose.onNodeWithTag("clock-readout", useUnmergedTree = true).onChild().assertTextEquals("09:05")
        compose.onNodeWithTag("clock-time").assertContentDescriptionEquals("9 giờ 05 phút")
        compose.onNodeWithText("Chủ Nhật", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("13 tháng 12, 2026", useUnmergedTree = true).assertIsDisplayed()
        val time = layoutFor("clock-readout")
        assertEquals(DeckFonts.Heading, time.layoutInput.style.fontFamily)
        assertTrue("Numeric font: ${time.layoutInput.style.fontSize}", time.layoutInput.style.fontSize.value in 44f..56f)
        assertEquals(DeckStyle.Text, time.layoutInput.style.color)
        for (tag in listOf("clock-weekday", "clock-date")) {
            val layout = layoutFor(tag)
            assertEquals(DeckFonts.Content, layout.layoutInput.style.fontFamily)
            assertFalse(layout.hasVisualOverflow)
        }
        val panel = compose.onNodeWithTag("clock-panel").getUnclippedBoundsInRoot()
        val timeBounds = compose.onNodeWithTag("clock-time").getUnclippedBoundsInRoot()
        val weekday = compose.onNodeWithTag("clock-weekday").getUnclippedBoundsInRoot()
        val date = compose.onNodeWithTag("clock-date").getUnclippedBoundsInRoot()
        assertEquals(panel.left, weekday.left)
        assertEquals(weekday.left, timeBounds.left)
        assertEquals(timeBounds.left, date.left)
        assertTrue(weekday.bottom < timeBounds.top && timeBounds.bottom < date.top && date.bottom <= panel.bottom)
        for (tag in listOf("clock-date-divider", "clock-decoration", "clock-arc", "clock-hour", "clock-minute")) {
            compose.onNodeWithTag(tag).assertDoesNotExist()
        }
        for ((hour, minute) in listOf(23 to 59, 0 to 0)) {
            compose.runOnIdle { now.value = now.value.withHour(hour).withMinute(minute) }
            compose.onNodeWithTag("clock-readout", useUnmergedTree = true).onChild()
                .assertTextEquals("%02d:%02d".format(hour, minute))
            assertFalse(layoutFor("clock-readout").hasVisualOverflow)
            assertEquals(time.layoutInput.style.fontSize, layoutFor("clock-readout").layoutInput.style.fontSize)
        }
        for (day in listOf(3, 20)) {
            compose.runOnIdle { now.value = now.value.withDayOfMonth(day) }
            compose.onNodeWithText("$day tháng 12, 2026", useUnmergedTree = true).assertIsDisplayed()
            assertFalse(layoutFor("clock-date").hasVisualOverflow)
        }
        compose.runOnIdle { now.value = now.value.plusMonths(1) }
        compose.onNodeWithText("20 tháng 1, 2027", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(date, compose.onNodeWithTag("clock-date").getUnclippedBoundsInRoot())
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
        compose.onNodeWithContentDescription("Trang 4").assertExists()
        compose.onNodeWithContentDescription("Trang 5").assertDoesNotExist()
    }

    @Test fun compactBatteryUsbCardFitsFullBatteryAndReconnectWithoutChangingPositions() {
        val battery = mutableStateOf(PhoneBattery(9, ChargingState.PLUGGED))
        val usb = mutableStateOf(UsbUiState(connection = UsbConnectionState.LOST))
        var connected = false
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize()) {
                    OverviewCard(Modifier.size(150.dp, 112.dp), 4.dp) {
                        BatteryStrip(battery.value, Modifier.weight(1f).fillMaxWidth())
                        androidx.compose.material3.HorizontalDivider(color = DeckStyle.Border)
                        UsbStatus(usb.value, { connected = true }, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
        val percent = compose.onNodeWithTag("battery-percent").getUnclippedBoundsInRoot()
        val usbBounds = compose.onNodeWithTag("overview-usb").getUnclippedBoundsInRoot()
        compose.runOnIdle { battery.value = battery.value.copy(percent = 100) }
        compose.onNodeWithTag("battery-percent").onChild().assertTextEquals("100%")
        compose.onNodeWithText("Đã cắm nguồn", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(percent, compose.onNodeWithTag("battery-percent").getUnclippedBoundsInRoot())
        val track = compose.onNodeWithTag("battery-level").getUnclippedBoundsInRoot()
        assertEquals(track, compose.onNodeWithTag("battery-fill").getUnclippedBoundsInRoot())
        compose.runOnIdle { battery.value = PhoneBattery(0, ChargingState.NOT_CHARGING) }
        compose.onNodeWithTag("battery-percent").onChild().assertTextEquals("0%")
        compose.onNodeWithTag("battery-fill").assertDoesNotExist()
        compose.runOnIdle { battery.value = PhoneBattery() }
        compose.onNodeWithTag("battery-percent").onChild().assertTextEquals("—")
        compose.onNodeWithTag("battery-fill").assertDoesNotExist()
        assertEquals(track, compose.onNodeWithTag("battery-level").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("connect-usb").performClick()
        compose.runOnIdle { assertTrue(connected); usb.value = usb.value.copy(connection = UsbConnectionState.CONNECTED) }
        assertEquals(usbBounds, compose.onNodeWithTag("overview-usb").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("connect-usb").assertDoesNotExist()
    }
}
