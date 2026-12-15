package com.phi.usbdeck.controls

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
        compose.mainClock.autoAdvance = false
        fun click(tag: String) {
            compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.mainClock.advanceTimeBy(650)
        }
        click("page-tab:1")
        compose.onNodeWithTag("quick-button:old-0").assertIsDisplayed()
        compose.onNodeWithTag("quick-button:old-23").assertIsDisplayed()
        click("page-tab:2")
        compose.onNodeWithContentDescription("Trang 3").assertIsSelected()
        compose.onNodeWithTag("page-tab:3").assertDoesNotExist()
        compose.onNodeWithTag("music-card:song").assertIsDisplayed()
        click("music-card:song")
        assertEquals(listOf("song"), opened)
        compose.runOnIdle { state = state.copy(pendingMusicIds = setOf("song")) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("music-card:song").assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(connection = UsbConnectionState.LOST, pendingMusicIds = emptySet()) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("music-card:song").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("music-card:list").assertIsNotEnabled()
        val footer = compose.onNodeWithTag("page-indicators").getUnclippedBoundsInRoot()
        assertTrue(compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot().bottom < footer.top)
        compose.runOnIdle { state = state.copy(music = emptyList(), connection = UsbConnectionState.CONNECTED) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("music-empty").assertIsDisplayed()
        click("page-tab:1")
        compose.onNodeWithTag("quick-button:old-0").assertIsDisplayed()
        compose.onNodeWithTag("quick-button:old-23").assertIsDisplayed()
        click("page-tab:0")
        compose.onNodeWithTag("media-panel").assertIsDisplayed()
    }
    @Test fun shortLandscapeLargeTextAndManyItemsUseGroupsWithoutScrolling() {
        landscape()
        var state by mutableStateOf(UsbUiState(connection = UsbConnectionState.LOST,
            music = List(40) { MusicShortcut("m$it", "Tiêu đề nhạc rất dài số $it", "music.example.com", it) }))
        compose.setContent { USBDeckTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MusicShelf(state, {}, Modifier.size(640.dp, 220.dp), titlesActive = false)
            }
        } }
        val shelf = compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot()
        val pagination = compose.onNodeWithTag("music-pagination").fetchSemanticsNode().boundsInRoot
        val cards = compose.onAllNodes(hasTestTagPrefix("music-card:")).fetchSemanticsNodes()
        assertTrue(cards.isNotEmpty())
        cards.forEach { assertTrue(it.boundsInRoot.top >= pagination.bottom - 1f) }
        compose.onNodeWithTag("music-card:m0").assertIsNotEnabled()
        compose.onNodeWithTag("music-next").assertIsEnabled().performClick()
        compose.onNodeWithTag("music-card:m0").assertDoesNotExist()
        compose.onNodeWithTag("music-previous").assertIsEnabled()
        compose.runOnIdle { state = state.copy(music = state.music.take(1)) }
        compose.onNodeWithTag("music-card:m0").assertIsDisplayed()
        compose.onNodeWithTag("music-pagination").assertDoesNotExist()
        compose.onNodeWithTag("music-previous").assertDoesNotExist()
        compose.onNodeWithTag("music-next").assertDoesNotExist()
        assertEquals(shelf, compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot())
    }
    @Test fun miniDiscsKeepTheirSizeAndAlignInSixColumnsAndTwoRows() {
        landscape()
        val arguments = InstrumentationRegistry.getArguments()
        val photo = arguments.getString("buttonIcon")
        val secondPhoto = arguments.getString("secondIcon")
        val longName = "Bài hát và playlist với tên tiếng Việt rất dài cần hiển thị trên hai dòng rồi rút gọn"
        var state by mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED))
        var opened: String? = null
        compose.setContent { USBDeckTheme {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                MusicShelf(state, { opened = it }, Modifier.size(720.dp, 300.dp), titlesActive = false,
                    header = { modifier, pagination ->
                        androidx.compose.foundation.layout.Row(modifier.testTag("shelf-heading"),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Nhạc")
                            pagination()
                        }
                    })
            }
        } }
        var referenceSide = 0f
        var referenceNameHeight = 0f
        for (count in listOf(1, 2, 12, 25, 1)) {
            compose.runOnIdle { state = state.copy(music = List(count) { i ->
                MusicShortcut("s$i", if (i == 0) longName else "Mục $i", if (i == 1) "" else "Spotify", i,
                    when (i % 3) { 0 -> photo; 1 -> secondPhoto; else -> null })
            }) }
            val cards = compose.onAllNodes(hasTestTagPrefix("music-card:")).fetchSemanticsNodes()
            assertEquals(minOf(count, 12), cards.size)
            val shelf = compose.onNodeWithTag("music-shelf").getUnclippedBoundsInRoot()
            val header = compose.onNodeWithTag("shelf-heading").getUnclippedBoundsInRoot()
            val feedback = compose.onNodeWithTag("music-feedback").getUnclippedBoundsInRoot()
            if (count <= 12) compose.onNodeWithTag("music-pagination").assertDoesNotExist()
            else assertTrue(compose.onNodeWithTag("music-pagination").getUnclippedBoundsInRoot().bottom <= shelf.top)
            cards.indices.forEach { i ->
                val cover = compose.onNodeWithTag("music-cover:s$i", useUnmergedTree = true).getUnclippedBoundsInRoot()
                val title = compose.onNodeWithTag("music-title:s$i", useUnmergedTree = true).getUnclippedBoundsInRoot()
                val width = (cover.right - cover.left).value
                val height = (cover.bottom - cover.top).value
                val nameHeight = (title.bottom - title.top).value
                assertEquals(width, height, 0.6f)
                assertTrue(width in 38f..48f)
                assertTrue(cover.top >= shelf.top)
                assertTrue(title.top >= cover.bottom && title.bottom < feedback.top)
                if (referenceSide == 0f) { referenceSide = width; referenceNameHeight = nameHeight }
                assertEquals(referenceSide, width, 0.6f)
                assertEquals(referenceNameHeight, nameHeight, 0.6f)
                val cell = compose.onNodeWithTag("music-card:s$i").getUnclippedBoundsInRoot()
                assertTrue((cell.right - cell.left).value <= 120.6f)
                assertEquals(((cell.left + cell.right) / 2).value, ((cover.left + cover.right) / 2).value, 0.6f)
                if (i % 6 == 0) assertEquals(header.left.value, cell.left.value, 0.6f)
                if (i % 6 > 0) {
                    val prior = compose.onNodeWithTag("music-cover:s${i - 1}", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    assertTrue(cover.left > prior.right)
                    assertEquals(prior.top.value, cover.top.value, 0.6f)
                }
                if (i >= 6) {
                    val above = compose.onNodeWithTag("music-cover:s${i - 6}", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    assertEquals(above.left.value, cover.left.value, 0.6f)
                    assertTrue(cover.top > above.bottom)
                }
            }
            if (count == 2 && photo != null && secondPhoto != null) {
                for (id in listOf("s0", "s1")) {
                    compose.waitUntil(5000) { compose.onAllNodesWithTag("music-image:$id", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag("music-image:$id", useUnmergedTree = true).assertIsDisplayed()
                }
            }
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
            if (count == 25) {
                compose.onNodeWithTag("music-next").performClick()
                compose.onNodeWithTag("music-card:s12").assertIsDisplayed()
                compose.onNodeWithTag("music-next").performClick()
                compose.onNodeWithTag("music-card:s24").assertIsDisplayed()
                compose.onNodeWithTag("music-next").assertIsNotEnabled()
            }
        }
        compose.onNodeWithTag("music-card:s0").performClick()
        assertEquals("s0", opened)
        if (photo != null) {
            compose.waitUntil(5000) { compose.onAllNodesWithTag("music-image:s0", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("music-image:s0", useUnmergedTree = true).assertIsDisplayed()
        }
        compose.runOnIdle { state = state.copy(music = listOf(state.music.single().copy(imageData = null))) }
        compose.onNodeWithTag("music-fallback:s0", useUnmergedTree = true).assertIsDisplayed()
    }
    private fun hasTestTagPrefix(prefix: String) = SemanticsMatcher("tag prefix $prefix") {
        it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "" }.startsWith(prefix)
    }
}
