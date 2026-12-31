package com.oneuiclone.home.widgets

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Per-widget and per-folder background style (long-press › Style), as One UI's widget settings: Original, or Blur
 * with a transparency, where the background fades by that much over blurred wallpaper. A folder's style covers its
 * closed icon and its pop-up card.
 */
object WidgetStyles {
    private const val PREFS = "widget_styles"
    /** Where the slider starts when Blur is picked for something that was Original. */
    const val DEFAULT_TRANSPARENCY = 50
    /** Stored for an explicit Original; no value at all means the default applies. */
    private const val ORIGINAL = -2

    /** Widgets start as Blur at this transparency (and [THEME_ICONS]), except [LIGHT_BY_DEFAULT] ones (Original, light). */
    const val WIDGET_DEFAULT_TRANSPARENCY = 100
    /** Folders start as Blur at this transparency. */
    const val FOLDER_DEFAULT_TRANSPARENCY = 70

    /** 0..100 when the widget is set to Blur, null for Original. */
    fun transparency(context: Context, appWidgetId: Int, providerPackage: String?): Int? =
        read(context, key(appWidgetId), if (providerPackage in LIGHT_BY_DEFAULT) null else WIDGET_DEFAULT_TRANSPARENCY)

    fun set(context: Context, appWidgetId: Int, transparency: Int?) = write(context, key(appWidgetId), transparency)

    private fun read(context: Context, key: String, default: Int?): Int? = when (val v = prefs(context).getInt(key, -1)) {
        -1 -> default
        ORIGINAL -> null
        else -> v
    }

    private fun write(context: Context, key: String, transparency: Int?) {
        prefs(context).edit().putInt(key, transparency?.coerceIn(0, 100) ?: ORIGINAL).apply()
    }

    /** Forgets everything stored for a removed widget. */
    fun clear(context: Context, appWidgetId: Int) {
        prefs(context).edit().remove(key(appWidgetId)).remove(themeKey(appWidgetId)).remove(alignKey(appWidgetId)).apply()
    }

    /** Same as [transparency], for the folder with model id [folderId]. */
    fun folderTransparency(context: Context, folderId: Long): Int? = read(context, folderKey(context, folderId), FOLDER_DEFAULT_TRANSPARENCY)

    fun setFolder(context: Context, folderId: Long, transparency: Int?) = write(context, folderKey(context, folderId), transparency)

    const val THEME_ICONS = 3
    const val THEME_AUTO = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    // Home draws its own widgets directly, so Android cannot select day/night resources for them.
    // A null override preserves the Space's complete icon treatment, including custom Split artwork.
    private val light = WidgetPalette(0xe6faf9ff.toInt(), 0xff25252d.toInt(), 0xff25252d.toInt())
    private val dark = WidgetPalette(0xe622222a.toInt(), 0xfffaf9ff.toInt(), 0xfffaf9ff.toInt())

    fun builtInOverride(theme: Int, systemNight: Boolean): WidgetPalette? = when (theme) {
        THEME_AUTO -> if (systemNight) dark else light
        THEME_LIGHT -> light
        THEME_DARK -> dark
        else -> null
    }

    /** Only Icons uses the adjustable background and the Space's colours. */
    fun fixedTransparency(theme: Int): Int? = if (theme == THEME_ICONS) null else 100

    data class Blur(val transparency: Int, val palette: WidgetPalette?)

    /** Original stays unstyled. Keep the saved slider value for switching back to Icons. */
    fun blur(theme: Int, saved: Int?, icons: WidgetPalette?): Blur? {
        if (saved == null) return null
        val fixed = fixedTransparency(theme)
        return if (fixed != null) Blur(fixed, null) else Blur(saved, icons)
    }

    /** The same layers as a hosted widget, composited into the built-in tile's background only.
     * At full transparency just the Space tint remains on the glass. The foreground never fades. */
    data class BuiltIn(val colors: WidgetPalette, val glass: Boolean, val iconTransparency: Int?)

    fun builtIn(theme: Int, saved: Int?, icons: WidgetPalette?, systemNight: Boolean): BuiltIn {
        val original = builtInOverride(theme, systemNight) ?: dark
        val blur = blur(theme, saved, icons) ?: return BuiltIn(original, false, null)
        val tint = blur.palette
        val base = if (tint?.mode == THEME_LIGHT) light else original
        val opacity = (100 - blur.transparency) * 255 / 100
        val plate = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(base.plate, opacity),
            tint?.plate ?: Color.TRANSPARENT)
        val colors = (tint ?: base).copy(plate = plate, bare = tint?.bare == true && opacity == 0)
        return BuiltIn(colors, true, blur.transparency.takeIf { theme == THEME_ICONS })
    }

    /** Widgets shown Original and in their light version unless set otherwise (the user asked for Keep's to stay light). */
    private val LIGHT_BY_DEFAULT = setOf("com.google.android.keep")

    /** Which version of the widget to show: [THEME_AUTO] follows the system light/dark mode. Follow the Space’s icons by default. */
    fun theme(context: Context, appWidgetId: Int, providerPackage: String?): Int =
        prefs(context).getInt(themeKey(appWidgetId), -1).takeIf { it >= 0 }
            ?: if (providerPackage in LIGHT_BY_DEFAULT) THEME_LIGHT else THEME_ICONS

    fun setTheme(context: Context, appWidgetId: Int, theme: Int) {
        prefs(context).edit().putInt(themeKey(appWidgetId), theme).apply()
    }

    /**
     * Whether the widget sits on the icons' centre line (long-press › Align with icons) instead of centred in its
     * rows (the default): with Home labels on, the icons sit above their cells' centres by [IconView.labelLift].
     */
    fun iconAligned(context: Context, appWidgetId: Int): Boolean = prefs(context).getBoolean(alignKey(appWidgetId), false)

    fun setIconAligned(context: Context, appWidgetId: Int, aligned: Boolean) {
        prefs(context).edit().putBoolean(alignKey(appWidgetId), aligned).apply()
    }

    private fun key(appWidgetId: Int) = "t_$appWidgetId"
    private fun alignKey(appWidgetId: Int) = "a_$appWidgetId"
    private fun themeKey(appWidgetId: Int) = "m_$appWidgetId"
    /** Folder ids count within each layout's own file, so layouts past the first keep their folders' styles apart. */
    private fun folderKey(context: Context, folderId: Long) = com.oneuiclone.home.model.Layouts.activeId(context).let { l -> if (l == 0) "f_$folderId" else "f${l}_$folderId" }
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
