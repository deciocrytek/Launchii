package com.oneuiclone.home.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader

/**
 * A paint that fills with [WidgetGlass]: whatever it draws shows the blurred wallpaper that's behind it on screen.
 * Aim it before each draw with the canvas's mapping to the window.
 */
class GlassPaint {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var bitmap: Bitmap? = null
    private var toShader: BitmapShader? = null
    private var fromBitmap: Bitmap? = null
    private var fromShader: BitmapShader? = null
    private var mixShader: RuntimeShader? = null
    private val local = Matrix()
    private val fromLocal = Matrix()

    /** Points [paint] at [glass] for a canvas mapped to the window by [toWindow]; false when there's nothing to draw. */
    fun aim(glass: WidgetGlass?, toWindow: Matrix, hw: Boolean = true): Boolean {
        if (glass == null) return false
        if (overrideActive) return aimBitmap(overrideBitmap, overrideScale, toWindow)
        if (hw && glass.fadeProgress >= 0f) {
            val from = glass.fadeFromBitmap
            val to = glass.bitmap
            if (from != null && to != null) {
                return aimBlend(from, glass.fadeFromScale, to, glass.scale, glass.fadeProgress, toWindow)
            }
        }
        return aimBitmap(glass.bitmap, glass.scale, toWindow)
    }

    /** Points [paint] at [glass]'s lighter optical crystal blur (falling back to the standard glass). */
    fun aimCrystal(glass: WidgetGlass?, toWindow: Matrix, hw: Boolean = true): Boolean {
        if (glass == null) return false
        if (overrideActive) {
            val b = overrideCrystalBitmap ?: overrideBitmap ?: return false
            val s = if (overrideCrystalBitmap != null) overrideCrystalScale else overrideScale
            return aimBitmap(b, s, toWindow)
        }
        val b = glass.crystalBitmap ?: glass.bitmap ?: return false
        val s = if (glass.crystalBitmap != null) glass.crystalScale else glass.scale
        if (hw && glass.fadeProgress >= 0f) {
            val from = if (glass.crystalBitmap != null) glass.fadeFromCrystal else glass.fadeFromBitmap
            val fs = if (glass.crystalBitmap != null) glass.fadeFromCrystalScale else glass.fadeFromScale
            if (from != null) return aimBlend(from, fs, b, s, glass.fadeProgress, toWindow)
        }
        return aimBitmap(b, s, toWindow)
    }

    companion object {
        private const val MIX_AGSL = """
            uniform shader from;
            uniform shader to;
            uniform float t;
            half4 main(float2 p) {
                return mix(from.eval(p), to.eval(p), t);
            }
        """

        /**
         * Active only during a synchronous offscreen Home capture on the main thread (Recent wallpapers previews,
         * widget captures). Views that use glass read these instead of their live [WidgetGlass] without touching
         * or invalidating anything on screen.
         */
        var overrideActive = false
        var overrideBitmap: Bitmap? = null
        var overrideScale = 1f
        var overrideCrystalBitmap: Bitmap? = null
        var overrideCrystalScale = 1f
        /** Optional per-app icon overrides for palette-tinted themes during a tile capture. */
        var overrideIcons: Map<com.oneuiclone.home.model.AppKey, Bitmap>? = null
        /** Optional ARGB folder tint override (0 = keep folder's own) for default frosted folders during a tile capture. */
        var overrideFolderTint = 0
        /** Optional dark-text/dark-dots override during a tile capture (null = keep current). */
        var overrideDarkText: Boolean? = null
        /** Pre-captured raw bitmaps for colour-key widgets (appWidgetId → raw capture) reused across tiles. */
        var overrideKeyedWidgets: Map<Int, com.oneuiclone.home.widgets.WidgetManager.WidgetCapture>? = null

        inline fun <T> withOverride(
            bitmap: Bitmap?,
            scale: Float,
            crystalBitmap: Bitmap? = bitmap,
            crystalScale: Float = scale,
            icons: Map<com.oneuiclone.home.model.AppKey, Bitmap>? = null,
            folderTint: Int = 0,
            darkText: Boolean? = null,
            keyedWidgets: Map<Int, com.oneuiclone.home.widgets.WidgetManager.WidgetCapture>? = null,
            block: () -> T,
        ): T {
            val prevA = overrideActive; val prevB = overrideBitmap; val prevS = overrideScale
            val prevCB = overrideCrystalBitmap; val prevCS = overrideCrystalScale
            val prevI = overrideIcons; val prevF = overrideFolderTint
            val prevD = overrideDarkText; val prevK = overrideKeyedWidgets
            overrideActive = true
            overrideBitmap = bitmap; overrideScale = scale
            overrideCrystalBitmap = crystalBitmap; overrideCrystalScale = crystalScale
            overrideIcons = icons; overrideFolderTint = folderTint
            overrideDarkText = darkText; overrideKeyedWidgets = keyedWidgets
            return try { block() } finally {
                overrideActive = prevA; overrideBitmap = prevB; overrideScale = prevS
                overrideCrystalBitmap = prevCB; overrideCrystalScale = prevCS
                overrideIcons = prevI; overrideFolderTint = prevF
                overrideDarkText = prevD; overrideKeyedWidgets = prevK
            }
        }
    }

    private fun shaderForTo(b: Bitmap): BitmapShader {
        if (bitmap !== b || toShader == null) {
            bitmap = b
            toShader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        return toShader!!
    }

    private fun shaderForFrom(b: Bitmap): BitmapShader {
        if (fromBitmap !== b || fromShader == null) {
            fromBitmap = b
            fromShader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        return fromShader!!
    }

    private fun aimBitmap(b: Bitmap?, scale: Float, toWindow: Matrix): Boolean {
        if (b == null || b.isRecycled) return false
        if (!toWindow.invert(local)) return false
        local.preScale(scale, scale)                                     // glass pixels → window → canvas
        val sh = shaderForTo(b)
        sh.setLocalMatrix(local)
        paint.shader = sh
        return true
    }

    private fun aimBlend(from: Bitmap, fromScale: Float, to: Bitmap, toScale: Float, t: Float, toWindow: Matrix): Boolean {
        if (to.isRecycled) return false
        if (from.isRecycled) return aimBitmap(to, toScale, toWindow)
        if (!toWindow.invert(local)) return false
        fromLocal.set(local)
        local.preScale(toScale, toScale)
        fromLocal.preScale(fromScale, fromScale)
        val ts = shaderForTo(to).apply { setLocalMatrix(local) }
        val fs = shaderForFrom(from).apply { setLocalMatrix(fromLocal) }
        val mix = mixShader ?: RuntimeShader(MIX_AGSL).also { mixShader = it }
        mix.setInputShader("from", fs)
        mix.setInputShader("to", ts)
        mix.setFloatUniform("t", t)
        paint.shader = mix
        return true
    }
}

/**
 * The pre-draw check of views drawing [WidgetGlass] (which is fixed to the window, so they redraw whenever they move
 * on screen). Cheap for views that can't be seen: Apps-screen icons while Apps is hidden, icons on other Home pages,
 * rows scrolled away. Their last drawing is simply left as it was; it was made for the mapping they last drew at, so
 * as soon as they can be seen again with a different one, the pre-draw of that same frame redraws them.
 */
object GlassMoves {
    private val box = android.graphics.RectF()
    /** True while the Apps screen layer is visible; lets 100+ Apps-drawer glass icons skip pre-draw work on Home. */
    var appsVisible = false

    /** Whether [v] can be seen at all ([View.isShown], not fully see-through). Fast-rejects invisible views. */
    fun showing(v: android.view.View): Boolean = v.alpha > 0f && v.visibility == android.view.View.VISIBLE && v.isShown

    /**
     * Whether [v] must redraw: [toWindow] gets its mapping to the window now; true when that differs from [drawnAt]
     * (the one its last draw used) and some of it (with a margin of its own size on every side, for anything drawn
     * past its bounds) is inside the window.
     */
    fun moved(v: android.view.View, toWindow: Matrix, drawnAt: Matrix): Boolean {
        if (!showing(v)) return false
        toWindow.reset(); v.transformMatrixToGlobal(toWindow)
        if (toWindow == drawnAt) return false
        return onWindow(v, toWindow)
    }

    /** Whether [v], mapped to the window by [toWindow], could show any of itself there (see [moved]). */
    fun onWindow(v: android.view.View, toWindow: Matrix): Boolean {
        val root = v.rootView
        val rw = root.width; val rh = root.height
        if (rw <= 0 || rh <= 0) return true
        val w = v.width.toFloat(); val h = v.height.toFloat()
        box.set(-w, -h, 2f * w, 2f * h)
        toWindow.mapRect(box)
        return box.right > 0f && box.bottom > 0f && box.left < rw && box.top < rh
    }
}

/**
 * Fills itself with [glass] (the blurred wallpaper behind it on screen) under [fill], as a closed folder's
 * container does with Style › Blur. The glass is fixed to the window, so it redraws whenever the view moves.
 */
class GlassView(context: android.content.Context, private val glass: WidgetGlass, private val fill: Int) : android.view.View(context) {
    private val glassPaint = GlassPaint()
    private val fillPaint = Paint().apply { color = fill }
    private val toWindow = Matrix()
    private val drawnAt = Matrix()
    private val moved = android.view.ViewTreeObserver.OnPreDrawListener {
        if (GlassMoves.moved(this, toWindow, drawnAt)) invalidate()
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        glass.views += this
        viewTreeObserver.addOnPreDrawListener(moved)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(moved)
        glass.views -= this
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        drawnAt.reset(); transformMatrixToGlobal(drawnAt)
        if (glassPaint.aim(glass, drawnAt, canvas.isHardwareAccelerated)) canvas.drawPaint(glassPaint.paint)
        canvas.drawPaint(fillPaint)
    }
}
