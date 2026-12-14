package com.phi.usbdeck.controls

import androidx.compose.runtime.MutableState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.*
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicClientDeviceTest {
    @Test fun snapshotsRequestsResultsDeletionTimeoutAndDisconnectStayIndependent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
        val sent = mutableListOf<JSONObject>()
        lateinit var client: UsbDeckClient
        fun snapshot(items: String) = """{"type":"music_layout","items":$items}"""
        val old = listOf(QuickButton("old-link", "YouTube cũ", "browser", 0, "link"))
        instrumentation.runOnMainSync {
            client = UsbDeckClient()
            @Suppress("UNCHECKED_CAST")
            val state = UsbDeckClient::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.get(client) as MutableState<UsbUiState>
            state.value = UsbUiState(connection = UsbConnectionState.CONNECTED, buttons = old)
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
        try { instrumentation.runOnMainSync {
            receive.invoke(client, snapshot("""[{"id":"song","label":"Bài hát","source":"Spotify","order":0}]"""))
            assertEquals("Spotify", client.state.music.single().source)
            assertEquals(old, client.state.buttons)
            receive.invoke(client, snapshot("""[{"id":"broken","label":"Sai","source":3,"order":0}]"""))
            assertEquals("song", client.state.music.single().id)
            client.openMusic("old-link")
            assertTrue(sent.isEmpty())
            client.openMusic("song"); client.openMusic("song")
            assertEquals(1, sent.size)
            assertEquals(setOf("song"), client.state.pendingMusicIds)
            assertEquals(setOf("type", "requestId", "musicId"), sent.last().keys().asSequence().toSet())
            val requestId = sent.last().getString("requestId")
            receive.invoke(client, """{"type":"result","requestId":"$requestId","ok":true}""")
            assertTrue(client.state.pendingMusicIds.isEmpty())
            assertEquals(true, client.state.musicFeedback["song"]?.ok)
            client.openMusic("song")
            receive.invoke(client, snapshot("[]"))
            assertTrue(client.state.music.isEmpty())
            assertTrue(client.state.pendingMusicIds.isEmpty())
            receive.invoke(client, snapshot("""[{"id":"song","label":"Bài hát","source":"Spotify","order":0}]"""))
            client.openMusic("song")
            val requests = UsbDeckClient::class.java.getDeclaredField("musicRequests").apply { isAccessible = true }.get(client) as Map<*, *>
            val request = requests.values.single()!!
            (request.javaClass.getDeclaredField("timer").apply { isAccessible = true }.get(request) as Runnable).run()
            assertTrue(client.state.pendingMusicIds.isEmpty())
            assertEquals(false, client.state.musicFeedback["song"]?.ok)
            client.openMusic("song")
            client.disconnectForBackground()
            assertEquals(UsbConnectionState.LOST, client.state.connection)
            assertEquals("song", client.state.music.single().id)
            assertEquals(old, client.state.buttons)
            assertTrue(client.state.pendingMusicIds.isEmpty())
            client.openMusic("song")
            assertEquals(4, sent.size)
        } } finally { instrumentation.runOnMainSync { client.close() } }
    }
}
