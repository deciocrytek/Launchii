package com.oneuiclone.home.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.oneuiclone.home.motion.Easing
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure-Kotlin geometry and scrub mapping for [PageIndicator] so it can be unit-tested cleanly. */
internal object PageIndicatorScrub {

    /** Maps touch [x] along the dots' span [[firstX], [lastX]] to fractional page `0..(count - 1)`. */
    fun positionForX(x: Float, firstX: Float, lastX: Float, count: Int): Float {
        if (count <= 1 || lastX <= firstX) return 0f
        return ((x - firstX) / (lastX - firstX)).coerceIn(0f, 1f) * (count - 1)
    }

    /** Nearest page index for fractional [position]. */
    fun pageForPosition(position: Float, count: Int): Int {
        if (count <= 1) return 0
        return position.roundToInt().coerceIn(0, count - 1)
    }

    /** Slot spacing keeping all [count] dots inside [availableWidth] without exceeding [slotPx]. */
    fun stepWidth(slotPx: Float, availableWidth: Float, count: Int): Float {
        if (count <= 0) return 0f
        return minOf(slotPx, availableWidth.coerceAtLeast(0f) / count)
    }
}

/**
 * One UI page dots (PageIndicatorMarker): selected alpha 1.0, others 0.45 on light wallpapers /
 * 0.6 on dark ones, 500 ms SINE_IN_OUT_90 cross-fade. When [scrubEnabled] is true (horizontal
 * Apps screen), renders a subtle glass capsule that users can tap or drag across to scrub pages.
 */
class PageIndicator(context: Context, private val slotPx: Float, private val dotPx: Float) : View(context) {

    var count = 1
        set(v) {
            field = v
            val clamped = current.coerceIn(0, (v - 1).coerceAtLeast(0))
            current = clamped
            livePosition = clamped.toFloat()
            alphas = FloatArray(v) { if (it == clamped) 1f else unselected }
            invalidate()
        }
    var current = 0; private set
    var darkWallpaper = false
        set(v) { field = v; setPage(current, false) }
    /** Dark dots on bright wallpapers. */
    var darkDots = false
        set(v) { field = v; paint.color = if (v) 0xFF1D1D1F.toInt() else 0xFFFFFFFF.toInt(); invalidate() }

    /** Width of the Home screen search button, centred in this row; the dots sit [leadingGapPx] to its right. */
    var leadingPx = 0f
        set(v) { field = v; invalidate(); leadingMoved() }
    var leadingGapPx = 0f
        set(v) { field = v; invalidate() }
    /** 0..1: how far the dots stay beside the button (it fades out in page edit and the dots re-centre). */
    var leadingShown = 1f
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Receives the x where the leading button starts whenever it moves. */
    var onLeadingMoved: ((Float) -> Unit)? = null
    /** Multiplies every dot's alpha. */
    var opacity = 1f
        set(v) { field = v; invalidate() }

    /** Enables interactive tap-and-slide page scrubbing inside a subtle glass pill. */
    var scrubEnabled = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** False while the layer isn't interactive (touches pass through). */
    var enabledNow: () -> Boolean = { true }
    /** Called continuously while sliding across the dots with fractional page `0..(count - 1)`. */
    var onScrub: ((Float) -> Unit)? = null
    /** Called when a scrub finishes or a dot is tapped, with the target page index to snap to. */
    var onScrubEnd: ((Int) -> Unit)? = null
    /** True while a finger is actively pressing or sliding the indicator pill. */
    var isScrubbing = false; private set

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val pillOuterMargin = 20f * density
    private val pillPadXRest = 12f * density
    private val pillPadXActive = 15f * density
    private val pillHeightRest = 22f * density
    private val pillHeightActive = 28f * density
    private val hitSlopX = 18f * density

    private val dotsWidth get() = if (count > 1) slotPx * count else 0f
    fun leadingLeft() = (width - leadingPx) / 2f
    private fun dotsLeft(): Float {
        val centred = (width - dotsWidth) / 2f
        if (leadingPx <= 0f) return centred
        return centred + (leadingLeft() + leadingPx + leadingGapPx - centred) * leadingShown
    }
    private fun leadingMoved() { if (width > 0) onLeadingMoved?.invoke(leadingLeft()) }

    private fun layoutMetrics(): Triple<Float, Float, Float> {
        if (scrubEnabled && leadingPx <= 0f) {
            val available = (width - 2f * (pillOuterMargin + pillPadXActive)).coerceAtLeast(0f)
            val step = PageIndicatorScrub.stepWidth(slotPx, available, count)
            val left = (width - step * count) / 2f
            val firstX = left + step / 2f
            val lastX = firstX + (count - 1) * step
            return Triple(firstX, lastX, step)
        }
        val left = dotsLeft()
        val step = PageIndicatorScrub.stepWidth(slotPx, width - left - dotPx / 2f, count)
        val firstX = left + step / 2f
        val lastX = firstX + (count - 1) * step
        return Triple(firstX, lastX, step)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        leadingMoved()
    }

    private val unselected get() = if (darkWallpaper) 0.6f else 0.45f
    private var alphas = FloatArray(1) { 1f }
    private var livePosition = 0f
    private var useLivePosition = false
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        setShadowLayer(dotPx * 0.35f, 0f, 0f, 0x33000000)
    }
    private val pillFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val pillRect = RectF()

    /** 0 → 1 as a finger presses/scrubs the indicator capsule, back to 0 on lift. */
    private var press = 0f
    private val pressAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 160
        interpolator = Easing.STANDARD
        addUpdateListener { press = it.animatedValue as Float; invalidate() }
    }
    private var downX = 0f
    private var dragging = false
    private var lastTickPage = -1

    private fun animatePress(target: Float) {
        pressAnim.cancel()
        pressAnim.setFloatValues(press, target)
        pressAnim.start()
    }

    /** Tracks continuous page scroll position (e.g. while swiping or scrubbing) for fluid dot feedback. */
    fun setScrollPosition(position: Float) {
        if (count <= 1) return
        val clamped = position.coerceIn(0f, (count - 1).toFloat())
        if (!useLivePosition || abs(clamped - livePosition) > 0.001f) {
            anim?.cancel()
            useLivePosition = true
            livePosition = clamped
            current = PageIndicatorScrub.pageForPosition(clamped, count)
            invalidate()
        }
    }

    fun setPage(page: Int, animate: Boolean = true) {
        val target = page.coerceIn(0, (count - 1).coerceAtLeast(0))
        val from = if (useLivePosition) FloatArray(count) { i ->
            Easing.lerp(unselected, 1f, (1f - abs(i - livePosition)).coerceIn(0f, 1f))
        } else alphas.copyOf()
        useLivePosition = false
        current = target
        livePosition = target.toFloat()
        val to = FloatArray(count) { if (it == target) 1f else unselected }
        anim?.cancel()
        if (!animate) { alphas = to; invalidate(); return }
        if (alphas.size != count) alphas = FloatArray(count)
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 500
            interpolator = Easing.SINE_IN_OUT_90
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                val cur = alphas
                for (i in 0 until minOf(count, cur.size)) {
                    cur[i] = Easing.lerp(from.getOrElse(i) { unselected }, to[i], t)
                }
                invalidate()
            }
            start()
        }
    }

    private fun hitCapsule(x: Float): Boolean {
        if (count <= 1 || width == 0) return false
        val (firstX, lastX, _) = layoutMetrics()
        val left = firstX - dotPx / 2f - pillPadXActive - hitSlopX
        val right = lastX + dotPx / 2f + pillPadXActive + hitSlopX
        return x in left..right
    }

    private fun scrubToX(x: Float) {
        val (firstX, lastX, _) = layoutMetrics()
        val pos = PageIndicatorScrub.positionForX(x, firstX, lastX, count)
        val page = PageIndicatorScrub.pageForPosition(pos, count)
        if (page != lastTickPage) {
            lastTickPage = page
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        }
        setScrollPosition(pos)
        onScrub?.invoke(pos)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!scrubEnabled || count <= 1 || !enabledNow()) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!hitCapsule(ev.x)) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                isScrubbing = true
                dragging = false
                downX = ev.x
                lastTickPage = current
                animatePress(1f)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScrubbing) return false
                if (!dragging && abs(ev.x - downX) > touchSlop * 0.45f) {
                    dragging = true
                }
                if (dragging) scrubToX(ev.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isScrubbing) return false
                val (firstX, lastX, _) = layoutMetrics()
                val pos = PageIndicatorScrub.positionForX(ev.x, firstX, lastX, count)
                val target = PageIndicatorScrub.pageForPosition(pos, count)
                if (!dragging && target != current) {
                    performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
                }
                isScrubbing = false
                dragging = false
                animatePress(0f)
                onScrubEnd?.invoke(target)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (!isScrubbing) return false
                val target = PageIndicatorScrub.pageForPosition(livePosition, count)
                isScrubbing = false
                dragging = false
                animatePress(0f)
                onScrubEnd?.invoke(target)
                return true
            }
        }
        return isScrubbing
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        if (count <= 1) return
        val overrideDark = if (GlassPaint.overrideActive) GlassPaint.overrideDarkText else null
        val prevColor = paint.color
        val dark = overrideDark ?: darkDots
        if (overrideDark != null) paint.color = if (overrideDark) 0xFF1D1D1F.toInt() else 0xFFFFFFFF.toInt()

        val (firstX, lastX, step) = layoutMetrics()
        val cy = height / 2f

        if (scrubEnabled && leadingPx <= 0f) {
            val padX = Easing.lerp(pillPadXRest, pillPadXActive, press)
            val pillH = Easing.lerp(pillHeightRest, pillHeightActive, press)
            val halfStroke = pillStroke.strokeWidth / 2f
            pillRect.set(
                (firstX - dotPx / 2f - padX).coerceAtLeast(halfStroke),
                cy - pillH / 2f,
                (lastX + dotPx / 2f + padX).coerceAtMost(width - halfStroke),
                cy + pillH / 2f,
            )
            val r = pillH / 2f
            val baseRgb = if (dark) 0x001D1D1F else 0x00FFFFFF
            val fillA = Easing.lerp(0.13f, 0.25f, press) * opacity
            val strokeA = Easing.lerp(0.18f, 0.36f, press) * opacity
            pillFill.color = ((fillA * 255).roundToInt().coerceIn(0, 255) shl 24) or baseRgb
            pillStroke.color = ((strokeA * 255).roundToInt().coerceIn(0, 255) shl 24) or baseRgb
            canvas.drawRoundRect(pillRect, r, r, pillFill)
            pillRect.inset(halfStroke, halfStroke)
            canvas.drawRoundRect(pillRect, r - halfStroke, r - halfStroke, pillStroke)
        }

        val baseRadius = minOf(dotPx / 2f, step * 0.37f)
        var x = firstX
        for (i in 0 until count) {
            val focus = if (useLivePosition) (1f - abs(i - livePosition)).coerceIn(0f, 1f) else 0f
            val a = if (useLivePosition) Easing.lerp(unselected, 1f, focus) else alphas.getOrElse(i) { unselected }
            val radius = if (scrubEnabled && press > 0f) {
                val activeFocus = if (useLivePosition) focus else if (i == current) 1f else 0f
                baseRadius * (1f + 0.36f * press * activeFocus)
            } else baseRadius
            paint.alpha = (255 * opacity * a).toInt()
            canvas.drawCircle(x, cy, radius, paint)
            x += step
        }
        if (overrideDark != null) paint.color = prevColor
    }
}
