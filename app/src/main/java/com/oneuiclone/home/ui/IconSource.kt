package com.oneuiclone.home.ui

import android.graphics.Bitmap
import android.graphics.Rect

/** One visible app icon. Several independently animated icons can share a single folder view. */
internal data class IconSource(val view: IconView, val slot: Int = -1) {
    private val folder = if (slot >= 0) view as LargeFolderIconView else null

    val bitmap: Bitmap? get() = if (folder == null) view.icon else folder.apps.getOrNull(slot)?.first

    fun displayedIcon(): Bitmap? = if (folder == null) view.displayedIcon() else folder.slotBitmap(slot)

    fun part(): Rect? = folder?.let { Rect().also { r -> it.slotRect(slot, r) } }

    fun bounds(): Rect = Rect().also { view.iconBoundsOnScreen(it, part()) }

    fun setHidden(hidden: Boolean) {
        if (folder == null) view.iconVisible = !hidden
        else if (hidden) folder.hiddenSlot = slot
        else if (folder.hiddenSlot == slot) folder.hiddenSlot = -1
    }
}
