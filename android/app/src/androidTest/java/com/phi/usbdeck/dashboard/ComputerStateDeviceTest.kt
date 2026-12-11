package com.phi.usbdeck.dashboard

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.UsbDeckClient
import com.phi.usbdeck.UsbConnectionState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComputerStateDeviceTest {
    @Test fun measuredBrightnessDoesNotEchoAndOldRevisionsCannotOverwriteIt() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val client = UsbDeckClient()
            val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
            try {
                receive.invoke(client, """{"type":"brightness_state","supported":true,"level":40,"monitor":"Primary","revision":3}""")
                receive.invoke(client, """{"type":"brightness_state","supported":true,"level":90,"monitor":"Primary","revision":4}""")
                receive.invoke(client, """{"type":"brightness_state","supported":true,"level":10,"monitor":"Primary","revision":2}""")
                assertEquals(90, client.state.brightness?.level)
                assertNull(client.state.draftBrightness)
                assertFalse(client.state.draggingBrightness || client.state.settlingBrightness)
                // There is no socket. An accidental write would mark the connection lost.
                assertEquals(UsbConnectionState.DISCONNECTED, client.state.connection)
                receive.invoke(client, """{"type":"brightness_state","supported":false,"level":null,"monitor":"Unsupported","reason":"Màn hình này không hỗ trợ chỉnh độ sáng","revision":5}""")
                assertNull(client.state.displayedBrightness)
                assertFalse(client.state.canControlBrightness)
                receive.invoke(client, """{"type":"brightness_state","supported":true,"level":101,"monitor":"Primary","revision":6}""")
                assertEquals(UsbConnectionState.LOST, client.state.connection)
            } finally { client.close() }
        }
    }

    @Test fun mediaSupportsPausedEmptyArtistNoSessionAndSessionSwitches() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val client = UsbDeckClient()
            val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
            try {
                receive.invoke(client, """{"type":"media_state","hasSession":true,"title":"Video thử","artist":"Kênh thử","source":"Google Chrome","playback":"playing","revision":1}""")
                receive.invoke(client, """{"type":"media_state","hasSession":true,"title":"Bài hát mới","artist":"","source":"Spotify","playback":"paused","revision":3}""")
                receive.invoke(client, """{"type":"media_state","hasSession":true,"title":"Trễ","artist":"","source":"Google Chrome","playback":"playing","revision":2}""")
                assertEquals("Bài hát mới", client.state.media?.title)
                assertEquals("Spotify", client.state.media?.source)
                assertEquals("paused", client.state.media?.playback)
                receive.invoke(client, """{"type":"media_state","hasSession":false,"title":"","artist":"","source":"","playback":"unknown","revision":4}""")
                assertFalse(client.state.media!!.hasSession)
                assertEquals(UsbConnectionState.DISCONNECTED, client.state.connection)
            } finally { client.close() }
        }
    }
}
