package com.phi.usbdeck.dashboard

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceControlsLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun micReadsTogglesRestoresAndReconnects() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        compose.mainClock.autoAdvance = false
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(compose.activity) as UsbDeckClient
        }
        fun waitFor(predicate: () -> Boolean) = compose.waitUntil(15000) {
            compose.mainClock.advanceTimeBy(32); predicate()
        }
        fun connect() {
            compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
            waitFor { client.state.connection == UsbConnectionState.CONNECTED && client.state.microphone?.available == true && client.state.volume != null }
        }
        connect()
        val original = requireNotNull(client.state.microphone?.muted)
        val speaker = client.state.volume?.muted
        val controls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val footer = compose.onNodeWithTag("device-controls").getUnclippedBoundsInRoot()
        try {
            compose.onNodeWithTag("device:toggle_camera").assertDoesNotExist()
            repeat(2) { index ->
                compose.onNodeWithTag("device:toggle_microphone").assertIsEnabled()
                    .performSemanticsAction(SemanticsActions.OnClick) { it() }
                waitFor { client.state.pendingDeviceActions.isEmpty() && client.state.microphone?.muted == if (index == 0) !original else original }
                assertNull(client.state.deviceMessage)
                assertEquals(speaker, client.state.volume?.muted)
            }
            compose.runOnIdle { client.disconnectForBackground() }
            compose.mainClock.advanceTimeBy(32)
            compose.onNodeWithTag("device:toggle_microphone").assertIsNotEnabled()
            compose.onNodeWithTag("device:toggle_camera").assertDoesNotExist()
            assertEquals(footer, compose.onNodeWithTag("device-controls").getUnclippedBoundsInRoot())
            connect()
            assertEquals(original, client.state.microphone?.muted)
            assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
            android.util.Log.i("UsbDeckDevices", "DEVICE_USB_PASS toggled=true restored=true speakerIndependent=true reconnect=true")
        } finally {
            if (client.state.connection == UsbConnectionState.CONNECTED && client.state.microphone?.muted != original) {
                waitFor { client.state.pendingDeviceActions.isEmpty() }
                compose.runOnIdle { client.runDeviceAction("toggle_microphone") }
                waitFor { client.state.microphone?.muted == original }
            }
        }
    }

}
