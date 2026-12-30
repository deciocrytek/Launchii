package com.oneuiclone.home.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Camera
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
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import com.oneuiclone.home.motion.Easing
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Zoom In open (iOS-style): the tapped icon grows into a card in the app's splash colour, its icon growing into
 * the splash's 160 dp circle, over a dim of Home. The card aims at [endScale] of the screen (past its edges) so it
 * covers the screen well before the spring settles. It ends on what Android's starting window shows, so the
 * system's crossfade to the app lands on a near-identical frame.
 */
class LaunchCard(context: Context) : View(context) {
    /** The icon on screen when tapped, in this view's coordinates. */
    val from = RectF()
    var color = Color.WHITE
    /**
     * The card's opacity at the start, below 1 for a see-through (glass) icon or a plateless (Minimal) one: the card
     * turns solid over the first part of the grow, so it reads as the icon itself opening rather than a card drawn
     * behind it.
     */
    var fromAlpha = 1f
    /**
     * A dark, Dot, Prism or Stencil icon's plate colour (Icon theme › Dark, Dot, Prism, Stencil): the card grows in it for the first [DARK_HOLD] of the way,
     * light or dark mode alike, then turns into [color]; the full icon waits until then too. Null: [color] throughout.
     */
    var fromColor: Int? = null
    /** As drawn on Home (themed when theme icons are on). */
    var icon: Bitmap? = null
    internal var sourceShadow: com.oneuiclone.home.icons.Neumorph.OuterShadow? = null
    /** The app's own splash icon at full resolution; arrives a few frames in and fades in over [icon]. */
    var splashIcon: Drawable? = null
        set(v) { field = v; splashIconAt = android.os.SystemClock.uptimeMillis(); invalidate() }
    /** Optional Android 12+ windowSplashScreenIconBackgroundColor drawn as a 192 dp circle behind [splashIcon]. */
    var splashIconBg: Int? = null
    /** Scale of a padded Android 12+ windowSplashScreenAnimatedIcon relative to the 160 dp circle (1 when unpadded). */
    var splashIconScale = 1f
    /**
     * App was opened recently and is likely warm in memory (Android skips the splash screen and goes straight to its
     * live UI): dissolve the centred icon near the end of the bloom instead of flashing a splash logo before the UI.
     */
    var warmLaunch = false
    /**
     * Settings › Motion › Logo on splash screen: when true, keeps the app's logo centered on the opening card until
     * the app takes over; when false, fades the logo out cleanly before the card reaches full screen.
     */
    var showSplashLogo = false
    /** Android draws only the splash icon's foreground, at this size next to 160 dp ([com.oneuiclone.home.icons.SplashLook.SplashIcon.plain]). */
    var splashPlain = 0f
    private var splashIconAt = 0L
    var startRadius = 0f
    /**
     * An icon shape (IconShape) other than the squircle the card's rounded rectangle approximates: the card is
     * clipped to it, growing out from the icon, until it holds the whole card ([SHAPE_GONE] of the way).
     */
    var fromShape: String? = null
    var endRadius = 0f
    var splashIconPx = 0f
    /** Fraction of the screen the card grows to, centred (above 1: past the edges). */
    var endScale = 1f
    /** The icon's size at the start; below 0, the size of [from] (an icon grows from itself). */
    var fromIconPx = -1f
    /**
     * Opening from a widget: the card grows out of the widget's exact visible bounds, optionally morphing a live
     * captured [widgetCapture] snapshot (aspect-preserved) cleanly into the app's surface colour.
     */
    var fadeIn = false
    var widgetCapture: com.oneuiclone.home.widgets.WidgetManager.WidgetCapture? = null
    var widgetGlass: WidgetGlass? = null
    /** Maps the full captured widget's pixels into the window (for frosted glass shaders). */
    val widgetToWindow = Matrix()
    /** Full (untrimmed) widget dimensions in px, matching [widgetCapture]'s coordinate space. */
    var widgetFullW = 0f
    var widgetFullH = 0f
    /** Visible non-transparent inset of the widget inside [widgetFullW]×[widgetFullH] (trimmed into [from]). */
    var widgetCropLeft = 0f
    var widgetCropTop = 0f

    /**
     * The open was interrupted (Home came back before the app covered it): the card is shrinking back into its icon
     * or widget from its exact current visual bounds, and taps go through to Home again.
     */
    var retracting = false
        private set

    private val lastRect = RectF()
    private var lastRadius = 0f
    private var lastDim = 0f
    private val retractStartRect = RectF()
    private var retractStartRadius = 0f
    private var retractStartDim = 0f
    private var retractStartProgress = 1f

    /** Begins a continuous, zero-jump retraction from whichever pose the active style is currently drawing. */
    fun beginRetract() {
        if (retracting) return
        retracting = true
        retractStartRect.set(if (!lastRect.isEmpty) lastRect else from)
        retractStartRadius = if (!lastRect.isEmpty) lastRadius else startRadius
        retractStartDim = lastDim
        retractStartProgress = progress.coerceAtLeast(0.01f)
        invalidate()
    }

    /** Built-in card-based app opening styles that work on every wallpaper. */
    enum class Style { ZOOM_IN, GLASS_UNFOLD, MAGNETIC_SHELF, POLAROID_FRAME, MERCURY_TETHER, FLOATING_SHEET, FLOATING_SHEET_MET, SNOWGLOBE_BLOOM, BAUBLE_BLOOM }

    /**
     * Which built-in card animation to draw. For [Style.ZOOM_IN], [progress] is spring-driven; for all other styles,
     * [progress] runs linearly 0 → 1 over the style's duration so each style drives its own coupled springs/curves.
     */
    var style = Style.ZOOM_IN

    /** Spring progress 0 → 1 (may overshoot a little), or linear 0 → 1 for non-Zoom-In styles. */
    var progress = 0f
        set(v) { field = v; invalidate() }

    /** Whether the card is light enough to want dark status / navigation bar icons. */
    val isLight get() = Color.luminance(color) > 0.5f

    /** Floating Sheet Met: the launch's clock, the frame being drawn on it, and how dark Home goes when the wallpaper can't. */
    var arrival: com.oneuiclone.home.motion.AppArrival? = null
    var frameAt = 0L
    var sheetDim = 0f
    val sheet = com.oneuiclone.home.motion.SheetMotion.Pose()

    /** Works out [sheet] for the frame at [now]. */
    fun poseSheet(now: Long): com.oneuiclone.home.motion.SheetMotion.Pose {
        frameAt = now
        val a = arrival ?: return sheet
        return com.oneuiclone.home.motion.SheetMotion.pose(sheet, a.since(now), a.arrivedFor(now), a.logoStays)
    }

    private val dimPaint = Paint().apply { color = Color.BLACK }
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val topGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shaped = com.oneuiclone.home.icons.ShapedIcon()
    private val camera = Camera()
    private val camMatrix = Matrix()
    private val festiveArt by lazy(LazyThreadSafetyMode.NONE) { FestiveOpenArt(context) }
    private val festiveDrawer = object : FestiveOpenArt.CardDrawer {
        override fun recordPose(bounds: RectF, radius: Float, dimFrac: Float) {
            this@LaunchCard.recordPose(bounds, radius, dimFrac)
        }

        override fun drawCardBody(canvas: Canvas, bounds: RectF, radius: Float, pc: Float, surfaceAlpha: Float) {
            val dark = fromColor
            val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color,
                ((pc - DARK_HOLD) / DARK_TURN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) })
            cardPaint.color = c
            val shown = if (fadeIn) smoothstep((progress / 0.32f).coerceIn(0f, 1f)) else 1f
            val solid = lerp(fromAlpha, 1f, (pc / FROM_ALPHA_GONE).coerceAtMost(1f))
            cardPaint.alpha = (Color.alpha(c) * shown * solid * surfaceAlpha.coerceIn(0f, 1f)).toInt()
            if (cardPaint.alpha <= 1) return
            val shape = fromShape?.takeIf { pc < SHAPE_GONE }
            if (shape != null) {
                val size = lerp(from.width(), com.oneuiclone.home.icons.IconShape.cover(bounds.width(), bounds.height()), pc / SHAPE_GONE)
                com.oneuiclone.home.icons.IconShape.path(shapeClip, bounds.centerX(), bounds.centerY(), size, shape)
                canvas.save()
                canvas.clipPath(shapeClip)
            }
            canvas.drawRoundRect(bounds, radius, radius, cardPaint)
            if (shape != null) canvas.restore()
        }

        override fun drawIconOrWidget(canvas: Canvas, bounds: RectF, radius: Float, pc: Float, fadePc: Float, iconAlpha: Float) {
            if (widgetCapture != null) {
                val wAlpha = (1f - smoothstep(((progress - 0.06f) / 0.38f).coerceIn(0f, 1f))) * iconAlpha
                drawWidgetSnapshot(canvas, bounds, radius, wAlpha, pc)
                return
            }
            val shown = (if (fadeIn) smoothstep((progress / 0.32f).coerceIn(0f, 1f)) else 1f) * iconAlpha
            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, pc)
            iconRect.set(bounds.centerX() - size * 0.5f, bounds.centerY() - size * 0.5f, bounds.centerX() + size * 0.5f, bounds.centerY() + size * 0.5f)
            drawIconOnly(canvas, iconRect, pc, shown, fadePc = fadePc)
        }
    }
    private val unfoldSpring = Easing.spring(360f, 0.86f, 350L)
    private val shelfSpring = Easing.spring(340f, 0.88f, 380L)
    private val tetherSpring = Easing.spring(380f, 0.85f, 260L)
    private val rect = RectF()
    private val shadowRect = RectF()
    private val iconRect = RectF()
    private val iconBounds = Rect()
    private val clip = Path()
    private val cardClip = Path()
    private val shapeClip = Path()
    private val tetherPath = Path()
    private val tickPath = Path()
    private var sheenWidth = 0f
    private var topGlowH = 0f
    private var vignetteW = 0
    private var vignetteH = 0

    override fun onDraw(canvas: Canvas) {
        // Carry the source shadow under the growing card, including an interrupted open in reverse.
        sourceShadow?.draw(canvas, from, (255 * (1f - smoothstep(progress / 0.2f))).toInt())
        if (retracting) { drawRetract(canvas); return }
        when (style) {
            Style.GLASS_UNFOLD -> { drawUnfold(canvas); return }
            Style.MAGNETIC_SHELF -> { drawMagneticShelf(canvas); return }
            Style.POLAROID_FRAME -> { drawPolaroidFrame(canvas); return }
            Style.MERCURY_TETHER -> { drawMercuryTether(canvas); return }
            Style.FLOATING_SHEET -> { drawFloatingSheet(canvas); return }
            Style.FLOATING_SHEET_MET -> { drawSheetMet(canvas); return }
            Style.SNOWGLOBE_BLOOM -> {
                festiveArt.drawSnowglobe(canvas, width.toFloat(), height.toFloat(), from, startRadius, endRadius, endScale, progress, widgetCapture != null, festiveDrawer)
                return
            }
            Style.BAUBLE_BLOOM -> {
                festiveArt.drawBauble(canvas, width.toFloat(), height.toFloat(), from, startRadius, endRadius, endScale, progress, widgetCapture != null, festiveDrawer)
                return
            }
            Style.ZOOM_IN -> Unit
        }
        val p = progress
        val pc = p.coerceIn(0f, 1f)
        val dimFrac = DIM * pc
        dimPaint.alpha = (dimFrac * 255).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        val ex = width * (1f - endScale) / 2f
        val ey = height * (1f - endScale) / 2f
        rect.set(lerp(from.left, ex, p), lerp(from.top, ey, p), lerp(from.right, width - ex, p), lerp(from.bottom, height - ey, p))
        val r = lerp(startRadius, endRadius, pc)
        recordPose(rect, r, dimFrac)
        val dark = fromColor
        val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color,
            ((pc - DARK_HOLD) / DARK_TURN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) })
        cardPaint.color = c
        val shown = if (fadeIn) smoothstep((pc / FADE_IN).coerceIn(0f, 1f)) else 1f
        val solid = lerp(fromAlpha, 1f, (pc / FROM_ALPHA_GONE).coerceAtMost(1f))
        cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()
        val shape = fromShape?.takeIf { pc < SHAPE_GONE }
        if (shape != null) {
            val size = lerp(from.width(), com.oneuiclone.home.icons.IconShape.cover(rect.width(), rect.height()), pc / SHAPE_GONE)
            com.oneuiclone.home.icons.IconShape.path(shapeClip, rect.centerX(), rect.centerY(), size, shape)
            canvas.save()
            canvas.clipPath(shapeClip)
        }
        canvas.drawRoundRect(rect, r, r, cardPaint)
        if (shape != null) canvas.restore()

        if (widgetCapture != null) {
            val wAlpha = 1f - smoothstep(((pc - 0.06f) / 0.36f).coerceIn(0f, 1f))
            drawWidgetSnapshot(canvas, rect, r, wAlpha, pc)
            return
        }

        // the icon stays centred in the card, growing from its Home size into the splash circle
        val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, pc)
        iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
        drawIconOnly(canvas, iconRect, pc, shown)
    }

    /** Continuous retraction from the exact pose captured in [beginRetract] back into [from] — zero jump on any style. */
    private fun drawRetract(canvas: Canvas) {
        val f = (progress / retractStartProgress).coerceIn(0f, 1f)
        val dimFrac = retractStartDim * f
        if (dimFrac > 0.004f) {
            dimPaint.alpha = (dimFrac * 255).toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
        }
        rect.set(
            lerp(from.left, retractStartRect.left, f),
            lerp(from.top, retractStartRect.top, f),
            lerp(from.right, retractStartRect.right, f),
            lerp(from.bottom, retractStartRect.bottom, f),
        )
        val r = lerp(startRadius, retractStartRadius, f)
        val c = color
        val shown = if (fadeIn) smoothstep((f / FADE_IN).coerceIn(0f, 1f)) else 1f
        val solid = lerp(fromAlpha, 1f, (f / FROM_ALPHA_GONE).coerceAtMost(1f))
        cardPaint.color = c
        cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()
        val met = style == Style.FLOATING_SHEET_MET
        if (met) shadowUnderCard(sheet.shadow * f * shown * solid)
        canvas.drawRoundRect(rect, r, r, cardPaint)
        cardPaint.clearShadowLayer()
        if (widgetCapture != null) {
            val wAlpha = 1f - smoothstep(((f - 0.06f) / 0.36f).coerceIn(0f, 1f))
            drawWidgetSnapshot(canvas, rect, r, wAlpha, f)
        } else {
            // Floating Sheet Met's logo is still on its way to its size: from what it was, not from the splash's
            val pc = if (met) sheet.rise * f else f
            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx * (if (met) sheet.scale else 1f), pc)
            iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
            drawIconOnly(canvas, iconRect, pc, shown)
        }
    }

    private fun recordPose(r: RectF, radius: Float, dim: Float) {
        lastRect.set(r)
        lastRadius = radius
        lastDim = dim
    }

    /**
     * Draws the captured widget inside the morphing card [bounds] with uniform aspect-preserving scaling (no vertical
     * taffy stretch) so the widget itself lifts off Home and melts seamlessly into the opening app's surface.
     */
    private fun drawWidgetSnapshot(canvas: Canvas, bounds: RectF, radius: Float, alpha: Float, pc: Float) {
        val cap = widgetCapture ?: return
        if (alpha < 0.01f || from.width() <= 1f || from.height() <= 1f || widgetFullW <= 1f || widgetFullH <= 1f) return
        cardClip.rewind()
        cardClip.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        val sc = if (alpha < 0.995f) canvas.saveLayerAlpha(bounds, (alpha * 255).toInt()) else canvas.save()
        canvas.clipPath(cardClip)
        // Uniform scale tracks the card's width (capped gently so tall expansions stay crisp, never distorted)
        val s = (bounds.width() / from.width()).coerceIn(0.85f, 1.35f)
        val visW = from.width() * s
        val visH = from.height() * s
        val dx = bounds.centerX() - visW * 0.5f - widgetCropLeft * s
        // Anchor near the card's top at t=0, drifting gently downward as the card opens
        val topDrift = (bounds.height() - visH).coerceAtLeast(0f) * 0.16f * smoothstep(pc)
        val dy = bounds.top + topDrift - widgetCropTop * s
        canvas.translate(dx, dy)
        canvas.scale(s, s)
        cap.draw(canvas, widgetFullW.toInt(), widgetFullH.toInt(), widgetGlass, widgetToWindow)
        canvas.restoreToCount(sc)
    }

    /**
     * Glass Unfold (0.302, mockup 4): weighted keycap dip → 3D perspective card rise with dynamic elevation shadow,
     * frosted edge rim, and a diagonal specular glint sweeping across the tilting face as it levels flat.
     */
    private fun drawUnfold(canvas: Canvas) {
        val t = progress.coerceIn(0f, 1f)
        val density = resources.displayMetrics.density
        val side = ((from.centerX() - width / 2f) / (width / 2f).coerceAtLeast(1f)).coerceIn(-1f, 1f)

        // Phase 1: weighted keycap dip (first ~45 ms on open)
        if (t < UNFOLD_DIP) {
            val d = smoothstep(t / UNFOLD_DIP)
            rect.set(from)
            recordPose(rect, startRadius, 0f)
            val isWidget = widgetCapture != null
            val sc = lerp(1f, if (isWidget) 0.94f else 0.89f, d)
            applyCamera(canvas, rect.centerX(), rect.centerY(), (if (isWidget) -6f else -10f) * d, 6f * side * d, sc)
            if (isWidget) drawWidgetSnapshot(canvas, rect, startRadius, 1f, 0f)
            else drawIconOnly(canvas, rect, 0f, 1f)
            canvas.restore()
            return
        }

        // Phase 2: 3D perspective rise & unfold
        val u = ((t - UNFOLD_DIP) / (1f - UNFOLD_DIP)).coerceIn(0f, 1f)
        val p = unfoldSpring.getInterpolation(u)
        val pc = p.coerceIn(0f, 1f)

        // Dim scrim over receding Home plane
        val dimFrac = UNFOLD_DIM * smoothstep((u / 0.72f).coerceIn(0f, 1f))
        dimPaint.alpha = (dimFrac * 255).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        val ex = width * (1f - endScale) / 2f
        val ey = height * (1f - endScale) / 2f
        rect.set(lerp(from.left, ex, p), lerp(from.top, ey, p), lerp(from.right, width - ex, p), lerp(from.bottom, height - ey, p))
        val r = lerp(startRadius, endRadius, smoothstep(pc))
        recordPose(rect, r, dimFrac)

        // 3D perspective tilt peaking early during lift and leveling 100% flat right as the app arrives
        val tiltU = (u / 0.56f).coerceIn(0f, 1f)
        val tiltEnv = (sin(tiltU * PI) * (1.0 - 0.35 * tiltU)).toFloat().coerceAtLeast(0f)
        val rx = (if (widgetCapture != null) 10f else 14f) * tiltEnv
        val ry = -14f * side * tiltEnv
        applyCamera(canvas, rect.centerX(), rect.centerY(), rx, ry, 1f)

        // Dynamic soft elevation shadow widening with 3D lift
        if (tiltEnv > 0.01f) {
            val lift = (8f + 26f * tiltEnv) * density
            val spread = (4f + 16f * tiltEnv) * density
            shadowRect.set(rect.left - spread * 0.45f, rect.top + lift * 0.35f, rect.right + spread * 0.45f, rect.bottom + lift)
            shadowPaint.alpha = (54f * tiltEnv).toInt()
            canvas.drawRoundRect(shadowRect, r + spread * 0.3f, r + spread * 0.3f, shadowPaint)
            shadowRect.set(rect.left - spread * 0.18f, rect.top + lift * 0.18f, rect.right + spread * 0.18f, rect.bottom + lift * 0.55f)
            shadowPaint.alpha = (66f * tiltEnv).toInt()
            canvas.drawRoundRect(shadowRect, r + spread * 0.15f, r + spread * 0.15f, shadowPaint)
        }

        // Card fill (solidifies quickly so background icons never bleed through mid-rise)
        val dark = fromColor
        val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color,
            ((pc - DARK_HOLD) / DARK_TURN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) })
        cardPaint.color = c
        val shown = if (fadeIn) smoothstep((u / 0.32f).coerceIn(0f, 1f)) else 1f
        val surfaceIn = smoothstep((u / 0.16f).coerceIn(0f, 1f))
        val solid = lerp(fromAlpha, 1f, (pc / FROM_ALPHA_GONE).coerceAtMost(1f))
        cardPaint.alpha = (Color.alpha(c) * shown * solid * (if (fadeIn) 1f else lerp(0.55f, 1f, surfaceIn))).toInt()
        val shape = fromShape?.takeIf { pc < SHAPE_GONE }
        if (shape != null) {
            val size = lerp(from.width(), com.oneuiclone.home.icons.IconShape.cover(rect.width(), rect.height()), pc / SHAPE_GONE)
            com.oneuiclone.home.icons.IconShape.path(shapeClip, rect.centerX(), rect.centerY(), size, shape)
            canvas.save()
            canvas.clipPath(shapeClip)
        }
        canvas.drawRoundRect(rect, r, r, cardPaint)
        if (shape != null) canvas.restore()

        // Widget snapshot dissolves seamlessly into the unfolding glass card before the specular glint sweeps over
        if (widgetCapture != null) {
            val wAlpha = 1f - smoothstep(((u - 0.04f) / 0.32f).coerceIn(0f, 1f))
            drawWidgetSnapshot(canvas, rect, r, wAlpha, pc)
        }

        // Diagonal specular sheen sweeping across the tilting glass face (completes before handoff)
        if (u > 0.04f && u < 0.60f) {
            val su = Easing.STANDARD.getInterpolation(((u - 0.04f) / 0.56f).coerceIn(0f, 1f))
            val sheenAlpha = (sin(su * PI).toFloat() * (if (isLight) 0.78f else 0.30f)).coerceIn(0f, 1f)
            if (sheenAlpha > 0.01f) {
                val bandW = rect.width().coerceAtLeast(from.width()) * 0.65f
                if (kotlin.math.abs(bandW - sheenWidth) > 8f) {
                    sheenWidth = bandW
                    sheenPaint.shader = LinearGradient(-bandW / 2f, 0f, bandW / 2f, 0f,
                        intArrayOf(0x00FFFFFF, 0xFFFFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                }
                cardClip.rewind()
                cardClip.addRoundRect(rect, r, r, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(cardClip)
                val travel = lerp(-rect.width() * 0.75f, rect.width() * 0.75f, su)
                canvas.translate(rect.centerX() + travel, rect.centerY() + travel * 0.35f)
                canvas.rotate(28f)
                sheenPaint.alpha = (sheenAlpha * 255).toInt()
                val bandH = kotlin.math.hypot(rect.width(), rect.height()) * 1.2f
                canvas.drawRect(-bandW / 2f, -bandH / 2f, bandW / 2f, bandH / 2f, sheenPaint)
                canvas.restore()
            }
        }

        // Crisp frosted glass border rim while card is elevated (dissolves cleanly before handoff)
        val borderVis = smoothstep((u / 0.12f).coerceIn(0f, 1f)) * (1f - smoothstep(((u - 0.42f) / 0.16f).coerceIn(0f, 1f)))
        if (borderVis > 0.01f) {
            borderPaint.strokeWidth = 1.5f * density
            borderPaint.color = Color.argb((148f * borderVis).toInt(), 255, 255, 255)
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }

        // Centered icon morphing from Home size into splash circle (icons only)
        if (widgetCapture == null) {
            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, pc)
            iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
            drawIconOnly(canvas, iconRect, pc, shown)
        }
        canvas.restore()
    }

    /**
     * Magnetic Shelf (0.303, mockup 4): decouples the icon from the window — a full-width rounded app sheet sweeps
     * smoothly up from the bottom bezel on a critically damped spring while the tapped icon whips upward in an arc
     * and lands dead-center on the rising sheet.
     */
    private fun drawMagneticShelf(canvas: Canvas) {
        val t = progress.coerceIn(0f, 1f)
        val density = resources.displayMetrics.density

        // Soft darkening scrim over the receding Home shelf
        val dimFrac = SHELF_DIM * smoothstep((t / 0.82f).coerceIn(0f, 1f))
        dimPaint.alpha = (dimFrac * 255).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        // When launched from a widget, keep the captured widget visible and lifting gently until the rising sheet meets it
        if (widgetCapture != null) {
            val lift = -24f * density * smoothstep((t / 0.55f).coerceIn(0f, 1f))
            val sc = lerp(1f, 0.94f, smoothstep((t / 0.55f).coerceIn(0f, 1f)))
            val w = from.width() * sc; val h = from.height() * sc
            iconRect.set(from.centerX() - w * 0.5f, from.centerY() + lift - h * 0.5f, from.centerX() + w * 0.5f, from.centerY() + lift + h * 0.5f)
            val wAlpha = 1f - smoothstep(((t - 0.12f) / 0.38f).coerceIn(0f, 1f))
            drawWidgetSnapshot(canvas, iconRect, startRadius * sc, wAlpha, t)
        }

        // Full-width rounded app sheet sweeping up from bottom edge
        val sp = shelfSpring.getInterpolation(t)
        val spc = sp.coerceIn(0f, 1f)
        val startTop = height + 16f * density
        val endTop = -4f * density
        val sheetTop = lerp(startTop, endTop, sp).coerceAtLeast(-10f * density)
        val topRad = lerp(44f * density, endRadius, smoothstep(spc))
        val sheetAlpha = smoothstep((t / 0.12f).coerceIn(0f, 1f))

        if (sheetAlpha > 0.01f && sheetTop < height + 12f * density) {
            rect.set(-2f * density, sheetTop, width + 2f * density, height + 24f * density)
            recordPose(rect, topRad, dimFrac)

            // Soft upward elevation shadow above the rising sheet lip
            val shVis = sheetAlpha * (1f - smoothstep(((spc - 0.82f) / 0.18f).coerceIn(0f, 1f)))
            if (shVis > 0.01f) {
                shadowRect.set(rect.left, sheetTop - 18f * density, rect.right, sheetTop + 48f * density)
                shadowPaint.alpha = (46f * shVis).toInt()
                canvas.drawRoundRect(shadowRect, topRad, topRad, shadowPaint)
                shadowRect.set(rect.left, sheetTop - 7f * density, rect.right, sheetTop + 32f * density)
                shadowPaint.alpha = (58f * shVis).toInt()
                canvas.drawRoundRect(shadowRect, topRad, topRad, shadowPaint)
            }

            cardPaint.color = color
            cardPaint.alpha = (Color.alpha(color) * sheetAlpha).toInt()
            canvas.drawRoundRect(rect, topRad, topRad, cardPaint)

            // Subtle top rim highlight + translucent grab-handle pill that dissolves once settled
            val handleVis = sheetAlpha * (1f - smoothstep(((t - 0.66f) / 0.28f).coerceIn(0f, 1f)))
            if (handleVis > 0.01f) {
                borderPaint.strokeWidth = 1.25f * density
                borderPaint.color = Color.argb((120f * handleVis).toInt(), 255, 255, 255)
                canvas.drawRoundRect(rect, topRad, topRad, borderPaint)

                val hw = 44f * density
                val hh = 4.5f * density
                val hy = sheetTop + 13f * density
                handlePaint.color = if (isLight) Color.argb((42f * handleVis).toInt(), 15, 23, 42)
                    else Color.argb((72f * handleVis).toInt(), 255, 255, 255)
                shadowRect.set(width / 2f - hw / 2f, hy, width / 2f + hw / 2f, hy + hh)
                canvas.drawRoundRect(shadowRect, hh / 2f, hh / 2f, handlePaint)
            }
        }

        // Decoupled icon whipping upward along a crisp arc into dead center (icons only)
        if (widgetCapture == null) {
            val shown = if (fadeIn) (t / FADE_IN).coerceAtMost(1f) else 1f
            val ex = IOS_X.getInterpolation(t)
            val ey = EMPH.getInterpolation(t)
            val arcLift = (sin(t * PI) * (1.0 - 0.3 * t)).toFloat().coerceAtLeast(0f) * height * 0.082f
            val cx = lerp(from.centerX(), width / 2f, ex)
            val cy = lerp(from.centerY(), height / 2f, ey) - arcLift
            val baseSize = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, ey)
            val pop = 1f + 0.09f * sin(t * PI).toFloat().coerceAtLeast(0f)
            val size = baseSize * pop
            iconRect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
            drawIconOnly(canvas, iconRect, ey, shown, fadePc = spc)
        }
    }

    /**
     * Polaroid Frame (0.303, mockup 7): frames the opening app first as a poised portrait gallery card with hairline
     * border and architectural corner viewfinder ticks over a radial gallery vignette, then breathes edge-to-edge.
     */
    private fun drawPolaroidFrame(canvas: Canvas) {
        val t = progress.coerceIn(0f, 1f)
        val density = resources.displayMetrics.density

        // Radial gallery vignette so the floating card pops like an editorial print
        if (width != vignetteW || height != vignetteH) {
            vignetteW = width; vignetteH = height
            val r = hypot(width.toFloat(), height.toFloat()) * 0.56f
            vignettePaint.shader = RadialGradient(
                width * 0.5f, height * 0.48f, r.coerceAtLeast(1f),
                intArrayOf(0x100C0E14, 0x940C0E14.toInt()), null, Shader.TileMode.CLAMP
            )
        }
        val vigVis = smoothstep((t / 0.52f).coerceIn(0f, 1f))
        if (vigVis > 0.01f) {
            vignettePaint.alpha = (vigVis * 255).toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignettePaint)
        }

        // Two-stage gallery framing geometry: icon -> portrait mat card (82% x 74%) -> full-bleed lock
        val galW = width * 0.82f
        val galH = height * 0.74f
        val galL = (width - galW) / 2f
        val galT = (height - galH) / 2f
        val galRad = 28f * density
        val ex = width * (1f - endScale) / 2f
        val ey = height * (1f - endScale) / 2f

        val pc: Float
        val r: Float
        val shadowVis: Float
        if (t < POLAROID_STAGE_A) {
            val u = FAST_OUT.getInterpolation((t / POLAROID_STAGE_A).coerceIn(0f, 1f))
            pc = u * 0.72f
            rect.set(lerp(from.left, galL, u), lerp(from.top, galT, u), lerp(from.right, galL + galW, u), lerp(from.bottom, galT + galH, u))
            r = lerp(startRadius, galRad, smoothstep(u))
            shadowVis = smoothstep(u)
        } else if (t < POLAROID_STAGE_B) {
            // Poised gallery beat with gentle micro-breathe so motion stays fluid
            val b = (t - POLAROID_STAGE_A) / (POLAROID_STAGE_B - POLAROID_STAGE_A)
            val padX = galW * 0.012f * b
            val padY = galH * 0.012f * b
            pc = lerp(0.72f, 0.78f, b)
            rect.set(galL - padX, galT - padY, galL + galW + padX, galT + galH + padY)
            r = galRad
            shadowVis = 1f
        } else {
            val u = EMPH.getInterpolation(((t - POLAROID_STAGE_B) / (1f - POLAROID_STAGE_B)).coerceIn(0f, 1f))
            val padX = galW * 0.012f
            val padY = galH * 0.012f
            pc = lerp(0.78f, 1f, u)
            rect.set(lerp(galL - padX, ex, u), lerp(galT - padY, ey, u), lerp(galL + galW + padX, width - ex, u), lerp(galT + galH + padY, height - ey, u))
            r = lerp(galRad, endRadius, smoothstep(u))
            shadowVis = 1f - smoothstep(u)
        }
        recordPose(rect, r, 0.34f * vigVis)

        // Gallery card elevation shadow
        if (shadowVis > 0.01f) {
            val lift = 22f * density * shadowVis
            val spread = 12f * density * shadowVis
            shadowRect.set(rect.left - spread * 0.45f, rect.top + lift * 0.3f, rect.right + spread * 0.45f, rect.bottom + lift)
            shadowPaint.alpha = (62f * shadowVis).toInt()
            canvas.drawRoundRect(shadowRect, r + spread * 0.25f, r + spread * 0.25f, shadowPaint)
            shadowRect.set(rect.left - spread * 0.15f, rect.top + lift * 0.12f, rect.right + spread * 0.15f, rect.bottom + lift * 0.5f)
            shadowPaint.alpha = (56f * shadowVis).toInt()
            canvas.drawRoundRect(shadowRect, r + spread * 0.1f, r + spread * 0.1f, shadowPaint)
        }

        // Card fill (honours dark/themed/glass plates and custom icon shapes)
        val dark = fromColor
        val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color,
            ((pc - DARK_HOLD) / DARK_TURN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) })
        cardPaint.color = c
        val shown = if (fadeIn) smoothstep((t / 0.34f).coerceIn(0f, 1f)) else 1f
        val solid = lerp(fromAlpha, 1f, (pc / FROM_ALPHA_GONE).coerceAtMost(1f))
        cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()
        val shape = fromShape?.takeIf { pc < SHAPE_GONE }
        if (shape != null) {
            val size = lerp(from.width(), com.oneuiclone.home.icons.IconShape.cover(rect.width(), rect.height()), pc / SHAPE_GONE)
            com.oneuiclone.home.icons.IconShape.path(shapeClip, rect.centerX(), rect.centerY(), size, shape)
            canvas.save()
            canvas.clipPath(shapeClip)
        }
        canvas.drawRoundRect(rect, r, r, cardPaint)
        if (shape != null) canvas.restore()

        if (widgetCapture != null) {
            val wAlpha = 1f - smoothstep(((t - 0.04f) / 0.34f).coerceIn(0f, 1f))
            drawWidgetSnapshot(canvas, rect, r, wAlpha, pc)
        }

        // Crisp hairline frame + architectural corner viewfinder ticks during gallery framing beat
        if (shadowVis > 0.01f) {
            borderPaint.strokeWidth = 1.5f * density
            borderPaint.color = Color.argb((190f * shadowVis).toInt(), 255, 255, 255)
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }
        val tickVis = smoothstep(((t - 0.12f) / 0.18f).coerceIn(0f, 1f)) *
            (1f - smoothstep(((t - 0.62f) / 0.28f).coerceIn(0f, 1f)))
        if (tickVis > 0.01f && rect.width() > 64f * density && rect.height() > 64f * density) {
            val inset = 15f * density
            val len = 16f * density
            tickPaint.strokeWidth = 1.75f * density
            tickPaint.color = if (isLight) Color.argb((74f * tickVis).toInt(), 24, 24, 34)
                else Color.argb((108f * tickVis).toInt(), 255, 255, 255)
            tickPath.rewind()
            val l = rect.left + inset; val tp = rect.top + inset
            val rg = rect.right - inset; val bt = rect.bottom - inset
            tickPath.moveTo(l, tp + len); tickPath.lineTo(l, tp); tickPath.lineTo(l + len, tp)
            tickPath.moveTo(rg - len, tp); tickPath.lineTo(rg, tp); tickPath.lineTo(rg, tp + len)
            tickPath.moveTo(l, bt - len); tickPath.lineTo(l, bt); tickPath.lineTo(l + len, bt)
            tickPath.moveTo(rg - len, bt); tickPath.lineTo(rg, bt); tickPath.lineTo(rg, bt - len)
            canvas.drawPath(tickPath, tickPaint)
        }

        if (widgetCapture == null) {
            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, EMPH.getInterpolation(t))
            iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
            drawIconOnly(canvas, iconRect, pc, shown)
        }
    }

    /**
     * Mercury Tether (0.303, mockup 8): models liquid surface tension — the launching droplet pulls away from its grid
     * socket with an analytical quadratic-Bézier metaball neck that thins and snaps cleanly mid-flight (leaving a small
     * elastic recoil droplet in the socket) before springing into the full rounded app window.
     */
    private fun drawMercuryTether(canvas: Canvas) {
        val t = progress.coerceIn(0f, 1f)
        val density = resources.displayMetrics.density

        // Soft darkening scrim
        val dimFrac = TETHER_DIM * smoothstep((t / 0.72f).coerceIn(0f, 1f))
        dimPaint.alpha = (dimFrac * 255).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        val sx = from.centerX(); val sy = from.centerY()
        val midX = width / 2f; val midY = height / 2f
        val baseD = minOf(from.width(), from.height()).coerceAtLeast(36f * density)
        val headSnapD = minOf(width * 0.34f, splashIconPx * 1.06f).coerceAtLeast(baseD * 1.45f)
        val snapCx = lerp(sx, midX, 0.72f)
        val snapCy = lerp(sy, midY, 0.72f)
        val ex = width * (1f - endScale) / 2f
        val ey = height * (1f - endScale) / 2f

        val dark = fromColor
        val colorBlend = ((t - DARK_HOLD) / DARK_TURN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color, colorBlend)
        val shown = if (fadeIn) smoothstep((t / 0.34f).coerceIn(0f, 1f)) else 1f
        val solid = lerp(fromAlpha, 1f, (t / FROM_ALPHA_GONE).coerceAtMost(1f))
        cardPaint.color = c
        cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()

        // Rectangular widgets morph cleanly as a liquid capsule rather than a giant screen-wide circle
        if (widgetCapture != null) {
            if (t < TETHER_SNAP) {
                val u = EMPH.getInterpolation((t / TETHER_SNAP).coerceIn(0f, 1f))
                val hx = lerp(sx, snapCx, u); val hy = lerp(sy, snapCy, u)
                val w = lerp(from.width(), minOf(width * 0.78f, from.width() * 0.92f), u)
                val h = lerp(from.height(), maxOf(from.height() * 1.35f, height * 0.28f), u)
                val rad = lerp(startRadius, minOf(w, h) * 0.36f, smoothstep(u))
                rect.set(hx - w * 0.5f, hy - h * 0.5f, hx + w * 0.5f, hy + h * 0.5f)
                recordPose(rect, rad, dimFrac)

                // Soft surface-tension bridge tethering the lifting widget to its Home socket
                val dy = hy - sy; val dx = hx - sx; val dist = hypot(dx, dy)
                if (dist > 6f) {
                    val ux = dx / dist; val uy = dy / dist; val px = -uy; val py = ux
                    val r1 = baseD * lerp(0.32f, 0.12f, smoothstep(u))
                    val s2 = minOf(w, h) * 0.36f
                    val neckHalf = lerp(r1 * 0.9f, 5f * density, smoothstep(t / TETHER_SNAP))
                    val mx = lerp(sx, hx, 0.44f); val my = lerp(sy, hy, 0.44f)
                    tetherPath.rewind()
                    tetherPath.moveTo(sx + px * r1, sy + py * r1)
                    tetherPath.quadTo(mx + px * neckHalf, my + py * neckHalf, hx + px * s2, hy + py * s2)
                    tetherPath.lineTo(hx - px * s2, hy - py * s2)
                    tetherPath.quadTo(mx - px * neckHalf, my - py * neckHalf, sx - px * r1, sy - py * r1)
                    tetherPath.close()
                    canvas.drawCircle(sx, sy, r1, cardPaint)
                    canvas.drawPath(tetherPath, cardPaint)
                }

                shadowRect.set(rect.left - 4f * density, rect.top + 8f * density, rect.right + 4f * density, rect.bottom + 18f * density)
                shadowPaint.alpha = (50f * smoothstep(u)).toInt()
                canvas.drawRoundRect(shadowRect, rad, rad, shadowPaint)
                canvas.drawRoundRect(rect, rad, rad, cardPaint)
                drawWidgetSnapshot(canvas, rect, rad, 1f - smoothstep(((t - 0.04f) / 0.34f).coerceIn(0f, 1f)), u * 0.55f)
            } else {
                val postU = ((t - TETHER_SNAP) / (1f - TETHER_SNAP)).coerceIn(0f, 1f)
                if (postU < 0.42f) {
                    val ru = postU / 0.42f
                    val rr = (baseD * 0.18f * (1f - ru) * (1f + 0.35f * sin(ru * 2f * PI).toFloat())).coerceAtLeast(0f)
                    if (rr > 1f) {
                        cardPaint.alpha = (Color.alpha(c) * (1f - ru) * 0.85f).toInt()
                        canvas.drawCircle(sx, sy, rr, cardPaint)
                        cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()
                    }
                }
                val p = tetherSpring.getInterpolation(postU)
                val pc = p.coerceIn(0f, 1f)
                val snapW = minOf(width * 0.78f, from.width() * 0.92f)
                val snapH = maxOf(from.height() * 1.35f, height * 0.28f)
                val cx = lerp(snapCx, midX, pc); val cy = lerp(snapCy, midY, pc)
                val w = lerp(snapW, width - ex * 2f, p).coerceAtLeast(snapW * 0.8f)
                val h = lerp(snapH, height - ey * 2f, p).coerceAtLeast(snapH * 0.8f)
                rect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
                val rad = lerp(minOf(snapW, snapH) * 0.36f, endRadius, smoothstep(pc))
                recordPose(rect, rad, dimFrac)
                canvas.drawRoundRect(rect, rad, rad, cardPaint)
            }
            return
        }

        if (t < TETHER_SNAP) {
            // Phase 1: surface-tension pull with thinning metaball neck attached to grid socket
            val u = EMPH.getInterpolation((t / TETHER_SNAP).coerceIn(0f, 1f))
            val hx = lerp(sx, snapCx, u)
            val hy = lerp(sy, snapCy, u)
            val r2 = lerp(baseD * 0.5f, headSnapD * 0.5f, u)
            val r1 = lerp(baseD * 0.46f, baseD * 0.15f, smoothstep(u))
            rect.set(hx - r2, hy - r2, hx + r2, hy + r2)
            recordPose(rect, r2, dimFrac)
            val dx = hx - sx; val dy = hy - sy
            val dist = hypot(dx, dy)

            // Draw socket droplet + analytical concave metaball bridge when separated enough
            if (dist > 4f) {
                val ux = dx / dist; val uy = dy / dist
                val px = -uy; val py = ux
                val s1 = r1 * 0.88f
                val s2 = r2 * 0.84f
                val neckHalf = lerp(r1 * 0.78f, 3.2f * density, smoothstep((t / TETHER_SNAP).coerceIn(0f, 1f)))
                val mx = lerp(sx, hx, 0.44f); val my = lerp(sy, hy, 0.44f)

                tetherPath.rewind()
                tetherPath.moveTo(sx + px * s1, sy + py * s1)
                tetherPath.quadTo(mx + px * neckHalf, my + py * neckHalf, hx + px * s2, hy + py * s2)
                tetherPath.lineTo(hx - px * s2, hy - py * s2)
                tetherPath.quadTo(mx - px * neckHalf, my - py * neckHalf, sx - px * s1, sy - py * s1)
                tetherPath.close()

                // Soft liquid shadow underneath socket + bridge
                shadowPaint.alpha = (38f * shown * solid).toInt()
                canvas.save()
                canvas.translate(0f, 5f * density)
                canvas.drawCircle(sx, sy, r1, shadowPaint)
                canvas.drawPath(tetherPath, shadowPaint)
                canvas.restore()

                canvas.drawCircle(sx, sy, r1, cardPaint)
                canvas.drawPath(tetherPath, cardPaint)
            }

            // Head droplet elevation shadow + body
            shadowPaint.alpha = (54f * shown * solid).toInt()
            canvas.drawCircle(hx, hy + 10f * density, r2 * 1.04f, shadowPaint)
            canvas.drawCircle(hx, hy, r2, cardPaint)

            // Subtle glossy specular rim on the liquid droplet
            borderPaint.strokeWidth = 1.5f * density
            borderPaint.color = Color.argb((130f * shown * solid).toInt(), 255, 255, 255)
            canvas.drawCircle(hx, hy, r2 - 0.75f * density, borderPaint)

            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, u * 0.55f)
            iconRect.set(hx - size / 2f, hy - size / 2f, hx + size / 2f, hy + size / 2f)
            drawIconOnly(canvas, iconRect, u * 0.55f, shown)
        } else {
            // Phase 2: tether snapped! Elastic recoil droplet settles into socket while head blooms full screen
            val postU = ((t - TETHER_SNAP) / (1f - TETHER_SNAP)).coerceIn(0f, 1f)
            if (postU < 0.42f) {
                val ru = postU / 0.42f
                val wobble = (1f - ru) * (1f + 0.35f * sin(ru * 2f * PI).toFloat())
                val rr = (baseD * 0.22f * wobble).coerceAtLeast(0f)
                if (rr > 1f) {
                    cardPaint.alpha = (Color.alpha(c) * (1f - ru) * 0.9f).toInt()
                    canvas.drawCircle(sx, sy, rr, cardPaint)
                    cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()
                }
            }

            val p = tetherSpring.getInterpolation(postU)
            val pc = p.coerceIn(0f, 1f)
            val cx = lerp(snapCx, midX, pc)
            val cy = lerp(snapCy, midY, pc)
            val targetW = width - ex * 2f
            val targetH = height - ey * 2f
            val w = lerp(headSnapD, targetW, p).coerceAtLeast(baseD)
            val h = lerp(headSnapD, targetH, p).coerceAtLeast(baseD)
            rect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
            val rad = lerp(headSnapD * 0.5f, endRadius, smoothstep(pc))
            recordPose(rect, rad, dimFrac)

            // Soft elevation shadow dissolving as card locks full screen
            val shVis = 1f - smoothstep(pc)
            if (shVis > 0.01f) {
                shadowRect.set(rect.left - 4f * density, rect.top + 10f * density, rect.right + 4f * density, rect.bottom + 20f * density)
                shadowPaint.alpha = (56f * shVis).toInt()
                canvas.drawRoundRect(shadowRect, rad, rad, shadowPaint)
            }

            canvas.drawRoundRect(rect, rad, rad, cardPaint)

            val fullPc = lerp(0.55f, 1f, pc)
            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, fullPc)
            iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
            drawIconOnly(canvas, iconRect, fullPc, shown)
        }
    }

    /**
     * Floating Sheet (0.318, mockup 3): weightless VisionOS levitation with zero velocity stall — lifts smoothly
     * through a poised 88% × 80% floating glass sheet with pillowy dual-layer elevation shadow and luminous top-lit
     * radiance over creamy optical Home bokeh, then seals effortlessly edge-to-edge.
     */
    private fun drawFloatingSheet(canvas: Canvas) {
        val t = progress.coerceIn(0f, 1f)
        val density = resources.displayMetrics.density

        // Soft darkening scrim over the deep-bokeh receding Home plane
        val dimFrac = FLOATING_DIM * smoothstep((t / 0.72f).coerceIn(0f, 1f))
        dimPaint.alpha = (dimFrac * 255).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        // Continuous stall-free levitation trajectory: icon/widget -> poised floating sheet (88% x 80%) -> full bleed
        val flW = width * 0.88f
        val flH = height * 0.80f
        val flL = (width - flW) * 0.5f
        val flT = (height - flH) * 0.48f
        val flRad = 32f * density
        val ex = width * (1f - endScale) / 2f
        val ey = height * (1f - endScale) / 2f

        val pc: Float
        val r: Float
        val lev: Float
        if (t < FLOATING_STAGE) {
            val u = FLOAT_RISE.getInterpolation((t / FLOATING_STAGE).coerceIn(0f, 1f))
            rect.set(lerp(from.left, flL, u), lerp(from.top, flT, u), lerp(from.right, flL + flW, u), lerp(from.bottom, flT + flH, u))
            r = lerp(startRadius, flRad, smoothstep(u))
            lev = sin(u * PI * 0.5).toFloat().coerceIn(0f, 1f)
            pc = u * 0.68f
        } else {
            val u = FLOAT_SEAL.getInterpolation(((t - FLOATING_STAGE) / (1f - FLOATING_STAGE)).coerceIn(0f, 1f))
            rect.set(lerp(flL, ex, u), lerp(flT, ey, u), lerp(flL + flW, width - ex, u), lerp(flT + flH, height - ey, u))
            r = lerp(flRad, endRadius, smoothstep(u))
            lev = (1f - smoothstep(u)).coerceAtLeast(0f)
            pc = lerp(0.68f, 1f, u)
        }
        recordPose(rect, r, dimFrac)

        // Pillowy dual-layer ambient levitation shadow (dissolves cleanly as sheet seals full-bleed)
        if (lev > 0.01f) {
            val spread1 = 14f * density * lev
            val lift1 = 24f * density * lev
            shadowRect.set(rect.left - spread1 * 0.5f, rect.top + lift1 * 0.25f, rect.right + spread1 * 0.5f, rect.bottom + lift1)
            shadowPaint.alpha = (56f * lev).toInt()
            canvas.drawRoundRect(shadowRect, r + spread1 * 0.3f, r + spread1 * 0.3f, shadowPaint)

            val spread2 = 5f * density * lev
            val lift2 = 9f * density * lev
            shadowRect.set(rect.left - spread2 * 0.25f, rect.top + lift2 * 0.15f, rect.right + spread2 * 0.25f, rect.bottom + lift2 * 0.65f)
            shadowPaint.alpha = (46f * lev).toInt()
            canvas.drawRoundRect(shadowRect, r + spread2 * 0.15f, r + spread2 * 0.15f, shadowPaint)
        }

        // Card surface fill (honours dark/themed/glass/minimal plates and custom icon shapes)
        val dark = fromColor
        val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color,
            ((pc - DARK_HOLD) / DARK_TURN).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) })
        cardPaint.color = c
        val shown = if (fadeIn) smoothstep((t / 0.32f).coerceIn(0f, 1f)) else 1f
        val solid = lerp(fromAlpha, 1f, (pc / FROM_ALPHA_GONE).coerceAtMost(1f))
        cardPaint.alpha = (Color.alpha(c) * shown * solid).toInt()
        val shape = fromShape?.takeIf { pc < SHAPE_GONE }
        if (shape != null) {
            val size = lerp(from.width(), com.oneuiclone.home.icons.IconShape.cover(rect.width(), rect.height()), pc / SHAPE_GONE)
            com.oneuiclone.home.icons.IconShape.path(shapeClip, rect.centerX(), rect.centerY(), size, shape)
            canvas.save()
            canvas.clipPath(shapeClip)
        }
        canvas.drawRoundRect(rect, r, r, cardPaint)
        if (shape != null) canvas.restore()

        // Trimmed live widget lifts straight off the grid and melts cleanly into the floating sheet
        if (widgetCapture != null) {
            val wAlpha = 1f - smoothstep(((t - 0.04f) / 0.34f).coerceIn(0f, 1f))
            drawWidgetSnapshot(canvas, rect, r, wAlpha, pc)
        }

        // Luminous VisionOS top-edge radiance + crisp glass hairline rim (dissolves cleanly before handoff)
        if (lev > 0.01f) {
            val glowH = (88f * density).coerceAtMost(rect.height() * 0.55f)
            if (glowH > 4f) {
                if (kotlin.math.abs(glowH - topGlowH) > 4f) {
                    topGlowH = glowH
                    topGlowPaint.shader = LinearGradient(
                        0f, 0f, 0f, glowH,
                        intArrayOf(0xFFFFFFFF.toInt(), 0x52EEF4FF, 0x00FFFFFF),
                        floatArrayOf(0f, 0.42f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                val glowAlpha = lev * (if (isLight) 0.56f else 0.16f) * shown
                if (glowAlpha > 0.01f) {
                    cardClip.rewind()
                    cardClip.addRoundRect(rect, r, r, Path.Direction.CW)
                    canvas.save()
                    canvas.clipPath(cardClip)
                    canvas.translate(rect.left, rect.top)
                    topGlowPaint.alpha = (glowAlpha * 255).toInt()
                    canvas.drawRect(0f, 0f, rect.width(), glowH, topGlowPaint)
                    canvas.restore()
                }
            }

            borderPaint.strokeWidth = 1.5f * density
            borderPaint.color = Color.argb(((if (isLight) 170f else 112f) * lev * shown).toInt(), 255, 255, 255)
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }

        if (widgetCapture == null) {
            val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx, pc)
            iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
            drawIconOnly(canvas, iconRect, pc, shown)
        }
    }

    /**
     * Floating Sheet Met (0.399): the icon rises into a sheet with the screen's own proportions, centred, at about 78 %:
     * a size Android's window always passes through. It floats there until the app shows, then is the same rectangle as
     * that window to the end ([com.oneuiclone.home.motion.SheetMotion]).
     */
    private fun drawSheetMet(canvas: Canvas) {
        val p = sheet
        val density = resources.displayMetrics.density
        val dimFrac = sheetDim * p.behind
        if (dimFrac > 0.004f) {
            dimPaint.alpha = (dimFrac * 255).toInt()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
        }
        val u = p.rise
        val mx = width * (1f - p.scale) / 2f
        val my = height * (1f - p.scale) / 2f
        rect.set(lerp(from.left, mx, u), lerp(from.top, my, u), lerp(from.right, width - mx, u), lerp(from.bottom, height - my, u))
        val r = lerp(startRadius, com.oneuiclone.home.motion.SheetMotion.CORNER_DP * density, p.corner) * p.round
        recordPose(rect, r, dimFrac)

        val dark = fromColor
        val c = if (dark == null) color else androidx.core.graphics.ColorUtils.blendARGB(dark, color,
            smoothstep((u - DARK_HOLD) / DARK_TURN))
        val shown = if (fadeIn) smoothstep(u / 0.32f) else 1f
        val solid = shown * lerp(fromAlpha, 1f, (u / FROM_ALPHA_GONE).coerceAtMost(1f))
        // one soft shadow, only under a solid card (it would show through a see-through one)
        val lift = p.shadow * if (solid < 1f) 0f else if (fromAlpha < 1f || fadeIn) smoothstep((u - FROM_ALPHA_GONE) / (1f - FROM_ALPHA_GONE)) else 1f
        cardPaint.color = c
        cardPaint.alpha = (Color.alpha(c) * solid).toInt()
        shadowUnderCard(lift)
        val shape = fromShape?.takeIf { u < SHAPE_GONE }
        if (shape != null) {
            val size = lerp(from.width(), com.oneuiclone.home.icons.IconShape.cover(rect.width(), rect.height()), u / SHAPE_GONE)
            com.oneuiclone.home.icons.IconShape.path(shapeClip, rect.centerX(), rect.centerY(), size, shape)
            canvas.save()
            canvas.clipPath(shapeClip)
        }
        canvas.drawRoundRect(rect, r, r, cardPaint)
        if (shape != null) canvas.restore()
        cardPaint.clearShadowLayer()

        if (widgetCapture != null) {
            drawWidgetSnapshot(canvas, rect, r, 1f - smoothstep((u - 0.04f) / 0.5f), u)
            return
        }
        val size = lerp(if (fromIconPx < 0f) from.width() else fromIconPx, splashIconPx * p.scale, u)
        iconRect.set(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f)
        drawIconOnly(canvas, iconRect, u, shown)
    }

    private fun shadowUnderCard(strength: Float) {
        if (strength <= 0.01f) return
        val density = resources.displayMetrics.density
        cardPaint.setShadowLayer(SHEET_SHADOW_DP * density, 0f, SHEET_SHADOW_DROP_DP * density,
            Color.argb((SHEET_SHADOW * strength.coerceAtMost(1f) * 255).toInt(), 0, 0, 0))
    }

    private fun applyCamera(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, scale: Float) {
        canvas.save()
        camera.save()
        camera.setLocation(0f, 0f, -12f * (width / 450f).coerceAtLeast(1f))
        camera.rotateX(rx)
        camera.rotateY(ry)
        camera.getMatrix(camMatrix)
        camera.restore()
        camMatrix.preTranslate(-cx, -cy)
        camMatrix.postScale(scale, scale)
        camMatrix.postTranslate(cx, cy)
        canvas.concat(camMatrix)
    }

    private fun drawIconOnly(canvas: Canvas, bounds: RectF, pc: Float, shown: Float, fadePc: Float = pc) {
        val logoVis = if (!retracting && style == Style.FLOATING_SHEET_MET) sheet.logo else if (!retracting && !showSplashLogo) {
            1f - smoothstep(((fadePc - LOGO_FADE_START) / LOGO_FADE_SPAN).coerceIn(0f, 1f))
        } else 1f
        val vis = shown * logoVis
        if (vis < 0.01f) return
        val ir = lerp(ICON_RADIUS, 0.5f, (pc * 1.6f).coerceAtMost(1f)) * bounds.width()
        val big = splashIcon
        // Android leaves out this icon's plate on the splash and draws its symbol larger
        val plain = if (style == Style.FLOATING_SHEET_MET && splashPlain > 0f && big is AdaptiveIconDrawable) lerp(1f, splashPlain, pc.coerceIn(0f, 1f)) else 0f
        val grow = if (plain > 1f) bounds.width() * (plain - 1f) / 2f else 0f
        clip.rewind()
        clip.addRoundRect(bounds.left - grow, bounds.top - grow, bounds.right + grow, bounds.bottom + grow, ir + grow, ir + grow, Path.Direction.CW)
        // a dark icon stays itself while the card is still dark; the full icon fades in from then
        if (fromColor != null && pc < DARK_HOLD && big != null) splashIconAt = android.os.SystemClock.uptimeMillis()
        var bigAlpha = if (big == null) 0f else ((android.os.SystemClock.uptimeMillis() - splashIconAt) / SWAP_MS.toFloat()).coerceIn(0f, 1f)
        if (retracting) bigAlpha = minOf(bigAlpha, ((pc - RETRACT_ICON_GONE) / RETRACT_ICON_TURN).coerceIn(0f, 1f))
        val iconBg = splashIconBg
        val layerPad = if (splashIconScale > 1.01f) bounds.width() * (splashIconScale - 1f) * 0.5f
            else if (iconBg != null) bounds.width() * 0.12f else grow
        if (vis < 1f) {
            canvas.saveLayerAlpha(bounds.left - layerPad, bounds.top - layerPad, bounds.right + layerPad, bounds.bottom + layerPad, (vis * 255).toInt())
        } else canvas.save()
        // optional Android 12+ 192 dp circular icon background disc behind the splash icon
        if (iconBg != null && big != null && bigAlpha > 0f) {
            val discA = (Color.alpha(iconBg) * bigAlpha * smoothstep((pc / 0.45f).coerceIn(0f, 1f))).toInt()
            if (discA > 0) {
                iconBgPaint.color = iconBg
                iconBgPaint.alpha = discA
                canvas.drawCircle(bounds.centerX(), bounds.centerY(), bounds.width() * lerp(0.5f, 0.6f, pc), iconBgPaint)
            }
        }
        // the Home icon keeps its own squircle: the clip would cut through its light rim (stark on a dark themed
        // plate), leaving a stray arc along the top. It changes shape by fading into the full icon instead.
        icon?.let {
            iconPaint.alpha = ((1f - bigAlpha) * 255).toInt()
            if (iconPaint.alpha > 0) shaped.draw(canvas, it, bounds, iconPaint)
        }
        if (big != null && bigAlpha > 0f) {
            val paddedVector = big !is AdaptiveIconDrawable && splashIconScale > 1.01f
            val needsClip = !paddedVector || iconBg != null
            if (needsClip) canvas.clipPath(clip)
            if (bigAlpha < 1f) {
                canvas.saveLayerAlpha(bounds.left - layerPad, bounds.top - layerPad, bounds.right + layerPad, bounds.bottom + layerPad, (bigAlpha * 255).toInt())
            }
            if (big is AdaptiveIconDrawable) {
                // the layers without the system mask (a circle on Pixel): the card's own clip shapes the icon. The
                // mask covers the middle 72 of 108 units, so the layers reach a quarter of the size past each side.
                val out = bounds.width() / 4f * (if (plain > 0f) plain else 1f) + grow
                iconBounds.set((bounds.left - out).toInt(), (bounds.top - out).toInt(), (bounds.right + out).toInt(), (bounds.bottom + out).toInt())
                if (plain == 0f) big.background?.let { it.bounds = iconBounds; it.draw(canvas) }
                big.foreground?.let { it.bounds = iconBounds; it.draw(canvas) }
            } else if (paddedVector) {
                val scaled = bounds.width() * lerp(1f, splashIconScale, pc)
                val half = scaled * 0.5f
                iconBounds.set(
                    (bounds.centerX() - half).toInt(),
                    (bounds.centerY() - half).toInt(),
                    (bounds.centerX() + half).toInt(),
                    (bounds.centerY() + half).toInt()
                )
                big.bounds = iconBounds
                big.draw(canvas)
            } else {
                bounds.roundOut(iconBounds)
                big.bounds = iconBounds
                big.draw(canvas)
            }
            if (bigAlpha < 1f) { canvas.restore(); postInvalidateOnAnimation() }
        }
        canvas.restore()
    }

    private fun smoothstep(v: Float): Float {
        val c = v.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /** Covers Home until it's gone: taps mustn't reach the icons underneath (they may again once it's shrinking back). */
    override fun onTouchEvent(event: MotionEvent) = !retracting

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    companion object {
        /** Fade window (start + span) when [showSplashLogo] is off so the logo dissolves as the card nears full screen. */
        const val LOGO_FADE_START = 0.42f
        const val LOGO_FADE_SPAN = 0.38f
        /** How much Home darkens behind the card. */
        const val DIM = 0.25f
        /** Glass Unfold: how much Home darkens behind the 3D tilting card, and fraction of [progress] spent in the dip. */
        const val UNFOLD_DIM = 0.36f
        const val UNFOLD_DIP = 0.09f
        /** Magnetic Shelf: scrim darkening behind the rising full-width sheet. */
        const val SHELF_DIM = 0.34f
        /** Polaroid Frame: stage knot fractions for Stage A (icon → portrait mat card) and Stage B (mat → full screen). */
        const val POLAROID_STAGE_A = 0.44f
        const val POLAROID_STAGE_B = 0.56f
        /** Mercury Tether: scrim darkening and fraction of [progress] where the liquid bridge snaps free. */
        const val TETHER_DIM = 0.26f
        const val TETHER_SNAP = 0.42f
        /** Floating Sheet: scrim darkening and transition knot from floating sheet (88% × 80%) to full bleed. */
        const val FLOATING_DIM = 0.30f
        const val FLOATING_STAGE = 0.54f
        /** Floating Sheet Met: its shadow's radius, drop and strength. */
        const val SHEET_SHADOW_DP = 40f
        const val SHEET_SHADOW_DROP_DP = 16f
        const val SHEET_SHADOW = 0.4f
        private val EMPH = PathInterpolator(0.20f, 0f, 0f, 1f)
        private val FAST_OUT = PathInterpolator(0.05f, 0.85f, 0.18f, 1f)
        private val IOS_X = PathInterpolator(0.18f, 0.88f, 0.22f, 1f)
        /** Stall-free levitation rise (positive end slope) + velvety edge-to-edge seal (positive start slope). */
        private val FLOAT_RISE = PathInterpolator(0.22f, 0f, 0.45f, 0.82f)
        private val FLOAT_SEAL = PathInterpolator(0.35f, 0.18f, 0.20f, 1f)
        /** Corner radius of a Home icon as a fraction of its size; the card's clip morphs from it to a circle. */
        const val ICON_RADIUS = 0.3f
        private const val SWAP_MS = 120L
        /** Shrinking back, the full icon has turned back into Home's by this much of the way... */
        private const val RETRACT_ICON_GONE = 0.1f
        /** ...over this much before it. */
        private const val RETRACT_ICON_TURN = 0.4f
        /** With [fromShape], how far the card is along when the shape has grown past all of it. */
        private const val SHAPE_GONE = 0.4f
        /** With [fadeIn], the card is opaque from this much of the way. */
        private const val FADE_IN = 0.3f
        /** The card is solid from this much of the way (about 125 ms in), whatever [fromAlpha]. */
        private const val FROM_ALPHA_GONE = 0.7f
        /** With [fromColor], the card is that colour for this much of the way... */
        const val DARK_HOLD = 0.25f
        /** ...then turns into its own colour over this much more. */
        const val DARK_TURN = 0.3f
        /** [fromAlpha] for a glass icon. */
        const val GLASS_FROM_ALPHA = 0.5f
        /** [fromAlpha] for a Minimal icon: just the glyph at first, the card filling in around it. */
        const val MINIMAL_FROM_ALPHA = 0f
        /** [fromAlpha] for a Stencil icon: its cut-out keeps showing the wallpaper at first, the card filling in. */
        const val STENCIL_FROM_ALPHA = 0f
        /**
         * [fromAlpha] for a Doodle, Sprinkles, Comic or Groovy icon: their plates differ from app to app (and Doodle's
         * wobbles), so one solid plate colour under the icon at the tap shows as a square behind it; the card fills in.
         */
        const val PLAYFUL_FROM_ALPHA = 0f
        /**
         * [fromAlpha] for a Themed icon (0.220): like the playful ones, the card starts see-through in the icon's theme
         * colour ([fromColor]) and fills in, turning into the app's colour, instead of a solid app-colour square at the tap.
         */
        const val THEMED_FROM_ALPHA = 0f
    }
}
