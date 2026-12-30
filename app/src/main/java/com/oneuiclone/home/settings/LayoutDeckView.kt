package com.oneuiclone.home.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Settings › Layout's deck (0.352, mockup 3A): the layouts as phone-shaped cards, the focused one big in the middle
 * and its neighbours peeking out behind it, smaller and dimmer. Swipe (or tap a neighbour) to move along; the cards
 * follow the finger and settle on a spring. The layout in use is ringed and ticked. A free slot ([MAX]) is a dashed
 * New card. [onFocus] says which card settled in the middle; [onTapFocused] a tap on it.
 */
@SuppressLint("ViewConstructor")
class LayoutDeckView(
    context: Context,
    private val cards: List<Card>,
    focus: Int,
    private val ring: Int,
    private val night: Boolean,
    private val onFocus: (Int) -> Unit,
    private val onTapFocused: (Int) -> Unit,
) : FrameLayout(context) {

    /** A layout's card ([thumb] its Home's picture, if there is one yet) or, with [isNew], the free slot. */
    class Card(val thumb: Bitmap?, val symbol: String, val accent: Int, val active: Boolean, val isNew: Boolean = false)

    private val d = resources.displayMetrics.density
    private val cardW = (150 * d).roundToInt()
    private val cardH = (cardW * resources.displayMetrics.heightPixels / resources.displayMetrics.widthPixels.toFloat()).roundToInt()
    private val spacing get() = cardW * 0.74f
    private val views = cards.map { CardView(context, it) }
    private val pos = FloatValueHolder(focus.toFloat())
    private var spring: SpringAnimation? = null
    private var focused = focus
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var startPos = 0f
    private var dragging = false
    private var startIndex = 0
    private var vt: VelocityTracker? = null

    init {
        clipChildren = false
        clipToPadding = false
        views.forEach { v -> addView(v, LayoutParams(cardW, cardH)) }
        layoutCards()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cardH + (16 * d).roundToInt(), MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val l = (width - cardW) / 2
        val t = (8 * d).roundToInt()
        views.forEach { it.layout(l, t, l + cardW, t + cardH) }
        layoutCards()
    }

    /** Each card's place for the deck's position [pos]: off-centre cards slide behind, shrink and dim. */
    private fun layoutCards() {
        val p = pos.value
        views.forEachIndexed { i, v ->
            val dlt = i - p
            val a = abs(dlt)
            val near = a.coerceAtMost(1f)
            v.translationX = dlt * spacing * (if (a > 1f) 1f - 0.18f * (a - 1f).coerceAtMost(1f) else 1f)
            val s = 1f - 0.22f * near - 0.08f * (a - 1f).coerceIn(0f, 1f)
            v.scaleX = s; v.scaleY = s
            v.alpha = (1f - 0.42f * near - 0.5f * (a - 1f).coerceIn(0f, 1f)).coerceAtLeast(0f)
            v.translationZ = (3f - a) * 4f * d
            v.dim = 0.35f * near
        }
    }

    private fun settle(target: Int, velocity: Float) {
        spring?.cancel()
        spring = SpringAnimation(pos).apply {
            spring = SpringForce(target.toFloat()).setStiffness(380f).setDampingRatio(0.84f)
            setStartVelocity(velocity)
            setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE)
            addUpdateListener { _, _, _ -> layoutCards() }
            start()
        }
        if (target != focused) {
            focused = target
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            onFocus(target)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; dragging = false }
            MotionEvent.ACTION_MOVE -> if (!dragging && abs(ev.x - downX) > slop && abs(ev.x - downX) > abs(ev.y - downY)) return true
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (vt == null) vt = VelocityTracker.obtain()
        vt?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; dragging = false
                spring?.cancel()
                startPos = pos.value
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(ev.x - downX) > slop) {
                    dragging = true
                    startIndex = focused
                    parent?.requestDisallowInterceptTouchEvent(true)
                    downX = ev.x
                    startPos = pos.value
                }
                if (dragging) {
                    // a little resistance past either end
                    var p = startPos - (ev.x - downX) / spacing
                    val max = (views.size - 1).toFloat()
                    if (p < 0f) p *= 0.35f
                    if (p > max) p = max + (p - max) * 0.35f
                    pos.value = p
                    layoutCards()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                vt?.computeCurrentVelocity(1000)
                val vx = vt?.xVelocity ?: 0f
                vt?.recycle(); vt = null
                if (dragging) {
                    // a flick moves one card on (like a deck), however hard; a slow drag settles where it's left
                    val v = -vx / spacing
                    val from = startIndex
                    val target = when {
                        v > 1.2f -> from + 1
                        v < -1.2f -> from - 1
                        else -> pos.value.roundToInt()
                    }.coerceIn(0, views.size - 1)
                    settle(target, v.coerceIn(-6f, 6f))
                } else if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    // a tap: the middle card, or a neighbour to glide to
                    val mid = width / 2f
                    val rel = (ev.x - mid) / spacing
                    val hit = (focused + rel.roundToInt()).coerceIn(0, views.size - 1)
                    if (abs(ev.x - mid) < cardW / 2f) { playSoundEffect(android.view.SoundEffectConstants.CLICK); onTapFocused(focused) }
                    else settle(hit, 0f)
                }
                dragging = false
            }
        }
        return true
    }

    /** One card: the Home's picture with rounded corners and a shadow; the one in use ringed and ticked. */
    private inner class CardView(context: Context, val card: Card) : View(context) {
        var dim = 0f
            set(v) { if (field != v) { field = v; invalidate() } }
        private val r = 18f * d
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2f * d
            pathEffect = DashPathEffect(floatArrayOf(7f * d, 5f * d), 0f)
            color = if (night) 0x66FFFFFF else 0x55000000
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f * d; color = ring }
        private val plus = GlyphDrawable("M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z", if (night) 0xCCFFFFFF.toInt() else 0x99000000.toInt(), (28 * d).toInt())
        private val check = GlyphDrawable(Glyphs.CHECK, 0xFFFFFFFF.toInt(), (14 * d).toInt())
        private val glyph = GlyphDrawable(com.oneuiclone.home.model.Layouts.symbolPath(card.symbol), 0xE6FFFFFF.toInt(), (34 * d).toInt())

        init {
            // the same height for all, so the middle card is always in front (the free slot casts no shadow)
            outlineProvider = if (card.isNew) null else object : ViewOutlineProvider() {
                override fun getOutline(view: View, o: Outline) = o.setRoundRect(0, 0, view.width, view.height, r)
            }
            elevation = 6f * d
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val box = RectF(0f, 0f, w, h)
            if (card.isNew) {
                val i = dash.strokeWidth / 2
                // nearly solid, so a card behind it doesn't show through the dashes
                p.color = if (night) 0xF21C1C21.toInt() else 0xF2F7F8FC.toInt()
                c.drawRoundRect(0f, 0f, w, h, r, r, p)
                if (dim > 0f) { p.color = ((dim * 160).toInt() shl 24) or (if (night) 0x000000 else 0x101018); c.drawRoundRect(0f, 0f, w, h, r, r, p) }
                c.drawRoundRect(i, i, w - i, h - i, r, r, dash)
                val g = (14 * d).toInt()
                plus.setBounds((w / 2 - g).toInt(), (h / 2 - g - 10 * d).toInt(), (w / 2 + g).toInt(), (h / 2 + g - 10 * d).toInt())
                plus.draw(c)
                p.color = if (night) 0xCCFFFFFF.toInt() else 0x99000000.toInt()
                p.textSize = 13f * d; p.typeface = com.oneuiclone.home.ui.Fonts.ui(context, 550)
                val t = "New space"
                c.drawText(t, w / 2 - p.measureText(t) / 2, h / 2 + 26 * d, p)
                return
            }
            c.save()
            val path = android.graphics.Path().apply { addRoundRect(box, r, r, android.graphics.Path.Direction.CW) }
            c.clipPath(path)
            val b = card.thumb
            if (b != null) {
                // centre-cropped to the card
                val s = maxOf(w / b.width, h / b.height)
                val dw = b.width * s; val dh = b.height * s
                c.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), p)
            } else {
                // never shown yet: its colour, its symbol
                p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h, card.accent, darker(card.accent), android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(box, p)
                p.shader = null
                val g = (17 * d).toInt()
                glyph.setBounds((w / 2 - g).toInt(), (h / 2 - g).toInt(), (w / 2 + g).toInt(), (h / 2 + g).toInt())
                glyph.draw(c)
            }
            if (dim > 0f) c.drawColor(((dim * 255).toInt() shl 24) or (if (night) 0x000000 else 0x101018))
            c.restore()
            if (card.active) {
                val i = ringPaint.strokeWidth / 2
                c.drawRoundRect(i, i, w - i, h - i, r - i, r - i, ringPaint)
                val cr = 11f * d
                val cx = w - cr - 7 * d; val cy = cr + 7 * d
                p.color = ring
                c.drawCircle(cx, cy, cr, p)
                val g = (7 * d).toInt()
                check.setBounds((cx - g).toInt(), (cy - g).toInt(), (cx + g).toInt(), (cy + g).toInt())
                check.draw(c)
            }
        }

        private fun darker(c: Int): Int {
            fun ch(s: Int) = (((c shr s) and 0xFF) * 0.62f).toInt() shl s
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }
    }

    companion object {
        const val MAX = com.oneuiclone.home.model.Layouts.MAX
    }
}
