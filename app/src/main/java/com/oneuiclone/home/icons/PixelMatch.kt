package com.oneuiclone.home.icons

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Icon theme › Pixel Match ([IconFactory.LOOK_PIXEL_MATCH]): Pixel Launcher's themed icons (mockup A of
 * mockups/pixel-themed-icons-mockups.html). The symbol is tinted from the colour palette rather than white, on a flat
 * plate much deeper than it (dark mode) or much paler (light mode).
 */
object PixelMatch {

    /** A mode's two colours, both opaque. */
    data class Tones(val plate: Int, val ink: Int)

    /** The plate's colour strength as a share of the symbol's in dark mode (Android's accent2 to accent1: 16 to 36). */
    private const val PLATE_CHROMA = 16.0 / 36.0
    /** The most colour strength a picked colour keeps, so a vivid one still reads as Pixel's soft tones. */
    private const val MAX_CHROMA = 60f

    /**
     * The colours for [picked] (Icons › Icon colour), or for the colour palette when it's 0: then they're the very
     * ones Pixel Launcher uses (its themed_icon_color and themed_icon_background_color).
     */
    fun tones(context: Context, picked: Int, night: Boolean): Tones =
        if (picked != 0) tones(picked, night)
        else if (night) Tones(context.getColor(android.R.color.system_accent2_800), context.getColor(android.R.color.system_accent1_200))
        else Tones(context.getColor(android.R.color.system_accent1_100), context.getColor(android.R.color.system_accent1_700))

    /** The same tones built from any one colour, as Android builds its palette from the wallpaper's. */
    fun tones(seed: Int, night: Boolean): Tones {
        val hct = FloatArray(3)
        ColorUtils.colorToM3HCT(seed or Color.BLACK, hct)
        val hue = hct[0]
        val chroma = hct[1].coerceAtMost(MAX_CHROMA)
        return if (night) Tones(ColorUtils.M3HCTToColor(hue, (chroma * PLATE_CHROMA).toFloat(), 20f), ColorUtils.M3HCTToColor(hue, chroma, 80f))
        else Tones(ColorUtils.M3HCTToColor(hue, chroma, 90f), ColorUtils.M3HCTToColor(hue, chroma, 30f))
    }
}
