package com.oneuiclone.home.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOpenTimingTest {

    @Test
    fun unmeasuredAppKeepsSafeDefaults() {
        val p = AppOpenTiming.paceFromMedian(medianCoverMs = null, baseLeadMs = 145L, baseDurMs = 400L)
        assertEquals(145L, p.leadInMs)
        assertEquals(400L, p.cardDurMs)
        assertNull(p.learnedCoverMs)
    }

    @Test
    fun fastAppKeepsSafeLeadNeverExceedsBaseAndPacesSnappier() {
        val p = AppOpenTiming.paceFromMedian(medianCoverMs = 150L, baseLeadMs = 145L, baseDurMs = 400L)
        assertEquals(145L, p.leadInMs)
        assertTrue("Expected card duration trimmed snappier, got ${p.cardDurMs}", p.cardDurMs < 400L)
        assertEquals(328L, p.cardDurMs)
    }

    @Test
    fun mediumAndSlowAppsRespectSafeLeadFloorAndGlideToCover() {
        // Floor is 80% of 145 = 116 ms so warm launches never skip Glass Unfold
        val med = AppOpenTiming.paceFromMedian(medianCoverMs = 230L, baseLeadMs = 145L, baseDurMs = 400L)
        assertEquals(116L, med.leadInMs)
        assertEquals(346L, med.cardDurMs)

        val slow = AppOpenTiming.paceFromMedian(medianCoverMs = 420L, baseLeadMs = 145L, baseDurMs = 400L)
        assertEquals(116L, slow.leadInMs)
        assertEquals((400L * 1.18f).toLong(), slow.cardDurMs)
    }

    @Test
    fun zoomInAlwaysStaysZeroLeadIn() {
        val fast = AppOpenTiming.paceFromMedian(medianCoverMs = 140L, baseLeadMs = 0L, baseDurMs = 480L)
        val slow = AppOpenTiming.paceFromMedian(medianCoverMs = 460L, baseLeadMs = 0L, baseDurMs = 480L)
        assertEquals(0L, fast.leadInMs)
        assertEquals(0L, slow.leadInMs)
        assertTrue(fast.cardDurMs < slow.cardDurMs)
    }

    @Test
    fun rollingWindowAndMedianResistSingleSpike() {
        var samples = IntArray(0)
        for (v in listOf(210, 220, 950, 215, 225, 218)) {
            samples = AppOpenTiming.appendSample(samples, v)
        }
        assertEquals(AppOpenTiming.MAX_SAMPLES, samples.size)
        assertEquals(220, AppOpenTiming.medianOf(samples))
    }

    @Test
    fun arrivalLeadPutsTheAppAfterTheRisenSheet() {
        assertEquals(120L, AppOpenTiming.arrivalLead(IntArray(0)))
        // one slow open says little: the next came 112 ms quicker on the emulator (166, then 54)
        assertEquals(120L, AppOpenTiming.arrivalLead(intArrayOf(166)))
        assertEquals(120L, AppOpenTiming.arrivalLead(intArrayOf(400, 260)))
        assertEquals(96L, AppOpenTiming.arrivalLead(intArrayOf(166, 54, 74)))
        // slow starts among them must not let the next quick one beat the sheet
        assertEquals(110L, AppOpenTiming.arrivalLead(intArrayOf(400, 40, 380)))
        assertEquals(0L, AppOpenTiming.arrivalLead(intArrayOf(400, 260, 300)))
        assertEquals(AppOpenTiming.ARRIVAL_MAX_LEAD_MS, AppOpenTiming.arrivalLead(intArrayOf(0)))
    }
}
