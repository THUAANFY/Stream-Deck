package com.phi.usbdeck.dashboard

import android.os.SystemClock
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
class WindowsShortcutClientDeviceTest {
    @Test fun fixedIdsPendingTimeoutResultsAndDisconnectStayIndependentFromMedia() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val sent = mutableListOf<JSONObject>()
        lateinit var client: UsbDeckClient
        val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
        instrumentation.runOnMainSync {
            client = UsbDeckClient()
            @Suppress("UNCHECKED_CAST")
            val delegate = UsbDeckClient::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.get(client) as MutableState<UsbUiState>
            delegate.value = UsbUiState(connection = UsbConnectionState.CONNECTED)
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
                client.runWindowsShortcut("cmd.exe")
                assertTrue(sent.isEmpty())
                client.runWindowsShortcut("tab_previous")
                client.runWindowsShortcut("tab_previous")
                assertEquals(1, sent.size)
                assertEquals(setOf("type", "actionId", "requestId"), sent.last().keys().asSequence().toSet())
                val first = sent.last().getString("requestId")
                client.runWindowsShortcut("task_view")
                val second = sent.last().getString("requestId")
                assertNotEquals(first, second)
                receive.invoke(client, """{"type":"result","requestId":"$first","ok":true}""")
                assertEquals(setOf("task_view"), client.state.pendingShortcutIds)
                receive.invoke(client, """{"type":"result","requestId":"$second","ok":false,"error":"Windows từ chối"}""")
                assertTrue(client.state.pendingShortcutIds.isEmpty())
                assertEquals("Windows từ chối", client.state.shortcutMessage)
                client.runWindowsShortcut("task_view") // Deliberately no response.
            }
            val deadline = SystemClock.uptimeMillis() + 10000
            var pending = true
            while (pending && SystemClock.uptimeMillis() < deadline) {
                Thread.sleep(50)
                instrumentation.runOnMainSync { pending = client.state.pendingShortcutIds.isNotEmpty() }
            }
            instrumentation.runOnMainSync {
                assertFalse(pending)
                assertTrue(client.state.shortcutMessage!!.contains("Quá thời gian"))
                client.runWindowsShortcut("show_desktop")
                client.disconnectForBackground()
                assertTrue(client.state.pendingShortcutIds.isEmpty())
                assertTrue(client.state.shortcutMessage!!.contains("Mất USB"))
            }
        } finally { instrumentation.runOnMainSync { client.close() } }
    }
}
