package com.oneuiclone.home.widgets

import org.junit.Assert.*
import org.junit.Test

class WidgetStylesTest {
    private val icons = WidgetPalette(0xff311159.toInt(), -1, 0xff8546ab.toInt())
    private val plainThemes = listOf(WidgetStyles.THEME_AUTO, WidgetStyles.THEME_LIGHT, WidgetStyles.THEME_DARK)

    @Test fun builtInAutoTracksThePhoneAndFixedModesIgnoreIt() {
        val light = requireNotNull(WidgetStyles.builtInOverride(WidgetStyles.THEME_LIGHT, false))
        val dark = requireNotNull(WidgetStyles.builtInOverride(WidgetStyles.THEME_DARK, true))
        assertNotEquals(light.plate, dark.plate)
        assertNotEquals(light.ink, dark.ink)
        for (night in listOf(false, true)) {
            assertEquals(if (night) dark else light, WidgetStyles.builtInOverride(WidgetStyles.THEME_AUTO, night))
            assertEquals(light, WidgetStyles.builtInOverride(WidgetStyles.THEME_LIGHT, night))
            assertEquals(dark, WidgetStyles.builtInOverride(WidgetStyles.THEME_DARK, night))
            assertNull(WidgetStyles.builtInOverride(WidgetStyles.THEME_ICONS, night))
        }
    }

    @Test fun plainThemesAlwaysUseUntintedFullFrost() {
        for (theme in plainThemes) {
            assertEquals(100, WidgetStyles.fixedTransparency(theme))
            for (saved in listOf(0, 37, 100)) {
                val blur = requireNotNull(WidgetStyles.blur(theme, saved, icons))
                assertEquals(100, blur.transparency)
                assertNull(blur.palette)
            }
        }
    }

    @Test fun iconsKeepTheirSliderAndPaletteEvenAtFullTransparency() {
        assertNull(WidgetStyles.fixedTransparency(WidgetStyles.THEME_ICONS))
        for (saved in listOf(0, 37, 100)) {
            val blur = requireNotNull(WidgetStyles.blur(WidgetStyles.THEME_ICONS, saved, icons))
            assertEquals(saved, blur.transparency)
            assertSame(icons, blur.palette)
        }
    }

    @Test fun originalNeverAppliesGlassOrIconColors() {
        for (theme in plainThemes + WidgetStyles.THEME_ICONS) {
            assertNull(WidgetStyles.blur(theme, null, icons))
        }
    }
}
