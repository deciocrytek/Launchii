package com.oneuiclone.home.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * The last [MAX] wallpapers set through Launchii (0.263, hold menu with recent wallpapers, like the Pixel Launcher):
 * the sharp picture at display size plus a small thumbnail, newest first. Written when [WallpaperActivity] sets one
 * on Home (Photos' Set as wallpaper, Wallpaper and style › Change wallpapers); not by Blur wallpaper or the live
 * wallpaper switch, which re-set the same picture, nor by lock-screen-only sets. Picking an older one puts it back on
 * the screens it was first set on and moves it to the front; the same picture again never makes a second entry.
 *
 * Spaces (0.362): a space with Own wallpaper on keeps its own list (owner "L<id>", see Layouts.Layout.wallpaperOwner);
 * the others share the first one (owner ""). Switching to a space whose owner differs puts that owner's newest entry
 * back on Home ([applyOwner]), from files written ahead of time ([prepare]) so it's quick. Picture files are shared
 * by the lists and deleted only when no list holds them.
 */
object WallpaperHistory {
    const val MAX = 4
    private const val DIR = "wallpaper_history"
    private const val PREFS = "wallpaper_history"
    private const val KEY = "entries"
    /** The fingerprint of the picture Launchii last put on Home (any owner's), so a switch knows whether to change it. */
    private const val KEY_SHOWN = "shown"
    private const val READY_DIR = "ready"
    private const val THUMB_W = 270

    /**
     * [file] and [thumb] are names in [DIR]; [which] is WallpaperManager's FLAG_SYSTEM / FLAG_LOCK as first set;
     * [accent] is the last observed Android `system_accent1_400` while this wallpaper was active (0 if unknown).
     */
    class Entry(val file: String, val thumb: String, val which: Int, val hash: String, val accent: Int = 0)

    /** Thumbnail + precomputed glass & wallpaper colours for [HomeMenu] tiles. */
    class LoadedTile(
        val entry: Entry,
        val thumb: Bitmap?,
        val glass: Bitmap?,
        val crystal: Bitmap?,
        val bright: Boolean,
        val accent: Int,
    )

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "wallpaper-history").apply { priority = Thread.NORM_PRIORITY - 1 } }
    /** Separate low-priority worker for background Space warm-up so interactive Space switches never queue behind it. */
    private val prepIo = Executors.newSingleThreadExecutor { r -> Thread(r, "wallpaper-prep").apply { priority = Thread.NORM_PRIORITY - 2 } }
    private val main = Handler(Looper.getMainLooper())
    /** Lock-free in-memory cache of parsed history lists per owner so main-thread lookups never block on disk/fsync. */
    private val entriesCache = java.util.concurrent.ConcurrentHashMap<String, List<Entry>>()
    @Volatile private var shownCache: String? = null
    @Volatile private var shownLoaded = false
    private val thumbs = android.util.LruCache<String, Bitmap>(MAX + 2)
    /** Cached (standard, crystal) blurred glass bitmaps per thumbnail key + screen size. */
    private val glasses = android.util.LruCache<String, Pair<Bitmap, Bitmap>>(MAX + 2)
    /** Cached (bright, estimatedAccent) from WallpaperColors.fromBitmap per thumbnail key. */
    private val colorInfo = android.util.LruCache<String, Pair<Boolean, Int>>(MAX + 2)

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    /** The history the space in use shows ("" = the shared one). */
    fun owner(context: Context): String = try { com.oneuiclone.home.model.Layouts.active(context).wallpaperOwner } catch (_: Exception) { "" }

    private fun key(owner: String) = if (owner.isEmpty()) KEY else "${KEY}_$owner"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun getShown(context: Context): String? {
        if (shownLoaded) return shownCache
        val v = prefs(context).getString(KEY_SHOWN, null)
        shownCache = v
        shownLoaded = true
        return v
    }

    fun entries(context: Context, owner: String = owner(context)): List<Entry> {
        entriesCache[owner]?.let { return it }
        return synchronized(this) {
            entriesCache[owner]?.let { return@synchronized it }
            val raw = prefs(context).getString(key(owner), null)
            val parsed = if (raw == null) emptyList() else try {
                val a = JSONArray(raw)
                (0 until a.length()).map { a.getJSONObject(it) }.map {
                    Entry(it.getString("f"), it.getString("t"), it.getInt("w"), it.getString("h"), it.optInt("a", 0))
                }.filter { File(dir(context), it.file).exists() }
            } catch (_: Exception) { emptyList() }
            entriesCache[owner] = parsed
            parsed
        }
    }

    /** Whether any owner's list still holds picture [file]. */
    private fun referenced(context: Context, file: String): Boolean = prefs(context).all.any { (k, v) ->
        (k == KEY || k.startsWith("${KEY}_")) && v is String && v.contains("\"$file\"")
    }

    /** Deletes [e]'s files unless another list still holds them. */
    private fun dropFiles(context: Context, e: Entry) {
        if (!referenced(context, e.file)) {
            File(dir(context), e.file).delete(); File(dir(context), e.thumb).delete()
            thumbs.remove(e.thumb); colorInfo.remove(e.thumb)
            readyDir(context).listFiles()?.filter { it.name.startsWith(e.hash) }?.forEach { it.delete() }
        }
    }

    private fun markShown(context: Context, hash: String) {
        shownCache = hash
        shownLoaded = true
        prefs(context).edit().putString(KEY_SHOWN, hash).apply()
    }

    private fun save(context: Context, list: List<Entry>, owner: String = owner(context)) {
        entriesCache[owner] = list.toList()
        val a = JSONArray()
        list.forEach {
            val o = JSONObject().put("f", it.file).put("t", it.thumb).put("w", it.which).put("h", it.hash)
            if (it.accent != 0) o.put("a", it.accent)
            a.put(o)
        }
        prefs(context).edit().putString(key(owner), a.toString()).apply()
    }

    /** Records Android's real `system_accent1_400` on the newest entry while Launchii's own wallpaper copy is active. */
    fun recordCurrentAccent(context: Context, accent: Int) {
        if (accent == 0) return
        val app = context.applicationContext
        io.execute {
            if (!WallpaperLayer.hasOwnCopy(app)) return@execute
            synchronized(this) {
                val owner = owner(app)
                val list = entries(app, owner).toMutableList()
                val first = list.firstOrNull() ?: return@synchronized
                if (first.accent == accent || first.hash != (getShown(app) ?: first.hash)) return@synchronized
                list[0] = Entry(first.file, first.thumb, first.which, first.hash, accent)
                save(app, list, owner)
            }
        }
    }

    /** A fingerprint of the picture: 16×16, 4 bits a channel. Near-identical pictures (a re-encode) match. */
    private fun hash(bmp: Bitmap): String {
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        val s = Bitmap.createScaledBitmap(soft, 16, 16, true)
        val px = IntArray(256); s.getPixels(px, 0, 16, 0, 0, 16, 16)
        val bytes = ByteArray(px.size * 2)
        px.forEachIndexed { i, c ->
            bytes[i * 2] = (((c shr 20) and 0xF) shl 4 or ((c shr 12) and 0xF)).toByte()
            bytes[i * 2 + 1] = ((c shr 4) and 0xF).toByte()
        }
        return java.security.MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /** Background thread: records [bmp] (sharp, display-sized) as just set on [which]. */
    fun add(context: Context, bmp: Bitmap, which: Int) = synchronized(this) {
        if (which and WallpaperManager.FLAG_SYSTEM == 0) return
        val h = hash(bmp)
        val owner = owner(context)
        val list = entries(context, owner).toMutableList()
        val same = list.firstOrNull { it.hash == h }
        if (same != null) {
            list.remove(same)
            list.add(0, Entry(same.file, same.thumb, which, h, same.accent))
        } else {
            val name = "w_${System.currentTimeMillis()}"
            val d = dir(context)
            File(d, "$name.webp").outputStream().use { bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, it) }
            val th = Bitmap.createScaledBitmap(bmp, THUMB_W, (THUMB_W * bmp.height / bmp.width.toFloat()).toInt().coerceAtLeast(1), true)
            File(d, "$name.t.webp").outputStream().use { th.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it) }
            list.add(0, Entry("$name.webp", "$name.t.webp", which, h))
        }
        val dropped = ArrayList<Entry>()
        while (list.size > MAX) dropped += list.removeAt(list.size - 1)
        save(context, list, owner)
        dropped.forEach { dropFiles(context, it) }
        markShown(context, h)
    }

    /**
     * First use: the wallpaper Launchii already set (before history existed) becomes the first entry, so the menu
     * isn't empty. Background thread.
     */
    fun seed(context: Context) {
        if (entries(context).isNotEmpty() || !WallpaperLayer.hasOwnCopy(context)) return
        val sharp = if (WallpaperBlur.isBlurred(context)) File(context.filesDir, WallpaperBlur.SHARP_FILE) else File(context.filesDir, WallpaperLayer.OWN_FILE)
        val bmp = BitmapFactory.decodeFile(sharp.path) ?: return
        add(context, bmp, WallpaperManager.FLAG_SYSTEM)
    }

    /**
     * The entries (seeded on first use), their thumbnails, cached blurred glass pairs (for non-current tiles), and
     * wallpaper colour info (brightness + saved/estimated Material accent), handed to [done] on the main thread.
     */
    /** Cached WallpaperColors.primaryColor per thumbnail name (0 = none), for [newestPrimary]. */
    private val primaries = android.util.LruCache<String, Int>(MAX * 2 + 2)

    /**
     * The most prominent colour (WallpaperColors.primaryColor) of [owner]'s newest wallpaper, from its small
     * thumbnail, or 0 when that owner has none ([onScreen]: or when it isn't what Launchii last put on Home, as when
     * the wallpaper was since set elsewhere). Quick enough for the caller's thread once cached.
     */
    fun newestPrimary(context: Context, owner: String, onScreen: Boolean = false): Int {
        val app = context.applicationContext
        val e = try { entries(app, owner).firstOrNull() } catch (_: Exception) { null } ?: return 0
        if (onScreen && (e.hash != getShown(app) || !WallpaperLayer.hasOwnCopy(app))) return 0
        primaries.get(e.thumb)?.let { return it }
        val c = try {
            val th = thumbs.get(e.thumb)
                ?: BitmapFactory.decodeFile(File(dir(app), e.thumb).path)?.also { thumbs.put(e.thumb, it) }
            th?.let { android.app.WallpaperColors.fromBitmap(it).primaryColor.toArgb() } ?: 0
        } catch (_: Exception) { 0 }
        primaries.put(e.thumb, c)
        return c
    }

    fun loadForMenu(
        context: Context,
        screenW: Int,
        screenH: Int,
        skipFirstGlass: Boolean,
        extraWork: ((List<LoadedTile>) -> Unit)? = null,
        done: (List<LoadedTile>) -> Unit,
    ) {
        val app = context.applicationContext
        io.execute {
            val list = try { seed(app); entries(app) } catch (_: Exception) { emptyList() }
            val out = list.mapIndexed { i, e ->
                val th = thumbs.get(e.thumb)
                    ?: BitmapFactory.decodeFile(File(dir(app), e.thumb).path)?.also { thumbs.put(e.thumb, it) }
                val pair = if (th != null && !(skipFirstGlass && i == 0) && screenW > 0 && screenH > 0) {
                    val gk = "${e.thumb}@${screenW}x$screenH"
                    glasses.get(gk) ?: WidgetGlass.blurredPairFromThumb(th, screenW, screenH)?.also { glasses.put(gk, it) }
                } else null
                val info = if (th != null) {
                    colorInfo.get(e.thumb) ?: try {
                        val wc = android.app.WallpaperColors.fromBitmap(th)
                        val light = (wc.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
                        val est = com.oneuiclone.home.icons.IconFactory.estimateAccent(wc)
                        (light to est).also { colorInfo.put(e.thumb, it) }
                    } catch (_: Exception) { false to 0 }
                } else false to 0
                val accent = if (e.accent != 0) e.accent else info.second
                LoadedTile(e, th, pair?.first, pair?.second, info.first, accent)
            }
            try { extraWork?.invoke(out) } catch (_: Exception) {}
            main.post { done(out) }
        }
    }

    /** The entries (seeded on first use) and their thumbnails, handed to [done] on the main thread. */
    fun load(context: Context, done: (List<Pair<Entry, Bitmap?>>) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val list = try { seed(app); entries(app) } catch (_: Exception) { emptyList() }
            val out = list.map { e ->
                e to (thumbs.get(e.thumb) ?: BitmapFactory.decodeFile(File(dir(app), e.thumb).path)?.also { thumbs.put(e.thumb, it) })
            }
            main.post { done(out) }
        }
    }

    /**
     * Puts [e] back as the wallpaper, on the screens it was set on, blurred at Blur wallpaper's level, in one change
     * (Launchii's live wallpaper crossfades to it). [done] (main thread) gets whether it worked.
     */
    fun pick(context: Context, e: Entry, blurLevel: Float, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val ok = try {
                val bmp = BitmapFactory.decodeFile(File(dir(app), e.file).path) ?: throw IllegalStateException("unreadable")
                LiveWallpaper.setNextCrossfadeStyle(LiveWallpaper.CROSSFADE_MS, standardCurve = false)
                LiveWallpaper.crossfadeNext = true
                WallpaperBlur.setPicture(app, bmp, e.which, blurLevel)
                synchronized(this) {
                    val owner = owner(app)
                    val list = entries(app, owner).toMutableList()
                    list.firstOrNull { it.hash == e.hash }?.let { list.remove(it); list.add(0, it) }
                    save(app, list, owner)
                    markShown(app, e.hash)
                }
                true
            } catch (ex: Exception) {
                android.util.Log.w("OneUiHome", "wallpaper history: pick failed", ex)
                LiveWallpaper.crossfadeNext = false
                false
            }
            main.post { done(ok) }
        }
    }

    // ---- Spaces with their own wallpaper (0.362) ----

    /**
     * Pre-decoded, pre-blurred, GPU-uploaded wallpaper bundle for a Space so switching Spaces crossfades
     * the live wallpaper and frosted glass on frame 1 (0 ms PNG decode, 0 ms boxBlur, 0 ms GPU upload).
     */
    class PreparedSpaceWallpaper(
        val entry: Entry,
        val homeFile: File,
        val small: Bitmap,
        val glassStandard: Bitmap,
        val glassScale: Float,
        val glassCrystal: Bitmap,
        val crystalScale: Float,
        val colors: android.app.WallpaperColors?,
        val liveHardware: Bitmap?,
        val lockHardware: Bitmap?,
    )

    private val warmLock = Any()
    private val warmCache = LinkedHashMap<String, PreparedSpaceWallpaper>()

    private fun warmKey(hash: String, blurLevel: Float, w: Int, h: Int) = "${hash}_${levelTag(blurLevel)}_${w}x$h"

    /** Main thread: returns the in-memory prepared wallpaper for [owner] if warm and valid, or null. */
    fun warmForOwner(context: Context, owner: String, blurLevel: Float, screenW: Int, screenH: Int): PreparedSpaceWallpaper? {
        if (screenW <= 0 || screenH <= 0) return null
        val e = entries(context, owner).firstOrNull() ?: return null
        if (e.hash == getShown(context)) return null
        val key = warmKey(e.hash, blurLevel, screenW, screenH)
        return synchronized(warmLock) {
            warmCache[key]?.takeIf {
                !it.small.isRecycled && !it.glassStandard.isRecycled && !it.glassCrystal.isRecycled &&
                    it.liveHardware?.isRecycled != true && it.lockHardware?.isRecycled != true
            }
        }
    }

    /** Releases pre-warmed Space wallpapers when the system signals background memory pressure. */
    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            synchronized(warmLock) { warmCache.clear() }
        }
    }

    /** Main thread: records [hash] as the shown wallpaper immediately in memory (async disk write) for warm switches. */
    fun markShownNow(context: Context, hash: String) {
        shownCache = hash
        shownLoaded = true
        prefs(context).edit().putString(KEY_SHOWN, hash).apply()
    }

    private fun readyDir(context: Context) = File(dir(context), READY_DIR).apply { mkdirs() }
    private fun levelTag(level: Float) = (level * 1000).toInt().toString()
    private fun sharpReady(context: Context, e: Entry) = File(readyDir(context), "${e.hash}.sharp.png")
    private fun homeReady(context: Context, e: Entry, level: Float) =
        if (level <= 0f) sharpReady(context, e) else File(readyDir(context), "${e.hash}_${levelTag(level)}.home.png")

    /**
     * Background thread: writes [e]'s sharp picture and Home's look of it at [level] as PNGs ready to copy into place,
     * so switching to its space doesn't blur or compress anything. Old levels' files go.
     * Returns `(sharpBmp, homeBmp)` if decoded during this call so [prepareWarm] can reuse them without re-decoding.
     */
    private fun prepare(context: Context, e: Entry, level: Float): Pair<Bitmap?, Bitmap?> {
        val sharp = sharpReady(context, e)
        val home = homeReady(context, e, level)
        if (sharp.exists() && home.exists()) return null to null
        val bmp = BitmapFactory.decodeFile(File(dir(context), e.file).path) ?: return null to null
        fun write(f: File, b: Bitmap) {
            val tmp = File(f.path + ".tmp")
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            tmp.renameTo(f)
        }
        if (!sharp.exists()) write(sharp, bmp)
        val homeBmp = if (!home.exists()) WallpaperBlur.blurredForHome(bmp, level).also { write(home, it) } else null
        readyDir(context).listFiles()?.filter { it.name.startsWith(e.hash + "_") && it.name != home.name }?.forEach { it.delete() }
        return bmp to (homeBmp ?: if (level <= 0f) bmp else null)
    }

    /** Background thread: builds [PreparedSpaceWallpaper] for [e] in [warmCache] if not already warm. */
    private fun prepareWarm(context: Context, e: Entry, level: Float, w: Int, h: Int, decoded: Pair<Bitmap?, Bitmap?>) {
        if (w <= 0 || h <= 0) return
        val key = warmKey(e.hash, level, w, h)
        val already = synchronized(warmLock) { warmCache.containsKey(key) }
        if (already) {
            decoded.second?.takeIf { it !== decoded.first }?.recycle()
            decoded.first?.recycle()
            return
        }
        val homeFile = homeReady(context, e, level)
        val sharpFile = sharpReady(context, e)
        val srcHome = decoded.second ?: BitmapFactory.decodeFile(homeFile.path)
            ?: BitmapFactory.decodeFile(File(dir(context), e.file).path) ?: run {
                decoded.first?.recycle(); return
            }
        val cropped = if (srcHome.width == w && srcHome.height == h) srcHome
            else WallpaperLayer.centerCrop(srcHome, w, h).also { if (srcHome !== decoded.first) srcHome.recycle() }
        val small = Bitmap.createScaledBitmap(cropped, kotlin.math.max(1, w / WallpaperLayer.DOWNSCALE),
            kotlin.math.max(1, h / WallpaperLayer.DOWNSCALE), true)
        val colorThumb = Bitmap.createScaledBitmap(small, kotlin.math.max(1, w / 8), kotlin.math.max(1, h / 8), true)
        val colors = try { android.app.WallpaperColors.fromBitmap(colorThumb) } catch (_: Exception) { null }
        if (colorThumb !== small) colorThumb.recycle()
        val glassPair = WidgetGlass.blurredPair(w, h) { WallpaperLayer.drawFramed(it, cropped, w, h); true }
        val liveHw = cropped.copy(Bitmap.Config.HARDWARE, false)
        if (cropped !== decoded.first) cropped.recycle()
        val lockShared = level > 0f && try {
            WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK) <= 0
        } catch (_: Exception) { false }
        val lockHw = if (lockShared) {
            val sBmp = decoded.first ?: BitmapFactory.decodeFile(sharpFile.path)
            sBmp?.copy(Bitmap.Config.HARDWARE, false).also { sBmp?.recycle() }
        } else {
            decoded.first?.recycle()
            null
        }
        if (glassPair == null) { small.recycle(); return }
        val prepared = PreparedSpaceWallpaper(
            entry = e,
            homeFile = homeFile,
            small = small,
            glassStandard = glassPair.first,
            glassScale = w / glassPair.first.width.toFloat(),
            glassCrystal = glassPair.second,
            crystalScale = w / glassPair.second.width.toFloat(),
            colors = colors,
            liveHardware = liveHw,
            lockHardware = lockHw,
        )
        synchronized(warmLock) { warmCache[key] = prepared }
    }

    /**
     * Background: gets every space's wallpaper ready to switch to ([prepare] + in-memory GPU/glass warm cache),
     * and warms Space switcher thumbnails/inks so switching Spaces is instant.
     */
    fun prepareAll(context: Context, blurLevel: Float, screenW: Int = 0, screenH: Int = 0) {
        val app = context.applicationContext
        prepIo.execute {
            try {
                val spaces = com.oneuiclone.home.model.Layouts.list(app, includeLiveIcons = false)
                val activeId = com.oneuiclone.home.model.Layouts.activeId(app)
                val activeOwner = spaces.firstOrNull { it.id == activeId }?.wallpaperOwner ?: ""
                // Warm Space switcher counts, thumbnails, and wallpaper primary inks off the main thread.
                com.oneuiclone.home.model.Layouts.warmSwitcherCache(app)
                // Warm inactive Spaces' wallpapers first so switching away hits the cache as early as possible.
                val owners = spaces.map { it.wallpaperOwner }.distinct().sortedBy { if (it == activeOwner) 1 else 0 }
                for (o in owners) newestPrimary(app, o)
                if (owners.size < 2) {
                    synchronized(warmLock) { warmCache.clear() }
                    return@execute
                }
                val keepFiles = HashSet<String>()
                val keepWarm = HashSet<String>()
                for (o in owners) entries(app, o).firstOrNull()?.let { e ->
                    val decoded = prepare(app, e, blurLevel)
                    keepFiles += sharpReady(app, e).name; keepFiles += homeReady(app, e, blurLevel).name
                    if (screenW > 0 && screenH > 0) {
                        prepareWarm(app, e, blurLevel, screenW, screenH, decoded)
                        keepWarm += warmKey(e.hash, blurLevel, screenW, screenH)
                    } else {
                        decoded.second?.takeIf { it !== decoded.first }?.recycle()
                        decoded.first?.recycle()
                    }
                }
                synchronized(warmLock) { warmCache.keys.retainAll(keepWarm) }
                // pictures no space shows first any more don't need their ready copies
                readyDir(app).listFiles()?.filter { it.name !in keepFiles && !it.name.endsWith(".tmp") }?.forEach { it.delete() }
            } catch (ex: Exception) { android.util.Log.w("OneUiHome", "wallpaper history: prepare failed", ex) }
        }
    }

    /** Whether Home would show another picture as [owner] than it shows now (its newest entry isn't the one on Home). */
    fun wouldChange(context: Context, owner: String): Boolean {
        val e = entries(context, owner).firstOrNull() ?: return false
        return e.hash != getShown(context)
    }

    /**
     * Puts [owner]'s newest wallpaper on Home (a switch to a space that shows it), crossfading under Launchii's live
     * wallpaper; nothing when it's on already or the list is empty. [skipLiveReload]: caller already swapped the
     * live wallpaper and glass from [warmForOwner], so this only persists the files & prefs quietly in the background.
     */
    fun applyOwner(context: Context, owner: String, blurLevel: Float, skipLiveReload: Boolean = false, done: (Boolean) -> Unit = {}) {
        val app = context.applicationContext
        io.execute {
            val changed = try {
                val e = entries(app, owner).firstOrNull()
                if (e == null || (!skipLiveReload && e.hash == getShown(app))) false else {
                    val live = LiveWallpaper.isActive(app)
                    if (!skipLiveReload) LiveWallpaper.crossfadeNext = live
                    val sharp = sharpReady(app, e)
                    val home = homeReady(app, e, blurLevel)
                    if (sharp.exists() && home.exists()) WallpaperBlur.setPrepared(app, sharp, home, blurLevel, skipLiveReload = skipLiveReload)
                    else {
                        val bmp = BitmapFactory.decodeFile(File(dir(app), e.file).path) ?: throw IllegalStateException("unreadable")
                        WallpaperBlur.setPicture(app, bmp, WallpaperManager.FLAG_SYSTEM, blurLevel)
                    }
                    markShown(app, e.hash)
                    true
                }
            } catch (ex: Exception) {
                android.util.Log.w("OneUiHome", "wallpaper history: space wallpaper failed", ex)
                LiveWallpaper.crossfadeNext = false
                false
            }
            main.post { done(changed) }
        }
    }

    /**
     * A space just got Own wallpaper: its list starts with the picture on Home now (the shared list's newest), so
     * turning it on changes nothing until a new wallpaper is set in that space.
     */
    fun seedOwner(context: Context, owner: String) {
        if (owner.isEmpty()) return
        val app = context.applicationContext
        io.execute {
            synchronized(this) {
                if (entries(app, owner).isNotEmpty()) return@synchronized
                try { seed(app) } catch (_: Exception) {}
                val shown = prefs(app).getString(KEY_SHOWN, null)
                val all = prefs(app).all.keys.filter { it == KEY || it.startsWith("${KEY}_") }.flatMap { k ->
                    entries(app, if (k == KEY) "" else k.removePrefix("${KEY}_"))
                }
                val first = all.firstOrNull { it.hash == shown } ?: entries(app, "").firstOrNull() ?: return@synchronized
                save(app, listOf(Entry(first.file, first.thumb, WallpaperManager.FLAG_SYSTEM, first.hash, first.accent)), owner)
                // (from before 0.362 nothing recorded which picture is on Home: the one it starts with is)
                if (shown == null) markShown(app, first.hash)
            }
        }
    }

    /** A space was deleted: its list goes, and the pictures only it held. */
    fun dropOwner(context: Context, owner: String) {
        if (owner.isEmpty()) return
        val app = context.applicationContext
        io.execute {
            synchronized(this) {
                val list = entries(app, owner)
                entriesCache.remove(owner)
                prefs(app).edit().remove(key(owner)).apply()
                list.forEach { dropFiles(app, it) }
            }
        }
    }
}
