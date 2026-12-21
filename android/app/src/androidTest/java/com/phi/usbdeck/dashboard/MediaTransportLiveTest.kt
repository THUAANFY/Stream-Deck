package com.phi.usbdeck.dashboard

import androidx.compose.ui.semantics.SemanticsActions
import android.os.SystemClock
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

/** Opt-in: controls the displayed real Windows session, then restores its initial playback. */
@RunWith(AndroidJUnit4::class)
class MediaTransportLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun mediaTitleChangesWithoutReconnectKeepControlRowsFixed() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveUsb") == "true" && args.getString("liveMetadata") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED &&
            client.state.media?.status == "ready" && client.state.media?.title?.isNotBlank() == true }
        val title = client.state.media!!.title
        val controls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val shortcuts = compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot()
        assertTrue(controls.bottom < shortcuts.top)
        android.util.Log.i("UsbDeckLive", "MEDIA_METADATA_READY: $title")
        compose.waitUntil(180000) { client.state.media?.status == "ready" &&
            client.state.media?.title?.let { it.isNotBlank() && it != title } == true }
        val updated = client.state.media!!
        compose.onNodeWithTag("media-title").assertIsDisplayed().assertTextEquals(updated.title)
        assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
        assertEquals(shortcuts, compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot())
        assertNull(client.state.mediaError)
        android.util.Log.i("UsbDeckLive", "MEDIA_METADATA_UPDATED: ${updated.source}; ${updated.playback}; ${updated.title}")
    }

    @Test fun phonePlayPauseControlsTheDisplayedSessionAndUnsupportedSkipButtonsStayDisabled() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        compose.mainClock.autoAdvance = false
        fun awaitMedia(timeout: Long = 12000, condition: () -> Boolean) {
            compose.waitUntil(timeout) { compose.mainClock.advanceTimeBy(32); condition() }
            compose.mainClock.advanceTimeBy(32)
        }
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitMedia() { client.state.connection == UsbConnectionState.CONNECTED && client.state.media?.status?.let { it != "loading" } == true }
        val initial = client.state.media!!
        if (initial.hasSession && initial.title.isNotBlank()) compose.onNodeWithTag("media-title").assertTextEquals(initial.title)
        android.util.Log.i("UsbDeckLive", "MEDIA_INITIAL: ${initial.source}; ${initial.playback}; ${initial.title}")
        val action = if (initial.playback == "playing") "pause" else "play"
        val target = if (action == "pause") "paused" else "playing"
        val restore = if (initial.playback == "playing") "play" else "pause"
        assumeTrue("Needs a real session supporting play and pause", initial.hasSession && initial.supports(action))
        if (!initial.canNext) compose.onNodeWithTag("media-next").assertIsNotEnabled()
        if (!initial.canPrevious) compose.onNodeWithTag("media-previous").assertIsNotEnabled()
        try {
            val started = SystemClock.elapsedRealtime()
            // Use the real pointer path: a successful semantic callback alone cannot detect overlap.
            compose.onNodeWithTag("media-play-pause").assertIsDisplayed().performTouchInput { click() }
            compose.mainClock.advanceTimeBy(32)
            compose.onNodeWithContentDescription(if (target == "paused") "Phát" else "Tạm dừng").assertIsDisplayed()
            android.util.Log.i("UsbDeckLive", "MEDIA_ICON_IMMEDIATE: $action=${SystemClock.elapsedRealtime() - started}ms")
            awaitMedia() { client.state.media?.playback == target && "play_pause" !in client.state.pendingMediaControls }
            val elapsed = SystemClock.elapsedRealtime() - started
            android.util.Log.i("UsbDeckLive", "MEDIA_LATENCY: $action=${elapsed}ms")
            assertEquals(initial.source, client.state.media?.source)
            assertEquals(initial.title, client.state.media?.title)
            assertNull(client.state.mediaError)
            assertNull(client.state.mediaMessage)
            compose.onNodeWithContentDescription(if (target == "paused") "Phát" else "Tạm dừng").assertIsEnabled()
            val settled = SystemClock.elapsedRealtime() + 8500
            while (SystemClock.elapsedRealtime() < settled) {
                Thread.sleep(40)
                compose.mainClock.advanceTimeBy(32)
                compose.runOnIdle {
                    assertNull(client.state.mediaMessage)
                    assertTrue(client.state.pendingMediaControls.isEmpty())
                    assertEquals(target, client.state.media?.playback)
                }
            }
        } finally {
            val current = client.state.media
            if (current?.source == initial.source && current.playback != initial.playback && current.supports(restore)) {
                val started = SystemClock.elapsedRealtime()
                compose.runOnIdle { client.runMediaAction(current.sessionId!!, restore) }
                awaitMedia() { client.state.media?.playback == initial.playback && "play_pause" !in client.state.pendingMediaControls }
                val elapsed = SystemClock.elapsedRealtime() - started
                android.util.Log.i("UsbDeckLive", "MEDIA_LATENCY: $restore=${elapsed}ms")
            }
        }
        compose.runOnIdle { client.disconnectForBackground() }
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        awaitMedia() { client.state.connection == UsbConnectionState.CONNECTED && client.state.media?.status?.let { it != "loading" } == true }
        val fresh = client.state.media!!
        assertNull(client.state.mediaError)
        if (fresh.hasSession && fresh.title.isNotBlank()) compose.onNodeWithTag("media-title").assertTextEquals(fresh.title)
        android.util.Log.i("UsbDeckLive", "MEDIA_RECONNECT: ${fresh.source}; ${fresh.playback}; ${fresh.title}")
    }

    @Test fun phoneNextAndPreviousUseTheAdvertisedSessionCapabilities() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("liveUsb") == "true" && args.getString("liveSkips") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.media?.status?.let { it != "loading" } == true }
        val initial = client.state.media!!
        assumeTrue("Requires a real player advertising both skip controls", initial.hasSession && initial.canNext && initial.canPrevious)
        compose.onNodeWithTag("media-next").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(15000) { "next" !in client.state.pendingMediaControls && (client.state.mediaMessage != null ||
            (client.state.media?.hasSession == true && client.state.media?.status == "ready" &&
                client.state.media?.title?.isNotBlank() == true && client.state.media?.title != initial.title)) }
        assertNull(client.state.mediaMessage)
        assertNull(client.state.mediaError)
        val next = client.state.media!!
        compose.onNodeWithTag("media-title").assertTextEquals(next.title)
        android.util.Log.i("UsbDeckLive", "MEDIA_NEXT: ${next.title}")
        if (next.canPrevious) {
            compose.onNodeWithTag("media-previous").performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitUntil(12000) { "previous" !in client.state.pendingMediaControls }
            assertNull(client.state.mediaMessage)
            assertNull(client.state.mediaError)
            compose.waitForIdle()
            android.util.Log.i("UsbDeckLive", "MEDIA_PREVIOUS: ${client.state.media?.title}")
        }
    }
}
