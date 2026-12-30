package com.oneuiclone.home.icons

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Neumorphism-centric icon themes for Launchii:
 * - [Style.CLOUD_CLAY] (N1): mist-porcelain extruded soft pillows with raised silicone brand symbols.
 * - [Style.OBSIDIAN_TACTILE] (N2): dark anodized charcoal hardware keycaps with scooped circular
 *   thumb-dishes, warm ivory symbols, and a glowing corner micro-LED tinted to each app's colour family.
 */
object Neumorph {

    enum class Style { CLOUD_CLAY, OBSIDIAN_TACTILE }

    // Cloud Clay (N1) surface & palette constants
    const val CLAY_PLATE = 0xFFE7EDF5.toInt()
    const val CLAY_FOLDER = 0xE8DDE5F0.toInt()
    const val CLAY_INK = 0xFF2B3445.toInt()
    const val CLAY_ACCENT = 0xFF2E6CE6.toInt()
    const val CLAY_RIM = 0xB8FFFFFF.toInt()

    // Obsidian Tactile (N2) surface & palette constants
    const val OBSIDIAN_PLATE = 0xFF21242B.toInt()
    const val OBSIDIAN_FOLDER = 0xEC1A1C22.toInt()
    const val OBSIDIAN_INK = 0xFFEFF3FA.toInt()
    const val OBSIDIAN_ACCENT = 0xFF5EA2FF.toInt()
    const val OBSIDIAN_RIM = 0x66485060

    enum class Role(
        val clayInk: Int,
        val clayAccent: Int,
        val claySecondary: Int,
        val led: Int,
        val ledSoft: Int,
    ) {
        BLUE(0xFF2E6CE6.toInt(), 0xFF5A92FA.toInt(), 0xFF1E4DB5.toInt(), 0xFF5EA2FF.toInt(), 0xFFA7CCFF.toInt()),
        CORAL(0xFFE04B4B.toInt(), 0xFFF7796B.toInt(), 0xFFB53038.toInt(), 0xFFFF6B6B.toInt(), 0xFFFFB3B3.toInt()),
        EMERALD(0xFF1A9972.toInt(), 0xFF44BF96.toInt(), 0xFF107054.toInt(), 0xFF3EE0A5.toInt(), 0xFF9FF2D3.toInt()),
        AMBER(0xFFD97E1C.toInt(), 0xFFF2A544.toInt(), 0xFFA85D0E.toInt(), 0xFFFFB84D.toInt(), 0xFFFFE0A6.toInt()),
        BERRY(0xFFC93B7E.toInt(), 0xFFEC6AA5.toInt(), 0xFF96235A.toInt(), 0xFFF472B6.toInt(), 0xFFFBC0DE.toInt()),
        INDIGO(0xFF5A4CE0.toInt(), 0xFF877AF5.toInt(), 0xFF3E32B0.toInt(), 0xFF9A8CFF.toInt(), 0xFFD1CBFF.toInt()),
        CYAN(0xFF1294B8.toInt(), 0xFF46BBE0.toInt(), 0xFF0A6D8A.toInt(), 0xFF38D9F5.toInt(), 0xFFA6EEFC.toInt()),
        SLATE(0xFF343D4F.toInt(), 0xFF5A6780.toInt(), 0xFF1F2633.toInt(), 0xFFE2E8F0.toInt(), 0xFFFFFFFF.toInt()),
    }

    /** Maps any app's dominant brand colour onto a cohesive curated [Role]. */
    fun pickRole(color: Int): Role {
        val r = ((color ushr 16) and 0xFF) / 255f
        val g = ((color ushr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val d = hi - lo
        val sat = if (hi == 0f) 0f else d / hi
        if (sat < 0.16f || hi < 0.16f) return Role.SLATE
        val hue = when {
            d == 0f -> 0f
            hi == r -> ((g - b) / d + if (g < b) 6f else 0f) * 60f
            hi == g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return when {
            hue < 18f || hue >= 342f -> Role.CORAL
            hue < 62f -> Role.AMBER
            hue < 164f -> Role.EMERALD
            hue < 204f -> Role.CYAN
            hue < 244f -> Role.BLUE
            hue < 292f -> Role.INDIGO
            else -> Role.BERRY
        }
    }

    fun styleForLook(look: String): Style? = when (look) {
        IconFactory.LOOK_CLOUD_CLAY -> Style.CLOUD_CLAY
        IconFactory.LOOK_OBSIDIAN_TACTILE -> Style.OBSIDIAN_TACTILE
        else -> null
    }

    private fun knownKey(pkg: String?): String? = when (pkg) {
        "com.google.android.apps.accessibility.magnifier", "com.google.android.apps.magnifier" -> "zoom"
        "com.google.android.apps.youtube.music" -> "ytmusic"
        "app.feedii" -> "feedii"
        "com.t3tools.t3code" -> "t3"
        "com.instagram.android", "com.instagram.lite" -> "instagram"
        "com.waze" -> "waze"
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary" -> "chrome"
        "com.google.android.apps.photos" -> "photos"
        "com.decio.twincamera" -> "twincam"
        "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging" -> "messages"
        "com.museapp.muse" -> "muse"
        "com.skipii" -> "fastforward"
        "com.derek.arrudaledger", "com.decio.ledgii", "app.ledgii" -> "ledgii"
        "com.google.android.googlequicksearchbox" -> "google"
        "com.google.android.apps.maps" -> "maps"
        "com.google.android.youtube" -> "youtube"
        "com.google.android.apps.docs" -> "drive"
        "com.google.android.calendar", "com.android.calendar", "com.samsung.android.calendar" -> "calendar"
        "com.google.android.keep" -> "keep"
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer" -> "gphone"
        "com.google.android.gm" -> "gmail"
        "com.google.android.apps.bard" -> "gemini"
        "com.twitter.android" -> "x"
        "com.instagram.barcelona" -> "threads"
        "com.life360.android.safetymapd" -> "life360"
        "com.facebook.katana" -> "facebook"
        "com.scopely.monopolygo" -> "monopoly"
        "com.github.android" -> "github"
        else -> null
    }

    private fun knownRole(key: String): Role = when (key) {
        "zoom", "chrome", "google", "drive", "calendar", "facebook" -> Role.BLUE
        "ytmusic", "fastforward", "youtube", "gmail", "monopoly" -> Role.CORAL
        "photos", "messages", "ledgii", "maps", "gphone" -> Role.EMERALD
        "feedii", "twincam", "keep" -> Role.AMBER
        "instagram", "life360" -> Role.BERRY
        "split", "muse", "gemini" -> Role.INDIGO
        "waze" -> Role.CYAN
        else -> Role.SLATE
    }

    fun render(
        style: Style,
        size: Int,
        pkg: String?,
        dominantColor: Int,
        shape: String = IconShape.current,
        contour: Boolean = IconFactory.iconShine,
        fallback: () -> Bitmap,
    ): Bitmap {
        val key = knownKey(pkg)
        val role = if (key != null) knownRole(key) else pickRole(dominantColor)
        return renderInternal(style, size, key, role, shape, contour, fallback)
    }

    fun split(style: Style, size: Int, shape: String = IconShape.container): Bitmap =
        renderInternal(style, size, "split", Role.INDIGO, shape, IconFactory.iconShine) { error("split") }

    private fun renderInternal(
        style: Style,
        size: Int,
        key: String?,
        role: Role,
        shape: String,
        contour: Boolean,
        fallback: () -> Bitmap,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val s = size.toFloat()
        val platePath = IconShape.path(s, shape)

        when (style) {
            Style.CLOUD_CLAY -> drawCloudClayPlate(canvas, s, platePath, contour)
            Style.OBSIDIAN_TACTILE -> drawObsidianPlate(canvas, s, platePath, shape, role, contour)
        }

        if (key != null) {
            drawKnownGlyph(canvas, style, s, key, role)
        } else {
            val glyph = fallback()
            try {
                drawFallbackGlyph(canvas, style, s, glyph, role)
            } finally {
                if (!glyph.isRecycled) glyph.recycle()
            }
        }

        // Clip cleanly to the active IconShape so corner pixels are always crisp transparent
        val clipped = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cc = Canvas(clipped)
        val cp = Paint(Paint.ANTI_ALIAS_FLAG)
        cc.drawPath(platePath, cp)
        cp.xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        cc.drawBitmap(out, 0f, 0f, cp)
        out.recycle()
        return clipped
    }

    private fun drawCloudClayPlate(canvas: Canvas, s: Float, platePath: Path, contour: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Domed mist-porcelain pillow gradient (N1 Cloud Clay)
        p.shader = LinearGradient(
            s * 0.10f, s * 0.08f, s * 0.90f, s * 0.92f,
            intArrayOf(0xFFF6F9FE.toInt(), 0xFFE7EDF5.toInt(), 0xFFD5DFEC.toInt()),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(platePath, p)
        p.shader = null

        // Soft upper-left inner dome highlight bloom
        canvas.save()
        canvas.clipPath(platePath)
        p.shader = RadialGradient(
            s * 0.24f, s * 0.20f, s * 0.62f,
            intArrayOf(0x70FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, s, s, p)
        p.shader = null

        // Soft pillowed inner bevel rim (top-left bright white -> bottom-right cool slate)
        if (contour) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = max(1.5f, s * 0.032f)
            p.shader = LinearGradient(
                0f, 0f, s, s,
                intArrayOf(0xF0FFFFFF.toInt(), 0x10FFFFFF, 0x669CB0CC),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(platePath, p)
            p.shader = null
            p.style = Paint.Style.FILL
        }
        canvas.restore()
    }

    private fun drawObsidianPlate(
        canvas: Canvas,
        s: Float,
        platePath: Path,
        shape: String,
        role: Role,
        contour: Boolean,
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Anodized graphite keycap gradient (N2 Obsidian Tactile)
        p.shader = LinearGradient(
            s * 0.08f, s * 0.08f, s * 0.92f, s * 0.92f,
            intArrayOf(0xFF2D323D.toInt(), 0xFF21242B.toInt(), 0xFF16181E.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(platePath, p)
        p.shader = null

        canvas.save()
        canvas.clipPath(platePath)

        // Precision specular rim along the outer keycap edge
        if (contour) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = max(1.4f, s * 0.028f)
            p.shader = LinearGradient(
                0f, 0f, s, s,
                intArrayOf(0xC2525B6E.toInt(), 0x162A2E38, 0xB0090A0D.toInt()),
                floatArrayOf(0f, 0.46f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(platePath, p)
            p.shader = null
            p.style = Paint.Style.FILL
        }

        // Scooped circular concave thumb-dish centered slightly below midpoint
        val dcx = s * 0.50f
        val dcy = s * 0.52f
        val dr = s * 0.352f
        p.shader = LinearGradient(
            dcx - dr, dcy - dr, dcx + dr, dcy + dr,
            intArrayOf(0xFF14161B.toInt(), 0xFF1F2229.toInt(), 0xFF2D333F.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(dcx, dcy, dr, p)
        p.shader = null

        // Subtle inner rim around the concave thumb-dish (top-left shadow -> bottom-right catchlight)
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1f, s * 0.015f)
        p.shader = LinearGradient(
            dcx - dr, dcy - dr, dcx + dr, dcy + dr,
            intArrayOf(0xAA0A0B0E.toInt(), 0x18252933, 0x7A475063),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(dcx, dcy, dr, p)
        p.shader = null
        p.style = Paint.Style.FILL

        // Signature recessed hardware micro-LED pip in upper-right corner
        val isRound = shape == IconShape.CIRCLE
        val lx = s * if (isRound) 0.74f else 0.805f
        val ly = s * if (isRound) 0.25f else 0.195f
        // Local colored ambient glow onto the matte graphite surface
        p.shader = RadialGradient(
            lx, ly, s * 0.088f,
            intArrayOf(ColorUtils.setAlphaComponent(role.led, 0x80), ColorUtils.setAlphaComponent(role.led, 0)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(lx, ly, s * 0.088f, p)
        p.shader = null
        // Dark recessed LED socket
        p.color = 0xFF111318.toInt()
        canvas.drawCircle(lx, ly, s * 0.041f, p)
        // Glowing LED lens
        p.color = role.led
        canvas.drawCircle(lx, ly, s * 0.027f, p)
        // Tiny bright specular glint
        p.color = 0xD8FFFFFF.toInt()
        canvas.drawCircle(lx - s * 0.007f, ly - s * 0.007f, s * 0.009f, p)

        canvas.restore()
    }

    /** Renders a fallback app silhouette (from its adaptive monochrome or tonal layer) into either theme. */
    private fun drawFallbackGlyph(canvas: Canvas, style: Style, s: Float, glyph: Bitmap, role: Role) {
        val box = alphaBounds(glyph) ?: return
        val span = if (style == Style.CLOUD_CLAY) 0.56f else 0.48f
        val scale = (span * s / max(box.width(), box.height())).coerceAtMost(s * 0.60f)
        val dw = box.width() * scale
        val dh = box.height() * scale
        val cy = if (style == Style.OBSIDIAN_TACTILE) s * 0.52f else s * 0.50f
        val dst = RectF((s - dw) / 2f, cy - dh / 2f, (s + dw) / 2f, cy + dh / 2f)

        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (style == Style.CLOUD_CLAY) {
            // Soft upper-left white glint
            p.colorFilter = PorterDuffColorFilter(0xB8FFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
            val offL = s * 0.012f
            canvas.drawBitmap(glyph, box, RectF(dst.left - offL, dst.top - offL, dst.right - offL, dst.bottom - offL), p)
            // Soft lower-right cool-slate cast shadow
            p.colorFilter = PorterDuffColorFilter(0x708FA1BA, PorterDuff.Mode.SRC_IN)
            val offD = s * 0.020f
            canvas.drawBitmap(glyph, box, RectF(dst.left + offD, dst.top + offD, dst.right + offD, dst.bottom + offD), p)
            // Primary curated silicone ink
            p.colorFilter = PorterDuffColorFilter(role.clayInk, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(glyph, box, dst, p)
        } else {
            // Deep contact shadow inside the dark thumb-dish
            p.colorFilter = PorterDuffColorFilter(0xB8080A0D.toInt(), PorterDuff.Mode.SRC_IN)
            val offD = s * 0.018f
            canvas.drawBitmap(glyph, box, RectF(dst.left, dst.top + offD, dst.right, dst.bottom + offD), p)
            // Crisp warm-ivory legend
            p.colorFilter = PorterDuffColorFilter(OBSIDIAN_INK, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(glyph, box, dst, p)
        }
    }

    private fun alphaBounds(bmp: Bitmap): Rect? {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((px[row + x] ushr 24) > 36) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
            }
        }
        return if (r < l || b < t) null else Rect(l, t, r + 1, b + 1)
    }

    /** Renders one of our 29 signature vector glyphs (+ Split) with tactile relief shadows onto [canvas]. */
    private fun drawKnownGlyph(canvas: Canvas, style: Style, s: Float, key: String, role: Role) {
        val size = s.roundToInt().coerceAtLeast(1)
        val layer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer)

        val ink: Int
        val acc: Int
        val sec: Int
        val cutout: Int
        val glyphScale: Float
        val dyShift: Float
        if (style == Style.CLOUD_CLAY) {
            ink = role.clayInk
            acc = role.clayAccent
            sec = role.claySecondary
            cutout = CLAY_PLATE
            glyphScale = 0.80f
            dyShift = 0f
        } else {
            ink = OBSIDIAN_INK
            acc = role.led
            sec = role.ledSoft
            cutout = 0xFF1E2128.toInt()
            glyphScale = 0.72f
            dyShift = 1.8f
        }

        lc.save()
        lc.scale(s / 100f, s / 100f)
        lc.translate(0f, dyShift)
        lc.translate(50f, 50f)
        lc.scale(glyphScale, glyphScale)
        lc.translate(-50f, -50f)
        drawVectorMark(lc, key, ink, acc, sec, cutout)
        lc.restore()

        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (style == Style.CLOUD_CLAY) {
            // Subtle upper-left specular glint
            val blur = max(1f, s * 0.014f)
            val shP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = PorterDuffColorFilter(0x948FA1BA.toInt(), PorterDuff.Mode.SRC_IN)
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            }
            val off = s * 0.018f
            canvas.drawBitmap(layer, off, off * 1.15f, shP)

            val hiP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = PorterDuffColorFilter(0xB8FFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
                maskFilter = BlurMaskFilter(max(0.8f, s * 0.008f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawBitmap(layer, -s * 0.010f, -s * 0.010f, hiP)
            canvas.drawBitmap(layer, 0f, 0f, p)
        } else {
            // Contact drop shadow inside the dark concave thumb-dish
            val shP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = PorterDuffColorFilter(0xB8080A0D.toInt(), PorterDuff.Mode.SRC_IN)
                maskFilter = BlurMaskFilter(max(1f, s * 0.016f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawBitmap(layer, 0f, s * 0.018f, shP)
            canvas.drawBitmap(layer, 0f, 0f, p)
        }
        layer.recycle()
    }

    /** Crisp 0..100 vector marks matching N1 Cloud Clay and N2 Obsidian Tactile. */
    private fun drawVectorMark(c: Canvas, key: String, ink: Int, acc: Int, sec: Int, cutout: Int) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = ink
        }
        fun path(d: String) = PathParser.createPathFromPathData(d)

        when (key) {
            "zoom" -> {
                stroke.color = ink; stroke.strokeWidth = 7.2f
                c.drawCircle(43.5f, 43.5f, 19.5f, stroke)
                stroke.strokeWidth = 6.4f
                c.drawLine(43.5f, 34f, 43.5f, 53f, stroke)
                c.drawLine(34f, 43.5f, 53f, 43.5f, stroke)
                stroke.strokeWidth = 7.6f
                c.drawLine(58f, 58f, 65.5f, 65.5f, stroke)
                stroke.color = acc; stroke.strokeWidth = 6.0f
                c.drawCircle(72.5f, 72.5f, 6.8f, stroke)
            }
            "ytmusic" -> {
                stroke.color = ink; stroke.strokeWidth = 6.2f
                c.drawCircle(50f, 50f, 27.5f, stroke)
                stroke.strokeWidth = 2.0f; stroke.alpha = 108
                c.drawCircle(50f, 50f, 20.2f, stroke)
                stroke.alpha = 255
                val tri = path("M43.5 37.5 L64.5 50 L43.5 62.5 Z")
                fill.color = acc; c.drawPath(tri, fill)
                stroke.color = acc; stroke.strokeWidth = 3.6f; c.drawPath(tri, stroke)
            }
            "feedii" -> {
                fill.color = ink
                c.drawPath(path("M46.5 19 C42.5 30.2 26.5 44.5 26.5 58.8 A20 20 0 0 0 66.5 58.8 C66.5 44.5 50.5 30.2 46.5 19 Z"), fill)
                fill.color = acc
                c.drawCircle(70.5f, 27.5f, 7.6f, fill)
            }
            "split" -> {
                stroke.strokeWidth = 7.2f
                stroke.color = ink
                c.drawRoundRect(23f, 19f, 77f, 45.5f, 10f, 10f, stroke)
                stroke.color = sec
                c.drawRoundRect(23f, 54.5f, 77f, 81f, 10f, 10f, stroke)
            }
            "t3" -> {
                fill.color = ink
                fill.textSize = 48f
                fill.textAlign = Paint.Align.CENTER
                fill.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                fill.letterSpacing = -0.05f
                c.drawText("T3", 50f, 67.5f, fill)
            }
            "instagram" -> {
                stroke.color = ink; stroke.strokeWidth = 6.8f
                c.drawRoundRect(21.5f, 21.5f, 78.5f, 78.5f, 17f, 17f, stroke)
                stroke.strokeWidth = 6.6f
                c.drawCircle(50f, 50f, 13.8f, stroke)
                fill.color = acc
                c.drawCircle(66.5f, 33.5f, 4.5f, fill)
            }
            "waze" -> {
                fill.color = ink
                c.drawPath(path("M25.5 55.5 C23.5 36.5 36.5 22.5 53.5 22.5 C71 22.5 83 34.5 83 50 C83 64 73 72.8 60 73 L41.5 73 C34.5 73 29 70 25 65 C20 67.2 15.8 65 15 60.2 C19.8 60.2 23.5 59 25.5 55.5 Z"), fill)
                fill.color = acc
                c.drawCircle(38f, 78.2f, 6.3f, fill)
                c.drawCircle(65f, 78.2f, 6.3f, fill)
                fill.color = cutout
                c.drawCircle(46.5f, 42.5f, 3.8f, fill)
                c.drawCircle(63.5f, 42.5f, 3.8f, fill)
                stroke.color = cutout; stroke.strokeWidth = 4.2f
                c.drawPath(path("M44.5 52.5 C48.5 59.5 60.5 59.5 64.5 52.5"), stroke)
            }
            "chrome" -> {
                val blades = CHROME_BLADES
                fill.color = ink; fill.alpha = 255; c.drawPath(blades[0], fill)
                fill.color = sec; fill.alpha = 230; c.drawPath(blades[1], fill)
                fill.color = ink; fill.alpha = 184; c.drawPath(blades[2], fill)
                fill.color = acc; fill.alpha = 255; c.drawCircle(50f, 50f, 9.6f, fill)
            }
            "photos" -> {
                c.save()
                c.translate(10f, 10f); c.scale(0.80f, 0.80f)
                fill.color = ink; fill.alpha = 255
                c.drawPath(path("M50 48.2 L50 13 A17.6 17.6 0 0 1 50 48.2 Z"), fill)
                fill.color = acc; fill.alpha = 245
                c.drawPath(path("M51.8 50 L87 50 A17.6 17.6 0 0 1 51.8 50 Z"), fill)
                fill.color = sec; fill.alpha = 224
                c.drawPath(path("M50 51.8 L50 87 A17.6 17.6 0 0 1 50 51.8 Z"), fill)
                fill.color = acc; fill.alpha = 184
                c.drawPath(path("M48.2 50 L13 50 A17.6 17.6 0 0 1 48.2 50 Z"), fill)
                c.restore()
            }
            "twincam" -> {
                fill.color = ink; fill.alpha = 240
                c.drawCircle(37.5f, 50f, 20.5f, fill)
                fill.color = acc; fill.alpha = 204
                c.drawCircle(62.5f, 50f, 20.5f, fill)
                fill.color = cutout; fill.alpha = 76
                c.drawPath(path("M50 33.75 A20.5 20.5 0 0 1 50 66.25 A20.5 20.5 0 0 1 50 33.75 Z"), fill)
                stroke.color = ink; stroke.alpha = 200; stroke.strokeWidth = 2.4f
                c.drawCircle(62.5f, 50f, 20.5f, stroke)
            }
            "messages" -> {
                fill.color = ink
                c.drawPath(path("M50 21 C69.5 21 83 33 83 48.5 C83 64 69.5 75 51 75 C46.5 75 42.5 74.2 38.8 73 L24.5 79.5 L27.8 66.8 C20.5 62 17 55.5 17 48.5 C17 33 30.5 21 50 21 Z"), fill)
                stroke.color = cutout; stroke.alpha = 217; stroke.strokeWidth = 4.6f
                c.drawLine(36f, 45f, 64f, 45f, stroke)
                c.drawLine(36f, 55f, 55f, 55f, stroke)
            }
            "muse" -> {
                stroke.color = ink; stroke.strokeWidth = 8.2f
                c.drawPath(path("M18.5 64.5 C22.5 43.5 27.5 32.5 32 38.5 C35.5 43 31.5 63.5 37 63 C42.5 62.5 46 34 51.5 38.5 C56.5 42.5 52.5 63.5 58.5 63 C64.5 62.5 67.5 35 73 40 C77 44 74 60.5 81.5 57.5"), stroke)
            }
            "fastforward" -> {
                val left = path("M22.5 34 L47 50 L22.5 66 Z")
                val right = path("M50.5 34 L75 50 L50.5 66 Z")
                fill.color = ink; c.drawPath(left, fill)
                stroke.color = ink; stroke.strokeWidth = 6.2f; c.drawPath(left, stroke)
                fill.color = sec; c.drawPath(right, fill)
                stroke.color = sec; stroke.strokeWidth = 6.2f; c.drawPath(right, stroke)
            }
            "ledgii" -> {
                fill.color = ink; fill.alpha = 158
                c.drawPath(path("M25 29.5 H68.5 C71.8 29.5 73.2 26.8 71.2 24.4 L29.5 22.5 C26.2 22.4 24.5 25.5 25 29.5 Z"), fill)
                fill.alpha = 255
                c.drawRoundRect(18f, 29f, 80f, 76f, 11f, 11f, fill)
                fill.color = cutout; fill.alpha = 235
                c.drawRoundRect(56.5f, 42.5f, 83f, 62.5f, 8.5f, 8.5f, fill)
                stroke.color = cutout; stroke.strokeWidth = 6.4f
                c.drawPath(path("M31 40.5 V61 H45"), stroke)
                fill.color = acc; fill.alpha = 255
                c.drawCircle(68.5f, 52.5f, 4.5f, fill)
            }
            "google" -> {
                stroke.color = ink; stroke.strokeWidth = 10.4f; stroke.strokeCap = Paint.Cap.BUTT
                c.drawArc(RectF(28.5f, 28.5f, 71.5f, 71.5f), -42f, -316f, false, stroke)
                fill.color = acc
                c.drawPath(path("M50 44.8 H76.3 C76.6 46.8 76.7 48.6 76.7 50.2 C76.7 52.0 76.5 53.6 76.2 55.2 H50 Z"), fill)
            }
            "maps" -> {
                fill.color = ink
                c.drawPath(path("M50 83 C43 70 28.5 59 28.5 43.5 A21.5 21.5 0 1 1 71.5 43.5 C71.5 59 57 70 50 83 Z"), fill)
                fill.color = cutout
                c.drawCircle(50f, 43.5f, 9.4f, fill)
                fill.color = acc
                c.drawCircle(50f, 43.5f, 4.2f, fill)
            }
            "youtube" -> {
                fill.color = ink
                c.drawPath(path("M50 28 C67 28 77 29.2 80 32.5 C83 36 83 43 83 50 C83 57 83 64 80 67.5 C77 70.8 67 72 50 72 C33 72 23 70.8 20 67.5 C17 64 17 57 17 50 C17 43 17 36 20 32.5 C23 29.2 33 28 50 28 Z"), fill)
                fill.color = cutout
                c.drawPath(path("M43.2 40 L62.5 50 L43.2 60 Z"), fill)
            }
            "drive" -> {
                fill.color = ink; fill.alpha = 255
                c.drawPath(path("M41.5 23.5 H57.5 C59.6 23.5 61.3 24.6 62.3 26.4 L79.8 56.8 C80.8 58.6 79.5 60.8 77.4 60.8 H61.8 L41.5 23.5 Z"), fill)
                fill.color = sec; fill.alpha = 210
                c.drawPath(path("M39.3 25.2 L20.2 58.5 C19.2 60.3 19.2 62.4 20.2 64.2 L27.6 76.6 C28.6 78.3 31.1 78.3 32.1 76.6 L48.5 47.6 L39.3 25.2 Z"), fill)
                fill.color = acc; fill.alpha = 242
                c.drawPath(path("M33.8 77.4 H70.2 C72.2 77.4 74.0 76.3 75.0 74.6 L80.0 65.8 C80.9 64.2 79.8 62.4 77.9 62.4 H42.5 L33.8 77.4 Z"), fill)
            }
            "calendar" -> {
                fill.color = acc
                c.drawRoundRect(33f, 17.5f, 40f, 29.5f, 3.5f, 3.5f, fill)
                c.drawRoundRect(60f, 17.5f, 67f, 29.5f, 3.5f, 3.5f, fill)
                fill.color = ink
                c.drawRoundRect(22f, 24f, 78f, 79f, 12f, 12f, fill)
                fill.color = acc
                c.drawPath(path("M22 39 V36 A12 12 0 0 1 34 24 H66 A12 12 0 0 1 78 36 V39 Z"), fill)
                fill.color = cutout; fill.alpha = 242
                c.drawRoundRect(28f, 42f, 72f, 73f, 6f, 6f, fill)
                fill.color = ink; fill.alpha = 255
                fill.textSize = 26f
                fill.textAlign = Paint.Align.CENTER
                fill.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                val day = Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString()
                c.drawText(day, 50f, 66.5f, fill)
            }
            "keep" -> {
                fill.color = ink
                c.drawPath(path("M27 20 H60 L74 34 V78 C74 80.5 72 82 69.5 82 H30.5 C28 82 27 80.5 27 78 V20 Z"), fill)
                fill.color = acc; fill.alpha = 230
                c.drawPath(path("M60 20 V31 C60 32.8 61.2 34 63 34 H74 Z"), fill)
                fill.color = cutout; fill.alpha = 255
                c.drawPath(path("M50 36.5 C43 36.5 38.5 41.8 38.5 47.8 C38.5 52.2 41.6 55.2 43.8 58.2 V60.8 H56.2 V58.2 C58.4 55.2 61.5 52.2 61.5 47.8 C61.5 41.8 57 36.5 50 36.5 Z"), fill)
                c.drawRoundRect(44.2f, 63.8f, 55.8f, 67.6f, 1.9f, 1.9f, fill)
                c.drawRoundRect(46.2f, 69.5f, 53.8f, 72.9f, 1.7f, 1.7f, fill)
            }
            "gphone" -> {
                fill.color = ink
                c.save()
                c.translate(50f, 50f); c.scale(0.84f, 0.84f); c.translate(-50f, -50f)
                c.drawPath(path("M29 22 C24 22 20 26 20 31 C20 57 43 80 69 80 C74 80 78 76 78 71 V61 C78 58 76 56 73 56 L61 54 C59 54 57 55 56 56 L51 61 C44 58 39 53 36 46 L41 41 C42 40 43 38 43 36 L41 24 C41 21 39 19 36 19 Z"), fill)
                c.restore()
            }
            "gmail" -> {
                stroke.color = ink; stroke.strokeWidth = 10.8f
                c.drawPath(path("M23 71.5 V34 C23 30.8 26.8 29 29.4 31 L50 47.5 L70.6 31 C73.2 29 77 30.8 77 34 V71.5"), stroke)
                stroke.color = acc; stroke.alpha = 242
                c.drawPath(path("M29.4 31 L50 47.5 L70.6 31"), stroke)
            }
            "gemini" -> {
                fill.color = ink
                c.drawPath(path("M50 16.5 C51.8 36.5 63.5 48.2 83.5 50 C63.5 51.8 51.8 63.5 50 83.5 C48.2 63.5 36.5 51.8 16.5 50 C36.5 48.2 48.2 36.5 50 16.5 Z"), fill)
            }
            "x" -> {
                fill.color = ink
                val ribbon = path("M21 22 H37.5 L79 78 H62.5 Z M29.5 27.6 H35.2 L70.5 72.4 H64.8 Z")
                ribbon.fillType = Path.FillType.EVEN_ODD
                c.drawPath(ribbon, fill)
                fill.color = acc
                c.drawPath(path("M70.8 22 H78.8 L56.6 47.8 L52.5 43.3 Z"), fill)
                c.drawPath(path("M21.2 78 H29.2 L47.5 56.7 L43.4 52.2 Z"), fill)
            }
            "threads" -> {
                stroke.color = ink; stroke.strokeWidth = 6.6f
                c.drawPath(path("M68.5 35.5 C64.2 25.5 57.5 20.5 48.8 20.5 C33.2 20.5 23.5 32.5 23.5 50 C23.5 67.5 33.8 79.5 50.8 79.5 C64.8 79.5 74.5 70.5 74.5 57.8 C74.5 46.2 65.5 41.5 53.5 41.5 C43.5 41.5 37.5 46.2 37.5 53.2 C37.5 59.8 42.8 64.0 49.8 64.0 C56.8 64.0 61.5 59.5 62.2 51.2 C62.8 42.5 60.5 34.8 53.8 32.6 C48.2 30.8 42.5 32.8 39.8 36.8"), stroke)
            }
            "life360" -> {
                stroke.color = ink; stroke.strokeWidth = 7.8f
                c.drawCircle(50f, 50f, 23f, stroke)
                fill.color = acc
                c.drawCircle(50f, 50f, 8.4f, fill)
            }
            "facebook" -> {
                fill.color = ink
                c.drawPath(path("M55.2 85 V55.5 H66.2 L68.2 42.2 H55.2 V34.8 C55.2 30.8 56.8 28.2 61.8 28.2 H68.5 V17 C66.8 16.7 62.6 16.4 58 16.4 C48.4 16.4 41.8 22 41.8 32.8 V42.2 H31.5 V55.5 H41.8 V85 Z"), fill)
            }
            "monopoly" -> {
                fill.color = ink
                c.drawPath(path("M32 20 C40 18.2 60 18.2 68 20 L64.5 49 H35.5 Z"), fill)
                fill.color = acc
                c.drawPath(path("M35.9 41.5 H64.1 L63.5 48.2 H36.5 Z"), fill)
                fill.color = ink
                c.drawPath(path("M21 49.5 C34 46.2 66 46.2 79 49.5 C81.5 50.5 81.2 55.2 77.5 56.2 C64 53.2 36 53.2 22.5 56.2 C18.8 55.2 18.5 50.5 21 49.5 Z"), fill)
                c.drawPath(path("M50 65.5 C45 60.5 35.5 61 29.5 67 C25.5 71 21.5 71.2 19.2 68.2 C19.5 75.5 27 79 36 76.8 C42.5 75.2 47 72 50 69.5 C53 72 57.5 75.2 64 76.8 C73 79 80.5 75.5 80.8 68.2 C78.5 71.2 74.5 71 70.5 67 C64.5 61 55 60.5 50 65.5 Z"), fill)
            }
            "github" -> {
                fill.color = ink
                c.drawPath(path("M38.5 81.5 V74.2 C38.5 71.4 39.4 69.2 41.2 67.6 C32.8 66.2 27 60.8 27 51.8 C27 46.2 29.4 41.2 33.4 37.8 C32.2 33.2 32.6 27.6 34.6 23.8 C39.4 24.4 43.4 26.8 46 29.4 C48.6 28.6 51.4 28.6 54 29.4 C56.6 26.8 60.6 24.4 65.4 23.8 C67.4 27.6 67.8 33.2 66.6 37.8 C70.6 41.2 73 46.2 73 51.8 C73 60.8 67.2 66.2 58.8 67.6 C60.6 69.2 61.5 71.4 61.5 74.2 V81.5 Z"), fill)
                stroke.color = ink; stroke.strokeWidth = 4.4f
                c.drawPath(path("M39 74.2 C32.2 75.8 29.5 72 26.8 68.5 C25 66.2 22.8 65.5 20.8 66"), stroke)
            }
        }
    }

    private val CHROME_BLADES: List<Path> by lazy(LazyThreadSafetyMode.NONE) {
        val cx = 50.0; val cy = 50.0; val bigR = 29.0; val smallR = 12.6; val gapDeg = 2.2
        val dx = sqrt(bigR * bigR - smallR * smallR)
        val outerA0 = Math.toDegrees(atan2(-smallR, dx))
        fun fmt(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun pt(r: Double, deg: Double): String {
            val rad = deg * PI / 180.0
            return "${fmt(cx + r * cos(rad))} ${fmt(cy + r * sin(rad))}"
        }
        (0..2).map { k ->
            val rot = k * 120.0
            val aInStart = -90.0 + rot
            val aOutStart = outerA0 + rot
            val aOutEnd = aOutStart - 120.0 + gapDeg
            val aInEnd = aInStart - 120.0 + gapDeg
            val tRad = (aInStart + 90.0) * PI / 180.0
            val nx = -sin(tRad) * 1.15
            val ny = cos(tRad) * 1.15
            val p1x = cx + smallR * cos(aInStart * PI / 180.0) - nx
            val p1y = cy + smallR * sin(aInStart * PI / 180.0) - ny
            val p2x = cx + bigR * cos((aOutStart - gapDeg * 0.45) * PI / 180.0)
            val p2y = cy + bigR * sin((aOutStart - gapDeg * 0.45) * PI / 180.0)
            PathParser.createPathFromPathData(
                "M${fmt(p1x)} ${fmt(p1y)} " +
                    "L${fmt(p2x)} ${fmt(p2y)} " +
                    "A$bigR $bigR 0 0 0 ${pt(bigR, aOutEnd)} " +
                    "L${pt(smallR, aInEnd)} " +
                    "A$smallR $smallR 0 0 1 ${fmt(p1x)} ${fmt(p1y)} Z",
            )
        }
    }

    private data class ShadowKey(val shape: String, val size: Int, val radiusTenths: Int)
    private class CachedShadow(val mask: Bitmap, val pad: Float)
    private val shadowCache = java.util.concurrent.ConcurrentHashMap<ShadowKey, CachedShadow>()
    private val folderRimCache = java.util.concurrent.ConcurrentHashMap<Long, LinearGradient>()

    private fun cachedShadow(shape: String, sizePx: Int, radius: Float): CachedShadow {
        val rTenths = (radius * 10f).roundToInt().coerceAtLeast(10)
        val key = ShadowKey(shape, sizePx, rTenths)
        shadowCache[key]?.let { if (!it.mask.isRecycled) return it }
        if (shadowCache.size >= 12) shadowCache.clear()
        val r = rTenths / 10f
        val pad = (r * 2.4f + 2f).roundToInt().coerceAtLeast(4)
        val dim = sizePx + pad * 2
        val mask = Bitmap.createBitmap(dim, dim, Bitmap.Config.ALPHA_8)
        val c = Canvas(mask)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            maskFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)
        }
        c.translate(pad.toFloat(), pad.toFloat())
        c.drawPath(IconShape.path(sizePx.toFloat(), shape), p)
        return CachedShadow(mask, pad.toFloat()).also { shadowCache[key] = it }
    }

    /**
     * A plate and its animation stand-ins use the same two cached masks. Keep their raster size
     * fixed throughout a flight, even when the destination bounds change on every frame.
     * Paints belong to one drawing thread. A wallpaper effect gets its own pair.
     */
    class OuterShadow(val style: Style, val shape: String, val size: Int) {
        private val clay = style == Style.CLOUD_CLAY
        private val light = cachedShadow(shape, size, size * if (clay) 0.085f else 0.072f)
        private val dark = cachedShadow(shape, size, size * 0.095f)
        private val lightOffset = size * if (clay) 0.042f else 0.036f
        private val darkOffset = size * if (clay) 0.048f else 0.050f
        private val lightPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            color = if (clay) 0xD8FFFFFF.toInt() else 0x85424B5E.toInt()
        }
        private val darkPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            color = if (clay) 0x8C8FA2BE.toInt() else 0xD407090C.toInt()
        }
        private val lightAlpha = lightPaint.alpha
        private val darkAlpha = darkPaint.alpha

        fun draw(canvas: Canvas, left: Float, top: Float, alpha: Int = 255) {
            if (alpha <= 0) return
            lightPaint.alpha = lightAlpha * alpha / 255
            darkPaint.alpha = darkAlpha * alpha / 255
            canvas.drawBitmap(light.mask, left - light.pad - lightOffset, top - light.pad - lightOffset, lightPaint)
            canvas.drawBitmap(dark.mask, left - dark.pad + darkOffset, top - dark.pad + darkOffset * 1.06f, darkPaint)
        }

        fun draw(canvas: Canvas, bounds: RectF, alpha: Int) {
            if (alpha <= 0 || bounds.isEmpty) return
            canvas.save()
            canvas.translate(bounds.left, bounds.top)
            canvas.scale(bounds.width() / size, bounds.height() / size)
            draw(canvas, 0f, 0f, alpha)
            canvas.restore()
        }
    }

    /** Draws a subtle debossed concave rim along a folder container with a cached shader (zero per-frame alloc/clip). */
    fun drawFolderRecessRim(canvas: Canvas, style: Style, path: Path, s: Float, strokePaint: Paint) {
        val sizePx = s.roundToInt().coerceAtLeast(1)
        val cacheKey = (sizePx.toLong() shl 1) or (if (style == Style.CLOUD_CLAY) 0L else 1L)
        val shader = folderRimCache.getOrPut(cacheKey) {
            if (folderRimCache.size >= 12) folderRimCache.clear()
            LinearGradient(
                0f, 0f, s, s,
                if (style == Style.CLOUD_CLAY) {
                    intArrayOf(0x9C98ABC4.toInt(), 0x10DCE4F0, 0xE6FFFFFF.toInt())
                } else {
                    intArrayOf(0xCC07080B.toInt(), 0x181B1E25, 0x85434C5E.toInt())
                },
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = max(1.5f, s * 0.028f)
        strokePaint.shader = shader
        canvas.drawPath(path, strokePaint)
        strokePaint.shader = null
    }
}
