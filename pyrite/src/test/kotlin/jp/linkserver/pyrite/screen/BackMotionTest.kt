package jp.linkserver.pyrite.screen

import org.junit.Assert.*
import kotlin.math.*
import org.junit.Test

class BackMotionTest {
    private val motion = BackMotion(1000f, 2000f, 2f, 0f, false)
    private fun near(expected: Float, actual: Float) = assertEquals(expected, actual, .001f)

    @Test fun physicalEdgesAndReversals() {
        for (p in listOf(0f, .25f, .5f, .75f, 1f, .5f, 0f)) {
            val left = motion.preview(p, 0f, false)
            val right = motion.preview(p, 0f, true)
            near(134f * p, left.closing.left)
            near(75f * p, right.closing.left)
            near(150f * p, left.closing.top)
            near(1f - .15f * p, left.closing.scale)
            assertEquals(left.entering, right.entering)
            near(-167f + 71.25f * p, left.entering.left)
            near(.95f - .1425f * p, left.entering.scale)
            near(.2f, left.scrim)
            near(1f, left.alpha)
        }
    }

    @Test fun verticalOffsetIsSharedAndClamped() {
        near(150f + 134f * .75f, motion.preview(1f, 500f, false).closing.top)
        near(16f, motion.preview(1f, -2000f, true).closing.top)
        near(192.5f - 134f, motion.preview(1f, -1000f, false).entering.top)
        near(0f, motion.preview(0f, 500f, true).closing.top)
    }

    @Test fun landscapeCornersAndProportionalOffset() {
        val wide = BackMotion(2400f, 800f, 1f, 80f, true).preview(0f, 0f, false)
        near(.8f, wide.entering.scale)
        near(-48f, wide.entering.left)
        near(.8f, wide.scrim)
        near(-285.5f, BackMotion(100f, 700f, 3f, 0f, false).preview(0f, 0f, false).entering.left)
    }

    @Test fun commitUsesTwoDifferentFractions() {
        val start = motion.preview(.5f, 200f, false)
        assertEquals(start, motion.commit(start, 0f, -300f) { it })
        val frame = motion.commit(start, .25f, 0f) { it * it }
        near(.267767f, frame.alpha)
        near(.170711f, frame.scrim)
        near(start.closing.left + 192f * .1464466f * .1464466f, frame.closing.left)
        val end = motion.commit(start, 1f, -1000f) { it }
        near(start.closing.left + 192f, end.closing.left)
        near(1f, end.entering.scale)
        near(0f, end.entering.top)
        near(0f, end.alpha)
        near(0f, end.scrim)
    }

    @Test fun velocityFloorEdgeFactorClampAndSpring() {
        near(-120f, flingVelocity(-5f, .09f, false))
        near(0f, flingVelocity(-5f, .1f, true))
        near(-30f, flingVelocity(1f, .2f, true))
        near(-15f, flingVelocity(1f, .2f, false))
        near(-1000f, flingVelocity(50f, .5f, true))
        near(1f, flingScale(-300f, 0f))
        near(.9106f, flingScale(-300f, 100f))
        near(1f, flingScale(-1000f, 450f))
    }

    @Test fun precomputedSpringMatchesOriginalBits() {
        for (speed in listOf(-1000f, -300f, -120f, 0f)) {
            for (ms in 0..450) {
                val t = ms / 1000.0
                val decay = .75 * sqrt(200.0)
                val omega = sqrt(200.0 - decay * decay)
                val amplitude = speed * exp(-decay * t)
                val x = amplitude * sin(omega * t) / omega
                val v = amplitude * cos(omega * t) - decay * x
                val expected = if (abs(x) < .75 && abs(v) < .75 * 1000 / 16) 1f
                    else min(1f, 1f + (x / 100f).toFloat())
                assertEquals(expected.toBits(), flingScale(speed, ms.toFloat()).toBits())
            }
        }
    }

    @Test fun invalidInputsDoNotPoisonFrames() {
        val empty = BackMotion(0f, Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, false)
        val start = empty.preview(Float.NaN, Float.NEGATIVE_INFINITY, false)
        val frame = empty.commit(start, Float.NaN, Float.NaN) { Float.NaN }
        assertTrue(frame.entering.scale.isFinite())
        assertTrue(frame.closing.top.isFinite())
        assertTrue(frame.closing.left.isFinite())
    }
}
