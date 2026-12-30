package com.oneuiclone.home.model

import kotlin.math.max

/** A history view and its placement draft never share mutable items with the live Home. */
fun HomeItem.detached(id: Long = this.id): HomeItem = when (this) {
    is HomeItem.App -> copy(id = id)
    is HomeItem.Folder -> copy(id = id)
    is HomeItem.Widget -> copy(id = id)
}

data class RewindLayout(val items: List<HomeItem>, val pages: Int)
data class RewindFrame(val time: Long, val items: List<HomeItem>, val pages: Int, val unit: Int,
                       val cols: Int, val rows: Int, val dockHidden: Boolean)

data class RewindChange(
    val saved: HomeItem,
    val target: HomeItem,
    val current: HomeItem?,
    val children: List<HomeItem.App>,
    val parent: HomeItem.Folder? = null,
)

/** Compare identities across the entire Space, so paging an icon doesn't make it look deleted. */
class Rewind(val before: RewindLayout, val cols: Int, val rows: Int, val dockHidden: Boolean) {
    private val live = before.items.associateBy { it.id }
    private val unit = HomeItem.unit

    fun changes(frame: RewindFrame, page: Int): List<RewindChange> {
        val children = frame.items.filterIsInstance<HomeItem.App>().filter { it.container == Container.FOLDER }
            .groupBy { it.folderId }
        val result = mutableListOf<RewindChange>()
        for (saved in frame.items) {
            if (saved.container == Container.FOLDER || (saved.container == Container.WORKSPACE && saved.screen != page)) continue
            val current = live[saved.id]?.takeIf { sameItem(it, saved) }
            val inside = children[saved.id].orEmpty().sortedBy { it.rank }
            if (current is HomeItem.Folder) {
                for (app in inside) {
                    if (live[app.id]?.let { sameItem(it, app) } == true) continue
                    result += RewindChange(app, app.copy(), null, emptyList(), current)
                }
            }
            // An app deliberately filed since the snapshot stays inside its current folder.
            if (current?.container == Container.FOLDER) continue
            val target = saved.detached()
            if (target.container == Container.WORKSPACE) {
                target.x = target.x * unit / frame.unit
                target.y = target.y * unit / frame.unit
                if (target is HomeItem.Widget) {
                    target.sx = ((target.sx * unit + frame.unit - 1) / frame.unit).coerceIn(1, cols)
                    target.sy = ((target.sy * unit + frame.unit - 1) / frame.unit).coerceIn(1, rows)
                }
            }
            if (current != null) {
                // Return only the position. Keep today's name, folder membership, widget binding and size.
                if (current.container == target.container && current.x == target.x && current.y == target.y &&
                    (target.container == Container.HOTSEAT || current.screen == target.screen)) continue
                val moved = current.detached().apply {
                    container = target.container; screen = target.screen; x = target.x; y = target.y
                }
                result += RewindChange(saved, moved, current, emptyList())
            } else {
                result += RewindChange(saved, target, null, inside)
            }
        }
        return result.sortedBy { it.current != null }
    }

    private fun sameItem(a: HomeItem, b: HomeItem) = when (a) {
        is HomeItem.App -> b is HomeItem.App && a.key == b.key
        is HomeItem.Widget -> b is HomeItem.Widget && a.provider == b.provider
        is HomeItem.Folder -> b is HomeItem.Folder
    }

    /** Reserve all uncontested cells first. An alternative picked for one item cannot displace another. */
    inner class Draft(chosen: List<RewindChange>) {
        private val moving = chosen.mapNotNull { it.current?.id }.toSet()
        private val placed = before.items.filterNot { it.id in moving }.map { it.detached() }.toMutableList()
        private val used = before.items.mapTo(hashSetOf()) { it.id }
        private var fresh = max(before.items.maxOfOrNull { it.id } ?: 0,
            chosen.maxOfOrNull { it.saved.id } ?: 0) + 1
        val conflicts = ArrayDeque<HomeItem>()
        val restored = mutableListOf<HomeItem>()
        val widgets = mutableListOf<HomeItem.Widget>()
        var pages = before.pages
            private set
        val items: List<HomeItem> get() = placed

        private fun availableId(wanted: Long): Long {
            if (used.add(wanted)) return wanted
            while (!used.add(fresh)) fresh++
            return fresh++
        }

        init {
            for (change in chosen) {
                val item = change.target.detached(if (change.current == null) availableId(change.target.id) else change.target.id)
                restored += item
                if (item is HomeItem.Widget && change.current == null) widgets += item
                if (item is HomeItem.Folder) {
                    change.children.forEachIndexed { index, child ->
                        placed += child.copy(id = availableId(child.id), folderId = item.id, rank = index)
                    }
                }
                when (item.container) {
                    Container.FOLDER -> {
                        val app = item as HomeItem.App
                        val siblings = placed.filterIsInstance<HomeItem.App>().filter { it.folderId == app.folderId }
                        app.rank = app.rank.coerceIn(0, siblings.size)
                        siblings.filter { it.rank >= app.rank }.forEach { it.rank++ }
                        placed += app
                    }
                    Container.HOTSEAT -> {
                        val dock = placed.filter { it.container == Container.HOTSEAT }
                        if (!dockHidden && dock.size < 7 && dock.none { it.x == item.x } && item.spanX == unit) {
                            item.x = dock.size
                            placed += item
                        } else conflicts += item
                    }
                    Container.WORKSPACE -> {
                        if (canPlace(item, item.screen, item.x, item.y)) placed += item else conflicts += item
                    }
                }
            }
        }

        fun canPlace(item: HomeItem, page: Int, x: Int, y: Int): Boolean {
            if (page !in 0 until pages || x !in 0..cols - item.spanX || y !in 0..rows - item.spanY) return false
            return placed.none { it.container == Container.WORKSPACE && it.screen == page &&
                x < it.x + it.spanX && it.x < x + item.spanX && y < it.y + it.spanY && it.y < y + item.spanY }
        }

        fun choose(page: Int, x: Int, y: Int): Boolean {
            val item = conflicts.firstOrNull() ?: return false
            val newPage = page == pages
            if (newPage) pages++
            if (!canPlace(item, page, x, y)) {
                if (newPage) pages--
                return false
            }
            conflicts.removeFirst()
            item.container = Container.WORKSPACE
            item.screen = page; item.x = x; item.y = y
            placed += item
            return true
        }

        fun finish(): RewindLayout {
            check(conflicts.isEmpty())
            placed.filter { it.container == Container.HOTSEAT }.sortedBy { it.x }.forEachIndexed { i, item -> item.x = i }
            return RewindLayout(placed, pages)
        }
    }
}
