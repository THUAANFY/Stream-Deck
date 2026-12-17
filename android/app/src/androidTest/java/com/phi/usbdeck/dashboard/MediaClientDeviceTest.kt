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
    @Test fun optionalArtworkUpdatesByRevisionAndBadArtworkDoesNotLoseMedia() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val image = InstrumentationRegistry.getArguments().getString("mediaThumbnail") ?: mediaArtworkFixture("mediaThumbnail")
        val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
        instrumentation.runOnMainSync {
            val client = UsbDeckClient()
            try {
                fun message(revision: Int, title: String, thumbnail: Any? = null) = JSONObject()
                    .put("type", "media_state").put("hasSession", true).put("title", title)
                    .put("artist", "").put("source", "Chrome").put("playback", "playing")
                    .put("sessionId", "current").put("revision", revision).apply { if (thumbnail != null) put("thumbnail", thumbnail) }.toString()
                receive.invoke(client, message(1, "Tiêu đề có trước ảnh"))
                assertEquals("Tiêu đề có trước ảnh", client.state.media?.title)
                assertNull(client.state.media?.thumbnail)
                if (image != null) {
                    receive.invoke(client, message(2, "Tiêu đề có trước ảnh", image))
                    assertEquals(image, client.state.media?.thumbnail)
                    receive.invoke(client, message(1, "Cũ"))
                    assertEquals(image, client.state.media?.thumbnail)
                    receive.invoke(client, message(3, "Tiêu đề có trước ảnh"))
                    assertEquals(image, client.state.media?.thumbnail)
                    receive.invoke(client, JSONObject(message(4, "Tiêu đề có trước ảnh")).put("thumbnail", JSONObject.NULL).toString())
                    assertNull(client.state.media?.thumbnail)
                }
                receive.invoke(client, message(5, "Bài mới", "bad image"))
                assertEquals("Bài mới", client.state.media?.title)
                assertNull(client.state.media?.thumbnail)
                receive.invoke(client, message(6, "Bài khác", 42))
                assertEquals("Bài khác", client.state.media?.title)
                assertNull(client.state.media?.thumbnail)
                assertNull(client.state.mediaError)
            } finally { client.close() }
        }
    }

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
                assertEquals("paused", client.state.displayedMediaPlayback)
                assertEquals("playing", client.state.media?.playback) // Measured state stays separate.
                receive.invoke(client, stateMessage("session-a", "playing", 2))
                assertEquals("paused", client.state.displayedMediaPlayback) // Old snapshot cannot flash the icon back.
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId")).put("ok", true).toString())
                assertFalse(client.state.canControlMedia("play")) // Dispatch acknowledgement is not confirmation.
                receive.invoke(client, stateMessage("session-a", "paused", 3))
                assertEquals("paused", client.state.media?.playback)
                assertNull(client.state.mediaPlaybackIntent)
                assertTrue(client.state.canControlMedia("play"))
                receive.invoke(client, stateMessage("session-a", "playing", 2))
                assertEquals("paused", client.state.displayedMediaPlayback)
                client.runMediaAction("session-a", "play")
                receive.invoke(client, stateMessage("session-a", "playing", 4))
                assertFalse(client.state.canControlMedia("pause")) // Confirmation can arrive before the result.
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId")).put("ok", true).toString())
                assertNull(client.state.mediaPlaybackIntent)
                client.runMediaAction("session-a", "pause")
                receive.invoke(client, stateMessage("session-a", "paused", 5))
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId")).put("ok", true).toString())
                client.runMediaAction("session-a", "play")
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId"))
                    .put("ok", false).put("error", "Thao tác thất bại").toString())
                assertEquals("Thao tác thất bại", client.state.mediaMessage)
                assertEquals("paused", client.state.displayedMediaPlayback)
                client.runMediaAction("session-a", "play") // Accepted but publisher never confirms.
                receive.invoke(client, JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId")).put("ok", true).toString())
            }
            val deadline = SystemClock.uptimeMillis() + 10000
            var waiting = true
            while (waiting && SystemClock.uptimeMillis() < deadline) {
                Thread.sleep(50)
                instrumentation.runOnMainSync { waiting = client.state.pendingMediaControls.isNotEmpty() }
            }
            instrumentation.runOnMainSync {
                assertFalse(waiting)
                assertTrue(client.state.mediaMessage!!.contains("Windows đã nhận lệnh"))
                assertFalse(client.state.mediaMessage!!.contains("Quá thời gian"))
                assertNull(client.state.mediaPlaybackIntent)
                assertEquals("paused", client.state.displayedMediaPlayback)
                assertTrue(client.state.canControlMedia("play"))
                client.runMediaAction("session-a", "play") // A missing acknowledgement is still a real timeout.
                val pending = UsbDeckClient::class.java.getDeclaredField("mediaRequests").apply { isAccessible = true }.get(client) as Map<*, *>
                val request = pending.values.single()!!
                val timer = request.javaClass.getDeclaredField("timer").apply { isAccessible = true }.get(request) as Runnable
                timer.run()
                assertTrue(client.state.mediaMessage!!.contains("Quá thời gian"))
                assertTrue(client.state.pendingMediaControls.isEmpty())
                assertNull(client.state.mediaPlaybackIntent)
                client.runMediaAction("session-a", "play")
                val lateId = sent.last().getString("requestId")
                receive.invoke(client, stateMessage("session-b", "paused", 6))
                assertTrue(client.state.pendingMediaControls.isEmpty())
                assertNull(client.state.mediaPlaybackIntent)
                assertEquals("paused", client.state.displayedMediaPlayback)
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
                assertNull(client.state.mediaPlaybackIntent)
                assertFalse(client.state.canControlMedia("next"))
            }
        } finally { instrumentation.runOnMainSync { client.close() } }
    }
}
