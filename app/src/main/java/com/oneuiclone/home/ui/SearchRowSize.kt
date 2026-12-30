package com.oneuiclone.home.ui

/** Measure in dp. Reserve both margins symmetrically so updates and paging never move the search target. */
internal data class SearchRowSize(val search: Float, val space: Float, val compact: Boolean) {
    companion object {
        /** The split pill's contents and height against the 0.397 design (48dp tall, 14dp name); the user's pick. */
        const val SCALE = .9f
        /** Its box is a little narrower still, taken out of the paddings. */
        private const val WIDTH = SCALE * .95f
        /** The chip's side padding: 9dp less what the narrower box takes. */
        const val CHIP_PADDING = 8.2f * SCALE

        // 144dp together (was 48 + 120)
        private const val COMPACT_SEARCH = 41f
        private const val MAX_SPACE = 103f
        private const val MIN_SPACE = 79f

        /** Leave 6dp between controls and at least 4dp at the display edge, even at larger font scales. */
        fun updateLimit(width: Float) = ((width - COMPACT_SEARCH - MIN_SPACE) / 2f - 10f).coerceAtLeast(0f)

        fun fit(width: Float, spaces: Int, labelWidth: Float, updateWidth: Float, dotsWidth: Float,
                compact: Boolean): SearchRowSize {
            if (spaces < 2) return SearchRowSize(labelWidth, 0f, false)
            val room = width - 2 * (8f + maxOf(updateWidth, dotsWidth))
            val labeled = maxOf(105f, labelWidth + 10f) * WIDTH
            val small = compact || room < labeled + 108f * WIDTH
            val search = if (small) COMPACT_SEARCH else labeled
            return SearchRowSize(search, (room - search).coerceIn(MIN_SPACE, MAX_SPACE), small)
        }
    }
}
