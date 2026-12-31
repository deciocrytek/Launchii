package com.oneuiclone.home.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SquareAndGlassIconTest {

    @Test
    fun squareCornerRatioMatchesIosContinuousSquare() {
        assertEquals(0.2237f, IconShape.SQUARE_CORNER_RATIO, 0.0005f)
        // Continuous corner starts 1.52866*r from each corner; flat straight edge per side stays > 30 %.
        val flatShare = 1f - 2f * 1.52866f * IconShape.SQUARE_CORNER_RATIO
        assertTrue("Expected >30% straight edge per side, got $flatShare", flatShare > 0.30f)
    }

    @Test
    fun squareZoomBoostsPaddedGlyphsAndClampsNearEdges() {
        // Typical padded Android adaptive logos (38 % to 72 % wide inside 100px viewport) get the full 1.13x boost.
        assertEquals(IconFactory.SQUARE_ZOOM_TARGET, IconFactory.squareZoomForBounds(31, 31, 69, 69, 100), 1e-4f)
        assertEquals(IconFactory.SQUARE_ZOOM_TARGET, IconFactory.squareZoomForBounds(16, 16, 84, 84, 100), 1e-4f)
        assertEquals(IconFactory.SQUARE_ZOOM_TARGET, IconFactory.squareZoomForBounds(14, 14, 86, 86, 100), 1e-4f)

        // Wide logo (76 % span -> 0.38 reach) clamps smoothly so post-zoom reach never exceeds SQUARE_ZOOM_MAX_REACH.
        val wide = IconFactory.squareZoomForBounds(12, 12, 88, 88, 100)
        assertTrue("Expected clamped zoom between 1.0 and target, got $wide", wide > 1.05f && wide < IconFactory.SQUARE_ZOOM_TARGET)
        assertEquals(IconFactory.SQUARE_ZOOM_MAX_REACH, 0.38f * wide, 1e-3f)

        // Full-bleed or edge-hugging artwork stays untouched at 1x.
        assertEquals(1f, IconFactory.squareZoomForBounds(4, 4, 96, 96, 100), 1e-4f)
        assertEquals(1f, IconFactory.squareZoomForBounds(0, 0, 100, 100, 100), 1e-4f)
        // Asymmetric logo touching one side stays at 1x so it never clips.
        assertEquals(1f, IconFactory.squareZoomForBounds(5, 25, 65, 75, 100), 1e-4f)
        // Empty bounds stay at 1x.
        assertEquals(1f, IconFactory.squareZoomForBounds(0, 0, 0, 0, 100), 1e-4f)
    }

    @Test
    fun squareZoomFromPixelsHandlesTransparentBakedPlateAndFullBleed() {
        val s = 48

        // 1. Transparent foreground with centred 64 % symbol -> full target zoom.
        val transparent = IntArray(s * s) { 0 }
        for (y in 9 until 39) for (x in 9 until 39) transparent[y * s + x] = 0xFFE53935.toInt()
        assertEquals(IconFactory.SQUARE_ZOOM_TARGET, IconFactory.squareZoomFromPixels(transparent, s), 1e-4f)

        // 2. Uniform solid white plate baked into foreground with centred 60 % symbol -> still zooms safely.
        val bakedPlate = IntArray(s * s) { 0xFFFFFFFF.toInt() }
        for (y in 10 until 38) for (x in 10 until 38) bakedPlate[y * s + x] = 0xFF1A73E8.toInt()
        assertEquals(IconFactory.SQUARE_ZOOM_TARGET, IconFactory.squareZoomFromPixels(bakedPlate, s), 1e-4f)

        // 3. Full-bleed gradient/photo artwork -> perimeter is not uniform, stays 1x.
        val fullBleed = IntArray(s * s) { idx ->
            val x = idx % s
            val y = idx / s
            (0xFF shl 24) or ((x * 5) shl 16) or ((y * 5) shl 8) or 0x80
        }
        assertEquals(1f, IconFactory.squareZoomFromPixels(fullBleed, s), 1e-4f)

        // 4. Empty transparent probe -> 1x.
        assertEquals(1f, IconFactory.squareZoomFromPixels(IntArray(s * s), s), 1e-4f)
    }

    @Test
    fun adaptiveLayerInsetMatchesStandardAtUnitZoomAndGrowsWithZoom() {
        assertEquals(45, IconFactory.adaptiveLayerInset(180, 1f))
        assertEquals(45, IconFactory.adaptiveLayerInset(180, 0.8f))
        val zoomed = IconFactory.adaptiveLayerInset(180, IconFactory.SQUARE_ZOOM_TARGET)
        assertTrue("Zoomed inset should exceed standard 25% inset, got $zoomed", zoomed in 60..66)
    }

    @Test
    fun glassPlateLightingKeepsWhitePlatesCleanAndPreservesColourDepth() {
        val (whiteTop, whiteBot) = IconFactory.iosPlateLightAlphas(1f)
        val (midTop, midBot) = IconFactory.iosPlateLightAlphas(0.5f)
        val (darkTop, darkBot) = IconFactory.iosPlateLightAlphas(0.15f)

        assertTrue("White plate bottom shade should stay minimal (<= 3%), got $whiteBot", whiteBot <= 0.03f)
        assertTrue("Coloured plates should keep richer bottom depth than white plates", midBot > whiteBot * 2.5f)
        assertEquals(midBot, darkBot, 1e-4f)
        assertTrue("Coloured plates should get stronger top lift than white plates", midTop > whiteTop)
        assertEquals(midTop, darkTop, 1e-4f)
        assertTrue("White glyph fade should remain crisp (>= 0.80)", IconFactory.IOS_FADE >= 0.80f)
    }
}
