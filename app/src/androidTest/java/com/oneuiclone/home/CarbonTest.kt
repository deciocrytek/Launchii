package com.oneuiclone.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import com.oneuiclone.home.icons.Carbon
import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.settings.IconThemeActivity
import org.junit.Assert.*
import org.junit.Test

class CarbonTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun carbonIsSelectableAndAllMarksDraw() {
        val id = IconThemeActivity.CARBON
        assertEquals("Carbon", IconThemeActivity.STYLES[id])
        assertEquals(1, IconThemeActivity.GROUPS.sumOf { it.second.count { style -> style == id } })
        val spec = IconThemeActivity.packFallbackForStyle(id, 0)
        assertTrue(spec.themed)
        assertEquals(IconFactory.LOOK_CARBON, spec.look)
        val packages = listOf(
            "com.google.android.apps.accessibility.magnifier",
            "com.google.android.apps.youtube.music",
            "app.feedii",
            "com.t3tools.t3code",
            "com.instagram.android",
            "com.waze",
            "com.android.chrome",
            "com.google.android.apps.photos",
            "com.decio.twincamera",
            "com.google.android.apps.messaging",
            "com.museapp.muse",
            "com.skipii",
            "com.derek.arrudaledger",
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.maps",
            "com.google.android.youtube",
            "com.google.android.apps.docs",
            "com.google.android.calendar",
            "com.google.android.keep",
            "com.google.android.dialer",
            "com.google.android.gm",
            "com.google.android.apps.bard",
            "com.twitter.android",
            "com.instagram.barcelona",
            "com.life360.android.safetymapd",
            "com.facebook.katana",
            "com.scopely.monopolygo",
            "com.github.android",
        )
        val images = packages.map { pkg -> Carbon.render(context, 120, pkg) { error(pkg) } } +
            Carbon.split(context, 120)
        val sheet = Bitmap.createBitmap(720, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        images.forEachIndexed { index, image ->
            val pixels = IntArray(120 * 120)
            image.getPixels(pixels, 0, 120, 0, 0, 120, 120)
            assertTrue("mark $index", pixels.count { it == Carbon.INK } > 80)
            assertTrue(pixels.count { it == Carbon.PLATE } > 6000)
            assertEquals(0, pixels[0])
            canvas.drawBitmap(image, index % 6 * 120f, index / 6 * 120f, null)
        }
        context.cacheDir.resolve("carbon-test.png").outputStream().use {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun unmatchedAppKeepsItsOutline() {
        val image = Carbon.render(context, 100, "test.unknown") {
            Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawCircle(48f, 48f, 32f, Paint())
            }
        }
        assertEquals(Carbon.PLATE, image.getPixel(50, 50))
        assertTrue((15..30).any { image.getPixel(it, 50) == Carbon.INK })
    }
}
