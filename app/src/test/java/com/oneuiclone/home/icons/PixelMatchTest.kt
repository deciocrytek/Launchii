package com.oneuiclone.home.icons

import com.oneuiclone.home.settings.IconThemeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelMatchTest {

    @Test
    fun isRegisteredOnceBesideThemed() {
        val id = IconThemeActivity.PIXEL_MATCH
        assertEquals(IconThemeActivity.STYLES.size, IconThemeActivity.SUMMARIES.size)
        assertEquals("Pixel Match", IconThemeActivity.STYLES[id])
        assertEquals(1, IconThemeActivity.GROUPS.sumOf { it.second.count { s -> s == id } })
        val simple = IconThemeActivity.GROUPS.first().second
        assertEquals(simple.indexOf(1) + 1, simple.indexOf(id))
        val fallback = IconThemeActivity.packFallbackForStyle(id, 50)
        assertTrue(fallback.themed)
        assertEquals(IconFactory.LOOK_PIXEL_MATCH, fallback.look)
        assertEquals(1f, fallback.plateAlpha)
    }

    @Test
    fun followsThePaletteAndNeedsNoGlass() {
        assertTrue(IconFactory.usesPalette(themed = true, dark = false, minimal = false, look = IconFactory.LOOK_PIXEL_MATCH))
        assertFalse(IconFactory.usesPalette(themed = true, dark = true, minimal = false, look = IconFactory.LOOK_PIXEL_MATCH))
        assertTrue(IconFactory.LOOK_PIXEL_MATCH !in IconFactory.GLASS_LOOKS)
    }
}
