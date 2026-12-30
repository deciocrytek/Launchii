package com.oneuiclone.home.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.oneuiclone.home.settings.Prefs

class AppsPagingTest {

    @Test
    fun pageCountHandlesEmptyExactAndPartialPages() {
        assertEquals(1, AppsPaging.pageCount(0, 4, 6))
        assertEquals(1, AppsPaging.pageCount(1, 4, 6))
        assertEquals(1, AppsPaging.pageCount(24, 4, 6))
        assertEquals(2, AppsPaging.pageCount(25, 4, 6))
        assertEquals(3, AppsPaging.pageCount(58, 4, 6))
        assertEquals(2, AppsPaging.pageCount(31, 5, 6))
    }

    @Test
    fun positionsPreserveAlphabeticalRowMajorOrderAcrossPages() {
        // 4×6 grid = 24 apps per page
        assertEquals(AppsPaging.Slot(page = 0, col = 0, row = 0), AppsPaging.position(0, 4, 6))
        assertEquals(AppsPaging.Slot(page = 0, col = 3, row = 0), AppsPaging.position(3, 4, 6))
        assertEquals(AppsPaging.Slot(page = 0, col = 0, row = 1), AppsPaging.position(4, 4, 6))
        assertEquals(AppsPaging.Slot(page = 0, col = 3, row = 5), AppsPaging.position(23, 4, 6))
        // First app on page 2 starts at top-left
        assertEquals(AppsPaging.Slot(page = 1, col = 0, row = 0), AppsPaging.position(24, 4, 6))
        // Last app in a 58-app drawer sits on page 3, row 2, col 1
        assertEquals(AppsPaging.Slot(page = 2, col = 1, row = 2), AppsPaging.position(57, 4, 6))
    }

    @Test
    fun clampPageStaysWithinBoundsWhenAppsRemoved() {
        assertEquals(0, AppsPaging.clampPage(-1, 3))
        assertEquals(1, AppsPaging.clampPage(1, 3))
        assertEquals(1, AppsPaging.clampPage(2, 2))
        assertEquals(0, AppsPaging.clampPage(4, 1))
        assertEquals(0, AppsPaging.clampPage(0, 0))
    }

    @Test
    fun horizontalPrefTriggersLayerRebuild() {
        assertFalse(Prefs.isLive("apps_horizontal"))
    }

    @Test
    fun indicatorScrubMapsTouchAcrossPagesAndClampsEdges() {
        // 11 pages spanning x = 100..300 (20 px per page step)
        assertEquals(0f, PageIndicatorScrub.positionForX(50f, 100f, 300f, 11), 0.001f)
        assertEquals(0f, PageIndicatorScrub.positionForX(100f, 100f, 300f, 11), 0.001f)
        assertEquals(5f, PageIndicatorScrub.positionForX(200f, 100f, 300f, 11), 0.001f)
        assertEquals(10f, PageIndicatorScrub.positionForX(300f, 100f, 300f, 11), 0.001f)
        assertEquals(10f, PageIndicatorScrub.positionForX(400f, 100f, 300f, 11), 0.001f)
        assertEquals(0f, PageIndicatorScrub.positionForX(150f, 100f, 100f, 1), 0.001f)

        assertEquals(0, PageIndicatorScrub.pageForPosition(-0.2f, 11))
        assertEquals(5, PageIndicatorScrub.pageForPosition(4.6f, 11))
        assertEquals(10, PageIndicatorScrub.pageForPosition(10.8f, 11))
        assertEquals(18f, PageIndicatorScrub.stepWidth(20f, 180f, 10), 0.001f)
        assertEquals(20f, PageIndicatorScrub.stepWidth(20f, 300f, 3), 0.001f)
    }

    @Test
    fun diagonalDownwardSwipeYieldsToDrawerDismissInsteadOfHorizontalScroll() {
        val slop = 24f
        // Natural thumb arc down-left / down-right must NOT claim horizontal paging
        assertFalse(PagedView.shouldStartHorizontalDrag(dx = 26f, dy = 28f, touchSlop = slop, bias = 1.2f, downwardBias = 1.6f))
        assertFalse(PagedView.shouldStartHorizontalDrag(dx = -30f, dy = 22f, touchSlop = slop, bias = 1.2f, downwardBias = 1.6f))
        // Deliberate side swipe cleanly claims horizontal paging
        assertTrue(PagedView.shouldStartHorizontalDrag(dx = -40f, dy = 10f, touchSlop = slop, bias = 1.2f, downwardBias = 1.6f))
        assertTrue(PagedView.shouldStartHorizontalDrag(dx = 36f, dy = -18f, touchSlop = slop, bias = 1.2f, downwardBias = 1.6f))
    }
}
