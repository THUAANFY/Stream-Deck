package com.phi.usbdeck.dashboard

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.MainActivity
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbDeckClient
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.phi.usbdeck.controls.ButtonArtworkCache
import com.phi.usbdeck.controls.decodeButtonImage
import androidx.compose.ui.graphics.toPixelMap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame

/** Opt-in only: uses existing Windows buttons, never writes the Windows configuration. */
@RunWith(AndroidJUnit4::class)
class UsbDashboardLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun existingThumbnailColorsArePreservedAndArtworkIsCachedByContent() {
        assumeTrue("Requires explicit liveUsb=true and existing custom button icons",
            InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.buttons.isNotEmpty() }
        val icons = client.state.buttons.mapNotNull { it.imageData }.distinct()
        assumeTrue("Configure a button with a custom image on Windows", icons.isNotEmpty())
        for (data in icons) {
            val artwork = runBlocking { ButtonArtworkCache.load(data) }
            assertNotNull(artwork.image)
            val source = decodeButtonImage(data)!!
            val original = source.toPixelMap()
            val displayed = artwork.image!!.toPixelMap()
            assertEquals(source.width, displayed.width)
            assertEquals(source.height, displayed.height)
            for (y in 0 until source.height) for (x in 0 until source.width) {
                assertEquals(original[x, y], displayed[x, y])
            }
            val equivalentContent = String(data.toCharArray())
            assertSame(artwork, runBlocking { ButtonArtworkCache.load(equivalentContent) })
        }
    }

    @Test fun layoutsSentThroughUsbDisplayAllTwentyFourAndKeepOverflowData() {
        assumeTrue("Requires explicit overflowUsb=true and the USB layout fixture server",
            InstrumentationRegistry.getArguments().getString("overflowUsb") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(10000) { client.state.connection == UsbConnectionState.CONNECTED }
        compose.onNodeWithContentDescription("Trang 2").performSemanticsAction(SemanticsActions.OnClick) { it() }
        val buttons = SemanticsMatcher("quick button") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("quick-button:") == true }
        for (count in listOf(2, 8, 9, 18, 24, 25, 0)) {
            compose.waitUntil(15000) { client.state.buttons.size == count }
            compose.onAllNodes(buttons).assertCountEquals(minOf(count, 24))
            if (count == 0) {
                compose.onNodeWithTag("quick-placeholder:0").assertIsDisplayed()
                compose.onNodeWithTag("quick-placeholder:23").assertIsDisplayed()
            }
            else compose.onNodeWithTag("quick-button:${client.state.buttons[minOf(count, 24) - 1].id}").assertIsDisplayed()
            if (count > 24) {
                compose.onNodeWithTag("quick-button:${client.state.buttons[24].id}").assertDoesNotExist()
                compose.onNodeWithText("Điều khiển nhanh · 24/25").assertIsDisplayed()
            }
            org.junit.Assert.assertEquals(count, client.state.buttons.size)
            if (count > 0) {
                val button = client.state.buttons[minOf(count, 24) - 1]
                val id = button.id
                compose.onNodeWithTag("quick-button:$id").performSemanticsAction(SemanticsActions.OnClick) { it() }
                compose.waitUntil(10000) { id !in client.state.pendingButtonIds && client.state.actionMessage == "Đã thực hiện: ${button.label}" }
            }
        }
    }

    @Test fun existingWebsiteSoftwareAndVolumeWorkThroughUsb() {
        assumeTrue("Requires explicit liveUsb=true and a desktop USB connection",
            InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            val field = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }
            client = field.get(compose.activity) as UsbDeckClient
        }
        compose.onNodeWithTag("connect-usb").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(12000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.volume != null }
        val visible = client.state.buttons.sortedBy { it.order }.take(24)
        val website = visible.firstOrNull { it.actionType == "link" }
        val software = visible.firstOrNull { it.actionType == "application" || it.actionType == "explorer" }
        assumeTrue("Configure a website and software button among the first 24 on Windows", website != null && software != null)
        val initialLevel = client.state.volume!!.level
        val initialMute = client.state.volume!!.muted
        try {
            val target = if (initialLevel >= 50) 30 else 70
            compose.onNodeWithTag("volume-slider").performSemanticsAction(SemanticsActions.SetProgress) { it(target.toFloat()) }
            compose.waitUntil(10000) { client.state.volume?.level == target && !client.state.settlingVolume }
            compose.onNodeWithTag("volume-mute").performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitUntil(10000) { client.state.volume?.muted != initialMute && !client.state.mutePending }
            compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
            compose.onNodeWithContentDescription("Trang 2").performSemanticsAction(SemanticsActions.OnClick) { it() }
            for (button in listOfNotNull(website, software)) {
                compose.onNodeWithTag("quick-button:${button.id}").assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick) { it() }
                compose.waitUntil(12000) { button.id !in client.state.pendingButtonIds && client.state.actionMessage == "Đã thực hiện: ${button.label}" }
            }
        } finally {
            if (client.state.connection == UsbConnectionState.CONNECTED) {
                compose.runOnIdle { client.changeVolume(initialLevel); client.finishVolumeChange() }
                compose.waitUntil(10000) { client.state.volume?.level == initialLevel && !client.state.settlingVolume }
                if (client.state.volume?.muted != initialMute) {
                    compose.runOnIdle { client.toggleMute() }
                    compose.waitUntil(10000) { client.state.volume?.muted == initialMute && !client.state.mutePending }
                }
            }
        }
    }
}
