package com.oneuiclone.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.icons.IconShape
import com.oneuiclone.home.icons.Neumorph
import com.oneuiclone.home.ui.FolderController
import com.oneuiclone.home.ui.IconView
import com.oneuiclone.home.ui.LaunchCard
import org.junit.Assert.*
import org.junit.Test

class NeumorphTransitionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val dp = DeviceProfile(900, 2000, 2f, Rect())
    private val size = dp.iconSizePx
    private val side = size * 2
    private val inset = (side - size) / 2

    private fun render(view: View): Bitmap {
        val spec = View.MeasureSpec.makeMeasureSpec(side, View.MeasureSpec.EXACTLY)
        view.measure(spec, spec)
        view.layout(0, 0, side, side)
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private fun icon(style: Neumorph.Style?) = IconView(context, dp).apply {
        icon = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        showLabel = false
        neumorphOverride = style
    }

    @Test fun folderFlightMatchesGridInBothDirections() = instrumentation.runOnMainSync {
        val original = IconShape.current
        try {
            for (shape in IconShape.ALL) for (style in Neumorph.Style.entries) {
                IconShape.current = shape
                val target = icon(style)
                val resting = render(target)
                val fly = FolderController.FlyingIcon(context, target, target.icon)
                val overlay = FrameLayout(context).apply {
                    clipChildren = false
                    addView(fly, FrameLayout.LayoutParams(size, size).apply { leftMargin = inset; topMargin = inset })
                }
                fun frame(progress: Float): Bitmap {
                    fly.mix = progress
                    return render(overlay)
                }
                fun shadow(bitmap: Bitmap) = Color.alpha(bitmap.getPixel(inset + size + 1, side / 2))
                val start = frame(0f)
                val middle = frame(0.5f)
                assertEquals(0, shadow(start))
                assertTrue(shadow(middle) in 1 until shadow(resting))
                assertTrue("$shape $style handoff", frame(1f).sameAs(resting))
                assertTrue(frame(0.5f).sameAs(middle))
                assertTrue(frame(0f).sameAs(start))
                assertTrue(render(target).sameAs(resting))
            }
        } finally { IconShape.current = original }
    }

    @Test fun cardKeepsBothShadowEdgesAtTakeoff() = instrumentation.runOnMainSync {
        for (style in Neumorph.Style.entries) {
            val target = icon(style)
            val resting = render(target)
            val card = LaunchCard(context).apply {
                from.set(inset.toFloat(), inset.toFloat(), (inset + size).toFloat(), (inset + size).toFloat())
                icon = target.icon
                sourceShadow = target.outerShadow()
                splashIconPx = size.toFloat()
                startRadius = size * 0.4f
            }
            val first = render(card)
            for (x in listOf(inset - 2, inset + size + 1)) {
                assertTrue(Color.alpha(resting.getPixel(x, side / 2)) > 0)
                assertEquals(resting.getPixel(x, side / 2), first.getPixel(x, side / 2))
            }
        }
    }

    @Test fun cacheFollowsSizeThemeAndOptOut() = instrumentation.runOnMainSync {
        val target = icon(Neumorph.Style.CLOUD_CLAY)
        val original = target.outerShadow()
        assertSame(original, target.outerShadow())
        target.sizeOverride = size + 8
        assertEquals(size + 8, target.outerShadow()?.size)
        target.neumorphOverride = Neumorph.Style.OBSIDIAN_TACTILE
        assertEquals(Neumorph.Style.OBSIDIAN_TACTILE, target.outerShadow()?.style)
        target.neumorphOverride = null
        assertNull(target.outerShadow())
    }

    @Test fun hiddenReturnShadowBloomsUnderLandingSurface() = instrumentation.runOnMainSync {
        for (style in Neumorph.Style.entries) {
            val target = icon(style)
            val resting = render(target)
            target.iconVisible = false
            target.hiddenShadowAlpha = 0f
            val empty = render(target)
            assertEquals(0, Color.alpha(empty.getPixel(side / 2, side / 2)))
            assertEquals(0, Color.alpha(empty.getPixel(inset + size + 1, side / 2)))

            target.hiddenShadowAlpha = 0.5f
            val mid = render(target)
            assertNotEquals(Color.BLUE, mid.getPixel(side / 2, side / 2))
            assertTrue(Color.alpha(mid.getPixel(inset + size + 1, side / 2)) in 1 until Color.alpha(resting.getPixel(inset + size + 1, side / 2)))

            target.hiddenShadowAlpha = 1f
            val landed = render(target)
            assertNotEquals(Color.BLUE, landed.getPixel(side / 2, side / 2))
            assertEquals(resting.getPixel(inset - 2, side / 2), landed.getPixel(inset - 2, side / 2))
            assertEquals(resting.getPixel(inset + size + 1, side / 2), landed.getPixel(inset + size + 1, side / 2))

            target.iconVisible = true
            assertEquals(0f, target.hiddenShadowAlpha)
            assertTrue(render(target).sameAs(resting))
        }
    }
}
