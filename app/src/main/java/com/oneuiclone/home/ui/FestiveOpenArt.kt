package com.oneuiclone.home.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.oneuiclone.home.R
import com.oneuiclone.home.motion.Easing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Shared 120 fps Canvas renderer + cached 3D WebP sprites for festive card opening styles:
 *  - [drawSnowglobe] (N4 · Snowglobe Bloom): 3D mahogany-and-brass pedestal with snowy pines, blown-crystal glass dome,
 *    blizzard double-shake, frost shockwave halo, 12 bursting snow/star crystals, and 3D ice-sheen glass melt.
 *  - [drawBauble] (C3 · Bauble Bloom): braided gold cord from top bezel, 3D gold crown cap click-on, swinging Venetian
 *    ruby glass bauble with double glow beat, burst into tumbling glass shards, gold & rainbow shockwave rings,
 *    glitter sparks, and sweeping anamorphic light flare.
 *
 * Used by both [LaunchCard] (real launches) and [com.oneuiclone.home.settings.OpeningAnimationActivity] (live preview)
 * so the Motion picker renders the exact same frame-for-frame choreography with zero per-frame allocations.
 */
class FestiveOpenArt(context: Context) {

    private val appCtx = context.applicationContext
    private val density = context.resources.displayMetrics.density

    // Pre-allocated paints & geometry (zero allocations inside onDraw)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint().apply { color = Color.BLACK }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val domeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val domeSpecPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flarePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val rect = RectF()
    private val auxRect = RectF()
    private val clipPath = Path()
    private val starPath = Path()
    private val camera = Camera()
    private val camMatrix = Matrix()

    // Cached shaders keyed by dimension
    private var lastDomeR = -1f
    private var lastIceSheenW = -1f
    private var lastBaubleGlowR = -1f
    private var lastFlareW = -1f

    private val snowSpring = Easing.spring(355f, 0.86f, 290L)
    private val baubleSpring = Easing.spring(380f, 0.85f, 250L)

    /** Callback contract allowing [LaunchCard] (full themes, widgets, SplashLook) and Motion Preview to share code. */
    interface CardDrawer {
        fun recordPose(bounds: RectF, radius: Float, dimFrac: Float)
        fun drawCardBody(canvas: Canvas, bounds: RectF, radius: Float, pc: Float, surfaceAlpha: Float)
        fun drawIconOrWidget(canvas: Canvas, bounds: RectF, radius: Float, pc: Float, fadePc: Float, iconAlpha: Float)
    }

    // ==================== N4: Snowglobe Bloom ====================

    fun drawSnowglobe(
        canvas: Canvas,
        width: Float,
        height: Float,
        from: RectF,
        startRadius: Float,
        endRadius: Float,
        endScale: Float,
        progress: Float,
        isWidget: Boolean,
        drawer: CardDrawer,
    ) {
        val t = progress.coerceIn(0f, 1f)
        val unit = (width / 449f).coerceAtLeast(0.5f)

        // Deep winter twilight dim scrim
        val dimFrac = SNOWGLOBE_DIM * smoothstep((t / 0.70f).coerceIn(0f, 1f))
        if (dimFrac > 0.004f) {
            dimPaint.alpha = (dimFrac * 255).toInt()
            canvas.drawRect(0f, 0f, width, height, dimPaint)
        }

        val globeCx = width * 0.50f
        val globeCy = height * 0.45f
        val globeW = if (isWidget) {
            minOf(width * 0.80f, maxOf(from.width() * 1.08f, width * 0.56f))
        } else {
            minOf(width * 0.50f, height * 0.25f)
        }
        val globeH = if (isWidget) {
            maxOf(from.height() * 1.38f, globeW * 0.52f).coerceAtMost(height * 0.34f)
        } else {
            globeW
        }
        val ex = width * (1f - endScale) * 0.5f
        val ey = height * (1f - endScale) * 0.5f

        // Frost shockwave halo ring behind the melting dome
        if (t > 0.40f && t < 0.89f) {
            val ru = ((t - 0.40f) / 0.49f).coerceIn(0f, 1f)
            val re = easeOutCubic(ru)
            val ringR = lerp(minOf(globeW, globeH) * 0.48f, hypot(width, height) * 0.48f, re)
            val ringA = smoothstep((ru / 0.16f).coerceIn(0f, 1f)) * (1f - smoothstep(((ru - 0.28f) / 0.72f).coerceIn(0f, 1f)))
            if (ringA > 0.01f) {
                strokePaint.strokeWidth = lerp(5.5f, 1.4f, ru) * unit
                strokePaint.color = Color.argb((230f * ringA).toInt(), 224, 242, 254)
                canvas.drawCircle(globeCx, globeCy, ringR, strokePaint)
                strokePaint.strokeWidth = lerp(12f, 3f, ru) * unit
                strokePaint.color = Color.argb((95f * ringA).toInt(), 56, 189, 248)
                canvas.drawCircle(globeCx, globeCy, ringR, strokePaint)
            }
        }

        val pc: Float
        val r: Float
        val rotZ: Float
        val rotX: Float
        val rimVis: Float
        val surfaceAlpha: Float

        if (t < SNOW_STAGE) {
            val u = (t / SNOW_STAGE).coerceIn(0f, 1f)
            val e = easeOutCubic(u)
            val cx = lerp(from.centerX(), globeCx, e)
            val cy = lerp(from.centerY(), globeCy, e)
            val w = lerp(from.width(), globeW, e)
            val h = lerp(from.height(), globeH, e)
            rect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
            r = lerp(startRadius, minOf(w, h) * 0.5f, smoothstep(u))
            val shU = ((t - 0.13f) / (SNOW_STAGE - 0.13f)).coerceIn(0f, 1f)
            rotZ = if (shU > 0f) (sin(shU * 3.0 * PI) * 12.5 * (1.0 - 0.35 * shU)).toFloat() else 0f
            rotX = 0f
            pc = u * 0.45f
            rimVis = e
            surfaceAlpha = lerp(0.32f, 0.84f, smoothstep(u))
        } else {
            val u = ((t - SNOW_STAGE) / (1f - SNOW_STAGE)).coerceIn(0f, 1f)
            val sp = snowSpring.getInterpolation(u)
            val spc = sp.coerceIn(0f, 1f)
            val w = lerp(globeW, width - ex * 2f, sp).coerceAtLeast(globeW * 0.8f)
            val h = lerp(globeH, height - ey * 2f, sp).coerceAtLeast(globeH * 0.8f)
            val cy = lerp(globeCy, height * 0.50f, spc)
            rect.set(globeCx - w * 0.5f, cy - h * 0.5f, globeCx + w * 0.5f, cy + h * 0.5f)
            r = lerp(minOf(globeW, globeH) * 0.5f, endRadius, smoothstep(spc))
            rotZ = 0f
            rotX = 14f * sin((u / 0.65f).coerceIn(0f, 1f) * PI).toFloat().coerceAtLeast(0f)
            pc = lerp(0.45f, 1f, spc)
            rimVis = (1f - smoothstep(((u - 0.30f) / 0.44f).coerceIn(0f, 1f))).coerceAtLeast(0f)
            surfaceAlpha = lerp(0.84f, 1f, smoothstep((u / 0.36f).coerceIn(0f, 1f)))
        }
        drawer.recordPose(rect, r, dimFrac)

        // Card + crystal dome inside optional 3D camera transform
        canvas.save()
        if (rotX > 0.05f) {
            applyCamera(canvas, width, rect.centerX(), rect.centerY(), rotX, 0f)
        }
        if (kotlin.math.abs(rotZ) > 0.05f) {
            canvas.rotate(rotZ, rect.centerX(), rect.centerY())
        }

        // Cool icy elevation shadow while floating
        if (rimVis > 0.01f) {
            val lift = 20f * unit * rimVis
            val spread = 12f * unit * rimVis
            auxRect.set(rect.left - spread * 0.4f, rect.top + lift * 0.3f, rect.right + spread * 0.4f, rect.bottom + lift)
            shadowPaint.color = Color.argb((68f * rimVis).toInt(), 6, 24, 48)
            canvas.drawRoundRect(auxRect, r + spread * 0.2f, r + spread * 0.2f, shadowPaint)
        }

        // Card fill & icon/widget content
        drawer.drawCardBody(canvas, rect, r, pc, surfaceAlpha)
        drawer.drawIconOrWidget(canvas, rect, r, pc, pc, 1f)

        // Clipped inner snow swirl, blown-crystal glass dome highlights, and diagonal prismatic ice sheen
        val domeAlpha = smoothstep((t / 0.11f).coerceIn(0f, 1f)) * (1f - smoothstep(((t - 0.47f) / 0.35f).coerceIn(0f, 1f)))
        val sheenWindow = t > 0.42f && t < 0.88f
        if (domeAlpha > 0.01f || sheenWindow) {
            clipPath.rewind()
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)

            if (domeAlpha > 0.01f) {
                // Swirling crisp snowflakes inside dome
                val swirlU = ((t - 0.03f) / 0.80f).coerceIn(0f, 1f)
                val swirlRot = lerp(-30f, 125f, easeOutCubic(swirlU))
                val swirlScale = lerp(0.82f, 1.48f, swirlU)
                val swirlA = smoothstep((swirlU / 0.16f).coerceIn(0f, 1f)) * (1f - smoothstep(((swirlU - 0.56f) / 0.44f).coerceIn(0f, 1f)))
                if (swirlA > 0.01f) {
                    canvas.save()
                    canvas.translate(rect.centerX(), rect.centerY())
                    canvas.rotate(swirlRot)
                    canvas.scale(swirlScale, swirlScale)
                    val span = minOf(rect.width(), rect.height()) * 0.48f
                    for (i in INNER_FLAKES.indices) {
                        val f = INNER_FLAKES[i]
                        drawSnowflake(canvas, f.nx * span, f.ny * span, f.size * unit, swirlA * f.alpha)
                    }
                    canvas.restore()
                }

                // Blown-crystal glass refraction shading + studio specular arc
                val rad = maxOf(rect.width(), rect.height()) * 0.55f
                if (kotlin.math.abs(rad - lastDomeR) > 6f) {
                    lastDomeR = rad
                    domeFillPaint.shader = RadialGradient(
                        -rad * 0.25f, -rad * 0.30f, rad * 1.25f,
                        intArrayOf(0x96FFFFFF.toInt(), 0x24E0F2FE, 0x2238BDF8, 0x78BAE6FD, 0xCCFFFFFF.toInt()),
                        floatArrayOf(0f, 0.34f, 0.72f, 0.92f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.save()
                canvas.translate(rect.centerX(), rect.centerY())
                domeFillPaint.alpha = (domeAlpha * 255).toInt()
                canvas.drawRect(-rect.width() * 0.6f, -rect.height() * 0.6f, rect.width() * 0.6f, rect.height() * 0.6f, domeFillPaint)
                // Studio curved glass highlight crescent (upper-left)
                domeSpecPaint.color = Color.argb((195f * domeAlpha).toInt(), 255, 255, 255)
                auxRect.set(-rect.width() * 0.38f, -rect.height() * 0.42f, rect.width() * 0.04f, -rect.height() * 0.14f)
                canvas.save()
                canvas.rotate(-28f, auxRect.centerX(), auxRect.centerY())
                canvas.drawOval(auxRect, domeSpecPaint)
                canvas.restore()
                // Warm golden-cyan caustic arc (lower-right)
                strokePaint.strokeWidth = 4.5f * unit
                strokePaint.color = Color.argb((135f * domeAlpha).toInt(), 254, 240, 138)
                auxRect.set(-rect.width() * 0.44f, -rect.height() * 0.44f, rect.width() * 0.44f, rect.height() * 0.44f)
                canvas.drawArc(auxRect, 18f, 68f, false, strokePaint)
                canvas.restore()
            }

            // Diagonal prismatic ice-glass specular sweep during melt
            if (sheenWindow) {
                val su = ((t - 0.42f) / 0.46f).coerceIn(0f, 1f)
                val sa = sin(su * PI).toFloat() * 0.88f
                if (sa > 0.01f) {
                    val bw = rect.width().coerceAtLeast(from.width()) * 0.55f
                    if (kotlin.math.abs(bw - lastIceSheenW) > 8f) {
                        lastIceSheenW = bw
                        sheenPaint.shader = LinearGradient(
                            -bw * 0.5f, 0f, bw * 0.5f, 0f,
                            intArrayOf(0x00FFFFFF, 0x8C7DD3FC.toInt(), 0xF5FFFFFF.toInt(), 0x5CC4B5FD, 0x00FFFFFF),
                            floatArrayOf(0f, 0.28f, 0.50f, 0.72f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    val travel = lerp(-rect.width() * 0.75f, rect.width() * 0.75f, easeOutCubic(su))
                    canvas.save()
                    canvas.translate(rect.centerX() + travel, rect.centerY() + travel * 0.30f)
                    canvas.rotate(28f)
                    sheenPaint.alpha = (sa * 255).toInt()
                    val bh = hypot(rect.width(), rect.height()) * 1.25f
                    canvas.drawRect(-bw * 0.5f, -bh * 0.5f, bw * 0.5f, bh * 0.5f, sheenPaint)
                    canvas.restore()
                }
            }
            canvas.restore()
        }

        // Crisp glowing crystal glass border rim
        if (rimVis > 0.01f) {
            strokePaint.strokeWidth = 2.6f * unit
            strokePaint.color = Color.argb((235f * rimVis).toInt(), 224, 242, 254)
            canvas.drawRoundRect(rect, r, r, strokePaint)
        }
        canvas.restore()

        // Bursting snowflakes & winter star sparkles radiating outward during shake & melt
        for (i in SNOW_BURST.indices) {
            val p = SNOW_BURST[i]
            if (t >= p.startT && t <= p.endT) {
                val u = ((t - p.startT) / (p.endT - p.startT)).coerceIn(0f, 1f)
                val e = easeOutCubic(u)
                val px = globeCx + lerp(p.x0, p.x1, e) * unit
                val py = globeCy + lerp(p.y0, p.y1, e) * unit - p.arc * unit * sin(u * PI).toFloat()
                val sc = p.scale * (0.4f + 0.6f * sin((u / 0.75f).coerceIn(0f, 1f) * PI * 0.72).toFloat()) * (1f - 0.3f * u)
                val op = smoothstep((u / 0.15f).coerceIn(0f, 1f)) * (1f - smoothstep(((u - 0.55f) / 0.45f).coerceIn(0f, 1f)))
                if (op > 0.01f) {
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(p.rot * e)
                    if (p.kind == 0) {
                        drawSnowflake(canvas, 0f, 0f, 14f * unit * sc, op)
                    } else if (p.kind == 1) {
                        drawGoldStar(canvas, 0f, 0f, 15f * unit * sc, op, 0xFFFEF08A.toInt())
                    } else {
                        fillPaint.color = if (p.kind == 2) Color.argb((235f * op).toInt(), 125, 211, 252)
                            else Color.argb((235f * op).toInt(), 254, 240, 138)
                        canvas.drawCircle(0f, 0f, 5.5f * unit * sc, fillPaint)
                    }
                    canvas.restore()
                }
            }
        }

        // 3D Carved Mahogany & Brass Snowglobe Pedestal Base (with snowy pine collar)
        val baseBmp = sprites(appCtx).snowglobeBase
        if (baseBmp != null && t > 0.03f && t < 0.74f) {
            val baseW: Float
            val baseH: Float
            val bx: Float
            val by: Float
            val bRot: Float
            val bAlpha: Float
            val aspect = baseBmp.height.toFloat() / baseBmp.width.coerceAtLeast(1)
            val fullBaseW = globeW * 0.92f
            if (t < SNOW_STAGE) {
                val u = (t / SNOW_STAGE).coerceIn(0f, 1f)
                val e = easeOutCubic(u)
                baseW = lerp(from.width() * 0.95f, fullBaseW, e)
                baseH = baseW * aspect
                bx = lerp(from.centerX(), globeCx, e)
                by = lerp(from.bottom + baseH * 0.14f, globeCy + globeH * 0.44f, e)
                val shU = ((t - 0.13f) / (SNOW_STAGE - 0.13f)).coerceIn(0f, 1f)
                bRot = if (shU > 0f) (sin(shU * 3.0 * PI) * 10.0 * (1.0 - 0.35 * shU)).toFloat() else 0f
                bAlpha = smoothstep(((t - 0.03f) / 0.11f).coerceIn(0f, 1f))
            } else {
                val u = ((t - SNOW_STAGE) / (0.74f - SNOW_STAGE)).coerceIn(0f, 1f)
                val e = easeInCubic(u)
                baseW = lerp(fullBaseW, fullBaseW * 0.80f, e)
                baseH = baseW * aspect
                bx = globeCx
                by = (globeCy + globeH * 0.44f) + lerp(0f, 155f * unit, e)
                bRot = 0f
                bAlpha = 1f - smoothstep(u)
            }
            if (bAlpha > 0.01f) {
                canvas.save()
                canvas.translate(bx, by)
                if (kotlin.math.abs(bRot) > 0.05f) canvas.rotate(bRot)
                auxRect.set(-baseW * 0.5f, -baseH * 0.32f, baseW * 0.5f, baseH * 0.68f)
                bmpPaint.alpha = (bAlpha * 255).toInt()
                canvas.drawBitmap(baseBmp, null, auxRect, bmpPaint)
                bmpPaint.alpha = 255
                canvas.restore()
            }
        }
    }

    // ==================== C3: Bauble Bloom ====================

    fun drawBauble(
        canvas: Canvas,
        width: Float,
        height: Float,
        from: RectF,
        startRadius: Float,
        endRadius: Float,
        endScale: Float,
        progress: Float,
        isWidget: Boolean,
        drawer: CardDrawer,
    ) {
        val t = progress.coerceIn(0f, 1f)
        val unit = (width / 449f).coerceAtLeast(0.5f)
        val sp = sprites(appCtx)

        // Rich festive twilight dim scrim
        val dimFrac = BAUBLE_DIM * smoothstep((t / 0.72f).coerceIn(0f, 1f))
        if (dimFrac > 0.004f) {
            dimPaint.alpha = (dimFrac * 255).toInt()
            canvas.drawRect(0f, 0f, width, height, dimPaint)
        }

        val pivX = width * 0.50f
        val pivY = 0f
        val swellCx = width * 0.50f
        val swellCy = height * 0.48f
        val swellD = if (isWidget) minOf(width * 0.76f, maxOf(from.width() * 1.05f, width * 0.56f))
            else minOf(width * 0.45f, height * 0.22f)
        val swellH = if (isWidget) maxOf(from.height() * 1.32f, swellD * 0.56f).coerceAtMost(height * 0.34f)
            else swellD * 1.04f
        val ex = width * (1f - endScale) * 0.5f
        val ey = height * (1f - endScale) * 0.5f

        // Double glow anticipation beat right before pop (at t ≈ 0.32 and t ≈ 0.45)
        val beat = (exp(-((t - 0.32f) / 0.045f) * ((t - 0.32f) / 0.045f)) +
            1.15 * exp(-((t - 0.45f) / 0.042f) * ((t - 0.45f) / 0.042f))).toFloat().coerceIn(0f, 1.25f)

        // Compute bauble / card pose
        val cx: Float
        val cy: Float
        val bw: Float
        val bh: Float
        val r: Float
        val swingDeg: Float
        val pc: Float
        val surfaceAlpha: Float

        if (t < BAUBLE_POP) {
            val u = (t / BAUBLE_POP).coerceIn(0f, 1f)
            val e = easeOutCubic(u)
            // Initial cap-click squash at t=0.08..0.18
            val squash = exp(-((t - 0.13f) / 0.036f) * ((t - 0.13f) / 0.036f)).toFloat()
            // Decaying pendulum swing cleanly through screen center
            val swingU = ((t - 0.06f) / (BAUBLE_POP - 0.06f)).coerceIn(0f, 1f)
            val dir = if (from.centerX() >= width * 0.5f) -1f else 1f
            swingDeg = dir * (sin(swingU * 2.5 * PI) * 6.5 * exp(-1.2 * swingU)).toFloat()
            val swellBoost = 1f + 0.055f * beat
            cx = lerp(from.centerX(), swellCx, e) + sin(Math.toRadians(swingDeg.toDouble())).toFloat() * 16f * unit
            cy = lerp(from.centerY(), swellCy, e) + squash * 5f * unit
            bw = lerp(from.width(), swellD, e) * (1f + 0.10f * squash) * swellBoost
            bh = lerp(from.height(), swellH, e) * (1f - 0.11f * squash) * swellBoost
            r = lerp(startRadius, minOf(bw, bh) * 0.5f, smoothstep((u / 0.55f).coerceIn(0f, 1f)))
            pc = u * 0.48f
            surfaceAlpha = smoothstep(((t - 0.44f) / 0.08f).coerceIn(0f, 1f))
        } else {
            val u = ((t - BAUBLE_POP) / (1f - BAUBLE_POP)).coerceIn(0f, 1f)
            val s = baubleSpring.getInterpolation(u)
            val sc = s.coerceIn(0f, 1f)
            cx = swellCx
            cy = lerp(swellCy, height * 0.50f, sc)
            bw = lerp(swellD * 1.06f, width - ex * 2f, s).coerceAtLeast(swellD)
            bh = lerp(swellH * 1.06f, height - ey * 2f, s).coerceAtLeast(swellH)
            r = lerp(minOf(swellD, swellH) * 0.5f, endRadius, smoothstep(sc))
            swingDeg = 0f
            pc = lerp(0.48f, 1f, sc)
            surfaceAlpha = smoothstep(((t - BAUBLE_POP) / 0.14f).coerceIn(0f, 1f))
        }
        rect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f)
        drawer.recordPose(rect, r, dimFrac)

        // Crimson-gold radial glow halo behind the bauble (pulses on double glow beat, expands on pop)
        val glowAlpha = (0.55f + 0.45f * beat) *
            smoothstep(((t - 0.06f) / 0.15f).coerceIn(0f, 1f)) *
            (1f - smoothstep(((t - BAUBLE_POP - 0.06f) / 0.24f).coerceIn(0f, 1f)))
        if (glowAlpha > 0.01f) {
            val postGrow = easeOutCubic(((t - BAUBLE_POP) / 0.36f).coerceIn(0f, 1f))
            val gr = maxOf(bw, bh) * (0.95f + 0.24f * beat) + 260f * unit * postGrow
            if (kotlin.math.abs(gr - lastBaubleGlowR) > 10f) {
                lastBaubleGlowR = gr
                glowPaint.shader = RadialGradient(
                    0f, 0f, gr.coerceAtLeast(1f),
                    intArrayOf(0xDDFFE4A3.toInt(), 0xAAEF4444.toInt(), 0x55B91C1C, 0x00B91C1C),
                    floatArrayOf(0f, 0.34f, 0.68f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.save()
            canvas.translate(cx, cy)
            glowPaint.alpha = (glowAlpha.coerceIn(0f, 1f) * 255).toInt()
            canvas.drawCircle(0f, 0f, gr, glowPaint)
            canvas.restore()
        }

        // Braided shimmering gold hanging cord dropping from top center bezel to crown cap
        if (t < BAUBLE_POP + 0.16f) {
            val rad = Math.toRadians(swingDeg.toDouble())
            val capDist = if (t < BAUBLE_POP) bh * 0.5f + bw * 0.14f else swellH * 0.5f + swellD * 0.14f
            val targetX = (if (t < BAUBLE_POP) cx else swellCx) + (capDist * sin(rad)).toFloat()
            val targetY = (if (t < BAUBLE_POP) cy else swellCy) - (capDist * cos(rad)).toFloat()
            val endX: Float
            val endY: Float
            val cordA: Float
            if (t < BAUBLE_POP) {
                val dropK = easeOutCubic((t / 0.12f).coerceIn(0f, 1f))
                endX = lerp(pivX, targetX, dropK)
                endY = lerp(pivY, targetY, dropK)
                cordA = smoothstep((t / 0.03f).coerceIn(0f, 1f))
            } else {
                val retK = easeInCubic(((t - BAUBLE_POP) / 0.14f).coerceIn(0f, 1f))
                endX = lerp(targetX, pivX, retK)
                endY = lerp(targetY, pivY, retK)
                cordA = 1f - smoothstep(((t - BAUBLE_POP - 0.05f) / 0.10f).coerceIn(0f, 1f))
            }
            if (cordA > 0.01f) {
                cordPaint.strokeWidth = 3.2f * unit
                cordPaint.color = Color.argb((215f * cordA).toInt(), 180, 118, 22)
                canvas.drawLine(pivX, pivY, endX, endY, cordPaint)
                cordPaint.strokeWidth = 1.4f * unit
                cordPaint.color = Color.argb((245f * cordA).toInt(), 255, 245, 186)
                canvas.drawLine(pivX - 0.6f * unit, pivY, endX - 0.6f * unit, endY, cordPaint)
            }
        }

        // Card / Venetian glass bauble body
        canvas.save()
        if (kotlin.math.abs(swingDeg) > 0.05f) {
            canvas.rotate(swingDeg, cx, cy)
        }

        // Before pop, show app surface gently solidifying at burst; after pop, full crisp card
        if (surfaceAlpha > 0.01f || t >= BAUBLE_POP) {
            drawer.drawCardBody(canvas, rect, r, pc, surfaceAlpha.coerceAtLeast(if (t >= BAUBLE_POP) 1f else 0f))
        }
        // Icon/widget inside: visible on initial tap before bauble coats it, and rises cleanly inside the bloom after pop
        val iconVis = if (t < BAUBLE_POP) {
            (1f - smoothstep(((t - 0.04f) / 0.10f).coerceIn(0f, 1f))).coerceAtLeast(0.45f)
        } else {
            smoothstep(((t - BAUBLE_POP) / 0.09f).coerceIn(0f, 1f))
        }
        drawer.drawIconOrWidget(canvas, rect, r, pc, pc, iconVis)

        // 3D Lit Ruby Venetian Glass Bauble shell over the card before pop!
        val ballAlpha = smoothstep(((t - 0.03f) / 0.09f).coerceIn(0f, 1f)) *
            (1f - smoothstep(((t - BAUBLE_POP + 0.01f) / 0.05f).coerceIn(0f, 1f)))
        if (ballAlpha > 0.01f) {
            val baubleBmp = sp.baubleGlass
            if (baubleBmp != null) {
                // Soft drop shadow beneath glass sphere
                auxRect.set(rect.left - 4f * unit, rect.top + 14f * unit, rect.right + 4f * unit, rect.bottom + 20f * unit)
                shadowPaint.color = Color.argb((74f * ballAlpha).toInt(), 24, 4, 8)
                canvas.drawRoundRect(auxRect, r, r, shadowPaint)

                // Draw Venetian glass bauble sprite scaled to the bauble rect
                bmpPaint.alpha = (ballAlpha * 255).toInt()
                canvas.drawBitmap(baubleBmp, null, rect, bmpPaint)
                bmpPaint.alpha = 255
            }
            // Extra luminous crimson-gold pulse flash on double glow beat
            if (beat > 0.05f) {
                fillPaint.color = Color.argb((82f * beat * ballAlpha).toInt(), 255, 240, 190)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }

        // Brief radiant pop flash inside the expanding card right at t = BAUBLE_POP
        if (t > BAUBLE_POP - 0.02f && t < BAUBLE_POP + 0.14f) {
            val fu = ((t - (BAUBLE_POP - 0.02f)) / 0.16f).coerceIn(0f, 1f)
            val fa = smoothstep((fu / 0.18f).coerceIn(0f, 1f)) * (1f - smoothstep(((fu - 0.22f) / 0.78f).coerceIn(0f, 1f)))
            if (fa > 0.01f) {
                fillPaint.color = Color.argb((190f * fa).toInt(), 255, 248, 224)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }
        canvas.restore()

        // 3D Sculpted Gold Crown Cap (drops onto icon at tap, rides bauble top, then flies off with spin at pop!)
        val capBmp = sp.baubleCap
        if (capBmp != null && t > 0.07f && t < BAUBLE_POP + 0.28f) {
            val capW: Float
            val capH: Float
            val capX: Float
            val capY: Float
            val capRot: Float
            val capA: Float
            val capAspect = capBmp.height.toFloat() / capBmp.width.coerceAtLeast(1)
            if (t < BAUBLE_POP) {
                val dropU = ((t - 0.08f) / 0.07f).coerceIn(0f, 1f)
                val dropOff = (1f - easeOutBack(dropU, 2.2f)) * 42f * unit
                val rad = Math.toRadians(swingDeg.toDouble())
                val off = bh * 0.5f + bw * 0.08f
                capX = cx + (off * sin(rad)).toFloat()
                capY = cy - (off * cos(rad)).toFloat() - dropOff
                capW = bw * 0.44f
                capH = capW * capAspect
                capRot = swingDeg
                capA = smoothstep(((t - 0.07f) / 0.03f).coerceIn(0f, 1f))
            } else {
                val tau = ((t - BAUBLE_POP) / 0.28f).coerceIn(0f, 1f)
                val off0 = swellH * 0.5f + swellD * 0.08f
                capX = swellCx + 68f * unit * tau
                capY = (swellCy - off0) - 210f * unit * tau + 145f * unit * tau * tau
                capW = swellD * 0.44f * (1f + 0.22f * tau)
                capH = capW * capAspect
                capRot = 240f * tau
                capA = 1f - smoothstep(((tau - 0.42f) / 0.58f).coerceIn(0f, 1f))
            }
            if (capA > 0.01f) {
                canvas.save()
                canvas.translate(capX, capY)
                canvas.rotate(capRot)
                auxRect.set(-capW * 0.5f, -capH * 0.5f, capW * 0.5f, capH * 0.5f)
                bmpPaint.alpha = (capA * 255).toInt()
                canvas.drawBitmap(capBmp, null, auxRect, bmpPaint)
                bmpPaint.alpha = 255
                canvas.restore()
            }
        }

        // Post-pop showstopper bursts (t >= BAUBLE_POP): twin gold & rainbow rings + light flare + 14 shards + 20 glitter sparks!
        if (t >= BAUBLE_POP - 0.01f && t < 0.92f) {
            // Ring 1: Metallic Gold shockwave ring
            val r1u = ((t - BAUBLE_POP) / 0.36f).coerceIn(0f, 1f)
            if (r1u > 0f && r1u < 1f) {
                val r1R = lerp(swellD * 0.45f, swellD * 0.5f + 360f * unit, easeOutCubic(r1u))
                val r1A = smoothstep((r1u / 0.08f).coerceIn(0f, 1f)) * (1f - smoothstep(((r1u - 0.22f) / 0.78f).coerceIn(0f, 1f)))
                if (r1A > 0.01f) {
                    strokePaint.strokeWidth = lerp(6f, 1.2f, r1u) * unit
                    strokePaint.color = Color.argb((240f * r1A).toInt(), 254, 240, 138)
                    canvas.drawCircle(swellCx, swellCy, r1R, strokePaint)
                }
            }
            // Ring 2: Prismatic rainbow-ruby shockwave ring (staggered 22 ms later)
            val r2u = ((t - BAUBLE_POP - 0.044f) / 0.35f).coerceIn(0f, 1f)
            if (r2u > 0f && r2u < 1f) {
                val r2R = lerp(swellD * 0.45f, swellD * 0.5f + 275f * unit, easeOutCubic(r2u))
                val r2A = smoothstep((r2u / 0.08f).coerceIn(0f, 1f)) * (1f - smoothstep(((r2u - 0.20f) / 0.80f).coerceIn(0f, 1f)))
                if (r2A > 0.01f) {
                    strokePaint.strokeWidth = lerp(5f, 1.0f, r2u) * unit
                    strokePaint.color = Color.argb((210f * r2A).toInt(), 125, 211, 252)
                    canvas.drawCircle(swellCx, swellCy, r2R, strokePaint)
                    strokePaint.strokeWidth = lerp(2.5f, 0.8f, r2u) * unit
                    strokePaint.color = Color.argb((185f * r2A).toInt(), 251, 113, 133)
                    canvas.drawCircle(swellCx, swellCy, r2R * 0.96f, strokePaint)
                }
            }

            // Sweeping horizontal anamorphic prismatic light flare
            val flu = ((t - (BAUBLE_POP - 0.01f)) / 0.34f).coerceIn(0f, 1f)
            if (flu > 0f && flu < 1f) {
                val flW = lerp(140f, 820f, easeOutCubic(flu)) * unit
                val flH = lerp(84f, 36f, flu) * unit
                val flA = smoothstep((flu / 0.12f).coerceIn(0f, 1f)) * (1f - smoothstep(((flu - 0.28f) / 0.72f).coerceIn(0f, 1f)))
                if (flA > 0.01f) {
                    if (kotlin.math.abs(flW - lastFlareW) > 18f) {
                        lastFlareW = flW
                        flarePaint.shader = LinearGradient(
                            -flW * 0.5f, 0f, flW * 0.5f, 0f,
                            intArrayOf(0x00FFFFFF, 0x80FDE047.toInt(), 0xFFFFFFFF.toInt(), 0x80FB7185.toInt(), 0x00FFFFFF),
                            floatArrayOf(0f, 0.28f, 0.50f, 0.72f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.save()
                    canvas.translate(swellCx + lerp(-24f, 48f, easeOutCubic(flu)) * unit, swellCy)
                    flarePaint.alpha = (flA * 225).toInt()
                    auxRect.set(-flW * 0.5f, -flH * 0.5f, flW * 0.5f, flH * 0.5f)
                    canvas.drawOval(auxRect, flarePaint)
                    canvas.restore()
                }
            }

            // 14 Tumbling 3D Ruby Glass Shards + 20 Glittering Gold/Emerald/Ruby Sparks
            val shardBmp = sp.baubleShard
            val bu = ((t - BAUBLE_POP) / 0.42f).coerceIn(0f, 1f)
            if (bu > 0f && bu < 1f) {
                val be = easeOutCubic(bu)
                if (shardBmp != null) {
                    for (i in BAUBLE_SHARDS.indices) {
                        val sh = BAUBLE_SHARDS[i]
                        val sx = swellCx + sh.dx * unit * be
                        val sy = swellCy + sh.dy * unit * be + sh.grav * unit * bu * bu
                        val op = smoothstep((bu / 0.08f).coerceIn(0f, 1f)) * (1f - smoothstep(((bu - sh.fadeAt) / (1f - sh.fadeAt)).coerceIn(0f, 1f)))
                        if (op > 0.01f) {
                            val sz = sh.size * unit * lerp(0.85f, 0.55f, bu)
                            canvas.save()
                            canvas.translate(sx, sy)
                            canvas.rotate(sh.rot0 + sh.spin * bu)
                            auxRect.set(-sz * 0.5f, -sz * 0.5f, sz * 0.5f, sz * 0.5f)
                            bmpPaint.alpha = (op * 255).toInt()
                            canvas.drawBitmap(shardBmp, null, auxRect, bmpPaint)
                            bmpPaint.alpha = 255
                            canvas.restore()
                        }
                    }
                }
                for (i in BAUBLE_SPARKS.indices) {
                    val gk = BAUBLE_SPARKS[i]
                    val sx = swellCx + gk.dx * unit * be
                    val sy = swellCy + gk.dy * unit * be + gk.grav * unit * bu * bu
                    val op = smoothstep((bu / 0.10f).coerceIn(0f, 1f)) * (1f - smoothstep(((bu - gk.fadeAt) / (1f - gk.fadeAt)).coerceIn(0f, 1f)))
                    if (op > 0.01f) {
                        val sz = gk.size * unit * (1f - 0.35f * bu)
                        if (gk.star) {
                            drawGoldStar(canvas, sx, sy, sz, op, gk.color)
                        } else {
                            fillPaint.color = (gk.color and 0x00FFFFFF) or (((op * 255).toInt().coerceIn(0, 255)) shl 24)
                            canvas.drawCircle(sx, sy, sz * 0.5f, fillPaint)
                        }
                    }
                }
            }
        }
    }

    // ==================== Shared Vector Helpers ====================

    private fun applyCamera(canvas: Canvas, width: Float, cx: Float, cy: Float, rx: Float, ry: Float) {
        camera.save()
        camera.setLocation(0f, 0f, -12f * (width / 450f).coerceAtLeast(1f))
        camera.rotateX(rx)
        camera.rotateY(ry)
        camera.getMatrix(camMatrix)
        camera.restore()
        camMatrix.preTranslate(-cx, -cy)
        camMatrix.postTranslate(cx, cy)
        canvas.concat(camMatrix)
    }

    private fun drawSnowflake(canvas: Canvas, cx: Float, cy: Float, r: Float, alpha: Float) {
        if (alpha < 0.01f || r < 1f) return
        strokePaint.strokeWidth = (r * 0.16f).coerceAtLeast(1.2f)
        strokePaint.color = Color.argb((alpha.coerceIn(0f, 1f) * 245).toInt(), 255, 255, 255)
        for (a in 0 until 3) {
            val rad = a * (PI / 3.0)
            val dx = (cos(rad) * r).toFloat()
            val dy = (sin(rad) * r).toFloat()
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, strokePaint)
        }
        fillPaint.color = Color.argb((alpha.coerceIn(0f, 1f) * 230).toInt(), 224, 242, 254)
        canvas.drawCircle(cx, cy, r * 0.22f, fillPaint)
    }

    private fun drawGoldStar(canvas: Canvas, cx: Float, cy: Float, r: Float, alpha: Float, rgb: Int) {
        if (alpha < 0.01f || r < 1f) return
        val inner = r * 0.28f
        starPath.rewind()
        starPath.moveTo(cx, cy - r)
        starPath.lineTo(cx + inner, cy - inner)
        starPath.lineTo(cx + r, cy)
        starPath.lineTo(cx + inner, cy + inner)
        starPath.lineTo(cx, cy + r)
        starPath.lineTo(cx - inner, cy + inner)
        starPath.lineTo(cx - r, cy)
        starPath.lineTo(cx - inner, cy - inner)
        starPath.close()
        fillPaint.color = (rgb and 0x00FFFFFF) or (((alpha.coerceIn(0f, 1f) * 255).toInt()) shl 24)
        canvas.drawPath(starPath, fillPaint)
    }

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
    private fun smoothstep(v: Float): Float { val c = v.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
    private fun easeOutCubic(v: Float): Float { val u = 1f - v.coerceIn(0f, 1f); return 1f - u * u * u }
    private fun easeInCubic(v: Float): Float { val c = v.coerceIn(0f, 1f); return c * c * c }
    private fun easeOutBack(v: Float, s: Float): Float {
        val u = v.coerceIn(0f, 1f) - 1f
        return 1f + (s + 1f) * u * u * u + s * u * u
    }

    private class InnerFlake(val nx: Float, val ny: Float, val size: Float, val alpha: Float)
    private class BurstSpec(
        val kind: Int, val startT: Float, val endT: Float,
        val x0: Float, val y0: Float, val x1: Float, val y1: Float,
        val rot: Float, val scale: Float, val arc: Float,
    )
    private class ShardSpec(
        val dx: Float, val dy: Float, val grav: Float,
        val size: Float, val rot0: Float, val spin: Float, val fadeAt: Float,
    )
    private class SparkSpec(
        val dx: Float, val dy: Float, val grav: Float,
        val size: Float, val color: Int, val star: Boolean, val fadeAt: Float,
    )

    private class Sprites(
        val snowglobeBase: Bitmap?,
        val baubleGlass: Bitmap?,
        val baubleCap: Bitmap?,
        val baubleShard: Bitmap?,
    )

    companion object {
        const val SNOWGLOBE_DIM = 0.40f
        const val SNOW_STAGE = 0.43f
        const val BAUBLE_DIM = 0.34f
        const val BAUBLE_POP = 0.50f

        @Volatile private var cachedSprites: Sprites? = null

        private fun sprites(context: Context): Sprites = cachedSprites ?: synchronized(this) {
            cachedSprites ?: Sprites(
                snowglobeBase = decode(context, R.drawable.anim_snowglobe_base),
                baubleGlass = decode(context, R.drawable.anim_bauble_glass),
                baubleCap = decode(context, R.drawable.anim_bauble_cap),
                baubleShard = decode(context, R.drawable.anim_bauble_shard),
            ).also { cachedSprites = it }
        }

        private fun decode(context: Context, resId: Int): Bitmap? = try {
            BitmapFactory.decodeResource(context.resources, resId)
        } catch (_: Exception) { null }

        private val INNER_FLAKES = arrayOf(
            InnerFlake(-0.56f, -0.46f, 11f, 0.94f),
            InnerFlake(0.54f, -0.38f, 9.5f, 0.90f),
            InnerFlake(0.42f, 0.52f, 10.5f, 0.92f),
            InnerFlake(-0.48f, 0.44f, 8.8f, 0.86f),
            InnerFlake(0.04f, -0.68f, 8.2f, 0.85f),
            InnerFlake(-0.72f, 0.04f, 7.6f, 0.82f),
            InnerFlake(0.70f, 0.08f, 8.5f, 0.88f),
            InnerFlake(0.06f, 0.68f, 7.8f, 0.84f),
        )

        private val SNOW_BURST = arrayOf(
            BurstSpec(0, 0.16f, 0.84f, -30f, -20f, -185f, -190f, -180f, 1.35f, 45f),
            BurstSpec(0, 0.18f, 0.86f, 30f, -20f, 185f, -180f, 185f, 1.35f, 45f),
            BurstSpec(0, 0.22f, 0.86f, 0f, -60f, -72f, -275f, 160f, 1.25f, 40f),
            BurstSpec(0, 0.24f, 0.88f, 0f, -60f, 80f, -265f, -160f, 1.25f, 40f),
            BurstSpec(1, 0.39f, 0.89f, -50f, 0f, -195f, 70f, 140f, 1.25f, 30f),
            BurstSpec(1, 0.39f, 0.89f, 50f, 0f, 195f, 65f, -140f, 1.25f, 30f),
            BurstSpec(0, 0.41f, 0.89f, -65f, 60f, -165f, 210f, 120f, 1.15f, 20f),
            BurstSpec(0, 0.41f, 0.89f, 65f, 60f, 170f, 205f, -120f, 1.15f, 20f),
            BurstSpec(2, 0.20f, 0.82f, -20f, 0f, -135f, -95f, 0f, 1.45f, 35f),
            BurstSpec(3, 0.30f, 0.85f, 20f, 20f, 138f, -90f, 0f, 1.35f, 35f),
            BurstSpec(1, 0.42f, 0.88f, -18f, -35f, -125f, -210f, 120f, 1.10f, 35f),
            BurstSpec(1, 0.42f, 0.88f, 18f, -35f, 130f, -200f, -120f, 1.10f, 35f),
        )

        private val BAUBLE_SHARDS = arrayOf(
            ShardSpec(-215f, -195f, 70f, 44f, 18f, -240f, 0.44f),
            ShardSpec(225f, -180f, 75f, 42f, -22f, 250f, 0.44f),
            ShardSpec(-255f, -35f, 85f, 38f, 42f, -210f, 0.40f),
            ShardSpec(260f, -25f, 85f, 40f, -36f, 230f, 0.42f),
            ShardSpec(-185f, 175f, 110f, 42f, 12f, -260f, 0.45f),
            ShardSpec(195f, 165f, 110f, 38f, -15f, 220f, 0.45f),
            ShardSpec(-95f, -275f, 65f, 36f, 65f, 195f, 0.40f),
            ShardSpec(105f, -265f, 65f, 36f, -58f, -190f, 0.40f),
            ShardSpec(-65f, 255f, 120f, 34f, 28f, 180f, 0.42f),
            ShardSpec(75f, 245f, 120f, 34f, -30f, -185f, 0.42f),
            ShardSpec(-145f, -110f, 55f, 28f, 80f, -310f, 0.36f),
            ShardSpec(155f, -100f, 55f, 28f, -75f, 300f, 0.36f),
            ShardSpec(-130f, 90f, 90f, 30f, 105f, 240f, 0.38f),
            ShardSpec(140f, 85f, 90f, 30f, -95f, -250f, 0.38f),
        )

        private val BAUBLE_SPARKS = arrayOf(
            SparkSpec(-190f, -240f, 35f, 16f, 0xFFFEF08A.toInt(), true, 0.45f),
            SparkSpec(195f, -230f, 35f, 16f, 0xFFFFFFFF.toInt(), true, 0.45f),
            SparkSpec(-265f, -105f, 45f, 15f, 0xFFFDE047.toInt(), true, 0.42f),
            SparkSpec(270f, -95f, 45f, 15f, 0xFFFEF08A.toInt(), true, 0.42f),
            SparkSpec(-235f, 115f, 65f, 14f, 0xFFFB7185.toInt(), true, 0.40f),
            SparkSpec(240f, 120f, 65f, 14f, 0xFF34D399.toInt(), true, 0.40f),
            SparkSpec(-110f, 275f, 80f, 15f, 0xFFFDE047.toInt(), true, 0.44f),
            SparkSpec(115f, 270f, 80f, 15f, 0xFFFFFFFF.toInt(), true, 0.44f),
            SparkSpec(0f, -310f, 25f, 17f, 0xFFFEF08A.toInt(), true, 0.46f),
            SparkSpec(-150f, -165f, 40f, 10f, 0xFFF59E0B.toInt(), false, 0.38f),
            SparkSpec(155f, -155f, 40f, 10f, 0xFF10B981.toInt(), false, 0.38f),
            SparkSpec(-205f, 25f, 55f, 11f, 0xFFEF4444.toInt(), false, 0.40f),
            SparkSpec(210f, 30f, 55f, 11f, 0xFFFDE047.toInt(), false, 0.40f),
            SparkSpec(-125f, 185f, 70f, 10f, 0xFF7DD3FC.toInt(), false, 0.38f),
            SparkSpec(135f, 180f, 70f, 10f, 0xFFFEF08A.toInt(), false, 0.38f),
            SparkSpec(-60f, -210f, 30f, 9f, 0xFFFFFFFF.toInt(), false, 0.36f),
            SparkSpec(65f, -205f, 30f, 9f, 0xFFFB7185.toInt(), false, 0.36f),
            SparkSpec(-85f, 120f, 60f, 9f, 0xFF34D399.toInt(), false, 0.35f),
            SparkSpec(90f, 115f, 60f, 9f, 0xFFF59E0B.toInt(), false, 0.35f),
            SparkSpec(0f, 225f, 75f, 10f, 0xFFFEF08A.toInt(), false, 0.40f),
        )
    }
}
