package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.*
import com.phi.usbdeck.performance.*
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PerformancePageDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }
    @Test fun fourCardsFitLowLandscapeWithPaginationAndUnavailableGpu() {
        val info = MetricInfo("ready", sampleId = 1, sampledAtMs = 1000)
        val model = parsePerformance(performancePacket(100)).copy(
            gpus = (0..4).map { GpuReading("gpu$it", "GPU $it · Tên bộ xử lý đồ họa", if (it == 0) MetricInfo("unavailable", "Không ánh xạ được") else info, if (it == 0) null else 100f) },
            drives = (0..4).map { DiskReading("${'C' + it}:", info, 100, 100) })
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED, performance = model,
            performanceStale = false, cpuHistory = List(30) { it * 3f }))
        var watching = false
        compose.setContent { USBDeckTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.2f)) {
                DashboardScreen(state.value, {}, {}, {}, {}, {}, Modifier.size(640.dp, 240.dp),
                    onPerformanceVisibility = { watching = it })
            }
        } }
        compose.onNodeWithTag("page-tab:3").performClick()
        compose.waitForIdle()
        assertTrue(watching)
        val page = compose.onNodeWithTag("performance-page").assertIsDisplayed().getUnclippedBoundsInRoot()
        val footer = compose.onNodeWithTag("page-navigation").getUnclippedBoundsInRoot()
        val original = listOf("CPU", "GPU", "RAM", "Ổ đĩa").associateWith {
            compose.onNodeWithTag("metric-card:$it").assertIsDisplayed().getUnclippedBoundsInRoot()
        }
        for (card in original.values) {
            assertTrue(card.left >= page.left && card.right <= page.right)
            assertTrue(card.top >= page.top && card.bottom <= page.bottom && card.bottom < footer.top)
        }
        assertEquals(original.getValue("CPU").top, original.getValue("GPU").top)
        assertEquals(original.getValue("RAM").top, original.getValue("Ổ đĩa").top)
        compose.onNodeWithTag("gpu-usage:0").onChildren().filterToOne(hasText("—")).assertExists()
        compose.onNodeWithTag("gpu-next").performClick()
        compose.onNodeWithTag("gpu-name:2").assertIsDisplayed()
        compose.onNodeWithTag("disk-next").performClick()
        compose.onNodeWithTag("disk-capacity:2").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST, performanceStale = true) }
        for ((title, bounds) in original) assertEquals(bounds, compose.onNodeWithTag("metric-card:$title").getUnclippedBoundsInRoot())
        compose.onAllNodesWithText("Mất kết nối · dữ liệu cũ", substring = true).assertCountEquals(5)
        compose.onNodeWithTag("page-tab:0").performClick()
        compose.waitForIdle()
        assertFalse(watching)
    }
}
