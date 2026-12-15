/*
 * Copyright (C) 2024 The Android Open Source Project
 * Licensed under the Apache License, Version 2.0 (see META-INF/pyrite/LICENSE-AOSP.txt).
 * Modified for Pyrite: android-17.0.0_r2 Shell cross-activity motion adapted to Compose.
 */
package jp.linkserver.pyrite.screen

import android.graphics.Path
import android.os.Build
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal object BackCurves {
    val gesture = PathInterpolator(.1f, .1f, 0f, 1f)
    val emphasized = PathInterpolator(Path().apply {
        moveTo(0f, 0f)
        cubicTo(.05f, 0f, .133333f, .06f, .166666f, .4f)
        cubicTo(.208333f, .82f, .25f, 1f, 1f, 1f)
    })
}

private class Gesture(val start: BackEventCompat, val motion: BackMotion) {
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

internal class ScreenBackCallback(private val scope: CoroutineScope, private val view: View) :
    OnBackPressedCallback(false) {
    var size = IntSize.Zero
        set(value) {
            if (value != field) {
                invalidate()
                images.clear()
                field = value
            }
        }
    val images = linkedMapOf<Any, ImageBitmap>()
    var image by mutableStateOf<ImageBitmap?>(null)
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
    var recordedFor: Any? = null
    private var destination: Any? = null
    private var gesture: Gesture? = null
    private var finishing: Job? = null
    private var committing = false
    private var stale = false
    private var started = false
    var skipTo: Any? = null
        private set

    fun bind(current: Any, target: Any?) {
        if (source != current || destination != target) {
            invalidate()
            skipTo = null
            source = current
            destination = target
            isEnabled = target != null && target != current
        }
    }

    fun invalidate() {
        if (started) stale = true
        finishing?.cancel()
        gesture?.dispose()
        gesture = null
        committing = false
        frame = null
        image = null
    }

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
        if (committing) return
        invalidate()
        started = true
        stale = !isEnabled
        if (stale || !settled || Build.VERSION.SDK_INT < 34) return
        val snapshot = images[destination] ?: return
        if (snapshot.width != size.width || snapshot.height != size.height) return
        val insets = view.rootWindowInsets
        val radius = (0..3).mapNotNull { insets?.getRoundedCorner(it)?.radius }.minOrNull()?.toFloat() ?: 0f
        shape = RoundedCornerShape(radius)
        gesture = Gesture(backEvent, BackMotion(size.width.toFloat(), size.height.toFloat(), density, radius, dark))
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        val active = gesture ?: return
        val next = active.update(backEvent)
        if (frame == null && active.progress == 0f) return
        image = images[destination]
        frame = next
    }

    override fun handleOnBackCancelled() {
        started = false
        stale = false
        val active = gesture ?: return
        gesture = null
        active.dispose()
        // Platform normally sends the entire return including zero before cancellation.
        if (frame == null || active.progress == 0f) {
            invalidate()
            return
        }
        finishing = scope.launch {
            animate(active.progress, 0f, animationSpec = spring(stiffness = 1500f, dampingRatio = 1f)) { p, _ ->
                frame = active.preview(p)
            }
            frame = null
            image = null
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
                frame = active.motion.commit(first, time, velocity, BackCurves.emphasized::getInterpolation)
            }
            skipTo = destination
            frame = null
            image = null
            back()
            committing = false
        }
    }
}
