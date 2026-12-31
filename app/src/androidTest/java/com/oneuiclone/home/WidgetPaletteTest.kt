package com.oneuiclone.home

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.view.View.MeasureSpec
import android.widget.RemoteViews
import androidx.test.platform.app.InstrumentationRegistry
import com.oneuiclone.home.icons.QuietStyle
import com.oneuiclone.home.model.Layouts
import com.oneuiclone.home.settings.IconThemeActivity
import com.oneuiclone.home.settings.Prefs
import com.oneuiclone.home.ui.WidgetGlass
import com.oneuiclone.home.widgets.BubblesWidget
import com.oneuiclone.home.widgets.WidgetManager
import com.oneuiclone.home.widgets.WidgetPalette
import com.oneuiclone.home.widgets.WidgetStyles
import org.junit.Assert.*
import org.junit.Test

class WidgetPaletteTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun palette(vararg overrides: Pair<String, Any>): WidgetPalette? {
        val prefs = Prefs.readOnly(context.getSharedPreferences("home_settings", Context.MODE_PRIVATE),
            mapOf(*overrides), Layouts.ICON_KEYS)
        return WidgetPalette.from(context, prefs, systemNight = false)
    }

    @Test fun builtInThemesAreIndependentAndResetWhenRemoved() {
        val first = -901
        val second = -902
        fun choice(id: Int) = WidgetStyles.theme(context, id, context.packageName)
        try {
            WidgetStyles.setTheme(context, first, WidgetStyles.THEME_LIGHT)
            WidgetStyles.setTheme(context, second, WidgetStyles.THEME_DARK)
            assertEquals(WidgetStyles.THEME_LIGHT, choice(first))
            assertEquals(WidgetStyles.THEME_DARK, choice(second))
            WidgetStyles.clear(context, first)
            assertEquals(WidgetStyles.THEME_ICONS, choice(first))
            assertEquals(WidgetStyles.THEME_DARK, choice(second))
        } finally {
            WidgetStyles.clear(context, first)
            WidgetStyles.clear(context, second)
        }
    }

    @Test fun builtInBlurFadesTheBackgroundButKeepsTheSpaceTintAndForeground() {
        val icons = WidgetPalette(0x55331199, Color.WHITE, Color.YELLOW)
        fun style(saved: Int?) = WidgetStyles.builtIn(WidgetStyles.THEME_ICONS, saved, icons, false)
        assertFalse(style(null).glass)
        assertTrue(style(0).glass)
        assertEquals(255, Color.alpha(style(0).colors.plate))
        assertTrue(Color.alpha(style(50).colors.plate) in 86..254)
        assertEquals(icons, style(100).colors)
        for (t in listOf(0, 50, 100)) assertEquals(icons.ink, style(t).colors.ink)
        assertEquals(Color.TRANSPARENT, WidgetStyles.builtIn(WidgetStyles.THEME_ICONS, 100, null, false).colors.plate)
    }

    @Test fun builtInPlainThemesRemoveTheOriginalPlateOnlyWhenBlurIsSelected() {
        val icons = WidgetPalette(Color.RED, Color.WHITE, Color.YELLOW)
        for (theme in listOf(WidgetStyles.THEME_LIGHT, WidgetStyles.THEME_DARK, WidgetStyles.THEME_AUTO)) {
            for (night in listOf(false, true)) {
                val original = WidgetStyles.builtIn(theme, null, icons, night)
                val blurred = WidgetStyles.builtIn(theme, 23, icons, night)
                assertFalse(original.glass)
                assertTrue(Color.alpha(original.colors.plate) > 0)
                assertTrue(blurred.glass)
                assertEquals(Color.TRANSPARENT, blurred.colors.plate)
                assertEquals(original.colors.ink, blurred.colors.ink)
                assertNull(blurred.iconTransparency)
            }
        }
    }

    @Test fun bubblesKeepAppArtworkInsideTheSelectedFrame() {
        val icon = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (mode in listOf(WidgetStyles.THEME_LIGHT, WidgetStyles.THEME_DARK)) {
            val colors = requireNotNull(WidgetStyles.builtInOverride(mode, systemNight = false))
            assertEquals(mode, colors.mode)
            val framed = BubblesWidget.framedIcon(icon, colors.plate)
            assertEquals(Color.RED, framed.getPixel(50, 50))
            assertEquals(Color.alpha(colors.plate), Color.alpha(framed.getPixel(50, 6)))
            assertEquals(mode == WidgetStyles.THEME_LIGHT, Color.red(framed.getPixel(50, 6)) > 128)
            assertEquals(Color.RED, icon.getPixel(50, 6))
        }
    }

    @Test fun builtInStylesHaveDistinctWidgetPalettesAndDefaultResets() {
        assertNull(palette())
        val styles = IconThemeActivity.STYLES.indices.drop(1)
        val results = styles.map { i ->
            val colors = requireNotNull(palette("icon_pack" to "example", "icon_pack_fallback_enabled" to true,
                "icon_pack_fallback_style" to i, "theme_color" to 0xff824c98.toInt()))
            assertEquals(65, colors.resources.size())
            colors
        }
        assertEquals(styles.size, results.distinct().size)
    }

    @Test fun retiredLookAndUnknownPackStyleFallBackToThemed() {
        val unknownStyle = IconThemeActivity.STYLES.size
        val saved = Prefs.readOnly(context.getSharedPreferences("home_settings", Context.MODE_PRIVATE),
            mapOf("themed_icons" to true, "icon_look" to "golden_butter", "icon_pack_fallback_style" to unknownStyle),
            Layouts.ICON_KEYS)
        assertEquals("", saved.iconLook)
        assertEquals(1, IconThemeActivity.style(saved))
        assertEquals(1, saved.iconPackFallbackStyle)
        assertEquals(palette("themed_icons" to true), WidgetPalette.from(context, saved, systemNight = false))
        assertEquals(palette("themed_icons" to true), palette("icon_pack" to "example",
            "icon_pack_fallback_enabled" to true, "icon_pack_fallback_style" to unknownStyle))
    }

    @Test fun quietUsesTheExactIconPlateAndInkAndRespectsLightOverride() {
        val quiet = QuietStyle(QuietStyle.IRIS, 47, 28)
        val colors = requireNotNull(palette("themed_icons" to true, "icon_look" to "quiet",
            "quiet_color" to quiet.color, "quiet_transparency" to quiet.transparency, "quiet_outline" to quiet.outline))
        assertEquals(quiet.plate, colors.plate)
        assertEquals(quiet.rim, colors.rim)
        assertEquals(quiet.color, colors.ink)
        assertEquals(WidgetStyles.THEME_DARK, colors.mode)
        assertEquals(WidgetStyles.THEME_LIGHT, colors.forMode(false).mode)
    }

    @Test fun atAGlanceKeepsClearFrostEvenWithDarkOverride() {
        val quiet = requireNotNull(palette("themed_icons" to true, "icon_look" to "quiet",
            "quiet_color" to 0xff661538.toInt()))
        val google = "com.google.android.googlequicksearchbox"
        val legacy = ComponentName(google, "com.google.android.apps.gsa.staticplugins.smartspace.widget.SmartspaceWidgetProvider")
        val glance = ComponentName(google, "com.google.android.apps.search.assistant.verticals.ambient.smartspace.widget.SmartspaceGlanceWidgetReceiver")
        for (colors in listOf(quiet, quiet.forMode(true))) {
            assertTrue(Color.alpha(colors.plate) > 0)
            assertEquals(Color.TRANSPARENT, colors.glassTint(legacy))
            assertEquals(Color.TRANSPARENT, colors.glassTint(glance))
            assertEquals(colors.plate, colors.glassTint(ComponentName(google, "com.google.android.googlequicksearchbox.SearchWidgetProvider")))
            assertEquals(colors.plate, colors.glassTint(ComponentName("other.provider", legacy.className)))
        }
    }

    @Test fun reusedHostDropsIconTintAndProviderBackgroundForEveryPlainTheme() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val host = WidgetManager.RoundedWidgetView(context)
            host.updateAppWidget(RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
                setInt(android.R.id.text1, "setBackgroundColor", Color.BLACK)
                setTextViewText(android.R.id.text1, "")
            })
            val wallpaper = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            val glass = WidgetGlass().apply { publishPrepared(wallpaper, 1f, wallpaper, 1f) }
            val ink = if (context.resources.configuration.isNightModeActive) Color.WHITE else Color.BLACK
            val icons = WidgetPalette(Color.RED, ink, Color.RED)
            val result = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            fun center(theme: Int, saved: Int?): Int {
                host.style(WidgetStyles.blur(theme, saved, icons), glass)
                val size = MeasureSpec.makeMeasureSpec(256, MeasureSpec.EXACTLY)
                host.measure(size, size)
                host.layout(0, 0, 256, 256)
                result.eraseColor(Color.TRANSPARENT)
                host.draw(Canvas(result))
                return result.getPixel(128, 128)
            }
            for (theme in listOf(WidgetStyles.THEME_AUTO, WidgetStyles.THEME_LIGHT, WidgetStyles.THEME_DARK)) {
                assertEquals(Color.RED, center(WidgetStyles.THEME_ICONS, 100))
                assertEquals(Color.BLUE, center(theme, 37))
                assertEquals(Color.BLACK, center(theme, null))
            }
        }
    }

    @Test fun keyedBackgroundTintsOnlyTheGlassAndKeepsContent() {
        val raw = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
            setPixel(8, 8, Color.GREEN)
        }
        val capture = WidgetManager.WidgetCapture(raw, keyColor = Color.BLACK, opacity = 0f,
            tint = 0x80ff0000.toInt(), hasGlass = true)
        val glass = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val result = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        capture.drawWithGlass(Canvas(result), 16, 16, glass, 1f, Matrix())
        assertEquals(Color.rgb(128, 0, 127), result.getPixel(0, 0))
        assertEquals(Color.GREEN, result.getPixel(8, 8))
    }
}
