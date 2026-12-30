package com.oneuiclone.home.widgets

import com.oneuiclone.home.icons.Carbon
import com.oneuiclone.home.icons.Neumorph

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.util.SparseIntArray
import androidx.core.graphics.ColorUtils
import com.oneuiclone.home.icons.IconFactory.Companion as Icons
import com.oneuiclone.home.icons.Puffy
import com.oneuiclone.home.settings.IconThemeActivity
import com.oneuiclone.home.settings.Prefs
import kotlin.math.roundToInt

/** A Space's widget colours. Only the background is frosted. Providers keep their own artwork and controls. */
data class WidgetPalette(
    val plate: Int,
    val ink: Int,
    val accent: Int,
    val rim: Int = 0,
    val bare: Boolean = false,
) {
    val mode get() = if (ColorUtils.calculateLuminance(ink) > .32) WidgetStyles.THEME_DARK else WidgetStyles.THEME_LIGHT

    /** Google draws At a Glance as a translucent pill with a separate weather badge. Keep its
     * wallpaper frost clear even when a light/dark override gives the icon plate a dark scrim.
     * Both the legacy and Glance providers are in Google's smartspace namespace. */
    fun glassTint(provider: ComponentName?): Int =
        if (provider?.packageName == "com.google.android.googlequicksearchbox" &&
            provider.className.contains(".smartspace.", ignoreCase = true)) Color.TRANSPARENT else plate

    /** Keep the provider's text readable when a widget has an explicit light/dark override. */
    fun forMode(dark: Boolean): WidgetPalette {
        if (dark == (mode == WidgetStyles.THEME_DARK)) return this
        val paper = if (dark) 0xff15151b.toInt() else 0xfffffaf6.toInt()
        return copy(plate = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(paper, accent, .14f), maxOf(135, Color.alpha(plate))),
            ink = if (dark) Color.WHITE else Icons.DARK_GLYPH_COLOR)
    }

    // AppWidgetHostView replaces the five system colour ramps. Match their tone ordering so secondary
    // labels, checked states and progress tracks retain contrast, even for a custom near-white accent.
    val resources by lazy(LazyThreadSafetyMode.NONE) {
        val colors = SparseIntArray(65)
        val tones = intArrayOf(100, 99, 95, 90, 80, 70, 60, 50, 40, 30, 20, 10, 0)
        fun ramp(first: Int, seed: Int, strength: Float) {
            val lab = DoubleArray(3)
            ColorUtils.colorToLAB(seed or Color.BLACK, lab)
            for ((i, tone) in tones.withIndex()) {
                val k = strength * minOf(1f, tone / 25f, (100 - tone) / 15f)
                colors.put(first + i, ColorUtils.LABToColor(tone.toDouble(), lab[1] * k, lab[2] * k))
            }
        }
        ramp(android.R.color.system_neutral1_0, ink, .60f)
        ramp(android.R.color.system_neutral2_0, accent, .32f)
        ramp(android.R.color.system_accent1_0, accent, 1f)
        ramp(android.R.color.system_accent2_0, accent, .65f)
        ramp(android.R.color.system_accent3_0, ink, .85f)
        colors
    }

    companion object {
        fun from(context: Context, prefs: Prefs, systemNight: Boolean): WidgetPalette? {
            val style = if (prefs.iconPack.isEmpty()) IconThemeActivity.style(prefs) else prefs.activePackFallbackStyle
            val config = IconThemeActivity.packFallbackForStyle(style, prefs.glassIconTransparency)
            if (!config.enabled) return null
            val look = config.look
            val night = Icons.lookNight(prefs.iconMode, systemNight)
            val accent = prefs.themeColor.takeIf { it != 0 }?.or(Color.BLACK) ?: context.getColor(android.R.color.system_accent1_400)
            val white = Color.WHITE
            val charcoal = 0xff202027.toInt()
            fun tint(c: Int, amount: Float) = ColorUtils.setAlphaComponent(c, (amount * 255).roundToInt())
            fun accented(alpha: Float, ink: Int, rim: Int = 0): WidgetPalette {
                val readable = if (alpha < .65f || ColorUtils.calculateContrast(ink, accent) >= 3) ink
                    else if (ColorUtils.calculateLuminance(accent) > .18) charcoal else white
                return WidgetPalette(tint(accent, alpha), readable, accent, rim)
            }
            fun card(opacity: Float, highlight: Int, ink: Int? = null): WidgetPalette {
                val color = Icons.lookPlate(look, night)
                return WidgetPalette(tint(color, opacity), ink ?: if (ColorUtils.calculateLuminance(color) > .4) charcoal else white, highlight)
            }
            return when {
                config.dark -> WidgetPalette(0xb5121216.toInt(), white, accent)
                config.minimal -> WidgetPalette(0x18000000, white, white, bare = true)
                look.isEmpty() -> accented(config.plateAlpha,
                    if (prefs.themeGlyphDark) Icons.DARK_GLYPH_COLOR else white)
                look == Icons.LOOK_CARBON -> WidgetPalette(Carbon.PLATE, Carbon.INK, Carbon.ACCENT)
                look == Icons.LOOK_CLOUD_CLAY -> WidgetPalette(Neumorph.CLAY_PLATE, Neumorph.CLAY_INK, Neumorph.CLAY_ACCENT, Neumorph.CLAY_RIM)
                look == Icons.LOOK_OBSIDIAN_TACTILE -> WidgetPalette(Neumorph.OBSIDIAN_PLATE, Neumorph.OBSIDIAN_INK, Neumorph.OBSIDIAN_ACCENT, Neumorph.OBSIDIAN_RIM)
                look == Icons.LOOK_PIXEL_MATCH -> com.oneuiclone.home.icons.PixelMatch.tones(context, prefs.themeColor, night)
                    .let { WidgetPalette(it.plate, it.ink, it.ink) }
                look == Icons.LOOK_QUIET -> prefs.quietStyle.let { WidgetPalette(it.plate, it.color, it.color, it.rim) }
                look == Icons.LOOK_CLEAR_COLOUR -> accented(config.plateAlpha * (1 + Icons.CLEAR_VEIL_FOOT) / 2, white, 0x29ffffff)
                look == Icons.LOOK_MINIMAL_COLOUR -> WidgetPalette(0x20191a26, white, accent, bare = true)
                look == Icons.LOOK_QUIET_CURRENT -> WidgetPalette(0x29241c40, 0xffe3dfff.toInt(), 0xff9574ef.toInt(), bare = true)
                look == Icons.LOOK_DOT -> card(.91f, charcoal)
                look == Icons.LOOK_PRISM -> card(.76f, accent)
                look == Icons.LOOK_STENCIL -> card(.84f, 0xffc5c5d1.toInt())
                look == Icons.LOOK_SATIN -> card(.96f, white).copy(rim = if (prefs.iconShine) 0x29ffffff else 0)
                look == Icons.LOOK_DOODLE -> card(.91f, 0xffa55030.toInt())
                look == Icons.LOOK_SPRINKLES -> card(.78f, 0xffdf76a3.toInt())
                look == Icons.LOOK_COMIC -> card(.88f, 0xffffcf2e.toInt(), 0xffffdf59.toInt())
                look == Icons.LOOK_GROOVY -> card(.85f, 0xffe36a35.toInt(), if (night) 0xffffe5bd.toInt() else 0xff502c20.toInt())
                look == Icons.LOOK_IOS -> card(if (night) .72f else .56f, accent).copy(rim = 0x42ffffff)
                look == Icons.LOOK_PUFFY -> WidgetPalette(Puffy.FOLDER_TINT, white, 0xff9d95ff.toInt(), 0x22ffffff)
                look == Icons.LOOK_FLUID -> WidgetPalette(0xaff9f6ff.toInt(), 0xff302b50.toInt(), 0xff8883ef.toInt())
                else -> null
            }
        }
    }
}
