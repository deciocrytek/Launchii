package com.oneuiclone.home.settings

import android.os.Bundle
import com.oneuiclone.home.icons.QuietStyle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Icons (Home screen edit mode, Settings): the icon theme with the rows that go with it, the icon shape, then icon size
 * and app labels (0.263: restyled after the Settings hub mockup; folder and widget shapes and Icon check moved to Settings).
 * Rows come and go as the style changes; the dock strip stays fixed at the top and follows every change, the
 * sliders included.
 */
class IconThemeActivity : OneUiPage() {

    companion object {
        /** Material's rounded arrow_forward (24 × 24), on the Icon theme card's round button. */
        private const val ARROW_GLYPH = "M5,13h11.17l-4.88,4.88c-0.39,0.39 -0.39,1.03 0,1.42 0.39,0.39 1.02,0.39 1.41,0l6.59,-6.59c0.39,-0.39 0.39,-1.02 0,-1.41l-6.58,-6.6c-0.39,-0.39 -1.02,-0.39 -1.41,0 -0.39,0.39 -0.39,1.02 0,1.41L16.17,11H5c-0.55,0 -1,0.45 -1,1s0.45,1 1,1z"
        // 0 Default: the apps' own icons. 1 Themed: your colour palette. 2 Frosted: themed, with a see-through
        // plate. 3 Dark: every app on a dark plate, in its own colours. 4 Minimal: themed icons' white glyph alone.
        // 5 Dot: the themed glyph as a dot grid. 6 Prism: the themed glyph in a gradient of the app's colour, on white or graphite.
        // 7 Stencil: the themed glyph cut out of a black plate, the wallpaper showing through frosted.
        // 8 Satin: the themed glyph in white, faintly shaded, on a matte black plate.
        // 9–12 Doodle, Sprinkles, Comic, Groovy: the playful looks (IconFactory.LOOK_*).
        // 13 Glass: each app's own icon with a subtle glass finish, light or dark.
        // 14 Clear Colour: each app's symbol in its own colours on clear frosted glass.
        // 15 Minimal Colour: Clear Colour's symbol alone, no plate.
        // 16 Puffy: glossy stickers on dark frosted glass. 17 Liquid Silk: each app's colour with liquid waves.
        // 18 Quiet Current: plate-less single-hue silhouettes with hue-shifted ramps and third-hue overlap glow.
        val STYLES = listOf("Default", "Themed", "Frosted", "Dark", "Minimal", "Dot", "Prism", "Stencil", "Satin",
            "Doodle", "Sprinkles", "Comic", "Groovy", "Glass", "Clear Colour", "Minimal Colour", "Puffy", "Liquid Silk",
            "Quiet Current", "Quiet", "Carbon", "Cloud Clay", "Obsidian Tactile", "Pixel Match")
        const val CARBON = 20
        const val QUIET = 19
        const val CLOUD_CLAY = 21
        const val OBSIDIAN_TACTILE = 22
        const val PIXEL_MATCH = 23
        val SUMMARIES = listOf(
            "Each app's own icon",
            "Your colour palette, or a colour you pick, on app icons",
            "Theme icons on see-through glass over your wallpaper",
            "Dark backgrounds with each app's colours, for any app",
            "Just the white symbols, with no icon shape behind them",
            "Symbols drawn in dots, black on paper or white on black",
            "Symbols in a gradient of each app's colour, on white or graphite",
            "Symbols cut out of black, showing your wallpaper frosted",
            "White symbols on matte black, every app in black and white",
            "Drawn by hand with a marker and crayon",
            "Pastel frosting with rainbow sprinkles",
            "Pop-art halftone with bold black ink",
            "70s outlines in warm stripes",
            "Each app's own icon with a subtle glass effect. Dark plates in dark mode",
            "Each app's colours on clear frosted glass over your wallpaper",
            "Just the symbols in each app's own colours, with no shape behind them",
            "Glossy puffed-up colour symbols on dark frosted glass with a fine dot mesh",
            "Each app's colour filled with soft liquid waves, with pearl white symbols",
            "Plate-less single-hue silhouettes that bend into a neighbouring colour where shapes overlap",
            "Fine line icons on translucent plates, in Honey, Ice, Iris or your own colour",
            "Warm white linework and vermilion accents on matte charcoal",
            "Soft porcelain pillows with raised colour symbols and dual-light depth",
            "Matte dark hardware keycaps with scooped thumb-dishes and glowing status dots",
            "Symbols tinted from your wallpaper on deep, quiet plates, as on Pixel. Pale plates in light mode",
        )
        /** The Icon theme page's groups, in order, and the styles in each. */
        val GROUPS = listOf(
            "Simple" to listOf(0, 1, PIXEL_MATCH, QUIET, CARBON, 2, 14, 3, 4, 15, 13),
            "Stylish" to listOf(CLOUD_CLAY, OBSIDIAN_TACTILE, 5, 6, 7, 8, 16, 17, 18),
            "Playful" to (9..12).toList(),
        )
        private val THEMED = setOf(PIXEL_MATCH, CLOUD_CLAY, OBSIDIAN_TACTILE, CARBON, QUIET, 1, 2, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18)
        /** The styles with a light and a dark version (Pixel Match, Dot, Prism, the playful ones and Glass), which get Light or dark. */
        private val LIGHT_AND_DARK = setOf(PIXEL_MATCH, 5, 6, 9, 10, 11, 12, 13)
        private const val COMIC = 11
        /** The styles drawn in the theme colour (Themed, Pixel Match, Frosted and Clear Colour's veil), which get Icon colour. */
        private val COLOURED = setOf(1, PIXEL_MATCH, 2, 14, QUIET)
        /** The styles whose centre symbol can be switched between light and dark (Themed and Frosted). */
        private val GLYPH_COLOURED = setOf(1, 2)
        /** The see-through styles (Frosted's plate, Clear Colour's veil), which get Icon transparency. */
        private val SEE_THROUGH = setOf(2, 14)
        /** The styles whose plate has a contour (One UI's emboss, Satin's, Glass's or Clear Colour's rim), which get Icon contour. */
        private val CONTOURED = setOf(0, 1, 2, 3, 5, 6, 7, 8, 10, 12, 13, 14, 15, 16, 17, 18, CLOUD_CLAY, OBSIDIAN_TACTILE)
        /** Each look's style index. */
        private val LOOKS = mapOf(
            5 to com.oneuiclone.home.icons.IconFactory.LOOK_DOT,
            6 to com.oneuiclone.home.icons.IconFactory.LOOK_PRISM,
            7 to com.oneuiclone.home.icons.IconFactory.LOOK_STENCIL,
            8 to com.oneuiclone.home.icons.IconFactory.LOOK_SATIN,
            9 to com.oneuiclone.home.icons.IconFactory.LOOK_DOODLE,
            10 to com.oneuiclone.home.icons.IconFactory.LOOK_SPRINKLES,
            11 to com.oneuiclone.home.icons.IconFactory.LOOK_COMIC,
            12 to com.oneuiclone.home.icons.IconFactory.LOOK_GROOVY,
            13 to com.oneuiclone.home.icons.IconFactory.LOOK_IOS,
            14 to com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR,
            15 to com.oneuiclone.home.icons.IconFactory.LOOK_MINIMAL_COLOUR,
            16 to com.oneuiclone.home.icons.IconFactory.LOOK_PUFFY,
            17 to com.oneuiclone.home.icons.IconFactory.LOOK_FLUID,
            18 to com.oneuiclone.home.icons.IconFactory.LOOK_QUIET_CURRENT,
            CARBON to com.oneuiclone.home.icons.IconFactory.LOOK_CARBON,
            QUIET to com.oneuiclone.home.icons.IconFactory.LOOK_QUIET,
            CLOUD_CLAY to com.oneuiclone.home.icons.IconFactory.LOOK_CLOUD_CLAY,
            OBSIDIAN_TACTILE to com.oneuiclone.home.icons.IconFactory.LOOK_OBSIDIAN_TACTILE,
            PIXEL_MATCH to com.oneuiclone.home.icons.IconFactory.LOOK_PIXEL_MATCH,
        )

        /** Saves style [s] (Default, Themed, …, Glass). The icon shape stays as it is (the user's choice, 0.209). */
        fun apply(s: Int, prefs: Prefs) {
            prefs.iconPack = ""
            prefs.themedIcons = s in THEMED
            prefs.glassIcons = s == 2
            prefs.darkIcons = s == 3
            prefs.minimalIcons = s == 4
            prefs.iconLook = LOOKS[s] ?: ""
        }

        /** Saves third-party icon pack [packageName], clears built-in icon theme flags, and sets third-party defaults. */
        fun applyPack(packageName: String, prefs: Prefs) {
            prefs.iconPack = packageName
            prefs.themedIcons = false
            prefs.glassIcons = false
            prefs.darkIcons = false
            prefs.minimalIcons = false
            prefs.iconLook = ""
            prefs.iconMode = com.oneuiclone.home.icons.IconFactory.MODE_AUTO
            prefs.iconPackMaskUnthemed = false
            prefs.iconPackFallbackEnabled = false
        }

        /** [base] (the saved look) with style [s] in its place, for previews of the styles not chosen. */
        fun look(s: Int, base: StylePreview.Look, prefs: Prefs) = base.copy(
            themed = s in THEMED, dark = s == 3, minimal = s == 4, look = LOOKS[s] ?: "",
            plateAlpha = if (s in SEE_THROUGH) 1f - prefs.glassIconTransparency / 100f else 1f,
            iconPack = "",
        )

        /** [base] with third-party icon pack [packageName] in place of any built-in theme, for previews. */
        fun packLook(
            packageName: String,
            base: StylePreview.Look,
            fallback: com.oneuiclone.home.icons.IconFactory.PackFallback = com.oneuiclone.home.icons.IconFactory.PackFallback(),
        ) = base.copy(
            themed = false, dark = false, minimal = false, look = "", plateAlpha = 1f, iconPack = packageName,
            packFallback = fallback,
        )

        /** Launchii built-in theme settings used to complete icons not covered by an active third-party pack. */
        fun packFallbackForStyle(s: Int, transparency: Int): com.oneuiclone.home.icons.IconFactory.PackFallback {
            if (s <= 0 || s >= STYLES.size) return com.oneuiclone.home.icons.IconFactory.PackFallback()
            return com.oneuiclone.home.icons.IconFactory.PackFallback(
                themed = s in THEMED,
                dark = s == 3,
                minimal = s == 4,
                look = LOOKS[s] ?: "",
                plateAlpha = if (s in SEE_THROUGH) 1f - transparency / 100f else 1f,
            )
        }

        /** Active fallback theme for [prefs], or disabled when no third-party pack or fallback checkmark is active. */
        fun packFallback(prefs: Prefs, transparency: Int = prefs.glassIconTransparency): com.oneuiclone.home.icons.IconFactory.PackFallback =
            packFallbackForStyle(prefs.activePackFallbackStyle, transparency)

        /**
         * Returns the active third-party icon pack if selected and still installed; if it was
         * uninstalled, clears [Prefs.iconPack] so Launchii falls back cleanly to Default.
         */
        fun activePack(context: android.content.Context, prefs: Prefs): com.oneuiclone.home.icons.IconPackInfo? {
            val pkg = prefs.iconPack
            if (pkg.isEmpty()) return null
            val label = com.oneuiclone.home.icons.IconPackManager.labelOf(context, pkg)
            if (label != null) return com.oneuiclone.home.icons.IconPackInfo(pkg, label)
            prefs.iconPack = ""
            return null
        }

        /** Display name of the active built-in theme or third-party icon pack. */
        fun activeName(context: android.content.Context, prefs: Prefs): String =
            activePack(context, prefs)?.label ?: STYLES[style(prefs)]

        /** Summary label for "Your Home" (avoids redundant "Icon Pack icons"). */
        fun activeHomeLabel(context: android.content.Context, prefs: Prefs): String {
            val name = activeName(context, prefs)
            return if (name.contains("icon", ignoreCase = true)) name else "$name icons"
        }
        val MODES = listOf(
            com.oneuiclone.home.icons.IconFactory.MODE_AUTO to "Auto",
            com.oneuiclone.home.icons.IconFactory.MODE_LIGHT to "Light",
            com.oneuiclone.home.icons.IconFactory.MODE_DARK to "Dark",
        )
        val MODE_SUMMARIES = listOf(
            "Light or dark with your phone's dark mode",
            "Light icons, in dark mode too",
            "Dark icons, in light mode too",
        )
        fun modeIndex(mode: String) = MODES.indexOfFirst { it.first == mode }.coerceAtLeast(0)

        /**
         * "Themed · Circle · size 100%" for a space that isn't in use, from the icon settings its record keeps
         * (Layouts.ICON_KEYS); null when it has none yet (it takes the look in use when it's next used).
         */
        fun spaceSummary(context: android.content.Context, icons: org.json.JSONObject?): String? {
            val o = icons ?: return null
            val pack = o.optString("icon_pack", "").takeIf { it.isNotEmpty() }?.let { com.oneuiclone.home.icons.IconPackManager.labelOf(context, it) }
            val look = o.optString("icon_look", "").let { if (it == "clear") com.oneuiclone.home.icons.IconFactory.LOOK_IOS else it }
            val i = when {
                o.optBoolean("dark_icons", false) -> 3; !o.optBoolean("themed_icons", false) -> 0
                look.isNotEmpty() -> LOOKS.entries.firstOrNull { it.value == look }?.key ?: 1
                o.optBoolean("minimal_icons", false) -> 4; o.optBoolean("glass_icons", false) -> 2; else -> 1
            }
            val shape = com.oneuiclone.home.icons.IconShape.name(if (i == QUIET) o.optString("quiet_shape", "circle")
                else o.optString("icon_shape", com.oneuiclone.home.icons.IconShape.SQUIRCLE))
            return "${pack ?: STYLES.getOrElse(i) { STYLES[0] }} · $shape · size ${o.optInt("icon_scale", 100)}%"
        }

        fun style(prefs: Prefs) = when {
            prefs.darkIcons -> 3; !prefs.themedIcons -> 0
            prefs.iconLook.isNotEmpty() -> LOOKS.entries.firstOrNull { it.value == prefs.iconLook }?.key ?: 1
            prefs.minimalIcons -> 4; prefs.glassIcons -> 2; else -> 1
        }
    }

    private lateinit var preview: StylePreview
    private lateinit var dockStrip: PreviewCard
    private var built = false
    /** Slider positions while dragged, previewed before they're saved. */
    private var liveTransparency: Int? = null
    private var liveScale: Int? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preview = StylePreview(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        preview.destroy()
    }

    override fun build() {
        // the icon shape changed while this page was away: show the new one in the shape row too
        if (built && prefs.iconShape != shapeShown) { recreate(); return }
        // validate active third-party icon pack in case it was uninstalled while away
        activePack(this, prefs)
        if (!built) { built = true; shapeShown = prefs.iconShape; layout() } else { onReturn?.invoke(); colourShown?.invoke(); shapeLinkShown() }
        refreshPackCount()
        preview.load { refreshAll() }
    }

    /** The icon shape the page was laid out with. */
    private var shapeShown = ""

    /** Shows the saved theme (or third-party icon pack) in the Icon theme row, and the rows that go with it. */
    private var onReturn: (() -> Unit)? = null

    /** Updates the Icon theme card subtitle once installed icon packs are counted off-thread. */
    private var packCountShown: ((Int) -> Unit)? = null

    private fun refreshPackCount() {
        Thread {
            val count = com.oneuiclone.home.icons.IconPackManager.discover(this).size
            runOnUiThread { if (!isDestroyed) packCountShown?.invoke(count) }
        }.start()
    }

    private fun stripWidth() = resources.displayMetrics.widthPixels - dp(12f) * 2 - dp(14f) * 2

    /** The dock strip and the Icon theme card's tile (the tile only once a change is let go, not on every slider step). */
    private fun refreshAll() { refreshDock(); refreshThemeTile() }

    private lateinit var themeTile: PreviewCard
    private fun themeTileSize() = dp(88f)
    private fun refreshThemeTile() = preview.themeTiles(listOf(StylePreview.Look.of(prefs)), themeTileSize(), themeTileSize()) { _, b -> themeTile.bitmap = b }

    /** Shows the folder and widget shapes (set in Folders & widgets) in the Icon shape card's link. */
    private var shapeLinkShown: () -> Unit = {}

    private var liveQuiet: QuietStyle? = null
    private fun refreshDock() = preview.render(StylePreview.Look.of(prefs, iconScale = liveScale ?: prefs.iconScale,
        transparency = liveTransparency ?: prefs.glassIconTransparency).copy(quiet = liveQuiet ?: prefs.quietStyle), stripWidth() / 3, stripWidth()) { _, dock -> dockStrip.bitmap = dock }

    /**
     * Icon colour (Themed and Frosted): a row with the colour in a swatch; tapping it opens the Icon colour page
     * ([IconColourActivity]). Returns a function that shows or hides the row; [onReturn] shows a colour picked there.
     */
    private fun colourRow(): (Boolean) -> Unit {
        val paletteColour = getColor(android.R.color.system_accent1_400)
        fun quiet() = prefs.isQuiet || prefs.activePackFallbackStyle == QUIET
        val shown = { if (quiet()) prefs.quietColor else if (prefs.themeColor != 0) prefs.themeColor else paletteColour }
        fun name() = if (quiet()) QuietStyle.presets[prefs.quietColor] ?: "Custom colour" else IconColourActivity.name(prefs.themeColor)
        val swatch = SwatchDot(this).apply { color = shown() }
        val chevron = android.widget.ImageView(this).apply { setImageDrawable(Chevron(sub, dp(10f), d, right = true)) }
        val trailing = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(swatch, LinearLayout.LayoutParams(dp(26f), dp(26f)))
            addView(chevron, LinearLayout.LayoutParams(dp(10f), dp(10f)).apply { marginStart = dp(14f) })
        }
        val r = row("Icon colour", name(), sub, trailing, {
            startActivity(android.content.Intent(this, IconColourActivity::class.java))
        })
        val summary = (r.getChildAt(0) as LinearLayout).getChildAt(1) as android.widget.TextView
        colourShown = { swatch.color = shown(); summary.text = name() }
        return { on -> r.visibility = if (on) View.VISIBLE else View.GONE }
    }

    /** Shows the saved colour in the Icon colour row (after the Icon colour page). */
    private var colourShown: (() -> Unit)? = null

    /**
     * Icon shape: every shape as a tile, always open (tap one to use it); under them, for any shape but the squircle,
     * a link to Folders & widgets saying how folders and widgets are shaped (Keep folders and widgets squircle and
     * Folder icons moved there in 0.263).
     */
    private fun shapeCard() {
        var chosen = prefs.iconShape
        val head = groupHeader("Icon shape", com.oneuiclone.home.icons.IconShape.name(chosen))
        val shapeName = head.getChildAt(1) as android.widget.TextView
        card {
            val c = current ?: return@card
            c.setPadding(0, dp(10f), 0, dp(6f))
            register("Icon shape", c)
            val tiles = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(12f), dp(2f), dp(12f), dp(10f))
            }
            lateinit var link: LinearLayout
            fun folderShapes(): String {
                val names = mapOf(com.oneuiclone.home.ui.FolderIconView.INSIDE to "Inside", com.oneuiclone.home.ui.FolderIconView.OUTSIDE to "Outside",
                    com.oneuiclone.home.ui.FolderIconView.PIXEL to "Pixel")
                return "Keep folders and widgets squircle: ${if (prefs.keepSquircle) "on" else "off"}" +
                    if (prefs.iconShape == com.oneuiclone.home.icons.IconShape.CIRCLE && !prefs.keepSquircle) " · Folder icons: ${names[prefs.folderIcons] ?: "Inside"}" else ""
            }
            fun showRows() {
                link.visibility = if (chosen != com.oneuiclone.home.icons.IconShape.SQUIRCLE) View.VISIBLE else View.GONE
                ((link.getChildAt(0) as LinearLayout).getChildAt(1) as android.widget.TextView).text = folderShapes()
            }
            val inactive = if (night) 0xFF4A4A4C.toInt() else 0xFFC4C4C8.toInt()
            fun mark(tile: View, on: Boolean) {
                val box = tile.findViewWithTag<View>("box")
                box.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 16f * d
                    setColor(if (on) primarySoft else android.graphics.Color.TRANSPARENT)
                    setStroke(dp(2f), if (on) primary else android.graphics.Color.TRANSPARENT)
                }
                tile.findViewWithTag<ShapeGlyph>("glyph").color = if (on) primary else inactive
                tile.findViewWithTag<android.widget.TextView>("name").setTextColor(if (on) text else sub)
                tile.isSelected = on
            }
            for (id in com.oneuiclone.home.icons.IconShape.ALL) {
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    contentDescription = com.oneuiclone.home.icons.IconShape.name(id)
                    addView(FrameLayout(this@IconThemeActivity).apply {
                        tag = "box"
                        addView(ShapeGlyph(this@IconThemeActivity, inactive).apply { tag = "glyph"; shape = id },
                            FrameLayout.LayoutParams(dp(34f), dp(34f), android.view.Gravity.CENTER))
                    }, LinearLayout.LayoutParams(dp(56f), dp(56f)))
                    addView(android.widget.TextView(this@IconThemeActivity).apply {
                        tag = "name"
                        text = com.oneuiclone.home.icons.IconShape.name(id)
                        // it spans the column (a vertical LinearLayout's default), so the text is centred in it
                        gravity = android.view.Gravity.CENTER_HORIZONTAL
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
                        typeface = com.oneuiclone.home.ui.Fonts.ui(this@IconThemeActivity, 500)
                        setPadding(0, dp(6f), 0, 0)
                    })
                    setOnClickListener {
                        if (id == chosen) return@setOnClickListener
                        chosen = id
                        prefs.iconShape = id
                        shapeShown = id
                        shapeName.text = com.oneuiclone.home.icons.IconShape.name(id)
                        for (i in 0 until tiles.childCount) tiles.getChildAt(i).let { t -> mark(t, t.contentDescription == contentDescription) }
                        showRows()
                        refreshAll()
                    }
                }
                mark(tile, id == chosen)
                tiles.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            c.addView(tiles)
            link = linkRow("Folder and widget shapes", folderShapes()) {
                startActivity(SettingsSectionActivity.intent(this, SettingsSectionActivity.FOLDERS)
                    .putExtra(EXTRA_HIGHLIGHT, "Keep folders and widgets squircle"))
            }
            showRows()
            shapeLinkShown = { showRows() }
            c.layoutTransition = android.animation.LayoutTransition().apply { enableTransitionType(android.animation.LayoutTransition.CHANGING) }
        }
    }

    /**
     * Icon theme: the whole card is the button into the theme gallery (mockup D, 0.281): the theme in use on four of
     * your apps, "Tap to change", its name, how many themes there are, and a round filled arrow, on a card with an
     * accent rim and a faint accent wash that sinks a little while pressed.
     */
    private fun themeCard(): () -> Unit {
        groupHeader("Icon theme")
        lateinit var shown: () -> Unit
        card {
            val c = current ?: return@card
            c.orientation = LinearLayout.HORIZONTAL
            c.gravity = android.view.Gravity.CENTER_VERTICAL
            c.setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            c.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(androidx.core.graphics.ColorUtils.blendARGB(cardColor, primary, if (night) 0.07f else 0.06f), cardColor, cardColor)).apply {
                cornerRadius = 26f * d
                setStroke((1.5f * d).toInt().coerceAtLeast(1), (primary and 0x00FFFFFF) or (if (night) 0x52000000 else 0x47000000))
            }
            themeTile = PreviewCard(this, dp(18f).toFloat(), if (night) 0xFF242426.toInt() else 0xFFEDEDF0.toInt()).apply { contentDescription = "Your icons in this theme" }
            c.addView(themeTile, LinearLayout.LayoutParams(themeTileSize(), themeTileSize()))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(android.widget.TextView(this).apply {
                text = "Tap to change"; setTextColor(primary); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = com.oneuiclone.home.ui.Fonts.ui(this@IconThemeActivity, 600)
            })
            val name = android.widget.TextView(this).apply {
                setTextColor(this@IconThemeActivity.text); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 21f)
                typeface = com.oneuiclone.home.ui.Fonts.ui(this@IconThemeActivity, 650); setPadding(0, dp(2f), 0, 0)
                isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END
            }
            col.addView(name)
            val subtitle = android.widget.TextView(this).apply {
                text = "${STYLES.size} themes to choose from"
                setTextColor(if (night) 0xFFB8B8B8.toInt() else sub); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = com.oneuiclone.home.ui.Fonts.ui(this@IconThemeActivity, 400); setPadding(0, dp(4f), 0, 0)
            }
            col.addView(subtitle)
            packCountShown = { count ->
                subtitle.text = when {
                    count <= 0 -> "${STYLES.size} themes to choose from"
                    count == 1 -> "${STYLES.size} themes · 1 icon pack"
                    else -> "${STYLES.size} themes · $count icon packs"
                }
            }
            c.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14f); marginEnd = dp(14f) })
            // the round filled arrow: Material's rounded arrow_forward on the accent
            c.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(primary) }
                foreground = android.graphics.drawable.InsetDrawable(GlyphDrawable(ARROW_GLYPH, onPrimary, dp(22f)), dp(13f))
                elevation = 3f * d
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            }, LinearLayout.LayoutParams(dp(48f), dp(48f)))
            c.foreground = ripple()
            c.stateListAnimator = android.animation.StateListAnimator().apply {
                fun sink(to: Float, ms: Long) = android.animation.AnimatorSet().apply {
                    playTogether(android.animation.ObjectAnimator.ofFloat(c, View.SCALE_X, to), android.animation.ObjectAnimator.ofFloat(c, View.SCALE_Y, to))
                    duration = ms; interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
                }
                addState(intArrayOf(android.R.attr.state_pressed), sink(0.98f, 120))
                addState(intArrayOf(), sink(1f, 220))
            }
            c.contentDescription = "Icon theme. Tap to change"
            c.setOnClickListener { startActivity(android.content.Intent(this, IconThemePickerActivity::class.java)) }
            register("Icon theme", c)
            shown = { name.text = activeName(this, prefs) }
        }
        return shown
    }

    /** An icon shape (IconShape) filled in [color], as big as the view. */
    private class ShapeGlyph(context: android.content.Context, color: Int) : View(context) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val path = android.graphics.Path()
        var shape = com.oneuiclone.home.icons.IconShape.SQUIRCLE
            set(v) { field = v; invalidate() }
        var color: Int
            get() = paint.color
            set(v) { paint.color = v; invalidate() }

        override fun onDraw(canvas: android.graphics.Canvas) {
            val s = minOf(width, height).toFloat()
            com.oneuiclone.home.icons.IconShape.path(path, width / 2f, height / 2f, s, shape)
            canvas.drawPath(path, paint)
        }
    }

    private fun layout() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }

        // fixed: the app bar and the dock
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f), 0, dp(12f), 0) }
        // each space has its own icons (0.360): with more than one, the title says whose these are
        val spaces = com.oneuiclone.home.model.Layouts.list(this)
        appBar(if (spaces.size > 1) "Icons · ${com.oneuiclone.home.model.Layouts.active(this).name}" else "Icons")
        card {
            dockStrip = PreviewCard(this@IconThemeActivity, dp(20f).toFloat(), bg).apply { contentDescription = "Your dock with these icons" }
            current?.addView(FrameLayout(this@IconThemeActivity).apply {
                setPadding(dp(14f), dp(4f), dp(14f), dp(4f))
                addView(dockStrip, FrameLayout.LayoutParams(stripWidth(), preview.dockHeight(stripWidth())))
            })
        }
        page.addView(list)

        // the controls, scrolling only if larger text makes them taller than the screen
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12f), 0, dp(12f), dp(24f))
            // the cards below slide along as the shape tiles open and close
            layoutTransition = android.animation.LayoutTransition().apply { enableTransitionType(android.animation.LayoutTransition.CHANGING) }
        }
        val themeShown = themeCard()
        shapeCard()
        val optionsHead = groupHeader("${activeName(this, prefs)} options").getChildAt(0) as android.widget.TextView
        card {
            lateinit var modeRows: List<View>
            lateinit var modeRow: View
            lateinit var glyphColourRows: List<View>
            lateinit var anyRows: List<View>
            lateinit var frostedRows: List<View>
            lateinit var comicRows: List<View>
            lateinit var contourRows: List<View>
            lateinit var quietRows: List<View>
            lateinit var appsSwitch: android.widget.Switch
            lateinit var maskUnthemedRows: List<View>
            lateinit var maskUnthemedSwitch: android.widget.Switch
            lateinit var fallbackRow: View
            lateinit var fallbackSummary: android.widget.TextView
            lateinit var colourRows: (Boolean) -> Unit
            fun showForCurrent() {
                val pack = activePack(this, prefs)
                val isPack = pack != null
                val s = if (isPack) prefs.activePackFallbackStyle else style(prefs)
                optionsHead.text = "${pack?.label ?: STYLES[s]} options"
                maskUnthemedRows.forEach { it.visibility = if (isPack) View.VISIBLE else View.GONE }
                if (maskUnthemedSwitch.isChecked != prefs.iconPackMaskUnthemed) maskUnthemedSwitch.isChecked = prefs.iconPackMaskUnthemed
                fallbackRow.visibility = if (isPack) View.VISIBLE else View.GONE
                fallbackSummary.text = if (isPack && s > 0) "Yes · ${STYLES[s]}" else "No"
                colourRows(s in COLOURED)
                quietRows.forEach { it.visibility = if (s == QUIET) View.VISIBLE else View.GONE }
                if (appsSwitch.isChecked != prefs.themeAppsScreen) appsSwitch.isChecked = prefs.themeAppsScreen
                glyphColourRows.forEach { it.visibility = if (s in GLYPH_COLOURED) View.VISIBLE else View.GONE }
                modeRows.forEach { it.visibility = if (isPack || s in LIGHT_AND_DARK) View.VISIBLE else View.GONE }
                setDropdownSelection(modeRow, modeIndex(prefs.iconMode))
                anyRows.forEach { it.visibility = if (isPack || s > 0) View.VISIBLE else View.GONE }
                frostedRows.forEach { it.visibility = if (s in SEE_THROUGH) View.VISIBLE else View.GONE }
                comicRows.forEach { it.visibility = if (s == COMIC) View.VISIBLE else View.GONE }
                contourRows.forEach { it.visibility = if ((!isPack && s in CONTOURED) || (isPack && s > 0 && s in CONTOURED)) View.VISIBLE else View.GONE }
            }
            // the themes have their own page (IconThemePickerActivity); coming back shows the one picked there
            themeShown()
            onReturn = { themeShown(); showForCurrent() }
            modeRows = added {
                modeRow = dropdown("Light or dark", MODES.map { it.second }, modeIndex(prefs.iconMode), MODE_SUMMARIES) { m ->
                    prefs.iconMode = MODES[m].first; refreshAll()
                }
            }
            maskUnthemedRows = added {
                val r = toggle("Mask unthemed icons", "Apply this icon pack's background and mask to apps it doesn't theme.", prefs.iconPackMaskUnthemed) { on ->
                    if (prefs.iconPackMaskUnthemed == on) return@toggle
                    prefs.iconPackMaskUnthemed = on
                    refreshAll()
                }
                maskUnthemedSwitch = r.getChildAt(1) as android.widget.Switch
            }
            fallbackRow = linkRow("Auto-complete icons", "No") {
                startActivity(android.content.Intent(this, IconThemePickerActivity::class.java)
                    .putExtra(EXTRA_HIGHLIGHT, "Auto-complete icons"))
            }
            fallbackSummary = (fallbackRow.getChildAt(0) as LinearLayout).getChildAt(1) as android.widget.TextView
            colourRows = colourRow()
            glyphColourRows = added {
                segmented(
                    "Symbol colour",
                    listOf("Light", "Dark"),
                    if (prefs.themeGlyphDark) 1 else 0,
                    listOf(
                        "Light icon symbol in the middle",
                        "Dark icon symbol in the middle",
                    ),
                ) { i ->
                    prefs.themeGlyphDark = i == 1
                    refreshAll()
                }
            }
            comicRows = added {
                toggle("Comic border", "The black ink outline around each icon.", prefs.comicBorder) {
                    prefs.comicBorder = it; refreshAll()
                }
            }
            contourRows = added {
                toggle("Icon contour", "The soft light and shading along the edge of each icon. Off for a plain, flat look.", prefs.iconShine) {
                    prefs.iconShine = it; refreshAll()
                }
            }
            quietRows = added {
                slider("Background transparency", prefs.quietTransparency, 0, 100, onLive = {
                    liveQuiet = prefs.quietStyle.copy(transparency = it); refreshDock()
                }) { prefs.quietTransparency = it; liveQuiet = null; refreshAll() }
                slider("Outline strength", prefs.quietOutline, 0, 100, onLive = {
                    liveQuiet = prefs.quietStyle.copy(outline = it); refreshDock()
                }) { prefs.quietOutline = it; liveQuiet = null; refreshAll() }
            }
            anyRows = added {
                val appsRow = toggle("Apply to Apps screen and search", "Use these icons on the Apps screen and in search too, not just on Home.", prefs.themeAppsScreen) {
                    if (prefs.themeAppsScreen != it) prefs.themeAppsScreen = it
                }
                appsSwitch = appsRow.getChildAt(1) as android.widget.Switch
            }
            frostedRows = added {
                slider("Icon transparency", prefs.glassIconTransparency, 0, 100, onLive = { liveTransparency = it; refreshDock() }) {
                    prefs.glassIconTransparency = it; liveTransparency = null; refreshAll()
                }
            }
            showForCurrent()
            // rows come and go smoothly as the style changes
            current?.layoutTransition = android.animation.LayoutTransition()
        }
        groupHeader("Size and labels")
        card {
            slider("Icon size", prefs.iconScale, 85, 140, onLive = { liveScale = it; refreshDock() }) {
                prefs.iconScale = it; liveScale = null; refreshAll()
            }
            // Home labels: On, Off, or While touching (off, with names fading in while a finger is on Home; 0.263)
            val labels = when { prefs.homeLabels -> 0; prefs.homeLabelsPeek -> 2; else -> 1 }
            segmented("App labels on Home screen", listOf("On", "Off", "While touching"), labels, listOf(
                "App names under the icons on Home",
                "No app names on Home",
                "No app names on Home until your finger is on it, then they fade in",
            )) { i ->
                when (i) {
                    0 -> prefs.homeLabels = true
                    1 -> { prefs.homeLabels = false; prefs.homeLabelsPeek = false }
                    else -> { prefs.homeLabels = false; prefs.homeLabelsPeek = true }
                }
            }
            toggle("App labels on Apps screen", null, prefs.appsLabels) { prefs.appsLabels = it }
        }
        val scroll = ScrollView(this).apply { addView(list); isVerticalScrollBarEnabled = false; clipToPadding = false }
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        page.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            scroll.setPadding(0, 0, 0, bars.bottom)
            insets
        }
        setContentView(page)
    }
}
