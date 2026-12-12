package com.phi.usbdeck.dashboard

import android.os.SystemClock
import androidx.compose.runtime.MutableState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.ComputerMedia
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbDeckClient
import com.phi.usbdeck.UsbUiState
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaClientDeviceTest {
    @Test fun acknowledgementsTimeoutsAndSessionChangesReleaseOnlyTheirOwnControls() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val sent = mutableListOf<JSONObject>()
        lateinit var client: UsbDeckClient
        val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
        fun stateMessage(id: String, playback: String, revision: Int) = """{"type":"media_state","hasSession":true,"title":"Bài thử","artist":"Kênh","source":"Chrome","playback":"$playback","revision":$revision,"sessionId":"$id","canPlay":true,"canPause":true,"canPrevious":true,"canNext":true}"""
        instrumentation.runOnMainSync {
            client = UsbDeckClient()
            @Suppress("UNCHECKED_CAST")
            val state = UsbDeckClient::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.get(client) as MutableState<UsbUiState>
            state.value = UsbUiState(connection = UsbConnectionState.CONNECTED,
                media = ComputerMedia(true, "A", "", "Chrome", "playing", 1, "session-a", true, true, true, true))
            val socket = object : WebSocket {
                override fun request() = Request.Builder().url("ws://127.0.0.1:8765").build()
                override fun queueSize() = 0L
                override fun send(text: String): Boolean { sent.add(JSONObject(text)); return true }
                override fun send(bytes: ByteString) = false
                override fun close(code: Int, reason: String?) = true
                override fun cancel() {}
            }
            UsbDeckClient::class.java.getDeclaredField("socket").apply { isAccessible = true }.set(client, socket)
        }
        try {
            instrumentation.runOnMainSync {
                client.runMediaAction("session-a", "pause")
                client.runMediaAction("session-a", "play")
                assertEquals(1, sent.size)
                assertEquals("session-a", sent.last().getString("sessionId"))
                assertEquals("pause", sent.last().getString("action"))
                receive.invoke(client, stateMessage("session-a", "paused", 2))
                assertEquals("paused", client.state.media?.playback)
                assertFalse(client.state.canControlMedia("play"))
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId")).put("ok", true).toString())
                assertTrue(client.state.canControlMedia("play"))
                client.runMediaAction("session-a", "play")
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId"))
                    .put("ok", false).put("error", "Thao tác thất bại").toString())
                assertEquals("Thao tác thất bại", client.state.mediaMessage)
                client.runMediaAction("session-a", "play") // deliberately no reply
            }
            val deadline = SystemClock.uptimeMillis() + 10000
            var waiting = true
            while (waiting && SystemClock.uptimeMillis() < deadline) {
                Thread.sleep(50)
                instrumentation.runOnMainSync { waiting = client.state.pendingMediaControls.isNotEmpty() }
            }
            instrumentation.runOnMainSync {
                assertFalse(waiting)
                assertTrue(client.state.mediaMessage!!.contains("Quá thời gian"))
                assertTrue(client.state.canControlMedia("play"))
                client.runMediaAction("session-a", "previous")
                val lateId = sent.last().getString("requestId")
                receive.invoke(client, stateMessage("session-b", "playing", 3))
                assertTrue(client.state.pendingMediaControls.isEmpty())
                val message = client.state.mediaMessage
                receive.invoke(client, """{"type":"result","requestId":"$lateId","ok":false,"error":"Kết quả cũ"}""")
                assertEquals(message, client.state.mediaMessage)
                val before = sent.size
                client.runMediaAction("session-a", "pause")
                assertEquals(before, sent.size)
                client.runMediaAction("session-b", "next")
                assertEquals("session-b", sent.last().getString("sessionId"))
                client.disconnectForBackground()
                assertTrue(client.state.pendingMediaControls.isEmpty())
                assertFalse(client.state.canControlMedia("next"))
            }
        } finally { instrumentation.runOnMainSync { client.close() } }
    }
}
