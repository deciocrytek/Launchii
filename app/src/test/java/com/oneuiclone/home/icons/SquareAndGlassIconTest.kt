package com.oneuiclone.home.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SquareAndGlassIconTest {

    @Test
    fun squareCornerMatchesIosDiagonalInset() {
        // Icon Composer (iOS 26 and 27) crosses the diagonal at (78, 78) on a 1024 px square.
        // Evaluate the middle cubic at t = 0.5, scaling the 98-unit visible mask to that width.
        val midpoint = (0.63149f + 3f * 0.37282f + 3f * 0.16906f + 0.07491f) / 8f
        val inset = midpoint * IconShape.SQUARE_CORNER * 1024f / 98f
        assertEquals(78f, inset, 1f)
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

    @Test
    fun clearColourInvertsSolidBlackAndCharcoalToInstagramFrostedWhite() {
        // Pure black icon (X, Threads, Code Chat) with transparent cutout and anti-aliased grey edge.
        val px = intArrayOf(
            0x00000000,
            0xFF000000.toInt(),
            0xFF1A1A1A.toInt(),
            0xFF1F2328.toInt(), // GitHub charcoal
            0x80606060.toInt(), // Anti-aliased edge pixel
        )
        assertTrue(IconFactory.invertDarkClearPixels(px))
        assertEquals(0x00000000, px[0])
        assertEquals(IconFactory.CLEAR_FROST_WHITE, px[1])
        assertEquals(IconFactory.CLEAR_FROST_WHITE, px[2])
        assertEquals(IconFactory.CLEAR_FROST_WHITE, px[3])
        // Anti-aliased edge becomes white with alpha scaled by 0xCC / 255 (~0x66).
        assertEquals(0x00FFFFFF, px[4] and 0x00FFFFFF)
        val edgeAlpha = px[4] ushr 24
        assertTrue("Expected frosted edge alpha ~102, got $edgeAlpha", edgeAlpha in 101..103)
    }

    @Test
    fun clearColourInvertsBlackBodyWhilePreservingColouredAccent() {
        // Feedii-style icon: 94% black body + 6% bright yellow dot.
        val yellow = 0xFFF5B400.toInt()
        val px = IntArray(100) { if (it < 94) 0xFF121212.toInt() else yellow }
        assertTrue(IconFactory.invertDarkClearPixels(px))
        assertEquals(IconFactory.CLEAR_FROST_WHITE, px[0])
        assertEquals(IconFactory.CLEAR_FROST_WHITE, px[93])
        assertEquals(yellow, px[94])
        assertEquals(yellow, px[99])
    }

    @Test
    fun clearColourLeavesColourfulWhiteAndDualToneIconsUntouched() {
        // Colourful icon with dark details (Waze: 75% blue, 25% black).
        val waze = IntArray(100) { if (it < 75) 0xFF33CCFF.toInt() else 0xFF000000.toInt() }
        val wazeCopy = waze.copyOf()
        assertFalse(IconFactory.invertDarkClearPixels(waze))
        assertTrue(waze.contentEquals(wazeCopy))

        // Black badge with opaque white interior (75% black, 25% white) must not collapse to white-on-white.
        val dualTone = IntArray(100) { if (it < 75) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val dualCopy = dualTone.copyOf()
        assertFalse(IconFactory.invertDarkClearPixels(dualTone))
        assertTrue(dualTone.contentEquals(dualCopy))

        // Instagram's frosted white glyph stays untouched.
        val instagram = IntArray(100) { IconFactory.CLEAR_FROST_WHITE }
        assertFalse(IconFactory.invertDarkClearPixels(instagram))
        assertEquals(IconFactory.CLEAR_FROST_WHITE, instagram[0])
    }

    @Test
    fun instagramClearToggleAppliesOnlyToInstagramInClearColourAndRespectsRenderScope() {
        assertTrue(IconFactory.isInstagram("com.instagram.android"))
        assertTrue(IconFactory.isInstagram("com.instagram.lite"))
        assertFalse(IconFactory.isInstagram("com.instagram.barcelona"))
        assertFalse(IconFactory.isInstagram("com.android.chrome"))
        assertFalse(IconFactory.isInstagram(null))

        assertTrue(
            IconFactory.supportsInstagramClearToggle(
                themed = true,
                dark = false,
                minimal = false,
                look = IconFactory.LOOK_CLEAR_COLOUR,
            )
        )
        assertFalse(
            IconFactory.supportsInstagramClearToggle(
                themed = true,
                dark = false,
                minimal = false,
                look = IconFactory.LOOK_IOS,
            )
        )
        assertFalse(
            IconFactory.supportsInstagramClearToggle(
                themed = false,
                dark = false,
                minimal = false,
                look = IconFactory.LOOK_CLEAR_COLOUR,
            )
        )
        assertFalse(
            IconFactory.supportsInstagramClearToggle(
                themed = true,
                dark = true,
                minimal = false,
                look = IconFactory.LOOK_CLEAR_COLOUR,
            )
        )
        val clearFallback = IconFactory.PackFallback(
            themed = true,
            dark = false,
            minimal = false,
            look = IconFactory.LOOK_CLEAR_COLOUR,
        )
        assertTrue(
            IconFactory.supportsInstagramClearToggle(
                themed = false,
                dark = false,
                minimal = false,
                look = "",
                iconPack = "com.example.pack",
                packFallback = clearFallback,
            )
        )
        assertFalse(
            IconFactory.supportsInstagramClearToggle(
                themed = true,
                dark = false,
                minimal = false,
                look = IconFactory.LOOK_CLEAR_COLOUR,
                iconPack = "com.example.pack",
                packFallback = IconFactory.PackFallback(),
            )
        )

        val prev = IconFactory.clearInstagramWhite
        try {
            IconFactory.clearInstagramWhite = false
            assertFalse(IconFactory.clearInstagramWhite)
            val whiteScope = RenderScope(
                shape = IconShape.SQUIRCLE,
                keepSquircle = false,
                comicBorder = true,
                iconShine = true,
                themeColor = 0,
                themeGlyphDark = false,
                clearInstagramWhite = true,
            )
            RenderScope.with(whiteScope) {
                assertTrue(IconFactory.clearInstagramWhite)
            }
            assertFalse(IconFactory.clearInstagramWhite)
        } finally {
            IconFactory.clearInstagramWhite = prev
        }
    }
}
