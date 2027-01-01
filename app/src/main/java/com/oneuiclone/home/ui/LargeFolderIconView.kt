package com.oneuiclone.home.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.icons.IconShape
import com.oneuiclone.home.model.AppInfo
import com.oneuiclone.home.model.AppKey
import kotlin.math.roundToInt

/**
 * Pure geometry and slot-mapping rules for the 2×2 enlarged folder (3×3 One UI Satin Glow layout).
 * Kept free of Android framework calls so it can be verified directly by JVM unit tests.
 */
object LargeFolderLayout {
    const val GRID = 3
    const val MAX_SLOTS = GRID * GRID               // 9 slots in a 3×3 grid
    const val DIRECT_SLOTS_OVERFLOW = MAX_SLOTS - 1 // 8 direct icons + 9th slot 2×2 mini-cluster when > 9 apps
    const val MINI_SLOTS = 4                        // 2×2 mini-cluster in slot 8 holds apps 8..11
    const val MAX_SHOWN_APPS = DIRECT_SLOTS_OVERFLOW + MINI_SLOTS // 12 visible apps total

    // Keep the 420px design's 124px center spacing while shrinking just the icons by 5%.
    const val ICON_RATIO = 110f * 0.95f / 420f
    const val GAP_RATIO = 124f / 420f - ICON_RATIO
    const val CORNER_RATIO = 72f / 420f

    /** Mini-cluster (slot 8) inner padding and gap as shares of a single 3×3 slot's side. */
    const val MINI_PAD_RATIO = 0.12f
    const val MINI_GAP_RATIO = 0.075f

    data class Metrics(
        val side: Float,
        val left: Float,
        val top: Float,
        val cornerRadius: Float,
        val iconSide: Float,
        val gap: Float,
        val pad: Float,
    )

    /**
     * Computes the square container dimensions and position inside a 2×2 cell ([cellW]*2 × [cellH]*2).
     * Expands generously past the raw 2-icon footprint ([cellW] + [homeIconSize]) toward the full 2-column
     * width while maintaining a clean visual gutter to neighboring icons and aligning the bottom with Row 1
     * icons so the folder label sits on the same baseline as neighboring icon labels.
     */
    fun compute(
        cellW: Float,
        cellH: Float,
        homeIconSize: Float,
        labelBlockH: Float,
        showLabel: Boolean,
        minGutterPx: Float,
        topMarginPx: Float,
        bottomSnapExtraPx: Float,
    ): Metrics {
        val twoCellW = cellW * 2f
        val twoCellH = cellH * 2f
        val singleIconInsetX = ((cellW - homeIconSize) / 2f).coerceAtLeast(0f)
        val singleIconTop = ((cellH - (homeIconSize + if (showLabel) labelBlockH else 0f)) / 2f).coerceAtLeast(0f)

        // Neighboring column's icon starts at twoCellW + singleIconInsetX; keep at least gutter from it.
        val gutter = maxOf(minGutterPx, (cellW - homeIconSize) * 0.44f)
        val maxHalfW = (cellW + singleIconInsetX - gutter).coerceAtLeast((cellW + homeIconSize) / 2f)
        val maxW = maxHalfW * 2f

        val row1IconBottom = cellH + singleIconTop + homeIconSize
        val targetBottom = if (showLabel) {
            minOf(row1IconBottom + bottomSnapExtraPx, twoCellH - labelBlockH)
        } else {
            twoCellH - topMarginPx
        }
        val maxH = (targetBottom - topMarginPx).coerceAtLeast(homeIconSize * 1.6f)

        val side = minOf(maxW, maxH)
        val left = (twoCellW - side) / 2f
        val top = if (showLabel) {
            (targetBottom - side).coerceAtLeast(topMarginPx)
        } else {
            (twoCellH - side) / 2f
        }

        val iconSide = side * ICON_RATIO
        val gap = side * GAP_RATIO
        val pad = (side - (GRID * iconSide + (GRID - 1) * gap)) / 2f
        return Metrics(
            side = side,
            left = left,
            top = top,
            cornerRadius = side * CORNER_RATIO,
            iconSide = iconSide,
            gap = gap,
            pad = pad,
        )
    }

    fun hasOverflow(appCount: Int): Boolean = appCount > MAX_SLOTS

    /** Number of direct-launch app slots (0..8 for ≤9 apps; 0..7 when slot 8 is the 2×2 mini-cluster). */
    fun directSlotCount(appCount: Int): Int =
        if (hasOverflow(appCount)) DIRECT_SLOTS_OVERFLOW else appCount.coerceAtLeast(0)

    /** Total apps visually represented on the closed folder (≤9, or 8 direct + up to 4 mini-cluster = 12). */
    fun shownAppCount(appCount: Int): Int = appCount.coerceIn(0, MAX_SHOWN_APPS)

    /** Slot index (0..8) rect in container-local coordinates: [left, top, right, bottom]. */
    fun slotBounds(m: Metrics, slot: Int): FloatArray {
        val s = slot.coerceIn(0, MAX_SLOTS - 1)
        val x = m.pad + (s % GRID) * (m.iconSide + m.gap)
        val y = m.pad + (s / GRID) * (m.iconSide + m.gap)
        return floatArrayOf(x, y, x + m.iconSide, y + m.iconSide)
    }

    /** Sub-icon [miniIndex] (0..3) inside the 9th-slot 2×2 mini-cluster in container-local coordinates. */
    fun miniBounds(m: Metrics, miniIndex: Int): FloatArray {
        val base = slotBounds(m, MAX_SLOTS - 1)
        val sz = m.iconSide
        val pad = sz * MINI_PAD_RATIO
        val gap = sz * MINI_GAP_RATIO
        val mini = (sz - pad * 2f - gap) / 2f
        val i = miniIndex.coerceIn(0, MINI_SLOTS - 1)
        val x = base[0] + pad + (i % 2) * (mini + gap)
        val y = base[1] + pad + (i / 2) * (mini + gap)
        return floatArrayOf(x, y, x + mini, y + mini)
    }

    /** Direct app index under container-local ([lx], [ly]), or -1 if tapping empty space or the 9th mini-cluster. */
    fun hitDirectApp(m: Metrics, appCount: Int, lx: Float, ly: Float): Int {
        val direct = directSlotCount(appCount)
        for (i in 0 until direct) {
            val b = slotBounds(m, i)
            if (lx >= b[0] && lx <= b[2] && ly >= b[1] && ly <= b[3]) return i
        }
        return -1
    }
}

/**
 * Large (2×2) folder — One UI Full-Cell Satin Glow (3×3 grid inside an oversized 2×2 square):
 *  - Generous square One UI continuous superrect container that expands cleanly past the raw 2-icon
 *    width while preserving a tidy gutter to neighboring icons and aligning its label with Row 1 labels.
 *  - Heavy frosted wallpaper blur ([WidgetGlass.bitmap]) layered with a subtle top-left satin sheen and
 *    delicate directional rim (or the user's chosen folder tint/transparency).
 *  - Displays up to 9 directly tappable apps in a 3×3 grid. When the folder holds more than 9 apps,
 *    slots 0..7 launch directly and slot 8 shows a frosted One UI 2×2 mini-cluster of the next 4 apps
 *    that opens the full folder on tap.
 */
@SuppressLint("ViewConstructor")
class LargeFolderIconView(context: Context, dp: DeviceProfile) : FolderIconView(context, dp) {

    companion object {
        /** Builds a smooth One UI continuous rounded-rectangle (superrect) path in 0..[w] × 0..[h]. */
        fun buildOneUiSuperRectPath(out: Path, w: Float, h: Float, radius: Float) {
            out.reset()
            val r = radius.coerceAtMost(minOf(w, h) / 2f)
            val k = r * 0.56f
            val t = (r * 1.16f).coerceAtMost(minOf(w, h) / 2f)
            val c1 = t - k
            out.moveTo(t, 0f)
            out.lineTo(w - t, 0f)
            out.cubicTo(w - c1, 0f, w, c1, w, t)
            out.lineTo(w, h - t)
            out.cubicTo(w, h - c1, w - c1, h, w - t, h)
            out.lineTo(t, h)
            out.cubicTo(c1, h, 0f, h - c1, 0f, h - t)
            out.lineTo(0f, t)
            out.cubicTo(0f, c1, c1, 0f, t, 0f)
            out.close()
        }
    }

    /** Full-size icons (with their own theme/glass plates) and their backing AppInfo/AppKey. */
    var apps: List<Pair<Bitmap, Any>> = emptyList()
        set(v) {
            field = v
            previews = v.map { it.first }
            invalidate()
        }

    /** Direct slot (0..8) hidden while an app closes back into it (its floating surface stands in). */
    var hiddenSlot = -1
        set(v) { if (field != v) { field = v; invalidate() } }

    /** Whether the folder explicitly has a custom user-chosen tint colour (vs default satin frost). */
    var hasCustomTint = false
        set(v) { if (field != v) { field = v; invalidate() } }

    val directSlotCount get() = LargeFolderLayout.directSlotCount(apps.size)

    // ---- Responsive 2×2 geometry ----

    private fun labelBlockH(): Float {
        if (!showLabel) return 0f
        val fm = textPaint.fontMetrics
        return (fm.descent - fm.ascent) + dp.iconLabelGapPx
    }

    private fun metrics(): LargeFolderLayout.Metrics = LargeFolderLayout.compute(
        cellW = dp.wholeCellWidth.toFloat(),
        cellH = dp.wholeCellHeight.toFloat(),
        homeIconSize = dp.iconSizePx.toFloat(),
        labelBlockH = labelBlockH(),
        showLabel = showLabel,
        minGutterPx = dp.dp(8f),
        topMarginPx = dp.dp(4f),
        bottomSnapExtraPx = dp.dp(2f),
    )

    val paneRadiusPx: Float get() = metrics().cornerRadius

    override val iconSize: Int get() = metrics().side.roundToInt()
    override val iconHeight: Int get() = metrics().side.roundToInt()
    override val plateScale get() = 1f
    override val layout get() = INSIDE
    override val previewSlots get() = LargeFolderLayout.shownAppCount(apps.size)

    override fun iconLeft(): Int {
        val m = metrics()
        val w = if (width > 0) width.toFloat() else dp.wholeCellWidth * 2f
        return ((w - m.side) / 2f).roundToInt()
    }

    override fun iconTop(): Int = metrics().top.roundToInt()

    /**
     * Rect of app [rank] in pane/icon coordinates:
     *  - For ≤9 apps: 3×3 slot [rank] (0..8).
     *  - For >9 apps: 3×3 slot [rank] for 0..7, and the 2×2 mini-cluster sub-slot for 8..11.
     */
    override fun childRect(rank: Int, out: RectF) {
        setChildRect(metrics(), rank, out)
    }

    private fun setChildRect(m: LargeFolderLayout.Metrics, rank: Int, out: RectF) {
        val b = if (LargeFolderLayout.hasOverflow(apps.size) && rank >= LargeFolderLayout.DIRECT_SLOTS_OVERFLOW) {
            LargeFolderLayout.miniBounds(m, rank - LargeFolderLayout.DIRECT_SLOTS_OVERFLOW)
        } else {
            LargeFolderLayout.slotBounds(m, rank)
        }
        out.set(b[0], b[1], b[2], b[3])
    }

    /** Absolute app index under ([x], [y]) in view coords, or -1 for empty space / 9th mini-cluster (opens folder). */
    fun hitApp(x: Float, y: Float): Int {
        val lx = x - iconLeft().toFloat()
        val ly = y - iconTop().toFloat()
        return LargeFolderLayout.hitDirectApp(metrics(), apps.size, lx, ly)
    }

    /** Direct slot (0..8) showing app [index], or -1 if it sits inside the 9th-slot mini-cluster or beyond. */
    fun slotFor(index: Int): Int = if (index in 0 until directSlotCount) index else -1

    fun slotForKey(key: AppKey): Int = slotFor(apps.indexOfFirst { (_, app) ->
        (app as? AppInfo)?.key == key || app == key
    })

    /** Direct slot [i] in pane/icon coordinates. */
    fun slotRect(i: Int, out: Rect) { childRect(i, slot); slot.round(out) }

    /** Direct slot [i]'s icon as drawn (including its glass plate if active), for opening and closing animations. */
    fun slotBitmap(i: Int): Bitmap? {
        if (i !in 0 until directSlotCount) return null
        val bmp = apps.getOrNull(i)?.first ?: return null
        // Keep the full resolution when the card grows. Only glass needs a composited snapshot.
        if (plateGlass == null) return bmp
        val m = metrics()
        val sz = m.iconSide.roundToInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val g = plateGlass
        if (g != null) {
            childRect(i, slot)
            var x = iconLeft() + slot.left
            var y = iconTop() + slot.top
            var v: android.view.View = this
            while (true) {
                x += v.left; y += v.top
                val p = v.parent as? android.view.View ?: break
                x -= p.scrollX; y -= p.scrollY
                v = p
            }
            slotGlassAt.setTranslate(x, y)
            if (slotGlassPaint.aim(g, slotGlassAt, hw = false)) {
                ensureSlotPath(sz)
                slotGlassPaint.paint.alpha = 255
                c.drawPath(slotPath!!, slotGlassPaint.paint)
            }
        }
        bmpPaint.alpha = 255
        shaped.draw(c, bmp, RectF(0f, 0f, sz.toFloat(), sz.toFloat()), bmpPaint)
        return out
    }

    // ---- One UI Satin Glow Rendering ----

    private val slot = RectF()
    private val miniSlot = RectF()
    private val paneClipPath = Path()
    private val rimInsetPath = Path()
    private val miniTilePath = Path()
    private val satinGlassPaint = GlassPaint()
    private val slotGlassPaint = GlassPaint()
    private val drawnAt = Matrix()
    private val glassAt = Matrix()
    private val slotGlassAt = Matrix()
    private var slotPath: Path? = null
    private var slotPathSize = -1
    private var slotPathShape = ""

    private val satinWashPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satinSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satinRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val outerHairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x1A000000
    }
    private val tintFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val miniTileFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val miniTileRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var shaderSide = -1f
    private var shaderLight = false

    private fun effectiveDarkText(): Boolean =
        (if (GlassPaint.overrideActive) GlassPaint.overrideDarkText else null) ?: darkText

    private fun ensureSatinShaders(side: Float, lightWallpaper: Boolean) {
        if (shaderSide == side && shaderLight == lightWallpaper) return
        shaderSide = side
        shaderLight = lightWallpaper

        satinWashPaint.shader = if (lightWallpaper) {
            LinearGradient(
                0f, 0f, side, side,
                intArrayOf(0x78FFFFFF, 0x56FFFFFF, 0x64FFFFFF),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                0f, 0f, side, side,
                intArrayOf(0x36FFFFFF, 0x1CFFFFFF, 0x2CFFFFFF),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }

        satinSheenPaint.shader = RadialGradient(
            side * 0.24f, side * 0.10f, side * 0.68f,
            intArrayOf(if (lightWallpaper) 0x38FFFFFF else 0x2CFFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        satinRimPaint.strokeWidth = dp.dp(1.1f)
        satinRimPaint.shader = if (lightWallpaper) {
            LinearGradient(
                0f, 0f, side, side,
                intArrayOf(0xCCFFFFFF.toInt(), 0x52FFFFFF, 0x8AFFFFFF.toInt()),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                0f, 0f, side, side,
                intArrayOf(0x66FFFFFF, 0x22FFFFFF, 0x42FFFFFF),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        outerHairlinePaint.strokeWidth = dp.dp(0.75f)
        miniTileRimPaint.strokeWidth = dp.dp(0.95f)
    }

    private fun ensureSlotPath(sz: Int) {
        if (slotPathSize != sz || slotPathShape != IconShape.current) {
            slotPathSize = sz
            slotPathShape = IconShape.current
            slotPath = IconShape.path(sz.toFloat(), IconShape.current)
        }
    }

    override fun drawContainer(canvas: Canvas, left: Int, top: Int) {
        val m = metrics()
        val side = m.side
        val r = m.cornerRadius
        val lightWallpaper = effectiveDarkText()
        ensureSatinShaders(side, lightWallpaper)

        canvas.save()
        if (folderBgScale != 1f) canvas.scale(folderBgScale, folderBgScale, side / 2f, side / 2f)

        buildOneUiSuperRectPath(paneClipPath, side, side, r)

        drawnAt.reset(); transformMatrixToGlobal(drawnAt)
        val at = glassFixed
        if (at != null) glassAt.set(at) else { glassAt.set(drawnAt); glassAt.preTranslate(left.toFloat(), top.toFloat()) }

        // 1. Heavy One UI frosted wallpaper backdrop (wallpaper colors glow softly through)
        val hasGlass = satinGlassPaint.aim(glass ?: plateGlass, glassAt, canvas.isHardwareAccelerated)
        if (hasGlass) {
            satinGlassPaint.paint.alpha = (255 * containerAlpha).toInt()
            canvas.drawPath(paneClipPath, satinGlassPaint.paint)
        } else {
            tintFillPaint.color = if (lightWallpaper) 0xA8FFFFFF.toInt() else 0x54262030
            tintFillPaint.alpha = (Color.alpha(tintFillPaint.color) * containerAlpha).toInt()
            canvas.drawPath(paneClipPath, tintFillPaint)
        }

        // 2. Satin frosted wash or custom/override folder tint
        val overrideTint = if (GlassPaint.overrideActive && GlassPaint.overrideFolderTint != 0 && !hasCustomTint && glass != null) {
            GlassPaint.overrideFolderTint
        } else 0

        canvas.save()
        canvas.clipPath(paneClipPath)
        if (overrideTint != 0) {
            tintFillPaint.color = overrideTint
            tintFillPaint.alpha = (Color.alpha(overrideTint) * containerAlpha * fillOpacity).toInt()
            canvas.drawRect(0f, 0f, side, side, tintFillPaint)
        } else if (hasCustomTint) {
            tintFillPaint.color = (bgColor and 0x00FFFFFF) or 0xFF000000.toInt()
            val baseAlpha = if (hasGlass) 104 else Color.alpha(bgColor)
            tintFillPaint.alpha = (baseAlpha * containerAlpha * fillOpacity).toInt().coerceIn(0, 255)
            canvas.drawRect(0f, 0f, side, side, tintFillPaint)
        } else {
            val washOpacity = (0.35f + 0.65f * fillOpacity).coerceIn(0f, 1f)
            satinWashPaint.alpha = (255 * containerAlpha * washOpacity).toInt()
            canvas.drawRect(0f, 0f, side, side, satinWashPaint)
        }

        // Soft top-left satin sheen
        satinSheenPaint.alpha = (255 * containerAlpha).toInt()
        canvas.drawRect(0f, 0f, side, side, satinSheenPaint)
        canvas.restore()

        // 3. Subtle outer contrast hairline + delicate directional satin rim
        outerHairlinePaint.alpha = (0x1A * containerAlpha).toInt()
        canvas.drawPath(paneClipPath, outerHairlinePaint)

        val inset = satinRimPaint.strokeWidth / 2f
        buildOneUiSuperRectPath(rimInsetPath, (side - inset * 2f).coerceAtLeast(1f), (side - inset * 2f).coerceAtLeast(1f), (r - inset).coerceAtLeast(0f))
        canvas.save()
        canvas.translate(inset, inset)
        satinRimPaint.alpha = (255 * containerAlpha).toInt()
        canvas.drawPath(rimInsetPath, satinRimPaint)
        canvas.restore()

        canvas.restore()
    }

    override fun drawIcon(canvas: Canvas, left: Int, top: Int) {
        val m = metrics()
        val lightWallpaper = effectiveDarkText()

        canvas.save()
        canvas.translate(left.toFloat(), top.toFloat())

        if (containerAlpha > 0f && !bare) drawContainer(canvas, left, top)

        if (previewAlpha > 0f && apps.isNotEmpty()) {
            val pg = plateGlass
            val iconSzInt = m.iconSide.roundToInt().coerceAtLeast(1)
            if (pg != null) {
                drawnAt.reset(); transformMatrixToGlobal(drawnAt)
                ensureSlotPath(iconSzInt)
            }
            bmpPaint.alpha = (255 * previewAlpha).toInt()

            val direct = directSlotCount
            for (s in 0 until direct) {
                if (s == hiddenSlot || s in hiddenPreviews) continue
                val bmp = resolvedBitmap(s) ?: continue
                setChildRect(m, s, slot)
                if (pg != null) {
                    val at = glassFixed
                    if (at != null) {
                        slotGlassAt.set(at); slotGlassAt.preTranslate(slot.left, slot.top)
                    } else {
                        slotGlassAt.set(drawnAt); slotGlassAt.preTranslate(left + slot.left, top + slot.top)
                    }
                    if (slotGlassPaint.aim(pg, slotGlassAt, canvas.isHardwareAccelerated)) {
                        slotGlassPaint.paint.alpha = (255 * previewAlpha).toInt()
                        canvas.save()
                        canvas.translate(slot.left, slot.top)
                        canvas.drawPath(slotPath!!, slotGlassPaint.paint)
                        canvas.restore()
                    }
                }
                shaped.draw(canvas, bmp, slot, bmpPaint)
            }

            // 9th slot: One UI 2×2 mini-cluster when holding > 9 apps
            if (LargeFolderLayout.hasOverflow(apps.size)) {
                val base = LargeFolderLayout.slotBounds(m, LargeFolderLayout.MAX_SLOTS - 1)
                slot.set(base[0], base[1], base[2], base[3])
                if (!bare) {
                    val tileSz = slot.width()
                    IconShape.path(miniTilePath, tileSz / 2f, tileSz / 2f, tileSz, IconShape.container)
                    miniTileFillPaint.color = if (lightWallpaper) 0x80FFFFFF.toInt() else 0x30FFFFFF
                    miniTileFillPaint.alpha = (Color.alpha(miniTileFillPaint.color) * previewAlpha * containerAlpha).toInt()
                    miniTileRimPaint.color = if (lightWallpaper) 0x44000000 else 0x4DFFFFFF
                    miniTileRimPaint.alpha = (Color.alpha(miniTileRimPaint.color) * previewAlpha * containerAlpha).toInt()
                    canvas.save()
                    canvas.translate(slot.left, slot.top)
                    canvas.drawPath(miniTilePath, miniTileFillPaint)
                    canvas.drawPath(miniTilePath, miniTileRimPaint)
                    canvas.restore()
                }
                val startIdx = LargeFolderLayout.DIRECT_SLOTS_OVERFLOW
                val miniCount = minOf(LargeFolderLayout.MINI_SLOTS, apps.size - startIdx)
                for (mi in 0 until miniCount) {
                    val appIdx = startIdx + mi
                    if (appIdx in hiddenPreviews) continue
                    val bmp = resolvedBitmap(appIdx) ?: continue
                    val mb = LargeFolderLayout.miniBounds(m, mi)
                    miniSlot.set(mb[0], mb[1], mb[2], mb[3])
                    shaped.draw(canvas, bmp, miniSlot, bmpPaint)
                }
            }
        }

        canvas.restore()
    }

    private fun resolvedBitmap(index: Int): Bitmap? {
        val pair = apps.getOrNull(index) ?: return null
        return (if (GlassPaint.overrideActive) {
            val k = (pair.second as? com.oneuiclone.home.model.AppInfo)?.key ?: pair.second as? com.oneuiclone.home.model.AppKey
            k?.let { GlassPaint.overrideIcons?.get(it) }
        } else null) ?: pair.first
    }
}
