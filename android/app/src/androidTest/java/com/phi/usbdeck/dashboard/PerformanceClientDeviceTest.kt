package com.phi.usbdeck.dashboard

import androidx.compose.runtime.MutableState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.*
import com.phi.usbdeck.performance.parsePerformance
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

internal fun performancePacket(sequence: Int, cpuSample: Int = sequence): JSONObject {
    fun metric() = JSONObject().put("status", "ready").put("reason", JSONObject.NULL)
        .put("sampleId", cpuSample).put("sampledAtMs", 1000L + sequence)
    return JSONObject().put("type", "performance_state").put("streamId", "device-fixture")
        .put("sequence", sequence).put("sampledAtMs", 1000L + sequence)
        .put("cpu", metric().put("usage", sequence % 101))
        .put("gpu", metric().put("items", JSONArray().put(JSONObject().put("id", "gpu0").put("name", "Intel Iris Xe")
            .put("status", "ready").put("usage", 0))))
        .put("ram", metric().put("usedBytes", 8L * 1024 * 1024 * 1024).put("totalBytes", 16L * 1024 * 1024 * 1024))
        .put("disks", metric().put("items", JSONArray().put(JSONObject().put("id", "C:").put("status", "ready")
            .put("usedBytes", 185L * 1024 * 1024 * 1024).put("totalBytes", 476L * 1024 * 1024 * 1024))))
}

@RunWith(AndroidJUnit4::class)
class PerformanceClientDeviceTest {
    @Test fun malformedGpuDoesNotBreakCpuRamOrDrivesAndZeroIsNotMissing() {
        val raw = performancePacket(0)
        assertEquals(0f, parsePerformance(raw).cpu.usage!!)
        raw.put("gpu", JSONObject.NULL)
        val parsed = parsePerformance(raw)
        assertEquals("unavailable", parsed.gpu.status)
        assertEquals("ready", parsed.cpu.info.status)
        assertEquals(8L * 1024 * 1024 * 1024, parsed.ram.usedBytes)
        assertEquals("C:", parsed.drives.single().id)
        raw.getJSONObject("cpu").put("status", "loading")
        assertNull(parsePerformance(raw).cpu.usage)
    }

    @Test fun thirtyUniqueSamplesOnlyAndVisibilityDisconnectLifecycle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val client = UsbDeckClient()
            val receive = UsbDeckClient::class.java.getDeclaredMethod("handleMessage", String::class.java).apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val state = UsbDeckClient::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.get(client) as MutableState<UsbUiState>
            state.value = UsbUiState(connection = UsbConnectionState.CONNECTED)
            val sent = mutableListOf<JSONObject>()
            val socket = object : WebSocket {
                override fun request() = Request.Builder().url("ws://127.0.0.1:8765").build()
                override fun queueSize() = 0L
                override fun send(text: String): Boolean { sent.add(JSONObject(text)); return true }
                override fun send(bytes: ByteString) = false
                override fun close(code: Int, reason: String?) = true
                override fun cancel() {}
            }
            UsbDeckClient::class.java.getDeclaredField("socket").apply { isAccessible = true }.set(client, socket)
            fun receive(raw: JSONObject) { receive.invoke(client, raw.toString()) }
            fun acknowledge() { receive(JSONObject().put("type", "result").put("requestId", sent.last().getString("requestId")).put("ok", true)) }
            try {
                receive(performancePacket(0))
                assertNull(client.state.performance)
                client.setPerformanceVisible(true); client.setPerformanceVisible(true)
                assertEquals(1, sent.size)
                assertEquals("watch_performance", sent.last().getString("type"))
                assertTrue(sent.last().getBoolean("enabled")); acknowledge()
                for (sequence in 0..34) receive(performancePacket(sequence))
                assertEquals(30, client.state.cpuHistory.size)
                assertEquals(5f, client.state.cpuHistory.first())
                receive(performancePacket(35, 34)) // New snapshot, same CPU sample.
                receive(performancePacket(10)) // Out of order snapshot.
                assertEquals(35L, client.state.performance!!.sequence)
                assertEquals(30, client.state.cpuHistory.size)
                assertEquals(34f, client.state.cpuHistory.last())
                client.setPerformanceVisible(false)
                assertFalse(sent.last().getBoolean("enabled")); acknowledge()
                receive(performancePacket(36))
                assertEquals(35L, client.state.performance!!.sequence)
                assertTrue(client.state.performanceStale)
                client.setPerformanceVisible(true); acknowledge()
                client.disconnectForBackground()
                assertEquals(UsbConnectionState.LOST, client.state.connection)
                assertTrue(client.state.performanceStale)
                assertEquals(30, client.state.cpuHistory.size)
                assertTrue(sent.any { it.optString("type") == "watch_performance" && !it.getBoolean("enabled") })
            } finally { client.close() }
        }
    }
}
