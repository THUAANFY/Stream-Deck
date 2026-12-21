package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.*
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WindowsShortcutsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }
    @Test fun fiveButtonsStayBelowMediaLockIndividuallyAndKeepPositionOnUsbLoss() {
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED,
            media = ComputerMedia(true, "Tiêu đề video dài để thử hàng nút phím tắt Windows ".repeat(4),
                "Nghệ sĩ", "Google Chrome", "playing", 1, "session", true, true)))
        val calls = mutableListOf<String>()
        compose.setContent { USBDeckTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                MediaWidget(state.value, Modifier.size(320.dp, 280.dp), onShortcut = {
                    calls.add(it); state.value = state.value.copy(pendingShortcutIds = setOf(it))
                })
            }
        } }
        val bounds = WindowsShortcut.entries.associate { action -> action.actionId to
            compose.onNodeWithTag("shortcut:${action.actionId}").assertIsDisplayed().getUnclippedBoundsInRoot() }
        val controls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val titleLayout = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("media-title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayout) }
        assertEquals(18.5f, titleLayout.single().layoutInput.style.fontSize.value, 0.1f)
        val panel = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        val first = bounds.getValue("tab_previous")
        assertTrue(first.top > controls.bottom)
        assertTrue((panel.bottom - first.bottom).value in 8f..12f)
        val divider = compose.onNodeWithTag("media-divider").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(divider.top > controls.bottom && divider.bottom < first.top)
        assertTrue((divider.right - divider.left).value / (panel.right - panel.left).value in 0.55f..0.65f)
        assertEquals((controls.bottom.value + first.top.value) / 2f, (divider.top.value + divider.bottom.value) / 2f, 0.6f)
        var previousRight = first.left
        for (action in WindowsShortcut.entries) {
            val cell = bounds.getValue(action.actionId)
            assertTrue(cell.left >= previousRight && cell.bottom <= panel.bottom)
            assertEquals((cell.right - cell.left).value, (cell.bottom - cell.top).value, 0.6f)
            assertTrue((cell.right - cell.left).value >= 44f)
            compose.onNodeWithContentDescription("${action.label}, ${action.keys}").assertIsEnabled()
            previousRight = cell.right
        }
        compose.onNodeWithTag("shortcut:task_view").performClick()
        compose.onNodeWithTag("shortcut:task_view").assertIsNotEnabled()
        compose.onNodeWithTag("shortcut:tab_next").assertIsEnabled()
        assertEquals(listOf("task_view"), calls)
        for (title in listOf("Tên ngắn", "Tiêu đề dài để kiểm tra hai dòng ".repeat(5), "")) {
            compose.runOnIdle {
                state.value = state.value.copy(pendingShortcutIds = emptySet(),
                    media = state.value.media!!.copy(hasSession = title.isNotBlank(), title = title))
            }
            assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
            for (action in WindowsShortcut.entries)
                assertEquals(bounds.getValue(action.actionId), compose.onNodeWithTag("shortcut:${action.actionId}").getUnclippedBoundsInRoot())
        }
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST, pendingShortcutIds = emptySet()) }
        for (action in WindowsShortcut.entries) {
            val node = compose.onNodeWithTag("shortcut:${action.actionId}").assertIsNotEnabled()
            assertEquals(bounds.getValue(action.actionId), node.getUnclippedBoundsInRoot())
        }
    }
    @Test fun noMediaAndNarrowColumnKeepAllFiveIconButtonsVisible() {
        compose.setContent { USBDeckTheme {
            MediaWidget(UsbUiState(connection = UsbConnectionState.CONNECTED,
                media = ComputerMedia(false, "", "", "", "unknown", 1)), Modifier.size(240.dp, 210.dp))
        } }
        val panel = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        compose.onNodeWithText("Chưa có nội dung đang phát").assertIsDisplayed()
        WindowsShortcut.entries.forEach {
            val bounds = compose.onNodeWithTag("shortcut:${it.actionId}").assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot()
            assertTrue(bounds.left >= panel.left && bounds.right <= panel.right && bounds.bottom <= panel.bottom)
            assertTrue((panel.bottom - bounds.bottom).value in 8f..12f)
            assertTrue(compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot().bottom <= bounds.top)
        }
    }
}
