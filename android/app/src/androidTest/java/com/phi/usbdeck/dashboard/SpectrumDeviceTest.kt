package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.*
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpectrumDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }
    @Test fun spectrumUsesClockGapWithoutMovingStatusAndDoesNotRecomposeDashboardForFrames() {
        landscape()
        val signal = SpectrumSignal()
        var compositions = 0
        val visibility = mutableListOf<Boolean>()
        compose.setContent { USBDeckTheme {
            SideEffect { compositions++ }
            DashboardScreen(UsbUiState(connection = UsbConnectionState.CONNECTED), {}, {}, {}, {}, {},
                Modifier.size(720.dp, 320.dp), spectrum = signal, onSpectrumVisibility = { visibility.add(it) })
        } }
        compose.waitUntil(5000) { visibility.lastOrNull() == true }
        val clock = compose.onNodeWithTag("clock-card").getUnclippedBoundsInRoot()
        val spectrum = compose.onNodeWithTag("audio-spectrum").getUnclippedBoundsInRoot()
        val battery = compose.onNodeWithTag("phone-battery").getUnclippedBoundsInRoot()
        val usb = compose.onNodeWithTag("overview-usb").getUnclippedBoundsInRoot()
        assertEquals(clock.left.value, spectrum.left.value, 0.6f)
        assertEquals(clock.right.value, spectrum.right.value, 0.6f)
        assertTrue(spectrum.top >= clock.bottom && spectrum.bottom <= battery.top)
        val before = compositions
        compose.runOnIdle { repeat(100) { signal.update(List(20) { index -> (index % 5) / 5f }) } }
        compose.waitForIdle()
        assertEquals(before, compositions)
        assertEquals(battery, compose.onNodeWithTag("phone-battery").getUnclippedBoundsInRoot())
        assertEquals(usb, compose.onNodeWithTag("overview-usb").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("page-tab:1").performClick()
        compose.waitUntil(5000) { visibility.lastOrNull() == false }
        compose.onNodeWithTag("page-tab:2").performClick()
        assertEquals(false, visibility.last())
        compose.onNodeWithTag("page-tab:0").performClick()
        compose.waitUntil(5000) { visibility.lastOrNull() == true }
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.waitUntil(5000) { visibility.lastOrNull() == false }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(5000) { visibility.lastOrNull() == true }
    }
    @Test fun shortLandscapeShrinksSpectrumBeforeClockBatteryAndUsb() {
        landscape()
        compose.setContent { USBDeckTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.8f)) {
                DashboardScreen(UsbUiState(connection = UsbConnectionState.CONNECTED), {}, {}, {}, {}, {}, Modifier.size(640.dp, 220.dp))
            }
        } }
        val clock = compose.onNodeWithTag("clock-card").getUnclippedBoundsInRoot()
        val spectrum = compose.onNodeWithTag("audio-spectrum").getUnclippedBoundsInRoot()
        val battery = compose.onNodeWithTag("phone-battery").getUnclippedBoundsInRoot()
        val footer = compose.onNodeWithTag("page-indicators").getUnclippedBoundsInRoot()
        assertTrue(spectrum.top >= clock.bottom && spectrum.bottom <= battery.top)
        assertTrue(spectrum.bottom - spectrum.top < 32.dp)
        compose.onNodeWithTag("clock-time").assertIsDisplayed()
        compose.onNodeWithTag("phone-battery").assertIsDisplayed()
        compose.onNodeWithTag("overview-usb").assertIsDisplayed()
        for (tag in listOf("device-zone", "media-panel", "mixer-zone"))
            assertTrue(compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().bottom <= footer.top)
    }
}
