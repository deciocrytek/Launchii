package com.oneuiclone.home.ui

import org.junit.Assert.*
import org.junit.Test

class SearchRowSizeTest {
    @Test fun singleSpaceKeepsOriginalButton() {
        for (compact in listOf(true, false)) {
            assertEquals(SearchRowSize(86f, 0f, false), SearchRowSize.fit(320f, 1, 86f, 90f, 80f, compact))
        }
    }

    @Test fun normalAndCompactTargetsStayStable() {
        val regular = SearchRowSize.fit(412f, 2, 86f, 0f, 44f, false)
        assertFalse(regular.compact)
        assertEquals(regular, SearchRowSize.fit(412f, 4, 86f, 72f, 64f, false))
        val compact = SearchRowSize.fit(412f, 3, 86f, 0f, 0f, true)
        assertEquals(41f, compact.search, .01f)
        assertEquals(144f, compact.search + compact.space, .01f)
    }

    @Test fun narrowScreensReserveSpaceForInstallationProgress() {
        for (width in listOf(280f, 320f, 360f, 412f)) {
            val limit = SearchRowSize.updateLimit(width)
            val row = SearchRowSize.fit(width, 3, 132f, limit + 6, 93f, false)
            assertTrue(row.search + row.space + 2 * (limit + 10) <= width)
            assertTrue(row.search >= 41 && row.space >= 79)
        }
    }

    @Test fun fitsAlongsideUpdateAndDots() {
        val row = SearchRowSize.fit(360f, 4, 86f, 86f, 76f, false)
        assertTrue(row.compact)
        assertTrue(row.search + row.space + 2 * 86 <= 360)
    }
}
