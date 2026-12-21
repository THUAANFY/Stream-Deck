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

/** Opt-in real GSMTC artwork; no generated image fixtures or screen captures. */
@RunWith(AndroidJUnit4::class)
class MediaThumbnailLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun currentWindowsArtworkReachesTheHeadingAfterUsbConnectAndReconnect() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        compose.mainClock.autoAdvance = false
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(compose.activity) as UsbDeckClient
        }
        fun connect() {
            compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitUntil(15000) {
                compose.mainClock.advanceTimeBy(32)
                client.state.connection == UsbConnectionState.CONNECTED && client.state.media?.thumbnail != null
            }
            compose.waitUntil(5000) {
                compose.mainClock.advanceTimeBy(32)
                compose.onAllNodesWithTag("media-thumbnail").fetchSemanticsNodes().size == 1
            }
        }
        val controls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val shortcuts = compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot()
        connect()
        compose.onNodeWithTag("media-thumbnail").assertIsDisplayed()
        assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
        assertEquals(shortcuts, compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot())
        val media = client.state.media!!
        val bitmap = kotlinx.coroutines.runBlocking { MediaArtworkCache.load(media.thumbnail) }
        assertNotNull(bitmap)
        val bounds = compose.onNodeWithTag("media-thumbnail").getUnclippedBoundsInRoot()
        android.util.Log.i("UsbDeckMediaThumbnail", "ARTWORK_PIXELS bitmap=${bitmap?.width}x${bitmap?.height} displayDp=${bounds.right - bounds.left}x${bounds.bottom - bounds.top} density=${compose.activity.resources.displayMetrics.density}")
        compose.onNodeWithTag("media-title").assertTextEquals(media.title)
        assertTrue(isMediaArtworkData(media.thumbnail!!))
        compose.runOnIdle { client.disconnectForBackground() }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("media-thumbnail").assertDoesNotExist()
        connect()
        compose.onNodeWithTag("media-thumbnail").assertIsDisplayed()
        android.util.Log.i("UsbDeckMediaThumbnail", "THUMBNAIL_USB_PASS source=${client.state.media?.source} chars=${client.state.media?.thumbnail?.length} reconnect=true controlsStable=true")
    }
}
