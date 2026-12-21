package com.phi.usbdeck.dashboard

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.*
import com.phi.usbdeck.ui.theme.DeckFonts
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaWidgetDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }
    private val longTitle = "Tên video tiếng Việt rất dài nhưng phải giữ nguyên vị trí ba nút điều khiển ".repeat(4)
    private val media = ComputerMedia(true, longTitle, "Kênh thử", "Google Chrome", "playing", 1,
        "session-a", true, true, true, false)

    @Test fun realThumbnailOnlyChangesTheHeadingAndErrorsLeaveNoPlaceholder() {
        val args = InstrumentationRegistry.getArguments()
        val landscapeImage = args.getString("mediaThumbnail") ?: mediaArtworkFixture("mediaThumbnail")
        val squareImage = args.getString("squareThumbnail") ?: mediaArtworkFixture("squareThumbnail")
        assumeTrue("Uses existing landscape and square thumbnails", landscapeImage != null && squareImage != null)
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED, media = media))
        val height = mutableStateOf(260.dp)
        compose.setContent { USBDeckTheme { MediaWidget(state.value, Modifier.size(340.dp, height.value)) } }
        val controls = compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot()
        val shortcuts = compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot()
        val plainTitle = compose.onNodeWithTag("media-title").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("media-thumbnail").assertDoesNotExist()
        for ((image, square) in listOf(landscapeImage to false, squareImage to true)) {
            val bitmap = requireNotNull(kotlinx.coroutines.runBlocking { MediaArtworkCache.load(image) })
            val ratio = bitmap.width.toFloat() / bitmap.height
            assertTrue(if (square) ratio == 1f else ratio > 1.5f)
            compose.runOnIdle { state.value = state.value.copy(media = media.copy(thumbnail = image)) }
            compose.waitUntil(5000) { compose.onAllNodesWithTag("media-thumbnail").fetchSemanticsNodes().size == 1 }
            val cover = compose.onNodeWithTag("media-thumbnail").assertIsDisplayed().getUnclippedBoundsInRoot()
            val title = compose.onNodeWithTag("media-title").getUnclippedBoundsInRoot()
            val subtitle = compose.onNodeWithTag("media-subtitle").getUnclippedBoundsInRoot()
            val width = (cover.right - cover.left).value
            val height = (cover.bottom - cover.top).value
            assertTrue(if (square) width in 40f..64f else width in 96f..112f)
            assertEquals(ratio, width / height, 0.03f)
            assertEquals(9f, (title.left - cover.right).value, 0.5f)
            assertEquals(title.left, subtitle.left)
            assertEquals((cover.top + cover.bottom).value, (title.top + subtitle.bottom).value, 0.6f)
            assertEquals(plainTitle.right, title.right)
            assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
            assertEquals(shortcuts, compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot())
        }
        for (thumbnail in listOf(null, "data:image/png;base64,broken")) {
            compose.runOnIdle { state.value = state.value.copy(media = media.copy(title = "Nội dung mới", thumbnail = thumbnail)) }
            compose.onNodeWithTag("media-thumbnail").assertDoesNotExist()
            compose.onNodeWithTag("media-title").assertTextEquals("Nội dung mới")
            assertEquals(plainTitle.left, compose.onNodeWithTag("media-title").getUnclippedBoundsInRoot().left)
            assertEquals(controls, compose.onNodeWithTag("media-controls").getUnclippedBoundsInRoot())
            assertEquals(shortcuts, compose.onNodeWithTag("windows-shortcuts").getUnclippedBoundsInRoot())
        }
        compose.runOnIdle { state.value = state.value.copy(media = media.copy(thumbnail = landscapeImage)) }
        compose.runOnIdle { height.value = 160.dp }
        compose.waitForIdle()
        val lowControls = compose.onNodeWithTag("media-controls").assertIsDisplayed().getUnclippedBoundsInRoot()
        val lowTitle = compose.onNodeWithTag("media-title").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(lowTitle.bottom <= lowControls.top)
        compose.onNodeWithTag("windows-shortcuts").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST) }
        compose.onNodeWithTag("media-thumbnail").assertDoesNotExist()
    }

    @Test fun compactCardKeepsControlsFixedThroughPendingPauseNoMediaDisconnectAndSessionSwitch() {
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED, media = media))
        val actions = mutableListOf<Pair<String, String>>()
        compose.setContent {
            USBDeckTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                    DashboardScreen(state.value, {}, {}, {}, {}, {}, Modifier.size(640.dp, 240.dp),
                        onMediaAction = { id, action ->
                            actions.add(id to action)
                            state.value = state.value.copy(pendingMediaControls = setOf(mediaControlKey(action)))
                        })
                }
            }
        }
        val tags = listOf("media-panel", "media-controls", "media-previous", "media-play-pause", "media-next")
        val before = tags.associateWith { compose.onNodeWithTag(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        val previous = before.getValue("media-previous")
        val middle = before.getValue("media-play-pause")
        val next = before.getValue("media-next")
        val titleBounds = compose.onNodeWithTag("media-title").getUnclippedBoundsInRoot()
        val subtitleBounds = compose.onNodeWithTag("media-subtitle").getUnclippedBoundsInRoot()
        assertEquals(titleBounds.left, subtitleBounds.left)
        assertTrue((subtitleBounds.top - titleBounds.bottom).value in 4f..6f)
        assertTrue(before.getValue("media-controls").top > subtitleBounds.bottom)
        assertEquals((before.getValue("media-panel").left + 2.dp).value, titleBounds.left.value, 0.5f)
        assertTrue(before.getValue("media-controls").bottom < before.getValue("media-panel").bottom - 8.dp)
        compose.onNodeWithTag("media-status").assertDoesNotExist()
        assertTrue(previous.right < middle.left && middle.right < next.left)
        assertTrue(middle.bottom - middle.top > previous.bottom - previous.top)
        assertEquals(previous.top.value + previous.bottom.value, middle.top.value + middle.bottom.value, 0.6f)
        assertEquals(next.top.value + next.bottom.value, middle.top.value + middle.bottom.value, 0.6f)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("media-title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0))
        assertEquals(longTitle, layouts.single().layoutInput.text.text)
        assertEquals(DeckFonts.Content, layouts.single().layoutInput.style.fontFamily)
        // This 240dp-high dashboard must fit both control rows after decoration collapses.
        assertTrue("Title font: ${layouts.single().layoutInput.style.fontSize}", layouts.single().layoutInput.style.fontSize.value in 14f..18.5f)
        compose.onNodeWithContentDescription("Tạm dừng").assertIsEnabled()
        compose.onNodeWithContentDescription("Bài trước").assertIsEnabled()
        compose.onNodeWithContentDescription("Bài tiếp theo").assertIsNotEnabled()
        compose.onNodeWithTag("media-next").performTouchInput { click() }
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        compose.onNodeWithTag("media-previous").performTouchInput { down(center) }
        compose.runOnIdle { assertTrue(actions.isEmpty()) }
        assertEquals(previous, compose.onNodeWithTag("media-previous").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("media-previous").performTouchInput { up() }
        compose.runOnIdle {
            assertEquals("session-a" to "previous", actions.last())
            state.value = state.value.copy(pendingMediaControls = emptySet())
        }
        compose.onNodeWithTag("media-play-pause").performClick()
        compose.runOnIdle { assertEquals(listOf("session-a" to "previous", "session-a" to "pause"), actions) }
        compose.onNodeWithTag("media-play-pause").assertIsNotEnabled()
        compose.onNodeWithTag("media-previous").assertIsEnabled()
        compose.runOnIdle { state.value = state.value.copy(media = media.copy(playback = "paused", revision = 2), pendingMediaControls = emptySet()) }
        compose.onNodeWithContentDescription("Phát").assertIsEnabled()
        compose.runOnIdle { state.value = state.value.copy(media = ComputerMedia(false, "", "", "", "unknown", 3)) }
        compose.onNodeWithText("Chưa có nội dung đang phát").assertIsDisplayed()
        for (tag in tags.drop(2)) compose.onNodeWithTag(tag).assertIsNotEnabled()
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST,
            media = media.copy(title = "Nhạc", sessionId = "session-b", canNext = true)) }
        compose.onNodeWithTag("media-title").assertTextEquals("Chưa kết nối USB")
        for (tag in tags.drop(2)) compose.onNodeWithTag(tag).assertIsNotEnabled()
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.CONNECTED) }
        compose.onNodeWithTag("media-next").performClick()
        compose.runOnIdle { assertEquals("session-b" to "next", actions.last()) }
        assertEquals(before.getValue("media-panel"), compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot())
        // Source stays adjacent to a one-line title while the controls keep their reserved position.
        val shortTitle = compose.onNodeWithTag("media-title").getUnclippedBoundsInRoot()
        val shortSubtitle = compose.onNodeWithTag("media-subtitle").getUnclippedBoundsInRoot()
        assertEquals(shortTitle.left, shortSubtitle.left)
        assertTrue((shortSubtitle.top - shortTitle.bottom).value in 4f..6f)
        layouts.clear()
        compose.onNodeWithTag("media-title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val shortLayout = layouts.single()
        assertEquals("Nhạc", shortLayout.layoutInput.text.text)
        assertEquals(1, shortLayout.lineCount)
        val viewportWidth = with(shortLayout.layoutInput.density) { (shortTitle.right - shortTitle.left).toPx() }
        val lineWidth = shortLayout.getLineRight(0) - shortLayout.getLineLeft(0)
        assertTrue("Short title width $lineWidth, viewport $viewportWidth", lineWidth <= viewportWidth + 1f)
        for ((tag, bounds) in before.filterKeys { it != "media-panel" }) {
            val current = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertEquals(bounds.left, current.left)
            assertEquals(bounds.right, current.right)
            assertEquals(bounds.bottom - bounds.top, current.bottom - current.top)
            assertEquals(bounds.top, current.top)
        }
    }

    @Test fun pendingEmptyErrorAndPartialMetadataRemainDistinctWithoutChangingGeometry() {
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED))
        compose.setContent { USBDeckTheme { MediaWidget(state.value, Modifier.size(340.dp, 190.dp)) } }
        val bounds = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("media-title").assertTextEquals("Đang đồng bộ media")
        compose.onNodeWithText("Chưa có nội dung đang phát").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(mediaError = "Không đọc được danh sách phiên media Windows.") }
        compose.onNodeWithTag("media-title").assertTextEquals("Lỗi đọc media")
        compose.onNodeWithText("Không đọc được danh sách phiên media Windows.", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(mediaError = null,
            media = ComputerMedia(false, "", "", "", "unknown", 1)) }
        compose.onNodeWithTag("media-title").assertTextEquals("Chưa có nội dung đang phát")
        compose.runOnIdle { state.value = state.value.copy(media = media.copy(artist = "", source = "", title = "Chỉ có tiêu đề")) }
        compose.onNodeWithTag("media-title").assertTextEquals("Chỉ có tiêu đề")
        compose.runOnIdle { state.value = state.value.copy(media = media.copy(title = "", artist = "", source = "Google Chrome")) }
        compose.onNodeWithTag("media-title").assertTextEquals("Không có thông tin tiêu đề")
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST, media = null) }
        compose.onNodeWithTag("media-title").assertTextEquals("Chưa kết nối USB")
        for (tag in listOf("media-previous", "media-play-pause", "media-next")) compose.onNodeWithTag(tag).assertIsNotEnabled()
        assertEquals(bounds, compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot())
    }

    @Test fun largeTextAndLongSubtitleFitInShortLandscapeCardWithoutScrolling() {
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                        MediaWidget(UsbUiState(connection = UsbConnectionState.CONNECTED,
                            media = media.copy(artist = "Tên nghệ sĩ hoặc tên kênh rất dài cần rút gọn")), Modifier.size(360.dp, 82.dp))
                    }
                }
            }
        }
        val card = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        for (tag in listOf("media-title", "media-subtitle", "media-previous", "media-play-pause", "media-next")) {
            val bounds = compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag: $bounds; $card", bounds.left >= card.left && bounds.right <= card.right && bounds.top >= card.top && bounds.bottom <= card.bottom)
        }
        compose.onNodeWithTag("media-status").assertDoesNotExist()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
    }
}
