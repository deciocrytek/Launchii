package com.oneuiclone.home.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.motion.Easing
import com.oneuiclone.home.settings.GlyphDrawable
import com.oneuiclone.home.settings.Glyphs

/**
 * The 1×1 Layouts widget's list (0.352, mockup 4D): a frosted card that grows out of the widget, a row per layout
 * (a picture of its Home, its colour, name and what's on it; the one in use ticked), Edit, and New layout or
 * Layout settings at the foot. Home dims and steps back a little behind it ([onHome] 0..1), as for a pop-up folder.
 * A row's tap closes the card and hands its layout to [onPick].
 */
@SuppressLint("ViewConstructor")
class LayoutSwitchPanel(
    context: Context,
    private val dp: DeviceProfile,
    systemNight: Boolean,
    /** The widget's icon, in this view's coordinates. */
    private val anchor: Rect,
    entries: List<Entry>,
    canAdd: Boolean,
    private val searchBounds: Rect?,
    private val onSearch: () -> Unit,
    private val onIcons: () -> Unit,
    private val onPick: (Int) -> Unit,
    private val onEdit: () -> Unit,
    private val onNew: () -> Unit,
    private val onHome: (Float) -> Unit,
    private val onDismissed: () -> Unit,
    private val backdrop: ((Rect, (Bitmap) -> Unit) -> Unit)? = null,
) : FrameLayout(context) {

    /** [ink] is the space's name and symbol colour, from its wallpaper ([SpaceInk]). */
    class Entry(val id: Int, val name: String, val detail: String, val accent: Int, val symbol: String, val thumb: Bitmap?, val active: Boolean, val ink: Int)

    // The Home deck shares the dark glass and tinted symbols of its anchor in both system themes.
    private val night = searchBounds != null || systemNight
    private val fg = if (night) 0xFFF4F4F7.toInt() else 0xFF17171B.toInt()
    private val sub = if (night) 0xFFA4A6B0.toInt() else 0xFF5F6270.toInt()
    private val accentBlue = if (night) 0xFF8EA6FF.toInt() else 0xFF3E6FF2.toInt()
    private val tint = if (searchBounds != null) 0xDF211C2C.toInt() else if (night) 0xC7232328.toInt() else 0xC2F6F6FA.toInt()
    private val card = FrameLayout(context)
    private val backdropView = BlurBackdropView(context)
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val rows = ArrayList<View>()
    private var closing = false
    private var homeAnim: android.animation.ValueAnimator? = null
    private var homeT = 0f
    private val cardW = minOf(dp.dpi(if (searchBounds == null) 276f else 400f), dp.widthPx - dp.dpi(28f))

    init {
        clipChildren = false
        card.background = GradientDrawable().apply { cornerRadius = dp.dp(28f); setColor(tint) }
        card.clipToOutline = true
        card.elevation = dp.dp(6f)
        card.addView(backdropView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        card.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.setPadding(dp.dpi(8f), dp.dpi(6f), dp.dpi(8f), dp.dpi(6f))

        if (searchBounds != null) buildDeck(entries, canAdd) else buildList(entries, canAdd)
        addView(card, LayoutParams(cardW, LayoutParams.WRAP_CONTENT))
        card.visibility = View.INVISIBLE
    }

    private fun buildDeck(entries: List<Entry>, canAdd: Boolean) {
        val selected = entries.indexOfFirst { it.active }.coerceAtLeast(0)
        val accent = entries[selected].ink
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("Switch space", 18f, 650, fg), LinearLayout.LayoutParams(0, wrap, 1f))
        fun action(label: String, run: () -> Unit) = text(label, 14f, 600, accent).apply {
            gravity = Gravity.CENTER
            setPadding(dp.dpi(10f), 0, dp.dpi(10f), 0)
            background = pressable(dp.dp(22f))
            setOnClickListener { close(run) }
        }
        head.addView(action("Icons", onIcons).apply {
            setCompoundDrawablesWithIntrinsicBounds(GlyphDrawable(Glyphs.SHAPES, accent, dp.dpi(17f)), null, null, null)
            compoundDrawablePadding = dp.dpi(5f)
        }, LinearLayout.LayoutParams(wrap, dp.dpi(48f)))
        head.addView(action("Edit", onEdit), LinearLayout.LayoutParams(wrap, dp.dpi(48f)))
        head.setPadding(dp.dpi(10f), 0, dp.dpi(2f), 0)
        content.addView(head)
        val deck = LinearLayout(context)
        val slots = entries.size + if (canAdd && entries.size < 3) 1 else 0
        val w = ((cardW - dp.dpi(16f)) / slots - dp.dpi(14f)).coerceAtLeast(1)
        val h = minOf((w.toFloat() * dp.heightPx / dp.widthPx).toInt(), dp.dpi(216f),
            (anchor.top - dp.insets.top - dp.dpi(157f)).coerceAtLeast(dp.dpi(56f)))
        fun tile(e: Entry?) {
            val active = e?.active == true
            val ink = e?.ink ?: sub
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                contentDescription = e?.name ?: "New space"
                isSelected = active
                background = pressable(dp.dp(18f))
                setPadding(0, dp.dpi(7f), 0, dp.dpi(8f))
                setOnClickListener { if (e != null) pick(e) else close(onNew) }
            }
            val frame = FrameLayout(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp.dp(16f)
                    setColor(if (e != null) androidx.core.graphics.ColorUtils.setAlphaComponent(e.accent, 65) else 0x16808080)
                    setStroke(dp.dpi(if (active) 2f else 1f), if (active) accent else 0x44808080)
                }
                clipToOutline = true
            }
            frame.addView(ImageView(context).apply {
                background = GradientDrawable().apply { cornerRadius = dp.dp(12f) }
                clipToOutline = true
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (e?.thumb != null) setImageBitmap(e.thumb) else {
                    scaleType = ImageView.ScaleType.CENTER
                    val path = if (e == null) "M11,4h2v7h7v2h-7v7h-2v-7H4v-2h7z" else com.oneuiclone.home.model.Layouts.symbolPath(e.symbol)
                    setImageDrawable(GlyphDrawable(path, ink, dp.dpi(28f)))
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                val p = dp.dpi(3f); setMargins(p,p,p,p)
            })
            if (active) frame.addView(ImageView(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
                scaleType = ImageView.ScaleType.CENTER
                setImageDrawable(GlyphDrawable(Glyphs.CHECK, Color.BLACK, dp.dpi(16f)))
            }, LayoutParams(dp.dpi(23f), dp.dpi(23f), Gravity.TOP or Gravity.END).apply { topMargin = dp.dpi(8f); marginEnd = dp.dpi(8f) })
            column.addView(frame, LinearLayout.LayoutParams(w, h))
            column.addView(text(e?.name ?: "New", 13.5f, 600, ink).apply {
                if (e != null && paint.measureText(e.name) + dp.dp(23f) <= w) {
                    setCompoundDrawablesWithIntrinsicBounds(GlyphDrawable(com.oneuiclone.home.model.Layouts.symbolPath(e.symbol), ink, dp.dpi(16f)), null, null, null)
                    compoundDrawablePadding = dp.dpi(4f)
                }
                gravity = Gravity.CENTER_HORIZONTAL; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp.dpi(3f), dp.dpi(9f), dp.dpi(3f), 0)
            }, LinearLayout.LayoutParams(wrap, wrap))
            deck.addView(column, LinearLayout.LayoutParams(0, wrap, 1f))
            rows += column
        }
        entries.forEach { tile(it) }
        if (slots > entries.size) tile(null)
        content.addView(deck)
    }

    private fun buildList(entries: List<Entry>, canAdd: Boolean) {
        // header: Switch layout · Edit
        val header = FrameLayout(context)
        header.addView(text("Switch space", 14f, 650, fg), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = dp.dpi(10f) })
        header.addView(text("Edit", 13.5f, 620, accentBlue).apply {
            setPadding(dp.dpi(10f), dp.dpi(8f), dp.dpi(10f), dp.dpi(8f))
            background = pressable(dp.dp(14f))
            setOnClickListener { if (!closing) { close(); onEdit() } }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL))
        content.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp.dpi(42f)))

        val thumbW = dp.dpi(28f)
        val thumbH = (thumbW * dp.heightPx / dp.widthPx.toFloat()).toInt()
        for (e in entries) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp.dpi(9f), dp.dpi(7f), dp.dpi(12f), dp.dpi(7f))
                background = if (e.active) GradientDrawable().apply {
                    cornerRadius = dp.dp(18f); setColor(if (night) 0x1FFFFFFF else 0xCCFFFFFF.toInt())
                } else pressable(dp.dp(18f))
                isClickable = true
                setOnClickListener { pick(e) }
                contentDescription = e.name
            }
            val pic = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp.dp(6f); setColor(0x33808080) }
                e.thumb?.let { setImageBitmap(it) } ?: setImageDrawable(GlyphDrawable(com.oneuiclone.home.model.Layouts.symbolPath(e.symbol), sub, dp.dpi(14f)))
                if (e.thumb == null) scaleType = ImageView.ScaleType.CENTER
            }
            row.addView(pic, LinearLayout.LayoutParams(thumbW, thumbH))
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val nameRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            nameRow.addView(View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(e.accent) }
            }, LinearLayout.LayoutParams(dp.dpi(8f), dp.dpi(8f)).apply { rightMargin = dp.dpi(7f) })
            nameRow.addView(text(e.name, 16.5f, 650, fg).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            texts.addView(nameRow)
            texts.addView(text(e.detail, 12.5f, 400, sub).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp.dpi(1f) })
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp.dpi(12f) })
            if (e.active) row.addView(ImageView(context).apply {
                setImageDrawable(GlyphDrawable(Glyphs.CHECK, accentBlue, dp.dpi(21f)))
            }, LinearLayout.LayoutParams(dp.dpi(21f), dp.dpi(21f)).apply { leftMargin = dp.dpi(8f) })
            content.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            rows += row
        }

        content.addView(View(context).apply { setBackgroundColor(if (night) 0x1FFFFFFF else 0x14000000) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, dp.dpi(0.7f))).apply {
                leftMargin = dp.dpi(10f); rightMargin = dp.dpi(10f); topMargin = dp.dpi(6f); bottomMargin = dp.dpi(2f)
            })
        val foot = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp.dpi(12f), 0, dp.dpi(12f), 0)
            background = pressable(dp.dp(16f))
            isClickable = true
            setOnClickListener { if (!closing) { close(); if (canAdd) onNew() else onEdit() } }
        }
        foot.addView(ImageView(context).apply {
            setImageDrawable(GlyphDrawable(if (canAdd) "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z" else Glyphs.APPS, fg, dp.dpi(20f)))
        }, LinearLayout.LayoutParams(dp.dpi(20f), dp.dpi(20f)))
        foot.addView(text(if (canAdd) "New space" else "Spaces settings", 14.5f, 550, fg),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp.dpi(12f) })
        content.addView(foot, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp.dpi(46f)))
        rows += foot
    }

    private fun text(s: String, sp: Float, weight: Int, color: Int) = TextView(context).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, dp.dp(sp)); typeface = Fonts.ui(context, weight)
    }

    private fun pressable(radius: Float) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x26808080), null, GradientDrawable().apply { cornerRadius = radius; setColor(Color.WHITE) })

    /** Places the card by the widget (below it when there's room, else above) and grows it out of it. */
    fun open() {
        card.measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val h = card.measuredHeight
        val gap = dp.dpi(if (searchBounds != null) 21f else 10f)
        val below = anchor.bottom + gap + h < dp.heightPx - dp.insets.bottom - dp.dpi(12f)
        val top = if (below) anchor.bottom + gap else (anchor.top - gap - h).coerceAtLeast(dp.insets.top + dp.dpi(8f))
        val left = (anchor.centerX() - cardW / 2).coerceIn(dp.dpi(14f), dp.widthPx - dp.dpi(14f) - cardW)
        // an exact height: the blur behind the rows would otherwise stretch the card to the screen's foot
        (card.layoutParams as LayoutParams).apply { leftMargin = left; topMargin = top; height = h }
        card.requestLayout()
        // grows from the widget's edge nearest to it
        card.pivotX = (anchor.centerX() - left).toFloat().coerceIn(0f, cardW.toFloat())
        card.pivotY = if (below) 0f else h.toFloat()
        backdrop?.invoke(Rect(left, top, left + cardW, top + h)) { b ->
            backdropView.set(b, dp.dp(22f) * b.width / cardW.toFloat())
            backdropView.tint = tint                 // the frosted tint over the blurred Home, as the Home menu
        }
        card.visibility = View.VISIBLE
        card.alpha = 0f
        card.scaleX = 0.82f; card.scaleY = 0.82f
        card.animate().alpha(1f).setDuration(140).setInterpolator(Easing.STANDARD).start()
        spring(card, DynamicAnimation.SCALE_X, 1f)
        spring(card, DynamicAnimation.SCALE_Y, 1f)
        rows.forEachIndexed { i, r ->
            r.alpha = 0f; r.translationY = dp.dp(if (below) -8f else 8f)
            r.animate().alpha(1f).translationY(0f).setStartDelay(50L + i * 28L).setDuration(240).setInterpolator(Easing.STANDARD).start()
        }
        animateHome(1f, 240)
    }

    private fun spring(v: View, prop: DynamicAnimation.ViewProperty, to: Float) =
        SpringAnimation(v, prop, to).apply { spring = SpringForce(to).setStiffness(520f).setDampingRatio(0.78f) }.start()

    /** Home's dim (drawn here, under the card) and step back ([onHome]) to [to], then [end]. */
    private fun animateHome(to: Float, ms: Long, end: (() -> Unit)? = null) {
        homeAnim?.cancel()
        homeAnim = android.animation.ValueAnimator.ofFloat(homeT, to).apply {
            duration = ms
            interpolator = Easing.STANDARD
            addUpdateListener {
                homeT = it.animatedValue as Float
                setBackgroundColor(Color.argb((DIM * 255 * homeT).toInt(), 0, 0, 0))
                onHome(homeT)
            }
            if (end != null) addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) = end()
            })
            start()
        }
    }

    private fun pick(e: Entry) {
        if (closing) return
        if (!e.active) {
            // Start the Space switch immediately while the panel dissolves over it (one continuous motion, no pause).
            onPick(e.id)
            close(fast = true)
        } else {
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            close()
        }
    }

    /** Gone at once (Home stopped): nothing keeps animating Home afterwards. */
    fun dismissNow() {
        closing = true
        homeAnim?.removeAllListeners(); homeAnim?.cancel()
        card.animate().cancel()
        rows.forEach { it.animate().cancel() }
    }

    /** Shrinks the card back into the widget as Home comes forward again; gone ([onDismissed]) once both are done. */
    fun close(after: (() -> Unit)? = null) = close(fast = false, after = after)

    private fun close(fast: Boolean, after: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        rows.forEach { it.animate().cancel() }
        val cardMs = if (fast) 105L else 150L
        val homeMs = if (fast) 125L else 190L
        val targetScale = if (fast) 0.95f else 0.92f
        card.animate().alpha(0f).scaleX(targetScale).scaleY(targetScale).setStartDelay(0).setDuration(cardMs)
            .setInterpolator(Easing.STANDARD).start()
        animateHome(0f, homeMs) { onDismissed(); after?.invoke() }
    }

    companion object {
        /** Home's dim behind the card, as behind a pop-up folder. */
        private const val DIM = 0.2f
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            if (searchBounds?.contains(event.rawX.toInt(), event.rawY.toInt()) == true) close(onSearch) else close()
        }
        return true
    }
}
