package com.phi.usbdeck.controls

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.ui.theme.USBDeckTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentHashMap

@RunWith(AndroidJUnit4::class)
class MusicTitleDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun shortNamesStayCenteredLongNamesUseOneFullLineAndMoveOnlyWhileActive() {
        val names = listOf("Nhạc", "Bài hát rất dài có dấu tiếng Việt để đọc trọn vẹn khi chạy ngang",
            "Album và playlist tuyển chọn những ca khúc yêu thích dành cho ngày cuối tuần")
        var active by mutableStateOf(false)
        var revision by mutableIntStateOf(0)
        compose.setContent { USBDeckTheme {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEachIndexed { index, name ->
                    val description = revision.toString()
                    MusicTitle(name, active, Modifier.width(100.dp).height(35.dp).testTag("name-$index")
                        .semantics { stateDescription = description })
                }
            }
        } }
        val initial = names.indices.map { compose.onNodeWithTag("name-$it").getUnclippedBoundsInRoot() }
        names.forEachIndexed { index, name ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(name, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val result = layouts.single()
            assertEquals(name, result.layoutInput.text.text)
            assertEquals(1, result.lineCount)
            assertFalse(result.isLineEllipsized(0))
            assertFalse(result.layoutInput.softWrap)
            if (index == 0) {
                val text = compose.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val slot = initial[index]
                assertEquals(((slot.left + slot.right) / 2).value, ((text.left + text.right) / 2).value, 0.6f)
            }
        }
        compose.mainClock.autoAdvance = false
        // Observe animated float state in this isolated text-only composition. No pixel capture
        // or product test hook is needed to confirm both overflow titles actually animate.
        val moving = ConcurrentHashMap<Any, Float>()
        val previous = ConcurrentHashMap<Any, Float>()
        val observer = Snapshot.registerApplyObserver { changed, _ ->
            changed.forEach { value ->
                val number = (value as? State<*>)?.value as? Float
                if (number != null) {
                    val old = previous.put(value, number)
                    if (old != null && kotlin.math.abs(number - old) > 0.01f) moving[value] = number
                }
            }
        }
        try {
            compose.runOnIdle { active = true }
            compose.mainClock.advanceTimeBy(500)
            assertTrue("initial reading pause", moving.isEmpty())
            compose.mainClock.advanceTimeBy(1200)
            assertTrue("multiple long names start without focus or touch", moving.values.count { it > 1f } >= 2)
            names.indices.forEach { index ->
                assertEquals(initial[index], compose.onNodeWithTag("name-$index").getUnclippedBoundsInRoot())
            }
            moving.clear()
            compose.runOnIdle { revision++ }
            compose.mainClock.advanceTimeBy(200)
            assertTrue("unrelated recomposition does not restart the initial pause", moving.values.count { it > 1f } >= 2)
            compose.runOnIdle { active = false }
            compose.mainClock.advanceTimeBy(200)
            moving.clear()
            compose.mainClock.advanceTimeBy(2000)
            assertTrue("hidden titles stop animating", moving.isEmpty())
        } finally {
            observer.dispose()
            compose.runOnIdle { active = false }
            compose.mainClock.autoAdvance = true
        }
    }
}
