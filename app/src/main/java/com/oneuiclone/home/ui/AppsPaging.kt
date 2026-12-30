package com.oneuiclone.home.ui

/**
 * Page and cell placement math for the horizontal paged Apps screen.
 * Keeps alphabetical order left-to-right, top-to-bottom within each [cols]×[rows] page.
 */
internal object AppsPaging {

    data class Slot(val page: Int, val col: Int, val row: Int)

    fun pageCapacity(cols: Int, rows: Int): Int = cols.coerceAtLeast(1) * rows.coerceAtLeast(1)

    fun pageCount(appCount: Int, cols: Int, rows: Int): Int {
        if (appCount <= 0) return 1
        val cap = pageCapacity(cols, rows)
        return (appCount + cap - 1) / cap
    }

    fun position(index: Int, cols: Int, rows: Int): Slot {
        val safeCols = cols.coerceAtLeast(1)
        val cap = pageCapacity(safeCols, rows)
        val safeIndex = index.coerceAtLeast(0)
        val page = safeIndex / cap
        val offset = safeIndex % cap
        return Slot(page = page, col = offset % safeCols, row = offset / safeCols)
    }

    fun clampPage(page: Int, pageCount: Int): Int = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
}
