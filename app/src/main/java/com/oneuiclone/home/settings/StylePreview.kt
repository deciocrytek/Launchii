package com.oneuiclone.home.settings

import android.app.Activity
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.text.format.DateFormat
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsets
import android.widget.FrameLayout
import com.oneuiclone.home.Launcher
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.model.AppKey
import com.oneuiclone.home.model.AppRepository
import com.oneuiclone.home.model.Container
import com.oneuiclone.home.model.HomeItem
import com.oneuiclone.home.model.WorkspaceModel
import com.oneuiclone.home.ui.CellLayout
import com.oneuiclone.home.ui.FolderIconView
import com.oneuiclone.home.ui.Fonts
import com.oneuiclone.home.ui.HomeSearchButton
import com.oneuiclone.home.ui.IconView
import com.oneuiclone.home.ui.LargeFolderIconView
import com.oneuiclone.home.ui.PageIndicator
import com.oneuiclone.home.ui.WallpaperLayer
import com.oneuiclone.home.ui.WidgetGlass
import com.oneuiclone.home.widgets.WidgetStyles
import java.util.concurrent.Executors

/**
 * Wallpaper and style's previews. Home's first page is built from Home's own views (IconView, folders, the dock,
 * the search button and dots) with Home's own [DeviceProfile] at the full display size, off screen, and drawn
 * scaled down, so it's the real layout with the [Look] being edited. Widgets are copies of the running Home's.
 *
 * Wallpapers come from the copies the launcher keeps of ones it set (it can't read the system's); anything else
 * shows as a gradient of the wallpaper's colours.
 */
class StylePreview(private val activity: Activity) {

    /** The icon settings being previewed (sliders preview before they're saved). */
    data class Look(val iconScale: Int, val themed: Boolean, val themeAll: Boolean, val plateAlpha: Float, val labels: Boolean, val dark: Boolean,
                    val minimal: Boolean, val look: String, val mode: String, val shape: String,
                    val comicBorder: Boolean, val shine: Boolean, val themeColor: Int = 0, val iconPack: String = "",
                    val packFallback: IconFactory.PackFallback = IconFactory.PackFallback(),
                    val themeGlyphDark: Boolean = false, val maskUnthemed: Boolean = false,
                    val quiet: com.oneuiclone.home.icons.QuietStyle = com.oneuiclone.home.icons.QuietStyle(),
                    val clearInstagramWhite: Boolean = false) {
        companion object {
            /** The saved settings, with any slider being dragged in their place. */
            fun of(prefs: Prefs, iconScale: Int = prefs.iconScale, transparency: Int = prefs.glassIconTransparency) = Look(
                iconScale = iconScale,
                themed = prefs.themedIcons,
                themeAll = prefs.themeAllApps,
                plateAlpha = if (prefs.seeThroughPlates) 1f - transparency / 100f else 1f,
                labels = prefs.homeLabels,
                dark = prefs.darkIcons,
                minimal = prefs.minimalIcons,
                look = prefs.iconLook,
                mode = prefs.iconMode,
                shape = prefs.iconShape,
                comicBorder = prefs.comicBorder,
                shine = prefs.iconShine,
                themeColor = prefs.themeColor, quiet = prefs.quietStyle,
                iconPack = prefs.iconPack,
                packFallback = IconThemeActivity.packFallback(prefs, transparency),
                themeGlyphDark = prefs.themeGlyphDark,
                maskUnthemed = prefs.iconPackMaskUnthemed,
                clearInstagramWhite = prefs.clearInstagramWhite,
            )
        }
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val iconFactory = IconFactory(activity)
    private val prefs = Prefs(activity)
    private val glass = WidgetGlass()

    /** Display size, portrait, and the system bars Home lays out around. */
    val width: Int
    val height: Int
    private val insets: Rect

    init {
        val m = activity.windowManager.maximumWindowMetrics
        width = minOf(m.bounds.width(), m.bounds.height())
        height = maxOf(m.bounds.width(), m.bounds.height())
        val i = m.windowInsets.getInsets(WindowInsets.Type.systemBars())
        insets = Rect(i.left, i.top, i.right, i.bottom)
    }

    private class Loaded(
        val items: List<HomeItem>,
        val folders: Map<Long, List<AppKey>>,
        val pages: Int,
        val drawables: Map<AppKey, Pair<String, Drawable>>,
        val home: Bitmap?,
        val lock: Bitmap?,
        val homeColors: WallpaperColors?,
        val lockColors: WallpaperColors?,
    )

    @Volatile private var loaded: Loaded? = null
    /** Goes up each time [load] reads Home and the wallpapers again, so strips made before are known to be stale. */
    var version = 0; private set
    private var widgetCaptures: Map<Int, com.oneuiclone.home.widgets.WidgetManager.WidgetCapture> = emptyMap()
    private var generation = 0
    /** Icons last made (bitmap + per-icon glass flag), and for which size and look, so a label-only change reuses them. */
    private var icons: Map<AppKey, Pair<Bitmap, Boolean>> = emptyMap()
    private var iconsFor: Any? = null

    /** (Re)reads the wallpapers and Home's first page, then calls [done] on the main thread. */
    fun load(done: () -> Unit) {
        if (io.isShutdown) return
        io.execute {
            val l = try { read() } catch (e: Exception) {
                android.util.Log.w("OneUiHome", "style preview: load failed", e); null
            }
            main.post {
                if (io.isShutdown || l == null) return@post
                loaded = l
                version++
                iconsFor = null
                widgetCaptures = Launcher.live?.get()?.let { home ->
                    l.items.filterIsInstance<HomeItem.Widget>().mapNotNull { w -> home.widgetCapture(w.appWidgetId)?.let { w.appWidgetId to it } }.toMap()
                } ?: emptyMap()
                glass.rebuild(l.home ?: gradient(l.homeColors))
                done()
            }
        }
    }

    private fun read(): Loaded {
        val repo = AppRepository(activity, iconFactory, 1)
        val model = WorkspaceModel(activity, repo, com.oneuiclone.home.model.Layouts.activeId(activity))
        HomeItem.unit = if (prefs.gridHalves) 2 else 1
        val ok = model.load()
        repo.destroy()
        val first = if (!ok) emptyList() else model.items.filter {
            it.container == Container.HOTSEAT || (it.container == Container.WORKSPACE && it.screen == 0)
        }
        val folders = first.filterIsInstance<HomeItem.Folder>().associate { f -> f.id to model.appsInFolder(f.id).map { it.key } }
        val keys = first.filterIsInstance<HomeItem.App>().map { it.key } + folders.values.flatten()

        val launcherApps = activity.getSystemService(LauncherApps::class.java)
        val users = activity.getSystemService(UserManager::class.java)
        val dpi = activity.resources.displayMetrics.densityDpi
        val drawables = HashMap<AppKey, Pair<String, Drawable>>()
        for (k in keys.distinct()) {
            val user = users.getUserForSerialNumber(k.userSerial) ?: continue
            val info = try { launcherApps.resolveActivity(Intent(Intent.ACTION_MAIN).setComponent(k.component), user) } catch (_: Exception) { null } ?: continue
            val raw = com.oneuiclone.home.icons.DynamicCalendarIcon.loadOrDefault(activity, info, dpi)
            val d = if (user == android.os.Process.myUserHandle()) raw else activity.packageManager.getUserBadgedIcon(raw, user)
            drawables[k] = info.label.toString() to d
        }

        val wm = WallpaperManager.getInstance(activity)
        val home = if (WallpaperLayer.hasOwnCopy(activity)) decode(java.io.File(activity.filesDir, WallpaperLayer.OWN_FILE)) else null
        // no separate lock wallpaper: the lock screen shows Home's (unblurred, as a blurred Home always is separate)
        val lock = if (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) <= 0) home
            else WallpaperLayer.lockCopyFile(activity)?.let { decode(it) }
        val homeColors = try { wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) } catch (_: Exception) { null }
        val lockColors = try { wm.getWallpaperColors(WallpaperManager.FLAG_LOCK) } catch (_: Exception) { null } ?: homeColors
        val pages = maxOf(model.pageCount, (model.items.filter { it.container == Container.WORKSPACE }.maxOfOrNull { it.screen } ?: 0) + 1)
        return Loaded(first, folders, pages, drawables, home, lock, homeColors, lockColors)
    }

    private fun decode(f: java.io.File): Bitmap? = BitmapFactory.decodeFile(f.path)?.let {
        if (it.width == width && it.height == height) it else WallpaperLayer.centerCrop(it, width, height)
    }

    /** A wallpaper the launcher can't read (set elsewhere, or live): its colours, top to bottom. */
    private fun gradient(c: WallpaperColors?): Bitmap {
        val cols = listOfNotNull(c?.primaryColor, c?.secondaryColor, c?.tertiaryColor).map { it.toArgb() }
            .ifEmpty { listOf(0xFF3A4A6B.toInt(), 0xFF1C2333.toInt()) }
        val b = Bitmap.createBitmap(width / 4, height / 4, Bitmap.Config.ARGB_8888)
        val p = Paint().apply {
            shader = LinearGradient(0f, 0f, b.width * 0.3f, b.height.toFloat(),
                if (cols.size == 1) intArrayOf(cols[0], cols[0]) else cols.toIntArray(), null, Shader.TileMode.CLAMP)
        }
        Canvas(b).drawPaint(p)
        return Bitmap.createScaledBitmap(b, width, height, true)
    }

    /** Height of the dock strip ([render]) at [outWidth] wide: the dock's band of Home, full width. */
    fun dockHeight(outWidth: Int): Int = (outWidth * profile(100).hotseatRect.height() / width.toFloat()).toInt()

    private fun profile(iconScale: Int) = DeviceProfile(width, height, activity.resources.displayMetrics.density, insets,
        wholeCols = prefs.homeCols, wholeRows = prefs.homeRows, appsCols = prefs.appsCols, appsRows = prefs.appsRows,
        iconScale = iconScale / 100f, dockHidden = prefs.hideDock, searchHidden = prefs.hideSearchRow,
        unit = if (prefs.gridHalves) 2 else 1, spacePill = com.oneuiclone.home.model.Layouts.list(activity).size > 1,
        reserveHomeLabel = prefs.homeLabels || prefs.homeLabelsPeek)

    /**
     * Draws Home with [look] at [homeWidth] wide, and its dock band at [dockWidth] (the first row when the dock is
     * empty), and hands both to [done] (main thread); a newer request supersedes it. Icons are made off the main
     * thread, the views drawn on it.
     */
    fun render(look: Look, homeWidth: Int, dockWidth: Int, done: (home: Bitmap, dock: Bitmap) -> Unit) =
        withIcons(look) { l, dp, made -> drawHome(l, dp, look, made, homeWidth, dockWidth).let { (h, d) -> done(h, d) } }

    /**
     * Home's first page as live views on a clear background, display-sized, for a window that draws its own
     * wallpaper under it (Set wallpaper's photo); [bright] gives dark labels and dots, as Home does on a light
     * wallpaper. Glass parts follow [rebuildGlass].
     */
    fun homeView(look: Look, bright: Boolean, done: (View) -> Unit) =
        withIcons(look) { l, dp, made -> done(buildHome(l, dp, look, made, bright)) }

    /** One laid-out Home item (icon, folder, widget, search pill or page dots) captured for the unlock-settle preview. */
    class SettleItem(
        val bitmap: Bitmap,
        val rect: android.graphics.RectF,
        val isDock: Boolean,
        val isMultiCellWidget: Boolean,
        val isChrome: Boolean,
    )

    /** Per-item Home layout + lock/home wallpapers for the live "Settle in on unlock" preview. */
    class SettleScene(
        val wallpaper: Bitmap,
        val lockWallpaper: Bitmap,
        val items: List<SettleItem>,
        val width: Int,
        val height: Int,
        val density: Float,
    )

    /**
     * What the App opening animation page plays (0.262): the wallpaper (display-sized), Home's first page on a clear
     * background at [scale] of the display, the app it opens (a dock app near the middle, else any app on the page),
     * its icon and where that sits on the display, plus [settle] for the unlock-settle preview below it.
     */
    class OpenScene(val wallpaper: Bitmap, val home: Bitmap, val scale: Float, val key: AppKey, val label: String,
                    val icon: Bitmap, val iconRect: android.graphics.RectF, val width: Int, val height: Int,
                    val settle: SettleScene)

    fun openScene(look: Look, scale: Float, done: (OpenScene?) -> Unit) = withIcons(look) { l, dp, made ->
        val root = buildHome(l, dp, look, made, bright(l))
        val icons = ArrayList<IconView>()
        fun walk(v: View) {
            if (v is IconView && v !is FolderIconView && v.icon != null) icons += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        val rects = icons.map { v ->
            val r = Rect(v.iconLeft(), v.iconTop(), v.iconLeft() + v.iconSizePx(), v.iconTop() + v.iconSizePx())
            root.offsetDescendantRectToMyCoords(v, r)
            v to r
        }
        // the dock's middle app (lowest row, nearest the centre)
        val pick = rects.maxWithOrNull(compareBy<Pair<IconView, Rect>> { it.second.top / (dp.cellHeight / 2) }
            .thenBy { -kotlin.math.abs(it.second.centerX() - width / 2) })
        val app = pick?.let { (v, _) -> made.entries.firstOrNull { it.value.first === v.icon } }
        if (pick == null || app == null) { done(null); return@withIcons }
        val wall = l.home ?: gradient(l.homeColors)
        val lockWall = l.lock ?: wall
        val home = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(home).apply { scale(scale, scale); root.draw(this) }

        val settleItems = ArrayList<SettleItem>()
        fun capture(v: View, isDock: Boolean, isMultiCellWidget: Boolean, isChrome: Boolean) {
            if (v.visibility != View.VISIBLE || v.width <= 0 || v.height <= 0) return
            val bw = (v.width * scale).toInt().coerceAtLeast(1)
            val bh = (v.height * scale).toInt().coerceAtLeast(1)
            val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { scale(scale, scale); v.draw(this) }
            val r = Rect(0, 0, v.width, v.height)
            root.offsetDescendantRectToMyCoords(v, r)
            val rf = android.graphics.RectF(
                r.left + v.translationX, r.top + v.translationY,
                r.right + v.translationX, r.bottom + v.translationY,
            )
            settleItems += SettleItem(b, rf, isDock, isMultiCellWidget, isChrome)
        }
        val page = root.getChildAt(0) as? CellLayout
        val hotseat = root.getChildAt(1) as? CellLayout
        if (page != null) {
            for (i in 0 until page.childCount) {
                val c = page.getChildAt(i)
                val lp = c.layoutParams as? CellLayout.LayoutParams
                val multiWidget = c is ShotView && lp != null && (lp.spanX > 1 || lp.spanY > 1)
                capture(c, isDock = false, isMultiCellWidget = multiWidget, isChrome = false)
            }
        }
        if (hotseat != null) {
            for (i in 0 until hotseat.childCount) {
                capture(hotseat.getChildAt(i), isDock = true, isMultiCellWidget = false, isChrome = false)
            }
        }
        for (i in 2 until root.childCount) {
            capture(root.getChildAt(i), isDock = false, isMultiCellWidget = false, isChrome = true)
        }
        val settle = SettleScene(wall, lockWall, settleItems, width, height, dp.density)
        done(OpenScene(wall, home, scale, app.key, l.drawables[app.key]?.first ?: "", app.value.first,
            android.graphics.RectF(pick.second), width, height, settle))
    }

    /** Frosted folders, plates and the search pill blur [full] (a display-sized wallpaper) from now on. */
    fun rebuildGlass(full: Bitmap) = glass.rebuild(full)

    /** Makes (or reuses) the icons for [look], then [then] on the main thread unless a newer request came in. */
    private fun withIcons(look: Look, then: (Loaded, DeviceProfile, Map<AppKey, Pair<Bitmap, Boolean>>) -> Unit) {
        val l = loaded ?: return
        val gen = ++generation
        val dp = profile(look.iconScale)
        val key = listOf(dp.iconSizePx, look.themed, look.themeAll, look.plateAlpha, look.dark, look.minimal, look.look, look.mode, look.shape, look.comicBorder, look.shine, look.quiet, look.themeColor, look.themeGlyphDark, look.clearInstagramWhite, look.iconPack, look.maskUnthemed, look.packFallback, iconFactory.isNight())
        val use = { made: Map<AppKey, Pair<Bitmap, Boolean>> -> if (gen == generation) then(l, dp, made) }
        if (key == iconsFor) { use(icons); return }
        io.execute {
            val made = makeIcons(l, dp, look)
            main.post {
                if (io.isShutdown) return@post
                icons = made; iconsFor = key
                use(made)
            }
        }
    }

    /** Home's icons in [look], at [dp]'s size, in [look]'s Icon colour. Off the main thread (on [io]). */
    private fun makeIcons(l: Loaded, dp: DeviceProfile, look: Look): Map<AppKey, Pair<Bitmap, Boolean>> {
        val night = iconFactory.isNight()
        iconFactory.ownColour = look.themeColor
        val users = activity.getSystemService(UserManager::class.java)
        return l.drawables.mapValues { (k, v) ->
            val user = users.getUserForSerialNumber(k.userSerial)
            val r = iconFactory.homeIconResult(v.second, dp.iconSizePx, night, look.themed, look.themeAll, look.plateAlpha, look.dark, k.component.packageName, look.minimal, look.look, look.mode, look.iconPack, k.component, user, look.packFallback, look.maskUnthemed, look.quiet)
            r.icon to r.needsGlass
        }
    }

    private var stripsGen = 0
    private var tilesGen = 0

    /**
     * The dock strip ([render]'s second bitmap) at [dockWidth] for each of [looks], handed to [done] together (main
     * thread) once all are drawn; a newer call supersedes it. Runs apart from [render], so neither cancels the other.
     */
    fun dockStrips(looks: List<Look>, dockWidth: Int, done: (List<Bitmap>) -> Unit) {
        val l = loaded ?: return
        val gen = ++stripsGen
        io.execute {
            val sets = looks.map { look -> profile(look.iconScale).let { dp -> dp to makeIcons(l, dp, look) } }
            main.post {
                if (io.isShutdown || gen != stripsGen || loaded !== l) return@post
                done(looks.indices.map { i ->
                    val (dp, made) = sets[i]
                    drawDock(l, dp, buildHome(l, dp, looks[i], made, bright(l)), dockWidth)
                })
            }
        }
    }

    /**
     * Any Icon colour in the dock strip at once, mixed from the strip drawn with black plates ([black]) and with
     * white ones ([white]), with nothing else different. Each pixel of the strip is a fixed blend of the plate colour
     * and things that don't change with it (glyph, wallpaper, glass, contour, edges, scaling): for each channel,
     * pixel = black + (white − black) × plate / 255. That holds for Themed and Frosted with a picked colour (Theme all
     * apps' deep tone is the plate at half brightness, also a blend); the colour palette's own colour isn't mixed
     * this way (its deep tone is a separate palette colour), so it gets its own strip. Off by at most a level of 255
     * from drawing it outright, from rounding.
     */
    class Recolour(black: Bitmap, white: Bitmap) {
        private val w = black.width
        private val h = black.height
        private val n = w * h
        private val base = IntArray(n).also { black.getPixels(it, 0, w, 0, 0, w, h) }
        private val dr = ShortArray(n)
        private val dg = ShortArray(n)
        private val db = ShortArray(n)
        /** Pixels that change with the colour (the plates); the rest (wallpaper) is copied as it is. */
        private val moves: IntArray
        private val px = base.copyOf()
        private val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        init {
            val wp = IntArray(n).also { white.getPixels(it, 0, w, 0, 0, w, h) }
            val list = IntArray(n)
            var m = 0
            for (i in 0 until n) {
                val b = base[i]; val c = wp[i]
                val r = ((c shr 16) and 0xFF) - ((b shr 16) and 0xFF)
                val g = ((c shr 8) and 0xFF) - ((b shr 8) and 0xFF)
                val bl = (c and 0xFF) - (b and 0xFF)
                if (r != 0 || g != 0 || bl != 0) {
                    dr[i] = r.toShort(); dg[i] = g.toShort(); db[i] = bl.toShort(); list[m++] = i
                }
            }
            moves = list.copyOf(m)
        }

        /** The strip in [colour] (opaque ARGB). Reuses one bitmap: what it returned before changes with it. */
        fun mix(colour: Int): Bitmap {
            val kr = ((colour shr 16) and 0xFF) / 255f
            val kg = ((colour shr 8) and 0xFF) / 255f
            val kb = (colour and 0xFF) / 255f
            for (i in moves) {
                val b = base[i]
                val r = (((b shr 16) and 0xFF) + dr[i] * kr + 0.5f).toInt().coerceIn(0, 255)
                val g = (((b shr 8) and 0xFF) + dg[i] * kg + 0.5f).toInt().coerceIn(0, 255)
                val bl = ((b and 0xFF) + db[i] * kb + 0.5f).toInt().coerceIn(0, 255)
                px[i] = (b and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
            }
            out.setPixels(px, 0, w, 0, 0, w, h)
            return out
        }
    }

    /** Home's first page, dock, search button and dots, laid out at the full display size. */
    private fun buildHome(l: Loaded, dp: DeviceProfile, look: Look, made: Map<AppKey, Pair<Bitmap, Boolean>>, bright: Boolean): FrameLayout {
        val root = FrameLayout(activity)
        val page = CellLayout(activity, dp.homeCols, dp.homeRows).apply {
            setPadding(dp.workspaceGrid.left, dp.workspaceGrid.top, dp.widthPx - dp.workspaceGrid.right, dp.heightPx - dp.workspaceGrid.bottom)
        }
        root.addView(page, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val dock = l.items.filter { it.container == Container.HOTSEAT }.sortedBy { it.x }
        val hotseat = CellLayout(activity, dock.size.coerceIn(1, 7), 1)
        root.addView(hotseat, FrameLayout.LayoutParams(dp.hotseatRect.width(), dp.hotseatRect.height()).apply {
            leftMargin = dp.hotseatRect.left; topMargin = dp.hotseatRect.top
        })

        val themedFolderTint = when {
            look.dark || (look.themed && (look.look == IconFactory.LOOK_PUFFY ||
                (look.look == IconFactory.LOOK_IOS && IconFactory.lookNight(look.mode, iconFactory.isNight())))) ->
                com.oneuiclone.home.icons.Puffy.FOLDER_TINT
            look.themed && look.look == IconFactory.LOOK_CARBON -> com.oneuiclone.home.icons.Carbon.FOLDER
            look.themed && look.look == IconFactory.LOOK_CLOUD_CLAY -> com.oneuiclone.home.icons.Neumorph.CLAY_FOLDER
            look.themed && look.look == IconFactory.LOOK_OBSIDIAN_TACTILE -> com.oneuiclone.home.icons.Neumorph.OBSIDIAN_FOLDER
            look.themed && look.look == IconFactory.LOOK_PIXEL_MATCH -> com.oneuiclone.home.icons.PixelMatch.tones(
                activity, look.themeColor, IconFactory.lookNight(look.mode, iconFactory.isNight())).plate
            look.themed && look.look == IconFactory.LOOK_FLUID -> com.oneuiclone.home.icons.Fluid.FOLDER_TINT
            look.themed && (look.plateAlpha < 1f || look.look == IconFactory.LOOK_CLEAR_COLOUR) -> {
                val acc = if (look.themeColor != 0) look.themeColor else IconFactory.themeAccent(activity)
                val ta = look.plateAlpha * (if (look.look == IconFactory.LOOK_CLEAR_COLOUR) (1f + IconFactory.CLEAR_VEIL_FOOT) / 2f else 1f)
                (acc and 0x00FFFFFF) or ((ta.coerceIn(0f, 1f) * 255).toInt() shl 24)
            }
            else -> null
        }

        val previewNeu = if (look.themed && !look.dark && look.iconPack.isEmpty()) com.oneuiclone.home.icons.Neumorph.styleForLook(look.look) else null

        fun itemView(item: HomeItem): View? = when (item) {
            is HomeItem.App -> {
                val (icon, appGlass) = made[item.key] ?: return null
                IconView(activity, dp).apply {
                    this.icon = icon
                    label = l.drawables[item.key]?.first ?: ""
                    neumorphOverride = previewNeu
                    if (needsGlass(look) || appGlass) plateGlass = glass
                }
            }
            is HomeItem.Folder -> {
                val content = l.folders[item.id].orEmpty().mapNotNull { k -> made[k]?.let { it.first to k } }
                (if (item.large) LargeFolderIconView(activity, dp).apply {
                    apps = content.map { it.first to it.second }
                    if (needsGlass(look)) plateGlass = this@StylePreview.glass
                    hasCustomTint = item.color != 0
                } else FolderIconView(activity, dp).apply { previews = content.map { it.first } }).apply {
                    label = item.title
                    if (this !is LargeFolderIconView && item.color == 0 && themedFolderTint != null) {
                        bgColor = themedFolderTint
                        fillOpacity = 1f
                        glass = this@StylePreview.glass
                    } else {
                        if (item.color != 0) bgColor = item.color
                        val t = WidgetStyles.folderTransparency(activity, item.id)
                        fillOpacity = if (t == null) 1f else 1f - t / 100f
                        glass = if (this is LargeFolderIconView || t != null) this@StylePreview.glass else null
                    }
                }
            }
            is HomeItem.Widget -> ShotView(activity, widgetCaptures[item.appWidgetId], this@StylePreview.glass, dp.dp(20f))
        }
        for (item in l.items) {
            val v = itemView(item) ?: continue
            (v as? IconView)?.darkText = bright
            if (item.container == Container.HOTSEAT) {
                (v as? IconView)?.showLabel = false
                (v as? IconView)?.sizeOverride = dp.dockIconSizePx(dock.size)
                hotseat.addCell(v, dock.indexOf(item), 0)
            } else {
                (v as? IconView)?.showLabel = look.labels
                page.addCell(v, item.x, item.y, item.spanX, item.spanY)
            }
        }

        // the search button with the page dots beside it, as Launcher.buildViews places them
        val search = HomeSearchButton(activity, dp, activity.getString(com.oneuiclone.home.R.string.search_hint)).apply {
            folderTint = themedFolderTint ?: FolderIconView.defaultGlassTint
            darkInk = bright
            glass = this@StylePreview.glass
            val spaces = com.oneuiclone.home.model.Layouts
            configure(spaces.list(activity), spaces.activeId(activity), l.pages, 0, prefs.compactSearch, {}, {})
        }
        val indicator = PageIndicator(activity, dp.indicatorSlotPx * 0.7f, dp.indicatorDotPx).apply {
            opacity = 0.8f; count = l.pages; darkDots = bright
            leadingGapPx = dp.dp(6f)
            onLeadingMoved = { x -> search.translationX = x }
            leadingPx = search.pillWidth.toFloat()
            setPage(0, false)
        }
        root.addView(indicator, FrameLayout.LayoutParams(MATCH_PARENT, dp.indicatorRect.height()).apply { topMargin = dp.indicatorRect.top })
        root.addView(search, FrameLayout.LayoutParams(search.pillWidth, search.touchHeight).apply {
            topMargin = dp.indicatorRect.top + (dp.indicatorRect.height() - search.touchHeight) / 2
        })
        if (Prefs(activity).hideSearchRow) { indicator.visibility = View.INVISIBLE; search.visibility = View.INVISIBLE }

        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, width, height)
        return root
    }

    /** Whether Home's wallpaper is light enough for dark labels and dots. */
    private fun bright(l: Loaded) = l.homeColors != null && (l.homeColors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0

    private fun drawHome(l: Loaded, dp: DeviceProfile, look: Look, made: Map<AppKey, Pair<Bitmap, Boolean>>, homeWidth: Int, dockWidth: Int): Pair<Bitmap, Bitmap> {
        val root = buildHome(l, dp, look, made, bright(l))
        val wall = l.home ?: gradient(l.homeColors)
        val screenW = width.toFloat()
        val home = Bitmap.createBitmap(homeWidth, (homeWidth * height / width.toFloat()).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(home).apply {
            scale(homeWidth / screenW, homeWidth / screenW)
            WallpaperLayer.drawFramed(this, wall)
            root.draw(this)
        }
        return home to drawDock(l, dp, root, dockWidth)
    }

    /** [root] (from [buildHome]) cut to the dock's band, [dockWidth] wide. */
    private fun drawDock(l: Loaded, dp: DeviceProfile, root: View, dockWidth: Int): Bitmap {
        val dock = l.items.filter { it.container == Container.HOTSEAT }
        val wall = l.home ?: gradient(l.homeColors)
        val screenW = width.toFloat()
        // the dock's band, or the first row's (centred on it, as tall) when there's no dock
        val bandH = dp.hotseatRect.height()
        val bandTop = if (dock.isNotEmpty()) dp.hotseatRect.top else dp.workspaceGrid.top + dp.cellHeight / 2 - bandH / 2
        val dockOut = Bitmap.createBitmap(dockWidth, dockHeight(dockWidth), Bitmap.Config.ARGB_8888)
        Canvas(dockOut).apply {
            scale(dockWidth / screenW, dockWidth / screenW)
            translate(0f, -bandTop.toFloat())
            WallpaperLayer.drawFramed(this, wall)
            root.draw(this)
        }
        return dockOut
    }

    /**
     * One tile per look in [looks], [w]×[h]: four of Home's apps (the dock's first) in that look, two by two, on a piece
     * of the wallpaper; each goes to [done] (main thread) as it's made. Glass looks get the wallpaper blurred under
     * their plates, as Home draws it.
     */
    fun themeTiles(looks: List<Look>, w: Int, h: Int, done: (Int, Bitmap) -> Unit) = themeTiles(looks, w, h, false, done)

    /** [themeTiles] on a clear background when [clear] (the Settings hub's Icons tile, which has the wallpaper under it). */
    fun themeTiles(looks: List<Look>, w: Int, h: Int, clear: Boolean, done: (Int, Bitmap) -> Unit) {
        val l = loaded ?: return
        val gen = ++tilesGen
        val users = activity.getSystemService(UserManager::class.java)
        val apps = (l.items.filter { it.container == Container.HOTSEAT }.sortedBy { it.x } +
            l.items.filter { it.container == Container.WORKSPACE }.sortedWith(compareBy({ it.y }, { it.x })))
            .filterIsInstance<HomeItem.App>().map { it.key }
            .plus(l.folders.values.flatten())
            .distinct().filter { it in l.drawables }.take(4)
        val wall = l.home ?: gradient(l.homeColors)
        io.execute {
            // the wallpaper around the middle of the screen, where the icons sit
            val cw = (width * 0.8f).toInt()
            val ch = (cw * h / w.toFloat()).toInt().coerceAtMost(wall.height)
            val sx = (wall.width - cw) / 2
            val sy = ((wall.height - ch) * 0.55f).toInt()
            val patch = Bitmap.createScaledBitmap(Bitmap.createBitmap(wall, sx.coerceAtLeast(0), sy.coerceAtLeast(0),
                cw.coerceAtMost(wall.width), ch), w, h, true)
            // Home's glass (WidgetGlass: the whole wallpaper blurred and graded), placed as the patch is
            val frost = if (looks.none { needsGlass(it) || it.packFallback.needsGlass }) null else try {
                WidgetGlass.blurred(width, height) { WallpaperLayer.drawFramed(it, wall); true }
            } catch (e: Exception) { null }
            val frostPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            if (frost != null) frostPaint.shader = BitmapShader(frost, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(width / frost.width.toFloat(), height / frost.height.toFloat())
                    postTranslate(-sx.coerceAtLeast(0).toFloat(), -sy.coerceAtLeast(0).toFloat())
                    postScale(w / cw.coerceAtMost(wall.width).toFloat(), h / ch.toFloat())
                })
            }
            val plate = Path()
            val night = iconFactory.isNight()
            val size = (h * 0.36f).toInt()
            val gap = size * 0.24f
            val left = (w - size * 2 - gap) / 2f
            val top = (h - size * 2 - gap) / 2f
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            for ((i, look) in looks.withIndex()) {
                if (io.isShutdown || gen != tilesGen) return@execute
                iconFactory.ownColour = look.themeColor
                val out = if (clear) Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) else patch.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(out)
                val shadow = if (look.themed && !look.dark && look.iconPack.isEmpty() && size > 0)
                    com.oneuiclone.home.icons.Neumorph.styleForLook(look.look)?.let {
                        com.oneuiclone.home.icons.Neumorph.OuterShadow(it, look.shape, size)
                    } else null
                for ((j, k) in apps.withIndex()) {
                    val d = l.drawables[k]?.second ?: continue
                    val user = users.getUserForSerialNumber(k.userSerial)
                    val rendered = try {
                        iconFactory.homeIconResult(d, size, night, look.themed, look.themeAll, look.plateAlpha, look.dark,
                            k.component.packageName, look.minimal, look.look, look.mode, look.iconPack, k.component, user, look.packFallback, look.maskUnthemed, look.quiet)
                    } catch (e: Exception) { continue }
                    val x = left + (j % 2) * (size + gap)
                    val y = top + (j / 2) * (size + gap)
                    if (frost != null && (needsGlass(look) || rendered.needsGlass)) {
                        plate.set(com.oneuiclone.home.icons.IconShape.path(size.toFloat(), if (look.look == IconFactory.LOOK_QUIET) look.quiet.shape else look.shape))
                        plate.offset(x, y)
                        c.drawPath(plate, frostPaint)
                    }
                    shadow?.draw(c, x, y)
                    c.drawBitmap(rendered.icon, x, y, paint)
                }
                main.post { if (!io.isShutdown && gen == tilesGen) done(i, out) }
            }
        }
    }

    /** Home's wallpaper as the previews draw it (the colours' gradient for one Launchii can't read), once [load] has run. */
    fun wallpaper(): Bitmap? {
        val l = loaded ?: return null
        return l.home ?: wallGradient?.takeIf { wallGradientFor === l } ?: gradient(l.homeColors).also { wallGradient = it; wallGradientFor = l }
    }
    private var wallGradient: Bitmap? = null
    private var wallGradientFor: Any? = null

    /** Looks whose plates show the blurred wallpaper through them (Frosted, Stencil, Clear Colour), as Home draws them. */
    private fun needsGlass(look: Look) = look.themed && (look.plateAlpha < 1f || look.look in IconFactory.GLASS_LOOKS)

    /** The lock screen: its wallpaper under a large stacked clock and the date. */
    fun renderLock(outWidth: Int): Bitmap? {
        val l = loaded ?: return null
        val out = Bitmap.createBitmap(outWidth, (outWidth * height / width.toFloat()).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val k = outWidth / width.toFloat()
        c.scale(k, k)
        val lockBmp = l.lock ?: gradient(l.lockColors)
        c.drawBitmap(lockBmp, null, android.graphics.Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        val d = activity.resources.displayMetrics.density
        val bright = l.lockColors != null && (l.lockColors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
        val ink = if (bright) 0xFF1B1B1F.toInt() else 0xFFFFFFFF.toInt()
        val shadow = if (bright) 0 else 0x40000000
        val now = java.util.Date()
        val clock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; textAlign = Paint.Align.CENTER; typeface = Fonts.ui(activity, 300)
            textSize = width * 0.36f
            letterSpacing = -0.04f
            if (shadow != 0) setShadowLayer(6f * d, 0f, 0f, shadow)
        }
        val is24 = DateFormat.is24HourFormat(activity)
        val hh = DateFormat.format(if (is24) "HH" else "hh", now).toString()
        val mm = DateFormat.format("mm", now).toString()
        val date = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; textAlign = Paint.Align.CENTER; typeface = Fonts.ui(activity, 500)
            textSize = 17f * d
            if (shadow != 0) setShadowLayer(4f * d, 0f, 0f, shadow)
        }
        val top = insets.top + height * 0.05f
        c.drawText(DateFormat.format("EEE, MMM d", now).toString(), width / 2f, top + date.textSize, date)
        val line = clock.textSize * 0.86f
        c.drawText(hh, width / 2f, top + date.textSize * 2f + line, clock)
        c.drawText(mm, width / 2f, top + date.textSize * 2f + line * 2f, clock)
        return out
    }

    fun destroy() {
        io.shutdownNow()
        glass.destroy()
    }

    /** A widget captured from Home that re-frosts live against [glass]; a soft card where it couldn't be copied. */
    private class ShotView(
        context: android.content.Context,
        private val capture: com.oneuiclone.home.widgets.WidgetManager.WidgetCapture?,
        private val glass: WidgetGlass,
        private val radius: Float,
    ) : View(context) {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { if (capture == null) color = 0x33FFFFFF }
        private val toWindow = Matrix()
        private val drawnAt = Matrix()
        private val moved = android.view.ViewTreeObserver.OnPreDrawListener {
            if (capture?.hasGlass == true) {
                toWindow.reset(); transformMatrixToGlobal(toWindow)
                if (toWindow != drawnAt) invalidate()
            }
            true
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (capture?.hasGlass == true) {
                glass.views.add(this)
                viewTreeObserver.addOnPreDrawListener(moved)
            }
        }

        override fun onDetachedFromWindow() {
            if (capture?.hasGlass == true) {
                viewTreeObserver.removeOnPreDrawListener(moved)
                glass.views.remove(this)
            }
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val cap = capture
            if (cap == null) {
                canvas.drawRoundRect(width * 0.04f, height * 0.04f, width * 0.96f, height * 0.96f, radius, radius, paint)
                return
            }
            val p = cap.pad
            val innerW = (width - 2 * p).coerceAtLeast(1)
            val innerH = (height - 2 * p).coerceAtLeast(1)
            val dx = p.toFloat()
            val dy = (p - cap.lift).toFloat()
            drawnAt.reset(); transformMatrixToGlobal(drawnAt)
            toWindow.set(drawnAt); toWindow.preTranslate(dx, dy)
            canvas.save()
            canvas.translate(dx, dy)
            cap.draw(canvas, innerW, innerH, glass, toWindow)
            canvas.restore()
        }
    }
}

/** A preview, rounded like One UI's, on a placeholder until it's drawn. */
class PreviewCard(context: Context, private val radius: Float, placeholder: Int) : View(context) {
    var bitmap: Bitmap? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = context.resources.displayMetrics.density; color = 0x1F808080
    }
    init {
        setBackgroundColor(placeholder)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        clipToOutline = true
    }
    override fun onDraw(canvas: Canvas) {
        bitmap?.let { canvas.drawBitmap(it, null, Rect(0, 0, width, height), paint) }
        val h = rim.strokeWidth / 2f
        canvas.drawRoundRect(h, h, width - h, height - h, radius, radius, rim)
    }
}
