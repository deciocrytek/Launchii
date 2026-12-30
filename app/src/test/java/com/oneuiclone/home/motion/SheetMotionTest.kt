package com.oneuiclone.home.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetMotionTest {
    private val p = SheetMotion.Pose()

    @Test
    fun windowIsAndroidsOwn() {
        assertEquals(0.7f, SheetMotion.windowScale(0f), 1e-4f)
        assertEquals(1f, SheetMotion.windowScale(275f), 1e-4f)
        // cubic-bezier(0, 0, .2, 1), worked out separately
        assertEquals(0.7401f, SheetMotion.windowScale(10f), 1e-3f)
        assertEquals(0.8407f, SheetMotion.windowScale(50f), 1e-3f)
        assertEquals(0.9156f, SheetMotion.windowScale(100f), 1e-3f)
        assertEquals(0.5f, SheetMotion.windowAlpha(66.5f), 1e-3f)
    }

    @Test
    fun floatsWhereAndroidsWindowPasses() {
        for (t in 165..8000 step 5) {
            val s = SheetMotion.pose(p, t.toFloat(), -1f, false).scale
            assertTrue("$s at $t", s > SheetMotion.WINDOW_FROM && s <= SheetMotion.FLOAT_TO)
            assertEquals(1f, p.rise, 1e-3f)
        }
    }

    /** Whenever the app comes, the sheet never shrinks or jumps, and it is the window's rectangle well before its end. */
    @Test
    fun meetsTheWindowWheneverItComes() {
        for (arrive in listOf(30f, 105f, 150f, 361f, 900f, 4000f)) {
            var last = SheetMotion.pose(p, arrive - 1f, -1f, false).scale
            for (tau in 0..300) {
                val s = SheetMotion.pose(p, arrive + tau, tau.toFloat(), false).scale
                assertTrue("shrank at $arrive+$tau", s >= last - 1e-4f)
                assertTrue("jumped at $arrive+$tau: $last -> $s", s - last < 0.02f)
                if (tau >= 40) assertEquals(SheetMotion.windowScale(tau.toFloat()), s, 1e-4f)
                last = s
            }
            assertEquals(1f, last, 1e-4f)
            assertEquals(0f, p.round, 1e-4f)
        }
    }

    @Test
    fun logoWaitsForAColdStartOnly() {
        assertEquals(0f, SheetMotion.pose(p, 400f, 100f, false).logo, 1e-4f)
        assertEquals(1f, SheetMotion.pose(p, 400f, 100f, true).logo, 1e-4f)
        assertEquals(1f, SheetMotion.pose(p, 400f, -1f, false).logo, 1e-4f)
    }

    @Test
    fun riseCanBePickedUp() {
        for (v in listOf(0.1f, 0.5f, 0.9f)) assertEquals(v, SheetMotion.rise(SheetMotion.riseTime(v)), 1e-3f)
    }

    @Test
    fun clockKnowsWhetherTheAppIsHere() {
        val a = AppArrival(1000L, false)
        assertEquals(-1f, a.arrivedFor(5000L), 0f)
        a.at = 1200L
        assertEquals(-1f, a.arrivedFor(1199L), 0f)
        assertEquals(50f, a.arrivedFor(1250L), 0f)
        assertEquals(0f, a.since(900L), 0f)
    }

    @Test
    fun followsAndroidsAnimationScales() {
        val slow = AppArrival(1000L, false, windowPace = 10f, ownPace = 5f).apply { at = 2000L }
        assertEquals(100f, slow.since(1500L), 1e-3f)
        assertEquals(20f, slow.arrivedFor(2200L), 1e-3f)
        // animations off: up at once, and full screen as the app shows
        val off = AppArrival(1000L, false, windowPace = 0f, ownPace = 0f).apply { at = 2000L }
        assertEquals(1f, SheetMotion.pose(p, off.since(1001L), off.arrivedFor(1001L), false).rise, 0f)
        assertEquals(1f, SheetMotion.pose(p, off.since(2000L), off.arrivedFor(2000L), false).scale, 1e-3f)
    }
}
