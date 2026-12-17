package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.*
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceControlsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }
    @Test fun micStaysCenteredBelowMediaAndCameraIsAbsentAcrossStates() {
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED,
            media = ComputerMedia(true, "Tiêu đề dài tiếng Việt ".repeat(8), "Nghệ sĩ", "Chrome", "playing", 1,
                "session", true, true, true, false)))
        val height = mutableStateOf(260.dp)
        val calls = mutableListOf<String>()
        compose.setContent { USBDeckTheme {
            MediaWidget(state.value, Modifier.size(320.dp, height.value), onDeviceAction = {
                calls.add(it); state.value = state.value.copy(pendingDeviceActions = setOf(it))
            })
        } }
        val mic = compose.onNodeWithTag("device:toggle_microphone")
        mic.assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("device:toggle_camera").assertDoesNotExist()
        compose.onNodeWithText("Camera").assertDoesNotExist()
        compose.onNodeWithTag("windows-shortcuts").assertDoesNotExist()
        val before = mic.getUnclippedBoundsInRoot()
        val controls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val panel = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        assertTrue(before.top > controls.bottom)
        assertTrue((panel.bottom - before.bottom).value in 8f..12f)
        assertEquals((panel.left + panel.right).value, (before.left + before.right).value, 0.6f)
        compose.runOnIdle { state.value = state.value.copy(microphone = ComputerMicrophone(true, false, null)) }
        mic.assertIsEnabled().performClick().assertIsNotEnabled()
        assertEquals(listOf("toggle_microphone"), calls)
        for (next in listOf(
            state.value.copy(pendingDeviceActions = emptySet(), microphone = ComputerMicrophone(true, true, null)),
            state.value.copy(pendingDeviceActions = emptySet(), microphone = ComputerMicrophone(false, null, "Không có mic hoạt động"),
                media = ComputerMedia(false, "", "", "", "unknown", 2)),
            state.value.copy(connection = UsbConnectionState.LOST, pendingDeviceActions = emptySet())
        )) {
            compose.runOnIdle { state.value = next }
            assertEquals(before, mic.getUnclippedBoundsInRoot())
            assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
            compose.onNodeWithTag("device:toggle_camera").assertDoesNotExist()
        }
        mic.assertIsNotEnabled()
        compose.runOnIdle { height.value = 160.dp }
        val lowMic = mic.assertIsDisplayed().getUnclippedBoundsInRoot()
        val lowPanel = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        val lowControls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        assertTrue(lowMic.bottom <= lowPanel.bottom && lowMic.top >= lowControls.bottom)
    }
}
