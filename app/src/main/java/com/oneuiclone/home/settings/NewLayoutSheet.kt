package com.oneuiclone.home.settings

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.oneuiclone.home.model.Layouts
import com.oneuiclone.home.motion.Easing
import com.oneuiclone.home.ui.Fonts

/**
 * New layout (0.352: mockup 2B's sheet from the bottom with 3B's options): a big name field, the empty page it starts
 * as (a dashed grid, or the in-use layout's picture with Copy of …), Start from Blank page / Copy of …, and a
 * symbol (shown on the 2×2 widget). Create hands back the name, symbol and whether to copy. The sheet rides up with
 * the keyboard; a tap above it or Cancel slides it away.
 *
 * Also the rename sheet ([renaming]): the same name and symbol, no Start from.
 */
@SuppressLint("ViewConstructor")
class NewLayoutSheet(
    context: Context,
    private val night: Boolean,
    private val accent: Int,
    private val slot: Int,
    private val cols: Int,
    private val rows: Int,
    private val copyName: String,
    private val copyThumb: Bitmap?,
    private val renaming: Layouts.Layout? = null,
    private val onDone: (name: String, symbol: String, copy: Boolean) -> Unit,
    private val onClosed: () -> Unit,
) : FrameLayout(context) {

    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).toInt()
    private val fg = if (night) 0xFFF4F4F7.toInt() else 0xFF141418.toInt()
    private val sub = if (night) 0xFF9A9CA6.toInt() else 0xFF73757F.toInt()
    private val chip = if (night) 0xFF26272D.toInt() else 0xFFEEF0F5.toInt()
    private val line = if (night) 0xFF34353C.toInt() else 0xFFE3E4EA.toInt()
    private val sheet = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val dim = View(context).apply { setBackgroundColor(Color.BLACK); alpha = 0f }
    private val field = EditText(context)
    private var symbol = renaming?.symbol ?: SUGGESTED[slot.coerceIn(0, SUGGESTED.size - 1)]
    private var copy = false
    private val symbolViews = ArrayList<Pair<String, View>>()
    private val startViews = ArrayList<View>()
    private lateinit var preview: Preview
    private val shown = FloatValueHolder(0f)
    private var spring: SpringAnimation? = null
    private var closing = false
    private var imeLift = 0f

    init {
        isClickable = true
        addView(dim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        dim.setOnClickListener { close() }
        sheet.background = GradientDrawable().apply {
            cornerRadii = floatArrayOf(dp(30f).toFloat(), dp(30f).toFloat(), dp(30f).toFloat(), dp(30f).toFloat(), 0f, 0f, 0f, 0f)
            setColor(if (night) 0xFF17171B.toInt() else Color.WHITE)
        }
        sheet.elevation = 16f * d
        sheet.isClickable = true
        sheet.setPadding(dp(20f), dp(10f), dp(20f), dp(18f))
        sheet.addView(View(context).apply { background = GradientDrawable().apply { cornerRadius = 2f * d; setColor(line) } },
            LinearLayout.LayoutParams(dp(36f), dp(4f)).apply { gravity = Gravity.CENTER_HORIZONTAL })

        // header: New layout · Card n of 4 · Create
        val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(text(if (renaming != null) "Rename space" else "New space", 19f, 650, fg))
        if (renaming == null) head.addView(text("Card ${slot + 1} of ${Layouts.MAX}", 13f, 450, sub),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10f) })
        else head.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(text(if (renaming != null) "Save" else "Create", 14.5f, 650, Color.WHITE).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16f), 0, dp(16f), 0)
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), GradientDrawable().apply { cornerRadius = dp(18f).toFloat(); setColor(accent) }, null)
            setOnClickListener { done() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36f)))
        sheet.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) })

        // the empty page | name, start from
        val body = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        if (renaming == null) {
            preview = Preview(context)
            val pw = dp(92f)
            body.addView(preview, LinearLayout.LayoutParams(pw, (pw * resources.displayMetrics.heightPixels / resources.displayMetrics.widthPixels.toFloat()).toInt()).apply { rightMargin = dp(16f) })
        }
        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        right.addView(label("NAME"))
        field.apply {
            setText(renaming?.name ?: "")
            hint = renaming?.name ?: SUGGESTED_NAMES[slot.coerceIn(0, SUGGESTED_NAMES.size - 1)]
            setHintTextColor(if (night) 0x55FFFFFF else 0x44000000)
            setTextColor(fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f)
            typeface = Fonts.ui(context, 620)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(android.text.InputFilter.LengthFilter(16))
            background = UnderlineDrawable(accent, 2f * d)
            setPadding(0, dp(2f), 0, dp(6f))
            setOnEditorActionListener { _, _, _ -> done(); true }
            setSelection(text.length)
        }
        right.addView(field, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (renaming == null) {
            right.addView(label("START FROM").apply { setPadding(0, dp(14f), 0, 0) })
            right.addView(startOption("Blank page", "Nothing on it yet", false))
            right.addView(startOption("Copy of $copyName", "Its apps, folders and widgets", true))
        }
        body.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        sheet.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14f) })

        // symbol
        sheet.addView(label("SYMBOL · shown on the 2×2 widget").apply { setPadding(0, dp(16f), 0, dp(8f)) })
        val syms = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        Layouts.SYMBOLS.forEachIndexed { i, (name, _) ->
            val v = SymbolButton(context, name)
            v.setOnClickListener { pickSymbol(name) }
            syms.addView(v, LinearLayout.LayoutParams(0, dp(38f), 1f))
            symbolViews += name to v
        }
        sheet.addView(syms, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38f)))
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        sheet.visibility = View.INVISIBLE
        refresh()

        // the keyboard: the sheet rides up with it, frame by frame
        setWindowInsetsAnimationCallback(object : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onProgress(insets: WindowInsets, running: MutableList<WindowInsetsAnimation>): WindowInsets {
                imeLift = imeOf(insets); place(); return insets
            }
        })
        setOnApplyWindowInsetsListener { _, insets -> imeLift = imeOf(insets); place(); insets }
    }

    private fun imeOf(insets: WindowInsets): Float {
        val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
        val nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        sheet.setPadding(sheet.paddingLeft, sheet.paddingTop, sheet.paddingRight, dp(18f) + if (ime > 0) 0 else nav)
        // the sheet's bottom is the screen's (behind the navigation bar): it rises by the keyboard's full height
        return ime.coerceAtLeast(0).toFloat()
    }

    private fun place() {
        val h = sheet.height.takeIf { it > 0 }?.toFloat() ?: return
        sheet.translationY = h * (1f - shown.value) - imeLift
    }

    private fun text(s: String, sp: Float, w: Int, c: Int) = TextView(context).apply {
        text = s; setTextColor(c); setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); typeface = Fonts.ui(context, w)
    }

    private fun label(s: String) = text(s, 12f, 650, sub).apply { letterSpacing = 0.03f }

    private fun startOption(title: String, detail: String, isCopy: Boolean): View {
        val v = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            isClickable = true
            setOnClickListener { copy = isCopy; refresh(); preview.invalidate() }
            tag = isCopy
        }
        v.addView(text(title, 14.5f, 650, fg).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        v.addView(text(detail, 12f, 400, sub))
        startViews += v
        return v.also {
            it.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) }
        }
    }

    private fun pickSymbol(name: String) {
        if (symbol == name) return
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        symbol = name
        refresh()
        symbolViews.firstOrNull { it.first == name }?.second?.let { v ->
            v.scaleX = 0.8f; v.scaleY = 0.8f
            v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(android.view.animation.OvershootInterpolator(2.4f)).start()
        }
    }

    private fun refresh() {
        for ((n, v) in symbolViews) { (v as SymbolButton).on = n == symbol; v.invalidate() }
        for (v in startViews) {
            val on = v.tag == copy
            v.background = GradientDrawable().apply {
                cornerRadius = 13f * d
                if (on) { setStroke(dp(2f), accent); setColor(Color.TRANSPARENT) } else { setStroke(maxOf(1, dp(1f)), line); setColor(Color.TRANSPARENT) }
            }
        }
    }

    private fun done() {
        if (closing) return
        val name = field.text.toString().trim().ifEmpty { field.hint?.toString() ?: "" }
        onDone(name, symbol, copy)
        close()
    }

    fun open() {
        sheet.visibility = View.VISIBLE
        sheet.post {
            place()
            animateTo(1f)
            dim.animate().alpha(if (night) 0.55f else 0.4f).setDuration(220).setInterpolator(Easing.STANDARD).start()
            field.requestFocus()
            field.postDelayed({ context.getSystemService(InputMethodManager::class.java)?.showSoftInput(field, 0) }, 120)
        }
    }

    fun close() {
        if (closing) return
        closing = true
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
        dim.animate().alpha(0f).setDuration(220).setInterpolator(Easing.STANDARD).start()
        animateTo(0f)
    }

    private fun animateTo(t: Float) {
        spring?.cancel()
        spring = SpringAnimation(shown).apply {
            spring = SpringForce(t).setStiffness(if (t > 0f) 450f else 800f).setDampingRatio(if (t > 0f) 0.85f else 1f)
            setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE)
            addUpdateListener { _, _, _ -> place() }
            addEndListener { _, _, _, _ -> if (t == 0f) onClosed() }
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true

    /** The page it starts as: a dashed grid on a soft tint, or the in-use layout's picture with Copy of. */
    private inner class Preview(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.3f * d; color = 0x99FFFFFF.toInt()
            pathEffect = DashPathEffect(floatArrayOf(3.5f * d, 3f * d), 0f)
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val r = 16f * d
            val box = RectF(0f, 0f, w, h)
            c.save()
            c.clipPath(android.graphics.Path().apply { addRoundRect(box, r, r, android.graphics.Path.Direction.CW) })
            if (copy && copyThumb != null) {
                val s = maxOf(w / copyThumb.width, h / copyThumb.height)
                val dw = copyThumb.width * s; val dh = copyThumb.height * s
                c.drawBitmap(copyThumb, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), p)
            } else {
                p.shader = android.graphics.LinearGradient(0f, 0f, w, h, blend(accent, 0.55f), blend(accent, 0.2f), android.graphics.Shader.TileMode.CLAMP)
                c.drawRect(box, p); p.shader = null
                val padX = 8f * d; val padT = 16f * d; val padB = 22f * d; val gap = 4f * d
                val cw = (w - padX * 2 - gap * (cols - 1)) / cols
                val ch = (h - padT - padB - gap * (rows - 1)) / rows
                for (y in 0 until rows) for (x in 0 until cols) {
                    val l = padX + x * (cw + gap); val t = padT + y * (ch + gap)
                    c.drawRoundRect(l, t, l + cw, t + ch, 6f * d, 6f * d, dash)
                }
            }
            c.restore()
        }
        private fun blend(c: Int, k: Float): Int {
            fun ch(s: Int) = ((((c shr s) and 0xFF) * k) + 255 * (1 - k) * (if (night) 0.15f else 0.9f)).toInt().coerceIn(0, 255) shl s
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }
    }

    private inner class SymbolButton(context: Context, private val name: String) : View(context) {
        var on = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val gOn = GlyphDrawable(Layouts.symbolPath(name), Color.WHITE, dp(19f))
        private val gOff = GlyphDrawable(Layouts.symbolPath(name), fg, dp(19f))
        init { isClickable = true; contentDescription = name }
        override fun onDraw(c: Canvas) {
            val r = minOf(width, height) / 2f
            p.color = if (on) accent else chip
            c.drawCircle(width / 2f, height / 2f, r, p)
            val g = dp(9.5f)
            (if (on) gOn else gOff).apply { setBounds(width / 2 - g, height / 2 - g, width / 2 + g, height / 2 + g) }.draw(c)
        }
    }

    /** The name field's accent underline. */
    private class UnderlineDrawable(private val color: Int, private val w: Float) : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@UnderlineDrawable.color }
        override fun draw(c: Canvas) { c.drawRect(bounds.left.toFloat(), bounds.bottom - w, bounds.right.toFloat(), bounds.bottom.toFloat(), p) }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    companion object {
        /** A new layout's symbol and placeholder name by its slot. */
        private val SUGGESTED = listOf("home", "work", "sun", "moon")
        private val SUGGESTED_NAMES = listOf("Home", "Work", "Weekend", "Night")
    }
}
