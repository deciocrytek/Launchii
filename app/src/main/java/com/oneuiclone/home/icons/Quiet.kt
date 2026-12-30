package com.oneuiclone.home.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import kotlin.math.roundToInt

/** All options travel with a render request, including background renders for inactive Spaces. */
data class QuietStyle(
    val color: Int = HONEY,
    val transparency: Int = 62,
    val outline: Int = 25,
    val shape: String = IconShape.CIRCLE,
) {
    val plate: Int get() {
        val base = if (ColorUtils.calculateLuminance(color) > .32) 0xFF161429.toInt() else 0xFFFFF9EE.toInt()
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base, color, .14f), ((100 - transparency) * 2.55f).roundToInt())
    }
    val rim get() = ColorUtils.setAlphaComponent(color, (outline * 2.55f).roundToInt())

    companion object {
        const val HONEY = 0xFFFFE8CF.toInt()
        const val ICE = 0xFFCDF0FF.toInt()
        const val IRIS = 0xFFE4D6FF.toInt()
        val presets = mapOf(HONEY to "Honey", ICE to "Ice", IRIS to "Iris")
    }
}

internal object Quiet {
    /** Stroked symbols on a 24-unit grid. Calendar's day is drawn separately. */
    private fun symbol(pkg: String?): String? = when (pkg) {
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer" ->
            "M6,2.5Q7,2.5 7.5,4L9,8Q9.3,9 7,11Q9,15 13,17L15,15Q16,14 17,14.6L21,16.5Q22,17 21.5,19Q21,22 18,21.5Q5,19 2.5,6Q2,2.5 6,2.5Z"
        "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging" ->
            "M4,17A9.5,9.5 0,1 1,8,20.6L2,22Z"
        "com.google.android.gm" ->
            "M2,19V6Q2,3 5,5L12,10.5L19,5Q22,3 22,6V19H18V11L12,15.3L6,11V19Z"
        "com.google.android.apps.maps" ->
            "M12,22Q4,14 4,10A8,8 0,1 1,20,10Q20,14 12,22ZM15,10A3,3 0,1 1,9,10A3,3 0,1 1,15,10Z"
        "com.google.android.calendar", "com.android.calendar", "com.samsung.android.calendar" ->
            "M6,4H18Q21,4 21,7V18Q21,21 18,21H6Q3,21 3,18V7Q3,4 6,4ZM8,2V6M16,2V6M3,9H21"
        "com.spotify.music" ->
            "M22,12A10,10 0,1 1,2,12A10,10 0,1 1,22,12ZM5.8,9Q12,7 18.3,10M6.6,12.3Q12,10.3 17.2,13.2M7.6,15.4Q12,14 16.2,16"
        "com.instagram.android" ->
            "M8,3H16Q21,3 21,8V16Q21,21 16,21H8Q3,21 3,16V8Q3,3 8,3ZM16,12A4,4 0,1 1,8,12A4,4 0,1 1,16,12ZM17,7h.2"
        "com.google.android.youtube" ->
            "M6,4.5H18Q22.5,4.5 22.5,9V15Q22.5,19.5 18,19.5H6Q1.5,19.5 1.5,15V9Q1.5,4.5 6,4.5ZM10,8.6L15.4,12L10,15.4Z"
        "com.google.android.apps.docs" -> "M9,3.5H15L22,15.5L19,21H5L2,15.5ZM9,3.5L16,15.5M15,3.5L5,21M8,15.5H22"
        "com.google.android.apps.books", "com.amazon.kindle" ->
            "M12,6Q7,3 2,5V19Q7,17 12,20Q17,17 22,19V5Q17,3 12,6V20"
        "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage" ->
            "M20,13A8,8 0,1 1,4,13A8,8 0,1 1,20,13ZM12,8V13L15,15M2,6L6,2M18,2L22,6M6,19L4,22M18,19L20,22"
        "com.android.camera2", "com.google.android.GoogleCamera", "com.sec.android.app.camera" ->
            "M5,6H8L10,3H14L16,6H19Q22,6 22,9V17Q22,20 19,20H5Q2,20 2,17V9Q2,6 5,6ZM16,13A4,4 0,1 1,8,13A4,4 0,1 1,16,13Z"
        "com.android.chrome", "com.chrome.beta" ->
            "M22,12A10,10 0,1 1,2,12A10,10 0,1 1,22,12ZM16,12A4,4 0,1 1,8,12A4,4 0,1 1,16,12ZM12,8H21M8.6,14L4,6M15.4,14L11,22"
        "com.sec.android.app.sbrowser" ->
            "M20,12A8,8 0,1 1,4,12A8,8 0,1 1,20,12ZM2,18Q-1,14 10,9Q21,3 22,6Q25,10 14,15Q3,21 2,18Z"
        "com.google.android.documentsui", "com.android.documentsui", "com.google.android.apps.nbu.files", "com.sec.android.app.myfiles" ->
            "M2,6Q2,4 4,4H9L12,7H20Q22,7 22,9V18Q22,20 20,20H4Q2,20 2,18Z"
        "com.google.android.apps.docs.editors.docs" ->
            "M5,2H14L19,7V22H5ZM14,2V8H19M9,12H15M9,16H14"
        "com.google.android.keep", "com.samsung.android.app.notes" ->
            "M5,2H19V18L15,22H5ZM15,22V18H19M8,7H16M8,11H16M8,15H12"
        "com.decio.ledgii", "app.ledgii" ->
            "M8,2H16Q20,2 20,6V18Q20,22 16,22H8Q4,22 4,18V6Q4,2 8,2ZM8,7H16M8,11H16M8,15H12"
        "com.google.android.apps.dynamite" ->
            "M3,3H17V13H9L3,17ZM21,8V21L16,17H11"
        "com.android.settings" ->
            "M10,2H14L15,5L18,5L21,9L19,12L21,15L18,19L15,19L14,22H10L9,19L6,19L3,15L5,12L3,9L6,5L9,5ZM15.5,12A3.5,3.5 0,1 1,8.5,12A3.5,3.5 0,1 1,15.5,12Z"
        else -> null
    }

    fun render(size: Int, pkg: String?, style: QuietStyle, fallback: () -> Bitmap): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val s = size.toFloat()
        val ink = style.color
        p.color = style.plate
        val edge = IconShape.path(s, style.shape)
        canvas.drawPath(edge, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = (s / 65f).coerceAtLeast(1f)
        p.color = style.rim
        canvas.drawPath(edge, p)

        val path = symbol(pkg)
        if (path == null && pkg != "com.sec.android.gallery3d" && pkg != "com.google.android.apps.photos") {
            drawOutline(canvas, fallback(), s, ink, p)
        } else {
            canvas.translate(s * .27f, s * .27f)
            canvas.scale(s * .46f / 24f, s * .46f / 24f)
            p.color = ink
            p.strokeWidth = 1.62f
            p.strokeJoin = Paint.Join.ROUND
            p.strokeCap = Paint.Cap.ROUND
            if (path != null) {
                canvas.drawPath(PathParser.createPathFromPathData(path), p)
                if (pkg?.endsWith(".calendar") == true) {
                    p.style = Paint.Style.FILL
                    p.textSize = 9.5f
                    p.textAlign = Paint.Align.CENTER
                    canvas.drawText(java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH).toString(), 12f, 18.6f, p)
                }
            } else {
                p.strokeWidth = 1.35f
                repeat(8) {
                    canvas.drawOval(9.85f, 2.2f, 14.15f, 10.6f, p)
                    canvas.rotate(45f, 12f, 12f)
                }
            }
        }
        return out
    }

    /** Trace both outer and inner edges. Keep thin details instead of eroding small symbols away. */
    internal fun drawOutline(canvas: Canvas, glyph: Bitmap, size: Float, ink: Int, p: Paint, fraction: Float = .425f) {
        val n = glyph.width
        val pixels = IntArray(n * n)
        glyph.getPixels(pixels, 0, n, 0, 0, n, n)
        val bounds = Rect()
        for (i in pixels.indices) if (pixels[i] ushr 24 > 60) {
            val x = i % n; val y = i / n
            bounds.union(x, y, x + 1, y + 1)
        }
        require(!bounds.isEmpty)
        val radius = maxOf(1, maxOf(bounds.width(), bounds.height()) / 19)
        val offsets = intArrayOf(-radius, radius, -radius*n, radius*n, -radius*n-radius, -radius*n+radius, radius*n-radius, radius*n+radius)
        val edge = IntArray(pixels.size)
        for (i in pixels.indices) {
            val a = pixels[i] ushr 24
            if (a == 0) continue
            var inside = 0
            if (i % n in radius until n-radius && i / n in radius until n-radius) {
                inside = offsets.minOf { pixels[i + it] ushr 24 }
            }
            edge[i] = ColorUtils.setAlphaComponent(ink, (a - inside).coerceAtLeast(0))
        }
        val mask = Bitmap.createBitmap(edge, n, n, Bitmap.Config.ARGB_8888)
        val scale = fraction * size / maxOf(bounds.width(), bounds.height())
        val x = (size - bounds.width() * scale) / 2
        val y = (size - bounds.height() * scale) / 2
        p.alpha = 255
        canvas.drawBitmap(mask, bounds, RectF(x, y, size - x, size - y), p)
    }
}
