package com.oneuiclone.home.icons

/**
 * The icon settings kept in statics (IconShape.current / keepSquircle, IconFactory.comicBorder / iconShine /
 * themeColor / themeGlyphDark), as another space has them (0.362). A worker rendering that space's icons ahead of a
 * switch runs inside [with]; while it does, the statics read these on that thread only, so what's on screen keeps
 * the space in use.
 */
data class RenderScope(
    val shape: String,
    val keepSquircle: Boolean,
    val comicBorder: Boolean,
    val iconShine: Boolean,
    val themeColor: Int,
    val themeGlyphDark: Boolean,
    val clearInstagramWhite: Boolean = false,
) {
    companion object {
        internal val local = ThreadLocal<RenderScope?>()

        /** Runs [block] on this thread with [scope]'s settings in the statics (null: the saved ones). */
        fun <T> with(scope: RenderScope?, block: () -> T): T {
            val prev = local.get()
            local.set(scope)
            try { return block() } finally { local.set(prev) }
        }
    }
}
