package com.phi.usbdeck.dashboard

import androidx.compose.runtime.MutableState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.*
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpectrumClientDeviceTest {
    @Test fun visibilityControlsSubscriptionAndOnlyLatestSpectrumTouchesTheSeparateSignal() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val sent = mutableListOf<JSONObject>()
        lateinit var client: UsbDeckClient
        val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
        val enqueue = UsbDeckClient::class.java.getDeclaredMethod("enqueueSpectrum", JSONObject::class.java, Long::class.javaPrimitiveType, WebSocket::class.java).apply { isAccessible = true }
        val socket = object : WebSocket {
            override fun request() = Request.Builder().url("ws://127.0.0.1:8765").build()
            override fun queueSize() = 0L
            override fun send(text: String): Boolean { sent.add(JSONObject(text)); return true }
            override fun send(bytes: ByteString) = false
            override fun close(code: Int, reason: String?) = true
            override fun cancel() {}
        }
        fun frame(value: Double) = JSONObject().put("type", "spectrum_state").put("bands", JSONArray(List(20) { value }))
        instrumentation.runOnMainSync {
            client = UsbDeckClient()
            @Suppress("UNCHECKED_CAST")
            val state = UsbDeckClient::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.get(client) as MutableState<UsbUiState>
            state.value = UsbUiState(connection = UsbConnectionState.CONNECTING)
            UsbDeckClient::class.java.getDeclaredField("socket").apply { isAccessible = true }.set(client, socket)
            client.setSpectrumVisible(true)
            assertTrue(sent.isEmpty())
            receive.invoke(client, """{"type":"hello"}""")
            assertEquals(true, sent.last().getBoolean("enabled"))
            val uiBefore = client.state
            repeat(100) { enqueue.invoke(client, frame(it / 100.0), 0L, socket) }
            assertSame(uiBefore, client.state)
        }
        instrumentation.waitForIdleSync()
        try { instrumentation.runOnMainSync {
            assertEquals(0.99f, client.spectrum.frame.bands.first(), 0.0001f)
            client.setSpectrumVisible(false)
            assertEquals(false, sent.last().getBoolean("enabled"))
            receive.invoke(client, frame(1.0).toString())
            assertTrue(client.spectrum.frame.bands.all { it == 0f })
            client.setSpectrumVisible(true)
            val uiBefore = client.state
            receive.invoke(client, frame(0.4).toString())
            assertEquals(0.4f, client.spectrum.frame.bands.first(), 0.0001f)
            assertSame(uiBefore, client.state)
            receive.invoke(client, frame(1.2).toString())
            assertTrue(client.spectrum.frame.bands.all { it == 0f })
            client.disconnectForBackground()
            assertEquals(false, sent.last().getBoolean("enabled"))
            assertEquals(UsbConnectionState.LOST, client.state.connection)
            assertTrue(client.spectrum.frame.bands.all { it == 0f })
        } } finally { instrumentation.runOnMainSync { client.close() } }
    }
}
