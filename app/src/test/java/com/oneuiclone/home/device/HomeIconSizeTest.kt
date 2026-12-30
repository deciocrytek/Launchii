package com.oneuiclone.home.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeIconSizeTest {
    @Test fun fourColumnsGrowThroughTheLastStep() {
        val sizes = (100..140 step 5).map { homeIconSize(207, 244, it / 100f, 54) }
        assertEquals(138, sizes.first())
        assertTrue(sizes.zipWithNext().all { (a, b) -> b > a })
        assertEquals(190, sizes.last())
    }

    @Test fun shortRowsReserveSpaceForLabels() {
        assertEquals(124, homeIconSize(210, 200, 1f, 54))
        assertEquals(146, homeIconSize(210, 200, 1.4f, 54))
        assertEquals(184, homeIconSize(210, 200, 1.4f, 0))
    }
}
