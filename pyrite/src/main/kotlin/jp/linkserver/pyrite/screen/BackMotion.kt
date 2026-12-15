/*
 * Copyright (C) 2024 The Android Open Source Project
 * Licensed under the Apache License, Version 2.0 (see META-INF/pyrite/LICENSE-AOSP.txt).
 * Modified for Pyrite: android-17.0.0_r2 Shell cross-activity motion adapted to Compose.
 */
package jp.linkserver.pyrite.screen

import kotlin.math.*

internal const val COMMIT_MS = 450
private const val MIN_SCALE = .85f
private const val SPRING_SCALE = 100f

private val decay = .75 * sqrt(200.0)
private val omega = sqrt(200.0 - decay * decay)

internal fun interface BackCurve {
    fun interpolate(fraction: Float): Float
}

internal data class BackLayer(val left: Float, val top: Float, val scale: Float)
internal data class BackFrame(
    val closing: BackLayer,
    val entering: BackLayer,
    val scrim: Float,
    val alpha: Float = 1f
)

internal fun Float.finite() = if (isFinite()) this else 0f
internal fun Float.unit() = finite().coerceIn(0f, 1f)

// Equivalent to interpolating all four RectF edges for uniform, centered scaling.
internal class BackMotion(width: Float, height: Float, density: Float, radius: Float, dark: Boolean) {
    private val w = width.finite().coerceAtLeast(1f)
    private val h = height.finite().coerceAtLeast(1f)
    private val margin = 8f * density.finite().coerceAtLeast(0f)
    private val offset = 12f * margin
    private val initial = min(.95f, ((h - 2f * radius.finite()) / h).unit())
    private val shift = max(w * initial * (1f - MIN_SCALE), offset)
    private val x = w * (1f - MIN_SCALE) / 2f
    private val dim = if (dark) .8f else .2f

    // progress has already passed through BackGestureInterpolator.
    fun preview(progress: Float, deltaY: Float, rightEdge: Boolean): BackFrame {
        val p = progress.unit()
        val scale = 1f - (1f - MIN_SCALE) * p
        val inset = h * (1f - scale) / 2f
        val dy = deltaY.finite()
        val remaining = 1f - min(1f, abs(dy) / (h / 2f))
        val y = max(0f, inset - margin) * (1f - remaining * remaining) * sign(dy)
        val entering = initial * scale
        return BackFrame(
            BackLayer((if (rightEdge) x else 2f * x - margin) * p, inset + y, scale),
            BackLayer(w * (1f - entering) / 2f - shift, h * (1f - entering) / 2f + y, entering),
            dim
        )
    }

    fun commit(start: BackFrame, time: Float, velocity: Float, emphasized: BackCurve): BackFrame {
        val t = time.unit()
        val u = ((1.0 - cos(PI * t)) / 2.0).toFloat()
        val p = emphasized.interpolate(u).unit()
        val bounce = flingScale(velocity, t * COMMIT_MS)
        fun transform(layer: BackLayer, targetLeft: Float): BackLayer {
            val scale = layer.scale + (1f - layer.scale) * p
            val inset = scale * (1f - bounce) / 2f
            return BackLayer(
                layer.left + (targetLeft - layer.left) * p + w * inset,
                layer.top * (1f - p) + h * inset,
                scale * bounce
            )
        }
        return BackFrame(
            transform(start.closing, start.closing.left + offset),
            transform(start.entering, 0f),
            dim * (1f - u),
            max(0f, 1f - 5f * u)
        )
    }
}

internal fun flingVelocity(speed: Float, progress: Float, edge: Boolean): Float {
    val v = speed.finite() * SPRING_SCALE * (1f - MIN_SCALE) * (if (edge) 2f else 1f)
    return -v.coerceIn(if (progress < .1f) 120f else 0f, 1000f)
}

// Underdamped SpringForce with zero initial displacement and FLING_BOUNCE cap.
internal fun flingScale(velocity: Float, millis: Float): Float {
    val t = millis.finite().coerceAtLeast(0f) / 1000.0
    val amplitude = velocity.finite() * exp(-decay * t)
    val x = amplitude * sin(omega * t) / omega
    val v = amplitude * cos(omega * t) - decay * x
    if (abs(x) < .75 && abs(v) < .75 * 1000 / 16) return 1f
    return min(1f, 1f + (x / SPRING_SCALE).toFloat())
}
