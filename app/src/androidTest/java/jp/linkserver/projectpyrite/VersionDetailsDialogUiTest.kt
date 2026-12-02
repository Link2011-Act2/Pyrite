package jp.linkserver.projectpyrite

import android.content.res.Configuration
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import jp.linkserver.pyrite.about.VersionDetailsDialog
import jp.linkserver.pyrite.theme.PyriteFonts
import jp.linkserver.pyrite.theme.PyriteStyle
import jp.linkserver.pyrite.theme.PyriteTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class VersionDetailsDialogUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val version = "2.2.0-IntDev_rev3"
    private val codename = "Epica"
    private val build = "Epica-d2.2.0-20261202-abc123"
    private val dialog get() = compose.onNodeWithTag("version_details_dialog")

    @Test fun expressiveLightEnglish() = verifyDialog(PyriteStyle.Material3Expressive, false, "en")
    @Test fun expressiveLightJapanese() = verifyDialog(PyriteStyle.Material3Expressive, false, "ja")
    @Test fun expressiveDarkEnglish() = verifyDialog(PyriteStyle.Material3Expressive, true, "en")
    @Test fun expressiveDarkJapanese() = verifyDialog(PyriteStyle.Material3Expressive, true, "ja")
    @Test fun nothingLightEnglish() = verifyDialog(PyriteStyle.Nothing, false, "en")
    @Test fun nothingLightJapanese() = verifyDialog(PyriteStyle.Nothing, false, "ja")
    @Test fun nothingDarkEnglish() = verifyDialog(PyriteStyle.Nothing, true, "en")
    @Test fun nothingDarkJapanese() = verifyDialog(PyriteStyle.Nothing, true, "ja")

    @Test fun narrowExpressiveLightEnglish() = verifyNarrow(PyriteStyle.Material3Expressive, false, "en")
    @Test fun narrowExpressiveDarkJapanese() = verifyNarrow(PyriteStyle.Material3Expressive, true, "ja")
    @Test fun narrowNothingLightEnglish() = verifyNarrow(PyriteStyle.Nothing, false, "en")
    @Test fun narrowNothingDarkJapanese() = verifyNarrow(PyriteStyle.Nothing, true, "ja")

    @Test fun allPersonalitiesInEnglishAndJapanese() {
        var language by mutableStateOf("en")
        var number by mutableStateOf<Int?>(null)
        compose.setContent {
            Localized(language) { PyriteTheme { Details(number, {}) } }
        }
        for ((locale, names) in listOf(
            "en" to listOf("Innocent", "Mad", "Composed", "Vivacious", "Depressed"),
            "ja" to listOf("純粋", "狂気", "冷静", "活発", "憂鬱"),
        )) {
            compose.runOnIdle { language = locale }
            names.forEachIndexed { index, name ->
                compose.runOnIdle { number = index + 1 }
                value("personality").assertTextEquals(name)
            }
        }
        for (invalid in listOf(null, -1, 0, 6, Int.MAX_VALUE)) {
            compose.runOnIdle { number = invalid }
            value("personality").assertDoesNotExist()
            value("codename").assertTextEquals(codename)
        }
    }

    @Test fun longPressSelectsTheValue() {
        compose.setContent { PyriteTheme { Details(4, {}) } }
        val selectionHandle = SemanticsMatcher("text selection handle") { node ->
            node.config.any { (key, _) -> key.name == "SelectionHandleInfo" }
        }
        val handles = compose.onAllNodes(selectionHandle, useUnmergedTree = true)
        handles.assertCountEquals(0)
        value("codename").performTouchInput { longClick() }
        handles.assertCountEquals(2)
    }

    @Test fun backAndOutsideTapDismissTheDialog() {
        var visible by mutableStateOf(true)
        var dismissals = 0
        compose.setContent {
            PyriteTheme {
                if (visible) Details(4, {
                    dismissals++
                    visible = false
                }, Modifier.width(280.dp))
            }
        }
        dialog.assertIsDisplayed()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        dialog.assertDoesNotExist()
        compose.runOnIdle { visible = true }
        dialog.assertIsDisplayed()

        val y = compose.activity.resources.displayMetrics.heightPixels / 2f
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 5f, y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        dialog.assertDoesNotExist()
        compose.runOnIdle { assertEquals(2, dismissals) }
    }

    private fun verifyDialog(style: PyriteStyle, dark: Boolean, language: String) {
        val family = FontFamily.Serif
        compose.setContent {
            Localized(language) {
                PyriteTheme(PyriteFonts(title = family), style, dark, dynamicColor = false) {
                    var visible by remember { mutableStateOf(true) }
                    if (visible) Details(4, { visible = false })
                }
            }
        }
        val title = if (language == "ja") "バージョン詳細" else "Version details"
        val labels = if (language == "ja") {
            listOf("バージョン", "コードネーム", "内部バージョン番号", "ビルド番号")
        } else {
            listOf("Version", "Codename", "Internal version code", "Build number")
        }
        labels.forEach { compose.onNodeWithText(it).assertExists() }
        val values = listOf("version" to version, "codename" to codename, "code" to "18", "build" to build)
        for ((tag, text) in values) value(tag).performScrollTo().assertTextEquals(text)
        value("personality").performScrollTo().assertTextEquals(if (language == "ja") "活発" else "Vivacious")
        val bounds = values.map { (tag, _) -> value(tag).getUnclippedBoundsInRoot() }
        assertTrue(bounds.zipWithNext().all { (first, second) -> first.bottom <= second.top })
        val personalityBounds = value("personality").getUnclippedBoundsInRoot()
        assertTrue(bounds[1].right <= personalityBounds.left && personalityBounds.top < bounds[1].bottom)
        assertEquals(FontFamily.SansSerif, layout(compose.onNodeWithText(title)).layoutInput.style.fontFamily)
        assertEquals(family, layout(value("codename")).layoutInput.style.fontFamily)
        assertHierarchy()

        for (text in listOf("性格抽選", "Personality roulette", "#4", "Seed", "シード")) {
            compose.onNodeWithText(text, substring = true).assertDoesNotExist()
        }
        value("seed").assertDoesNotExist()
        value("version").performScrollTo()
        capture("${style.name}-${if (dark) "dark" else "light"}-$language")
        close(language)
    }

    private fun verifyNarrow(style: PyriteStyle, dark: Boolean, language: String) {
        val longCodename = "LongCodename".repeat(3)
        val longBuild = "Epica-d2.2.0-" + "0123456789abcdef".repeat(12)
        compose.setContent {
            val parentComposition = rememberCompositionContext()
            // Dialog windows use the host View's Android configuration.
            AndroidView(modifier = Modifier.fillMaxSize(), factory = {
                val scaledContext = ContextThemeWrapper(compose.activity, 0).apply {
                    applyOverrideConfiguration(Configuration(compose.activity.resources.configuration).apply {
                        setLocale(Locale.forLanguageTag(language))
                        fontScale = 2f
                    })
                }
                ComposeView(scaledContext).apply {
                    setParentCompositionContext(parentComposition)
                    setContent {
                        PyriteTheme(style, dark, dynamicColor = false) {
                            var visible by remember { mutableStateOf(true) }
                            if (visible) Details(4, { visible = false },
                                Modifier.width(280.dp).heightIn(max = 420.dp), longCodename, longBuild)
                        }
                    }
                }
            })
        }
        val name = "narrow-${style.name}-$language"
        val bounds = dialog.getUnclippedBoundsInRoot()
        assertEquals(280.dp, bounds.right - bounds.left)
        capture("$name-top")
        assertWrapped("version", version)
        assertWrapped("codename", longCodename)
        value("personality").performScrollTo().assertIsDisplayed()
        assertTrue(value("codename").getUnclippedBoundsInRoot().bottom <= value("personality").getUnclippedBoundsInRoot().top)
        assertHierarchy()
        assertWrapped("build", longBuild)
        capture("$name-bottom")
        val content = value("content")
        content.performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> scrollBy(0f, 10_000f) }
        val range = content.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(range.maxValue(), range.value(), 0.001f)
        capture("$name-end")
        close(language)
    }

    @Composable
    private fun Details(number: Int?, dismiss: () -> Unit, modifier: Modifier = Modifier,
                        name: String = codename, buildNumber: String = build) {
        VersionDetailsDialog(version, name, 18, buildNumber, dismiss, modifier, number)
    }

    @Composable
    private fun Localized(language: String, content: @Composable () -> Unit) {
        val parent = LocalConfiguration.current
        val context = LocalContext.current
        val config = remember(parent, language) {
            Configuration(parent).apply { setLocale(Locale.forLanguageTag(language)) }
        }
        val localized = remember(context, config) { context.createConfigurationContext(config) }
        CompositionLocalProvider(
            LocalContext provides localized, LocalConfiguration provides config,
            LocalResources provides localized.resources, content = content,
        )
    }

    private fun value(tag: String) = compose.onNodeWithTag("version_details_$tag")

    private fun assertHierarchy() {
        val name = layout(value("codename"))
        val personality = layout(value("personality"))
        assertEquals(layout(value("version")).layoutInput.style.fontSize, name.layoutInput.style.fontSize)
        assertTrue(name.layoutInput.style.fontSize.value > personality.layoutInput.style.fontSize.value)
        assertFalse(name.hasVisualOverflow)
        assertFalse(personality.hasVisualOverflow)
    }

    private fun assertWrapped(tag: String, expected: String) {
        val result = layout(value(tag).performScrollTo().assertTextEquals(expected))
        assertEquals(2f, result.layoutInput.density.fontScale, 0.001f)
        assertTrue("$tag must wrap", result.lineCount > 1)
        assertFalse("$tag must remain fully readable", result.hasVisualOverflow)
    }

    private fun layout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun close(language: String) {
        val config = Configuration(compose.activity.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        }
        val ok = compose.activity.createConfigurationContext(config).getString(android.R.string.ok)
        compose.onNodeWithText(ok).assertIsDisplayed().performClick()
        dialog.assertDoesNotExist()
    }

    private fun capture(name: String) {
        val phase = InstrumentationRegistry.getArguments().getString("versionDetailsPhase", "current")
        val bitmap = dialog.captureToImage().asAndroidBitmap()
        try {
            saveScreenshot(compose.activity, "version-details-$phase-$name", bitmap)
        } finally {
            bitmap.recycle()
        }
    }
}
