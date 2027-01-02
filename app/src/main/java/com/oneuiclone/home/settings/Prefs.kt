package com.oneuiclone.home.settings

import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.icons.IconShape
import com.oneuiclone.home.icons.QuietStyle
import android.content.Context
import android.content.SharedPreferences

/** Launcher settings (One UI "Home screen settings"). */
class Prefs private constructor(val sp: SharedPreferences, applyStatics: Boolean) {
    constructor(context: Context) : this(context.getSharedPreferences("home_settings", Context.MODE_PRIVATE), true)

    // whatever reads the settings first (Home, a widget, a settings page) sets the icon shape for this process
    init { if (applyStatics) applyStatics() }

    private fun applyStatics() {
        migrate(sp)
        com.oneuiclone.home.icons.IconShape.current = iconShape; com.oneuiclone.home.icons.IconFactory.comicBorder = comicBorder
        com.oneuiclone.home.icons.IconFactory.iconShine = iconShine
        com.oneuiclone.home.icons.IconFactory.themeColor = themeColor
        com.oneuiclone.home.icons.IconFactory.themeGlyphDark = themeGlyphDark
        com.oneuiclone.home.icons.IconFactory.clearInstagramWhite = clearInstagramWhite
        com.oneuiclone.home.ui.FolderIconView.style = folderIcons
        com.oneuiclone.home.ui.FolderIconView.popupFolders = popupFolders
        com.oneuiclone.home.icons.IconShape.keepSquircle = keepSquircle
        com.oneuiclone.home.ui.FolderIconView.bare = bareIcons
        com.oneuiclone.home.ui.IconView.defaultNeumorph = neumorphStyle
    }

    /** Active Neumorphism look (Cloud Clay or Obsidian Tactile), or null for all other themes. */
    val neumorphStyle: com.oneuiclone.home.icons.Neumorph.Style?
        get() = if (themedIcons && !darkIcons && iconPack.isEmpty()) com.oneuiclone.home.icons.Neumorph.styleForLook(iconLook) else null

    private fun syncNeumorph() {
        com.oneuiclone.home.ui.IconView.defaultNeumorph = neumorphStyle
    }

    /** The icon theme draws the symbol alone, with no plate (Minimal, Minimal Colour, Quiet Current): folders go plate-less too. */
    val bareIcons: Boolean get() = themedIcons && !darkIcons && iconPack.isEmpty() && iconLook.let {
        it == com.oneuiclone.home.icons.IconFactory.LOOK_MINIMAL_COLOUR || it == com.oneuiclone.home.icons.IconFactory.LOOK_QUIET_CURRENT ||
            (it.isEmpty() && minimalIcons)
    }

    var homeCols: Int get() = sp.getInt("home_cols", 4); set(v) = sp.edit().putInt("home_cols", v).apply()
    var homeRows: Int get() = sp.getInt("home_rows", 6); set(v) = sp.edit().putInt("home_rows", v).apply()
    var appsCols: Int get() = sp.getInt("apps_cols", 4); set(v) = sp.edit().putInt("apps_cols", v).apply()
    var appsRows: Int get() = sp.getInt("apps_rows", 6); set(v) = sp.edit().putInt("apps_rows", v).apply()
    /** 85..140 % (Home Up range was 85..115; 140 lets 5–6 column grids have big icons); stock small/medium/large = 90/100/110. */
    var iconScale: Int get() = sp.getInt("icon_scale", 100); set(v) = sp.edit().putInt("icon_scale", v).apply()
    /** With Home labels off, names fade in while a finger is on the Home screen (0.263, design opinion 3: "While touching"). */
    var homeLabelsPeek: Boolean get() = sp.getBoolean("home_labels_peek", false); set(v) = sp.edit().putBoolean("home_labels_peek", v).apply()
    var homeLabels: Boolean get() = sp.getBoolean("home_labels", true); set(v) = sp.edit().putBoolean("home_labels", v).apply()
    /** The Apps screen's A–Z letter rail (0.262). */
    var appsLetterRail: Boolean get() = sp.getBoolean("apps_letter_rail", true); set(v) = sp.edit().putBoolean("apps_letter_rail", v).apply()
    /** Horizontal paged Apps screen scrolling (GitHub issue #1); off keeps the vertical list. */
    var appsHorizontal: Boolean get() = sp.getBoolean("apps_horizontal", false); set(v) = sp.edit().putBoolean("apps_horizontal", v).apply()
    /** Home settles in when you unlock to it: [SETTLE_OFF], [SETTLE_RIPPLE] (0.262), or [SETTLE_BLOOM_RISE] (0.335). */
    var unlockSettleStyle: String
        get() = sp.getString("unlock_settle_style", null)?.takeIf { it in UNLOCK_SETTLE_STYLES }
            ?: if (sp.getBoolean("unlock_settle", true)) SETTLE_RIPPLE else SETTLE_OFF
        set(v) {
            val style = if (v in UNLOCK_SETTLE_STYLES) v else SETTLE_RIPPLE
            sp.edit().putString("unlock_settle_style", style).putBoolean("unlock_settle", style != SETTLE_OFF).apply()
        }
    var appsLabels: Boolean get() = sp.getBoolean("apps_labels", true); set(v) = sp.edit().putBoolean("apps_labels", v).apply()
    var swipeDownNotifications: Boolean get() = sp.getBoolean("swipe_down_notif", true); set(v) = sp.edit().putBoolean("swipe_down_notif", v).apply()
    /** Search sends what you type to Google for suggestions; off keeps search entirely on the device. */
    var webSuggestions: Boolean get() = sp.getBoolean("web_suggestions", true); set(v) = sp.edit().putBoolean("web_suggestions", v).apply()
    /** Fresh installs enable search. A missing key on older installs still means the Apps screen. */
    var swipeUpSearch: Boolean get() = sp.getBoolean("swipe_up_search", false); set(v) = sp.edit().putBoolean("swipe_up_search", v).apply()
    /**
     * Swiping down on Home opens search instead of the notification panel, and swiping up always opens the Apps
     * screen (overrides [swipeDownNotifications] and [swipeUpSearch]); off by default.
     */
    var swipeDownSearch: Boolean get() = sp.getBoolean("swipe_down_search", false); set(v) = sp.edit().putBoolean("swipe_down_search", v).apply()
    /** Home shows no Search button and no page dots (their row stays empty); search then fades in rather than grow out of the button. */
    var compactSearch: Boolean get() = sp.getBoolean("compact_search", false); set(v) = sp.edit().putBoolean("compact_search", v).apply()
    var hideSearchRow: Boolean get() = sp.getBoolean("hide_search_row", false); set(v) = sp.edit().putBoolean("hide_search_row", v).apply()
    /** Layout options (0.352, the layout in use; see model.Layouts): the dock's row holds apps instead. */
    var hideDock: Boolean get() = sp.getBoolean("hide_dock", false); set(v) = sp.edit().putBoolean("hide_dock", v).apply()
    /** Allow subdivisions: apps and widgets can sit half a space over (same size; the grid is twice as fine). */
    var gridHalves: Boolean get() = sp.getBoolean("grid_halves", false); set(v) = sp.edit().putBoolean("grid_halves", v).apply()
    var lockLayout: Boolean get() = sp.getBoolean("lock_layout", false); set(v) = sp.edit().putBoolean("lock_layout", v).apply()
    var addNewApps: Boolean get() = sp.getBoolean("add_new_apps", false); set(v) = sp.edit().putBoolean("add_new_apps", v).apply()
    /** Icons › Icon colour: Themed and Frosted icons' colour (opaque ARGB), or 0 for the colour palette's. Moves IconFactory.themeColor along with it. */
    var themeColor: Int get() = sp.getInt("theme_color", 0)
        set(v) { sp.edit().putInt("theme_color", v).apply(); com.oneuiclone.home.icons.IconFactory.themeColor = v }
    /** Icons › Symbol colour: Themed and Frosted centre glyph in dark charcoal instead of white. Moves IconFactory.themeGlyphDark along with it. */
    var themeGlyphDark: Boolean get() = sp.getBoolean("theme_glyph_dark", false)
        set(v) { sp.edit().putBoolean("theme_glyph_dark", v).apply(); com.oneuiclone.home.icons.IconFactory.themeGlyphDark = v }
    /** Clear Colour: draw Instagram in classic frosted white instead of Sleek Fine-Line Orchid. Moves IconFactory.clearInstagramWhite along with it. */
    var clearInstagramWhite: Boolean get() = sp.getBoolean("clear_instagram_white", false)
        set(v) { sp.edit().putBoolean("clear_instagram_white", v).apply(); com.oneuiclone.home.icons.IconFactory.clearInstagramWhite = v }
    var themedIcons: Boolean get() = sp.getBoolean("themed_icons", false); set(v) { sp.edit().putBoolean("themed_icons", v).apply(); syncNeumorph() }
    /** Force a tonal theme icon on apps that don't ship a monochrome layer. */
    /** Theme all apps: always on since 0.219 (its toggle is gone). Apps without a monochrome layer get a recoloured icon too. */
    val themeAllApps: Boolean get() = true
    /** Dark icons (Icon theme › Dark): every app's icon on a dark plate (IconFactory.createDark); excludes [themedIcons]. */
    var darkIcons: Boolean get() = sp.getBoolean("dark_icons", false); set(v) { sp.edit().putBoolean("dark_icons", v).apply(); syncNeumorph() }
    /** Minimal icons (Icon theme › Minimal): themed icons' white glyph alone, no plate (needs [themedIcons]). */
    var minimalIcons: Boolean get() = sp.getBoolean("minimal_icons", false); set(v) = sp.edit().putBoolean("minimal_icons", v).apply()
    /**
     * Dot, Prism, Stencil, Satin, Doodle, Sprinkles, Comic, Groovy or Glass icons (Icon theme, IconFactory.LOOK_*): the themed glyph drawn in that
     * style on a plate of its own; empty for the other styles (needs [themedIcons]).
     */
    var iconLook: String
        // Resolve retired looks here so restored spaces use the same icons as the active space.
        get() = when (val look = sp.getString("icon_look", "").orEmpty()) {
            "clear" -> IconFactory.LOOK_IOS
            "golden_butter" -> "" // Themed
            else -> look
        }
        set(v) {
            sp.edit().putString("icon_look", v).apply()
            IconShape.current = iconShape
            syncNeumorph()
        }

    val isPixelMatch get() = themedIcons && !darkIcons && iconLook == IconFactory.LOOK_PIXEL_MATCH
    val isQuiet get() = themedIcons && iconLook == IconFactory.LOOK_QUIET
    var quietColor: Int
        get() = sp.getInt("quiet_color", QuietStyle.HONEY) or 0xff000000.toInt()
        set(v) = sp.edit().putInt("quiet_color", v).apply()
    var quietTransparency: Int
        get() = sp.getInt("quiet_transparency", 62).coerceIn(0, 100)
        set(v) = sp.edit().putInt("quiet_transparency", v).apply()
    var quietOutline: Int
        get() = sp.getInt("quiet_outline", 25).coerceIn(0, 100)
        set(v) = sp.edit().putInt("quiet_outline", v).apply()
    val quietStyle get() = QuietStyle(quietColor, quietTransparency, quietOutline,
        sp.getString("quiet_shape", IconShape.CIRCLE) ?: IconShape.CIRCLE)

    /** Selected third-party icon pack package name (Icons › Icon theme), or empty when using a built-in theme. */
    var iconPack: String
        get() = sp.getString("icon_pack", "") ?: ""
        set(v) { sp.edit().putString("icon_pack", v).apply(); syncNeumorph() }
    /** Apply a third-party icon pack's fallback mask (iconback/iconmask/iconupon/scale) to unthemed icons. */
    var iconPackMaskUnthemed: Boolean
        get() = sp.getBoolean("icon_pack_mask_unthemed", false)
        set(v) = sp.edit().putBoolean("icon_pack_mask_unthemed", v).apply()
    /** When a third-party icon pack is active, complete unthemed apps with a Launchii first-party theme. */
    var iconPackFallbackEnabled: Boolean
        get() = sp.getBoolean("icon_pack_fallback_enabled", false)
        set(v) = sp.edit().putBoolean("icon_pack_fallback_enabled", v).apply()
    /** Built-in style index (IconThemeActivity.STYLES, 1..lastIndex) used for unthemed icons when [iconPackFallbackEnabled] is on. */
    var iconPackFallbackStyle: Int
        get() = sp.getInt("icon_pack_fallback_style", 1).takeIf { it in IconThemeActivity.STYLES.indices } ?: 1
        set(v) = sp.edit().putInt("icon_pack_fallback_style", v).apply()
    /** Active fallback style index (1..lastIndex), or 0 when disabled or no third-party icon pack is selected. */
    val activePackFallbackStyle: Int
        get() = if (iconPack.isNotEmpty() && iconPackFallbackEnabled && iconPackFallbackStyle > 0) iconPackFallbackStyle else 0
    /** Icons › Light or dark for the looks with both (Dot, Prism, the playful ones, Glass) and third-party icon packs: IconFactory.MODE_AUTO (follow dark mode), MODE_LIGHT or MODE_DARK. */
    var iconMode: String get() = sp.getString("icon_mode", com.oneuiclone.home.icons.IconFactory.MODE_AUTO) ?: com.oneuiclone.home.icons.IconFactory.MODE_AUTO
        set(v) = sp.edit().putString("icon_mode", v).apply()
    /** Icons › Icon shape (IconShape.SQUIRCLE, CIRCLE, …). Setting it moves IconShape.current along with it. */
    var iconShape: String
        get() = if (isQuiet) quietStyle.shape else sp.getString("icon_shape", IconShape.SQUIRCLE) ?: IconShape.SQUIRCLE
        set(v) {
            sp.edit().putString(if (isQuiet) "quiet_shape" else "icon_shape", v).apply()
            IconShape.current = v
        }
    /** Icons › Comic border: Comic icons' black ink border. Setting it moves IconFactory.comicBorder along with it. */
    var comicBorder: Boolean get() = sp.getBoolean("comic_border", true)
        set(v) { sp.edit().putBoolean("comic_border", v).apply(); com.oneuiclone.home.icons.IconFactory.comicBorder = v }
    /** Icons › Icon contour: the icons' light rim and edge shading. Setting it moves IconFactory.iconShine along with it. */
    var iconShine: Boolean get() = sp.getBoolean("icon_shine", true)
        set(v) { sp.edit().putBoolean("icon_shine", v).apply(); com.oneuiclone.home.icons.IconFactory.iconShine = v }
    /**
     * Icons › Folder icons (round folders only): FolderIconView.INSIDE, OUTSIDE (the apps poke out past the edge) or
     * PIXEL (four apps, as Pixel Launcher). 0.199 saved Outside as folder_pop_out. Setting it moves FolderIconView.style
     * along with it.
     */
    var folderIcons: String
        get() = sp.getString("folder_icons", null)
            ?: if (sp.getBoolean("folder_pop_out", false)) com.oneuiclone.home.ui.FolderIconView.OUTSIDE else com.oneuiclone.home.ui.FolderIconView.INSIDE
        set(v) { sp.edit().putString("folder_icons", v).remove("folder_pop_out").apply(); com.oneuiclone.home.ui.FolderIconView.style = v }
    /** Icons › Keep folders and widgets squircle: they stay One UI's squircle whatever the icon shape. Setting it moves IconShape.keepSquircle along with it. */
    var keepSquircle: Boolean get() = sp.getBoolean("keep_squircle", false)
        set(v) { sp.edit().putBoolean("keep_squircle", v).apply(); com.oneuiclone.home.icons.IconShape.keepSquircle = v }
    /** Theme icons on the Apps screen and in search too, not just Home (needs [themedIcons]). */
    var themeAppsScreen: Boolean
        get() = if (isQuiet) sp.getBoolean("quiet_apps", true) else sp.getBoolean("theme_apps_screen", false)
        set(v) = sp.edit().putBoolean(if (isQuiet) "quiet_apps" else "theme_apps_screen", v).apply()
    /**
     * Glass icons: themed icons whose solid plate is see-through by [glassIconTransparency] (0..100 %) over the
     * blurred wallpaper, like widgets and folders set to Style › Blur.
     */
    var glassIcons: Boolean get() = sp.getBoolean("glass_icons", false); set(v) = sp.edit().putBoolean("glass_icons", v).apply()
    var glassIconTransparency: Int get() = sp.getInt("glass_icon_transparency", 50); set(v) = sp.edit().putInt("glass_icon_transparency", v).apply()
    /** Opacity of a themed icon's plate: below 1 only with glass icons on (and theme icons, which they build on). */
    val iconPlateAlpha: Float get() = if (seeThroughPlates) 1f - glassIconTransparency / 100f else 1f
    /**
     * How opaque the see-through themes' plates look on the whole: Frosted's plate, or Clear Colour's veil on average
     * (it lightens toward the foot). Folders and Launchii's Bubble and Split widgets take the Icon colour at this, to
     * match the icons (0.246, 0.248).
     */
    val iconTintAlpha: Float get() = iconPlateAlpha *
        (if (iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR) (1f + com.oneuiclone.home.icons.IconFactory.CLEAR_VEIL_FOOT) / 2f else 1f)
    /** Icon transparency applies: Frosted's plate, or Clear Colour's veil. */
    val seeThroughPlates: Boolean get() = themedIcons && (glassIcons || iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR)
    /** Icons show the blurred wallpaper under them: glass icons' see-through plate, Stencil's cut-out symbol, or Clear Colour's glass. */
    val iconGlass: Boolean get() = iconPlateAlpha < 1f || (themedIcons && iconLook in com.oneuiclone.home.icons.IconFactory.GLASS_LOOKS)
    /** Good Lock Home Up "pop-up folder" style. */
    var popupFolders: Boolean get() = sp.getBoolean("popup_folders", false)
        set(v) { sp.edit().putBoolean("popup_folders", v).apply(); com.oneuiclone.home.ui.FolderIconView.popupFolders = v }
    /** "Bubble" in an app's quick options (see AppBubbles); off until the user turns it on. */
    var appBubbles: Boolean get() = sp.getBoolean(APP_BUBBLES, false); set(v) = sp.edit().putBoolean(APP_BUBBLES, v).apply()
    /** First-run setup (SetupActivity) has been shown; it opens by itself only once. */
    var setupShown: Boolean get() = sp.getBoolean("setup_shown", false); set(v) = sp.edit().putBoolean("setup_shown", v).apply()
    /** Badge look (0.263, design opinion 5): [BADGE_ORANGE] (One UI), [BADGE_MATCHED] (cream pill, number in a deep shade of the Icon colour) or [BADGE_QUIET] (a cream dot). */
    var badgeStyle: String get() = sp.getString("badge_style", BADGE_MATCHED) ?: BADGE_MATCHED; set(v) = sp.edit().putString("badge_style", v).apply()
    var badges: Boolean get() = sp.getBoolean("badges", true); set(v) = sp.edit().putBoolean("badges", v).apply()
    var badgeNumbers: Boolean get() = sp.getBoolean("badge_numbers", true); set(v) = sp.edit().putBoolean("badge_numbers", v).apply()
    /** Blur the wallpaper behind the Home screen; [homeBlurAmount] is % of the Apps screen blur. */
    var homeBlur: Boolean get() = sp.getBoolean("home_blur", false); set(v) = sp.edit().putBoolean("home_blur", v).apply()
    var homeBlurAmount: Int get() = sp.getInt("home_blur_amount", 40); set(v) = sp.edit().putInt("home_blur_amount", v).apply()
    /** 0..1 of the full blur, 0 when off. */
    val homeBlurLevel: Float get() = if (homeBlur) homeBlurAmount / 100f else 0f

    /**
     * App opening animation: [OPEN_GLASS_UNFOLD] (tactile 3D tilting glass card with specular sheen),
     * [OPEN_ZOOM_IN] (the icon grows into a card, iOS-style), [OPEN_MAGNETIC_SHELF] (bottom-up sheet + icon whip arc),
     * [OPEN_POLAROID_FRAME] (two-stage editorial gallery card with corner ticks), [OPEN_MERCURY_TETHER] (surface-tension
     * metaball tether & snap-off), [OPEN_FLOATING_SHEET] (the default on fresh installs, levitation over optical bokeh),
     * [OPEN_FLOATING_SHEET_MET] (a sheet that waits for the app and grows with Android's window), [OPEN_ANDROID_ALONE]
     * (nothing in front; Home moves with Android's window),
     * [OPEN_SNOWGLOBE_BLOOM] (3D mahogany-and-brass snowglobe shake + crystal glass melt), [OPEN_BAUBLE_BLOOM]
     * (hanging Venetian ruby glass bauble + shatter burst), [OPEN_SMOOTH] (Home shrinks), or one drawn by Launchii's live wallpaper ([openEffect]:
     * Silk Bloom, Aura, Shutter, Orbit, Anticipate, Scan, Mist; Zoom In without it).
     */
    var openAnimation: String get() = sp.getString("open_animation", OPEN_GLASS_UNFOLD) ?: OPEN_GLASS_UNFOLD; set(v) = sp.edit().putString("open_animation", v).apply()
    val zoomInOpen: Boolean get() = openAnimation == OPEN_ZOOM_IN
    val glassUnfoldOpen: Boolean get() = openAnimation == OPEN_GLASS_UNFOLD
    val magneticShelfOpen: Boolean get() = openAnimation == OPEN_MAGNETIC_SHELF
    val polaroidFrameOpen: Boolean get() = openAnimation == OPEN_POLAROID_FRAME
    val mercuryTetherOpen: Boolean get() = openAnimation == OPEN_MERCURY_TETHER
    val floatingSheetOpen: Boolean get() = openAnimation == OPEN_FLOATING_SHEET
    val floatingSheetMetOpen: Boolean get() = openAnimation == OPEN_FLOATING_SHEET_MET
    /** Nothing drawn in front: the app starts at the tap and Home moves with Android's own opening. */
    val androidAloneOpen: Boolean get() = openAnimation == OPEN_ANDROID_ALONE
    val snowglobeBloomOpen: Boolean get() = openAnimation == OPEN_SNOWGLOBE_BLOOM
    val baubleBloomOpen: Boolean get() = openAnimation == OPEN_BAUBLE_BLOOM
    val cardOpen: Boolean get() = zoomInOpen || glassUnfoldOpen || magneticShelfOpen || polaroidFrameOpen ||
        mercuryTetherOpen || floatingSheetOpen || floatingSheetMetOpen || snowglobeBloomOpen || baubleBloomOpen
    val launchCardStyle: com.oneuiclone.home.ui.LaunchCard.Style get() = when (openAnimation) {
        OPEN_GLASS_UNFOLD -> com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD
        OPEN_MAGNETIC_SHELF -> com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF
        OPEN_POLAROID_FRAME -> com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME
        OPEN_MERCURY_TETHER -> com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER
        OPEN_FLOATING_SHEET -> com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET
        OPEN_FLOATING_SHEET_MET -> com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET
        OPEN_SNOWGLOBE_BLOOM -> com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM
        OPEN_BAUBLE_BLOOM -> com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM
        else -> com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN
    }
    val openEffect: com.oneuiclone.home.ui.LiveWallpaper.Kind? get() = when (openAnimation) {
        OPEN_SILK_BLOOM -> com.oneuiclone.home.ui.LiveWallpaper.Kind.SILK_BLOOM
        OPEN_AURA -> com.oneuiclone.home.ui.LiveWallpaper.Kind.AURA
        OPEN_SHUTTER -> com.oneuiclone.home.ui.LiveWallpaper.Kind.SHUTTER
        OPEN_ORBIT -> com.oneuiclone.home.ui.LiveWallpaper.Kind.ORBIT
        OPEN_ANTICIPATE -> com.oneuiclone.home.ui.LiveWallpaper.Kind.ANTICIPATE
        OPEN_SCAN -> com.oneuiclone.home.ui.LiveWallpaper.Kind.SCAN
        OPEN_MIST -> com.oneuiclone.home.ui.LiveWallpaper.Kind.MIST
        else -> null
    }
    val wallpaperOpen: Boolean get() = openEffect != null
    /** Vibrate with long-press intensity when tapping an app icon or widget (on by default). */
    var openAppHaptics: Boolean get() = sp.getBoolean("open_app_haptics", true); set(v) = sp.edit().putBoolean("open_app_haptics", v).apply()
    /** Keep the app's logo centered on the opening splash card; off fades the logo out before the card reaches full screen. */
    var splashLogo: Boolean get() = sp.getBoolean("splash_logo", false); set(v) = sp.edit().putBoolean("splash_logo", v).apply()

    companion object {
        private const val APP_BUBBLES = "app_bubbles"
        internal fun bubblesEnabled(context: Context) =
            context.getSharedPreferences("home_settings", Context.MODE_PRIVATE).getBoolean(APP_BUBBLES, false)

        /**
         * Another space's settings, read-only (0.362): [overrides] (its icon keys, Layouts.ICON_KEYS; a key in [ownKeys]
         * it doesn't have reads as its default), everything else as saved. Sets no statics. For rendering a space's
         * icons before Home switches to it.
         */
        fun readOnly(base: SharedPreferences, overrides: Map<String, Any?>, ownKeys: Collection<String>): Prefs =
            Prefs(OverlayPrefs(base, overrides, ownKeys.toSet()), false)
        const val BADGE_ORANGE = "orange"
        const val BADGE_MATCHED = "matched"
        const val BADGE_QUIET = "quiet"
        const val SETTLE_OFF = "off"
        const val SETTLE_RIPPLE = "ripple"
        const val SETTLE_BLOOM_RISE = "bloom_rise"
        val UNLOCK_SETTLE_STYLES = setOf(SETTLE_OFF, SETTLE_RIPPLE, SETTLE_BLOOM_RISE)
        const val OPEN_SMOOTH = "smooth"
        const val OPEN_ZOOM_IN = "zoom_in"
        const val OPEN_GLASS_UNFOLD = "glass_unfold"
        const val OPEN_MAGNETIC_SHELF = "magnetic_shelf"
        const val OPEN_POLAROID_FRAME = "polaroid_frame"
        const val OPEN_MERCURY_TETHER = "mercury_tether"
        const val OPEN_FLOATING_SHEET = "floating_sheet"
        const val OPEN_FLOATING_SHEET_MET = "floating_sheet_met"
        const val OPEN_ANDROID_ALONE = "android_alone"
        const val OPEN_SNOWGLOBE_BLOOM = "snowglobe_bloom"
        const val OPEN_BAUBLE_BLOOM = "bauble_bloom"
        const val OPEN_SILK_BLOOM = "silk_bloom"
        const val OPEN_AURA = "aura"
        const val OPEN_SHUTTER = "shutter"
        const val OPEN_ORBIT = "orbit"
        const val OPEN_ANTICIPATE = "anticipate"
        const val OPEN_SCAN = "scan"
        const val OPEN_MIST = "mist"

        /** Highest migration versionCode already applied to this SharedPreferences file. */
        internal const val KEY_PREFS_VERSION = "prefs_version"
        /** Version that introduced the new Motion defaults (Glass Unfold, no splash logo, tap haptics on, unlock settle on). */
        internal const val MOTION_DEFAULTS_VERSION = 319

        /**
         * One-time upgrade migration: anyone coming from a version older than [MOTION_DEFAULTS_VERSION] is moved to the
         * new Motion defaults once; after [KEY_PREFS_VERSION] is recorded, future changes by the user are left alone.
         */
        internal fun migrate(sp: SharedPreferences) {
            if (sp.getInt(KEY_PREFS_VERSION, 0) >= MOTION_DEFAULTS_VERSION) return
            synchronized(this) {
                if (sp.getInt(KEY_PREFS_VERSION, 0) >= MOTION_DEFAULTS_VERSION) return
                val editor = sp.edit()
                if (sp.all.isEmpty()) {
                    editor.putBoolean("swipe_up_search", true)
                        .putString("open_animation", OPEN_FLOATING_SHEET)
                } else {
                    // Keep the original 0.319 migration for upgrades from older releases.
                    editor.putString("open_animation", OPEN_GLASS_UNFOLD)
                }
                editor.putBoolean("splash_logo", false)
                    .putBoolean("open_app_haptics", true)
                    .putBoolean("unlock_settle", true)
                    .putInt(KEY_PREFS_VERSION, MOTION_DEFAULTS_VERSION)
                    .apply()
            }
        }

        /** Keys applied live by the launcher (no view rebuild when only these change). */
        fun isLive(key: String) = key.startsWith("home_blur") || key == "open_animation" || key == "open_app_haptics" ||
            key == "splash_logo" || key == "unlock_settle" || key == "unlock_settle_style" || key == "left_page" ||
            key == KEY_PREFS_VERSION
    }
}

/** A read-only SharedPreferences: [overrides] for [own] keys (absent = default), [base] for the rest. */
private class OverlayPrefs(private val base: SharedPreferences, private val overrides: Map<String, Any?>, private val own: Set<String>) : SharedPreferences {
    private fun has(k: String?) = k != null && k in own
    override fun getAll(): MutableMap<String, *> = HashMap(base.all).apply { keys.removeAll(own); putAll(overrides) }
    override fun getString(key: String?, defValue: String?): String? = if (has(key)) overrides[key] as? String ?: defValue else base.getString(key, defValue)
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        if (has(key)) overrides[key] as? MutableSet<String> ?: defValues else base.getStringSet(key, defValues)
    override fun getInt(key: String?, defValue: Int): Int = if (has(key)) (overrides[key] as? Int) ?: defValue else base.getInt(key, defValue)
    override fun getLong(key: String?, defValue: Long): Long = if (has(key)) (overrides[key] as? Long) ?: defValue else base.getLong(key, defValue)
    override fun getFloat(key: String?, defValue: Float): Float = if (has(key)) (overrides[key] as? Float) ?: defValue else base.getFloat(key, defValue)
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = if (has(key)) (overrides[key] as? Boolean) ?: defValue else base.getBoolean(key, defValue)
    override fun contains(key: String?): Boolean = if (has(key)) overrides.containsKey(key) else base.contains(key)
    override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException("read-only")
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
}
