package com.phi.usbdeck.controls

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.*
import com.phi.usbdeck.dashboard.DashboardScreen
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }
    @Test fun independentLibraryKeepsOldLinksInQuickGridAndDisablesOnlyMusicOffline() {
        landscape()
        val old = List(24) { QuickButton("old-$it", "Cũ $it", "app", it, if (it == 0) "link" else "application") }
        var state by mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED, buttons = old,
            music = listOf(MusicShortcut("song", "Bài hát tên rất dài có dấu tiếng Việt", "Spotify", 0),
                MusicShortcut("list", "Playlist", "YouTube Music", 1))))
        val opened = mutableListOf<String>()
        compose.setContent { USBDeckTheme {
            DashboardScreen(state, {}, {}, {}, {}, {}, Modifier.size(720.dp, 300.dp), onOpenMusic = { opened.add(it) })
        } }
        compose.onNodeWithTag("page-tab:1").performClick()
        compose.onNodeWithTag("quick-button:old-0").assertIsDisplayed()
        compose.onNodeWithTag("quick-button:old-23").assertIsDisplayed()
        compose.onNodeWithTag("page-tab:2").performClick()
        compose.onNodeWithContentDescription("Trang 3").assertIsSelected()
        compose.onNodeWithTag("page-tab:3").assertDoesNotExist()
        compose.onNodeWithTag("music-card:song").assertIsDisplayed().performClick()
        assertEquals(listOf("song"), opened)
        compose.runOnIdle { state = state.copy(pendingMusicIds = setOf("song")) }
        compose.onNodeWithTag("music-card:song").assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(connection = UsbConnectionState.LOST, pendingMusicIds = emptySet()) }
        compose.onNodeWithTag("music-card:song").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("music-card:list").assertIsNotEnabled()
        val footer = compose.onNodeWithTag("page-indicators").getUnclippedBoundsInRoot()
        assertTrue(compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot().bottom < footer.top)
        compose.runOnIdle { state = state.copy(music = emptyList(), connection = UsbConnectionState.CONNECTED) }
        compose.onNodeWithTag("music-empty").assertIsDisplayed()
        compose.onNodeWithTag("page-tab:1").performClick()
        compose.onNodeWithTag("quick-button:old-0").assertIsDisplayed()
        compose.onNodeWithTag("quick-button:old-23").assertIsDisplayed()
        compose.onNodeWithTag("page-tab:0").performClick()
        compose.onNodeWithTag("media-panel").assertIsDisplayed()
    }
    @Test fun shortLandscapeLargeTextAndManyItemsUseGroupsWithoutScrolling() {
        landscape()
        var state by mutableStateOf(UsbUiState(connection = UsbConnectionState.LOST,
            music = List(40) { MusicShortcut("m$it", "Tiêu đề nhạc rất dài số $it", "music.example.com", it) }))
        compose.setContent { USBDeckTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MusicShelf(state, {}, Modifier.size(640.dp, 220.dp))
            }
        } }
        val shelf = compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot()
        val pagination = compose.onNodeWithTag("music-pagination").fetchSemanticsNode().boundsInRoot
        val cards = compose.onAllNodes(hasTestTagPrefix("music-card:")).fetchSemanticsNodes()
        assertTrue(cards.isNotEmpty())
        cards.forEach { assertTrue(it.boundsInRoot.bottom <= pagination.top + 1f) }
        compose.onNodeWithTag("music-card:m0").assertIsNotEnabled()
        compose.onNodeWithTag("music-next").assertIsEnabled().performClick()
        compose.onNodeWithTag("music-card:m0").assertDoesNotExist()
        compose.onNodeWithTag("music-previous").assertIsEnabled()
        compose.runOnIdle { state = state.copy(music = state.music.take(1)) }
        compose.onNodeWithTag("music-card:m0").assertIsDisplayed()
        compose.onNodeWithTag("music-previous").assertIsNotEnabled()
        compose.onNodeWithTag("music-next").assertIsNotEnabled()
        assertEquals(shelf, compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot())
    }
    private fun hasTestTagPrefix(prefix: String) = SemanticsMatcher("tag prefix $prefix") {
        it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "" }.startsWith(prefix)
    }
}
