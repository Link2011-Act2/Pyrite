package jp.linkserver.projectpyrite

import android.content.ComponentCallbacks2
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.Lifecycle
import androidx.test.filters.SdkSuppress
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenTransition
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 34)
class PreviewLifecycleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dispatcher get() = rule.activity.onBackPressedDispatcher
    private var page by mutableIntStateOf(0)
    private var blocked by mutableStateOf(false)
    private var dark by mutableStateOf(false)
    private var middleColor by mutableStateOf(Color.Red)
    private var pops = 0

    private fun setup() {
        rule.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                PyriteScreenTransition(
                    targetState = page,
                    direction = { _, _ -> PyriteNavigationDirection.Forward },
                    backTarget = (page - 1).takeIf { it >= 0 && !blocked },
                    onBack = { pops++; page-- },
                    isRoot = page == 0,
                    recordingEnabled = page < 2,
                    transitionSpec = { EnterTransition.None togetherWith ExitTransition.None }
                ) {
                    val color = when (it) { 0 -> Color.Green; 1 -> middleColor; else -> Color.Blue }
                    Box(Modifier.fillMaxSize().background(color))
                }
            }
        }
        rule.runOnIdle { page = 1 }
        rule.waitForIdle()
    }

    private fun start() = rule.runOnIdle {
        dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, 0))
        dispatcher.dispatchOnBackProgressed(BackEventCompat(400f, 300f, .8f, 0))
    }

    private fun edge(): Color {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        return pixels[2, pixels.height / 2]
    }

    private fun cancel() = rule.runOnIdle { dispatcher.dispatchOnBackCancelled() }

    @Test fun temporarilyDisabledParentSurvivesAndLeafStillPreviewsPreviousScreen() {
        setup()
        rule.runOnIdle { blocked = true }
        rule.runOnIdle {
            assertFalse(dispatcher.hasEnabledCallbacks())
            blocked = false
        }
        start()
        assertTrue(edge().green > 0f)
        cancel()
        rule.runOnIdle { page = 2 }
        start()
        val preview = edge()
        assertTrue(preview.red > 0f && preview.blue == 0f)
        cancel()
        assertEquals(0, pops)
    }

    @Test fun stopDuringGestureKeepsOnlyImmediateReturn() {
        setup()
        rule.runOnIdle { page = 2 }
        start()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertEquals(0, pops)
        assertEquals(Color.Blue, edge())
        // The injected NavigationEventInput has its own lifecycle. Finish the interrupted
        // sequence before sending the next start, just as a system input cancellation does.
        cancel()
        start()
        assertTrue(edge().red > 0f)
        cancel()
        rule.runOnIdle { page = 1 }
        start()
        assertEquals(Color.Red, edge())
        cancel()
    }

    @Test fun themeSwitchInvalidatesOldPixelsAndFallsBack() {
        setup()
        rule.runOnIdle { dark = true }
        start()
        assertEquals(Color.Red, edge())
        rule.runOnIdle {
            dispatcher.onBackPressed()
            assertEquals(1, pops)
        }
    }

    @Test fun trimmingDuringGestureKeepsDisplayedImageUntilCancel() {
        setup()
        start()
        val parent = edge()
        assertTrue(parent.green > 0f)
        rule.runOnIdle { rule.activity.application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) }
        assertEquals(parent, edge())
        cancel()
        start()
        assertEquals(Color.Red, edge())
        cancel()
    }

    @Test fun cancellationAndForwardInSameFrameNeverCaptureTransformedPixels() {
        setup()
        start()
        assertTrue(edge().green > 0f)
        rule.runOnIdle {
            dispatcher.dispatchOnBackCancelled()
            page = 2
        }
        start()
        val pixel = edge()
        assertEquals(0f, pixel.green, 0f)
        assertEquals(0, pops)
        cancel()
    }

    @Test fun liveChangeDuringPreviewIsRecordedOutsideTheGestureTransform() {
        setup()
        start()
        rule.runOnIdle { middleColor = Color.Magenta }
        val preview = rule.onRoot().captureToImage().toPixelMap()
        assertEquals(Color.Magenta, preview[preview.width / 2, preview.height / 2])
        assertTrue(preview[2, preview.height / 2].green > 0f)
        rule.runOnIdle {
            dispatcher.dispatchOnBackCancelled()
            page = 2
        }
        start()
        // The left strip must contain the latest, unscaled parent under the scrim.
        // Blue means a miss, red a stale parent and green the grandparent.
        val parent = edge()
        assertTrue(parent.red > 0f && parent.blue > 0f && parent.green == 0f)
        cancel()
        assertEquals(0, pops)
    }
}
