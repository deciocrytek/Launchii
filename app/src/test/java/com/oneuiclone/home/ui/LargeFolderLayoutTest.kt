package com.oneuiclone.home.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeFolderLayoutTest {

    // Reference 4-column Home screen proportions (898×2000 @ 1x: cell 207×245, icon 146)
    private fun fourColMetrics(showLabel: Boolean = true) = LargeFolderLayout.compute(
        cellW = 207f,
        cellH = 245f,
        homeIconSize = 146f,
        labelBlockH = 38f,
        showLabel = showLabel,
        minGutterPx = 17f,
        topMarginPx = 8f,
        bottomSnapExtraPx = 4f,
    )

    @Test
    fun containerIsBiggerThanRawTwoIconSpanAndKeepsNeighborGutter() {
        val m = fourColMetrics(showLabel = true)
        val rawTwoIconSpan = 207f + 146f // 353px
        assertTrue("Expected container side (${m.side}) > raw 2-icon span ($rawTwoIconSpan)", m.side > rawTwoIconSpan + 50f)
        // Neighboring col 2 icon starts at 2*207 + (207-146)/2 = 444.5px; keep >= 24px gutter
        val rightEdge = m.left + m.side
        val neighborLeft = 207f * 2f + (207f - 146f) / 2f
        assertTrue("Expected clean gutter to neighbor icon (right=$rightEdge, neighbor=$neighborLeft)", neighborLeft - rightEdge >= 24f)
        assertTrue("Expected container side to fit cleanly in vertical space", m.top >= 8f)
    }

    @Test
    fun fiveColumnGridStaysOversizedWithoutCrowdingNeighbors() {
        val m = LargeFolderLayout.compute(
            cellW = 168f,
            cellH = 205f,
            homeIconSize = 128f,
            labelBlockH = 34f,
            showLabel = true,
            minGutterPx = 16f,
            topMarginPx = 8f,
            bottomSnapExtraPx = 4f,
        )
        val rawTwoIconSpan = 168f + 128f // 296px
        assertTrue("5-col enlarged folder (${m.side}) should be wider than raw 2 icons ($rawTwoIconSpan)", m.side > rawTwoIconSpan + 30f)
        val neighborLeft = 168f * 2f + (168f - 128f) / 2f
        assertTrue("5-col gutter preserved", neighborLeft - (m.left + m.side) >= 16f - 0.5f)
    }

    @Test
    fun innerThreeByThreeIconsAreFivePercentSmallerThanMockupThreeAndCentered() {
        val m = fourColMetrics()
        assertEquals(104.5f, m.iconSide * 420f / m.side, 0.01f)
        assertEquals(124f, (m.iconSide + m.gap) * 420f / m.side, 0.01f)
        val totalSpan = m.pad * 2f + m.iconSide * 3f + m.gap * 2f
        assertEquals(m.side, totalSpan, 0.01f)
        // Slot 0 and slot 8 are symmetric around center
        val s0 = LargeFolderLayout.slotBounds(m, 0)
        val s8 = LargeFolderLayout.slotBounds(m, 8)
        assertEquals(s0[0], m.side - s8[2], 0.01f)
        assertEquals(s0[1], m.side - s8[3], 0.01f)
    }

    @Test
    fun upToNineAppsAreAllDirectLaunch() {
        val m = fourColMetrics()
        assertFalse(LargeFolderLayout.hasOverflow(9))
        assertEquals(9, LargeFolderLayout.directSlotCount(9))
        assertEquals(9, LargeFolderLayout.shownAppCount(9))
        for (i in 0 until 9) {
            val b = LargeFolderLayout.slotBounds(m, i)
            val cx = (b[0] + b[2]) / 2f
            val cy = (b[1] + b[3]) / 2f
            assertEquals(i, LargeFolderLayout.hitDirectApp(m, 9, cx, cy))
        }
        // Tapping empty outer margin opens folder (-1)
        assertEquals(-1, LargeFolderLayout.hitDirectApp(m, 9, 2f, 2f))
    }

    @Test
    fun tenOrMoreAppsUseEightDirectSlotsAndNinthMiniCluster() {
        val m = fourColMetrics()
        assertTrue(LargeFolderLayout.hasOverflow(10))
        assertEquals(8, LargeFolderLayout.directSlotCount(10))
        assertEquals(10, LargeFolderLayout.shownAppCount(10))
        assertEquals(8, LargeFolderLayout.directSlotCount(12))
        assertEquals(12, LargeFolderLayout.shownAppCount(12))
        assertEquals(12, LargeFolderLayout.shownAppCount(20))

        // Slots 0..7 launch directly
        for (i in 0 until 8) {
            val b = LargeFolderLayout.slotBounds(m, i)
            assertEquals(i, LargeFolderLayout.hitDirectApp(m, 12, (b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f))
        }

        // Slot 8 (9th slot mini-cluster) opens folder (-1)
        val s8 = LargeFolderLayout.slotBounds(m, 8)
        assertEquals(-1, LargeFolderLayout.hitDirectApp(m, 12, (s8[0] + s8[2]) / 2f, (s8[1] + s8[3]) / 2f))

        // All 4 mini-cluster icons stay strictly inside slot 8
        for (mi in 0 until 4) {
            val mb = LargeFolderLayout.miniBounds(m, mi)
            assertTrue(mb[0] > s8[0] && mb[2] < s8[2])
            assertTrue(mb[1] > s8[1] && mb[3] < s8[3])
            assertTrue(mb[2] - mb[0] > 0f)
        }
    }

    @Test
    fun cornerRadiusIsConcentricWithInnerSquaredIcons() {
        val m = fourColMetrics()
        val expected = m.iconSide * com.oneuiclone.home.icons.IconShape.SQUARE_CORNER_RATIO + m.pad
        assertEquals(expected, m.cornerRadius, 0.01f)
        assertEquals(m.side * LargeFolderLayout.CORNER_RATIO, m.cornerRadius, 0.01f)
    }

    @Test
    fun tappingFolderLabelBelowContainerOpensFolderAndChevronScalesWithText() {
        val m = fourColMetrics()
        // Tapping anywhere in the label band below the 3×3 container must return -1 (open folder) even with 9 apps.
        assertEquals(-1, LargeFolderLayout.hitDirectApp(m, 9, m.side / 2f, m.side + 12f))
        assertEquals(-1, LargeFolderLayout.hitDirectApp(m, 9, m.side / 2f, m.side + 28f))

        // Chevron dimensions scale proportionally with label text size and reserve extra width cleanly.
        val textSize = 36f
        val gap = LargeFolderLayout.labelChevronGap(textSize)
        val width = LargeFolderLayout.labelChevronWidth(textSize)
        val height = LargeFolderLayout.labelChevronHeight(textSize)
        assertTrue(gap > 0f && width > 0f && height > width)
        assertEquals(gap + width, LargeFolderLayout.labelExtraWidth(textSize), 1e-4f)
    }

    @Test
    fun enlargedFolderDragSpringOpenIsFasterThanStandardFolder() {
        assertEquals(DragController.LARGE_FOLDER_SPRING_OPEN_DELAY, DragController.springOpenDelayFor(isLargeFolder = true))
        assertEquals(DragController.SPRING_OPEN_DELAY, DragController.springOpenDelayFor(isLargeFolder = false))
        assertTrue(DragController.LARGE_FOLDER_SPRING_OPEN_DELAY < DragController.SPRING_OPEN_DELAY)
    }

    @Test
    fun enlargedFolderPopupRevealMatchesClosedSquareWithoutClamping() {
        // Test tall 3x3 card, wide 4x3 card, and compact 2x1 card: frame-0 reveal must never clamp or snap.
        val cases = listOf(
            440f to 440f to (700f to 740f), // 3x3 pop-up (taller than wide)
            440f to 440f to (920f to 740f), // 4x3 pop-up (wider than tall)
            440f to 440f to (460f to 280f), // 2x1 compact pop-up (shorter than enlarged folder)
        )
        for ((src, tray) in cases) {
            val (srcW, srcH) = src
            val (trayW, trayH) = tray
            val (scale, revealW, revealH) = FolderController.largePopupRevealStart(srcW, srcH, trayW, trayH)
            assertTrue("revealW ($revealW) must fit within trayW ($trayW)", revealW <= trayW + 0.01f)
            assertTrue("revealH ($revealH) must fit within trayH ($trayH)", revealH <= trayH + 0.01f)
            assertEquals("On-screen frame-0 width must match closed folder", srcW, revealW * scale, 0.01f)
            assertEquals("On-screen frame-0 height must match closed folder", srcH, revealH * scale, 0.01f)
        }
    }

    @Test
    fun enlargedFolderFullModeBgAlphaFadesSymmetrically() {
        assertEquals(1f, FolderController.largeBgAlpha(0f), 1e-4f)
        assertTrue(FolderController.largeBgAlpha(0.25f) in 0.4f..0.7f)
        assertEquals(0f, FolderController.largeBgAlpha(0.6f), 1e-4f)
        assertEquals(0f, FolderController.largeBgAlpha(1f), 1e-4f)
    }
}
