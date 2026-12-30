package com.oneuiclone.home.icons

import com.oneuiclone.home.settings.IconThemeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeumorphTest {

    @Test
    fun mapsBrandColorsToCuratedNeumorphRoles() {
        assertEquals(Neumorph.Role.CORAL, Neumorph.pickRole(0xFFE53935.toInt()))
        assertEquals(Neumorph.Role.AMBER, Neumorph.pickRole(0xFFFFB300.toInt()))
        assertEquals(Neumorph.Role.EMERALD, Neumorph.pickRole(0xFF00B85C.toInt()))
        assertEquals(Neumorph.Role.CYAN, Neumorph.pickRole(0xFF18B8E0.toInt()))
        assertEquals(Neumorph.Role.BLUE, Neumorph.pickRole(0xFF1A73E8.toInt()))
        assertEquals(Neumorph.Role.INDIGO, Neumorph.pickRole(0xFF6B42FF.toInt()))
        assertEquals(Neumorph.Role.BERRY, Neumorph.pickRole(0xFFE1306C.toInt()))
        assertEquals(Neumorph.Role.SLATE, Neumorph.pickRole(0xFF1C1D22.toInt()))
        assertEquals(Neumorph.Role.SLATE, Neumorph.pickRole(0xFF9EA2AA.toInt()))
    }

    @Test
    fun resolvesNeumorphStylesAndPlates() {
        assertEquals(Neumorph.Style.CLOUD_CLAY, Neumorph.styleForLook(IconFactory.LOOK_CLOUD_CLAY))
        assertEquals(Neumorph.Style.OBSIDIAN_TACTILE, Neumorph.styleForLook(IconFactory.LOOK_OBSIDIAN_TACTILE))
        assertNull(Neumorph.styleForLook(IconFactory.LOOK_CARBON))
        assertNull(Neumorph.styleForLook(""))

        assertEquals(Neumorph.CLAY_PLATE, IconFactory.lookPlate(IconFactory.LOOK_CLOUD_CLAY, night = false))
        assertEquals(Neumorph.CLAY_PLATE, IconFactory.lookPlate(IconFactory.LOOK_CLOUD_CLAY, night = true))
        assertEquals(Neumorph.OBSIDIAN_PLATE, IconFactory.lookPlate(IconFactory.LOOK_OBSIDIAN_TACTILE, night = false))
        assertEquals(Neumorph.OBSIDIAN_PLATE, IconFactory.lookPlate(IconFactory.LOOK_OBSIDIAN_TACTILE, night = true))
        assertTrue(IconFactory.LOOK_CLOUD_CLAY !in IconFactory.GLASS_LOOKS)
        assertTrue(IconFactory.LOOK_OBSIDIAN_TACTILE !in IconFactory.GLASS_LOOKS)
    }

    @Test
    fun bothNeumorphThemesAreRegisteredInIconThemeSettings() {
        assertEquals(IconThemeActivity.STYLES.size, IconThemeActivity.SUMMARIES.size)

        val clay = IconThemeActivity.CLOUD_CLAY
        val obsidian = IconThemeActivity.OBSIDIAN_TACTILE
        assertEquals("Cloud Clay", IconThemeActivity.STYLES[clay])
        assertEquals("Obsidian Tactile", IconThemeActivity.STYLES[obsidian])

        assertEquals(1, IconThemeActivity.GROUPS.sumOf { it.second.count { s -> s == clay } })
        assertEquals(1, IconThemeActivity.GROUPS.sumOf { it.second.count { s -> s == obsidian } })

        val clayFallback = IconThemeActivity.packFallbackForStyle(clay, 0)
        assertTrue(clayFallback.themed)
        assertEquals(IconFactory.LOOK_CLOUD_CLAY, clayFallback.look)

        val obsFallback = IconThemeActivity.packFallbackForStyle(obsidian, 0)
        assertTrue(obsFallback.themed)
        assertEquals(IconFactory.LOOK_OBSIDIAN_TACTILE, obsFallback.look)
    }
}
