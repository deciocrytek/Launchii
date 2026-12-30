package com.oneuiclone.home.device

import android.graphics.Rect
import kotlin.math.roundToInt

/**
 * Phone layout derived from One UI Home fractions (spec §1.1 / §15). All fractions are of the full
 * window size, exactly as PhoneCellLayoutInfo uses them.
 */
class DeviceProfile(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val insets: Rect,
    /** The layout's grid in whole spaces (Settings › Layout › Grid); see [homeCols] / [homeRows] for the cells Home uses. */
    wholeCols: Int = 4,
    wholeRows: Int = 6,
    val appsCols: Int = 4,
    val appsRows: Int = 6,
    val iconScale: Float = 1f,
    /** Layout options (0.352): the dock's row goes to apps; the search bar and page dots go (their room too, only with the dock hidden). */
    val dockHidden: Boolean = false,
    val searchHidden: Boolean = false,
    /** Allow subdivisions: 2 grid cells per space each way (apps keep their size, they can sit half a space over). */
    val unit: Int = 1,
    val spacePill: Boolean = false,
    reserveHomeLabel: Boolean = true,
) {
    /** Whole spaces across and down on Home, the hidden dock's (and search bar's) rows included. */
    val wholeCols = wholeCols
    val wholeRows = wholeRows + com.oneuiclone.home.model.Layouts.extraRows(dockHidden, searchHidden)
    /** Home's grid in its own cells: whole spaces, or half ones with [unit] 2. Everything in the model counts these. */
    val homeCols = this.wholeCols * unit
    val homeRows = this.wholeRows * unit

    fun dp(v: Float) = v * density
    fun dpi(v: Float) = (v * density).roundToInt()

    // ---- workspace (home) ----
    val pageTopPadding = (heightPx * 0.057f).roundToInt()          // page_top_padding_height_ratio
    /**
     * page_bottom_padding_height_ratio, plus the navigation bar inset: Samsung's ratios are of the area above
     * its own gesture hint, so on a Pixel the dock would otherwise sit right on the gesture handle.
     */
    val pageBottomPadding = (heightPx * 0.007f).roundToInt() + insets.bottom
    val indicatorAreaHeight = maxOf((heightPx * 0.041f).roundToInt(), if (spacePill && !searchHidden) dpi(48f) else 0)     // indicator_area_height_ratio
    val hotseatHeight = (heightPx * 0.124f).roundToInt()           // hotseat_bar_height_ratio
    val pageSidePadding = (widthPx * 0.038f).roundToInt()          // page_left/right_padding_width_ratio

    private val dockSpace = if (dockHidden) 0 else hotseatHeight
    /** The search bar's room goes to the grid only when the dock is hidden too; with the dock shown it stays an empty gap. */
    private val searchRoomFreed = searchHidden && dockHidden
    private val searchSpace = if (searchRoomFreed) 0 else indicatorAreaHeight

    val workspaceGrid: Rect = Rect(
        pageSidePadding,
        pageTopPadding,
        widthPx - pageSidePadding,
        heightPx - pageBottomPadding - dockSpace - searchSpace,
    )
    /** One grid cell (half a space with [unit] 2). */
    val cellWidth = workspaceGrid.width() / homeCols
    val cellHeight = workspaceGrid.height() / homeRows
    /** One whole space: what an app's icon, label and folder are sized from. */
    val wholeCellWidth = workspaceGrid.width() / this.wholeCols
    val wholeCellHeight = workspaceGrid.height() / this.wholeRows

    /** The page dots and Search row; when its room went to the grid it lies over the grid's bottom edge, unseen. */
    val indicatorRect = if (searchRoomFreed) Rect(0, workspaceGrid.bottom - indicatorAreaHeight, widthPx, workspaceGrid.bottom)
        else Rect(0, workspaceGrid.bottom, widthPx, workspaceGrid.bottom + indicatorAreaHeight)
    /** The dock; with it hidden, an empty strip below the screen (nothing can be dropped there). */
    val hotseatRect = if (dockHidden) Rect((widthPx * 0.036f).roundToInt(), heightPx + hotseatHeight * 4, widthPx - (widthPx * 0.036f).roundToInt(), heightPx + hotseatHeight * 5)
        else Rect(
        (widthPx * 0.036f).roundToInt(),                             // hotseat_page_side_padding_width_ratio
        workspaceGrid.bottom + searchSpace,
        widthPx - (widthPx * 0.036f).roundToInt(),
        workspaceGrid.bottom + searchSpace + hotseatHeight,
    )

    // Leave room for the 13dp line, its gap and a little clearance between rows.
    private val labelRoom = dpi(24f)
    val iconSizePx = homeIconSize(wholeCellWidth, wholeCellHeight, iconScale,
        if (reserveHomeLabel) labelRoom else 0)

    // Match Home unless a denser dock or drawer would clip its icons.
    fun dockIconSizePx(count: Int) = minOf(iconSizePx, hotseatHeight,
        (hotseatRect.width() * 0.924f / count.coerceAtLeast(1)).toInt())

    /** The size app icons are drawn at. */
    val renderIconSizePx = iconSizePx
    val labelTextSizePx = dp(13f)
    val iconLabelGapPx = dp(5.5f)

    // ---- page indicator (page_indicator_dot_size_sw_ratio = slot width) ----
    val indicatorSlotPx = (minOf(widthPx, heightPx) * 0.047f)
    val indicatorDotPx = dp(6f)

    // ---- apps screen ----
    val appsSidePadding = (widthPx * 0.038f).roundToInt()          // apps_page_side_padding_width_ratio
    val searchBarWidth = dpi(244f)                                  // search_bar_width_entry_point_0_to_599
    val searchBarHeight = dpi(52f)                                  // search_bar_wrapper_height
    val searchBarRadius = dp(32f)                                   // search_bar_bg_radius
    val searchBarBottomMargin = (heightPx * 0.022f).roundToInt() + insets.bottom
    val searchBarTop = heightPx - searchBarBottomMargin - searchBarHeight
    val appsIndicatorHeight = (heightPx * 0.044f).roundToInt()     // apps_page_indicator_height_ratio
    val appsGrid = Rect(
        appsSidePadding,
        (heightPx * 0.088f).roundToInt(),
        widthPx - appsSidePadding,
        searchBarTop - appsIndicatorHeight - (heightPx * 0.012f).roundToInt(),
    )
    val appsIndicatorRect = Rect(0, appsGrid.bottom, widthPx, appsGrid.bottom + appsIndicatorHeight)

    fun drawerIconSizePx(labels: Boolean) = minOf(iconSizePx, (appsGrid.width() * 0.924f / appsCols).toInt(),
        (appsGrid.height() / appsRows - if (labels) labelRoom else 0).coerceAtLeast(2))

    // ---- transitions ----
    /** swipe_vertical_transition_y */
    val swipeTransitionY = dp(86f)

    /** Home→Apps progress = drag / 800 px on S26 (FHD+, density 2.8125) ⇒ 284.4 dp. */
    val swipeProgressDistance = dp(284.4f)

    /** One UI Home works in raw px/ms on a 2.8125 density panel; scale its thresholds to this screen. */
    val samsungPxScale = density / 2.8125f

    val cornerRadius = dp(26f)

    /** Inset of a widget inside its cells on every side (WidgetContainer's padding). */
    val widgetPaddingPx = (wholeCellWidth * 0.04f).toInt()
}

// Keep the original 85–100% sizes. Above 100%, use the entire slider to reach
// the largest fit, even when a short row prevents a full 1.4x enlargement.
internal fun homeIconSize(width: Int, height: Int, scale: Float, labelRoom: Int): Int {
    val base = width * 0.66f
    val normal = minOf(base, height * 0.62f)
    val maximum = minOf(base * 1.4f, height * 0.92f, (height - labelRoom).toFloat())
    val size = if (scale <= 1f) minOf(base * scale, normal)
        else normal + (maximum - normal).coerceAtLeast(0f) * ((scale - 1f) / 0.4f).coerceAtMost(1f)
    return (size.roundToInt() + 1) / 2 * 2
}
