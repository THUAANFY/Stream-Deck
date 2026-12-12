package com.phi.usbdeck.controls

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.ComputerVolume
import com.phi.usbdeck.ComputerBrightness
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.dashboard.DashboardScreen
import com.phi.usbdeck.ui.theme.USBDeckTheme
import com.phi.usbdeck.ui.theme.DeckFonts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickControlsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun landscape() {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        compose.waitUntil(5000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
    }

    private val quickButtons = SemanticsMatcher("quick buttons") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("quick-button:") == true
    }
    private val verticalScroll = SemanticsMatcher("vertical scrolling") {
        it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
    }
    private val placeholders = SemanticsMatcher("empty quick slots") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("quick-placeholder:") == true
    }

    @Test fun eightByThreeSquareGridFitsTwoEightNineEighteenAndTwentyFour() {
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED))
        val longName = "Mở phần mềm Windows với tên rất dài cần rút gọn có dấu".take(60)
        // Optional real thumbnails from the connected user's existing icon store; no raster fixtures are generated.
        val photo = InstrumentationRegistry.getArguments().getString("buttonIcon")
        val secondPhoto = InstrumentationRegistry.getArguments().getString("secondIcon")
        var clicked: String? = null
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        QuickControls(state.value, { clicked = it }, Modifier.size(640.dp, 280.dp))
                    }
                }
            }
        }
        var referenceWidth = 0f
        var referenceHeight = 0f
        for (count in listOf(0, 1, 2, 8, 9, 18, 23, 24, 0, 2, 23, 25)) {
            compose.runOnIdle {
                state.value = state.value.copy(buttons = List(count) {
                    QuickButton("id-$it", if (count == 2) (if (it == 0) "YouTube" else "File") else if (it == 0) longName else "Nút $it",
                        "app", it, actionType = if (count == 2 && it == 1) "explorer" else "application",
                        imageData = if (count == 2 && it == 1) null else when (it % 3) { 0 -> photo; 1 -> secondPhoto; else -> null })
                }.reversed())
            }
            compose.onAllNodes(quickButtons).assertCountEquals(minOf(24, count))
            compose.onAllNodes(placeholders).assertCountEquals(24 - minOf(24, count))
            compose.onAllNodes(verticalScroll).assertCountEquals(0)
            val slotGrid = compose.onNodeWithTag("quick-grid").getUnclippedBoundsInRoot()
            val slotArea = compose.onNodeWithTag("quick-grid-area").getUnclippedBoundsInRoot()
            assertTrue(slotGrid.top >= slotArea.top && slotGrid.bottom <= slotArea.bottom)
            val slots = (0 until 24).map { index ->
                val tag = if (index < count) "quick-button:id-$index" else "quick-placeholder:$index"
                compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            }
            slots.forEachIndexed { index, slot ->
                assertEquals((slots[0].right - slots[0].left).value, (slot.right - slot.left).value, 0.1f)
                assertEquals((slot.right - slot.left).value, (slot.bottom - slot.top).value, 0.1f)
                assertTrue(slot.left >= slotGrid.left && slot.right <= slotGrid.right && slot.bottom <= slotGrid.bottom)
                assertEquals(slots[index / 8 * 8].top.value, slot.top.value, 0.1f)
                assertEquals(slots[index % 8].left.value, slot.left.value, 0.1f)
                if (index >= count) {
                    val placeholder = compose.onNodeWithTag("quick-placeholder:$index")
                    assertTrue(placeholder.fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick) == null)
                    val plus = compose.onNodeWithTag("quick-placeholder-icon:$index", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    // Center alignment may round half a physical pixel on either axis.
                    assertEquals(slot.left.value + slot.right.value, plus.left.value + plus.right.value, 1f)
                    assertEquals(slot.top.value + slot.bottom.value, plus.top.value + plus.bottom.value, 1f)
                }
            }
            if (count < 24) {
                compose.onNodeWithTag("quick-placeholder:23").performTouchInput { click() }
                compose.runOnIdle { assertEquals(null, clicked) }
            }
            if (count > 0) {
                val grid = compose.onNodeWithTag("quick-grid").getUnclippedBoundsInRoot()
                val area = compose.onNodeWithTag("quick-grid-area").getUnclippedBoundsInRoot()
                assertEquals(area.left.value + area.right.value, grid.left.value + grid.right.value, 1f)
                assertTrue(grid.top >= area.top && grid.bottom <= area.bottom)
                val cells = (0 until minOf(count, 24)).map { index ->
                    compose.onNodeWithTag("quick-button:id-$index").assertIsDisplayed().getUnclippedBoundsInRoot()
                }
                if (count == 1) { referenceWidth = (cells[0].right - cells[0].left).value; referenceHeight = (cells[0].bottom - cells[0].top).value }
                cells.forEachIndexed { index, cell ->
                    assertTrue(cell.left >= grid.left && cell.right <= grid.right && cell.top >= grid.top && cell.bottom <= grid.bottom)
                    assertEquals((cell.right - cell.left).value, (cell.bottom - cell.top).value, 0.1f)
                    assertEquals(referenceWidth, (cell.right - cell.left).value, 0.1f)
                    assertEquals(referenceHeight, (cell.bottom - cell.top).value, 0.6f)
                    if (index % 8 > 0) { assertTrue(cell.left > cells[index - 1].left); assertEquals(cells[index - 1].top.value, cell.top.value, 0.6f) }
                    if (index >= 8) assertTrue(cell.top > cells[index - 8].top)
                    val icon = compose.onNodeWithTag("quick-icon:id-$index", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    val label = compose.onNodeWithTag("quick-label:id-$index", useUnmergedTree = true).getUnclippedBoundsInRoot()
                    assertEquals((cell.top.value + cell.bottom.value) / 2, (icon.top.value + label.bottom.value) / 2, 0.75f)
                    assertEquals(cell.left.value + cell.right.value, icon.left.value + icon.right.value, 1f)
                    assertTrue(icon.bottom < label.top)
                    assertEquals(icon.right.value - icon.left.value, icon.bottom.value - icon.top.value, 0.6f)
                    val iconRatio = (icon.bottom.value - icon.top.value) / (cell.bottom.value - cell.top.value)
                    assertTrue("Icon ratio: $iconRatio", iconRatio in 0.42f..0.48f)
                    assertTrue(label.top.value - icon.bottom.value in 4f..6.5f)
                    assertTrue(icon.top.value - cell.top.value >= 3f && cell.bottom.value - label.bottom.value >= 3f)
                    if (index % 8 > 0) {
                        val previousIcon = compose.onNodeWithTag("quick-icon:id-${index - 1}", useUnmergedTree = true).getUnclippedBoundsInRoot()
                        val previousLabel = compose.onNodeWithTag("quick-label:id-${index - 1}", useUnmergedTree = true).getUnclippedBoundsInRoot()
                        assertEquals(previousIcon.top.value, icon.top.value, 0.6f)
                        assertEquals(previousLabel.top.value, label.top.value, 0.6f)
                        assertEquals(previousLabel.bottom.value, label.bottom.value, 0.6f)
                    }
                }
                if (count == 2) {
                    val youtube = mutableListOf<TextLayoutResult>()
                    val file = mutableListOf<TextLayoutResult>()
                    compose.onNodeWithText("YouTube", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(youtube) }
                    compose.onNodeWithText("File", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(file) }
                    assertEquals(youtube.single().firstBaseline, file.single().firstBaseline, 0.5f)
                    assertEquals(DeckFonts.Content, youtube.single().layoutInput.style.fontFamily)
                    assertEquals(DeckFonts.Content, file.single().layoutInput.style.fontFamily)
                }
            }
            compose.runOnIdle { assertEquals(count, state.value.buttons.size) }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(longName, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertTrue(layouts.single().layoutInput.style.fontSize.value <= 11f)
        assertEquals(DeckFonts.Content, layouts.single().layoutInput.style.fontFamily)
        assertTrue(layouts.single().isLineEllipsized(layouts.single().lineCount - 1))
        val before = compose.onNodeWithTag("quick-button:id-0").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("quick-button:id-0").performClick()
        compose.runOnIdle { assertEquals("id-0", clicked); state.value = state.value.copy(pendingButtonIds = setOf("id-0"), actionMessage = "Đang chờ kết quả…") }
        compose.onNodeWithTag("quick-button:id-0").assertIsNotEnabled()
        compose.onNodeWithTag("quick-button:id-1").assertIsEnabled()
        assertEquals(before, compose.onNodeWithTag("quick-button:id-0").getUnclippedBoundsInRoot())
        compose.runOnIdle { state.value = state.value.copy(pendingButtonIds = emptySet(),
            buttonFeedback = mapOf("id-0" to com.phi.usbdeck.ButtonFeedback(false, "Không tìm thấy ứng dụng"))) }
        compose.onNodeWithTag("quick-button:id-0").assertIsEnabled()
        assertEquals(before, compose.onNodeWithTag("quick-button:id-0").getUnclippedBoundsInRoot())
        compose.runOnIdle { state.value = state.value.copy(connection = UsbConnectionState.LOST, pendingButtonIds = emptySet(), actionMessage = "Mất kết nối") }
        compose.onNodeWithTag("quick-button:id-1").assertIsNotEnabled()
        compose.onAllNodes(quickButtons).assertCountEquals(24)
    }

    @Test fun volumeAndBrightnessDragsLockPagerUntilReleaseThenPageSwipeWorks() {
        val values = mutableListOf<Int>()
        val brightnessValues = mutableListOf<Int>()
        var finished = false
        var brightnessFinished = false
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize()) {
                    DashboardScreen(UsbUiState(connection = UsbConnectionState.CONNECTED, volume = ComputerVolume(50, false, 1),
                        brightness = ComputerBrightness(true, 50, "Màn hình thử", null, 1)),
                        {}, { values.add(it) }, { finished = true }, {}, {}, Modifier.size(640.dp, 280.dp),
                        onBrightnessChange = { brightnessValues.add(it) }, onBrightnessChangeFinished = { brightnessFinished = true })
                }
            }
        }
        compose.onNodeWithTag("volume-slider").performTouchInput {
            down(Offset(width * 0.5f, height - 1f))
            moveTo(Offset(width * 0.7f, 1f), delayMillis = 250)
        }
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        compose.onNodeWithContentDescription("Trang 2").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, values.first()); assertEquals(100, values.last()) }
        compose.onNodeWithTag("volume-slider").performTouchInput { up() }
        compose.runOnIdle { assertTrue(finished) }
        compose.onNodeWithTag("brightness-slider").performTouchInput {
            down(Offset(width * 0.5f, height - 1f))
            moveTo(Offset(width * 0.7f, 1f), delayMillis = 250)
        }
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        compose.onNodeWithContentDescription("Trang 2").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, brightnessValues.first()); assertEquals(100, brightnessValues.last()) }
        compose.onNodeWithTag("brightness-slider").performTouchInput { up() }
        compose.runOnIdle { assertTrue(brightnessFinished) }
        compose.onNodeWithContentDescription("Trang 2").assertIsEnabled()
        compose.onNodeWithTag("volume-slider").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(37f)) }
        compose.onNodeWithTag("brightness-slider").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(63f)) }
        compose.runOnIdle { assertEquals(37, values.last()); assertEquals(63, brightnessValues.last()) }
        compose.onNodeWithTag("deck-pager").performTouchInput {
            swipe(Offset(width * 0.9f, height * 0.96f), Offset(width * 0.1f, height * 0.96f), 350)
        }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        compose.onAllNodes(verticalScroll).assertCountEquals(0)
    }

    @Test fun shortLandscapeWithLargeTextKeepsMediaAndBothControlsInsidePage() {
        val state = mutableStateOf(UsbUiState(connection = UsbConnectionState.CONNECTED, volume = ComputerVolume(50, false, 1)))
        compose.setContent {
            USBDeckTheme {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        DashboardScreen(state.value,
                            {}, {}, {}, {}, {}, Modifier.size(640.dp, 240.dp))
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Đồng hồ").assertIsDisplayed()
        compose.onNodeWithTag("phone-battery").assertIsDisplayed()
        compose.onNodeWithTag("volume-slider").assertIsDisplayed()
        val page = compose.onNodeWithTag("overview-page").getUnclippedBoundsInRoot()
        val clock = compose.onNodeWithTag("clock-card").getUnclippedBoundsInRoot()
        val device = compose.onNodeWithTag("device-zone").getUnclippedBoundsInRoot()
        val media = compose.onNodeWithTag("media-panel").getUnclippedBoundsInRoot()
        val mixer = compose.onNodeWithTag("mixer-zone").getUnclippedBoundsInRoot()
        val volume = compose.onNodeWithTag("volume-panel").getUnclippedBoundsInRoot()
        val brightness = compose.onNodeWithTag("brightness-panel").getUnclippedBoundsInRoot()
        val battery = compose.onNodeWithTag("phone-battery").getUnclippedBoundsInRoot()
        val usb = compose.onNodeWithTag("overview-usb").getUnclippedBoundsInRoot()
        assertTrue(device.right < media.left && media.right < mixer.left)
        assertTrue(volume.right < brightness.left)
        assertEquals(volume.top.value, brightness.top.value, 0.6f)
        assertEquals(volume.bottom.value, brightness.bottom.value, 0.6f)
        assertTrue(clock.bottom < battery.top && battery.bottom < usb.top)
        assertTrue(battery.left >= device.left && usb.right <= device.right)
        val dots = compose.onNodeWithTag("page-indicators").getUnclippedBoundsInRoot()
        for (tag in listOf("clock-panel", "media-panel", "volume-panel", "brightness-panel", "phone-battery", "overview-usb")) {
            val bounds = compose.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag: $bounds", bounds.left >= page.left && bounds.right <= page.right && bounds.top >= page.top && bounds.bottom <= dots.top)
        }
        compose.onNodeWithTag("month-calendar").assertDoesNotExist()
        compose.onAllNodes(verticalScroll).assertCountEquals(0)
        val textNodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.config.getOrNull(SemanticsProperties.TestTag) != "media-title" }
        textNodes.forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.forEach { assertTrue("Clipped text: '${it.layoutInput.text}', tag=${node.config.getOrNull(SemanticsProperties.TestTag)}", !it.hasVisualOverflow) }
        }
        compose.runOnIdle { state.value = state.value.copy(buttons = List(24) { QuickButton("compact-$it", "Nút $it", "app", it) }) }
        compose.onNodeWithContentDescription("Trang 2").performClick()
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        compose.onNodeWithTag("deck-header").assertIsDisplayed()
        val footer = compose.onNodeWithTag("page-indicators").getUnclippedBoundsInRoot()
        val grid = compose.onNodeWithTag("quick-grid").getUnclippedBoundsInRoot()
        compose.onAllNodes(quickButtons).assertCountEquals(24)
        repeat(24) { index ->
            val cell = compose.onNodeWithTag("quick-button:compact-$index").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("Cell $index: $cell; grid=$grid; footer=$footer",
                cell.top >= grid.top && cell.bottom <= grid.bottom && cell.bottom <= footer.top)
        }
        compose.onAllNodes(verticalScroll).assertCountEquals(0)
    }
}
