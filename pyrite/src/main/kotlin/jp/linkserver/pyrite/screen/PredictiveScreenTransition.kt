package jp.linkserver.pyrite.screen

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.annotation.RequiresApi

/**
 * [backTarget] is the host's current parent, or null to defer Back. [onBack] must
 * navigate to that parent. A preview only replays previously drawn pixels.
 * [transitionSpec] overrides ordinary navigation (including progress-free Back).
 */
@Composable
fun <T : Any> PyriteScreenTransition(
    targetState: T,
    direction: (initial: T, target: T) -> PyriteNavigationDirection,
    backTarget: T?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any = { it },
    stateHolder: SaveableStateHolder = rememberSaveableStateHolder(),
    transitionSpec: (AnimatedContentTransitionScope<T>.() -> ContentTransform)? = null,
    content: @Composable (T) -> Unit
) {
    PyriteScreenTransition(
        targetState, direction, backTarget, onBack, isRoot = false, modifier = modifier,
        contentKey = contentKey, stateHolder = stateHolder, transitionSpec = transitionSpec, content = content
    )
}

/**
 * [isRoot] discards unreachable previews for this host. Leave false while Back is temporarily
 * blocked. Disable [recordingEnabled] only for screens that cannot themselves be a return target.
 * Neither flag changes Back dispatch or saveable state.
 */
@Composable
fun <T : Any> PyriteScreenTransition(
    targetState: T,
    direction: (initial: T, target: T) -> PyriteNavigationDirection,
    backTarget: T?,
    onBack: () -> Unit,
    isRoot: Boolean,
    recordingEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any = { it },
    stateHolder: SaveableStateHolder = rememberSaveableStateHolder(),
    transitionSpec: (AnimatedContentTransitionScope<T>.() -> ContentTransform)? = null,
    content: @Composable (T) -> Unit
) {
    val current = contentKey(targetState)
    val parent = backTarget?.let(contentKey)
    if (Build.VERSION.SDK_INT < 34) {
        BackHandler(enabled = parent != null && parent != current, onBack = onBack)
        OrdinaryScreenTransition(targetState, direction, modifier, contentKey, stateHolder, transitionSpec, content)
        return
    }

    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val scope = rememberCoroutineScope()
    val callback = remember(view, scope) { ScreenBackCallback(scope, view) }
    val density = LocalDensity.current
    val dark = isSystemInDarkTheme()
    val colors = MaterialTheme.colorScheme
    val background = colors.surface
    val snap = remember(current) { callback.skipTo == current }
    val transition = updateTransition(targetState, label = "screen_transition")
    val settled = transition.currentState == targetState && !transition.isRunning

    DisposableEffect(dispatcher, owner, callback) {
        ProcessPreviews.attach(view.context)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> callback.resume()
                Lifecycle.Event.ON_STOP -> callback.stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        dispatcher?.addCallback(owner, callback)
        onDispose {
            callback.remove()
            callback.clear()
            owner.lifecycle.removeObserver(observer)
            ProcessPreviews.detach(view.context)
        }
    }

    // Themes may construct a new ColorScheme every composition. Compare values, not identity.
    DisposableEffect(callback, density.density, density.fontScale, LocalLayoutDirection.current,
        LocalConfiguration.current, dark, background, colors.onSurface, colors.primary,
        MaterialTheme.typography, MaterialTheme.shapes) {
        onDispose { callback.clear() }
    }

    // Retain the previous screen's layer through the capture SideEffect, even on an
    // immediate switch to a leaf. Once consumed, Compose releases the display list.
    val recording = if (recordingEnabled || callback.recordedFor != null) rememberGraphicsLayer() else null
    SideEffect {
        val old = callback.source
        callback.bind(current, parent, isRoot)
        if (old != current) {
            if (old != null && old == parent && recording != null) callback.capture(old, recording)
            callback.recordedFor = null
        }
        callback.density = density.density
        callback.dark = dark
        callback.settled = settled
        callback.back = onBack
    }

    ScreenSurface(modifier, background, callback) {
        Box(Modifier.fillMaxSize().onSizeChanged { callback.size = it }) {
            BackPreview(callback)
            CurrentScreen(callback, recording, current, settled && recordingEnabled, background) {
                transition.AnimatedContent(
                    transitionSpec = {
                        if (snap) EnterTransition.None togetherWith ExitTransition.None
                        else transitionSpec?.invoke(this) ?: defaultScreenMotion(direction)
                    },
                    contentKey = contentKey
                ) { screen ->
                    stateHolder.SaveableStateProvider(contentKey(screen)) { content(screen) }
                }
            }
            InputBlocker(callback)
        }
    }
}

@RequiresApi(34)
@Composable
private fun ScreenSurface(
    modifier: Modifier, background: Color, callback: ScreenBackCallback, content: @Composable () -> Unit
) {
    // An opaque current screen already paints its own background into the recording.
    val color = if (background.alpha == 1f && callback.image == null) Color.Transparent else background
    Surface(modifier.fillMaxSize(), color = color, contentColor = contentColorFor(background), content = content)
}

@RequiresApi(34)
@Composable
private fun BoxScope.BackPreview(callback: ScreenBackCallback) {
    val image = callback.image ?: return
    Box(Modifier.matchParentSize().backLayer(callback, false).drawBehind { drawImage(image) })
    Box(Modifier.matchParentSize().drawBehind {
        drawRect(Color.Black, alpha = callback.scrim)
    })
}

@RequiresApi(34)
@Composable
private fun CurrentScreen(
    callback: ScreenBackCallback,
    recording: GraphicsLayer?,
    current: Any,
    record: Boolean,
    background: Color,
    content: @Composable () -> Unit
) {
    val preview = callback.image != null
    val layer = if (preview) Modifier.backLayer(callback, true) else Modifier
    Box(Modifier.fillMaxSize().then(layer).drawWithContent {
        if (record && !preview && recording != null && callback.foreground) {
            recording.record {
                drawRect(background)
                this@drawWithContent.drawContent()
            }
            callback.recordedFor = current
            drawLayer(recording)
        } else {
            callback.recordedFor = null
            drawRect(background)
            drawContent()
        }
    }) { content() }
}

@RequiresApi(34)
@Composable
private fun BoxScope.InputBlocker(callback: ScreenBackCallback) {
    if (callback.image != null) {
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        })
    }
}

@RequiresApi(34)
private fun Modifier.backLayer(callback: ScreenBackCallback, closing: Boolean): Modifier = graphicsLayer {
    val frame = callback.frame
    val rect = if (closing) frame?.closing else frame?.entering
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = rect?.scale ?: 1f
    scaleY = scaleX
    translationX = rect?.left ?: 0f
    translationY = rect?.top ?: 0f
    alpha = if (closing) frame?.alpha ?: 1f else 1f
    clip = frame != null
    shape = if (clip) callback.shape else RectangleShape
}
