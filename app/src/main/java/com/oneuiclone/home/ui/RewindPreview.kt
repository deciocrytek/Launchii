package com.oneuiclone.home.ui

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.oneuiclone.home.model.*
import kotlin.math.*

/** Renders saved coordinates directly. Old widgets get provider tiles, never a second live host view. */
internal class RewindPreview(
    context: Context,
    private val wallpaper: WallpaperLayer,
    private val repo: AppRepository,
    private val title: (HomeItem) -> String,
    private val onStep: (Int) -> Unit,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Fonts.ui(context, 550)
    }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val shape = Path()
    private val density = resources.displayMetrics.density
    private val area = RectF()
    private val work = RectF()
    private var down = 0f
    private var offset = 0f
    private var end = 0f
    private var tapY = 0f
    private var activeCard: Card? = null
    private var grid: Grid? = null

    class Card(val frame: RewindFrame, val page: Int, changes: List<RewindChange>, val cols: Int, val rows: Int) {
        val dock = frame.items.filter { it.container == Container.HOTSEAT }.sortedBy { it.x }
        val contents = frame.items.filterIsInstance<HomeItem.App>().filter { it.container == Container.FOLDER }
            .groupBy { it.folderId }.mapValues { it.value.sortedBy { a -> a.rank } }
        val visible = frame.items.filter { it.container == Container.WORKSPACE && it.screen == page }
        val marks = changes.groupBy { (it.parent ?: it.saved).id }.mapValues { (_, group) -> group.any { it.current == null } }
    }

    class Grid(val item: HomeItem, val free: (Int, Int) -> Boolean, val pick: (Int, Int) -> Unit) {
        var selected: Pair<Int, Int>? = null
    }

    fun show(current: Card, older: Card? = null, newer: Card? = null, placement: Grid? = null) {
        activeCard = current
        left = older
        right = newer
        grid = placement
        offset = 0f
        invalidate()
    }

    private var left: Card? = null
    private var right: Card? = null

    override fun onDraw(c: Canvas) {
        val card = activeCard ?: return
        val placement = grid != null
        val w = min(width * (if (placement) .93f else .69f), height * (if (placement) .87f else .53f))
        val h = min(height.toFloat(), w * (if (placement) 1.33f else 2.12f))
        val x = (width - w) / 2f + offset
        area.set(x, (height - h) / 2, x + w, (height + h) / 2)
        val step = w + density * 16
        left?.let { drawCard(c, it, -step, true) }
        right?.let { drawCard(c, it, step, true) }
        drawCard(c, card, 0f, false)
    }

    private fun drawCard(c: Canvas, card: Card, shift: Float, side: Boolean) {
        val w = area.width(); val h = area.height()
        val bounds = RectF(0f, 0f, w, h)
        val r = w * .116f
        c.save()
        c.translate(area.left + shift, area.top)
        if (side) c.scale(.94f, .94f, w / 2, h / 2)
        c.save()
        shape.rewind()
        shape.addRoundRect(bounds, r, r, Path.Direction.CW)
        c.clipPath(shape)
        if (!wallpaper.drawSnapshot(c, w.toInt(), h.toInt())) {
            paint.color = Color.WHITE
            paint.shader = LinearGradient(0f, 0f, w*.45f, h, intArrayOf(0xff524287.toInt(), 0xff995c87.toInt(),
                0xff302153.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(bounds, paint)
            paint.shader = null
        }
        c.drawColor(0x33000000)
        val placement = grid
        val board = RectF(w*.035f, h*.048f, w*.965f, h * when {
            placement != null -> .95f
            card.frame.dockHidden -> .955f
            else -> .816f
        })
        if (!side) work.set(board)
        val dx = board.width() / card.cols
        val dy = board.height() / card.rows
        val unit = card.frame.unit
        val size = min(dx, dy) * unit * .69f
        if (placement != null) {
            for (y in 0 until card.rows step unit) for (x in 0 until card.cols step unit) {
                if (!placement.free(x, y)) continue
                val cx = board.left + (x + unit * .5f) * dx
                val cy = board.top + (y + unit * .5f) * dy
                val d = size * .45f
                paint.color = 0xaaffffff.toInt()
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density
                paint.pathEffect = DashPathEffect(floatArrayOf(density * 4, density * 3), 0f)
                c.drawRoundRect(cx-d, cy-d, cx+d, cy+d, d*.65f, d*.65f, paint)
                paint.pathEffect = null
                paint.style = Paint.Style.FILL
            }
        }
        fun draw(item: HomeItem, selected: Boolean = false) {
            val span = if (item is HomeItem.Folder && item.large) 2 * unit else unit
            val sx = (item as? HomeItem.Widget)?.sx ?: span
            val sy = (item as? HomeItem.Widget)?.sy ?: span
            val cx = board.left + (item.x + sx * .5f) * dx
            val cy = board.top + (item.y + sy * .5f) * dy
            val mark = if (selected) true else card.marks[item.id]
            if (item is HomeItem.Widget) {
                val box = RectF(cx-sx*dx*.46f, cy-sy*dy*.44f, cx+sx*dx*.46f, cy+sy*dy*.44f)
                paint.color = 0x85201d31.toInt()
                c.drawRoundRect(box, size*.34f, size*.34f, paint)
                label(c, title(item), cx, cy+size*.09f, size*.26f, box.width()*.94f)
                mark?.let { outline(c, box, it, size) }
            } else {
                val s = if (span > unit) size * 2.2f else size
                val box = RectF(cx-s/2, cy-s/2-size*.12f, cx+s/2, cy+s/2-size*.12f)
                icon(c, item, box, card)
                label(c, title(item), cx, box.bottom+size*.35f, size*.218f, dx*sx*.98f)
                mark?.let { outline(c, box, it, size) }
            }
        }
        card.visible.forEach { draw(it) }
        if (placement != null) {
            placement.selected?.let { (x,y) -> draw(placement.item.detached().apply { this.x = x; this.y = y }, true) }
        } else if (!card.frame.dockHidden) {
            val n = card.dock.size
            val s = min(size, board.width() / n.coerceAtLeast(1) * .84f)
            card.dock.forEachIndexed { index, it ->
                val x = board.left + board.width() * (index + .5f) / n
                val y = h*.914f
                val box = RectF(x-s/2,y-s/2,x+s/2,y+s/2)
                icon(c, it, box, card)
                card.marks[it.id]?.let { missing -> outline(c, box, missing, s) }
            }
            paint.color = 0x88ffffff.toInt()
            c.drawRoundRect(w*.41f,h*.831f,w*.59f,h*.844f,w*.02f,w*.02f,paint)
        }
        if (side) c.drawColor(0x8914102a.toInt())
        c.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density*1.5f
        paint.color = 0x80ffffff.toInt()
        c.drawRoundRect(bounds, r, r, paint)
        paint.style = Paint.Style.FILL
        c.restore()
    }

    private fun label(c: Canvas, text: String, x: Float, y: Float, size: Float, width: Float) {
        paint.color = Color.WHITE
        paint.textSize = size
        paint.setShadowLayer(size*.22f, 0f, 1f, Color.BLACK)
        val n = paint.breakText(text, true, width, null)
        c.drawText(if (n == text.length) text else text.take((n-1).coerceAtLeast(0))+"…", x, y, paint)
        paint.clearShadowLayer()
    }

    private fun icon(c: Canvas, item: HomeItem, box: RectF, card: Card) {
        paint.color = Color.WHITE
        val w = box.width()
        if (item is HomeItem.App) {
            val icon = repo.get(item.key)?.icon
            if (icon != null) c.drawBitmap(icon, null, box, paint)
            else label(c, "?", box.centerX(), box.centerY(), w*.5f, w)
        } else if (item is HomeItem.Folder) {
            paint.color = item.color.takeIf { it != 0 } ?: 0x80ffffff.toInt()
            c.drawRoundRect(box, w*.29f,w*.29f,paint)
            card.contents[item.id]?.take(9)?.forEachIndexed { i, app ->
                val x = box.left + w*(.102f + i%3*.276f)
                val y = box.top + w*(.102f + i/3*.276f)
                repo.get(app.key)?.previewIcon?.let { c.drawBitmap(it, null, RectF(x,y,x+w*.24f,y+w*.24f),paint) }
            }
        }
    }

    private fun outline(c: Canvas, box: RectF, missing: Boolean, s: Float) {
        val pad = s*.068f
        paint.color = if (missing) 0xffd5ffae.toInt() else 0xffffcb80.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(density*1.5f,s*.042f)
        c.drawRoundRect(box.left-pad,box.top-pad,box.right+pad,box.bottom+pad,s*.34f,s*.34f,paint)
        paint.style = Paint.Style.FILL
        c.drawCircle(box.right, box.top, s*.227f, paint)
        paint.color = 0xff232032.toInt()
        paint.textSize = s*.362f
        c.drawText(if (missing) "+" else "↗", box.right,box.top+s*.117f,paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> down = e.x
            MotionEvent.ACTION_MOVE -> if (grid == null) {
                offset = (e.x-down)*.45f
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                end = e.x; tapY = e.y
                if (grid == null && abs(end-down) > slop*2) onStep(if (end > down) -1 else 1)
                else performClick()
                offset = 0f
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { offset = 0f; invalidate() }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        val card = activeCard ?: return false
        val placement = grid
        if (placement == null) onStep(if (end < area.centerX()) -1 else 1)
        else {
            val x = (end - area.left - work.left) / work.width() * card.cols
            val y = (tapY - area.top - work.top) / work.height() * card.rows
            if (x >= 0 && y >= 0 && x < card.cols && y < card.rows) {
                val half = card.frame.unit*.5f
                placement.pick((x-half).roundToInt().coerceIn(0,card.cols-card.frame.unit),
                    (y-half).roundToInt().coerceIn(0,card.rows-card.frame.unit))
            }
        }
        return true
    }
}
