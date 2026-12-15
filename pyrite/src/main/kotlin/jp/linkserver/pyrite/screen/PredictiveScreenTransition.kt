package jp.linkserver.pyrite.screen

import android.os.Build
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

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
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val scope = rememberCoroutineScope()
    val callback = remember(view, scope) { ScreenBackCallback(scope, view) }
    val current = contentKey(targetState)
    val parent = backTarget?.let(contentKey)
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val snap = remember(current) { callback.skipTo == current }
    val transition = updateTransition(targetState, label = "screen_transition")
    val settled = transition.currentState == targetState && !transition.isRunning

    DisposableEffect(dispatcher, owner, callback) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) callback.invalidate()
        }
        owner.lifecycle.addObserver(observer)
        dispatcher?.addCallback(owner, callback)
        onDispose {
            callback.remove()
            callback.invalidate()
            owner.lifecycle.removeObserver(observer)
        }
    }

    val recording = if (Build.VERSION.SDK_INT >= 34) rememberGraphicsLayer() else null
    SideEffect {
        val old = callback.source
        callback.bind(current, parent)
        if (old != current) {
            callback.images.remove(current)
            if (old != null && old == parent && old == callback.recordedFor && recording != null &&
                recording.size.width > 0 && recording.size == callback.size && callback.settled
            ) {
                // Freeze before AnimatedContent can change or release nested display lists.
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    val bitmap = try { recording.toImageBitmap() } catch (_: IllegalStateException) { return@launch }
                    if (callback.source == current) {
                        callback.images[old] = bitmap
                        while (callback.images.size > 4) callback.images.remove(callback.images.keys.first())
                    }
                }
            }
        }
        callback.density = density
        callback.dark = dark
        callback.settled = settled
        callback.back = onBack
    }

    val background = MaterialTheme.colorScheme.surface
    Surface(modifier.fillMaxSize(), color = background) {
        Box(Modifier.fillMaxSize().onSizeChanged { callback.size = it }) {
            val image = callback.image
            if (image != null) {
                Box(Modifier.matchParentSize().backLayer(callback, false).drawBehind { drawImage(image) })
                Box(Modifier.matchParentSize().drawBehind {
                    drawRect(Color.Black, alpha = callback.frame?.scrim ?: 0f)
                })
            }
            Box(Modifier.fillMaxSize().backLayer(callback, true).drawWithContent {
                if (recording != null && settled) {
                    recording.record {
                        drawRect(background)
                        this@drawWithContent.drawContent()
                    }
                    callback.recordedFor = current
                    drawLayer(recording)
                } else {
                    drawRect(background)
                    drawContent()
                }
            }) {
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
            if (image != null) {
                Box(Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                })
            }
        }
    }
}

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
