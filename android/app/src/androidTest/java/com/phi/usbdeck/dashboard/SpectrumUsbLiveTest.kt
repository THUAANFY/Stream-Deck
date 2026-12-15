package com.phi.usbdeck.dashboard

import android.content.Intent
import android.content.ComponentName
import android.os.SystemClock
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
class SpectrumUsbLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun realLoopbackFollowsPlaybackAndStopsOnTabsHomeAndReconnects() {
        assumeTrue("Requires liveUsb=true, Windows app and audible media", InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle { client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(compose.activity) as UsbDeckClient }
        // Live sound can animate indefinitely. Drive the test clock explicitly for pager moves.
        compose.mainClock.autoAdvance = false
        fun click(tag: String) {
            compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.mainClock.advanceTimeBy(650)
        }
        fun liveSignal() = client.spectrum.frame.bands.any { it > 0.01f } && SystemClock.elapsedRealtime() - client.spectrum.frame.receivedAt < 500
        click("connect-usb")
        compose.waitUntil(15000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.media?.hasSession == true }
        val originalSession = client.state.media!!.sessionId!!
        val restorePaused = client.state.media?.playback == "paused"
        if (restorePaused) compose.runOnIdle { client.runMediaAction(originalSession, "play") }
        try {
        compose.waitUntil(15000) { liveSignal() }
        val quick = client.state.buttons
        val music = client.state.music
        val first = client.spectrum.frame.receivedAt
        compose.waitUntil(5000) { client.spectrum.frame.receivedAt > first }
        compose.waitUntil(5000) { client.state.volume != null }
        val originalVolume = client.state.volume!!.level
        val changedVolume = if (originalVolume >= 5) originalVolume - 5 else originalVolume + 5
        try {
            val beforeVolume = client.spectrum.frame.receivedAt
            compose.runOnIdle { client.changeVolume(changedVolume); client.finishVolumeChange() }
            compose.waitUntil(5000) { client.state.volume?.level == changedVolume }
            compose.waitUntil(5000) { liveSignal() && client.spectrum.frame.receivedAt > beforeVolume }
            android.util.Log.i("UsbDeckSpectrumLive", "VOLUME_WITH_SPECTRUM_PASS")
        } finally {
            compose.runOnIdle { client.changeVolume(originalVolume); client.finishVolumeChange() }
            compose.waitUntil(5000) { client.state.volume?.level == originalVolume }
        }
        val clock = compose.onNodeWithTag("clock-card").getUnclippedBoundsInRoot()
        val spectrum = compose.onNodeWithTag("audio-spectrum").getUnclippedBoundsInRoot()
        val battery = compose.onNodeWithTag("phone-battery").getUnclippedBoundsInRoot()
        assertTrue(spectrum.top >= clock.bottom && spectrum.bottom <= battery.top)
        for (page in listOf(1, 2)) {
            click("page-tab:$page")
            compose.waitUntil(5000) { client.spectrum.frame.receivedAt == 0L }
            Thread.sleep(300)
            assertEquals(0L, client.spectrum.frame.receivedAt)
            click("page-tab:0")
            compose.waitUntil(10000) { liveSignal() }
        }
        compose.waitUntil(10000) { client.state.media?.hasSession == true && client.state.media?.canPause == true }
        val session = client.state.media!!.sessionId!!
        try {
            compose.runOnIdle { client.runMediaAction(session, "pause") }
            compose.waitUntil(10000) { client.state.media?.playback == "paused" }
            compose.waitUntil(6000) { client.spectrum.frame.bands.all { it <= 0.002f } }
            android.util.Log.i("UsbDeckSpectrumLive", "PAUSE_QUIET_PASS")
        } finally {
            compose.runOnIdle { if (client.state.media?.sessionId == session && client.state.media?.canPlay == true) client.runMediaAction(session, "play") }
        }
        compose.waitUntil(10000) { liveSignal() && client.state.media?.playback == "playing" }
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent 3").close()
        compose.waitUntil(10000) { client.state.connection == UsbConnectionState.LOST && client.spectrum.frame.receivedAt == 0L }
        val intent = Intent.makeMainActivity(ComponentName(compose.activity, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        InstrumentationRegistry.getInstrumentation().targetContext.startActivity(intent)
        compose.waitUntil(15000) {
            compose.mainClock.advanceTimeBy(32)
            compose.activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        click("connect-usb")
        compose.waitUntil(15000) { client.state.connection == UsbConnectionState.CONNECTED && liveSignal() }
        assertEquals(quick, client.state.buttons)
        assertEquals(music, client.state.music)
        assertNotNull(client.state.volume)
        android.util.Log.i("UsbDeckSpectrumLive", "SPECTRUM_USB_PASS tabs=true home=true reconnect=true controls=true")
        } finally {
            if (restorePaused) compose.runOnIdle {
                if (client.state.media?.sessionId == originalSession && client.state.media?.canPause == true)
                    client.runMediaAction(originalSession, "pause")
            }
        }
    }
}
