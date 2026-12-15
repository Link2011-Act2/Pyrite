package jp.linkserver.projectpyrite

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.filters.SdkSuppress
import jp.linkserver.pyrite.screen.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 34)
class PredictiveScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val dispatcher get() = compose.activity.onBackPressedDispatcher
    private var page by mutableIntStateOf(0)
    private var child by mutableStateOf(false)
    private var visits = 0
    private var pops = 0
    private var input = ""

    private fun setup() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { TestHost() }
        }
        compose.runOnIdle { page = 1 }
        compose.waitForIdle()
    }

    @Composable
    private fun TestHost() {
        PyriteScreenTransition(
            targetState = page,
            direction = { _, _ -> PyriteNavigationDirection.Forward },
            backTarget = if (page == 1) 0 else null,
            onBack = { pops++; page = 0 }
        ) { shown ->
            if (shown == 0) {
                var saved by rememberSaveable { mutableStateOf("") }
                LaunchedEffect(Unit) {
                    visits++
                    input = saved
                    saved = "draft"
                }
            }
            BackHandler(child && shown == 1) { child = false }
            Box(Modifier.fillMaxSize().background(if (shown == 0) Color.Green else Color.Red))
        }
    }

    private fun start(edge: Int = BackEventCompat.EDGE_LEFT) {
        compose.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, edge))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(300f, 500f, .8f, edge))
        }
        compose.waitForIdle()
    }

    @Test fun previewActuallyDrawsParentWithoutComposingItAndCommitsOnce() {
        setup()
        start()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val edge = pixels[pixels.width / 20, pixels.height / 2]
        assertTrue("Expected dimmed green parent, got $edge", edge.green > edge.red && edge.green < 1f)
        assertEquals(1, visits)
        assertEquals(0, pops)
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.runOnIdle { assertEquals(1, page) }
        start(BackEventCompat.EDGE_RIGHT)
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.runOnIdle {
            assertEquals(0, page)
            assertEquals(1, pops)
            assertEquals(2, visits)
            assertEquals("draft", input)
            assertFalse(dispatcher.hasEnabledCallbacks())
        }
    }

    @Test fun externalNavigationInvalidatesGesture() {
        setup()
        start()
        compose.runOnIdle { page = 2 }
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.runOnIdle {
            assertEquals(2, page)
            assertEquals(0, pops)
        }
    }

    @Test fun childConsumesFirstAndProgressFreeBackFallsThrough() {
        setup()
        compose.runOnIdle { child = true }
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.runOnIdle {
            assertFalse(child)
            assertEquals(0, pops)
            dispatcher.onBackPressed()
        }
        compose.runOnIdle { assertEquals(1, pops) }
    }

    @Test fun nonEdgeProgressIsAnimatedAndCanReverse() {
        setup()
        start(BackEventCompat.EDGE_NONE)
        compose.runOnIdle {
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_NONE))
            dispatcher.dispatchOnBackCancelled()
        }
        compose.runOnIdle { assertEquals(0, pops) }
    }

    @Test fun bothPhysicalEdgesFollowThePlatformPathInRtl() {
        setup()
        val curve = android.view.animation.PathInterpolator(.1f, .1f, 0f, 1f)
        for (edge in listOf(BackEventCompat.EDGE_LEFT, BackEventCompat.EDGE_RIGHT)) {
            compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, edge)) }
            for (raw in listOf(.25f, .5f, .75f, 1f, .25f)) {
                compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 300f, raw, edge)) }
                val pixels = compose.onRoot().captureToImage().toPixelMap()
                val x = (0 until pixels.width).first {
                    val pixel = pixels[it, pixels.height / 2]
                    pixel.red > .95f && pixel.green < .05f
                }
                val end = if (edge == BackEventCompat.EDGE_RIGHT) pixels.width * .075f
                    else pixels.width * .15f - 8f * compose.activity.resources.displayMetrics.density
                assertEquals(end * curve.getInterpolation(raw), x.toFloat(), 1.5f)
            }
            compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        }
        compose.runOnIdle { assertEquals(0, pops) }
    }
}
