package com.oneuiclone.home.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPillMotionTest {
    @Test fun compactHomeHidesHintAndRestoresTheWholeChipBeforeHandoff() {
        assertEquals(1f, SearchPillMotion.space(.05f))
        assertEquals(0f, SearchPillMotion.hint(.05f, compact = true))
        assertEquals(1f, SearchPillMotion.hint(0f, compact = false))
        assertEquals(0f, SearchPillMotion.space(1f))
        assertEquals(1f, SearchPillMotion.hint(1f, compact = true))
    }

    @Test fun typedQueryClearsBeforeTheChipReturns() {
        for (i in 1..100) {
            val p = i / 100f
            assertTrue(SearchPillMotion.space(p) <= SearchPillMotion.space(p - .01f))
            assertTrue(SearchPillMotion.hint(p, true) >= SearchPillMotion.hint(p - .01f, true))
            assertEquals(0f, SearchPillMotion.space(p) * SearchPillMotion.query(p))
            assertEquals(0f, SearchPillMotion.hint(p, compact = true, afterQuery = true))
            assertEquals(0f, SearchPillMotion.hint(p, compact = false, afterQuery = true) * SearchPillMotion.query(p))
        }
    }
}
