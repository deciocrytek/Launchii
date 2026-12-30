package com.oneuiclone.home.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Icon theme › Quiet Current ([IconFactory.LOOK_QUIET_CURRENT]): plate-less, single-hue icons built on Google's
 * AI-era visual identity ("Quiet Current", Concept 1 of `mockups/google-ai-era-opus-mockups.html`):
 * - Each app claims one dominant colour from a curated hue-shifted ramp that bends into a neighbouring hue as it gets
 *   lighter (never chalky white).
 * - Two overlapping translucent planes: a light back plane, a rich hue-shifted front plane, and an unexpected third
 *   colour ("1 + 1 = 3") that lights up softly only inside their overlap, topped by a crisp white mark.
 * - Chrome alone keeps all four brightened Google colours as the platform anchor; Photos uses the warm orange-to-pink
 *   pinwheel with a glowing core.
 */
internal object QuietCurrent {

    /**
     * Hand-picked hue-shifted colour ramps from Concept 1 (`kit.py`).
     * [base] → [mid] → [light] bends into the neighbouring hue; [third] ignites inside the overlap of the two planes.
     */
    enum class HueRamp(
        val base: Int,
        val mid: Int,
        val light: Int,
        val third: Int,
        val back: Int = light,
        val backAlpha: Float = 0.92f,
    ) {
        BLUE    (0xFF1F5BFF.toInt(), 0xFF4A86FF.toInt(), 0xFFA9A6FF.toInt(), 0xFFC58CFF.toInt()),
        RED     (0xFFFF2F3F.toInt(), 0xFFFF4D68.toInt(), 0xFFFF7EB6.toInt(), 0xFFFFB07A.toInt()),
        YELLOW  (0xFFFFB300.toInt(), 0xFFFFC83A.toInt(), 0xFFFFB6E6.toInt(), 0xFFFF86C8.toInt()),
        GREEN   (0xFF00A956.toInt(), 0xFF12C38A.toInt(), 0xFF6FDCFF.toInt(), 0xFF8FF6FF.toInt()),
        MAGENTA (0xFFC40F8E.toInt(), 0xFFFF3C86.toInt(), 0xFFFFA46C.toInt(), 0xFFFFD97A.toInt()),
        CYAN    (0xFF0091E6.toInt(), 0xFF1FC0F4.toInt(), 0xFF9CF2DC.toInt(), 0xFFD2FF9E.toInt()),
        VIOLET  (0xFF4A2CFF.toInt(), 0xFF7B5BFF.toInt(), 0xFFDCA6FF.toInt(), 0xFFFF9EE6.toInt()),
        ORANGE  (0xFFFF6400.toInt(), 0xFFFF8C34.toInt(), 0xFFFFB2C6.toInt(), 0xFFFF7FB0.toInt()),
        PLUM    (0xFF8E1D6C.toInt(), 0xFFD4448F.toInt(), 0xFFFFADD0.toInt(), 0xFFFFC49C.toInt()),
        GRAPHITE(0xFF17181D.toInt(), 0xFF30323C.toInt(), 0xFF62677C.toInt(), 0xFF8FB4FF.toInt(),
                 back = 0xFF9AA6D8.toInt(), backAlpha = 0.75f),
    }

    private val SHADOW_RGB = floatArrayOf(34f / 255f, 24f / 255f, 102f / 255f)
    private val WHITE_RGB = floatArrayOf(1f, 1f, 1f)

    /** Maps an extracted brand colour to the closest curated hue-shifted [HueRamp]. */
    fun pickRamp(color: Int): HueRamp {
        val r = ((color ushr 16) and 0xFF) / 255f
        val g = ((color ushr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val ch = mx - mn
        val l = (mx + mn) * 0.5f
        if (ch < 0.14f || (l < 0.16f && ch < 0.28f)) return HueRamp.GRAPHITE
        var h = when (mx) {
            r -> ((g - b) / ch) % 6f
            g -> (b - r) / ch + 2f
            else -> (r - g) / ch + 4f
        } * 60f
        if (h < 0f) h += 360f
        return when {
            h >= 348f || h < 14f -> HueRamp.RED
            h < 39f -> HueRamp.ORANGE
            h < 74f -> HueRamp.YELLOW
            h < 170f -> HueRamp.GREEN
            h < 205f -> HueRamp.CYAN
            h < 248f -> HueRamp.BLUE
            h < 292f -> HueRamp.VIOLET
            else -> if (l < 0.40f) HueRamp.PLUM else HueRamp.MAGENTA
        }
    }

    /**
     * Composes a plate-less two-plane Quiet Current icon from [frontMask], [backMask], and optional white [glyphMask]
     * (all 0..1 float alpha masks of length `size * size`), using [ramp] and optional [contour] top sheen.
     * Returns unpremultiplied ARGB pixels.
     */
    fun composeTwoPlane(
        frontMask: FloatArray,
        backMask: FloatArray,
        glyphMask: FloatArray?,
        ramp: HueRamp,
        size: Int,
        contour: Boolean,
    ): IntArray {
        val n = size * size
        val s = size / 100f
        val R = FloatArray(n)
        val G = FloatArray(n)
        val B = FloatArray(n)
        val A = FloatArray(n)

        // Standard Porter-Duff SRC_OVER into premultiplied RGB + alpha buffers
        fun over(i: Int, c: FloatArray, sa: Float) {
            if (sa <= 0.0005f) return
            val inv = 1f - sa
            R[i] = c[0] * sa + R[i] * inv
            G[i] = c[1] * sa + G[i] * inv
            B[i] = c[2] * sa + B[i] * inv
            A[i] = sa + A[i] * inv
        }

        // 0. Soft outer drop shadow under the combined silhouette (ambient + tight contact)
        val union = FloatArray(n) { i -> max(frontMask[i], backMask[i] * ramp.backAlpha) }
        val amb = shiftBlur(union, size, 0f, 3.0f * s, 4.2f * s)
        val tight = shiftBlur(union, size, 0f, 1.0f * s, 1.3f * s)
        for (i in 0 until n) {
            val a1 = (amb[i] * 0.26f).coerceIn(0f, 1f)
            if (a1 > 0.001f) over(i, SHADOW_RGB, a1)
            val a2 = (tight[i] * 0.20f).coerceIn(0f, 1f)
            if (a2 > 0.001f) over(i, SHADOW_RGB, a2)
        }

        // 1. Back plane: light end of the hue-shifted ramp
        val backRgb = rgb(ramp.back)
        for (i in 0 until n) {
            val a = backMask[i] * ramp.backAlpha
            if (a > 0.001f) over(i, backRgb, a)
        }

        // 2. Front plane: diagonal hue-shifted gradient (0.15, 0) -> (0.65, 1)
        val baseRgb = rgb(ramp.base)
        val midRgb = rgb(ramp.mid)
        val lightRgb = rgb(ramp.light)
        // Find front vertical bounds for crisp top sheen & gradient framing
        var fy0 = size
        var fy1 = 0
        for (i in 0 until n) {
            if (frontMask[i] > 0.15f) {
                val y = i / size
                if (y < fy0) fy0 = y
                if (y > fy1) fy1 = y
            }
        }
        val fh = max(1, fy1 - fy0).toFloat()
        val dx = 0.50f
        val dy = 1.00f
        val invLen2 = 1f / (dx * dx + dy * dy)
        val col = FloatArray(3)
        for (i in 0 until n) {
            val fa = frontMask[i]
            if (fa <= 0.001f) continue
            val u = (i % size + 0.5f) / size
            val v = (i / size + 0.5f) / size
            val t = (((u - 0.15f) * dx + v * dy) * invLen2).coerceIn(0f, 1f)
            when {
                t <= 0.42f -> {
                    col[0] = baseRgb[0]; col[1] = baseRgb[1]; col[2] = baseRgb[2]
                }
                t <= 0.78f -> {
                    val k = (t - 0.42f) / 0.36f
                    col[0] = baseRgb[0] + (midRgb[0] - baseRgb[0]) * k
                    col[1] = baseRgb[1] + (midRgb[1] - baseRgb[1]) * k
                    col[2] = baseRgb[2] + (midRgb[2] - baseRgb[2]) * k
                }
                else -> {
                    val k = (t - 0.78f) / 0.22f
                    col[0] = midRgb[0] + (lightRgb[0] - midRgb[0]) * k
                    col[1] = midRgb[1] + (lightRgb[1] - midRgb[1]) * k
                    col[2] = midRgb[2] + (lightRgb[2] - midRgb[2]) * k
                }
            }
            over(i, col, fa)
        }

        // 3. Third hue ("1 + 1 = 3"): blurred back plane clipped strictly inside the front plane
        val thirdRgb = rgb(ramp.third)
        val glowBack = Puffy.boxBlur(backMask, size, max(1.2f, 5.8f * s))
        for (i in 0 until n) {
            val a = (glowBack[i] * frontMask[i]).coerceIn(0f, 1f)
            if (a > 0.001f) over(i, thirdRgb, a)
        }

        // 4. Soft top sheen inside the front plane (toggled by Icons › Icon contour)
        if (contour) {
            for (i in 0 until n) {
                val fa = frontMask[i]
                if (fa <= 0.001f) continue
                val v = ((i / size) - fy0) / fh
                if (v < 0.46f) {
                    val sheen = 0.28f * (1f - (v / 0.46f).coerceIn(0f, 1f)) * fa
                    if (sheen > 0.001f) over(i, WHITE_RGB, sheen)
                }
            }
        }

        // 5. Crisp white mark on top with a subtle base-hue shadow
        if (glyphMask != null && glyphMask.any { it > 0.02f }) {
            val gSh = shiftBlur(glyphMask, size, 0f, 1.4f * s, 1.6f * s)
            for (i in 0 until n) {
                val sa = (gSh[i] * 0.55f * frontMask[i]).coerceIn(0f, 1f)
                if (sa > 0.001f) over(i, baseRgb, sa)
                val ga = glyphMask[i]
                if (ga > 0.001f) over(i, WHITE_RGB, ga)
            }
        }

        // Unpremultiply to ARGB
        return IntArray(n) { i ->
            val a = A[i]
            if (a <= 0.002f) 0 else {
                val invA = 1f / a
                ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or
                    (c255(R[i] * invA) shl 16) or
                    (c255(G[i] * invA) shl 8) or
                    c255(B[i] * invA)
            }
        }
    }

    /**
     * Renders a plate-based app (white/light glyph on a coloured or dark plate) as a sculpted two-plane Quiet Current
     * silhouette (no full-bleed square plate), choosing among 4 clean two-plane shapes from Concept 1 by [variant].
     */
    fun renderPlateApp(
        glyphBitmap: Bitmap?,
        ramp: HueRamp,
        variant: Int,
        size: Int,
        contour: Boolean,
    ): Bitmap {
        val s = size / 100f
        val frontBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        val backBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val fc = Canvas(frontBmp)
        val bc = Canvas(backBmp)
        val frontBox: RectF

        when (abs(variant) % 4) {
            0 -> {
                // Stacked offset squircles (T3 Code, Instagram)
                bc.drawRoundRect(22f * s, 22f * s, 90f * s, 90f * s, 22f * s, 22f * s, p)
                frontBox = RectF(10f * s, 10f * s, 82f * s, 82f * s)
                fc.drawRoundRect(frontBox, 23f * s, 23f * s, p)
            }
            1 -> {
                // Orbiting corner bubble + squircle (Muse)
                bc.drawCircle(74f * s, 24f * s, 16.5f * s, p)
                frontBox = RectF(10f * s, 14f * s, 84f * s, 88f * s)
                fc.drawRoundRect(frontBox, 24f * s, 24f * s, p)
            }
            2 -> {
                // Stacked pill behind horizontal card (Replay)
                bc.drawRoundRect(20f * s, 11f * s, 82f * s, 68f * s, 19f * s, 19f * s, p)
                frontBox = RectF(10f * s, 22f * s, 88f * s, 83f * s)
                fc.drawRoundRect(frontBox, 21f * s, 21f * s, p)
            }
            else -> {
                // Tilted peeking card behind wallet body (Ledgii)
                bc.save()
                bc.rotate(-8f, 49f * s, 27f * s)
                bc.drawRoundRect(19f * s, 12f * s, 80f * s, 45f * s, 12f * s, 12f * s, p)
                bc.restore()
                frontBox = RectF(10f * s, 25f * s, 90f * s, 85f * s)
                fc.drawRoundRect(frontBox, 19f * s, 19f * s, p)
            }
        }

        val frontMask = alphaMask(frontBmp, size)
        val backMask = alphaMask(backBmp, size)
        frontBmp.recycle()
        backBmp.recycle()

        // Fit the extracted symbol cleanly inside the front plane
        val glyphMask = glyphBitmap?.let { fitAlphaToRect(it, frontBox, 0.56f, size) }
        val px = composeTwoPlane(frontMask, backMask, glyphMask, ramp, size, contour)
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(px, 0, size, 0, 0, size, size)
        }
    }

    /**
     * Renders an app that has its own distinct silhouette (e.g. YT Music disc, Messages bubble, Feedii drop, Waze ghost,
     * YouTube play rect, Gmail M) as two overlapping silhouettes: the app's own front shape + an offset light twin
     * behind it that sparks [ramp.third] where they cross, plus optional enclosed white inner details.
     */
    fun renderSilhouetteApp(
        silhouette: Bitmap,
        innerMark: Bitmap?,
        ramp: HueRamp,
        size: Int,
        contour: Boolean,
    ): Bitmap {
        val s = size / 100f
        val box = nonEmptyBounds(silhouette)
        if (box.isEmpty) return renderPlateApp(innerMark, ramp, 0, size, contour)

        val bw = max(1f, box.width())
        val bh = max(1f, box.height())
        val span = max(bw, bh)
        // Front silhouette fits cleanly inside 74% of slot, nudged slightly top-left to leave room for the back twin
        val kFront = (74f * s) / span
        val fCx = 46.5f * s
        val fCy = 46.5f * s
        val frontBmp = transformBitmap(silhouette, box.centerX(), box.centerY(), fCx, fCy, kFront, size)
        val markBmp = innerMark?.let { transformBitmap(it, box.centerX(), box.centerY(), fCx, fCy, kFront, size) }

        // Back twin: slightly smaller (0.88x) peeking bottom-right (or top-right for narrow tall shapes like teardrops)
        val tall = bh > bw * 1.15f
        val kBack = kFront * 0.88f
        val bCx = if (tall) 59.5f * s else 58.5f * s
        val bCy = if (tall) 39.5f * s else 57.5f * s
        val backBmp = transformBitmap(silhouette, box.centerX(), box.centerY(), bCx, bCy, kBack, size)

        val frontMask = alphaMask(frontBmp, size)
        val backMask = alphaMask(backBmp, size)
        val glyphMask = markBmp?.let { alphaMask(it, size) }
        frontBmp.recycle()
        backBmp.recycle()
        markBmp?.recycle()

        val px = composeTwoPlane(frontMask, backMask, glyphMask, ramp, size, contour)
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(px, 0, size, 0, 0, size, size)
        }
    }

    /**
     * Chrome: the sole 4-colour platform anchor (brightened hue-shifted sectors + white ring + blue→periwinkle hub),
     * plate-less over Quiet Current's soft shadow. Mirrors `_chrome` in Concept 1.
     */
    fun renderChrome(size: Int, contour: Boolean): Bitmap {
        val s = size / 100f
        val cx = 50f * s
        val cy = 50f * s
        val r = 41f * s
        val kRad = 22f * s

        val art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(art)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)

        data class Sector(val c1: Int, val c2: Int, val a0: Float, val a1: Float)
        val sectors = listOf(
            Sector(0xFFFF4141.toInt(), 0xFFFF7A8A.toInt(), -150f, -30f),
            Sector(0xFFFFC400.toInt(), 0xFFFFD96B.toInt(), -30f, 90f),
            Sector(0xFF00B85C.toInt(), 0xFF4FE0C0.toInt(), 90f, 210f),
        )
        for (sec in sectors) {
            val midRad = Math.toRadians(((sec.a0 + sec.a1) / 2f).toDouble())
            val x0 = cx - r * cos(midRad).toFloat()
            val y0 = cy - r * sin(midRad).toFloat()
            val x1 = cx + r * cos(midRad).toFloat()
            val y1 = cy + r * sin(midRad).toFloat()
            paint.shader = LinearGradient(x0, y0, x1, y1, intArrayOf(sec.c1, sec.c1, sec.c2), floatArrayOf(0f, 0.25f, 1f), Shader.TileMode.CLAMP)
            val a0r = Math.toRadians(sec.a0.toDouble())
            val k0r = Math.toRadians((sec.a0 + 60f).toDouble())
            val k1r = Math.toRadians((sec.a1 + 60f).toDouble())
            val path = Path().apply {
                moveTo(cx + kRad * cos(k0r).toFloat(), cy + kRad * sin(k0r).toFloat())
                lineTo(cx + r * cos(a0r).toFloat(), cy + r * sin(a0r).toFloat())
                arcTo(rect, sec.a0, sec.a1 - sec.a0, false)
                lineTo(cx + kRad * cos(k1r).toFloat(), cy + kRad * sin(k1r).toFloat())
                close()
            }
            c.drawPath(path, paint)
        }
        paint.shader = null
        paint.color = Color.WHITE
        c.drawCircle(cx, cy, 21f * s, paint)
        paint.shader = LinearGradient(cx - 16f * s, cy - 16f * s, cx + 16f * s, cy + 16f * s,
            0xFF2F7BFF.toInt(), 0xFF9AA8FF.toInt(), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, 16f * s, paint)
        if (contour) {
            paint.shader = null
            paint.color = 0x59FFFFFF
            c.drawCircle(45f * s, 45f * s, 5f * s, paint)
        }
        return wrapWithShadow(art, size)
    }

    /**
     * Google Photos: Concept 1's single-family warm orange→coral-pink pinwheel with a luminous blossom core,
     * plate-less over Quiet Current's soft shadow. Mirrors `_photos` in Concept 1.
     */
    fun renderPhotos(size: Int, contour: Boolean): Bitmap {
        val s = size / 100f
        val cx = 50f * s
        val cy = 50f * s
        val art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(art)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bladeColors = listOf(
            0xFFFF6400.toInt() to 0xFFFF9A3C.toInt(),
            0xFFFF4F6A.toInt() to 0xFFFF9AC0.toInt(),
            0xFFFFAA00.toInt() to 0xFFFFD36B.toInt(),
            0xFFFF7A3A.toInt() to 0xFFFFB2C6.toInt(),
        )
        val blade = Path().apply {
            moveTo(50f * s, 52f * s)
            lineTo(50f * s, 9f * s)
            arcTo(RectF(28.5f * s, 9f * s, 71.5f * s, 52f * s), -90f, 180f, false)
            close()
        }
        for (i in 0..3) {
            c.save()
            c.rotate(i * 90f, cx, cy)
            val (c1, c2) = bladeColors[i]
            paint.shader = LinearGradient(cx, 9f * s, cx, 52f * s, c1, c2, Shader.TileMode.CLAMP)
            paint.alpha = 245
            c.drawPath(blade, paint)
            c.restore()
        }
        paint.alpha = 255
        paint.shader = RadialGradient(
            cx, cy, 17f * s,
            intArrayOf(0xFFFFF2C8.toInt(), 0xF2FF7FB0.toInt(), 0x00FF7FB0),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, 17f * s, paint)
        if (contour) {
            paint.shader = LinearGradient(0f, 9f * s, 0f, 48f * s, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
            c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        }
        return wrapWithShadow(art, size)
    }

    /** Wraps an arbitrary plate-less bitmap (e.g., Chrome, Photos, or game art) with Quiet Current's soft shadow. */
    fun wrapWithShadow(art: Bitmap, size: Int): Bitmap {
        val n = size * size
        val s = size / 100f
        val px = IntArray(n)
        art.getPixels(px, 0, size, 0, 0, size, size)
        art.recycle()

        val mask = FloatArray(n) { (px[it] ushr 24) / 255f }
        val amb = shiftBlur(mask, size, 0f, 3.0f * s, 4.2f * s)
        val tight = shiftBlur(mask, size, 0f, 1.0f * s, 1.3f * s)

        val out = IntArray(n)
        for (i in 0 until n) {
            var r = 0f; var g = 0f; var b = 0f; var a = 0f
            fun over(cr: Float, cg: Float, cb: Float, sa: Float) {
                if (sa <= 0.0005f) return
                val inv = 1f - sa
                r = cr * sa + r * inv; g = cg * sa + g * inv; b = cb * sa + b * inv
                a = sa + a * inv
            }
            over(SHADOW_RGB[0], SHADOW_RGB[1], SHADOW_RGB[2], (amb[i] * 0.26f).coerceIn(0f, 1f))
            over(SHADOW_RGB[0], SHADOW_RGB[1], SHADOW_RGB[2], (tight[i] * 0.20f).coerceIn(0f, 1f))
            val sa = mask[i]
            if (sa > 0.001f) {
                val p = px[i]
                over(Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f, sa)
            }
            out[i] = if (a <= 0.002f) 0 else {
                val invA = 1f / a
                ((a * 255f).roundToInt().coerceIn(0, 255) shl 24) or
                    (c255(r * invA) shl 16) or (c255(g * invA) shl 8) or c255(b * invA)
            }
        }
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, size, 0, 0, size, size)
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun shiftBlur(src: FloatArray, size: Int, dx: Float, dy: Float, sigma: Float): FloatArray {
        val shifted = FloatArray(size * size)
        val ix = dx.roundToInt()
        val iy = dy.roundToInt()
        for (y in 0 until size) {
            val sy = y - iy
            if (sy !in 0 until size) continue
            val rowD = y * size
            val rowS = sy * size
            for (x in 0 until size) {
                val sx = x - ix
                if (sx in 0 until size) shifted[rowD + x] = src[rowS + sx]
            }
        }
        return Puffy.boxBlur(shifted, size, sigma)
    }

    private fun alphaMask(bmp: Bitmap, size: Int): FloatArray {
        val argb = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(size * size)
        argb.getPixels(px, 0, size, 0, 0, size, size)
        if (argb !== bmp) argb.recycle()
        return FloatArray(size * size) { (px[it] ushr 24) / 255f }
    }

    private fun nonEmptyBounds(bmp: Bitmap): RectF {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((px[row + x] ushr 24) > 20) {
                    if (x < x0) x0 = x
                    if (x > x1) x1 = x
                    if (y < y0) y0 = y
                    if (y > y1) y1 = y
                }
            }
        }
        return if (x1 < x0) RectF() else RectF(x0.toFloat(), y0.toFloat(), (x1 + 1).toFloat(), (y1 + 1).toFloat())
    }

    private fun fitAlphaToRect(src: Bitmap, target: RectF, spanShare: Float, size: Int): FloatArray? {
        val box = nonEmptyBounds(src)
        if (box.isEmpty) return null
        val maxTarget = min(target.width(), target.height()) * spanShare
        val k = (maxTarget / max(1f, max(box.width(), box.height()))).coerceIn(0.45f, 1.55f)
        val dst = transformBitmap(src, box.centerX(), box.centerY(), target.centerX(), target.centerY(), k, size)
        val mask = alphaMask(dst, size)
        dst.recycle()
        return mask
    }

    private fun transformBitmap(
        src: Bitmap,
        srcCx: Float,
        srcCy: Float,
        dstCx: Float,
        dstCy: Float,
        scale: Float,
        size: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            translate(dstCx, dstCy)
            scale(scale, scale)
            translate(-srcCx, -srcCy)
            drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    private fun rgb(c: Int) = floatArrayOf(((c ushr 16) and 0xFF) / 255f, ((c ushr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
    private fun c255(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
}
