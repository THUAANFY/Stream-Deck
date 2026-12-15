package com.phi.usbdeck.controls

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

/** Opt-in. Windows supplies temporary music IDs; existing quick controls are read only. */
@RunWith(AndroidJUnit4::class)
class MusicUsbLiveTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun existingShelfOpensAnIdOnWindowsAndKeepsItsPlaceAfterReconnect() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveUsb") == "true")
        lateinit var client: UsbDeckClient
        compose.runOnIdle { client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(compose.activity) as UsbDeckClient }
        compose.mainClock.autoAdvance = false
        fun click(tag: String) {
            compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.mainClock.advanceTimeBy(650)
        }
        click("connect-usb")
        compose.waitUntil(15000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.music.isNotEmpty() }
        val library = client.state.music
        val quick = client.state.buttons
        val id = library.minBy { it.order }.id
        click("page-tab:2")
        compose.onNodeWithTag("music-cover:$id", useUnmergedTree = true).assertIsDisplayed()
        click("music-card:$id")
        compose.waitUntil(12000) { id !in client.state.pendingMusicIds && client.state.musicFeedback[id] != null }
        assertEquals(client.state.musicMessage, true, client.state.musicFeedback[id]?.ok)
        compose.runOnIdle { client.disconnectForBackground() }
        compose.onNodeWithTag("music-card:$id").assertIsNotEnabled()
        assertEquals(library, client.state.music)
        click("page-tab:0")
        click("connect-usb")
        compose.waitUntil(15000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.music == library }
        click("page-tab:2")
        compose.onNodeWithTag("music-card:$id").assertIsEnabled()
        assertEquals(quick, client.state.buttons)
        android.util.Log.i("UsbDeckMusicLive", "EXISTING_SHELF_USB_PASS id=$id reconnect=true")
    }
    @Test fun opensSavedMusicIdsAndRestoresBothLibrariesAfterReconnect() {
        val arguments = InstrumentationRegistry.getArguments()
        val songId = arguments.getString("songId")
        val playlistId = arguments.getString("playlistId")
        assumeTrue("Requires temporary songId and playlistId from desktop", songId != null && playlistId != null)
        lateinit var client: UsbDeckClient
        compose.runOnIdle {
            client = MainActivity::class.java.getDeclaredField("usbClient").apply { isAccessible = true }.get(compose.activity) as UsbDeckClient
        }
        fun click(tag: String) { compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() } }
        click("connect-usb")
        compose.waitUntil(15000) { client.state.connection == UsbConnectionState.CONNECTED &&
            client.state.music.any { it.id == songId } && client.state.music.any { it.id == playlistId } }
        val quick = client.state.buttons
        val library = client.state.music
        assertTrue(quick.isNotEmpty())
        assertFalse(quick.any { it.id == songId || it.id == playlistId })
        val song = library.first { it.id == songId }
        val playlist = library.first { it.id == playlistId }
        assertNotNull(song.imageData); assertNotNull(playlist.imageData)
        assertNotEquals(song.imageData, playlist.imageData)
        click("page-tab:1")
        quick.take(24).forEach { compose.onNodeWithTag("quick-button:${it.id}").assertIsDisplayed() }
        click("page-tab:2")
        for (id in listOfNotNull(songId, playlistId)) {
            compose.onNodeWithTag("music-card:$id").assertIsDisplayed()
            click("music-card:$id")
            compose.waitUntil(12000) { id !in client.state.pendingMusicIds && client.state.musicFeedback[id] != null }
            assertEquals(client.state.musicMessage, true, client.state.musicFeedback[id]?.ok)
        }
        compose.runOnIdle { client.disconnectForBackground() }
        compose.onNodeWithTag("music-card:$songId").assertIsDisplayed().assertIsNotEnabled()
        assertEquals(library, client.state.music)
        click("page-tab:0")
        click("connect-usb")
        compose.waitUntil(15000) { client.state.connection == UsbConnectionState.CONNECTED && client.state.music == library }
        assertEquals(quick, client.state.buttons)
        click("page-tab:2")
        compose.onNodeWithTag("music-card:$songId").assertIsEnabled()
        android.util.Log.i("UsbDeckMusicLive", "LIVE_MUSIC_PASS quick=${quick.size} music=${library.size} reconnect=true")
    }
}
