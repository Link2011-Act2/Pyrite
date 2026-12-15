/*
 * Copyright (C) 2024 The Android Open Source Project
 * Licensed under the Apache License, Version 2.0 (see META-INF/pyrite/LICENSE-AOSP.txt).
 * Modified for Pyrite: android-17.0.0_r2 Shell cross-activity motion adapted to Compose.
 */
package jp.linkserver.pyrite.screen

import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.layer.GraphicsLayer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal object BackCurves {
    val gesture = PathInterpolator(.1f, .1f, 0f, 1f)
    private val emphasized = PathInterpolator(Path().apply {
        moveTo(0f, 0f)
        cubicTo(.05f, 0f, .133333f, .06f, .166666f, .4f)
        cubicTo(.208333f, .82f, .25f, 1f, 1f, 1f)
    })
    val commitCurve = BackCurve(emphasized::getInterpolation)
}

private class Gesture(val start: BackEventCompat, val motion: BackMotion, val snapshot: ImageBitmap) {
    private val tracker = VelocityTracker.obtain()
    private var down = -1L
    private var last = -1L
    var progress = 0f
    var dy = 0f
    private val edge = start.swipeEdge

    fun preview(raw: Float) = motion.preview(
        BackCurves.gesture.getInterpolation(raw.unit()), dy, edge == BackEventCompat.EDGE_RIGHT
    )

    fun update(event: BackEventCompat): BackFrame {
        progress = event.progress.unit()
        dy = event.touchY - start.touchY
        val time = maxOf(last, event.frameTimeMillis.takeIf { it > 0 } ?: SystemClock.uptimeMillis())
        if (down < 0) down = time
        last = time
        val p = BackCurves.gesture.getInterpolation(progress)
        val move = MotionEvent.obtain(down, time, MotionEvent.ACTION_MOVE, p, 0f, 0)
        tracker.addMovement(move)
        move.recycle()
        return motion.preview(p, dy, edge == BackEventCompat.EDGE_RIGHT)
    }

    fun velocity(): Float {
        tracker.computeCurrentVelocity(1000)
        return flingVelocity(tracker.xVelocity, BackCurves.gesture.getInterpolation(progress),
            edge == BackEventCompat.EDGE_LEFT || edge == BackEventCompat.EDGE_RIGHT)
    }

    fun dispose() = tracker.recycle()
}

@androidx.annotation.RequiresApi(34)
internal class ScreenBackCallback(private val scope: CoroutineScope, private val view: View) :
    OnBackPressedCallback(false) {
    val cache = ProcessPreviews.cache(view.context)
    private val host = PreviewCache.Host()
    var foreground by mutableStateOf(false)
        private set
    var size = IntSize.Zero
        set(value) {
            if (value != field) {
                clear()
                field = value
            }
        }
    private var radius = 0f
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    var scrim by mutableFloatStateOf(0f)
        private set
    var frame by mutableStateOf<BackFrame?>(null)
        private set
    var shape = RoundedCornerShape(0f)
        private set
    var density = 1f
    var dark = false
    var back: () -> Unit = {}
    var settled = false
    var source: Any? = null
        private set
    var recordedFor by mutableStateOf<Any?>(null)
    private var destination: Any? = null
    private var gesture: Gesture? = null
    private var finishing: Job? = null
    private var committing = false
    private var stale = false
    private var started = false
    private var skipTo: Any? = null
    private var transitionId = 0
    private var root = false

    // Consume the new identity only in bind(), after composition successfully applies
    // the requested destination. Other navigation keeps its in-flight transition.
    fun transitionIdFor(current: Any): Int = if (current == skipTo) transitionId + 1 else transitionId

    fun bind(current: Any, target: Any?, isRoot: Boolean) {
        if (source != current || destination != target || root != isRoot) {
            invalidate()
            cache.navigate(host, current, target, isRoot, source != current)
            root = isRoot
            transitionId = transitionIdFor(current)
            skipTo = null
            source = current
            destination = target
            isEnabled = target != null && target != current
        }
    }

    fun resume() {
        foreground = true
    }

    fun stop() {
        foreground = false
        invalidate()
        recordedFor = null
        cache.stop(host)
    }

    fun clear() {
        invalidate()
        recordedFor = null
        cache.clear(host)
    }

    fun capture(key: Any, layer: GraphicsLayer) {
        if (!foreground || !settled || recordedFor != key || layer.size != size ||
            size.width <= 0 || size.height <= 0
        ) return
        // Freeze before AnimatedContent can mutate or release nested display lists.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val bytes = size.width.toLong() * size.height * 4
            val capture = cache.reserve(host, key, bytes, currentCoroutineContext().job) ?: return@launch
            var bitmap: ImageBitmap? = null
            try {
                bitmap = layer.toImageBitmap()
            } catch (_: IllegalStateException) {
                // A released layer falls back to ordinary Back.
            } finally {
                capture.finish(bitmap)
            }
        }
    }

    private fun show(next: BackFrame) {
        frame = next
        scrim = next.scrim
    }

    private fun hide() {
        if (gesture != null || image != null) destination?.let { cache.release(host, it) }
        frame = null
        image = null
    }

    private fun invalidate() {
        if (started) stale = true
        finishing?.cancel()
        finishing = null
        gesture?.dispose()
        hide()
        gesture = null
        committing = false
    }

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
        if (committing) return
        invalidate()
        started = true
        stale = !isEnabled
        if (stale || !settled || !foreground) return
        val snapshot = cache.pin(host, destination ?: return) ?: return
        val insets = view.rootWindowInsets
        var min = Int.MAX_VALUE
        for (i in 0..3) {
            val corner = insets?.getRoundedCorner(i) ?: continue
            min = minOf(min, corner.radius)
        }
        val next = if (min == Int.MAX_VALUE) 0f else min.toFloat()
        if (next != radius) {
            radius = next
            shape = RoundedCornerShape(radius)
        }
        val motion = BackMotion(size.width.toFloat(), size.height.toFloat(), density, radius, dark)
        gesture = Gesture(backEvent, motion, snapshot)
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        val active = gesture ?: return
        val next = active.update(backEvent)
        if (frame == null && active.progress == 0f) return
        if (image == null) image = active.snapshot
        show(next)
    }

    override fun handleOnBackCancelled() {
        started = false
        stale = false
        val active = gesture ?: return
        // Platform normally sends the entire return including zero before cancellation.
        if (frame == null || active.progress == 0f) {
            invalidate()
            return
        }
        gesture = null
        active.dispose()
        finishing = scope.launch {
            animate(active.progress, 0f, animationSpec = spring(stiffness = 1500f, dampingRatio = 1f)) { p, _ ->
                show(active.preview(p))
            }
            hide()
        }
    }

    override fun handleOnBackPressed() {
        started = false
        if (stale || committing || !isEnabled) {
            stale = false
            return
        }
        val active = gesture
        val first = frame
        if (active == null || first == null) {
            invalidate()
            back()
            return
        }
        gesture = null
        val velocity = active.velocity()
        active.dispose()
        committing = true
        finishing = scope.launch {
            animate(0f, 1f, animationSpec = tween(COMMIT_MS, easing = LinearEasing)) { time, _ ->
                show(active.motion.commit(first, time, velocity, BackCurves.commitCurve))
            }
            skipTo = destination
            hide()
            back()
            committing = false
        }
    }
}
