package com.oneuiclone.home.model

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Layouts (0.352): up to [MAX] Homes the user builds, each with its own pages, apps, folders, widgets and dock, and
 * its own grid, Hide dock, Hide search bar and Allow subdivisions. Settings › Layout shows them as a deck of cards;
 * the 2×2 and 1×1 Layouts widgets switch between them.
 *
 * The layout in use keeps its options in the old single-layout keys (home_cols, home_rows, hide_search_row,
 * hide_dock, grid_halves), so everything that read those still does; the others keep theirs in their record, and
 * [switchTo] swaps them. Layout 0 is the Home there was before layouts (workspace.json); the others are
 * workspace-L<id>.json.
 *
 * Shown as "Spaces" since 0.360, when each one also got its own icon look ([ICON_KEYS]: theme, shape, size, colour,
 * labels, pack): the one in use keeps them in the live keys, the others in their record's `icons`, swapped the same way.
 */
object Layouts {
    const val MAX = 4

    private const val KEY_LIST = "layouts_v1"
    private const val KEY_ACTIVE = "layout_active"
    private const val KEY_NEXT_ID = "layouts_next_id"

    class Layout(
        val id: Int,
        var name: String,
        var symbol: String,
        var cols: Int,
        var rows: Int,
        var hideDock: Boolean,
        var hideSearch: Boolean,
        var halves: Boolean,
        /** This space's icon settings ([ICON_KEYS], a missing key = its default); null until it was first saved (0.360). */
        var icons: JSONObject? = null,
        /**
         * Own wallpaper (0.362): this space shows its own wallpaper, with its own Recent wallpapers (WallpaperHistory
         * keyed by [wallpaperOwner]); off, it shows the one the spaces without their own share.
         */
        var ownWallpaper: Boolean = false,
    ) {
        fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("sym", symbol).put("cols", cols).put("rows", rows)
            .put("dock", hideDock).put("search", hideSearch).put("halves", halves).put("wall", ownWallpaper)
            .also { o -> icons?.let { o.put("icons", it) } }

        /** Whose wallpaper history this space shows: its own ("L<id>") or the shared one (""). */
        val wallpaperOwner get() = if (ownWallpaper) "L$id" else ""

        companion object {
            fun fromJson(o: JSONObject) = Layout(o.getInt("id"), o.optString("name", "Home"), o.optString("sym", "home"),
                o.optInt("cols", 4), o.optInt("rows", 6), o.optBoolean("dock", false), o.optBoolean("search", false), o.optBoolean("halves", false),
                o.optJSONObject("icons"), o.optBoolean("wall", false))
        }
    }

    /** The icon settings each space keeps for itself (what the Icons page and its colour and theme pages change). */
    val ICON_KEYS = listOf(
        "quiet_color", "quiet_transparency", "quiet_outline", "quiet_shape", "quiet_apps",
        "icon_scale", "themed_icons", "dark_icons", "minimal_icons", "icon_look", "icon_mode", "icon_shape", "comic_border",
        "icon_shine", "theme_color", "theme_glyph_dark", "clear_instagram_white", "glass_icons", "glass_icon_transparency", "icon_pack",
        "icon_pack_mask_unthemed", "icon_pack_fallback_enabled", "icon_pack_fallback_style", "theme_apps_screen",
        "home_labels", "home_labels_peek", "folder_icons", "keep_squircle",
    )

    /** The live icon settings, as a space's record keeps them. */
    private fun captureIcons(sp: SharedPreferences): JSONObject {
        val all = sp.all
        val o = JSONObject()
        for (k in ICON_KEYS) {
            when (val v = all[k]) {
                is Boolean, is Int, is String -> o.put(k, v)
                is Long -> o.put(k, JSONObject().put("long", v))
                is Float -> o.put(k, JSONObject().put("float", v.toDouble()))
                else -> {}
            }
        }
        return o
    }

    /** Puts a space's icon settings into the live keys (a key it doesn't have goes back to its default). */
    private fun putIcons(e: SharedPreferences.Editor, icons: JSONObject) {
        for (k in ICON_KEYS) {
            when (val v = icons.opt(k)) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is String -> e.putString(k, v)
                is JSONObject -> when {
                    v.has("long") -> e.putLong(k, v.optLong("long"))
                    v.has("float") -> e.putFloat(k, v.optDouble("float").toFloat())
                    else -> e.remove(k)
                }
                else -> e.remove(k)
            }
        }
    }

    /** A space's icon settings as Prefs would read them (read-only, no statics touched), for rendering its icons ahead. */
    fun iconPrefs(context: Context, l: Layout): com.oneuiclone.home.settings.Prefs {
        val map = HashMap<String, Any?>()
        l.icons?.let { o ->
            for (k in ICON_KEYS) when (val v = o.opt(k)) {
                is Boolean, is Int, is String -> map[k] = v
                is JSONObject -> when { v.has("long") -> map[k] = v.optLong("long"); v.has("float") -> map[k] = v.optDouble("float").toFloat() }
                else -> {}
            }
        }
        // a space with no icons of its own yet wears the look in use
        return if (l.icons == null) com.oneuiclone.home.settings.Prefs.readOnly(sp(context), emptyMap(), emptyList())
            else com.oneuiclone.home.settings.Prefs.readOnly(sp(context), map, ICON_KEYS)
    }

    /** The apps a space's Home shows (pages, dock and folders), from its file. */
    fun homeKeys(context: Context, id: Int): Set<AppKey> = try {
        val arr = JSONObject(file(context, id).readText()).getJSONArray("items")
        val out = HashSet<AppKey>()
        for (i in 0 until arr.length()) arr.getJSONObject(i).takeIf { it.optString("t") == "app" }?.let { o -> AppKey.parse(o.optString("k"))?.let { out += it } }
        out
    } catch (_: Exception) { emptySet() }

    /** Hiding the dock gives its row to apps; hiding the search bar as well gives one more (both together are about a row and a third). */
    fun extraRows(hideDock: Boolean, hideSearch: Boolean) = (if (hideDock) 1 else 0) + (if (hideDock && hideSearch) 1 else 0)

    private fun sp(context: Context): SharedPreferences = context.getSharedPreferences("home_settings", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------------------------------- symbols & colours

    /** Symbols a layout can wear (Material 24×24 path data). */
    val SYMBOLS: List<Pair<String, String>> = listOf(
        "home" to "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z",
        "work" to "M20,6h-4V4c0,-1.11 -0.89,-2 -2,-2h-4c-1.11,0 -2,0.89 -2,2v2H4c-1.11,0 -1.99,0.89 -1.99,2L2,19c0,1.11 0.89,2 2,2h16c1.11,0 2,-0.89 2,-2V8c0,-1.11 -0.89,-2 -2,-2zM14,6h-4V4h4v2z",
        "sun" to "M6.76,4.84l-1.8,-1.79 -1.41,1.41 1.79,1.79 1.42,-1.41zM4,10.5H1v2h3v-2zM13,0.55h-2V3.5h2V0.55zM20.45,4.46l-1.41,-1.41 -1.79,1.79 1.41,1.41 1.79,-1.79zM17.24,18.16l1.79,1.8 1.41,-1.41 -1.8,-1.79 -1.4,1.4zM20,10.5v2h3v-2h-3zM12,5.5c-3.31,0 -6,2.69 -6,6s2.69,6 6,6 6,-2.69 6,-6 -2.69,-6 -6,-6zM11,22.45h2V19.5h-2v2.95zM3.55,18.54l1.41,1.41 1.79,-1.8 -1.41,-1.41 -1.79,1.8z",
        "moon" to "M12.34,2.02C6.59,1.82 2,6.42 2,12c0,5.52 4.48,10 10,10 3.71,0 6.93,-2.02 8.66,-5.02C13.15,16.73 8.57,8.55 12.34,2.02z",
        "gym" to "M20.57,14.86L22,13.43 20.57,12 17,15.57 8.43,7 12,3.43 10.57,2 9.14,3.43 7.71,2 5.57,4.14 4.14,2.71 2.71,4.14l1.43,1.43L2,7.71l1.43,1.43L2,10.57 3.43,12 7,8.43 15.57,17 12,20.57 13.43,22l1.43,-1.43L16.29,22l2.14,-2.14 1.43,1.43 1.43,-1.43 -1.43,-1.43L22,16.29z",
        "book" to "M18,2H6c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,4h5v8l-2.5,-1.5L6,12V4z",
        "game" to "M21.58,16.09l-1.09,-7.66C20.21,6.46 18.52,5 16.53,5H7.47C5.48,5 3.79,6.46 3.51,8.43l-1.09,7.66C2.2,17.63 3.39,19 4.94,19c0.68,0 1.32,-0.27 1.8,-0.75L9,16h6l2.25,2.25c0.48,0.48 1.13,0.75 1.8,0.75C20.61,19 21.8,17.63 21.58,16.09zM11,11H9v2H8v-2H6v-1h2V8h1v2h2V11zM15,10c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1 1,0.45 1,1S15.55,10 15,10zM17,13c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1 1,0.45 1,1S17.55,13 17,13z",
        "plane" to "M21,16v-2l-8,-5V3.5c0,-0.83 -0.67,-1.5 -1.5,-1.5S10,2.67 10,3.5V9l-8,5v2l8,-2.5V19l-2,1.5V22l3.5,-1 3.5,1v-1.5L13,19v-5.5l8,2.5z",
    )

    fun symbolPath(symbol: String): String = SYMBOLS.firstOrNull { it.first == symbol }?.second ?: SYMBOLS[0].second

    /** Each slot's colour, used for the 2×2 widget's filled tile and the 1×1 list's dot. */
    private val ACCENTS = intArrayOf(0xFF5B74E8.toInt(), 0xFF2B8A9A.toInt(), 0xFFEF7A4F.toInt(), 0xFF7B5FD6.toInt())

    fun accentAt(index: Int) = ACCENTS[index.coerceAtLeast(0) % ACCENTS.size]

    // ---------------------------------------------------------------------------------------------- records

    private var cachedRaw: String? = null
    private var cachedParsed: List<Layout> = emptyList()
    private val countsCache = java.util.concurrent.ConcurrentHashMap<Int, Counts>()
    private val thumbCache = java.util.concurrent.ConcurrentHashMap<Int, android.graphics.Bitmap>()
    private val widgetUpdater = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "layouts-widget").apply { priority = Thread.NORM_PRIORITY - 1 }
    }

    /** Clears cached item counts for [id] (called when its workspace file is saved). */
    fun invalidateCounts(id: Int) { countsCache.remove(id) }

    /** Cached thumbnail for [id] (loaded lazily if not in memory). */
    fun cachedThumb(context: Context, id: Int): android.graphics.Bitmap? {
        thumbCache[id]?.takeIf { !it.isRecycled }?.let { return it }
        return try {
            thumbFile(context, id).takeIf { it.exists() }?.let {
                android.graphics.BitmapFactory.decodeFile(it.path)?.also { b -> thumbCache[id] = b }
            }
        } catch (_: Exception) { null }
    }

    /** Updates the in-memory thumbnail cache for [id]. */
    fun putThumb(id: Int, bmp: android.graphics.Bitmap) { thumbCache[id] = bmp }

    /** Releases cached Space thumbnails under memory pressure. */
    fun trimThumbs() { thumbCache.clear() }

    /** Background-friendly warm-up of Space thumbnails and counts so opening the switcher does no disk I/O. */
    fun warmSwitcherCache(context: Context) {
        val app = context.applicationContext
        val spaces = list(app)
        for (l in spaces) {
            counts(app, l.id)
            cachedThumb(app, l.id)
        }
    }

    @Synchronized
    private fun parsedTemplates(sp: SharedPreferences): List<Layout> {
        val raw = sp.getString(KEY_LIST, null)
        if (raw != null && raw == cachedRaw && cachedParsed.isNotEmpty()) return cachedParsed
        val list = ArrayList<Layout>()
        if (raw != null) try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) list += Layout.fromJson(arr.getJSONObject(i))
        } catch (_: Exception) {}
        if (list.isEmpty()) {
            // first run of layouts: today's Home becomes layout 0, "Home", with today's options
            list += Layout(0, "Home", "home", sp.getInt("home_cols", 4), sp.getInt("home_rows", 6),
                sp.getBoolean("hide_dock", false), sp.getBoolean("hide_search_row", false), sp.getBoolean("grid_halves", false))
            val json = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
            sp.edit().putString(KEY_LIST, json).putInt(KEY_ACTIVE, 0).apply()
            cachedRaw = json
            cachedParsed = list
            return list
        }
        cachedRaw = raw
        cachedParsed = list
        return list
    }

    @Synchronized
    fun list(context: Context, includeLiveIcons: Boolean = true): List<Layout> {
        val sp = sp(context)
        val templates = parsedTemplates(sp)
        val list = ArrayList<Layout>(templates.size)
        for (t in templates) {
            list += Layout(t.id, t.name, t.symbol, t.cols, t.rows, t.hideDock, t.hideSearch, t.halves, t.icons, t.ownWallpaper)
        }
        // the one in use: its options are the live keys
        val active = activeIdRaw(sp, list)
        list.firstOrNull { it.id == active }?.let { a ->
            a.cols = sp.getInt("home_cols", a.cols); a.rows = sp.getInt("home_rows", a.rows)
            a.hideDock = sp.getBoolean("hide_dock", a.hideDock); a.hideSearch = sp.getBoolean("hide_search_row", a.hideSearch)
            a.halves = sp.getBoolean("grid_halves", a.halves)
            if (includeLiveIcons) a.icons = captureIcons(sp)
        }
        return list
    }

    private fun activeIdRaw(sp: SharedPreferences, list: List<Layout>): Int {
        val id = sp.getInt(KEY_ACTIVE, 0)
        return if (list.any { it.id == id }) id else list.firstOrNull()?.id ?: 0
    }

    @Synchronized
    fun activeId(context: Context): Int {
        val sp = sp(context)
        return activeIdRaw(sp, parsedTemplates(sp))
    }

    fun active(context: Context): Layout = list(context, includeLiveIcons = false).let { l -> l.first { it.id == activeIdRaw(sp(context), l) } }

    fun get(context: Context, id: Int): Layout? = list(context, includeLiveIcons = false).firstOrNull { it.id == id }

    /** Whether layout [id] still exists (layout 0's file is Home's own, always kept). */
    @Synchronized
    fun exists(context: Context, id: Int): Boolean = id == 0 || parsedTemplates(sp(context)).any { it.id == id }

    @Synchronized
    private fun saveList(context: Context, list: List<Layout>, activeId: Int = activeId(context), applyWallpaper: Boolean = true) {
        val sp = sp(context)
        val prevActive = sp.getInt(KEY_ACTIVE, activeId)
        val switching = prevActive != activeId
        // the wallpaper's owner before (the space that was in use, as saved) and the spaces that had their own
        val old = parsedTemplates(sp)
        val oldOwner = old.firstOrNull { it.id == prevActive }?.wallpaperOwner ?: ""
        val oldOwnIds = old.filter { it.ownWallpaper }.map { it.id }.toSet()
        val json = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
        val e = sp.edit().putString(KEY_LIST, json).putInt(KEY_ACTIVE, activeId)
        var iconsSwapped = false
        list.firstOrNull { it.id == activeId }?.let { a ->
            e.putInt("home_cols", a.cols).putInt("home_rows", a.rows).putBoolean("hide_dock", a.hideDock)
                .putBoolean("hide_search_row", a.hideSearch).putBoolean("grid_halves", a.halves)
            // a space saved before 0.360 has no icons of its own yet: it keeps the look in use (and saves it from now on)
            if (switching) a.icons?.let { putIcons(e, it); iconsSwapped = true }
        }
        e.apply()
        cachedRaw = json
        cachedParsed = list.map { t ->
            Layout(t.id, t.name, t.symbol, t.cols, t.rows, t.hideDock, t.hideSearch, t.halves, t.icons, t.ownWallpaper)
        }
        // the icon shape, colour and folder style kept in statics follow the new space's settings
        if (iconsSwapped) com.oneuiclone.home.settings.Prefs(context)
        // Own wallpaper (0.362): a space that just got it starts with the picture on Home; the space in use shows its owner's
        val H = com.oneuiclone.home.ui.WallpaperHistory
        list.filter { it.ownWallpaper && it.id !in oldOwnIds }.forEach { H.seedOwner(context, it.wallpaperOwner) }
        val newOwner = list.firstOrNull { it.id == activeId }?.wallpaperOwner ?: ""
        if (applyWallpaper && newOwner != oldOwner) H.applyOwner(context, newOwner, com.oneuiclone.home.settings.Prefs(context).homeBlurLevel)
        if (!switching && list.any { it.ownWallpaper }) H.prepareAll(context, com.oneuiclone.home.settings.Prefs(context).homeBlurLevel)
        notifyChanged(context)
    }

    /** Changes a layout's options or name (the one in use: its live keys too). */
    fun update(context: Context, id: Int, block: (Layout) -> Unit) {
        val list = list(context)
        val l = list.firstOrNull { it.id == id } ?: return
        block(l)
        saveList(context, list)
    }

    /** Makes [id] the layout in use; Home picks it up (Launcher.switchLayout, or on its next resume). */
    fun switchTo(context: Context, id: Int, applyWallpaper: Boolean = true): Boolean {
        val list = list(context)
        if (list.none { it.id == id }) return false
        saveList(context, list, id, applyWallpaper = applyWallpaper)
        return true
    }

    /**
     * A widget a copied space got: a new widget id for the same provider (one widget id can't be on two Homes).
     * [bound] false: Launchii may not bind widgets without asking yet, so the caller asks (ACTION_APPWIDGET_BIND)
     * and drops it ([dropWidget]) on a no. [needsConfig]: the app's own setup screen should run for it, as when added.
     */
    class WidgetCopy(val appWidgetId: Int, val provider: android.content.ComponentName, val profile: android.os.UserHandle?,
                     val bound: Boolean, val needsConfig: Boolean)

    class Created(val layout: Layout, val widgets: List<WidgetCopy>)

    /**
     * A new layout named [name] wearing [symbol], or null when there are [MAX] already. It starts as an empty page
     * with the options of the layout in use, or as a copy of [copyOf]'s apps, folders and widgets (0.361: each widget
     * as a new one of the same kind, with its Style, theme, alignment and our own widgets' apps carried over).
     */
    fun create(context: Context, name: String, symbol: String, copyOf: Int? = null): Created? {
        val list = ArrayList(list(context))
        if (list.size >= MAX) return null
        val base = (copyOf?.let { c -> list.firstOrNull { it.id == c } }) ?: list.first { it.id == activeId(context) }
        // ids are never reused: a Home still holding a deleted layout must not land on a new one's file
        val sp = sp(context)
        val id = maxOf((list.maxOfOrNull { it.id } ?: 0) + 1, sp.getInt(KEY_NEXT_ID, 1))
        sp.edit().putInt(KEY_NEXT_ID, id + 1).commit()
        val l = Layout(id, name.ifBlank { "Space ${list.size + 1}" }, symbol, base.cols, base.rows, base.hideDock, base.hideSearch, base.halves,
            base.icons?.let { JSONObject(it.toString()) })
        WorkspaceModel.flush()
        val out = file(context, id)
        val unit = if (l.halves) 2 else 1
        val copies = ArrayList<WidgetCopy>()
        val root = if (copyOf != null && file(context, copyOf).exists()) try {
            val src = JSONObject(file(context, copyOf).readText())
            val arr = src.getJSONArray("items")
            val keep = JSONArray()
            for (i in 0 until arr.length()) arr.getJSONObject(i).let { o ->
                if (o.optString("t") != "widget") keep.put(o)
                else copyWidget(context, o.getInt("wid"))?.let { c -> keep.put(JSONObject(o.toString()).put("wid", c.appWidgetId)); copies += c }
            }
            copyFolderStyles(context, copyOf, id, arr)
            src.put("items", keep)
        } catch (e: Exception) { android.util.Log.w("OneUiHome", "layout: copy of L$copyOf failed: $e"); null } else null
        (root ?: JSONObject().put("pages", 1).put("nextId", 1).put("items", JSONArray()).put("unit", unit).put("dock", l.hideDock))
            .let { out.writeText(it.toString()) }
        list += l
        saveList(context, list)
        return Created(l, copies)
    }

    /**
     * A new widget id bound to [oldId]'s provider, with [oldId]'s per-widget settings, or null when the old one is
     * gone (its app uninstalled). Binds straight away when Launchii may ([WidgetCopy.bound]).
     */
    private fun copyWidget(context: Context, oldId: Int): WidgetCopy? {
        val awm = android.appwidget.AppWidgetManager.getInstance(context)
        val info = awm.getAppWidgetInfo(oldId) ?: return null
        val host = android.appwidget.AppWidgetHost(context, com.oneuiclone.home.widgets.WidgetManager.HOST_ID)
        val id = try { host.allocateAppWidgetId() } catch (_: Exception) { return null }
        val bound = try { awm.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, android.os.Bundle()) } catch (_: Exception) { false }
        copyWidgetPrefs(context, oldId, id)
        // our own widgets keep their setup in the prefs just copied; others set up from scratch, as when added
        val needsConfig = info.configure != null && info.provider.packageName != context.packageName &&
            (info.widgetFeatures and android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0
        return WidgetCopy(id, info.provider, info.profile, bound, needsConfig)
    }

    /** Copies every per-widget-id setting: Style/theme/alignment, the Bubbles widget's apps, the pair widget's options. */
    private fun copyWidgetPrefs(context: Context, from: Int, to: Int) {
        fun copy(file: String, keys: List<Pair<String, String>>) {
            val sp = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val all = sp.all
            val e = sp.edit()
            for ((a, b) in keys) when (val v = all[a]) {
                is Int -> e.putInt(b, v); is Boolean -> e.putBoolean(b, v); is String -> e.putString(b, v)
                is Long -> e.putLong(b, v); is Float -> e.putFloat(b, v)
            }
            e.commit()
        }
        copy("widget_styles", listOf("t_", "m_", "a_").map { "$it$from" to "$it$to" })
        copy("bubbles_widget", listOf("$from" to "$to"))
        copy("quick_pair_widget", listOf("centred_", "named_").map { "$it$from" to "$it$to" })
    }

    /** Folder ids are kept in a copy, so their Style follows them to the new space (keyed per space, see WidgetStyles). */
    private fun copyFolderStyles(context: Context, from: Int, to: Int, items: JSONArray) {
        val sp = context.getSharedPreferences("widget_styles", Context.MODE_PRIVATE)
        val all = sp.all
        val e = sp.edit()
        fun key(l: Int, f: Long) = if (l == 0) "f_$f" else "f${l}_$f"
        for (i in 0 until items.length()) items.getJSONObject(i).takeIf { it.optString("t") == "folder" }?.let { o ->
            (all[key(from, o.getLong("id"))] as? Int)?.let { e.putInt(key(to, o.getLong("id")), it) }
        }
        e.commit()
    }

    /** Takes a copied widget the user wouldn't let Launchii bind off layout [layoutId] and gives its id back. */
    fun dropWidget(context: Context, layoutId: Int, appWidgetId: Int) {
        WorkspaceModel.flush()
        val f = file(context, layoutId)
        try {
            val root = JSONObject(f.readText())
            val arr = root.getJSONArray("items")
            val keep = JSONArray()
            for (i in 0 until arr.length()) arr.getJSONObject(i).let { if (!(it.optString("t") == "widget" && it.optInt("wid") == appWidgetId)) keep.put(it) }
            f.writeText(root.put("items", keep).toString())
        } catch (e: Exception) { android.util.Log.w("OneUiHome", "layout: drop widget $appWidgetId from L$layoutId failed: $e") }
        com.oneuiclone.home.widgets.WidgetStyles.clear(context, appWidgetId)
        try { android.appwidget.AppWidgetHost(context, com.oneuiclone.home.widgets.WidgetManager.HOST_ID).deleteAppWidgetId(appWidgetId) } catch (_: Exception) {}
        notifyChanged(context)
    }

    /**
     * Deletes layout [id] (never the last one; deleting the one in use moves to the first other). Returns the widget
     * ids its Home held, for the caller to give back to the system.
     */
    fun delete(context: Context, id: Int): IntArray {
        val list = ArrayList(list(context))
        if (list.size <= 1 || list.none { it.id == id }) return IntArray(0)
        val active = activeId(context)
        WorkspaceModel.flush()
        val f = file(context, id)
        val widgets = try {
            val arr = JSONObject(f.readText()).getJSONArray("items")
            (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("t") == "widget" }.map { it.getInt("wid") }.toIntArray()
        } catch (_: Exception) { IntArray(0) }
        list.removeAll { it.id == id }
        val newActive = if (active == id) list.first().id else active
        if (active == id) {
            // the live keys must become the new one's before its record is read back
            val n = list.first()
            sp(context).edit().putInt("home_cols", n.cols).putInt("home_rows", n.rows).putBoolean("hide_dock", n.hideDock)
                .putBoolean("hide_search_row", n.hideSearch).putBoolean("grid_halves", n.halves).putInt(KEY_ACTIVE, n.id)
                .also { e -> n.icons?.let { putIcons(e, it) } }.commit()
            if (n.icons != null) com.oneuiclone.home.settings.Prefs(context)
        }
        // (the live keys were already moved over: saveList sees no switch, so the new one's wallpaper goes on here)
        saveList(context, list, newActive)
        if (active == id) com.oneuiclone.home.ui.WallpaperHistory.applyOwner(context, list.first().wallpaperOwner,
            com.oneuiclone.home.settings.Prefs(context).homeBlurLevel)
        com.oneuiclone.home.ui.WallpaperHistory.dropOwner(context, "L$id")
        f.delete()
        countsCache.remove(id)
        thumbCache.remove(id)
        thumbFile(context, id).delete()
        snapDir(context, id).takeIf { id != 0 }?.deleteRecursively()
        return widgets
    }

    // ---------------------------------------------------------------------------------------------- files

    fun file(context: Context, id: Int) = File(context.filesDir, if (id == 0) "workspace.json" else "workspace-L$id.json")

    fun snapDir(context: Context, id: Int) = File(context.filesDir, if (id == 0) "layouts" else "layouts-L$id")

    /** A picture of the layout's first page as it last showed (wallpaper included), for the deck and the 1×1's list. */
    fun thumbFile(context: Context, id: Int) = File(File(context.filesDir, "layout-thumbs").apply { mkdirs() }, "L$id.webp")

    /** Apps, folders and widgets on a layout's Home (for "Calendar + 12 apps"-style lines). */
    class Counts(val apps: Int, val folders: Int, val widgets: Int, val pages: Int)

    fun counts(context: Context, id: Int): Counts {
        countsCache[id]?.let { return it }
        val c = try {
            val root = JSONObject(file(context, id).readText())
            val arr = root.getJSONArray("items")
            var a = 0; var f = 0; var w = 0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                when (o.optString("t")) { "app" -> if (o.optString("c") != "FOLDER") a++; "folder" -> f++; "widget" -> w++ }
            }
            Counts(a, f, w, root.optInt("pages", 1))
        } catch (_: Exception) { Counts(0, 0, 0, 1) }
        countsCache[id] = c
        return c
    }

    fun describe(context: Context, id: Int): String {
        val c = counts(context, id)
        if (c.apps + c.folders + c.widgets == 0) return "Empty"
        val parts = ArrayList<String>()
        if (c.widgets > 0) parts += if (c.widgets == 1) "1 widget" else "${c.widgets} widgets"
        if (c.apps > 0) parts += if (c.apps == 1) "1 app" else "${c.apps} apps"
        if (c.folders > 0) parts += if (c.folders == 1) "1 folder" else "${c.folders} folders"
        val l = get(context, id)
        val s = parts.joinToString(" · ")
        return if (l?.hideDock == true) "$s · no dock" else s
    }

    // ---------------------------------------------------------------------------------------------- telling the widgets

    /** Tells Launchii's Layouts widgets in other launchers that the layouts changed. */
    fun notifyChanged(context: Context) {
        val app = context.applicationContext
        widgetUpdater.execute {
            try { com.oneuiclone.home.widgets.LayoutsWidget.updateAll(app) } catch (_: Exception) {}
        }
    }
}
