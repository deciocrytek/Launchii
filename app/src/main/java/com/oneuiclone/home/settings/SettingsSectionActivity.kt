package com.oneuiclone.home.settings

import com.oneuiclone.home.ui.CONTACTS_SUMMARY
import com.oneuiclone.home.ui.onlineSearch
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.oneuiclone.home.AppBubbles
import com.oneuiclone.home.BadgeService
import com.oneuiclone.home.R
import com.oneuiclone.home.WallpaperActivity
import com.oneuiclone.home.icons.IconShape
import com.oneuiclone.home.ui.Fonts
import com.oneuiclone.home.ui.FolderIconView

/**
 * The Settings hub's sections (0.263, the approved "Settings hub" mockup): Layout, Gestures, Search, Folders & widgets,
 * Badges & bubbles, Permissions & setup, Backup & advanced and About, one per [EXTRA_SECTION]. The rows and what they do
 * are the old Settings page's, moved here (Motion is [OpeningAnimationActivity], Wallpaper [WallpaperStyleActivity] and
 * Icons [IconThemeActivity]). Rebuilt on every resume, at the same scroll position.
 */
class SettingsSectionActivity : EditionSettingsPage() {

    companion object {
        const val EXTRA_SECTION = "app.launchii.settings.SECTION"
        /** Layout: open the New layout sheet at once (the Layouts widgets' New). */
        const val EXTRA_NEW_LAYOUT = "app.launchii.settings.NEW_LAYOUT"
        /** Spaces (named Layout before 0.360): the deck of Homes and each one's options and icons. */
        const val LAYOUT = "layout"
        /** Home & Apps (0.360): the Apps screen grid, Left page and the Home and Apps screen switches that were under the deck. */
        const val HOME_APPS = "home_apps"
        const val GESTURES = "gestures"
        const val SEARCH = "search"
        const val FOLDERS = "folders"
        const val BADGES = "badges"
        const val PERMISSIONS = "permissions"
        const val BACKUP = "backup"
        const val ABOUT = "about"
        private const val REQUEST_PHOTO = 61
        private const val REQUEST_COPY_BIND = 62
        private const val REQUEST_COPY_CONFIGURE = 63
        /** [deckFocusId] when the deck's New card is in the middle. */
        private const val NEW_CARD = -100

        fun intent(context: Context, section: String): Intent =
            Intent(context, SettingsSectionActivity::class.java).putExtra(EXTRA_SECTION, section)

        fun title(context: Context, section: String) = when (section) {
            LAYOUT -> "Spaces"
            HOME_APPS -> "Home & Apps"
            GESTURES -> "Gestures"
            SEARCH -> "Search"
            FOLDERS -> "Folders & widgets"
            BADGES -> "Badges & bubbles"
            PERMISSIONS -> "Permissions & setup"
            BACKUP -> "Backup & advanced"
            else -> "About"
        }

        /** The six setup steps' state, in setup's order (Home app, wallpaper, bubbles, notification access, usage, contacts). */
        fun permissions(context: Context): List<Boolean> = listOf(
            SetupActivity.isHome(context),
            com.oneuiclone.home.ui.WallpaperLayer.hasOwnCopy(context),
            AppBubbles.ready(context),
            BadgeService.isEnabled(context),
            com.oneuiclone.home.model.AppUsage(context).systemAllowed,
            SetupActivity.contactsAllowed(context),
        )
    }

    override val section get() = intent.getStringExtra(EXTRA_SECTION) ?: ABOUT
    private val appName get() = getString(R.string.app_name)
    override fun build() {
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f), 0, dp(12f), dp(24f)) }
        appBar(title(this, section))
        when (section) {
            LAYOUT -> layoutPage()
            HOME_APPS -> homeAppsPage()
            GESTURES -> gesturesPage()
            SEARCH -> searchPage()
            FOLDERS -> foldersPage()
            BADGES -> badgesPage()
            PERMISSIONS -> permissionsPage()
            BACKUP -> backupPage()
            else -> aboutPage()
        }
        setPage()
    }

    private fun open(section: String, highlight: String? = null) =
        startActivity(intent(this, section).apply { highlight?.let { putExtra(EXTRA_HIGHLIGHT, it) } })

    /** Starts [intent], else [fallback], quietly if neither opens. */
    private fun tryStart(intent: Intent, fallback: Intent? = null) {
        try { startActivity(intent) } catch (_: Exception) { fallback?.let { try { startActivity(it) } catch (_: Exception) {} } }
    }

    // ---------------------------------------------------------------- Layout

    private val grids = listOf(4 to 5, 4 to 6, 5 to 5, 5 to 6)

    /** A phone outline with a [cols]×[rows] grid of app spots. */
    private fun drawGrid(c: Canvas, w: Float, h: Float, cols: Int, rows: Int, on: Boolean) {
        val ink = if (on) primary else sub
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = ink }
        val inset = p.strokeWidth
        c.drawRoundRect(RectF(inset, inset, w - inset, h - inset), 9f * d, 9f * d, p)
        p.style = Paint.Style.FILL
        p.alpha = if (on) 255 else 150
        val padX = w * 0.16f; val top = h * 0.12f; val bottom = h * 0.12f
        val cw = (w - padX * 2) / cols; val ch = (h - top - bottom) / rows
        val s = minOf(cw, ch) * 0.56f
        for (y in 0 until rows) for (x in 0 until cols) {
            val cx = padX + cw * (x + 0.5f); val cy = top + ch * (y + 0.5f)
            c.drawRoundRect(RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2), s * 0.32f, s * 0.32f, p)
        }
    }

    private fun gridTiles(title: String, cols: Int, rows: Int, onPick: (Pair<Int, Int>) -> Unit) {
        groupHeader(title, "$cols×$rows")
        card {
            pictureTiles(grids.map { "${it.first}×${it.second}" }, grids.indexOf(cols to rows), 46f, 78f,
                draw = { i, c, w, h, on -> drawGrid(c, w, h, grids[i].first, grids[i].second, on) }) { i -> onPick(grids[i]); build() }
            current?.let { register(title, it) }
        }
    }

    // ---------------------------------------------------------------- Layout (0.352: layouts deck)

    /** The deck's middle card, kept across rebuilds (an option changed, the page resumed). */
    private var deckFocusId: Int? = null
    private var deck: LayoutDeckView? = null
    private var deckLabels: LinearLayout? = null
    private var layoutOptions: LinearLayout? = null
    private var newSheet: NewLayoutSheet? = null
    /** A copied space's widgets still to bind (when Launchii must ask) or set up, one at a time, and the space. */
    private val widgetCopies = ArrayDeque<com.oneuiclone.home.model.Layouts.WidgetCopy>()
    private var widgetCopiesLayout = 0
    private var widgetCopyAsked: com.oneuiclone.home.model.Layouts.WidgetCopy? = null

    private fun layoutThumb(id: Int): android.graphics.Bitmap? = try {
        com.oneuiclone.home.model.Layouts.thumbFile(this, id).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
    } catch (_: Exception) { null }

    private fun layoutPage() {
        val L = com.oneuiclone.home.model.Layouts
        val layouts = L.list(this)
        val active = L.activeId(this)
        val focusIndex = layouts.indexOfFirst { it.id == (deckFocusId ?: active) }.let { i ->
            if (i >= 0) i else if (deckFocusId == NEW_CARD && layouts.size < L.MAX) layouts.size else layouts.indexOfFirst { it.id == active }.coerceAtLeast(0)
        }
        deckFocusId = layouts.getOrNull(focusIndex)?.id ?: NEW_CARD

        // the deck, its name and In use / Use this layout, the slot dots
        val deckCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(primarySoft, cardColor)).apply { cornerRadius = 26f * d }
            setPadding(0, dp(14f), 0, dp(16f))
            clipChildren = false
        }
        val cards = layouts.mapIndexed { i, l -> LayoutDeckView.Card(layoutThumb(l.id), l.symbol, L.accentAt(i), l.id == active) } +
            (if (layouts.size < L.MAX) listOf(LayoutDeckView.Card(null, "home", 0, active = false, isNew = true)) else emptyList())
        val dv = LayoutDeckView(this, cards, focusIndex, primary, night,
            onFocus = { i -> deckFocusId = layouts.getOrNull(i)?.id ?: NEW_CARD; fillDeckLabels(); fillLayoutOptions(animate = true) },
            onTapFocused = { i ->
                val l = layouts.getOrNull(i)
                when {
                    l == null -> showNewLayoutSheet()
                    l.id != L.activeId(this) -> useLayout(l.id)
                    else -> showRenameSheet(l)
                }
            })
        deck = dv
        deckCard.addView(dv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        deckLabels = labels
        deckCard.addView(labels, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10f) })
        list.addView(deckCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(16f) })
        register("Spaces", deckCard)
        fillDeckLabels()

        // the middle card's options
        val opts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layoutOptions = opts
        list.addView(opts, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        fillLayoutOptions(animate = false)
        card { withIcon(linkRow("Home & Apps", homeAppsSummary) { open(HOME_APPS) }, Glyphs.APPS) }

        if (intent.getBooleanExtra(EXTRA_NEW_LAYOUT, false)) {
            intent.removeExtra(EXTRA_NEW_LAYOUT)
            if (layouts.size < L.MAX) list.postDelayed({ if (!isDestroyed) showNewLayoutSheet() }, 250)
        }
    }

    /** Phone sketch for Apps screen scroll direction: vertical list + rail, or horizontal pages + dots. */
    private fun drawAppsScroll(c: Canvas, w: Float, h: Float, horizontal: Boolean, on: Boolean) {
        val ink = if (on) primary else sub
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = ink
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }
        val inset = stroke.strokeWidth
        val phoneL = w * 0.14f; val phoneR = w - phoneL
        val phoneT = inset; val phoneB = h - inset
        val phoneW = phoneR - phoneL; val phoneH = phoneB - phoneT
        c.drawRoundRect(RectF(phoneL, phoneT, phoneR, phoneB), 10f * d, 10f * d, stroke)

        // 3×3 app grid in the upper half of the phone
        fill.alpha = if (on) 145 else 115
        val gx0 = phoneL + phoneW * 0.14f
        val gy0 = phoneT + phoneH * 0.13f
        val cols = 3; val rows = 3
        val gridW = phoneW * (if (horizontal) 0.72f else 0.66f)
        val gridH = phoneH * 0.38f
        val cw = gridW / cols; val ch = gridH / rows
        val s = minOf(cw, ch) * 0.64f
        for (r in 0 until rows) for (col in 0 until cols) {
            val cx = gx0 + cw * (col + 0.5f); val cy = gy0 + ch * (r + 0.5f)
            c.drawRoundRect(RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2), s * 0.30f, s * 0.30f, fill)
        }

        // Bottom search pill + ⋮ dot
        fill.alpha = if (on) 58 else 48
        val barT = phoneB - phoneH * 0.16f; val barB = phoneB - phoneH * 0.08f
        val barH = barB - barT
        c.drawRoundRect(RectF(phoneL + phoneW * 0.14f, barT, phoneR - phoneW * 0.28f, barB), barH / 2f, barH / 2f, fill)
        c.drawCircle(phoneR - phoneW * 0.18f, (barT + barB) / 2f, barH / 2f, fill)

        val arrow = Paint(stroke).apply { strokeWidth = 1.9f * d }
        if (!horizontal) {
            // Subtle letter rail strip along the right edge
            fill.alpha = if (on) 150 else 120
            val rx = phoneR - phoneW * 0.11f
            c.drawRoundRect(RectF(rx - 1.1f * d, phoneT + phoneH * 0.32f, rx + 1.1f * d, phoneT + phoneH * 0.72f), 1.1f * d, 1.1f * d, fill)
            // Vertical up/down arrow
            val ax = phoneL + phoneW * 0.48f
            val ay1 = phoneT + phoneH * 0.55f; val ay2 = phoneT + phoneH * 0.77f
            val head = 4.2f * d
            c.drawLine(ax, ay1, ax, ay2, arrow)
            c.drawLine(ax - head, ay1 + head, ax, ay1, arrow)
            c.drawLine(ax + head, ay1 + head, ax, ay1, arrow)
            c.drawLine(ax - head, ay2 - head, ax, ay2, arrow)
            c.drawLine(ax + head, ay2 - head, ax, ay2, arrow)
        } else {
            // Horizontal left/right swipe arrow
            val ay = phoneT + phoneH * 0.62f
            val ax1 = phoneL + phoneW * 0.25f; val ax2 = phoneR - phoneW * 0.25f
            val head = 4.2f * d
            c.drawLine(ax1, ay, ax2, ay, arrow)
            c.drawLine(ax1 + head, ay - head, ax1, ay, arrow)
            c.drawLine(ax1 + head, ay + head, ax1, ay, arrow)
            c.drawLine(ax2 - head, ay - head, ax2, ay, arrow)
            c.drawLine(ax2 - head, ay + head, ax2, ay, arrow)
            // Three page indicator dots above the search pill
            val dotY = phoneT + phoneH * 0.75f
            val dotR = 2.0f * d
            val cx = (phoneL + phoneR) / 2f
            val gap = 6.0f * d
            for (i in -1..1) {
                fill.alpha = if (i == -1) (if (on) 255 else 200) else (if (on) 95 else 75)
                c.drawCircle(cx + i * gap, dotY, dotR, fill)
            }
        }
    }

    /** Home & Apps: what was under the deck before Spaces got a card of their own (0.360). */
    private fun homeAppsPage() {
        gridTiles("Apps screen grid", prefs.appsCols, prefs.appsRows) { (c, r) -> prefs.appsCols = c; prefs.appsRows = r }
        leftPageCard()
        groupHeader("Apps screen", if (prefs.appsHorizontal) "Horizontal pages" else "Vertical list")
        card {
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24f), dp(14f), dp(20f), dp(2f))
            }
            header.addView(TextView(this).apply {
                text = "Scroll direction"
                setTextColor(this@SettingsSectionActivity.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                typeface = Fonts.ui(this@SettingsSectionActivity, 400)
            })
            header.addView(TextView(this).apply {
                text = "Swipe sideways between alphabetical pages, keeping the bottom search bar."
                setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Fonts.ui(this@SettingsSectionActivity, 400)
                setPadding(0, dp(2f), 0, 0)
            })
            current?.addView(header)
            register("Scroll direction", header)
            pictureTiles(
                listOf("Vertical list", "Horizontal pages"),
                if (prefs.appsHorizontal) 1 else 0,
                68f,
                92f,
                draw = { i, c, w, h, on -> drawAppsScroll(c, w, h, horizontal = i == 1, on = on) },
            ) { i ->
                prefs.appsHorizontal = i == 1
                build()
            }
            val railEnabled = !prefs.appsHorizontal
            val railRow = toggle(
                "Letter rail",
                if (railEnabled) "Slide along the letters at the lower right of the Apps screen to jump to apps."
                else "Only used with Vertical list scrolling.",
                prefs.appsLetterRail && railEnabled,
            ) { prefs.appsLetterRail = it }
            if (!railEnabled) {
                railRow.alpha = 0.42f
                railRow.isEnabled = false
                railRow.isClickable = false
                for (i in 0 until railRow.childCount) railRow.getChildAt(i).isEnabled = false
            }
        }
        groupHeader("Home screen")
        card {
            toggle("Add new apps to Home screen", null, prefs.addNewApps) { prefs.addNewApps = it }
            toggle("Lock Home screen layout", "Prevent items on the Home screen from being removed or repositioned.", prefs.lockLayout) { prefs.lockLayout = it }
        }
        card { withIcon(linkRow("Restore an earlier layout", "In Backup & advanced") { open(BACKUP, "Restore Home screen layout") }, Glyphs.RESTORE) }
    }

    /** Under the deck: the middle card's name (tap: rename), In use or Use this layout, and a dot per slot. */
    private fun fillDeckLabels() {
        val box = deckLabels ?: return
        val L = com.oneuiclone.home.model.Layouts
        val layouts = L.list(this)
        val active = L.activeId(this)
        val l = layouts.firstOrNull { it.id == deckFocusId }
        box.removeAllViews()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(TextView(this).apply {
            text = l?.name ?: "New space"
            setTextColor(this@SettingsSectionActivity.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Fonts.ui(this@SettingsSectionActivity, 620)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            if (l != null) {
                setCompoundDrawablesRelative(null, null, GlyphDrawable("M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z", sub, dp(16f)).apply { setBounds(0, 0, dp(16f), dp(16f)) }, null)
                compoundDrawablePadding = dp(6f)
                setOnClickListener { showRenameSheet(l) }
            }
        })
        val pill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Fonts.ui(this@SettingsSectionActivity, 650)
            gravity = Gravity.CENTER
            setPadding(dp(12f), 0, dp(12f), 0)
            when {
                l == null -> { text = "Create"; setTextColor(onPrimary); background = GradientDrawable().apply { cornerRadius = dp(15f).toFloat(); setColor(primary) }; setOnClickListener { showNewLayoutSheet() } }
                l.id == active -> {
                    text = "In use"; setTextColor(primary); background = GradientDrawable().apply { cornerRadius = dp(15f).toFloat(); setColor(primarySoft) }
                    setCompoundDrawablesRelative(GlyphDrawable(Glyphs.CHECK, primary, dp(14f)).apply { setBounds(0, 0, dp(14f), dp(14f)) }, null, null, null)
                    compoundDrawablePadding = dp(4f)
                }
                else -> { text = "Use this space"; setTextColor(onPrimary); background = GradientDrawable().apply { cornerRadius = dp(15f).toFloat(); setColor(primary) }; setOnClickListener { useLayout(l.id) } }
            }
        }
        row.addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30f)).apply { marginStart = dp(10f) })
        box.addView(row)
        box.addView(TextView(this).apply {
            text = when {
                l == null -> "Starts as an empty page you build yourself"
                l.id == active -> "Swipe for your other spaces · tap the name to rename"
                else -> L.describe(this@SettingsSectionActivity, l.id)
            }
            setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Fonts.ui(this@SettingsSectionActivity, 400)
            gravity = Gravity.CENTER
            setPadding(dp(20f), dp(4f), dp(20f), 0)
        })
        // a dot per slot: the middle card's long, free slots dashed
        val dots = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val focusIndex = layouts.indexOfFirst { it.id == deckFocusId }.let { if (it < 0) layouts.size else it }
        for (i in 0 until L.MAX) {
            val made = i < layouts.size
            val on = i == focusIndex
            dots.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(4f).toFloat()
                    if (made) setColor(if (on) primary else (sub and 0x00FFFFFF) or 0x80000000.toInt())
                    else { setColor(android.graphics.Color.TRANSPARENT); setStroke(maxOf(1, dp(1.2f)), if (on) primary else sub) }
                }
            }, LinearLayout.LayoutParams(if (on && made) dp(20f) else dp(8f), dp(8f)).apply { marginStart = dp(3f); marginEnd = dp(3f) })
        }
        box.addView(dots, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) })
    }

    /**
     * The middle card's options (mockup 5E's rows): Grid (− 4×6 +), Hide dock, Hide search bar and page dots, Allow
     * subdivisions, and Delete. Each layout keeps its own; the one in use changes Home when you go back to it.
     */
    private fun fillLayoutOptions(animate: Boolean) {
        val box = layoutOptions ?: return
        val L = com.oneuiclone.home.model.Layouts
        val layouts = L.list(this)
        val l = layouts.firstOrNull { it.id == deckFocusId }
        box.removeAllViews()
        val keep = list
        list = box
        try {
            if (l == null) {
                groupHeader("New space")
                card {
                    row("Start a new space", "Up to ${L.MAX}: each has its own pages, apps, widgets, grid, dock and icons.", sub, null, { showNewLayoutSheet() }, 500)
                }
            } else {
                // this space's own icons (0.360): the one in use is changed on the Icons page; another is used first
                val inUse = l.id == L.activeId(this)
                groupHeader("Look · ${l.name}")
                card {
                    val summary = (if (inUse) null else IconThemeActivity.spaceSummary(this, l.icons))
                        ?: "${IconThemeActivity.activeName(this, prefs)} · ${com.oneuiclone.home.icons.IconShape.name(prefs.iconShape)} · size ${prefs.iconScale}%"
                    val iconsRow = withIcon(linkRow("Icons", if (inUse) summary else "$summary · tap to use ${l.name} and change them") {
                        if (!inUse) useLayout(l.id)
                        startActivity(Intent(this, IconThemeActivity::class.java))
                    }, Glyphs.SHAPES)
                    register("Icons for this space", iconsRow)
                    // Own wallpaper (0.362): the space keeps its own wallpaper and Recent wallpapers
                    fun wallSummary(on: Boolean) = when {
                        !on -> "Shares the wallpaper of spaces without their own"
                        inUse -> "Set a wallpaper now and it stays with ${l.name}, with its own recent wallpapers"
                        else -> "${l.name} shows its own wallpaper. Use it and set one to change it"
                    }
                    lateinit var wallRow: LinearLayout
                    wallRow = withIcon(toggle("Own wallpaper", wallSummary(l.ownWallpaper), l.ownWallpaper) { v ->
                        L.update(this, l.id) { it.ownWallpaper = v }
                        // (withIcon put the glyph first: the texts are the second child)
                        ((wallRow.getChildAt(1) as? LinearLayout)?.getChildAt(1) as? TextView)?.text = wallSummary(v)
                    }, Glyphs.IMAGE)
                    register("Own wallpaper", wallRow)
                }
                groupHeader("Space options · ${l.name}", if (l.id == L.activeId(this)) "In use" else null)
                card {
                    val gridSummary = TextView(this)
                    lateinit var dockRow: LinearLayout
                    lateinit var searchRow: LinearLayout
                    lateinit var halvesRow: LinearLayout
                    fun summaries() {
                        val cur = L.get(this, l.id) ?: return
                        val extra = L.extraRows(cur.hideDock, cur.hideSearch)
                        gridSummary.text = "${cur.cols}×${cur.rows + extra} on Home" +
                            (if (cur.halves) " · ${cur.cols * 2}×${(cur.rows + extra) * 2} half spaces" else "")
                        summaryOf(dockRow)?.text = if (cur.hideDock) "The dock's row holds apps: ${cur.cols}×${cur.rows} → ${cur.cols}×${cur.rows + 1}"
                            else "Give the dock's row to apps and widgets"
                        summaryOf(searchRow)?.text = if (cur.hideSearch) "Hidden" + (if (cur.hideDock) " · with the dock hidden too, one more row" else "")
                            else "Remove the Search button and page dots" + (if (cur.hideDock) " (one more row)" else "")
                        summaryOf(halvesRow)?.text = if (cur.halves) "Apps and widgets can sit half a space over. Same size."
                            else "Move apps and widgets by half spaces, at the same size"
                    }
                    val stepper = gridStepper(l.cols, l.rows) { c, r -> L.update(this, l.id) { it.cols = c; it.rows = r }; summaries() }
                    val gridRow = row("Grid", null, sub, stepper, null)
                    (gridRow.getChildAt(0) as LinearLayout).addView(gridSummary.apply {
                        setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); typeface = Fonts.ui(this@SettingsSectionActivity, 400); setPadding(0, dp(2f), 0, 0)
                    })
                    register("Grid", gridRow)
                    dockRow = toggle("Hide dock", "", l.hideDock) { v -> L.update(this, l.id) { it.hideDock = v }; summaries() }
                    searchRow = toggle("Hide search bar and page dots", "", l.hideSearch) { v -> L.update(this, l.id) { it.hideSearch = v }; summaries() }
                    halvesRow = toggle("Allow subdivisions", "", l.halves) { v -> L.update(this, l.id) { it.halves = v }; summaries() }
                    summaries()
                    if (layouts.size > 1) {
                        val del = row("Delete space", null, sub, null, { confirmDeleteLayout(l) })
                        ((del.getChildAt(0) as LinearLayout).getChildAt(0) as TextView).setTextColor(0xFFE5484D.toInt())
                    }
                }
            }
        } finally { list = keep }
        if (animate) {
            box.alpha = 0f; box.translationY = dp(6f).toFloat()
            box.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(com.oneuiclone.home.motion.Easing.STANDARD).start()
        }
    }

    private fun summaryOf(row: LinearLayout): TextView? = ((row.getChildAt(0) as? LinearLayout)?.getChildAt(1)) as? TextView

    /** − 4×6 +: steps through the grids Settings offers. */
    private fun gridStepper(cols: Int, rows: Int, onPick: (Int, Int) -> Unit): View {
        var i = grids.indexOf(cols to rows).let { if (it < 0) 1 else it }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = dp(20f).toFloat(); setColor(if (night) 0xFF26272D.toInt() else 0xFFEEF0F5.toInt()) }
        }
        val value = TextView(this).apply {
            text = "${grids[i].first}×${grids[i].second}"; gravity = Gravity.CENTER
            setTextColor(this@SettingsSectionActivity.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Fonts.ui(this@SettingsSectionActivity, 650)
        }
        fun step(dir: Int) {
            val n = (i + dir).coerceIn(0, grids.size - 1)
            if (n == i) { box.performHapticFeedback(android.view.HapticFeedbackConstants.REJECT); return }
            box.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            i = n
            value.text = "${grids[i].first}×${grids[i].second}"
            value.alpha = 0.3f; value.translationY = dp(if (dir > 0) 6f else -6f).toFloat()
            value.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(com.oneuiclone.home.motion.Easing.STANDARD).start()
            onPick(grids[i].first, grids[i].second)
        }
        fun button(t: String, dir: Int) = TextView(this).apply {
            text = t; gravity = Gravity.CENTER; setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22808080), null,
                GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(android.graphics.Color.WHITE) })
            setOnClickListener { step(dir) }
        }
        box.addView(button("−", -1), LinearLayout.LayoutParams(dp(40f), dp(40f)))
        box.addView(value, LinearLayout.LayoutParams(dp(46f), dp(40f)))
        box.addView(button("+", 1), LinearLayout.LayoutParams(dp(40f), dp(40f)))
        return box
    }

    /** Makes [id] the layout in use; Home shows it when you go back. */
    private fun useLayout(id: Int) {
        val L = com.oneuiclone.home.model.Layouts
        if (!L.switchTo(this, id)) return
        window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        deckFocusId = id
        build()
    }

    private fun showNewLayoutSheet() {
        val L = com.oneuiclone.home.model.Layouts
        if (newSheet != null) return
        val layouts = L.list(this)
        if (layouts.size >= L.MAX) return
        val active = L.active(this)
        lateinit var sh: NewLayoutSheet
        sh = NewLayoutSheet(this, night, primary, layouts.size, active.cols, active.rows, active.name, layoutThumb(active.id),
            onDone = { name, symbol, copy ->
                L.create(this, name, symbol, if (copy) active.id else null)?.let { created ->
                    val nl = created.layout
                    // a new layout is made to be built: it's the one in use now, ready on Home
                    L.switchTo(this, nl.id)
                    deckFocusId = nl.id
                    android.widget.Toast.makeText(this, "${nl.name} is on your Home screen now. Add apps and widgets as usual.", android.widget.Toast.LENGTH_LONG).show()
                    widgetCopies.clear()
                    widgetCopies.addAll(created.widgets.filter { !it.bound || it.needsConfig })
                    widgetCopiesLayout = nl.id
                    nextWidgetCopy()
                }
            },
            onClosed = { (sh.parent as? ViewGroup)?.removeView(sh); if (newSheet === sh) newSheet = null; build() })
        (window.decorView as ViewGroup).addView(sh, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        newSheet = sh
        sh.requestApplyInsets()
        sh.open()
    }

    /**
     * The next copied widget that needs the user: Launchii's bind permission (asked once; with "Always allow" the
     * rest bind by themselves) or its app's setup screen, as when the widget was first added.
     */
    private fun nextWidgetCopy() {
        val awm = android.appwidget.AppWidgetManager.getInstance(this)
        while (true) {
            val c = widgetCopies.removeFirstOrNull() ?: run { widgetCopyAsked = null; return }
            widgetCopyAsked = c
            val bound = awm.getAppWidgetInfo(c.appWidgetId) != null ||
                try { awm.bindAppWidgetIdIfAllowed(c.appWidgetId, c.profile, c.provider, Bundle()) } catch (_: Exception) { false }
            if (!bound) {
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, c.appWidgetId)
                        .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, c.provider)
                        .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, c.profile), REQUEST_COPY_BIND)
                    return
                } catch (_: Exception) { com.oneuiclone.home.model.Layouts.dropWidget(this, widgetCopiesLayout, c.appWidgetId); continue }
            }
            if (c.needsConfig && configureWidgetCopy(c)) return
        }
    }

    /** Opens [c]'s setup screen; false when it can't open (the widget stays as it is). */
    private fun configureWidgetCopy(c: com.oneuiclone.home.model.Layouts.WidgetCopy): Boolean = try {
        android.appwidget.AppWidgetHost(this, com.oneuiclone.home.widgets.WidgetManager.HOST_ID)
            .startAppWidgetConfigureActivityForResult(this, c.appWidgetId, 0, REQUEST_COPY_CONFIGURE, null)
        true
    } catch (_: Exception) { false }

    private fun showRenameSheet(l: com.oneuiclone.home.model.Layouts.Layout) {
        val L = com.oneuiclone.home.model.Layouts
        if (newSheet != null) return
        lateinit var sh: NewLayoutSheet
        sh = NewLayoutSheet(this, night, primary, 0, l.cols, l.rows, l.name, null, renaming = l,
            onDone = { name, symbol, _ -> L.update(this, l.id) { it.name = name.ifBlank { l.name }; it.symbol = symbol } },
            onClosed = { (sh.parent as? ViewGroup)?.removeView(sh); if (newSheet === sh) newSheet = null; build() })
        (window.decorView as ViewGroup).addView(sh, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        newSheet = sh
        sh.requestApplyInsets()
        sh.open()
    }

    private fun confirmDeleteLayout(l: com.oneuiclone.home.model.Layouts.Layout) {
        val L = com.oneuiclone.home.model.Layouts
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Delete “${l.name}”?")
            .setMessage("Its Home screen pages, folders and widgets go. Your apps stay on the Apps screen.")
            .setPositiveButton("Delete") { _, _ ->
                val widgetIds = L.delete(this, l.id)
                val host = android.appwidget.AppWidgetHost(this, com.oneuiclone.home.widgets.WidgetManager.HOST_ID)
                widgetIds.forEach { try { host.deleteAppWidgetId(it) } catch (_: Exception) {} }
                deckFocusId = L.activeId(this)
                build()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onBackPressed() {
        newSheet?.let { it.close(); return }
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------------------------------------------------------------- Gestures

    /**
     * Swipe down: Notification panel, Search or Nothing; swipe up: Apps screen or Search. The same five combinations
     * as the three old switches (Swipe down for search took over both others, so up = Search is greyed then), saved
     * to the same keys as those switches did.
     */
    private fun gesturesPage() {
        list.addView(TextView(this).apply {
            text = "What swiping on an empty part of your Home screen does."
            setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(this@SettingsSectionActivity, 400)
            setPadding(dp(20f), 0, dp(20f), dp(14f))
        })
        val down = when { prefs.swipeDownSearch -> 1; prefs.swipeDownNotifications -> 0; else -> 2 }
        val up = if (!prefs.swipeDownSearch && prefs.swipeUpSearch) 1 else 0
        groupHeader("Swipe down")
        card {
            val glyphs = listOf(Glyphs.BELL, Glyphs.SEARCH, Glyphs.BLOCK)
            pictureTiles(listOf("Notification panel", "Search", "Nothing"), down, 52f, 92f,
                draw = { i, c, w, h, on -> drawSwipe(c, w, h, glyphs[i], down = true, on = on) }) { i ->
                when (i) {
                    0 -> { prefs.swipeDownNotifications = true; prefs.swipeDownSearch = false }
                    // as the old switch: search on swipe down turns the other two off
                    1 -> { prefs.swipeDownSearch = true; prefs.swipeDownNotifications = false; prefs.swipeUpSearch = false }
                    else -> { prefs.swipeDownNotifications = false; prefs.swipeDownSearch = false }
                }
                build()
            }
            current?.let { register("Swipe down", it) }
        }
        groupHeader("Swipe up")
        card {
            val glyphs = listOf(Glyphs.APPS, Glyphs.SEARCH)
            // Search is offered only while swipe down doesn't open search (then swipe up always opens the Apps screen)
            val strip = pictureTiles(listOf("Apps screen", "Search"), up, 52f, 92f,
                draw = { i, c, w, h, on -> drawSwipe(c, w, h, glyphs[i], down = false, on = on) }) { i ->
                prefs.swipeUpSearch = i == 1
                if (i == 1) prefs.swipeDownSearch = false
                build()
            }
            if (prefs.swipeDownSearch) strip.getChildAt(1).apply { alpha = 0.4f; isEnabled = false; setOnClickListener(null); isClickable = false }
            current?.let { register("Swipe up", it) }
            current?.addView(TextView(this).apply {
                text = "When swipe down opens search, swipe up always opens the Apps screen."
                setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Fonts.ui(this@SettingsSectionActivity, 400)
                setPadding(dp(20f), 0, dp(20f), dp(14f))
            })
        }
        leftPageCard()
    }

    /** A little phone with [glyph] in it and an arrow for the swipe, above it (down) or below it (up). */
    private fun drawSwipe(c: Canvas, w: Float, h: Float, glyph: String, down: Boolean, on: Boolean) {
        val ink = if (on) primary else sub
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = ink; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val arrow = h * 0.2f
        val top = if (down) arrow else p.strokeWidth
        val bottom = if (down) h - p.strokeWidth else h - arrow
        c.drawRoundRect(RectF(p.strokeWidth, top, w - p.strokeWidth, bottom), 9f * d, 9f * d, p)
        val g = GlyphDrawable(glyph, ink, dp(24f))
        g.setBounds(0, top.toInt(), w.toInt(), bottom.toInt())
        g.draw(c)
        val cx = w / 2f
        val a0 = if (down) 0f else h
        val a1 = if (down) arrow * 0.85f else h - arrow * 0.85f
        c.drawLine(cx, a0 + (if (down) 1 else -1) * p.strokeWidth, cx, a1, p)
        val head = 4f * d
        val dir = if (down) -1 else 1
        c.drawLine(cx, a1, cx - head, a1 + dir * head, p)
        c.drawLine(cx, a1, cx + head, a1 + dir * head, p)
    }

    // ---------------------------------------------------------------- Search

    private fun searchPage() {
        groupHeader("Results")
        card {
            if (onlineSearch != null) toggle("Web suggestions", "Show Google suggestions as you type. What you type is sent to Google.", prefs.webSuggestions) { prefs.webSuggestions = it }
            val usage = com.oneuiclone.home.model.AppUsage(this).systemAllowed
            linkRow("Most used apps first", if (usage) "Allowed · ranked by how often you open each app, wherever you open them from"
                else "Allow usage access so search knows the apps you open most, wherever you open them from, and split-screen apps close cleanly") {
                openUsageAccess()
            }
            val contacts = SetupActivity.contactsAllowed(this)
            row("Contacts in search", (if (contacts) "Allowed" else "Not allowed yet") + " · " +
                CONTACTS_SUMMARY.replaceFirstChar { it.lowercase() }, primary,
                if (contacts) tick() else pill("Allow", ghost = true), {
                if (contacts) openAppDetails() else SetupActivity.askContacts(this)
            })
        }
        groupHeader("Keyboard")
        card {
            // the search bar's learned keyboard spot (0.230): shown, and re-learned on request
            val spot = com.oneuiclone.home.ui.KeyboardSpot(this)
            val kb = spot.describe()
            val relearn = {
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Re-learn keyboard height?")
                    .setMessage("Search forgets where your keyboard sits and learns it again the next time you open it.")
                    .setPositiveButton("Re-learn") { _, _ -> spot.relearn(); build() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                Unit
            }
            row("Search keyboard height", kb?.let { (name, dp, seen) -> "Learned from $name · $dp dp · seen $seen ${if (seen == 1) "time" else "times"}" }
                ?: "Learned the next time you open search", primary,
                if (kb != null) pill("Re-learn", ghost = true) { relearn() } else null, { if (kb != null) relearn() })
        }
        groupHeader("Ways to open it")
        card {
            val swipe = when {
                prefs.swipeDownSearch -> "Swipe down"
                prefs.swipeUpSearch -> "Swipe up"
                else -> "Off"
            }
            linkRow("Swipe to search", "$swipe · in Gestures") { open(GESTURES, if (prefs.swipeUpSearch && !prefs.swipeDownSearch) "Swipe up" else "Swipe down") }
            toggle("Compact Search and Spaces", "With two or more Spaces, show just the magnifier beside the Space name.", prefs.compactSearch) {
                prefs.compactSearch = it
            }
            linkRow("Search button on Home", "${if (prefs.hideSearchRow) "Hidden" else "Shown"} · in Spaces") { open(LAYOUT, "Hide search bar and page dots") }
        }
    }

    private fun openUsageAccess() = beforeUsageAccess {
        tryStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    private fun openAppDetails() = tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    // ---------------------------------------------------------------- Folders & widgets

    private fun foldersPage() {
        val shape = prefs.iconShape
        groupHeader("Folders")
        card {
            toggle("Pop-up folders", "Open folders in a small window over the Home screen instead of full screen.", prefs.popupFolders) { prefs.popupFolders = it }
            // Folder icons: round folders only (a Circle icon shape, not kept squircle), greyed with the reason otherwise
            val round = shape == IconShape.CIRCLE && !prefs.keepSquircle
            val styles = listOf(FolderIconView.INSIDE, FolderIconView.OUTSIDE, FolderIconView.PIXEL)
            val chosen = styles.indexOf(prefs.folderIcons).coerceAtLeast(0)
            val why = when {
                shape != IconShape.CIRCLE -> "Only with round icons. Your icons are ${IconShape.name(shape)}."
                prefs.keepSquircle -> "Off while Keep folders and widgets squircle is on."
                else -> listOf("Apps sit inside the folder's circle", "Apps poke out past the folder's edge",
                    "Four apps, sized like Pixel Launcher. They open into the full folder")[chosen]
            }
            val box = added {
                row("Folder icons", why, sub, null, null).apply { setPadding(paddingLeft, paddingTop, paddingRight, dp(2f)); if (!round) alpha = 0.4f }
                pictureTiles(listOf("Inside", "Outside", "Pixel"), chosen, 52f, 52f, enabled = round,
                    draw = { i, c, w, h, on -> drawFolder(c, w, h, i, on) }) { i -> prefs.folderIcons = styles[i]; build() }
            }
            register("Folder icons", box.first())
            val keep = toggle("Keep folders and widgets squircle", if (shape == IconShape.SQUIRCLE) "For any icon shape but Squircle. Your icons are Squircle."
                else "Folders and Launchii's widgets keep their rounded square shape. Only app icons change.", prefs.keepSquircle) {
                prefs.keepSquircle = it; build()
            }
            if (shape == IconShape.SQUIRCLE) { keep.alpha = 0.4f; keep.isEnabled = false; keep.isClickable = false; keep.getChildAt(keep.childCount - 1).isEnabled = false }
        }
        groupHeader("Widgets")
        card {
            withIcon(row("Add a widget", "Opens the widget list on your Home screen", sub, null, {
                // Home opens its widget list (Launcher.onNewIntent)
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(com.oneuiclone.home.Launcher.EXTRA_OPEN_WIDGETS, true))
            }), Glyphs.WIDGETS)
        }
        groupHeader("On the item itself")
        card {
            withIcon(row("Touch and hold a folder", "Rename, Add apps, Color, Style", sub, null, null), Glyphs.TOUCH, sub)
            withIcon(row("Touch and hold a widget", "Style (blur and transparency), Align with icons or Centre in row, Settings or Configure", sub, null, null), Glyphs.TOUCH, sub)
        }
        caption("Choices for one folder or widget stay on its touch and hold menu, where they act on that item.")
    }

    /** Folder icons' three looks: apps inside the circle, poking out past it, or four big ones (Pixel). */
    private fun drawFolder(c: Canvas, w: Float, h: Float, kind: Int, on: Boolean) {
        val ink = if (on) primary else sub
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; alpha = 70 }
        val cx = w / 2f; val cy = h / 2f; val r = minOf(w, h) * 0.4f
        c.drawCircle(cx, cy, r, p)
        p.alpha = 255
        val (s, gap) = when (kind) { 0 -> r * 0.5f to r * 0.12f; 1 -> r * 0.78f to r * 0.1f; else -> r * 0.66f to r * 0.1f }
        for (j in 0 until 4) {
            val x = cx + (if (j % 2 == 0) -1 else 1) * (gap / 2 + s / 2)
            val y = cy + (if (j < 2) -1 else 1) * (gap / 2 + s / 2)
            if (kind == 2) c.drawCircle(x, y, s / 2f, p)
            else c.drawRoundRect(RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2), s * 0.3f, s * 0.3f, p)
        }
    }

    // ---------------------------------------------------------------- Badges & bubbles

    private val badgeStyles = listOf(Prefs.BADGE_ORANGE, Prefs.BADGE_MATCHED, Prefs.BADGE_QUIET)

    private fun badgesPage() {
        val granted = BadgeService.isEnabled(this)
        val quiet = prefs.badgeStyle == Prefs.BADGE_QUIET
        fun askAccess(enableBadges: Boolean) {
            beforeNotificationAccess(cancel = { build() }) {
                if (enableBadges) prefs.badges = true
                tryStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, BadgeService::class.java).flattenToString()),
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        groupHeader("Badges")
        card {
            toggle("App icon badges", when {
                !granted -> "Allow notification access to show badges"
                quiet -> "Show as a dot"
                prefs.badgeNumbers -> "Show with number"
                else -> "Show without number"
            }, prefs.badges && granted) {
                if (it && !granted) askAccess(true) else prefs.badges = it
            }
            val chosen = badgeStyles.indexOf(prefs.badgeStyle).takeIf { it >= 0 } ?: 1
            val box = added {
                row("Badge style", listOf("Classic orange badge", "A cream badge, the number in a deep shade of your Icon colour",
                    "A cream dot, no number")[chosen], sub, null, null).setPadding(dp(24f), dp(14f), dp(20f), dp(2f))
                pictureTiles(listOf("Classic orange", "Matched", "Quiet dot"), chosen, 56f, 56f,
                    draw = { i, c, w, h, _ -> drawBadge(c, w, h, badgeStyles[i]) }) { i -> prefs.badgeStyle = badgeStyles[i]; build() }
            }
            register("Badge style", box.first())
            val numbers = toggle("Show number on badges", if (quiet) "Quiet dots have no number" else null, prefs.badgeNumbers) { prefs.badgeNumbers = it; build() }
            if (quiet) { numbers.alpha = 0.4f; numbers.isClickable = false; (numbers.getChildAt(numbers.childCount - 1) as Switch).isEnabled = false }
            statusRow("Notification access", if (granted) "Allowed. Badges need it." else "Not allowed yet. Badges need it.", granted,
                fix = { askAccess(true) }, onTap = { askAccess(false) })
        }
        groupHeader("Bubbles")
        card {
            val bubblesMissing = AppBubbles.missing(this)
            toggle("App bubbles", when {
                prefs.appBubbles && bubblesMissing != null -> bubblesMissing
                BUBBLE_OPT_IN -> "$BUBBLE_DESCRIPTION. Turning this off also closes Launchii’s bubbles."
                else -> "Touch and hold an app, then tap Bubble to open it in a floating window."
            }, prefs.appBubbles) { enabled ->
                if (enabled) AppBubbles.setUp(this, enableMenu = true, onCancel = { build() }, onReady = { build() })
                else {
                    AppBubbles.disable(this)
                    build()
                }
            }
            val ready = AppBubbles.ready(this)
            statusRow("Notifications and bubbles", if (ready) "Allowed. Bubbles need them." else "Not allowed yet. Bubbles need them.", ready,
                fix = { AppBubbles.setUp(this, enableMenu = true, onReady = { build() }) },
                onTap = { tryStart(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) })
        }
    }

    /** An app plate (in the accent) with [style]'s badge at its top right, as Home draws it (IconView.drawBadge). */
    private fun drawBadge(c: Canvas, w: Float, h: Float, style: String) {
        val s = minOf(w, h) * 0.78f
        val left = (w - s) / 2f; val top = h - s - (h - s) * 0.2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = getColor(if (night) android.R.color.system_accent1_600 else android.R.color.system_accent1_300) }
        c.drawRoundRect(RectF(left, top, left + s, top + s), s * 0.3f, s * 0.3f, p)
        val orange = style == Prefs.BADGE_ORANGE
        val deep = com.oneuiclone.home.ui.IconView.deepShade(this)
        p.color = if (orange) 0xFFF54D13.toInt() else 0xFFFFF7F0.toInt()
        p.setShadowLayer(2f * d, 0f, 0.8f * d, 0x4D000000)
        if (style == Prefs.BADGE_QUIET) {
            val r = s * 0.13f
            val cx = left + s * 0.85f; val cy = top + s * 0.15f
            c.drawCircle(cx, cy, r, p)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; color = deep; strokeWidth = s * 0.035f }
            c.drawCircle(cx, cy, r - ring.strokeWidth / 2f, ring)
            return
        }
        val dd = s * 0.42f
        val cx = left + s * 0.88f; val cy = top + s * 0.12f
        c.drawRoundRect(RectF(cx - dd / 2, cy - dd / 2, cx + dd / 2, cy + dd / 2), dd / 2, dd / 2, p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (orange) 0xFFFCFCFC.toInt() else deep; textAlign = Paint.Align.CENTER
            textSize = dd * 0.62f; typeface = Fonts.ui(this@SettingsSectionActivity, if (orange) 600 else 700)
        }
        val fm = t.fontMetrics
        c.drawText("3", cx, cy - (fm.ascent + fm.descent) / 2f, t)
    }

    // ---------------------------------------------------------------- Permissions & setup

    private fun permissionsPage() {
        val state = permissions(this)
        val done = state.count { it }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), 0, dp(20f), dp(18f))
        }
        head.addView(Sketch(this) { c, w, h ->
            val stroke = 6f * d
            val rect = RectF(stroke, stroke, w - stroke, h - stroke)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; color = primarySoft }
            c.drawArc(rect, 0f, 360f, false, p)
            p.color = primary
            if (done > 0) c.drawArc(rect, -90f, 360f * done / state.size, false, p)
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = text; textAlign = Paint.Align.CENTER; textSize = 18f * d; typeface = Fonts.ui(this@SettingsSectionActivity, 700) }
            val fm = t.fontMetrics
            c.drawText("$done/${state.size}", w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, t)
        }, LinearLayout.LayoutParams(dp(68f), dp(68f)))
        head.addView(TextView(this).apply {
            text = "Everything $appName can do, and what each one needs. The same steps as first-run setup."
            setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(this@SettingsSectionActivity, 400)
            setLineSpacing(0f, 1.15f)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(16f) })
        list.addView(head)

        val listener = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(this, BadgeService::class.java).flattenToString())
        card {
            // as Settings' Default Home app row did: the system's Home app page
            step("Home app", if (state[0]) "$appName is your Home app" else "Make $appName your Home app", GLYPH_HOME, 0xFF7C4DFF.toInt(), state[0], "Set") {
                tryStart(Intent(Settings.ACTION_HOME_SETTINGS))
            }
            step("Your wallpaper", if (state[1]) "Set in $appName, so blur and zoom work" else "Blur and zoom need $appName to set your wallpaper. Choose your photo once more.",
                Glyphs.IMAGE, 0xFFE8507D.toInt(), state[1], "Choose",
                onDone = { startActivity(Intent(this, WallpaperStyleActivity::class.java)) }) { pickPhoto() }
            step("Notifications and bubbles", BUBBLE_DESCRIPTION, Glyphs.BUBBLE, 0xFFF5923E.toInt(), state[2], "Allow",
                onDone = { tryStart(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }) {
                AppBubbles.setUp(this, enableMenu = true, onReady = { build() })
            }
            step("Notification access", "Notification badges on app icons", Glyphs.BADGE, 0xFFEF5350.toInt(), state[3], "Allow",
                onDone = { beforeNotificationAccess { tryStart(listener, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }) {
                beforeNotificationAccess {
                    prefs.badges = true
                    tryStart(listener, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
            step("Usage access", "Most used apps first in search, and split screen closes cleanly", GLYPH_USAGE, 0xFF34B36B.toInt(), state[4], "Allow") {
                openUsageAccess()
            }
            step("Contacts", CONTACTS_SUMMARY, GLYPH_CONTACTS, 0xFF3E91FF.toInt(), state[5], "Allow",
                onDone = { openAppDetails() }) { SetupActivity.askContacts(this) }
        }
        val again = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(if (night) 0x33FFFFFF else 0x1A000000),
                GradientDrawable().apply { cornerRadius = 100f * d; setColor(primarySoft) }, null)
            contentDescription = "Run setup again"
            setOnClickListener { startActivity(Intent(this@SettingsSectionActivity, SetupActivity::class.java)) }
        }
        again.addView(ImageView(this).apply { setImageDrawable(GlyphDrawable(Glyphs.WAND, primary, dp(20f))) }, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { marginEnd = dp(10f) })
        again.addView(TextView(this).apply {
            text = "Run setup again"; setTextColor(primary); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Fonts.ui(this@SettingsSectionActivity, 600)
        })
        list.addView(again, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54f)).apply { bottomMargin = dp(16f); marginStart = dp(4f); marginEnd = dp(4f) })
        register("Run setup again", again)
        caption("Tapping a tick opens that permission in Android Settings, so it can be turned off too. Setup still opens by itself the first time, and whenever $appName is opened while it isn't your Home app.")
    }

    /** A setup step: its coloured glyph, then a tick (tap: [onDone], else [run]) or a pill that runs [run]. */
    private fun step(title: String, summary: String, glyph: String, color: Int, done: Boolean, action: String,
                     onDone: (() -> Unit)? = null, run: () -> Unit) {
        val r = row(title, summary, sub, if (done) tick() else pill(action, ghost = true), if (done) (onDone ?: run) else run, titleWeight = 500)
        withIcon(r, glyph, color, solid = true)
    }

    private fun pickPhoto() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), REQUEST_PHOTO)
        } catch (_: Exception) {
            Toast.makeText(this, "No photo picker available", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_COPY_BIND -> {
                val c = widgetCopyAsked ?: return
                // a no: the copy goes without that widget; a yes: on to its setup screen, if it has one
                if (resultCode != RESULT_OK) com.oneuiclone.home.model.Layouts.dropWidget(this, widgetCopiesLayout, c.appWidgetId)
                else if (c.needsConfig && configureWidgetCopy(c)) return
                nextWidgetCopy(); return
            }
            // backed out of the setup: the widget stays (as copied; it can be set up or removed from Home)
            REQUEST_COPY_CONFIGURE -> { nextWidgetCopy(); return }
        }
        val uri = data?.data
        if (requestCode != REQUEST_PHOTO || resultCode != RESULT_OK || uri == null) return
        // positioned and set there, then back here (build runs on resume and ticks the row)
        startActivity(Intent(this, WallpaperActivity::class.java).setData(uri)
            .putExtra(WallpaperActivity.EXTRA_STAY, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == AppBubbles.REQUEST_NOTIFICATIONS)
            AppBubbles.onPermissionResult(this, grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED)
        build()
    }

    // ---------------------------------------------------------------- Backup & advanced

    /** Earlier layouts (WorkspaceModel snapshots), newest first; read with a model of their own, let go at once. */
    private fun snapshots(): List<com.oneuiclone.home.model.WorkspaceModel.Snapshot> {
        val repo = com.oneuiclone.home.model.AppRepository(this, com.oneuiclone.home.icons.IconFactory(this), 1)
        return try { com.oneuiclone.home.model.WorkspaceModel(this, repo, com.oneuiclone.home.model.Layouts.activeId(this)).snapshots() } catch (_: Exception) { emptyList() } finally { repo.destroy() }
    }

    private fun describe(s: com.oneuiclone.home.model.WorkspaceModel.Snapshot): Pair<String, String> {
        val d = java.util.Date(s.time)
        val fmt = android.text.format.DateFormat.getMediumDateFormat(this)
        val time = android.text.format.DateFormat.getTimeFormat(this)
        fun n(k: Int, one: String) = if (k == 1) "1 $one" else "$k ${one}s"
        val parts = listOfNotNull(n(s.apps, "app"), s.folders.takeIf { it > 0 }?.let { n(it, "folder") }, s.widgets.takeIf { it > 0 }?.let { n(it, "widget") })
        return "${fmt.format(d)}, ${time.format(d)}" to parts.joinToString(" · ")
    }

    /** Puts [snap] back in its space: through the running Home if it shows that one, else straight into the space's file. */
    private fun restore(snap: com.oneuiclone.home.model.WorkspaceModel.Snapshot) {
        val home = com.oneuiclone.home.Launcher.live?.get()
        val ok = home?.restoreLayout(snap) ?: run {
            val repo = com.oneuiclone.home.model.AppRepository(this, com.oneuiclone.home.icons.IconFactory(this), 1)
            try {
                val model = com.oneuiclone.home.model.WorkspaceModel(this, repo, snap.layoutId)
                model.load()
                model.restore(snap)
            } finally { repo.destroy() }
        }
        Toast.makeText(this, if (ok) "Home screen layout restored" else "Couldn't restore that layout", Toast.LENGTH_SHORT).show()
        build()
    }

    /** Earlier layouts (WorkspaceModel snapshots): pick one to put back on Home (Settings' dialog before 0.263). */
    private fun restoreDialog(snaps: List<com.oneuiclone.home.model.WorkspaceModel.Snapshot>) {
        val rows = snaps.map { s -> describe(s).let { (t, p) -> "$t\n$p" } }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Restore Home screen layout")
            .setItems(rows.toTypedArray()) { _, i -> restore(snaps[i]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun backupPage() {
        val snaps = snapshots()
        groupHeader("Restore Home screen layout")
        card {
            current?.let { register("Restore Home screen layout", it) }
            if (snaps.isEmpty()) {
                row("No earlier layouts yet", null, sub, null, null)
            } else {
                snaps.take(4).forEachIndexed { i, s ->
                    val (t, p) = describe(s)
                    val confirm = {
                        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Restore this layout?")
                            .setMessage("$t\n$p\n\nYour Home screen goes back to how it was then. The layout you have now is saved first, so you can come back to it.")
                            .setPositiveButton("Restore") { _, _ -> restore(s) }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                        Unit
                    }
                    row(t, p, sub, pill("Restore", ghost = i > 0) { confirm() }, { confirm() })
                }
                linkRow("All saved layouts", "${snaps.size} kept") { restoreDialog(snaps) }
            }
        }
        caption("One is saved every hour while you change your Home screen, and whenever most of it disappears at once.")
        groupHeader("Diagnostics")
        card {
            // temporary (0.168): the white-corner bug
            withIcon(linkRow("Icon check", "Temporary: shows which icons get white corners, and why") {
                startActivity(Intent(this, IconCheckActivity::class.java))
            }, Glyphs.WRENCH)
        }
    }

    // ---------------------------------------------------------------- About

    private fun aboutPage() {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(8f), 0, dp(24f)) }
        head.addView(ImageView(this).apply { setImageDrawable(getDrawable(R.drawable.ic_launcher)) }, LinearLayout.LayoutParams(dp(84f), dp(84f)))
        head.addView(TextView(this).apply {
            text = appName; setTextColor(this@SettingsSectionActivity.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Fonts.ui(this@SettingsSectionActivity, 700); setPadding(0, dp(14f), 0, 0)
        })
        head.addView(TextView(this).apply {
            text = "Version $version · ${getString(R.string.edition_name)}"; setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(this@SettingsSectionActivity, 400)
        })
        list.addView(head)
        register("About $appName", head)
        card {
            updateRow()
            linkRow("Privacy policy", "Data use, storage and your choices") { showPrivacyPolicy() }
            linkRow("Open source licences", "Inter typeface") {
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Inter typeface")
                    .setMessage(assets.open("licenses/Inter-OFL.txt").bufferedReader().use { it.readText() })
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
        developerCard()
    }

}
