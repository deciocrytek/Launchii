package com.oneuiclone.home.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.view.Gravity
import com.oneuiclone.home.model.Layouts
import com.oneuiclone.home.settings.GlyphDrawable
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.motion.Easing
import kotlin.math.roundToInt

/**
 * One UI 9 "Finder" entry on the Home screen: a small glass pill left of the page dots. Tapping it grows
 * into the apps-screen search bar, so its geometry is exposed as an [AppsSearch.Origin]. With no [icon] it is
 * also the text-only Update pill left of it ([com.oneuiclone.home.AppUpdate]).
 */
@SuppressLint("ViewConstructor")
class HomeSearchButton(
    context: Context,
    private val dp: DeviceProfile,
    label: String,
    private val icon: ((Canvas, Float, Float, Float, Paint) -> Unit)? = MagnifierView::draw,
) : FrameLayout(context) {

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * resources.displayMetrics.scaledDensity
        typeface = Fonts.ui(context, 400)
    }
    /** Measures labels at full size, whatever [scale] draws them at. */
    private val fullText = Paint(text)
    /** 1, or [SearchRowSize.SCALE] for everything in the split pill. */
    private var scale = 1f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp.dp(1f)
    }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    /**
     * Folder glass (as a folder set to Style › Blur): the blurred wallpaper behind the pill under the folder colour
     * at [glassFill]. Fixed to the window, so the pill redraws whenever it moves on screen.
     */
    var glass: WidgetGlass? = null
        set(v) {
            if (field === v) return
            if (isAttachedToWindow) { field?.views?.remove(this); v?.views?.add(this) }
            field = v; applyColors(); invalidate()
        }
    /** The same tint as a standard, uncustomized folder, including the active icon theme. */
    var folderTint = FolderIconView.defaultGlassTint
        set(v) { field = v; applyColors(); invalidate() }
    var darkInk = false
        set(v) { if (field != v) { field = v; applyColors(); invalidate() } }

    /** [darkInk], but on a solid tint (Pixel Match's plate hides the wallpaper) whichever reads on that. */
    private val inkDark get() = if (glass != null && android.graphics.Color.alpha(folderTint) == 255)
        androidx.core.graphics.ColorUtils.calculateLuminance(folderTint) > .4 else darkInk

    private val glassPaint = GlassPaint()
    private val toWindow = android.graphics.Matrix()
    private val drawnAt = android.graphics.Matrix()
    private val moved = android.view.ViewTreeObserver.OnPreDrawListener {
        if (glass != null && GlassMoves.moved(this, toWindow, drawnAt)) invalidate()
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        glass?.views?.add(this)
        viewTreeObserver.addOnPreDrawListener(moved)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(moved)
        glass?.views?.remove(this)
        super.onDetachedFromWindow()
    }

    private var spaceCount = 0
    private var split: SearchRowSize? = null
    private var chip: TextView? = null
    private var searchTarget: View? = null
    internal val compact get() = split?.compact == true
    private val searchWidth get() = split?.let { dp.dpi(it.search) } ?: pillWidth(label)
    /** The view's height: the split pill is drawn [plateInset] in from it, so its buttons stay 48dp tall to the finger. */
    val touchHeight get() = if (split == null) dp.dpi(32f) else dp.indicatorAreaHeight.coerceIn(dp.dpi(34f), dp.dpi(48f))
    /** Whole pixels, so the search bar it grows into lands exactly on it. */
    val plateInset get() = if (split == null) 0 else (touchHeight * (1f - SearchRowSize.SCALE) / 2f).roundToInt()
    /** The pill as drawn. */
    val pillHeight get() = touchHeight - 2 * plateInset
    private val chipGap get() = dp.dp(4f) * scale

    /** Two real buttons, each with its own keyboard and TalkBack focus, on a single glass background. */
    fun configure(spaces: List<Layouts.Layout>, active: Int, pages: Int, updateWidth: Int, preferCompact: Boolean,
                  onSearch: () -> Unit, onSpaces: () -> Unit) {
        spaceCount = spaces.size
        if (spaceCount < 2) {
            setOnClickListener { onSearch() }
            return
        }
        scale = SearchRowSize.SCALE
        text.textSize = fullText.textSize * scale
        val index = spaces.indexOfFirst { it.id == active }.coerceAtLeast(0)
        val space = spaces[index]
        val accent = SpaceInk.of(context, spaces, active)[index]
        isClickable = false
        isFocusable = false
        contentDescription = null
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        searchTarget = View(context).apply {
            contentDescription = label
            isFocusable = true
            setOnClickListener { onSearch() }
        }.also { addView(it, LayoutParams(1, LayoutParams.MATCH_PARENT)) }
        chip = TextView(context).apply {
            text = space.name
            contentDescription = "Switch space, ${space.name}"
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            textDirection = TEXT_DIRECTION_FIRST_STRONG
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, dp.dp(14f) * scale)
            typeface = Fonts.ui(context, 600)
            setTextColor(accent)
            compoundDrawablePadding = dp.dpi(5f * scale)
            setPadding(dp.dpi(SearchRowSize.CHIP_PADDING), 0, dp.dpi(SearchRowSize.CHIP_PADDING), 0)
            isFocusable = true
            setOnClickListener { onSpaces() }
        }.also { addView(it, LayoutParams(1, LayoutParams.MATCH_PARENT)) }
        tint = accent
        symbolPath = Layouts.symbolPath(space.symbol)
        showExpanded(false)
        applyColors()
        fit(pages, updateWidth, preferCompact)
    }

    fun showExpanded(expanded: Boolean) {
        val button = chip ?: return
        this.expanded = expanded
        paintChip(button)
        button.stateDescription = if (expanded) "Expanded" else "Collapsed"
    }

    /**
     * The chip's name, symbol and chevron in its ink (darkened over a bright wallpaper). The glyphs are drawn anew in
     * it rather than tinted: GlyphDrawable ignores a tint list, which left the symbol in the ink it was first given.
     */
    private fun paintChip(button: TextView) {
        val ink = if (inkDark) androidx.core.graphics.ColorUtils.blendARGB(tint, 0xFF151019.toInt(), .83f) else tint
        button.setTextColor(ink)
        val chevron = if (expanded) "M6,15l6,-6 6,6 -1.4,1.4L12,11.8 7.4,16.4Z" else "M6,9l6,6 6,-6 -1.4,-1.4L12,12.2 7.4,7.6Z"
        button.setCompoundDrawablesWithIntrinsicBounds(symbolPath?.let { GlyphDrawable(it, ink, dp.dpi(18f * scale)) }, null,
            GlyphDrawable(chevron, ink, dp.dpi(15f * scale)), null)
    }

    private var symbolPath: String? = null
    private var expanded = false

    private fun selectable() = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x35ffffff), null,
        android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp.dp(25f); setColor(-1) })

    private fun inset(d: android.graphics.drawable.Drawable) = android.graphics.drawable.InsetDrawable(d, 0, plateInset, 0, plateInset)

    private var tint = 0

    /** The space chip's ink ([SpaceInk]), again after the wallpaper changed. */
    fun setSpaceInk(ink: Int) {
        val button = chip ?: return
        if (tint == ink) return
        tint = ink
        applyColors()
        invalidate()
    }

    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun fit(pages: Int, updateWidth: Int, preferCompact: Boolean) {
        val target = searchTarget ?: return
        val dots = if (pages > 1) pages * dp.indicatorSlotPx * .7f / dp.density + 6f else 0f
        val update = if (updateWidth > 0) updateWidth / dp.density + 6f else 0f
        val next = SearchRowSize.fit(dp.widthPx / dp.density, spaceCount, pillWidth(label) / dp.density, update, dots, preferCompact)
        if (next == split) return
        val first = split == null
        split = next
        if (first) {
            // the ripples stay on the drawn pill, not the taller touch area
            target.background = inset(selectable())
            chip!!.foreground = inset(selectable())
        }
        target.layoutParams = LayoutParams(searchWidth, LayoutParams.MATCH_PARENT, Gravity.LEFT)
        chip!!.layoutParams = LayoutParams(dp.dpi(next.space) - chipGap.roundToInt(), LayoutParams.MATCH_PARENT, Gravity.LEFT).apply {
            leftMargin = searchWidth
        }
        invalidate()
    }

    fun searchBounds(): android.graphics.Rect {
        val xy = IntArray(2)
        getLocationOnScreen(xy)
        return android.graphics.Rect(xy[0], xy[1], xy[0] + searchWidth, xy[1] + height)
    }
    private val glyphLeft get() = dp.dp(12f) * scale
    private val glyphBox get() = dp.dp(16f) * scale
    /** After the glyph, or as far in as the end padding when there is none, so the label sits centred. */
    private val textStart get() = (if (icon != null) dp.dp(12f + 16f + 6f) else dp.dp(14f)) * scale
    var label = label
        set(v) { if (field != v) { field = v; contentDescription = v; invalidate() } }
    /** The width [label] needs; the owner resizes the view to it. */
    val pillWidth get() = searchWidth + (split?.let { dp.dpi(it.space) } ?: 0)
    /** The width a pill of its own gives [label], before the split pill's [scale]. */
    fun pillWidth(label: String) = (textStart / scale + fullText.measureText(label) + dp.dp(14f)).toInt()
    /** 0..1 fills the pill from the left (a download), or < 0 for none. */
    var progress = -1f
        set(v) { if (field != v) { field = v; invalidate() } }
    private val progressFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }

    init {
        setWillNotDraw(false)
        isClickable = true
        contentDescription = label
        applyColors()
    }

    private fun applyColors() {
        val c = SearchColors.of(context)
        fill.color = if (glass != null) folderTint else c.homePill
        border.color = c.stroke
        text.color = when {
            glass == null -> c.hint
            inkDark -> 0xE61C1C1E.toInt()
            else -> GLASS_INK
        }
        glyph.color = text.color
        chip?.let { paintChip(it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        invalidate()
    }

    companion object {
        const val GLASS_INK = 0xE6FFFFFF.toInt()
    }

    /** The pill as the search bar's start / end state; [left]/[top] are this view's root coordinates at rest. */
    fun origin(left: Float, top: Float, fade: Boolean = false) = AppsSearch.Origin(
        RectF(left, top + plateInset, left + pillWidth, top + plateInset + pillHeight), fill.color, border.color, 0f,
        iconLeft(), glyphBox, if (compact) iconLeft() + glyphBox + dp.dp(6f) * scale else labelLeft(),
        text.textSize, glass, if (glass != null) text.color else null, fade,
        spaceButton = if (!fade && split != null) this else null,
    )

    private fun iconLeft() = if (compact) (searchWidth - glyphBox) / 2f else glyphLeft + labelLeft() - textStart
    private fun labelLeft() = textStart + (searchWidth - pillWidth(label) * scale) / 2f

    private fun drawChipPlate(canvas: Canvas) {
        val gap = chipGap
        rect.set(searchWidth.toFloat(), plateInset + gap, width - gap, height - plateInset - gap)
        val radius = rect.height() / 2f
        chipPaint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(tint, 40)
        canvas.drawRoundRect(rect, radius, radius, chipPaint)
        canvas.drawRoundRect(rect, radius, radius, border)
    }

    /** Draw the same chip at the moving bar's trailing edge. drawChild accounts for the single-line
     * label's internal scroll offset, including centered text and ellipsized Space names. */
    internal fun drawSpace(canvas: Canvas, barWidth: Int, barHeight: Int, opacity: Float) {
        val button = chip ?: return
        if (opacity <= 0f || button.width == 0) return
        val saved = canvas.save()
        canvas.translate((barWidth - width).toFloat(), (barHeight - height) / 2f)
        if (opacity < 1f) canvas.saveLayerAlpha(searchWidth - border.strokeWidth, 0f,
            width.toFloat(), height.toFloat(), (opacity * 255).toInt())
        drawChipPlate(canvas)
        drawChild(canvas, button, drawingTime)
        canvas.restoreToCount(saved)
    }

    override fun onDraw(canvas: Canvas) {
        val inset = dp.dp(0.5f)
        rect.set(inset, plateInset + inset, width - inset, height - plateInset - inset)
        val r = rect.height() / 2f
        drawnAt.reset(); transformMatrixToGlobal(drawnAt)
        if (glassPaint.aim(glass, drawnAt, canvas.isHardwareAccelerated)) canvas.drawRoundRect(rect, r, r, glassPaint.paint)
        canvas.drawRoundRect(rect, r, r, fill)
        if (progress >= 0f) {
            canvas.save()
            canvas.clipRect(rect.left, rect.top, rect.left + rect.width() * progress, rect.bottom)
            canvas.drawRoundRect(rect, r, r, progressFill)
            canvas.restore()
        }
        canvas.drawRoundRect(rect, r, r, border)
        if (split != null) drawChipPlate(canvas)
        icon?.invoke(canvas, iconLeft(), (height - glyphBox) / 2f, glyphBox, glyph)
        if (compact) return
        val fm = text.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
        if (icon == null) {
            // While installing, the label may have less room than usual beside a compact Space chip.
            val labelWidth = text.measureText(label)
            val scale = ((width - dp.dp(12f)) / labelWidth).coerceIn(0f, 1f)
            canvas.save()
            canvas.scale(scale, 1f, width / 2f, height / 2f)
            canvas.drawText(label, (width - labelWidth) / 2f, baseline, text)
            canvas.restore()
        } else canvas.drawText(label, labelLeft(), baseline, text)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(0.94f).scaleY(0.94f).setDuration(120).setInterpolator(Easing.BASIC).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Easing.BASIC).start()
        }
        return super.onTouchEvent(event)
    }
}

/** Search magnifier glyph; [draw] lets pills paint the identical shape at any size. */
class MagnifierView(context: Context, color: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; this.color = color
    }
    var color: Int
        get() = p.color
        set(v) { if (p.color != v) { p.color = v; invalidate() } }

    override fun onDraw(canvas: Canvas) = draw(canvas, 0f, 0f, width.toFloat(), p)

    companion object {
        fun draw(canvas: Canvas, left: Float, top: Float, s: Float, p: Paint) {
            p.strokeWidth = s * 0.085f
            val cr = s * 0.30f; val cx = left + s * 0.42f; val cy = top + s * 0.42f
            canvas.drawCircle(cx, cy, cr, p)
            canvas.drawLine(cx + cr * 0.72f, cy + cr * 0.72f, left + s * 0.86f, top + s * 0.86f, p)
        }
    }
}
