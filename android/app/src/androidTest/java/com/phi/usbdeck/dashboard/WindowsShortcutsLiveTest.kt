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

/** Opt-in. A Windows harness focuses test windows and verifies each actual key combination. */
@RunWith(AndroidJUnit4::class)
class WindowsShortcutsLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun phoneButtonsUseTheFixedWindowsActions() {
        val token = InstrumentationRegistry.getArguments().getString("shortcutToken")
        assumeTrue(token != null)
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        val point = compose.onNodeWithTag("connect-usb").fetchSemanticsNode().boundsInRoot.center
        android.util.Log.i("UsbDeckShortcutLive", "CONNECT_POINT:${point.x.toInt()},${point.y.toInt()}")
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED }
        for (action in WindowsShortcut.entries) {
            val node = compose.onNodeWithTag("shortcut:${action.actionId}").assertIsDisplayed().assertIsEnabled()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue((bounds.right - bounds.left).value >= 44f)
            android.util.Log.i("UsbDeckShortcutLive", "READY:$token:${action.actionId}")
            Thread.sleep(2000) // Give the external verifier time to focus its test window.
            node.performClick()
            compose.waitUntil(10000) { client.state.pendingShortcutIds.isEmpty() }
            assertNull(client.state.shortcutMessage)
            android.util.Log.i("UsbDeckShortcutLive", "DONE:$token:${action.actionId}")
        }
    }
}
