package com.oneuiclone.home.motion

import kotlin.math.abs
import kotlin.math.exp

/**
 * One launch's clock, shared by Home's card, the live wallpaper's copy of it and Home itself (0.399). [at] is set from
 * a binder thread the moment Android says the app is about to show ([com.oneuiclone.home.model.ArrivalSignal]).
 * [logoStays]: the app is probably starting cold, so the card's logo waits for the splash screen's own. [windowPace] and
 * [ownPace]: Developer options' Transition and Animator duration scale, which Android's window and Launchii's animators
 * follow (0: that animation is off, so it's over at once).
 */
class AppArrival(@Volatile var startAt: Long, @Volatile var logoStays: Boolean, val windowPace: Float = 1f, val ownPace: Float = 1f) {
    /** Uptime Android's window starts to show, or 0 until that's known. */
    @Volatile var at = 0L
    /** [startAt] has been moved to the first frame drawn. */
    var started = false

    fun since(now: Long): Float = paced(now - startAt, ownPace)
    /** Ms since the app started to show; negative before it does. */
    fun arrivedFor(now: Long): Float = at.let { if (it == 0L || now < it) -1f else paced(now - it, windowPace) }
    private fun paced(ms: Long, pace: Float) = if (pace <= 0f) OVER else (ms / pace).coerceIn(0f, OVER)

    private companion object { const val OVER = 60_000f }
}

/**
 * Floating Sheet Met (0.399): an opening built around the moment the app arrives. Android always opens an app the same
 * way (wallpaper_close_enter: a centred window from 70 % of the screen to all of it over 275 ms, fading in over 133 ms;
 * measured on the user's Pixel in 11 opens, within 1 %). So the sheet rises to a size that window passes through, waits
 * there however long the app takes, and once told the app is showing it follows the window's own curve.
 */
object SheetMotion {
    const val RISE_MS = 165f
    private const val HURRY_MS = 80f
    const val WINDOW_FROM = 0.7f
    const val WINDOW_MS = 275f
    const val WINDOW_FADE_MS = 133f
    /** The sheet's corners while it floats. */
    const val CORNER_DP = 34f
    /** Smallest and largest share of the screen while floating: always between Android's start (0.7) and full. */
    const val FLOAT_FROM = 0.765f
    const val FLOAT_TO = 0.79f

    class Pose {
        /** 0 at the icon, 1 centred with the window's proportions. */
        var rise = 0f
        /** Share of the screen's width and height at the end of [rise]. */
        var scale = FLOAT_FROM
        /** 0 the icon's own corners, 1 [CORNER_DP]. */
        var corner = 0f
        /** Multiplies the corner radius: Android's window has square corners. */
        var round = 1f
        var logo = 1f
        var shadow = 0f
        /** How far everything behind the sheet has moved back, blurred and dimmed. */
        var behind = 0f
    }

    /** The sheet [t] ms after the tap and [tau] ms after the app started to show (negative: not yet). */
    fun pose(out: Pose, t: Float, tau: Float, logoStays: Boolean): Pose {
        val here = tau >= 0f
        // an app that beats the sheet: the rest of the rise hurries, so the two are one rectangle before it's solid
        out.rise = if (here) rise(t - tau).let { r -> maxOf(rise(t), r + (1f - r) * smooth(tau / HURRY_MS)) } else rise(t)
        val floated = floating(if (here) t - tau else t)
        out.scale = if (here) maxOf(floated, windowScale(tau)) else floated
        out.corner = smooth(t / 140f)
        // square before the window is solid enough for its corners to show past round ones
        out.round = if (here) 1f - smooth(tau / 50f) else 1f
        out.logo = if (here && !logoStays) 1f - smooth(tau / 80f) else 1f
        out.shadow = smooth((out.rise - 0.2f) / 0.6f) * if (here) 1f - smooth(tau / 170f) else 1f
        out.behind = smooth(t / 170f)
        return out
    }

    fun rise(t: Float): Float = bezier(0.22f, 0f, 0.18f, 1f, t / RISE_MS)

    /** When [rise] reaches [v] (a tap on an icon whose card is still shrinking back picks it up from there). */
    fun riseTime(v: Float): Float {
        var lo = 0f; var hi = RISE_MS
        repeat(20) { val m = (lo + hi) / 2f; if (rise(m) < v) lo = m else hi = m }
        return hi
    }

    /** Never quite still, so a slow app doesn't look stuck. */
    private fun floating(t: Float) = FLOAT_FROM + (FLOAT_TO - FLOAT_FROM) * (1f - exp(-maxOf(0f, t - 60f) / 160f))

    /** Android's window, [tau] ms after it starts to show. */
    fun windowScale(tau: Float): Float = WINDOW_FROM + (1f - WINDOW_FROM) * windowCurve(tau / WINDOW_MS)
    fun windowAlpha(tau: Float): Float = (tau / WINDOW_FADE_MS).coerceIn(0f, 1f)
    /** linear_out_slow_in. */
    fun windowCurve(p: Float): Float = bezier(0f, 0f, 0.2f, 1f, p)

    fun smooth(v: Float): Float { val c = v.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

    /** A cubic-bezier easing without android.view, so the timing can be tested and drawn on any thread. */
    fun bezier(x1: Float, y1: Float, x2: Float, y2: Float, p: Float): Float {
        if (p <= 0f) return 0f
        if (p >= 1f) return 1f
        fun at(a: Float, b: Float, s: Float) = 3f * a * s * (1f - s) * (1f - s) + 3f * b * s * s * (1f - s) + s * s * s
        var lo = 0f; var hi = 1f; var s = p
        repeat(24) {
            val x = at(x1, x2, s)
            if (abs(x - p) < 1e-5f) return at(y1, y2, s)
            if (x < p) lo = s else hi = s
            s = (lo + hi) / 2f
        }
        return at(y1, y2, s)
    }
}
