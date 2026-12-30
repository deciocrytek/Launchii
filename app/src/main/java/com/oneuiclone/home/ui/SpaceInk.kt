package com.oneuiclone.home.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import com.oneuiclone.home.model.Layouts

/**
 * The colour of a space's name and symbol (the Home pill's space chip and the Switch space deck): a light pastel of
 * the most prominent colour (WallpaperColors.primaryColor) of the wallpaper that space shows, so it sits with any
 * wallpaper (0.366). The space in use reads the wallpaper on screen; the others their newest wallpaper's thumbnail
 * (their own with Own wallpaper, else the shared one). A space with no known wallpaper keeps its symbol's old colour.
 */
object SpaceInk {

    /** One ink per entry of [spaces], in order. */
    fun of(context: Context, spaces: List<Layouts.Layout>, activeId: Int): IntArray {
        val active = spaces.firstOrNull { it.id == activeId }
        // the wallpaper on screen: Launchii's own picture when it put it there (its colours are right the moment a
        // space switch starts the crossfade), else Android's colours for whatever wallpaper is set
        val shown = active?.let { WallpaperHistory.newestPrimary(context, it.wallpaperOwner, onScreen = true) }?.takeIf { it != 0 }
            ?: try {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb() ?: 0
            } catch (_: Exception) { 0 }
        val byOwner = HashMap<String, Int>()
        return IntArray(spaces.size) { i ->
            val l = spaces[i]
            val owner = l.wallpaperOwner
            val prominent = if (shown != 0 && (l.id == activeId || owner == active?.wallpaperOwner)) shown
                else byOwner.getOrPut(owner) { WallpaperHistory.newestPrimary(context, owner) }
            if (prominent != 0) fromColor(prominent) else legacy(l.symbol, i)
        }
    }

    /** The ink of the space in use alone. */
    fun active(context: Context): Int {
        val spaces = try { Layouts.list(context, includeLiveIcons = false) } catch (_: Exception) { emptyList() }
        if (spaces.isEmpty()) return legacy("home", 0)
        val id = Layouts.activeId(context)
        val i = spaces.indexOfFirst { it.id == id }.coerceAtLeast(0)
        return of(context, spaces, id)[i]
    }

    /**
     * A wallpaper colour as ink: its hue, lifted to a soft pastel (the lightness of the old fixed inks). Near-grey
     * wallpapers give a near-white ink rather than inventing a hue; dull or dark ones are given enough colour to read.
     */
    fun fromColor(c: Int): Int {
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        val chroma = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(c, hsl)
        hsl[1] = if (chroma < .05f) chroma * 2f else (.45f + hsl[1] * .6f).coerceAtMost(1f)
        hsl[2] = .87f
        return ColorUtils.HSLToColor(hsl)
    }

    /** The fixed inks from before (0.351), for a space whose wallpaper isn't known. */
    fun legacy(symbol: String, index: Int): Int = when (symbol) {
        "home" -> 0xFFFFD2B6.toInt()
        "work" -> 0xFFCDF0FF.toInt()
        "moon" -> 0xFFFFE8CF.toInt()
        else -> ColorUtils.blendARGB(Layouts.accentAt(index), -1, .66f)
    }
}
