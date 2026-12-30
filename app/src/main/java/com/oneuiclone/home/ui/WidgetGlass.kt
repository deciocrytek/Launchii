package com.oneuiclone.home.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * The wallpaper as One UI's blurred widget backgrounds show it: a quarter-resolution copy of the Home wallpaper
 * (window coordinates), blurred and graded with Samsung's blur curve. Widgets set to Blur draw the part of it behind
 * their background (WidgetManager.RoundedWidgetView.glass), so it lines up with the real wallpaper wherever they move.
 */
class WidgetGlass {
    /** Blurred copy; null while it's built or when the wallpaper can't be read (widgets are then just translucent). */
    var bitmap: Bitmap? = null; private set
    /** Window pixels per bitmap pixel. */
    var scale = 1f; private set
    /** Crisp low-blur optical copy for Liquid Crystal large folders (no heavy tone curve). */
    var crystalBitmap: Bitmap? = null; private set
    var crystalScale = 1f; private set
    /** Previous blurred copies being crossfaded out on the GPU during a wallpaper change (null at rest). */
    var fadeFromBitmap: Bitmap? = null; private set
    var fadeFromScale = 1f; private set
    var fadeFromCrystal: Bitmap? = null; private set
    var fadeFromCrystalScale = 1f; private set
    /** 0..1 crossfade blend (0 = old, 1 = new), or -1f when not crossfading. */
    var fadeProgress = -1f; private set
    /** Incremented on every glass change and every crossfade frame so widgets know to redraw. */
    var fadeVersion = 0; private set
    /** Widgets drawing the glass, redrawn when it changes. */
    val views = HashSet<View>()

    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "widget-glass").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0

    /** Rebuild from [wallpaper]'s copy (call after each reload). */
    fun rebuild(wallpaper: WallpaperLayer) =
        build(wallpaper.width, wallpaper.height, wallpaper.available) { wallpaper.drawSnapshot(it) }

    /**
     * Rebuild from a display-sized wallpaper image ([WallpaperLayer.drawSnapshot]'s framing), for windows that
     * draw Home themselves (the Wallpaper and style preview).
     */
    fun rebuild(full: Bitmap) = build(full.width, full.height, true) { WallpaperLayer.drawFramed(it, full); true }

    /**
     * Main thread: immediately publishes pre-blurred glass bitmaps from [WallpaperHistory]'s Space warm cache
     * (0 ms blur, synchronized directly with [LiveWallpaper.crossfadeTo]).
     */
    fun publishPrepared(b: Bitmap, s: Float, c: Bitmap, cs: Float) {
        val gen = ++generation
        publish(gen, b, s, c, cs)
    }

    private fun build(w: Int, h: Int, available: Boolean, draw: (Canvas) -> Boolean) {
        val gen = ++generation
        if (!available || w == 0 || h == 0 || io.isShutdown) { publish(gen, null, 1f, null, 1f); return }
        io.execute {
            val pair = try { blurredPair(w, h, draw) } catch (e: Exception) {
                android.util.Log.w("OneUiHome", "widget glass failed", e)
                null
            }
            val out = pair?.first
            val crys = pair?.second
            main.post {
                publish(
                    gen,
                    out, if (out == null) 1f else w / out.width.toFloat(),
                    crys, if (crys == null) 1f else w / crys.width.toFloat(),
                )
            }
        }
    }

    private fun publish(gen: Int, b: Bitmap?, s: Float, c: Bitmap?, cs: Float) {
        if (gen != generation) return
        val armed = fadeArmedAt != 0L && android.os.SystemClock.uptimeMillis() - fadeArmedAt < FADE_ARM_MS
        val shownB = bitmap; val shownC = crystalBitmap
        val shownS = scale; val shownCS = crystalScale
        if (armed && b != null && shownB != null && b !== shownB) {
            // Snapshot the current glass as the outgoing half of the GPU crossfade (no CPU copy or mix bitmap).
            fadeFromBitmap = shownB; fadeFromScale = shownS
            fadeFromCrystal = shownC; fadeFromCrystalScale = shownCS
            bitmap = b; scale = s
            crystalBitmap = c; crystalScale = cs
            fadePublishedAt = android.os.SystemClock.uptimeMillis()
            fadeProgress = 0f
            fadeVersion++
            main.removeCallbacks(fadeTimeout)
            choreographer.removeFrameCallback(fadeFrame)
            choreographer.postFrameCallback(fadeFrame)
            // the wallpaper was holding its crossfade for this: both start now (no-op if direct crossfade already started)
            LiveWallpaper.startCrossfade()
            stepFade()
            return
        }
        endFade()
        bitmap = b; scale = s
        crystalBitmap = c; crystalScale = cs
        fadeVersion++
        views.forEach { it.invalidate() }
        if (armed) LiveWallpaper.startCrossfade()
    }

    // ---- Crossfade to a picked recent wallpaper (0.267): old glass → new on the wallpaper's own clock (GPU-blended) ----

    /** Uptime [armFade] was called, 0 when not armed. */
    private var fadeArmedAt = 0L
    private var fadePublishedAt = 0L
    private val choreographer by lazy { android.view.Choreographer.getInstance() }
    private val fadeFrame: android.view.Choreographer.FrameCallback = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) { if (stepFade()) choreographer.postFrameCallback(this) }
    }
    private val fadeTimeout = Runnable { fadeArmedAt = 0L }

    /**
     * Main thread: the next rebuild (a recent wallpaper or Space switch) fades from the current glass to the new one
     * in step with the live wallpaper's crossfade, instead of switching at once.
     */
    fun armFade() {
        fadeArmedAt = android.os.SystemClock.uptimeMillis()
        main.removeCallbacks(fadeTimeout)
        main.postDelayed(fadeTimeout, FADE_ARM_MS)
    }

    /** Advances the GPU crossfade blend factor on the wallpaper's clock; false once the fade is over. */
    private fun stepFade(): Boolean {
        val from = fadeFromBitmap
        if (bitmap == null || from == null) {
            endFade()
            return false
        }
        val now = android.os.SystemClock.uptimeMillis()
        val liveAt = LiveWallpaper.crossfadeStartedAt
        val start = when {
            // the live wallpaper's crossfade: the same clock
            liveAt >= fadeArmedAt && fadeArmedAt != 0L -> liveAt
            // it hasn't started yet: hold the old look a while for it, then go on our own
            LiveWallpaper.drives -> if (now - fadePublishedAt < LIVE_WAIT_MS) now else fadePublishedAt + LIVE_WAIT_MS
            // an image wallpaper (the system changes it): from when the new glass arrived
            else -> fadePublishedAt
        }
        val dur = LiveWallpaper.crossfadeDurationMs.toFloat().coerceAtLeast(1f)
        val p = ((now - start) / dur).coerceIn(0f, 1f)
        if (p >= 1f) {
            endFade()
            fadeVersion++
            // Final invalidation hits all registered views (including off-screen/Apps) once.
            views.forEach { it.invalidate() }
            return false
        }
        val interp = if (LiveWallpaper.crossfadeStandardCurve) com.oneuiclone.home.motion.Easing.STANDARD
            else com.oneuiclone.home.motion.Easing.SINE_IN_OUT_33
        fadeProgress = interp.getInterpolation(p)
        fadeVersion++
        // Mid-fade frames only invalidate views actually visible on screen (skips 100+ hidden Apps icons).
        for (v in views) if (GlassMoves.showing(v)) v.invalidate()
        return true
    }

    private fun endFade() {
        choreographer.removeFrameCallback(fadeFrame)
        if (fadeFromBitmap != null) fadeArmedAt = 0L
        fadeFromBitmap = null; fadeFromCrystal = null
        fadeProgress = -1f
    }

    /** Main thread (Activity.onTrimMemory): nothing extra to drop now that crossfades blend directly on the GPU. */
    fun onTrimMemory(@Suppress("UNUSED_PARAMETER") level: Int) {}

    fun destroy() { endFade(); io.shutdownNow() }

    companion object {
        /** Blur strength as a fraction of the Apps screen's full blur. */
        const val LEVEL = 0.6f
        /** Lighter optical blur for the Liquid Crystal 2×2 folder pane (photo stays softly readable). */
        const val CRYSTAL_LEVEL = 0.16f
        /** How long after a pick a rebuild still counts as the picked wallpaper's (decode, blur and save are slow). */
        private const val FADE_ARM_MS = 5000L
        /** Longest the glass holds its old look waiting for the wallpaper's crossfade to start. */
        private const val LIVE_WAIT_MS = 700L

        /**
         * The glass for a [w]×[h] window whose wallpaper [draw] paints (false when it can't): quarter size, blurred
         * and graded. Window pixels per bitmap pixel are w / its width.
         */
        fun blurred(w: Int, h: Int, draw: (Canvas) -> Boolean): Bitmap? = blurredPair(w, h, draw)?.first

        /**
         * Standard + crystal glass directly from a thumbnail [thumb] framed centre-cropped onto [screenW]×[screenH]
         * (matching [HomeMenu]'s tile framing, without system parallax scale).
         */
        fun blurredPairFromThumb(thumb: Bitmap, screenW: Int, screenH: Int): Pair<Bitmap, Bitmap>? =
            blurredPair(screenW, screenH) { c ->
                val w = screenW.toFloat(); val h = screenH.toFloat()
                val f = max(w / thumb.width, h / thumb.height)
                val dw = thumb.width * f; val dh = thumb.height * f
                c.drawBitmap(thumb, null, android.graphics.RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f),
                    Paint(Paint.FILTER_BITMAP_FLAG))
                true
            }

        fun blurredPair(w: Int, h: Int, draw: (Canvas) -> Boolean): Pair<Bitmap, Bitmap>? {
            val small = Bitmap.createBitmap(max(1, w / WallpaperLayer.DOWNSCALE), max(1, h / WallpaperLayer.DOWNSCALE), Bitmap.Config.ARGB_8888)
            val c = Canvas(small)
            c.scale(small.width / w.toFloat(), small.height / h.toFloat())
            if (!draw(c)) { small.recycle(); return null }
            val blurred = WallpaperBlur.boxBlur(small, LEVEL * w * 0.16f / WallpaperLayer.DOWNSCALE)
            val standard = Bitmap.createBitmap(blurred.width, blurred.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(blurred, null, android.graphics.Rect(0, 0, it.width, it.height),
                    Paint().apply { colorFilter = ColorMatrixColorFilter(WallpaperLayer.curveMatrix()) })
            }
            blurred.recycle()
            val crystalBlur = WallpaperBlur.boxBlur(small, CRYSTAL_LEVEL * w * 0.16f / WallpaperLayer.DOWNSCALE)
            small.recycle()
            val crystal = Bitmap.createBitmap(crystalBlur.width, crystalBlur.height, Bitmap.Config.ARGB_8888).also {
                val cm = android.graphics.ColorMatrix().apply { setSaturation(1.15f) }
                cm.postConcat(android.graphics.ColorMatrix(floatArrayOf(
                    1.04f, 0f, 0f, 0f, 4f,
                    0f, 1.04f, 0f, 0f, 4f,
                    0f, 0f, 1.04f, 0f, 4f,
                    0f, 0f, 0f, 1f, 0f,
                )))
                Canvas(it).drawBitmap(crystalBlur, null, android.graphics.Rect(0, 0, it.width, it.height),
                    Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
            }
            crystalBlur.recycle()
            return standard to crystal
        }
    }
}
