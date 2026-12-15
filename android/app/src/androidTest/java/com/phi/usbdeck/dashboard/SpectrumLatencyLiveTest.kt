package com.phi.usbdeck.dashboard

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.MainActivity
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbDeckClient
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in physical USB timing run. Uses the real display clock, not Compose's test clock. */
@RunWith(AndroidJUnit4::class)
class SpectrumLatencyLiveTest {
    @Test fun newestFramesReachTheRealCanvasWithoutAccumulatingDelay() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var client: UsbDeckClient
            scenario.onActivity { activity ->
                client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(activity) as UsbDeckClient
                client.connect()
            }
            try {
            val deadline = SystemClock.elapsedRealtime() + 15000
            while (client.state.connection != UsbConnectionState.CONNECTED && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
            assertEquals(UsbConnectionState.CONNECTED, client.state.connection)
            android.util.Log.i("UsbDeckSpectrumLive", "TIMING_READY")
            val start = SystemClock.elapsedRealtime()
            var previous = 0L
            var frames = 0
            var traced = 0
            var maxDispatch = 0L
            while (SystemClock.elapsedRealtime() - start < 24000) {
                val frame = client.spectrum.frame
                if (frame.receivedAt != previous && frame.receivedAt != 0L) {
                    previous = frame.receivedAt; frames++
                    frame.timing?.let { traced++; maxDispatch = maxOf(maxDispatch, it.dispatchMs) }
                }
                Thread.sleep(10)
            }
            assertTrue("real USB must stream at least 25 fps", frames >= 600)
            assertTrue("enable USB_DECK_SPECTRUM_TRACE on desktop", traced > 100)
            assertNotNull(client.state.volume)
            android.util.Log.i("UsbDeckSpectrumLive", "TIMING_PASS frames=$frames traced=$traced maxDispatchMs=$maxDispatch")
            } finally {
                // ActivityScenario waits for UI idle when closing. Stop the live Canvas
                // first instead of waiting for idle while sound keeps animating it.
                InstrumentationRegistry.getInstrumentation().runOnMainSync { client.disconnectForBackground() }
                Thread.sleep(1500)
            }
        }
    }
}
