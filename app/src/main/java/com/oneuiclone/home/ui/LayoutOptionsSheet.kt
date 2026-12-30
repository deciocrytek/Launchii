package com.oneuiclone.home.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.motion.Easing

/**
 * Edit mode › Layout (0.352, mockup 5E): a sheet over Home with the layout's options: Grid (− 4×6 +), Hide dock,
 * Hide search bar and page dots, Allow subdivisions. Home steps back into the space above it ([onProgress] 0..1,
 * Launcher scales it there) so each change shows as it's made: [onChange] rebuilds Home under the sheet.
 */
@SuppressLint("ViewConstructor")
class LayoutOptionsSheet(
    context: Context,
    private val dp: DeviceProfile,
    night: Boolean,
    title: String,
    accent: Int,
    private var options: Options,
    private val onChange: (Options) -> Unit,
    private val onProgress: (Float) -> Unit,
    private val onClosed: () -> Unit,
) : FrameLayout(context) {

    data class Options(val cols: Int, val rows: Int, val hideDock: Boolean, val hideSearch: Boolean, val halves: Boolean)

    private val fg = if (night) 0xFFF4F4F7.toInt() else 0xFF17171B.toInt()
    private val sub = if (night) 0xFF9EA0AA.toInt() else 0xFF6B6E78.toInt()
    private val line = if (night) 0x1FFFFFFF else 0x14000000
    private val chip = if (night) 0xFF2A2B31.toInt() else 0xFFEEF0F5.toInt()
    private val on = if (night) 0xFF7FA2FF.toInt() else 0xFF3E6FF2.toInt()
    private val sheet = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val progress = FloatValueHolder(0f)
    private var spring: SpringAnimation? = null
    private var closing = false
    private lateinit var gridValue: TextView
    private lateinit var gridSummary: TextView
    private val toggles = ArrayList<Pair<Toggle, TextView>>()

    init {
        isClickable = true
        sheet.background = GradientDrawable().apply {
            cornerRadii = floatArrayOf(dp.dp(30f), dp.dp(30f), dp.dp(30f), dp.dp(30f), 0f, 0f, 0f, 0f)
            setColor(if (night) 0xFF17171B.toInt() else 0xFFFFFFFF.toInt())
        }
        sheet.elevation = dp.dp(12f)
        sheet.isClickable = true
        sheet.setPadding(0, dp.dpi(10f), 0, dp.insets.bottom + dp.dpi(12f))
        sheet.addView(View(context).apply { background = GradientDrawable().apply { cornerRadius = dp.dp(2f); setColor(if (night) 0xFF4A4B52.toInt() else 0xFFC9CAD2.toInt()) } },
            LinearLayout.LayoutParams(dp.dpi(36f), dp.dpi(4f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp.dpi(22f), dp.dpi(14f), dp.dpi(22f), dp.dpi(6f)) }
        head.addView(View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) } },
            LinearLayout.LayoutParams(dp.dpi(10f), dp.dpi(10f)).apply { rightMargin = dp.dpi(10f) })
        head.addView(text("$title · space options", 19f, 650, fg).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        sheet.addView(head)

        // Grid: − 4×6 +
        val gridRow = row()
        val gridTexts = texts(gridRow)
        gridTexts.addView(text("Grid", 16.5f, 500, fg))
        gridSummary = text("", 13f, 400, sub)
        gridTexts.addView(gridSummary)
        val stepper = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = dp.dp(20f); setColor(chip) }
        }
        fun stepButton(t: String, d: Int) = text(t, 20f, 400, sub).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22808080), null,
                GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFFFFFFF.toInt()) })
            setOnClickListener { step(d) }
        }
        stepper.addView(stepButton("−", -1), LinearLayout.LayoutParams(dp.dpi(40f), dp.dpi(40f)))
        gridValue = text("", 16f, 650, fg).apply { gravity = Gravity.CENTER }
        stepper.addView(gridValue, LinearLayout.LayoutParams(dp.dpi(46f), dp.dpi(40f)))
        stepper.addView(stepButton("+", 1), LinearLayout.LayoutParams(dp.dpi(40f), dp.dpi(40f)))
        gridRow.addView(stepper)
        sheet.addView(gridRow)

        addToggle("Hide dock", { if (it.hideDock) "Its row now holds apps and widgets" else "The dock's row can hold apps instead" },
            { it.hideDock }) { o, v -> o.copy(hideDock = v) }
        addToggle("Hide search bar and page dots", { if (!it.hideSearch) "With the dock hidden, its room holds apps too" else if (it.hideDock) "Its room now holds apps too" else "Its room holds apps once the dock is hidden" },
            { it.hideSearch }) { o, v -> o.copy(hideSearch = v) }
        addToggle("Allow subdivisions", { if (it.halves) "Apps and widgets can sit half a space over. Same size." else "Off: whole spaces only" },
            { it.halves }) { o, v -> o.copy(halves = v) }
        refresh(animate = false)

        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        sheet.visibility = View.INVISIBLE
    }

    private fun text(s: String, sp: Float, weight: Int, color: Int) = TextView(context).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, dp.dp(sp)); typeface = Fonts.ui(context, weight)
    }

    private fun row(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp.dpi(22f), dp.dpi(12f), dp.dpi(22f), dp.dpi(12f))
        minimumHeight = dp.dpi(68f)
    }

    private fun texts(row: LinearLayout) = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }.also {
        row.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp.dpi(12f) })
    }

    private fun addToggle(title: String, summary: (Options) -> String, get: (Options) -> Boolean, set: (Options, Boolean) -> Options) {
        sheet.addView(View(context).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, dp.dpi(0.7f))).apply {
            leftMargin = dp.dpi(22f); rightMargin = dp.dpi(22f)
        })
        val r = row()
        val t = texts(r)
        t.addView(text(title, 16.5f, 500, fg))
        val s = text("", 13f, 400, sub)
        t.addView(s)
        val tg = Toggle(context, dp, on, if (fg == 0xFFF4F4F7.toInt()) 0xFF4A4B52.toInt() else 0xFFC9CAD2.toInt())
        r.addView(tg, LinearLayout.LayoutParams(dp.dpi(46f), dp.dpi(26f)))
        r.isClickable = true
        r.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x14808080), null, null)
        r.setOnClickListener {
            options = set(options, !get(options))
            refresh(animate = true)
            onChange(options)
        }
        tg.tag = Triple(summary, get, s)
        toggles += tg to s
        sheet.addView(r)
    }

    @Suppress("UNCHECKED_CAST")
    private fun refresh(animate: Boolean) {
        val extra = com.oneuiclone.home.model.Layouts.extraRows(options.hideDock, options.hideSearch)
        gridValue.text = "${options.cols}×${options.rows}"
        val total = "${options.cols * (if (options.halves) 2 else 1)}×${(options.rows + extra) * (if (options.halves) 2 else 1)}"
        gridSummary.text = when {
            extra == 2 -> "${options.cols}×${options.rows + extra} with the dock and search bar hidden"
            extra == 1 -> "${options.cols}×${options.rows + extra} with the dock hidden"
            else -> "Rows and columns of apps"
        } + if (options.halves) " · $total half spaces" else ""
        for ((tg, s) in toggles) {
            val (summary, get, _) = tg.tag as Triple<(Options) -> String, (Options) -> Boolean, TextView>
            tg.set(get(options), animate)
            s.text = summary(options)
        }
    }

    private fun step(d: Int) {
        val i = GRIDS.indexOfFirst { it.first == options.cols && it.second == options.rows }.let { if (it < 0) 1 else it }
        val n = (i + d).coerceIn(0, GRIDS.size - 1)
        if (n == i) { performHapticFeedback(android.view.HapticFeedbackConstants.REJECT); return }
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        options = options.copy(cols = GRIDS[n].first, rows = GRIDS[n].second)
        gridValue.animate().cancel()
        gridValue.alpha = 0.3f; gridValue.translationY = dp.dp(if (d > 0) 6f else -6f)
        refresh(animate = true)
        gridValue.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(Easing.STANDARD).start()
        onChange(options)
    }

    /** The sheet's height once laid out (Home fits itself above it). */
    fun sheetHeight(): Int {
        if (sheet.height > 0) return sheet.height
        sheet.measure(MeasureSpec.makeMeasureSpec(dp.widthPx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        return sheet.measuredHeight
    }

    fun open() {
        val h = sheetHeight().toFloat()
        sheet.translationY = h
        sheet.visibility = View.VISIBLE
        animateTo(1f)
    }

    /** Gone at once (Home stopped): the spring stops, so it can't scale Home again afterwards. */
    fun dismissNow() {
        closing = true
        spring?.cancel()
    }

    fun close() {
        if (closing) return
        closing = true
        animateTo(0f)
    }

    private fun animateTo(t: Float) {
        spring?.cancel()
        val h = sheetHeight().toFloat()
        spring = SpringAnimation(progress).apply {
            spring = SpringForce(t).setStiffness(if (t > 0f) 420f else 700f).setDampingRatio(if (t > 0f) 0.86f else 1f)
            setStartValue(progress.value)
            setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE)
            addUpdateListener { _, v, _ ->
                sheet.translationY = h * (1f - v)
                onProgress(v.coerceIn(0f, 1.05f))
            }
            addEndListener { _, _, _, _ -> if (t == 0f) onClosed() }
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // a tap on Home above the sheet puts it away
        if (event.actionMasked == MotionEvent.ACTION_UP) close()
        return true
    }

    /** One UI switch: the knob slides across as the track fills. */
    private class Toggle(context: Context, private val dp: DeviceProfile, private val onColor: Int, private val offColor: Int) : View(context) {
        private var t = 0f
        private var anim: android.animation.ValueAnimator? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        fun set(v: Boolean, animate: Boolean) {
            val to = if (v) 1f else 0f
            anim?.cancel()
            if (!animate) { t = to; invalidate(); return }
            anim = android.animation.ValueAnimator.ofFloat(t, to).apply {
                duration = 220; interpolator = Easing.STANDARD
                addUpdateListener { t = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            p.color = blend(offColor, onColor, t)
            c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
            p.color = 0xFFFFFFFF.toInt()
            val r = h / 2 - dp.dp(3f)
            val cx = h / 2 + (w - h) * t
            c.drawCircle(cx, h / 2, r, p)
        }

        private fun blend(a: Int, b: Int, f: Float): Int {
            fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - f) + ((b shr s) and 0xFF) * f).toInt() shl s
            return ch(24) or ch(16) or ch(8) or ch(0)
        }
    }

    companion object {
        /** The grids Settings › Layout offers, in stepper order. */
        val GRIDS = listOf(4 to 5, 4 to 6, 5 to 5, 5 to 6)
    }
}
