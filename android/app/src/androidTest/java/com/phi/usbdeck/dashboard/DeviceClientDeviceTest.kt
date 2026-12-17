package com.phi.usbdeck.dashboard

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
class DeviceClientDeviceTest {
    @Test fun micIsConfirmedOnlyByWindowsAndPendingWorkEndsOnFailureTimeoutAndDisconnect() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val client = UsbDeckClient()
            val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
            val sent = mutableListOf<JSONObject>()
            @Suppress("UNCHECKED_CAST")
            val state = UsbDeckClient::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.get(client) as MutableState<UsbUiState>
            state.value = UsbUiState(connection = UsbConnectionState.CONNECTED, volume = ComputerVolume(50, false, 1))
            val socket = object : WebSocket {
                override fun request() = Request.Builder().url("ws://127.0.0.1:8765").build()
                override fun queueSize() = 0L
                override fun send(text: String): Boolean { sent.add(JSONObject(text)); return true }
                override fun send(bytes: ByteString) = false
                override fun close(code: Int, reason: String?) = true
                override fun cancel() {}
            }
            UsbDeckClient::class.java.getDeclaredField("socket").apply { isAccessible = true }.set(client, socket)
            fun snapshot(revision: Int, muted: Any, available: Boolean = true) = JSONObject()
                .put("type", "device_state").put("revision", revision)
                .put("microphone", JSONObject().put("available", available).put("muted", muted)
                    .put("reason", if (available) JSONObject.NULL else "Không có mic"))
                .put("camera", JSONObject().put("available", false).put("active", JSONObject.NULL).put("reason", "Camera không khả dụng"))
            fun result(ok: Boolean) = JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId"))
                .put("ok", ok).apply { if (!ok) put("error", "Lỗi thử nghiệm") }
            try {
                client.runDeviceAction("toggle_microphone") // Unknown is not actionable.
                assertTrue(sent.isEmpty())
                receive.invoke(client, snapshot(1, false).toString())
                client.runDeviceAction("toggle_microphone")
                client.runDeviceAction("toggle_microphone")
                client.runDeviceAction("toggle_camera")
                client.runDeviceAction("arbitrary")
                assertEquals(1, sent.size)
                assertEquals(setOf("type", "actionId", "requestId"), sent.single().keys().asSequence().toSet())
                assertEquals(false, client.state.microphone?.muted) // No invented optimistic state.
                receive.invoke(client, snapshot(2, true).toString())
                receive.invoke(client, snapshot(1, false).toString())
                assertEquals(true, client.state.microphone?.muted)
                receive.invoke(client, result(true).toString())
                assertTrue(client.state.pendingDeviceActions.isEmpty())
                assertEquals(false, client.state.volume?.muted)
                client.runDeviceAction("toggle_microphone")
                receive.invoke(client, result(false).toString())
                assertEquals("Lỗi thử nghiệm", client.state.deviceMessage)
                assertTrue(client.state.pendingDeviceActions.isEmpty())
                client.runDeviceAction("toggle_microphone")
                val pending = UsbDeckClient::class.java.getDeclaredField("deviceRequests").apply { isAccessible = true }.get(client) as Map<*, *>
                val request = pending.values.single()!!
                val timer = request.javaClass.getDeclaredField("timer").apply { isAccessible = true }.get(request) as Runnable
                timer.run()
                assertTrue(client.state.pendingDeviceActions.isEmpty())
                assertTrue(client.state.deviceMessage!!.contains("Quá thời gian"))
                client.runDeviceAction("toggle_microphone")
                client.disconnectForBackground()
                assertEquals(UsbConnectionState.LOST, client.state.connection)
                assertTrue(client.state.pendingDeviceActions.isEmpty())
                assertFalse(client.state.canControlDevice("toggle_microphone"))
                state.value = state.value.copy(connection = UsbConnectionState.CONNECTED)
                receive.invoke(client, snapshot(0, JSONObject.NULL, false).toString()) // New connection resets revisions.
                assertNull(client.state.microphone?.muted)
                assertFalse(client.state.canControlDevice("toggle_microphone"))
            } finally { client.close() }
        }
    }
}
