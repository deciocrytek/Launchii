package com.oneuiclone.home.widgets

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.RemoteViews
import com.oneuiclone.home.R
import com.oneuiclone.home.model.Layouts
import com.oneuiclone.home.motion.Easing
import com.oneuiclone.home.settings.GlyphDrawable
import com.oneuiclone.home.ui.GlassMoves
import com.oneuiclone.home.ui.GlassPaint
import com.oneuiclone.home.ui.WidgetGlass
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Layouts widgets (0.352): the 2×2 ([LayoutsGridWidgetProvider]) with a tile per layout, the one in use filled
 * in its colour, a tap switching Home to another; and the 1×1 ([LayoutSwitchWidgetProvider]), the symbol of the
 * layout in use on a frosted plate, whose tap lists them all (ui.LayoutSwitchPanel). Launchii's Home draws both
 * itself; other launchers get a picture that opens Settings › Layout.
 */
object LayoutsWidget {
    fun gridProvider(context: Context) = ComponentName(context, LayoutsGridWidgetProvider::class.java)
    fun switchProvider(context: Context) = ComponentName(context, LayoutSwitchWidgetProvider::class.java)

    /** [symbol]'s glyph filled in [color], [size] px square. */
    fun symbol(symbol: String, color: Int, size: Int) = GlyphDrawable(Layouts.symbolPath(symbol), color, size)

    /**
     * The 1×1's icon: the layout's symbol in the icon theme on a plate of [frost] (see-through; Home draws the blurred
     * wallpaper under it, as Frosted icons), in the folders' and widgets' shape [mask].
     */
    fun tile(symbol: String, size: Int, frost: Int, mask: Path, ink: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawPath(mask, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = frost })
        val g = (size * 0.27f).roundToInt()
        symbol(symbol, ink, g * 2).apply { setBounds(size / 2 - g, size / 2 - g, size / 2 + g, size / 2 + g) }.draw(c)
        return out
    }

    // ---------------------------------------------------------------------------------------------- other launchers

    private fun openSettings(context: Context): PendingIntent = PendingIntent.getActivity(context, 0x1A7,
        com.oneuiclone.home.settings.SettingsSectionActivity.intent(context, com.oneuiclone.home.settings.SettingsSectionActivity.LAYOUT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun updateAll(context: Context) {
        val m = AppWidgetManager.getInstance(context) ?: return
        m.getAppWidgetIds(switchProvider(context)).forEach { updateSwitchRemote(context, it) }
        m.getAppWidgetIds(gridProvider(context)).forEach { updateGridRemote(context, it) }
    }

    fun updateSwitchRemote(context: Context, appWidgetId: Int, options: Bundle? = null) {
        val active = Layouts.active(context)
        val views = HostLook.responsive(HostLook.sizes(context, appWidgetId, options = options)) { size ->
            val look = HostLook.of(context, size)
            RemoteViews(context.packageName, R.layout.quick_open_widget).apply {
                val px = look.iconPx
                val plate = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
                    Canvas(b).drawPath(look.mask(px), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
                }
                val glyph = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
                    val g = (px * look.shapeScale * 0.27f).roundToInt()
                    symbol(active.symbol, 0xFFFFFFFF.toInt(), g * 2).apply { setBounds(px / 2 - g, px / 2 - g, px / 2 + g, px / 2 + g) }.draw(Canvas(b))
                }
                setImageViewBitmap(R.id.quick_open_plate, plate)
                setImageViewBitmap(R.id.quick_open_glyph, glyph)
                setContentDescription(R.id.quick_open_root, "Space: ${active.name}")
                setTextViewText(R.id.quick_open_label, active.name)
                setViewVisibility(R.id.quick_open_label, View.GONE)
                look.applyIcon(this, R.id.quick_open_tile, null)
                setOnClickPendingIntent(R.id.quick_open_root, openSettings(context))
            }
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }

    fun updateGridRemote(context: Context, appWidgetId: Int) {
        val d = context.resources.displayMetrics.density
        val px = (150 * d).roundToInt()
        val views = RemoteViews(context.packageName, R.layout.layouts_grid_widget).apply {
            setImageViewBitmap(R.id.layouts_image, gridBitmap(context, px, d))
            setContentDescription(R.id.layouts_root, "Spaces")
            setOnClickPendingIntent(R.id.layouts_root, openSettings(context))
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }

    /** The 2×2 as a picture on a dark plate, for launchers that aren't Launchii. */
    private fun gridBitmap(context: Context, px: Int, density: Float): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val plate = RectF(0f, 0f, px.toFloat(), px.toFloat())
        c.drawRoundRect(plate, px * 0.16f, px * 0.16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE61D1D26.toInt() })
        TileDrawer(context, density).draw(c, plate, Layouts.list(context), Layouts.activeId(context), FloatArray(Layouts.MAX) { 1f }, -1, 0f)
        return out
    }

    /**
     * Draws the four tiles inside [box]: a layout's symbol and name on each, the one in use ([activeId]) filled in its
     * colour with a tick, free slots dashed with a + ("New"). [press] scales each tile (1 = at rest); [moving] is a
     * tile taking over the fill as it's picked ([moveT] 0..1).
     */
    class TileDrawer(context: Context, private val density: Float, private val ink: Int = android.graphics.Color.WHITE) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.5f * density; color = ink; alpha = 128
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; typeface = com.oneuiclone.home.ui.Fonts.ui(context, 600); textSize = 14f * density
        }
        private val glyphs = HashMap<String, GlyphDrawable>()
        private val check = GlyphDrawable(com.oneuiclone.home.settings.Glyphs.CHECK, ink, (16 * density).toInt())
        private val plus = GlyphDrawable("M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z", ink, (22 * density).toInt())
        val rects = Array(Layouts.MAX) { RectF() }
        private val tmpRect = RectF()

        fun layout(box: RectF) {
            val pad = 7f * density
            val gap = 6f * density
            val w = (box.width() - pad * 2 - gap) / 2f
            val h = (box.height() - pad * 2 - gap) / 2f
            for (i in 0 until Layouts.MAX) {
                val x = box.left + pad + (i % 2) * (w + gap)
                val y = box.top + pad + (i / 2) * (h + gap)
                rects[i].set(x, y, x + w, y + h)
            }
        }

        fun draw(c: Canvas, box: RectF, list: List<Layouts.Layout>, activeId: Int, press: FloatArray, moving: Int, moveT: Float) {
            layout(box)
            val r = rects[0].width() * 0.24f
            val activeIndex = list.indexOfFirst { it.id == activeId }
            for (i in 0 until Layouts.MAX) {
                val rect = tmpRect.apply { set(rects[i]) }
                val s = press[i]
                if (s != 1f) { val dx = rect.width() * (1 - s) / 2; val dy = rect.height() * (1 - s) / 2; rect.inset(dx, dy) }
                val l = list.getOrNull(i)
                if (l == null) {
                    // a free slot: dashed, with a + and "New"
                    val inset = dash.strokeWidth / 2
                    c.drawRoundRect(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset, r, r, dash)
                    val g = (11 * density).toInt()
                    plus.setBounds((rect.centerX() - g).toInt(), (rect.centerY() - g - 7 * density).toInt(), (rect.centerX() + g).toInt(), (rect.centerY() + g - 7 * density).toInt())
                    plus.draw(c)
                    text.alpha = 0xC0
                    val tw = text.measureText("New")
                    c.drawText("New", rect.centerX() - tw / 2, rect.centerY() + 22 * density, text)
                    text.alpha = 0xFF
                    continue
                }
                // the fill: the layout in use, handing over to the one being picked
                val on = when {
                    moving < 0 -> if (i == activeIndex) 1f else 0f
                    i == moving -> Easing.STANDARD.getInterpolation(moveT)
                    i == activeIndex -> 1f - Easing.STANDARD.getInterpolation(moveT)
                    else -> 0f
                }
                fill.color = ink; fill.alpha = 0x38
                c.drawRoundRect(rect, r, r, fill)
                if (on > 0f) {
                    fill.color = Layouts.accentAt(i)
                    fill.alpha = (255 * on).toInt()
                    c.drawRoundRect(rect, r, r, fill)
                    fill.alpha = 255
                }
                val pad = 11f * density
                val gs = (22 * density).toInt()
                val g = glyphs.getOrPut(l.symbol) { symbol(l.symbol, ink, gs) }
                g.setBounds((rect.left + pad).toInt(), (rect.top + pad).toInt(), (rect.left + pad).toInt() + gs, (rect.top + pad).toInt() + gs)
                g.draw(c)
                if (on > 0.01f) {
                    val cs = (16 * density).toInt()
                    check.alpha = (255 * on).toInt()
                    check.setBounds((rect.right - pad - cs).toInt(), (rect.top + pad + 3 * density).toInt(), (rect.right - pad).toInt(), (rect.top + pad + 3 * density).toInt() + cs)
                    check.draw(c)
                }
                val name = ellipsize(l.name, rect.width() - pad * 2)
                c.drawText(name, rect.left + pad, rect.bottom - pad - text.descent() + 1 * density, text)
            }
        }

        private fun ellipsize(s: String, w: Float): String {
            if (text.measureText(s) <= w) return s
            var n = s.length
            while (n > 1 && text.measureText(s.substring(0, n) + "…") > w) n--
            return s.substring(0, n) + "…"
        }

        fun hit(x: Float, y: Float): Int = rects.indexOfFirst { it.contains(x, y) }
    }

    /**
     * The 2×2 on Launchii's Home: one frosted plate (the blurred wallpaper through [frost], like the folders and the
     * Bubble & Split pill) holding the four tiles. A tile sinks a little under the finger; on a tap the fill slides
     * over to it and [onPick] gets its layout (or null for a free slot: make a new one).
     */
    @SuppressLint("ViewConstructor")
    class TilesView(context: Context, frost: Int, ink: Int) : View(context) {
        var frost = frost
            set(value) { field = value; invalidate() }
        var glass: WidgetGlass? = null
            set(v) {
                if (field === v) return
                if (isAttachedToWindow) { field?.views?.remove(this); v?.views?.add(this) }
                field = v; invalidate()
            }
        /** A tile's layout (null: a free slot); false if Home didn't take it (busy), so the fill goes back. */
        var onPick: ((Layouts.Layout?) -> Boolean)? = null
        /** Haptic fired immediately when tapping a different space tile. */
        var onTapHaptic: (() -> Unit)? = null
        /** Touch down (true) and up (false), for Home's press ripple. */
        var onPress: ((MotionEvent, Boolean) -> Unit)? = null

        private val density = resources.displayMetrics.density
        private val drawer = TileDrawer(context, density, ink)
        private var list = Layouts.list(context)
        private var activeId = Layouts.activeId(context)
        private val press = FloatArray(Layouts.MAX) { 1f }
        private var pressed = -1
        private var moving = -1
        private var moveT = 0f
        private val box = RectF()
        private val platePath = Path()
        private val glassPaint = GlassPaint()
        private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val toWindow = Matrix()
        private val drawnAt = Matrix()
        private val moved = android.view.ViewTreeObserver.OnPreDrawListener {
            if (GlassMoves.moved(this, toWindow, drawnAt)) invalidate()
            true
        }
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private val pressAnims = arrayOfNulls<android.animation.ValueAnimator>(Layouts.MAX)

        init { contentDescription = "Spaces" }

        fun refresh() { list = Layouts.list(context); activeId = Layouts.activeId(context); moving = -1; invalidate() }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            val s = minOf(w, h).toFloat()
            box.set((w - s) / 2f, (h - s) / 2f, (w + s) / 2f, (h + s) / 2f)
            platePath.reset()
            platePath.addRoundRect(box, s * 0.16f, s * 0.16f, Path.Direction.CW)
            drawer.layout(box)
        }

        override fun onDraw(canvas: Canvas) {
            drawnAt.reset(); transformMatrixToGlobal(drawnAt)
            if (glassPaint.aim(glass, drawnAt, canvas.isHardwareAccelerated)) canvas.drawPath(platePath, glassPaint.paint)
            tint.color = frost
            canvas.drawPath(platePath, tint)
            drawer.draw(canvas, box, list, activeId, press, moving, moveT)
        }

        private fun animatePress(i: Int, to: Float) {
            if (i !in 0 until Layouts.MAX) return
            pressAnims[i]?.cancel()
            pressAnims[i] = android.animation.ValueAnimator.ofFloat(press[i], to).apply {
                duration = if (to < 1f) 110 else 260
                interpolator = if (to < 1f) Easing.STANDARD else android.view.animation.OvershootInterpolator(2.2f)
                addUpdateListener { press[i] = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x; downY = ev.y
                    pressed = drawer.hit(ev.x, ev.y)
                    animatePress(pressed, 0.93f)
                    onPress?.invoke(ev, true)
                }
                MotionEvent.ACTION_MOVE -> if (pressed >= 0 && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) {
                    animatePress(pressed, 1f); pressed = -1
                }
                MotionEvent.ACTION_UP -> {
                    onPress?.invoke(ev, false)
                    val i = pressed
                    pressed = -1
                    animatePress(i, 1f)
                    if (i >= 0 && moving < 0) {
                        playSoundEffect(android.view.SoundEffectConstants.CLICK)
                        val l = list.getOrNull(i)
                        if (l == null || l.id == activeId) onPick?.invoke(l)
                        else {
                            // the fill moves over first, then Home changes
                            onTapHaptic?.invoke()
                            moving = i
                            android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                                duration = 200
                                addUpdateListener { moveT = it.animatedValue as Float; invalidate() }
                                addListener(object : android.animation.AnimatorListenerAdapter() {
                                    override fun onAnimationEnd(a: android.animation.Animator) {
                                        if (onPick?.invoke(l) != true) { moving = -1; moveT = 0f; invalidate() }
                                    }
                                })
                                start()
                            }
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> { onPress?.invoke(ev, false); animatePress(pressed, 1f); pressed = -1 }
            }
            return true
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            glass?.views?.add(this)
            viewTreeObserver.addOnPreDrawListener(moved)
        }

        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnPreDrawListener(moved)
            glass?.views?.remove(this)
            pressAnims.forEach { it?.cancel() }
            super.onDetachedFromWindow()
        }
    }
}

class LayoutsGridWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { LayoutsWidget.updateGridRemote(context, it) }
    }
}

class LayoutSwitchWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { LayoutsWidget.updateSwitchRemote(context, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        LayoutsWidget.updateSwitchRemote(context, appWidgetId, newOptions)
}
