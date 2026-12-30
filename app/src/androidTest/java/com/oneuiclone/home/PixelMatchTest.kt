package com.oneuiclone.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.icons.PixelMatch
import org.junit.Assert.*
import org.junit.Test

class PixelMatchTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun near(want: Int, got: Int, by: Int = 3) = assertTrue("${Integer.toHexString(want)} ${Integer.toHexString(got)}",
        listOf(16, 8, 0).all { kotlin.math.abs((want shr it and 255) - (got shr it and 255)) <= by })

    /** Android's own palettes (Material's Tonal Spot): from accent1_400 to the four tones Pixel uses. */
    @Test fun aColourGivesTheTonesAndroidWouldBuildFromIt() {
        // accent1_400, accent2_800, accent1_200, accent1_100, accent1_700
        for (p in listOf(listOf(0x7c8fc8, 0x2a3042, 0xb3c5ff, 0xdae1ff, 0x314578), listOf(0x619e73, 0x223527, 0x96d5a6, 0xb1f1c1, 0x12512e))) {
            val dark = PixelMatch.tones(p[0], night = true); val light = PixelMatch.tones(p[0], night = false)
            near(p[1], dark.plate); near(p[2], dark.ink); near(p[3], light.plate); near(p[4], light.ink)
        }
    }

    @Test fun everyColourStaysReadable() {
        for (h in 0 until 360 step 15) for (s in listOf(0f, .4f, 1f)) for (v in listOf(0f, .5f, 1f)) for (night in listOf(true, false)) {
            val t = PixelMatch.tones(Color.HSVToColor(floatArrayOf(h.toFloat(), s, v)), night)
            assertTrue("$h $s $v", ColorUtils.calculateContrast(t.ink, t.plate) > 6)
        }
    }

    @Test fun drawsTheTintedSymbolOnAFlatPlateWithOrWithoutAMonochromeLayer() {
        val size = 180
        fun dot(c: Int) = InsetDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c) }, .36f)
        val mono = AdaptiveIconDrawable(ColorDrawable(Color.RED), dot(Color.YELLOW), dot(Color.BLACK))
        val plain = AdaptiveIconDrawable(ColorDrawable(Color.RED), dot(Color.WHITE))
        val factory = IconFactory(context).apply { ownColour = 0xff7c8fc8.toInt() }
        for (icon in listOf(mono, plain)) for ((mode, night) in listOf(IconFactory.MODE_DARK to true, IconFactory.MODE_LIGHT to false)) {
            val b = factory.homeIcon(icon, size, !night, themed = true, themeAll = true, plateAlpha = 1f,
                look = IconFactory.LOOK_PIXEL_MATCH, lookMode = mode).first
            val t = PixelMatch.tones(0xff7c8fc8.toInt(), night)
            near(t.ink, b.getPixel(size / 2, size / 2), 1)
            // flat: the same plate at the top, the foot and the side, no contour
            for ((x, y) in listOf(size / 2 to 6, size / 2 to size - 7, 6 to size / 2, 30 to 30)) assertEquals(t.plate, b.getPixel(x, y))
            assertEquals(0, b.getPixel(0, 0))
        }
    }

    /** Every launchable app here, dark then light, for looking at (cache/pixel-match.png). */
    @Test fun sheet() {
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0).take(24)
        val sheet = Bitmap.createBitmap(8 * 200, 6 * 200, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        val factory = IconFactory(context)
        for ((j, night) in listOf(true, false).withIndex()) {
            factory.ownColour = 0
            c.save(); c.clipRect(0, j * 600, 1600, j * 600 + 600); c.drawColor(if (night) 0xff0b0f18.toInt() else 0xff9fb0e6.toInt()); c.restore()
            apps.forEachIndexed { i, a ->
                val b = factory.homeIcon(a.loadIcon(pm), 160, night, themed = true, themeAll = true, plateAlpha = 1f,
                    pkg = a.activityInfo.packageName, look = IconFactory.LOOK_PIXEL_MATCH).first
                c.drawBitmap(b, i % 8 * 200f + 20, j * 600f + i / 8 * 200f + 20, null)
            }
        }
        context.cacheDir.resolve("pixel-match.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
