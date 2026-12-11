package com.phi.usbdeck.dashboard

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.MainActivity
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbDeckClient
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in: uses the real primary display and restores its initial brightness. */
@RunWith(AndroidJUnit4::class)
class SystemControlsLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun brightnessMediaAndQuickLayoutSurviveReconnectOverUsb() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.brightness != null && client.state.media != null }
        assertNull(client.state.brightnessError)
        assertNull(client.state.mediaError)
        val initial = client.state.brightness!!.level
        if (client.state.brightness!!.supported && initial != null) {
            val target = if (initial >= 50) initial - 5 else initial + 5
            try {
                compose.onNodeWithTag("brightness-slider").performSemanticsAction(SemanticsActions.SetProgress) { it(target.toFloat()) }
                compose.runOnIdle { client.finishBrightnessChange() }
                compose.waitUntil(12000) { !client.state.draggingBrightness && !client.state.settlingBrightness && client.state.brightness?.level != initial }
                assertNull(client.state.brightnessMessage)
                assertTrue(client.state.brightness!!.level!! in 0..100)
            } finally {
                compose.runOnIdle { client.changeBrightness(initial); client.finishBrightnessChange() }
                compose.waitUntil(12000) { client.state.brightness?.level == initial && !client.state.settlingBrightness }
            }
        } else compose.onNodeWithTag("brightness-slider").assertIsNotEnabled()
        compose.onNodeWithTag("media-panel").assertIsDisplayed()
        val ids = client.state.buttons.map { it.id }
        compose.runOnIdle { client.disconnectForBackground() }
        compose.onNodeWithTag("brightness-slider").assertIsNotEnabled()
        compose.onNodeWithTag("volume-slider").assertIsNotEnabled()
        assertEquals(ids, client.state.buttons.map { it.id })
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.brightness != null && client.state.media != null }
        assertEquals(ids, client.state.buttons.map { it.id })
        if (initial != null) assertEquals(initial, client.state.brightness?.level)
        compose.onNodeWithContentDescription("Trang 2").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("quick-grid").assertIsDisplayed()
        val visible = minOf(ids.size, 24)
        if (visible < 24) compose.onNodeWithTag("quick-placeholder:23").assertIsDisplayed()
        if (visible > 0) compose.onNodeWithTag("quick-button:${ids.first()}").assertIsDisplayed()
    }

    @Test fun mediaPlaybackEventsUpdateOnPhone() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("liveUsb") == "true" && arguments.getString("mediaToken") != null)
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.media != null }
        assumeTrue("Requires a currently playing Windows media session", client.state.media?.playback == "playing")
        android.util.Log.i("UsbDeckLive", "MEDIA_PULSE_READY:${arguments.getString("mediaToken")}")
        compose.waitUntil(15000) { client.state.media?.playback == "paused" }
        compose.onNodeWithTag("media-source").onChild().assertTextContains("Tạm dừng", substring = true)
        compose.waitUntil(15000) { client.state.media?.playback == "playing" }
        compose.onNodeWithTag("media-source").onChild().assertTextContains("Đang phát", substring = true)
    }
}
