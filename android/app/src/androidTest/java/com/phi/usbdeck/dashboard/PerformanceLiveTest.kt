package com.phi.usbdeck.dashboard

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
class PerformanceLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun realWindowsMetricsThirtySamplesAndReconnect() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        compose.mainClock.autoAdvance = false
        lateinit var client: UsbDeckClient
        compose.runOnIdle { client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(compose.activity) as UsbDeckClient }
        fun waitFor(timeout: Long = 15000, predicate: () -> Boolean) = compose.waitUntil(timeout) { compose.mainClock.advanceTimeBy(32); predicate() }
        fun connect() {
            compose.runOnIdle { client.connect() }
            waitFor { client.state.connection == UsbConnectionState.CONNECTED }
        }
        fun tab(page: Int) {
            compose.onNodeWithTag("page-tab:$page").performSemanticsAction(SemanticsActions.OnClick) { it() }
            waitFor { if (page == 3) client.state.performance?.cpu?.info?.status == "ready" && !client.state.performanceStale else client.state.performanceStale }
        }
        connect(); tab(3)
        waitFor { client.state.performance?.ram?.info?.status == "ready" && client.state.performance?.drives?.isNotEmpty() == true }
        val first = requireNotNull(client.state.performance)
        assertTrue(first.cpu.usage!! in 0f..100f)
        assertTrue(first.ram.totalBytes!! > first.ram.usedBytes!!)
        assertTrue(first.drives.all { it.totalBytes!! >= it.usedBytes!! })
        assertTrue(first.gpus.any { it.info.status == "ready" && it.usage != null })
        listOf("CPU", "GPU", "RAM", "Ổ đĩa").forEach { compose.onNodeWithTag("metric-card:$it").assertIsDisplayed() }
        waitFor(40000) { client.state.cpuHistory.size == 30 }
        val last = requireNotNull(client.state.performance)
        android.util.Log.i("UsbDeckPerformance", "PERFORMANCE_LIVE_PASS cpu=${last.cpu.usage} ram=${last.ram.usedBytes}/${last.ram.totalBytes} gpus=${last.gpus} drives=${last.drives} history=${client.state.cpuHistory.size}")
        tab(0)
        val sequence = client.state.performance!!.sequence
        Thread.sleep(1600)
        assertEquals(sequence, client.state.performance!!.sequence)
        tab(3)
        waitFor { client.state.performance!!.streamId != last.streamId && client.state.performance!!.cpu.info.status == "ready" }
        compose.runOnIdle {
            UsbDeckClient::class.java.getDeclaredMethod("endConnection", String::class.java).apply { isAccessible = true }
                .invoke(client, "Mất USB trong kiểm thử kết nối lại")
        }
        compose.mainClock.advanceTimeBy(32)
        assertTrue(client.state.performanceStale)
        assertEquals(UsbConnectionState.LOST, client.state.connection)
        connect()
        waitFor { !client.state.performanceStale && client.state.performance!!.cpu.info.status == "ready" }
        assertNotNull(client.state.volume)
        assertNotNull(client.state.brightness)
        assertTrue(client.state.buttons.isNotEmpty())
        tab(0)
    }
}
