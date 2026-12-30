package com.oneuiclone.home.ui

/** Driven by the same width progress in either direction, including an interrupted drag. */
internal object SearchPillMotion {
    private fun blend(progress: Float, start: Float, end: Float): Float {
        val t = ((progress - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun space(progress: Float) = 1f - blend(progress, .06f, .42f)
    fun hint(progress: Float, compact: Boolean, afterQuery: Boolean = false) = when {
        compact && afterQuery -> 0f
        compact -> blend(progress, .32f, .60f)
        afterQuery -> 1f - blend(progress, .26f, .62f)
        else -> 1f
    }
    fun query(progress: Float) = blend(progress, .62f, .94f)
}
