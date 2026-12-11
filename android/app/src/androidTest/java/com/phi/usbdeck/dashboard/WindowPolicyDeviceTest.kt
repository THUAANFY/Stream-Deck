package com.phi.usbdeck.dashboard

import android.view.WindowManager
import android.view.View
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phi.usbdeck.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WindowPolicyDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun assertForegroundPolicy() {
        compose.waitUntil(8000) {
            val decor = compose.activity.window.decorView
            if (Build.VERSION.SDK_INT >= 30) {
                val insets = ViewCompat.getRootWindowInsets(decor)
                insets != null && !insets.isVisible(WindowInsetsCompat.Type.statusBars()) &&
                    insets.isVisible(WindowInsetsCompat.Type.navigationBars())
            } else {
                // Legacy stable layout insets can still contain the hidden bar's size.
                @Suppress("DEPRECATION")
                val visibility = decor.systemUiVisibility
                visibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0 && visibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0
            }
        }
        compose.runOnIdle {
            assertTrue(compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        }
    }

    @Test fun statusBarHiddenNavigationKeptAndScreenFlagFollowsActivityOnBothPages() {
        assertForegroundPolicy()
        val window = compose.activity.window
        val insets = ViewCompat.getRootWindowInsets(window.decorView)!!
        val safe = insets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.captionBar())
        val stableTop = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top
        val content = compose.onNodeWithTag("deck-content").fetchSemanticsNode().boundsInRoot
        val dots = compose.onNodeWithTag("page-indicators").fetchSemanticsNode().boundsInRoot
        assertTrue(content.top >= safe.top && dots.bottom <= window.decorView.height - safe.bottom)
        if (safe.top == 0 && stableTop > 0) assertTrue("Old status-bar padding remains", content.top < stableTop)
        compose.onNodeWithContentDescription("Trang 2").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithContentDescription("Trang 2").assertIsSelected()
        assertForegroundPolicy()
        compose.runOnIdle { WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.statusBars()) }
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.onActivity { activity ->
            assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertForegroundPolicy()
        compose.onNodeWithContentDescription("Trang 1").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithContentDescription("Trang 1").assertIsSelected()
        assertForegroundPolicy()
    }
}
