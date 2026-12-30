package com.oneuiclone.home.model

import android.content.Context
import android.content.Intent
import android.provider.Telephony
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class Container { WORKSPACE, HOTSEAT, FOLDER }

sealed class HomeItem {
    companion object {
        /**
         * Grid cells per whole space each way on the Home in use: 1, or 2 with Allow subdivisions (0.352), where the
         * grid is twice as fine and an app or folder spans 2×2 of its cells, so it keeps its size and can sit half a
         * space over. Widgets keep their own spans in those cells.
         */
        @Volatile var unit = 1
    }

    abstract val id: Long
    abstract var container: Container
    abstract var screen: Int
    abstract var x: Int
    abstract var y: Int
    open val spanX: Int get() = 1
    open val spanY: Int get() = 1

    data class App(
        override val id: Long,
        val key: AppKey,
        override var container: Container,
        override var screen: Int,
        override var x: Int,
        override var y: Int,
        var folderId: Long = -1,
        var rank: Int = 0,
    ) : HomeItem() {
        override val spanX: Int get() = unit
        override val spanY: Int get() = unit
    }

    data class Widget(
        override val id: Long,
        var appWidgetId: Int,
        val provider: android.content.ComponentName,
        override var container: Container,
        override var screen: Int,
        override var x: Int,
        override var y: Int,
        var sx: Int,
        var sy: Int,
        val profileSerial: Long = -1,
    ) : HomeItem() {
        override val spanX: Int get() = sx
        override val spanY: Int get() = sy
    }

    data class Folder(
        override val id: Long,
        var title: String,
        override var container: Container,
        override var screen: Int,
        override var x: Int,
        override var y: Int,
        /** 0 = default glass, otherwise ARGB. */
        var color: Int = 0,
        var large: Boolean = false,
    ) : HomeItem() {
        override val spanX: Int get() = if (large) 2 * unit else unit
        override val spanY: Int get() = if (large) 2 * unit else unit
    }
}

/** Workspace items + JSON persistence, and the first run's default layout ([createDefault]). */
class WorkspaceModel(private val context: Context, private val repo: AppRepository, val layoutId: Int = 0) {

    private val file = Layouts.file(context, layoutId)
    val items = ArrayList<HomeItem>()
    var pageCount = 1
    private var nextId = 1L
    /** The grid the items' coordinates are in, as last saved: [HomeItem.unit] and whether the dock was hidden (see [adapt]). */
    var unit = 1; private set
    var dockHidden = false; private set

    private var gridCols = 0
    private var gridRows = 0

    fun newId() = nextId++

    /** A restore can bring back an id above the counter from an older full-layout restore. */
    fun applyRewind(layout: RewindLayout) {
        items.clear()
        items.addAll(layout.items)
        pageCount = layout.pages
        nextId = maxOf(nextId, (items.maxOfOrNull { it.id } ?: 0) + 1)
        save()
    }

    fun currentLayout() = RewindLayout(items.map { it.detached() }, pageCount)

    fun appsInFolder(folderId: Long): List<HomeItem.App> =
        items.filterIsInstance<HomeItem.App>().filter { it.container == Container.FOLDER && it.folderId == folderId }.sortedBy { it.rank }

    /** One UI: a folder left with a single app is replaced by that app; an empty folder disappears. Returns true if dissolved. */
    fun dissolveFolderIfNeeded(folderId: Long): Boolean = dissolveFolderIfNeeded(items, folderId)

    /** Removes a folder and only the apps still inside it (never apps already moved out to Home or the dock). */
    fun removeFolder(folderId: Long) = removeFolder(items, folderId)

    /** Apps you can see or reach from Home page 1: its icons, the dock, and the folders on either. */
    fun firstPageApps(): Set<AppKey> {
        fun onFirst(it: HomeItem) = it.container == Container.HOTSEAT || (it.container == Container.WORKSPACE && it.screen == 0)
        val folders = items.filter { it is HomeItem.Folder && onFirst(it) }.map { it.id }.toSet()
        return items.filterIsInstance<HomeItem.App>()
            .filter { onFirst(it) || (it.container == Container.FOLDER && it.folderId in folders) }
            .map { it.key }.toSet()
    }

    /**
     * First free [sx]×[sy] area on [screen], scanning rows top-down. With a finer grid ([HomeItem.unit] 2) whole spaces
     * are tried first ([step]), then half ones.
     */
    fun findSpace(screen: Int, sx: Int, sy: Int, cols: Int, rows: Int, step: Int = HomeItem.unit): Pair<Int, Int>? {
        if (step > 1) {
            for (y in 0..rows - sy step step) for (x in 0..cols - sx step step) if (!isOccupied(screen, x, y, sx, sy)) return x to y
        }
        for (y in 0..rows - sy) for (x in 0..cols - sx) if (!isOccupied(screen, x, y, sx, sy)) return x to y
        return null
    }

    /** [isOccupied] for a placement the user chose (a drop, a resize, an undo): items may sit half a space apart. */
    fun isBlocked(screen: Int, x: Int, y: Int, sx: Int, sy: Int, loose: Boolean, ignore: HomeItem? = null): Boolean =
        items.any { it !== ignore && it.container == Container.WORKSPACE && it.screen == screen && blocks(x, y, sx, sy, loose, it) }

    fun isOccupied(screen: Int, x: Int, y: Int, sx: Int = 1, sy: Int = 1, ignore: HomeItem? = null): Boolean =
        items.any {
            it !== ignore && it.container == Container.WORKSPACE && it.screen == screen &&
                x < it.x + it.spanX && x + sx > it.x && y < it.y + it.spanY && y + sy > it.y
        }

    /**
     * Whether [items] came from disk (or a snapshot, or [createDefault]). Until then they're just the empty list a new
     * model starts with, and [save] would write that over the real layout: a cold start's few seconds before the app
     * list arrives were enough for any save (a new page, a widget) to leave Home blank for good.
     */
    var ready = false
        private set

    /** Snapshots of earlier layouts (newest first), see [save] and [restore]. */
    private val snapDir = Layouts.snapDir(context, layoutId)
    /** Item count of the file on disk, to notice a save that drops most of the layout. Written by [writer]. */
    @Volatile private var savedCount = -1

    /**
     * Reads the layout. A file that won't parse is kept aside (never overwritten by a default) and the newest snapshot
     * is used instead; so is a snapshot when the file is missing but snapshots exist.
     */
    fun load(): Boolean {
        flush()                                     // an older instance's save still on its way to disk
        if (file.exists()) {
            if (parse(file)) { ready = true; savedCount = items.size; return true }
            val bad = File(context.filesDir, "workspace-broken-${System.currentTimeMillis()}.json")
            try { file.copyTo(bad, overwrite = true); file.delete() } catch (_: Exception) {}
            android.util.Log.w("OneUiHome", "layout: workspace.json unreadable (${bad.length()} bytes), kept as ${bad.name}")
        }
        for (snap in snapshotFiles()) {
            if (parse(snap)) {
                android.util.Log.w("OneUiHome", "layout: restored from snapshot ${snap.name} (${items.size} items)")
                ready = true; savedCount = -1      // written back on the next save
                return true
            }
        }
        items.clear()
        return false
    }

    private fun parse(f: File): Boolean = try {
        val root = JSONObject(f.readText())
        val list = ArrayList<HomeItem>()
        val arr = root.getJSONArray("items")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val c = Container.valueOf(o.getString("c"))
            when (o.getString("t")) {
                "app" -> AppKey.parse(o.getString("k"))?.let {
                    val fId = if (c == Container.FOLDER) o.optLong("f", -1) else -1L
                    val r = if (c == Container.FOLDER) o.optInt("r", 0) else 0
                    list += HomeItem.App(o.getLong("id"), it, c, o.getInt("s"), o.getInt("x"), o.getInt("y"), fId, r)
                }
                "widget" -> android.content.ComponentName.unflattenFromString(o.getString("p"))?.let {
                    list += HomeItem.Widget(o.getLong("id"), o.getInt("wid"), it, c, o.getInt("s"), o.getInt("x"), o.getInt("y"),
                        o.getInt("sx"), o.getInt("sy"), o.optLong("profile", -1))
                }
                "folder" -> list += HomeItem.Folder(o.getLong("id"), o.getString("title"), c, o.getInt("s"),
                    o.getInt("x"), o.getInt("y"), o.optInt("color", 0), o.optBoolean("large", false))
            }
        }
        gridCols = root.optInt("gridCols")
        gridRows = root.optInt("gridRows")
        pageCount = root.optInt("pages", 1)
        unit = root.optInt("unit", 1).coerceIn(1, 2)
        dockHidden = root.optBoolean("dock", false)
        nextId = maxOf(root.optLong("nextId", 1), (list.maxOfOrNull { it.id } ?: 0) + 1)
        items.clear()
        items.addAll(list)
        true
    } catch (e: Exception) {
        android.util.Log.w("OneUiHome", "layout: can't read ${f.name}: $e")
        false
    }

    fun save() {
        if (!ready) {
            android.util.Log.w("OneUiHome", "layout: save before load refused (${items.size} items)", Throwable())
            return
        }
        if (!Layouts.exists(context, layoutId)) {
            android.util.Log.w("OneUiHome", "layout: L$layoutId was deleted, not saved")
            return
        }
        val arr = JSONArray()
        for (it in items) {
            val o = JSONObject().put("id", it.id).put("c", it.container.name).put("s", it.screen).put("x", it.x).put("y", it.y)
            when (it) {
                is HomeItem.App -> o.put("t", "app").put("k", it.key.flatten()).put("f", it.folderId).put("r", it.rank)
                is HomeItem.Folder -> o.put("t", "folder").put("title", it.title).put("color", it.color).put("large", it.large)
                is HomeItem.Widget -> o.put("t", "widget").put("wid", it.appWidgetId).put("p", it.provider.flattenToString())
                    .put("sx", it.sx).put("sy", it.sy).put("profile", it.profileSerial)
            }
            arr.put(o)
        }
        val root = JSONObject().put("pages", pageCount).put("nextId", nextId).put("unit", unit).put("dock", dockHidden).put("items", arr)
            .put("gridCols", gridCols).put("gridRows", gridRows)
        // The JSON is made here (a consistent copy of items); the disk work (fsync, rename, snapshot) used to
        // stall the frame a drop's animation starts on, so it goes to one writer thread, in order.
        Layouts.invalidateCounts(layoutId)
        val bytes = root.toString().toByteArray()
        val count = items.size
        writer.execute { write(bytes, count) }
    }

    private fun write(bytes: ByteArray, count: Int) {
        if (file.exists() && runCatching { file.readBytes().contentEquals(bytes) }.getOrDefault(false)) return
        snapshotBefore(count)
        val tmp = File(file.path + ".tmp")
        try {
            java.io.FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()                           // a rename that lands before the data would leave an empty file
            }
            if (!tmp.renameTo(file)) android.util.Log.w("OneUiHome", "layout: rename failed")
            savedCount = count
        } catch (e: Exception) {
            android.util.Log.w("OneUiHome", "layout: save failed: $e")
        }
    }

    /** Save the previous distinct revision on the same queue as writes, including rapid consecutive removals. */
    private fun snapshotBefore(newCount: Int) {
        if (!file.exists() || file.length() == 0L) return
        try {
            snapDir.mkdirs()
            val now = System.currentTimeMillis()
            var stamp = now
            while (File(snapDir, "workspace-$stamp.json").exists()) stamp++
            val tmp = File(snapDir, "pending.tmp")
            file.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(File(snapDir, "workspace-$stamp.json"))) return
            if (savedCount >= 4 && newCount * 2 < savedCount)
                android.util.Log.w("OneUiHome", "layout: $savedCount → $newCount items, snapshot kept", Throwable())
            snapshotFiles().drop(MAX_SNAPSHOTS).forEach { it.delete() }
        } catch (e: Exception) {
            android.util.Log.w("OneUiHome", "layout: snapshot failed: $e")
        }
    }

    /** Read after earlier writes, without parsing an old layout into the live model or changing its grid. */
    fun readHistory(done: (List<RewindFrame>) -> Unit) {
        writer.execute {
            val result = snapshotFiles().mapNotNull { f ->
                val old = WorkspaceModel(context, repo, layoutId)
                if (!old.parse(f) || old.pageCount < 1 || old.items.distinctBy { it.id }.size != old.items.size)
                    return@mapNotNull null
                RewindFrame(f.nameWithoutExtension.removePrefix("workspace-").toLongOrNull() ?: f.lastModified(),
                    old.items, old.pageCount, old.unit, old.gridCols, old.gridRows, old.dockHidden)
            }
            android.os.Handler(context.mainLooper).post { done(result) }
        }
    }

    private fun snapshotFiles(): List<File> =
        snapDir.listFiles { f -> f.name.startsWith("workspace-") && f.name.endsWith(".json") }
            ?.sortedByDescending { it.name.removePrefix("workspace-").removeSuffix(".json").toLongOrNull() ?: 0 }
            .orEmpty()

    /** A saved earlier layout of space [layoutId], for Settings › Restore Home screen layout. */
    class Snapshot(val layoutId: Int, val file: File, val time: Long, val apps: Int, val folders: Int, val widgets: Int)

    fun snapshots(): List<Snapshot> = flush().let { snapshotFiles() }.mapNotNull { f ->
        try {
            val arr = JSONObject(f.readText()).getJSONArray("items")
            var apps = 0; var folders = 0; var widgets = 0
            for (i in 0 until arr.length()) when (arr.getJSONObject(i).optString("t")) {
                "app" -> apps++; "folder" -> folders++; "widget" -> widgets++
            }
            Snapshot(layoutId, f, f.name.removePrefix("workspace-").removeSuffix(".json").toLongOrNull() ?: f.lastModified(), apps, folders, widgets)
        } catch (_: Exception) { null }
    }

    /** Replaces the layout with [snap]'s (the current one is snapshotted first, so a restore can be undone). */
    fun restore(snap: Snapshot): Boolean {
        if (snap.layoutId != layoutId) return false
        flush()
        val keep = ArrayList(items); val keepPages = pageCount; val keepNext = nextId
        if (!parse(snap.file)) { items.clear(); items.addAll(keep); pageCount = keepPages; nextId = keepNext; return false }
        ready = true
        nextId = maxOf(nextId, keepNext)
        savedCount = -1
        save()
        return true
    }

    /**
     * Brings the items to the grid the layout now has (0.352), saving if anything moved:
     *  - Allow subdivisions turned on: every coordinate and widget span doubles (same places, twice as fine a grid);
     *    turned off: they halve, and anything left sitting half a space over (or on something) moves to a free spot.
     *  - Hide dock turned on: the dock's apps go into the bottom row of the first page (the row the dock gave up);
     *    turned off: apps and folders in that row of page 1 go back into the dock.
     * [cols] × [rows] is the whole grid in its own cells (already doubled for halves). Call with [HomeItem.unit] already
     * set to [newUnit]. Items that end up outside the grid are left for the caller's reflow.
     */
    fun adapt(newUnit: Int, newDockHidden: Boolean, cols: Int, rows: Int): Boolean {
        if (!ready) return false
        var changed = false
        gridCols = cols
        gridRows = rows
        if (newUnit != unit) {
            val f = newUnit.toFloat() / unit
            val ws = items.filter { it.container == Container.WORKSPACE }
            for (it in ws) {
                if (f > 1f) { it.x *= 2; it.y *= 2; if (it is HomeItem.Widget) { it.sx *= 2; it.sy *= 2 } }
                else { it.x /= 2; it.y /= 2; if (it is HomeItem.Widget) { it.sx = (it.sx + 1) / 2; it.sy = (it.sy + 1) / 2 } }
            }
            unit = newUnit
            if (f < 1f) {
                // halving can stack two items in one space: the later ones find room (a page or two on at most;
                // anything that still won't fit is left past the grid for the caller's reflow)
                val placed = ArrayList<HomeItem>()
                for (it in ws.sortedWith(compareBy({ it.screen }, { it.y }, { it.x }))) {
                    if (it is HomeItem.Widget) { it.sx = it.sx.coerceIn(1, cols); it.sy = it.sy.coerceIn(1, rows) }
                    val clash = placed.any { o -> o.screen == it.screen && it.x < o.x + o.spanX && it.x + it.spanX > o.x && it.y < o.y + o.spanY && it.y + it.spanY > o.y }
                    if (clash) {
                        var page = it.screen
                        var pos: Pair<Int, Int>? = null
                        val last = pageCount + 2
                        while (pos == null && page <= last) {
                            pos = freeAmong(placed, page, it.spanX, it.spanY, cols, rows)
                            if (pos == null) page++
                        }
                        if (pos != null) {
                            if (page >= pageCount) pageCount = page + 1
                            it.screen = page; it.x = pos.first; it.y = pos.second
                        } else { it.x = cols; it.y = rows }
                    }
                    placed += it
                }
            }
            changed = true
        }
        if (newDockHidden != dockHidden) {
            val u = HomeItem.unit
            if (newDockHidden) {
                // the dock's apps into the new bottom row, left to right; any that don't fit find room
                val dock = items.filter { it.container == Container.HOTSEAT }.sortedBy { it.x }
                val y = rows - u
                var x = 0
                for (it in dock) {
                    it.container = Container.WORKSPACE; it.screen = 0
                    while (x + u <= cols && isOccupied(0, x, y, u, u, it)) x += u
                    if (x + u <= cols) { it.x = x; it.y = y; x += u }
                    else { val pos = findSpace(0, u, u, cols, rows); if (pos != null) { it.x = pos.first; it.y = pos.second } else { it.x = cols; it.y = rows } }
                }
            } else if (items.none { it.container == Container.HOTSEAT }) {
                // the dock is back: page 1's bottom row (now gone) goes back into it, as it came
                val leaving = items.filter { it.container == Container.WORKSPACE && it.screen == 0 && it.y + it.spanY > rows && it !is HomeItem.Widget }
                    .sortedBy { it.x }.take(7)
                leaving.forEachIndexed { i, it -> it.container = Container.HOTSEAT; it.screen = 0; it.x = i; it.y = 0 }
                if (leaving.any { it is HomeItem.Folder && it.large }) leaving.filterIsInstance<HomeItem.Folder>().forEach { it.large = false }
            }
            dockHidden = newDockHidden
            changed = true
        }
        if (changed) save()
        return changed
    }

    /** A layout whose file is missing: an empty Home, ready to be built (never the first-run default). */
    fun startEmpty() {
        ready = true
        items.clear(); pageCount = 1; nextId = 1; unit = 1; dockHidden = false
        save()
    }

    private fun freeAmong(placed: List<HomeItem>, page: Int, sx: Int, sy: Int, cols: Int, rows: Int): Pair<Int, Int>? {
        fun free(x: Int, y: Int) = placed.none { o -> o.screen == page && x < o.x + o.spanX && x + sx > o.x && y < o.y + o.spanY && y + sy > o.y }
        for (y in 0..rows - sy) for (x in 0..cols - sx) if (free(x, y)) return x to y
        return null
    }

    companion object {
        const val MAX_SNAPSHOTS = 30

        /**
         * With Allow subdivisions apps, folders and widgets may share a half-space edge (1 subdivision cell) without
         * blocking or pushing each other.
         */
        @Suppress("UNUSED_PARAMETER")
        fun isLoose(i: HomeItem): Boolean = HomeItem.unit > 1

        /**
         * Whether an [sx]×[sy] item at ([x], [y]) can't go there because of [other]. [loose]: the item being placed may
         * share a half-space edge with another loose item (see [isLoose]); they only clash when overlapping by a whole
         * space ([HomeItem.unit] cells each way, or the smaller item's full span if it is 1 subdivision wide/tall).
         */
        fun blocks(x: Int, y: Int, sx: Int, sy: Int, loose: Boolean, other: HomeItem): Boolean {
            val ox = minOf(x + sx, other.x + other.spanX) - maxOf(x, other.x)
            val oy = minOf(y + sy, other.y + other.spanY) - maxOf(y, other.y)
            if (ox <= 0 || oy <= 0) return false
            if (!loose || !isLoose(other)) return true
            val u = HomeItem.unit
            return ox >= minOf(u, sx, other.spanX) && oy >= minOf(u, sy, other.spanY)
        }

        /** One for the process, so an old instance's write and a new instance's read (activity recreate) stay in order. */
        private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "layout-writer") }

        /** Waits for saves already handed to the writer (bounded: a stuck disk mustn't hang Home). */
        fun flush() {
            try { writer.submit {}.get(3, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) {}
        }

        /** One UI: a folder left with a single app is replaced by that app; an empty folder disappears. Returns true if dissolved. */
        fun dissolveFolderIfNeeded(items: MutableList<HomeItem>, folderId: Long): Boolean {
            val folder = items.firstOrNull { it is HomeItem.Folder && it.id == folderId } as? HomeItem.Folder ?: return false
            val rest = items.filterIsInstance<HomeItem.App>()
                .filter { it.container == Container.FOLDER && it.folderId == folderId }
                .sortedBy { it.rank }
            if (rest.size > 1) {
                rest.forEachIndexed { i, a -> a.rank = i }
                return false
            }
            items.remove(folder)
            rest.firstOrNull()?.let { a ->
                a.container = folder.container
                a.screen = folder.screen
                a.x = folder.x
                a.y = folder.y
                a.folderId = -1
                a.rank = 0
            }
            return true
        }

        /** Removes a folder and only the apps still inside it. */
        fun removeFolder(items: MutableList<HomeItem>, folderId: Long) {
            items.removeAll {
                (it is HomeItem.Folder && it.id == folderId) ||
                    (it is HomeItem.App && it.container == Container.FOLDER && it.folderId == folderId)
            }
        }
    }

    /**
     * Remove entries whose app is really gone: uninstalled, or its profile removed. An app that's only missing from the
     * list for now (being updated, its profile paused or locked, a list read half-way) keeps its spot, unshown until it's
     * back; one whose activity an update renamed moves to the package's new one. Deleting on absence alone emptied Home.
     */
    fun prune() {
        if (repo.apps.isEmpty()) return
        val missing = items.filterIsInstance<HomeItem.App>().filter { repo.get(it.key) == null }
        if (missing.isEmpty()) return
        val dead = ArrayList<HomeItem.App>()
        var moved = false
        for (a in missing) {
            when (val s = repo.whereIs(a.key)) {
                AppRepository.Gone -> dead += a
                is AppRepository.Moved ->
                    if (items.any { it is HomeItem.App && it.key == s.key }) dead += a
                    else { items[items.indexOf(a)] = a.copy(key = s.key); moved = true }
                AppRepository.Away -> Unit
            }
        }
        android.util.Log.i("OneUiHome", "prune: ${missing.size} missing, ${dead.size} gone, moved=$moved")
        if (dead.isEmpty()) { if (moved) save(); return }
        items.removeAll(dead.toSet())
        // dissolve folders that became empty or down to a single app, and compact remaining ranks
        for (f in items.filterIsInstance<HomeItem.Folder>().toList()) {
            dissolveFolderIfNeeded(f.id)
        }
        save()
    }

    // ---------------- default layout ----------------

    private fun resolve(intent: Intent): AppInfo? {
        val ri = context.packageManager.resolveActivity(intent, 0) ?: return null
        val pkg = ri.activityInfo?.packageName ?: return null
        if (pkg == "android") return null
        return repo.findByPackage(pkg)
    }

    /**
     * A widget of the default layout, placed once Home is up (binding it can need the user's consent): the first
     * installed provider from [packages] whose class name contains [classHint], preferring one that's [sx]×[sy].
     */
    class DefaultWidget(val x: Int, val y: Int, val sx: Int, val sy: Int, val packages: List<String>, val classHint: String)

    /** The widgets [createDefault] left for the launcher to add. */
    var defaultWidgets: List<DefaultWidget> = emptyList()
        private set

    /**
     * The layout the app's maker uses (4×6, page 1): widgets on top, folders and apps below. Each spot holds its app
     * only if it's installed (else it stays empty); the dock closes up. Rows count from the bottom on a shorter grid,
     * and anything that no longer fits is left out.
     */
    fun createDefault(cols: Int, rows: Int) {
        ready = true
        gridCols = cols; gridRows = rows
        unit = 1; dockHidden = false
        items.clear()
        nextId = 1
        pageCount = 2
        val used = HashSet<AppKey>()
        fun app(vararg pkgs: String, label: String? = null): AppInfo? =
            (pkgs.firstNotNullOfOrNull { repo.findByPackage(it) }
                ?: label?.let { l -> repo.apps.firstOrNull { it.label.equals(l, ignoreCase = true) } })
                ?.takeIf { it.key !in used }
        val top = rows - 6                                              // the 4×6 layout's row 0 on this grid
        fun fits(x: Int, y: Int, sx: Int = 1, sy: Int = 1) = y + top >= 0 && x + sx <= cols && y + top + sy <= rows

        val dock = listOfNotNull(
            app("com.google.android.dialer") ?: resolve(Intent(Intent.ACTION_DIAL)),
            app("com.google.android.apps.messaging") ?: Telephony.Sms.getDefaultSmsPackage(context)?.let { app(it) },
            app("com.google.android.youtube"),
            app("com.derek.arrudaledger"),
        ).distinctBy { it.key }
        dock.forEachIndexed { i, a -> items += HomeItem.App(newId(), a.key, Container.HOTSEAT, 0, i, 0); used += a.key }

        fun place(a: AppInfo?, x: Int, y: Int) {
            if (a == null || !fits(x, y)) return
            items += HomeItem.App(newId(), a.key, Container.WORKSPACE, 0, x, y + top); used += a.key
        }
        /** A folder of whichever of [apps] are installed: a lone app goes in its spot by itself. */
        fun folder(title: String, x: Int, y: Int, apps: List<() -> AppInfo?>) {
            if (!fits(x, y)) return
            val content = ArrayList<AppInfo>()
            for (find in apps) find()?.let { content += it; used += it.key }
            when (content.size) {
                0 -> return
                1 -> { used -= content[0].key; place(content[0], x, y) }
                else -> {
                    val f = HomeItem.Folder(newId(), title, Container.WORKSPACE, 0, x, y + top)
                    items += f
                    content.forEachIndexed { i, a -> items += HomeItem.App(newId(), a.key, Container.FOLDER, 0, 0, 0, f.id, i) }
                }
            }
        }

        folder("Google", 0, 4, listOf(
            { app("com.google.android.googlequicksearchbox") }, { app("com.google.android.apps.maps") },
            { app("com.google.android.apps.docs") }, { app("com.google.android.calendar") },
            { app("com.google.android.keep") }, { app("com.google.android.gm") }, { app("com.google.android.apps.bard") },
        ))
        folder("Social", 1, 4, listOf(
            { app("com.twitter.android") }, { app("com.instagram.barcelona") }, { app("com.facebook.katana") },
            { app("com.scopely.monopolygo") }, { app("com.zhiliaoapp.musically", "com.ss.android.ugc.trill") },
        ))
        place(app("com.t3tools.t3code", label = "T3 Code"), 2, 4)
        place(app("com.instagram.android"), 3, 4)
        place(app("com.waze"), 0, 5)
        place(app("com.android.chrome"), 1, 5)
        place(app("com.google.android.apps.photos"), 2, 5)
        place(app("com.google.android.apps.youtube.music"), 3, 5)

        defaultWidgets = listOf(
            DefaultWidget(0, 0, 4, 3, listOf("com.google.android.apps.weather", "com.google.android.googlequicksearchbox"), "weather"),
            DefaultWidget(0, 3, 2, 1, listOf("com.google.android.settings.intelligence"), "battery"),
            DefaultWidget(2, 3, 1, 1, listOf(context.packageName), "SplitWidget"),
            DefaultWidget(3, 3, 1, 1, listOf(context.packageName), "MultiBubbleWidget"),
        ).filter { fits(it.x, it.y, it.sx, it.sy) }.map { DefaultWidget(it.x, it.y + top, it.sx, it.sy, it.packages, it.classHint) }

        // Page 2: a few more apps so paging can be exercised.
        repo.apps.filter { it.key !in used }.take(cols * 2).forEachIndexed { i, a ->
            items += HomeItem.App(newId(), a.key, Container.WORKSPACE, 1, i % cols, i / cols)
        }
        save()
    }
}
