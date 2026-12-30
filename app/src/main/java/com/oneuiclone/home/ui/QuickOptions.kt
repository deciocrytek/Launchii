package com.oneuiclone.home.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Process
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.motion.Easing

/** A global option (bottom row of the One UI quick option popup). */
class QuickOption(val label: String, val glyph: Int, val action: () -> Unit) {
    companion object {
        const val SELECT = 0
        const val REMOVE = 1
        const val UNINSTALL = 2
        const val ADD = 3
        const val INFO = 4
        const val EDIT = 5
        const val STYLE = 6
        const val RENAME = 7
        const val BUBBLE = 8
        const val WIDGETS = 9
    }
}

/**
 * Long-press menu, "speech bubble" look (0.293, mockup round 3 C3): one very round glass shape (32dp corners) with a
 * tail whose tip points at the icon, no inner blocks, thin lines between title, shortcuts and actions. Rows stay
 * where One UI 8.5 put them (title row 52dp, deep shortcuts 26dp icon / 15dp gap / 14dp text, option row 55dp with
 * 19dp glyph and 10dp label). Show: alpha 200 ms + scale 0.8→1 350 ms from the tail's tip. Hide: alpha + scale →0.8 200 ms.
 */
@SuppressLint("ViewConstructor")
class QuickOptionPopup(
    context: Context,
    private val dp: DeviceProfile,
    private val iconFactory: IconFactory,
    title: String,
    /** Deep shortcuts, preloaded off the main thread (see [ShortcutLoader]). */
    shortcuts: List<Pair<ShortcutInfo, Bitmap>>,
    options: List<QuickOption>,
    private val onDismissed: () -> Unit,
    onAppInfo: (() -> Unit)?,
    /** Captures what's behind the card asynchronously; the card turns to blurred glass when it arrives. */
    private val backdrop: ((Rect, (Bitmap) -> Unit) -> Unit)? = null,
) : FrameLayout(context) {

    private val night = iconFactory.isNight()
    private val bgColor = if (night) 0xF51C1B1C.toInt() else 0xF5FDFCFB.toInt()       // until the blur arrives
    private val fg = if (night) 0xFFF4F1EE.toInt() else 0xFF1C1B1A.toInt()
    private val titleColor = fg
    private val red = if (night) 0xFFFF8A80.toInt() else 0xFFD93025.toInt()           // Uninstall
    private val lineColor = if (night) 0x1AFFFFFF else 0x213C3732                      // the lines between sections
    private val pressColor = if (night) 0x1FFFFFFF else 0x12000000                     // pressed / glided-onto row
    /** The bubble (animated): blurred backdrop + tint + sheen + content, cut to the bubble's shape. */
    private val card = BubbleFrame(context, sz(32f))
    private val content = LinearLayout(context)
    private val backdropView = BlurBackdropView(context)             // drawn on real blur, like One UI
    private val sheen = View(context)
    private val blurTint = if (night) 0xDB1C1B1C.toInt() else 0xD6FDFCFB.toInt()
    /** The tail: how far it sticks out of the body and how wide its base is. */
    private val tailH = sz(11f)
    private val tailW = sz(36f)
    private var shown = false
    var isDismissing = false; private set
    /** Touches outside the card dismiss it and fall through to what's below (widget resize handles). */
    var passThroughOutside = false
    /** Rows the long-press finger can slide onto and let go ("glide"); the touch stays with the icon. */
    private val glideTargets = ArrayList<View>()
    private var glideHot: View? = null
    /** The long-pressed icon, screen coords (set in [showFor]). */
    private val anchorRect = Rect()

    init {
        clipChildren = false
        content.orientation = LinearLayout.VERTICAL
        card.fill = bgColor
        card.rim = if (night) 0x29FFFFFF else 0xF2FFFFFF.toInt()
        card.rimWidth = sz(0.8f)
        card.elevation = sz(8f)                                           // a deeper, softer shadow than One UI's 3dp
        card.addView(backdropView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        sheen.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(if (night) 0x0DFFFFFF else 0x73FFFFFF, 0x00FFFFFF))
        card.addView(sheen, LayoutParams(LayoutParams.MATCH_PARENT, 0))
        card.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // ---- title row ----
        val titleRow = FrameLayout(context)
        val titleView = TextView(context).apply {
            text = title
            setTextColor(titleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sz(16f))              // quick_option_title_text_size_dp
            typeface = Fonts.ui(context, 600)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(titleView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            leftMargin = szi(20f); rightMargin = szi(44f)
        })
        if (onAppInfo != null) {
            val info = GlyphView(context, QuickOption.INFO, fg).apply {
                setOnClickListener { onAppInfo(); dismiss() }
            }
            glideTargets += info
            titleRow.addView(info, LayoutParams(szi(32f), szi(30f), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                rightMargin = szi(10f)
            })
        }
        content.addView(titleRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, szi(52f)))
        if (shortcuts.isNotEmpty() || options.isNotEmpty()) content.addView(divider(), dividerParams())

        // ---- deep shortcuts ----
        if (shortcuts.isNotEmpty()) {
            val section = section()
            shortcuts.take(4).forEach { (sc, icon) ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    // background first: its InsetDrawable has padding of its own, which would replace the row's (0.293 bug)
                    background = recoilBackground(sz(21f), szi(3f), szi(2f))
                    setPadding(szi(18f), szi(9f), szi(18f), szi(9f))
                    isClickable = true
                    setOnClickListener {
                        try {
                            context.getSystemService(LauncherApps::class.java)
                                .startShortcut(sc.`package`, sc.id, null, null, sc.userHandle ?: Process.myUserHandle())
                        } catch (_: Exception) {}
                        dismiss()
                    }
                }
                glideTargets += row
                row.addView(BitmapIconView(context, icon), LinearLayout.LayoutParams(szi(26f), szi(26f)))
                row.addView(TextView(context).apply {
                    text = sc.shortLabel
                    setTextColor(fg)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, sz(14f))      // deep_shortcut_text_size
                    typeface = Fonts.ui(context, 500)
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = szi(15f) })
                section.addView(row)
            }
            content.addView(section, sectionParams())
            if (options.isNotEmpty()) content.addView(divider(), dividerParams())
        }

        // ---- global options ----
        if (options.isNotEmpty()) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(szi(4.5f), 0, szi(4.5f), 0)
            }
            options.forEach { opt ->
                val tone = if (opt.glyph == QuickOption.UNINSTALL) red else fg
                val item = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    background = recoilBackground(sz(18f), 0, 0)
                    setOnClickListener { opt.action(); dismiss() }
                }
                glideTargets += item
                item.addView(GlyphView(context, opt.glyph, tone), LinearLayout.LayoutParams(szi(19f), szi(19f)))
                item.addView(TextView(context).apply {
                    text = opt.label
                    setTextColor(tone)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, sz(10f))      // quick_option_global_text_size_dp
                    typeface = Fonts.ui(context, 400)
                    isSingleLine = true
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = szi(3f)
                })
                row.addView(item, LinearLayout.LayoutParams(0, szi(55f), 1f).apply {
                    leftMargin = szi(1.5f); rightMargin = szi(1.5f)
                })
            }
            val section = section()
            section.addView(row)
            content.addView(section, sectionParams().apply { bottomMargin = szi(4f) })
        }
        addView(card, LayoutParams(szi(265f).coerceAtMost((dp.widthPx * 0.85f).toInt()), LayoutParams.WRAP_CONTENT))
    }

    /** Rows sit straight on the bubble now (no inner block), so a section only groups and pads them. */
    /** dp scaled by [SIZE]: the whole menu (text, icons, spacing, shape) is sized through these. */
    private fun sz(v: Float) = dp.dp(v * SIZE)
    private fun szi(v: Float) = dp.dpi(v * SIZE)

    private fun section() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, szi(2f), 0, szi(2f))
    }

    /** A hairline between title, shortcuts and actions, inset from the bubble's round sides. */
    private fun divider() = View(context).apply { setBackgroundColor(lineColor) }

    private fun dividerParams() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, szi(0.7f))).apply {
        leftMargin = szi(18f); rightMargin = szi(18f); bottomMargin = szi(2f)
    }

    private fun sectionParams() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        leftMargin = szi(4f); rightMargin = szi(4f); bottomMargin = szi(4f)
    }

    /** Press / glide highlight: a soft pill ([radius]) inset by [insetH]×[insetV] inside the row. */
    private fun recoilBackground(radius: Float, insetH: Int, insetV: Int) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(pressColor), null,
        android.graphics.drawable.InsetDrawable(GradientDrawable().apply { cornerRadius = radius; setColor(0xFFFFFFFF.toInt()) },
            insetH, insetV, insetH, insetV))

    // ---- glide: long-press an icon, slide onto a row, let go ----

    /** Card bounds on screen at rest (ignores the 0.8→1 show scale). */
    private fun cardOnScreen(out: RectF) {
        val loc = IntArray(2); getLocationOnScreen(loc)
        out.set(loc[0] + card.x, loc[1] + card.y, loc[0] + card.x + card.width, loc[1] + card.y + card.height)
    }

    /**
     * Where a long-press finger at ([x], [y]) (screen coords) is: [ZONE_CARD] over the card, [ZONE_PATH] on the
     * icon or the gap between it and the card (still undecided), else [ZONE_OUT] (the icon gets dragged).
     */
    fun glideZone(x: Float, y: Float, pad: Float): Int {
        if (!shown || isDismissing || anchorRect.isEmpty) return ZONE_OUT
        val c = RectF(); cardOnScreen(c)
        if (c.contains(x, y)) return ZONE_CARD
        val path = RectF(anchorRect)
        path.union(anchorRect.exactCenterX(), if (c.centerY() < anchorRect.exactCenterY()) c.bottom else c.top)
        path.inset(-pad, -pad)
        return if (path.contains(x, y)) ZONE_PATH else ZONE_OUT
    }

    /** True if the card sits above the icon (the usual case), so "towards the card" means up. */
    fun cardAbove(): Boolean { val c = RectF(); cardOnScreen(c); return c.centerY() < anchorRect.exactCenterY() }

    /** Highlights the row under the finger (or none), with a tick when it changes. */
    fun glideAt(x: Float, y: Float) {
        if (isDismissing) return
        val loc = IntArray(2)
        val hit = glideTargets.firstOrNull { t ->
            if (!t.isShown) return@firstOrNull false
            t.getLocationOnScreen(loc)
            x >= loc[0] && x < loc[0] + t.width && y >= loc[1] && y < loc[1] + t.height
        }
        if (hit !== glideHot) {
            glideHot?.isPressed = false
            glideHot = hit
            if (hit != null) {
                hit.getLocationOnScreen(loc)
                hit.drawableHotspotChanged(x - loc[0], y - loc[1])
                hit.isPressed = true
                hit.performHapticFeedback(android.view.HapticFeedbackConstants.SEGMENT_TICK)
            }
        }
    }

    /** Finger lifted: runs the highlighted row. False if none was (the popup just stays open, as after a tap). */
    fun glideRelease(): Boolean {
        val hot = glideHot ?: return false
        glideHot = null
        hot.isPressed = false
        if (isDismissing) return false
        hot.performClick()
        return true
    }

    fun glideCancel() { glideHot?.isPressed = false; glideHot = null }

    /** Position next to [anchor] (icon rect in screen coords) and animate in. */
    fun showFor(anchor: Rect, fromHotseat: Boolean) {
        anchorRect.set(anchor)
        val cardLp = card.layoutParams as LayoutParams
        content.measure(MeasureSpec.makeMeasureSpec(cardLp.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val w = cardLp.width
        val body = content.measuredHeight
        var h = body + tailH                                                     // body + tail
        val margin = dp.widthPx * (if (fromHotseat) 0.018f else 0.036f)           // quick_option_horizontal_minimum_margin
        val gap = sz(2f)                                                      // tail tip to icon
        val topMin = dp.dp(38f) + dp.insets.top                                  // quick_option_top_minimum_margin
        var y = anchor.top - gap - h
        val above = y >= topMin
        var squeezed = false
        if (!above) {
            y = anchor.bottom + gap + dp.labelTextSizePx * 1.6f
            // With the keyboard up (search results) the room below ends at its top edge. If the card fits on
            // neither side of the icon, it goes in the bigger gap, clamped on screen (it may cover part of the icon).
            val ime = rootWindowInsets?.getInsets(android.view.WindowInsets.Type.ime())?.bottom ?: 0
            if (ime > 0) {
                val bottomMax = dp.heightPx - ime - gap
                if (y + h > bottomMax) {
                    squeezed = true
                    h = body.toFloat()                                           // no tail: it may cover the icon
                    val roomAbove = anchor.top - gap - topMin
                    val roomBelow = bottomMax - (anchor.bottom + gap)
                    y = if (roomAbove >= roomBelow) topMin else (bottomMax - h).coerceAtLeast(topMin)
                }
            }
        }
        val x = (anchor.exactCenterX() - w / 2f).coerceIn(margin, dp.widthPx - margin - w)
        cardLp.height = h.toInt()
        card.layoutParams = cardLp
        val tailDir = when { squeezed -> 0; above -> 1; else -> -1 }
        (content.layoutParams as LayoutParams).topMargin = if (tailDir < 0) tailH.toInt() else 0
        (sheen.layoutParams as LayoutParams).height = (h * 0.45f).toInt()
        val tailX = (anchor.exactCenterX() - x).coerceIn(sz(32f) + tailW / 2f, w - sz(32f) - tailW / 2f)
        card.setTail(tailDir, tailX, tailH, tailW)
        card.x = x; card.y = y
        backdrop?.invoke(Rect(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt())) {
            if (isDismissing) return@invoke
            backdropView.set(it, dp.dp(24f) * it.width / w.toFloat())
            card.fill = blurTint
            backdropView.tint = blurTint
        }
        card.pivotX = if (squeezed) (anchor.exactCenterX() - x).coerceIn(0f, w.toFloat()) else tailX   // grows out of the tail's tip
        card.pivotY = when { squeezed -> (anchor.exactCenterY() - y).coerceIn(0f, h.toFloat()); above -> h.toFloat(); else -> 0f }
        card.alpha = 0f; card.scaleX = 0.8f; card.scaleY = 0.8f
        shown = true
        AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(card, ALPHA, 0f, 1f).apply { duration = 200; interpolator = Easing.LINEAR },
                ObjectAnimator.ofFloat(card, SCALE_X, 0.8f, 1f).apply { duration = 350; interpolator = Easing.BASIC },
                ObjectAnimator.ofFloat(card, SCALE_Y, 0.8f, 1f).apply { duration = 350; interpolator = Easing.BASIC },
            )
            start()
        }
    }

    fun dismiss() {
        if (isDismissing) return
        isDismissing = true
        AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(card, ALPHA, card.alpha, 0f).apply { duration = 200; interpolator = Easing.LINEAR },
                ObjectAnimator.ofFloat(card, SCALE_X, card.scaleX, 0.8f).apply { duration = 200; interpolator = Easing.SINE_IN_OUT_33 },
                ObjectAnimator.ofFloat(card, SCALE_Y, card.scaleY, 0.8f).apply { duration = 200; interpolator = Easing.SINE_IN_OUT_33 },
            )
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    (parent as? ViewGroup)?.removeView(this@QuickOptionPopup)
                    onDismissed()
                }
            })
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val r = RectF(card.x, card.y, card.x + card.width, card.y + card.height)
            if (!r.contains(event.x, event.y)) { dismiss(); if (passThroughOutside) return false }
        }
        return true
    }

    companion object {
        /** 0.294: the user picked 105 % of the 0.293 bubble (size picker mockup), with 44dp shortcut rows. */
        const val SIZE = 1.05f
        const val ZONE_OUT = 0
        const val ZONE_PATH = 1
        const val ZONE_CARD = 2
    }

    /**
     * The bubble: a rounded body plus a tail at [setTail]'s x pointing down (dir 1, card above the icon) or up (-1).
     * Children draw into a layer that is then cut to the shape (anti-aliased, unlike a path clip), with a fine
     * rim on the inside of the edge; the shape is also the outline, so the shadow follows the tail.
     */
    private class BubbleFrame(context: Context, private val radius: Float) : FrameLayout(context) {
        var fill = 0; set(v) { field = v; invalidate() }
        var rim = 0
        var rimWidth = 0f
        private var tailDir = 0
        private var tailX = 0f
        private var tailH = 0f
        private var tailW = 0f
        private val shape = android.graphics.Path()
        private val outside = android.graphics.Path()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        }

        init {
            setWillNotDraw(false)
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    if (!shape.isEmpty) outline.setPath(shape)
                }
            }
        }

        fun setTail(dir: Int, x: Float, h: Float, w: Float) {
            tailDir = dir; tailX = x; tailH = h; tailW = w
            rebuild()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); rebuild() }

        private fun rebuild() {
            shape.reset()
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val top = if (tailDir < 0) tailH else 0f
            val bottom = if (tailDir > 0) h - tailH else h
            shape.addRoundRect(0f, top, w, bottom, radius, radius, android.graphics.Path.Direction.CW)
            if (tailDir != 0) {
                // leaves the body's edge level (so it blends in), then curves to a rounded tip
                val edge = if (tailDir > 0) bottom else top
                val tip = if (tailDir > 0) h else 0f
                val inside = edge - tailDir * radius * 0.5f
                val hw = tailW / 2f
                val t = android.graphics.Path()
                t.moveTo(tailX - hw, inside)
                t.lineTo(tailX - hw, edge)
                t.cubicTo(tailX - hw * 0.45f, edge, tailX - hw * 0.2f, tip, tailX, tip)
                t.cubicTo(tailX + hw * 0.2f, tip, tailX + hw * 0.45f, edge, tailX + hw, edge)
                t.lineTo(tailX + hw, inside)
                t.close()
                shape.op(t, android.graphics.Path.Op.UNION)
            }
            outside.set(shape)
            outside.fillType = android.graphics.Path.FillType.INVERSE_WINDING
            invalidateOutline()
            invalidate()
        }

        override fun dispatchDraw(canvas: Canvas) {
            if (shape.isEmpty) { super.dispatchDraw(canvas); return }
            val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            fillPaint.color = fill
            canvas.drawPath(shape, fillPaint)
            super.dispatchDraw(canvas)
            if (rimWidth > 0f) {
                rimPaint.color = rim
                rimPaint.strokeWidth = rimWidth * 2f                     // half of it is cut away with the outside
                canvas.drawPath(shape, rimPaint)
            }
            canvas.drawPath(outside, cut)
            canvas.restoreToCount(layer)
        }
    }

    private class BitmapIconView(context: Context, private val bmp: Bitmap) : View(context) {
        private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) = canvas.drawBitmap(bmp, null, Rect(0, 0, width, height), p)
    }
}

/** Minimal line glyphs standing in for One UI's quick option icons. */
class GlyphView(context: Context, private val glyph: Int, color: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    init { isClickable = glyph == QuickOption.INFO }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        p.strokeWidth = s * 0.085f
        val r = s * 0.42f
        when (glyph) {
            QuickOption.SELECT -> {
                canvas.drawCircle(cx, cy, r, p)
                canvas.drawLine(cx - r * 0.45f, cy, cx - r * 0.1f, cy + r * 0.35f, p)
                canvas.drawLine(cx - r * 0.1f, cy + r * 0.35f, cx + r * 0.5f, cy - r * 0.3f, p)
            }
            QuickOption.REMOVE -> { canvas.drawCircle(cx, cy, r, p); canvas.drawLine(cx - r * 0.5f, cy, cx + r * 0.5f, cy, p) }
            QuickOption.ADD -> { canvas.drawCircle(cx, cy, r, p); canvas.drawLine(cx - r * 0.5f, cy, cx + r * 0.5f, cy, p); canvas.drawLine(cx, cy - r * 0.5f, cx, cy + r * 0.5f, p) }
            QuickOption.UNINSTALL -> {
                val w = r * 0.75f
                canvas.drawLine(cx - r, cy - r * 0.6f, cx + r, cy - r * 0.6f, p)
                canvas.drawRoundRect(cx - w, cy - r * 0.6f, cx + w, cy + r, s * 0.06f, s * 0.06f, p)
                canvas.drawLine(cx - r * 0.3f, cy - r * 0.95f, cx + r * 0.3f, cy - r * 0.95f, p)
            }
            QuickOption.EDIT -> {
                canvas.drawLine(cx - r * 0.7f, cy + r * 0.7f, cx + r * 0.6f, cy - r * 0.6f, p)
                canvas.drawLine(cx - r * 0.7f, cy + r * 0.7f, cx - r * 0.75f, cy + r * 0.2f, p)
            }
            QuickOption.RENAME -> {
                // a "T" on a text line
                canvas.drawLine(cx - r * 0.7f, cy - r * 0.75f, cx + r * 0.7f, cy - r * 0.75f, p)
                canvas.drawLine(cx, cy - r * 0.75f, cx, cy + r * 0.45f, p)
                canvas.drawLine(cx - r, cy + r * 0.9f, cx + r, cy + r * 0.9f, p)
            }
            QuickOption.STYLE -> {
                // half-filled circle, like a contrast control
                canvas.drawCircle(cx, cy, r, p)
                p.style = Paint.Style.FILL
                canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 90f, 180f, true, p)
                p.style = Paint.Style.STROKE
            }
            QuickOption.BUBBLE -> {
                // a bubble with a smaller one budding off it
                canvas.drawCircle(cx - r * 0.18f, cy + r * 0.18f, r * 0.72f, p)
                canvas.drawCircle(cx + r * 0.68f, cy - r * 0.68f, r * 0.26f, p)
            }
            QuickOption.WIDGETS -> {
                // a 2×2 grid of rounded tiles
                val g = r * 0.16f
                val cr = s * 0.07f
                canvas.drawRoundRect(cx - r, cy - r, cx - g, cy - g, cr, cr, p)
                canvas.drawRoundRect(cx + g, cy - r, cx + r, cy - g, cr, cr, p)
                canvas.drawRoundRect(cx - r, cy + g, cx - g, cy + r, cr, cr, p)
                canvas.drawRoundRect(cx + g, cy + g, cx + r, cy + r, cr, cr, p)
            }
            QuickOption.INFO -> {
                val rr = s * 0.3f
                p.strokeWidth = s * 0.06f
                canvas.drawCircle(cx, cy, rr, p)
                canvas.drawLine(cx, cy - rr * 0.1f, cx, cy + rr * 0.5f, p)
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy - rr * 0.45f, s * 0.035f, p)
                p.style = Paint.Style.STROKE
            }
        }
    }
}
