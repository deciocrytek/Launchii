package com.oneuiclone.home.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

/** Fixed grid of cells; children carry [LayoutParams] with cell coordinates. */
class CellLayout(context: Context, var cols: Int, var rows: Int, private val subdivisions: Boolean = false) : ViewGroup(context) {

    class LayoutParams(var cellX: Int, var cellY: Int, var spanX: Int = 1, var spanY: Int = 1) :
        ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)

    var cellW = 0; private set
    var cellH = 0; private set

    init {
        clipChildren = false
        clipToPadding = false
    }

    // Overlapping subdivision cells still get their full tap area wherever there is no competing item.
    // Let Android deliver the gesture, including long press, swipe interception and cancellation.
    internal var downTarget: View? = null
        private set

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!subdivisions || event.actionMasked != MotionEvent.ACTION_DOWN) return super.dispatchTouchEvent(event)
        downTarget = closestTarget(event.x + scrollX, event.y + scrollY)
        return try { super.dispatchTouchEvent(event) } finally { downTarget = null }
    }

    private fun closestTarget(x: Float, y: Float): View? {
        var best: View? = null
        var bestEdge = Float.POSITIVE_INFINITY
        var bestCenter = Float.POSITIVE_INFINITY
        var bestSmall = false
        val point = FloatArray(2)
        val inverse = android.graphics.Matrix()
        for (i in childCount - 1 downTo 0) {
            val child = getChildAt(i)
            if (child !is IconView && child !is WidgetContainer) continue
            if (child.visibility != VISIBLE || !child.isEnabled || child.alpha <= 0f) continue
            // The press ripple and unlock animation can translate and scale individual items.
            val matrix = child.matrix
            point[0] = x - child.left
            point[1] = y - child.top
            if (!matrix.isIdentity) {
                if (!matrix.invert(inverse)) continue
                inverse.mapPoints(point)
            }
            val lx = point[0]
            val ly = point[1]
            if (lx < 0f || lx >= child.width || ly < 0f || ly >= child.height) continue
            val innerIcon = if (child is IconView) child else (child as WidgetContainer).getChildAt(0) as? IconView
            val small = innerIcon != null && innerIcon !is LargeFolderIconView
            val vl: Float
            val vt: Float
            val vr: Float
            val vb: Float
            if (child is IconView) {
                vl = child.iconLeft().toFloat()
                vt = child.iconTop().toFloat()
                vr = vl + child.iconSizePx()
                vb = if (child is LargeFolderIconView) child.hitBottomPx() else vt + child.iconHeightPx()
            } else if (innerIcon != null) {
                vl = innerIcon.left + innerIcon.iconLeft().toFloat()
                vt = innerIcon.top + innerIcon.iconTop().toFloat()
                vr = vl + innerIcon.iconSizePx()
                vb = vt + innerIcon.iconHeightPx()
            } else {
                val inner = (child as WidgetContainer).getChildAt(0)
                if (inner != null && inner.width > 0 && inner.height > 0) {
                    vl = inner.left.toFloat()
                    vt = inner.top.toFloat()
                    vr = inner.right.toFloat()
                    vb = inner.bottom.toFloat()
                } else {
                    vl = child.paddingLeft.toFloat()
                    vt = (child.paddingTop - child.lift).toFloat()
                    vr = (child.width - child.paddingRight).toFloat()
                    vb = (child.height - child.paddingBottom - child.lift).toFloat()
                }
            }
            val insideVisual = vl < vr && vt < vb && lx >= vl && lx <= vr && ly >= vt && ly <= vb
            val edgeDist = if (insideVisual) 0f else {
                point[0] = if (vl < vr) lx.coerceIn(vl, vr) else lx
                point[1] = if (vt < vb) ly.coerceIn(vt, vb) else ly
                if (!matrix.isIdentity) matrix.mapPoints(point)
                val edx = point[0] + child.left - x
                val edy = point[1] + child.top - y
                edx * edx + edy * edy
            }
            point[0] = if (vl < vr) (vl + vr) / 2f else child.width / 2f
            point[1] = if (vt < vb) (vt + vb) / 2f else child.height / 2f
            if (!matrix.isIdentity) matrix.mapPoints(point)
            val cdx = point[0] + child.left - x
            val cdy = point[1] + child.top - y
            val centerDist = cdx * cdx + cdy * cdy
            val better = when {
                best == null -> true
                edgeDist < bestEdge -> true
                edgeDist > bestEdge -> false
                edgeDist == 0f -> small && bestSmall && centerDist < bestCenter
                else -> centerDist < bestCenter
            }
            if (better) {
                best = child
                bestEdge = edgeDist
                bestCenter = centerDist
                bestSmall = small
            }
        }
        return best
    }

    fun addCell(v: View, x: Int, y: Int, sx: Int = 1, sy: Int = 1) {
        addView(v, LayoutParams(x, y, sx, sy))
    }

    /** Cell under a point in this view's coordinates. */
    fun cellAt(px: Float, py: Float, out: IntArray) {
        out[0] = ((px - paddingLeft) / cellW.coerceAtLeast(1)).toInt().coerceIn(0, cols - 1)
        out[1] = ((py - paddingTop) / cellH.coerceAtLeast(1)).toInt().coerceIn(0, rows - 1)
    }

    fun cellLeft(x: Int) = paddingLeft + x * cellW
    fun cellTop(y: Int) = paddingTop + y * cellH

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED && (layoutParams?.height ?: 0) > 0)
            layoutParams.height else MeasureSpec.getSize(heightMeasureSpec)
        cellW = (w - paddingLeft - paddingRight) / cols
        cellH = (h - paddingTop - paddingBottom) / rows
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val lp = c.layoutParams as LayoutParams
            c.measure(
                MeasureSpec.makeMeasureSpec(cellW * lp.spanX, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellH * lp.spanY, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val lp = c.layoutParams as LayoutParams
            val x = cellLeft(lp.cellX)
            val y = cellTop(lp.cellY)
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }

    override fun checkLayoutParams(p: ViewGroup.LayoutParams?) = p is LayoutParams
    override fun generateDefaultLayoutParams() = LayoutParams(0, 0)
    override fun shouldDelayChildPressedState() = false
}
