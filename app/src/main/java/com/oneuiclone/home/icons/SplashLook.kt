package com.oneuiclone.home.icons

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * What an app's splash screen looks like, so the card open can end on it. Android 12+ fills the starting
 * window with the theme's windowSplashScreenBackground, or failing that the window background's dominant colour
 * (WM Shell SplashscreenContentDrawer), and draws windowSplashScreenAnimatedIcon (with optional
 * windowSplashScreenIconBackgroundColor) or the launcher icon in a 160 dp circle in the middle.
 */
class SplashLook(private val context: Context) {
    /**
     * [color] is the splash background (opaque). A [translucent] activity never covers Home (and shows no splash),
     * so it gets no card. [iconBackground] is Android 12+'s optional circular backing disc behind the splash icon;
     * [animatedIconRes] is the activity theme's windowSplashScreenAnimatedIcon resource id (0 when unset).
     * [source] says where the colour came from (for the animation log).
     */
    class Look(
        val color: Int,
        val translucent: Boolean,
        val source: String,
        val iconBackground: Int? = null,
        val animatedIconRes: Int = 0,
    )

    /**
     * The splash icon to draw on the card: [drawable] (from windowSplashScreenAnimatedIcon when declared, else the
     * launcher icon), optional circular [iconBackground] behind it, and [scale] relative to the 160 dp circle
     * (> 1 for padded Android 12+ 288 dp / 240 dp splash vectors so the visible logo matches the starting window 1:1).
     * [animatedOnScreen]: the splash's own icon is an animation, and this is the launcher icon in its place (it often
     * starts from nothing: Drive's). [plain]: Android draws only the launcher icon's foreground, at this size relative to 160 dp ([plainScale]); 0: all of it.
     */
    class SplashIcon(val drawable: Drawable, val iconBackground: Int?, val scale: Float, val fromTheme: Boolean, val plain: Float = 0f,
                     val animatedOnScreen: Boolean = false)

    private val looks = ConcurrentHashMap<String, Look>()
    private val iconMetrics = ConcurrentHashMap<String, IconMetrics>()
    private val plainScales = ConcurrentHashMap<String, Float>()

    private class IconMetrics(val scale: Float, val avgLum: Float, val avgSat: Float)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "splash-look").apply { priority = Thread.MIN_PRIORITY } }
    /** [loadIcon]'s own thread: a tapped app's icon never waits behind a [prefetch] of every app's look. */
    private val iconWorker = Executors.newSingleThreadExecutor { Thread(it, "splash-icon").apply { priority = Thread.NORM_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var dead = false

    /**
     * Forgets the looks of [pkg]'s activities (null: every app's), e.g. after it's updated or replaced; they're worked
     * out again on the next [look] or [prefetch].
     */
    fun invalidate(pkg: String?) {
        if (pkg == null) { looks.clear(); iconMetrics.clear(); plainScales.clear(); return }
        val prefix = "$pkg/"
        looks.keys.removeIf { it.startsWith(prefix) }
        iconMetrics.keys.removeIf { it.startsWith(prefix) }
        plainScales.keys.removeIf { it.startsWith(prefix) }
    }

    /** The launcher is going away (its activity destroyed): both threads stop and no icon posts back. Idempotent. */
    fun shutdown() {
        dead = true
        worker.shutdownNow()
        iconWorker.shutdownNow()
        main.removeCallbacksAndMessages(null)
    }

    private fun night() = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private fun key(info: LauncherActivityInfo) = info.componentName.flattenToShortString() + if (night()) "/night" else "/day"

    /** Cached per activity and light/dark; [prefetch] fills the cache ahead of taps. */
    fun look(info: LauncherActivityInfo): Look = looks.getOrPut(key(info)) { resolve(info) }

    fun isCached(info: LauncherActivityInfo) = looks.containsKey(key(info))

    /**
     * The background of the app's ordinary screens, for a Zoom In from one of its widgets: a widget opens a screen
     * inside the app (a contact, a forecast), which starts on the app theme's window background, not on the
     * launcher activity's splash colour (often a brand colour). Never [Look.translucent]: where a widget's click
     * goes isn't known.
     */
    fun surfaceLook(info: LauncherActivityInfo): Look = looks.getOrPut(key(info) + "/surface") { resolveSurface(info) }

    private fun resolveSurface(info: LauncherActivityInfo): Look {
        PACKAGE_OVERRIDES[info.activityInfo.packageName]?.let { return Look(it, false, "package surface override") }
        val fallback = if (night()) Color.BLACK else Color.WHITE
        return try {
            val ai = info.activityInfo
            val pkg = context.createPackageContext(ai.packageName, Context.CONTEXT_RESTRICTED)
            val theme = pkg.resources.newTheme()
            val themeRes = ai.applicationInfo.theme.takeIf { it != 0 } ?: ai.themeResource.takeIf { it != 0 }
                ?: android.R.style.Theme_DeviceDefault_DayNight
            theme.applyStyle(themeRes, true)
            val themeName = try { pkg.resources.getResourceEntryName(themeRes) } catch (_: Exception) { "#" + Integer.toHexString(themeRes) }
            val bg = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).let {
                val d = try { it.getDrawable(0) } catch (_: Exception) { null }; it.recycle(); d
            }
            bg?.let { dominant(it) }?.let { return Look(it, false, "app window background of $themeName (${bg.javaClass.simpleName})") }
            val cb = theme.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground)).let {
                val c = it.getColor(0, Color.TRANSPARENT); it.recycle(); c
            }
            if (Color.alpha(cb) == 255) return Look(cb, false, "app colorBackground of $themeName")
            val light = theme.obtainStyledAttributes(intArrayOf(android.R.attr.isLightTheme)).let {
                val b = it.getBoolean(0, !night()); it.recycle(); b
            }
            if (!light) Look(DARK_SURFACE, false, "dark app theme $themeName")
            else Look(fallback, false, "default, app theme $themeName has no usable background")
        } catch (e: Exception) {
            Look(fallback, false, "default, theme unreadable: $e")
        }
    }

    fun prefetch(infos: List<LauncherActivityInfo>) {
        val todo = infos.filter { !isCached(it) }
        if (todo.isEmpty() || dead) return
        worker.execute { for (i in todo) { if (dead) break; try { look(i) } catch (_: Exception) {} } }
    }

    /**
     * The app's splash icon, loaded off the main thread: prefers the activity theme's windowSplashScreenAnimatedIcon
     * (with its optional windowSplashScreenIconBackgroundColor and Android 12+ 288/240 dp canvas padding detected so
     * the visible logo lands 1:1 on the starting window), falling back to the launcher icon when unset or when the
     * theme icon would be nearly invisible against [cardColor]. [still]: for a card that keeps its logo up, an animated
     * theme icon is left to the splash screen.
     */
    fun loadSplashIcon(info: LauncherActivityInfo, cardColor: Int? = null, still: Boolean = false, done: (SplashIcon) -> Unit) {
        if (dead) return
        iconWorker.execute {
            val l = look(info)
            val bgCol = cardColor ?: l.color
            val own = if (l.animatedIconRes != 0) loadThemeSplashDrawable(info, l.animatedIconRes) else null
            val moving = still && own is android.graphics.drawable.Animatable
            val themeDrawable = own.takeIf { !moving }
            val icon = if (themeDrawable != null) {
                val m = if (themeDrawable is AdaptiveIconDrawable) null
                    else iconMetrics.getOrPut(key(info)) { analyzeSplashDrawable(themeDrawable, l.iconBackground != null) }
                val cardLum = Color.luminance(bgCol)
                val invisible = m != null && l.iconBackground == null && isLowContrast(cardLum, m.avgLum, m.avgSat)
                if (invisible) {
                    val fallback = try { info.getIcon(android.util.DisplayMetrics.DENSITY_XXXHIGH) } catch (_: Exception) { null }
                    if (fallback != null) SplashIcon(fallback, null, 1f, fromTheme = false)
                    else SplashIcon(themeDrawable, l.iconBackground, m?.scale ?: 1f, fromTheme = true)
                } else {
                    SplashIcon(themeDrawable, l.iconBackground, m?.scale ?: 1f, fromTheme = true)
                }
            } else {
                val d = try { info.getIcon(android.util.DisplayMetrics.DENSITY_XXXHIGH) } catch (_: Exception) { null } ?: return@execute
                SplashIcon(d, l.iconBackground, 1f, fromTheme = false,
                    plain = if (d is AdaptiveIconDrawable && l.iconBackground == null) plainScales.getOrPut(key(info)) { plainScale(d, l.color) } else 0f,
                    animatedOnScreen = moving)
            }
            if (!dead) main.post { if (!dead) done(icon) }
        }
    }

    /**
     * Android's own rule for a launcher icon on the splash screen (SplashscreenContentDrawer.processAdaptiveIcon): on a
     * plain plate close to the splash colour, or a grey plate whose symbol stands out from it, only the foreground is
     * drawn, a fifth larger when it fills less than 4/9 of its layer. 0 when the whole icon is drawn.
     */
    private fun plainScale(d: AdaptiveIconDrawable, splash: Int): Float = try {
        val fg = d.foreground
        val plate = d.background?.let { pixels(it) }
        val first = plate?.get(0) ?: 0
        val even = plate != null && plate.all { p ->
            kotlin.math.abs(Color.red(p) - Color.red(first)) <= 2 && kotlin.math.abs(Color.green(p) - Color.green(first)) <= 2 &&
                kotlin.math.abs(Color.blue(p) - Color.blue(first)) <= 2 && Color.alpha(p) == 255
        }
        if (fg == null || !even) 0f
        else {
            val ink = pixels(fg).filter { Color.alpha(it) == 255 }
            val grey = Color.red(first) == Color.green(first) && Color.green(first) == Color.blue(first)
            val main = ink.groupingBy { it and 0xF0F0F0 }.eachCount().maxByOrNull { it.value }?.key
                ?.let { k -> ink.first { it and 0xF0F0F0 == k } } ?: Color.BLACK
            if (similar(splash, first) || (grey && !similar(splash, main)))
                if (ink.size / (SAMPLE * SAMPLE).toFloat() < 4f / 9f) 192f / 160f else 1f
            else 0f
        }
    } catch (_: Exception) { 0f }

    private fun pixels(d: Drawable): IntArray {
        val bmp = Bitmap.createBitmap(SAMPLE, SAMPLE, Bitmap.Config.ARGB_8888)
        val was = d.copyBounds()
        d.setBounds(0, 0, SAMPLE, SAMPLE)
        d.draw(Canvas(bmp))
        d.bounds = was
        return IntArray(SAMPLE * SAMPLE).also { bmp.getPixels(it, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE); bmp.recycle() }
    }

    /** SplashscreenContentDrawer.isRgbSimilarInHsv. */
    private fun similar(a: Int, b: Int): Boolean {
        if (a == b) return true
        val la = Color.luminance(a) + 0.05f; val lb = Color.luminance(b) + 0.05f
        if (maxOf(la, lb) / minOf(la, lb) < 2f) return true
        val x = FloatArray(3); val y = FloatArray(3)
        Color.colorToHSV(a, x); Color.colorToHSV(b, y)
        val turn = kotlin.math.abs(x[0] - y[0]).let { minOf(it, 360f - it) } / 180f
        val ds = x[1] - y[1]; val dv = x[2] - y[2]
        return kotlin.math.sqrt((turn * turn + ds * ds + dv * dv) / 3f) < 0.1f
    }

    private fun isLowContrast(cardLum: Float, iconLum: Float, iconSat: Float): Boolean {
        if (iconSat > 0.25f) return false
        val diff = kotlin.math.abs(cardLum - iconLum)
        return (cardLum > 0.72f && iconLum > 0.72f && diff < 0.22f) ||
            (cardLum < 0.14f && iconLum < 0.18f && diff < 0.14f)
    }

    private fun loadThemeSplashDrawable(info: LauncherActivityInfo, resId: Int): Drawable? = try {
        val ai = info.activityInfo
        val pkg = context.createPackageContext(ai.packageName, Context.CONTEXT_RESTRICTED)
        val theme = pkg.resources.newTheme()
        val themeRes = ai.themeResource.takeIf { it != 0 } ?: ai.applicationInfo.theme.takeIf { it != 0 }
            ?: android.R.style.Theme_DeviceDefault_DayNight
        theme.applyStyle(themeRes, true)
        pkg.resources.getDrawable(resId, theme)
    } catch (_: Exception) { null }

    /**
     * Samples a non-adaptive windowSplashScreenAnimatedIcon on a tiny 48×48 bitmap to determine:
     *  - Android 12+ 288/240 dp canvas padding scale (so the visible logo lands 1:1 on the starting window),
     *  - average ink luminance & saturation (to catch pale white-on-white or dark-on-dark splash icons).
     */
    private fun analyzeSplashDrawable(d: Drawable, hasIconBg: Boolean): IconMetrics = try {
        val n = 48
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, n, n)
        d.draw(c)
        val px = IntArray(n * n)
        bmp.getPixels(px, 0, n, 0, 0, n, n)
        bmp.recycle()
        var minX = n; var minY = n; var maxX = -1; var maxY = -1
        var lumSum = 0.0; var satSum = 0.0; var inkCount = 0
        val hsv = FloatArray(3)
        for (y in 0 until n) {
            val row = y * n
            for (x in 0 until n) {
                val col = px[row + x]
                if ((col ushr 24) >= 24) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                    lumSum += Color.luminance(col)
                    Color.colorToHSV(col, hsv)
                    satSum += hsv[1]
                    inkCount++
                }
            }
        }
        val scale = if (maxX < minX) 1f else {
            val span = maxOf(maxX - minX + 1, maxY - minY + 1) / n.toFloat()
            if (span <= 0.72f) (if (hasIconBg) 240f / 160f else 288f / 160f) else 1f
        }
        val avgLum = if (inkCount > 0) (lumSum / inkCount).toFloat() else 0.5f
        val avgSat = if (inkCount > 0) (satSum / inkCount).toFloat() else 0.5f
        IconMetrics(scale, avgLum, avgSat)
    } catch (_: Exception) { IconMetrics(1f, 0.5f, 0.5f) }

    private fun resolve(info: LauncherActivityInfo): Look {
        val fallback = if (night()) Color.BLACK else Color.WHITE
        return try {
            val ai = info.activityInfo
            val pkg = context.createPackageContext(ai.packageName, Context.CONTEXT_RESTRICTED)
            val theme = pkg.resources.newTheme()
            val themeRes = ai.themeResource.takeIf { it != 0 } ?: ai.applicationInfo.theme.takeIf { it != 0 }
                ?: android.R.style.Theme_DeviceDefault_DayNight
            theme.applyStyle(themeRes, true)
            fun flag(attr: Int, default: Boolean = false) = theme.obtainStyledAttributes(intArrayOf(attr)).let { val b = it.getBoolean(0, default); it.recycle(); b }
            val translucent = flag(android.R.attr.windowIsTranslucent) || flag(android.R.attr.windowIsFloating)
            val splash = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowSplashScreenBackground)).let {
                val c = it.getColor(0, Color.TRANSPARENT); it.recycle(); c
            }
            val iconBg = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowSplashScreenIconBackgroundColor)).let {
                val c = it.getColor(0, Color.TRANSPARENT); it.recycle(); c.takeIf { Color.alpha(it) != 0 }
            }
            val animIconRes = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowSplashScreenAnimatedIcon)).let {
                val id = it.getResourceId(0, 0); it.recycle(); id
            }
            val themeName = try { pkg.resources.getResourceEntryName(themeRes) } catch (_: Exception) { "#" + Integer.toHexString(themeRes) }

            var resolvedColor: Int
            var resolvedSource: String
            val overrideColor = PACKAGE_OVERRIDES[ai.packageName]
            if (overrideColor != null) {
                resolvedColor = overrideColor
                resolvedSource = "package override for ${ai.packageName}"
            } else if (Color.alpha(splash) != 0) {
                resolvedColor = splash or 0xFF000000.toInt()
                resolvedSource = "splash background of $themeName"
            } else {
                val bg = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).let {
                    val d = try { it.getDrawable(0) } catch (_: Exception) { null }; it.recycle(); d
                }
                val dom = bg?.let { dominant(it) }
                if (dom != null) {
                    resolvedColor = dom
                    resolvedSource = "window background of $themeName (${bg.javaClass.simpleName})"
                } else {
                    val cb = theme.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground)).let {
                        val c = it.getColor(0, Color.TRANSPARENT); it.recycle(); c
                    }
                    if (Color.alpha(cb) == 255) {
                        resolvedColor = cb
                        resolvedSource = "colorBackground of $themeName"
                    } else if (!flag(android.R.attr.isLightTheme, !night())) {
                        resolvedColor = DARK_SURFACE
                        resolvedSource = "dark theme $themeName"
                    } else {
                        resolvedColor = fallback
                        resolvedSource = "default, $themeName has no usable background"
                    }
                }
            }

            // Catch dark-UI apps whose activity theme defaults to white in Light Mode while declaring a pale white/grey
            // monochrome splash icon (e.g. Waze's pale ghost on white) or an explicitly dark application theme.
            if (!translucent && Color.luminance(resolvedColor) > 0.78f) {
                val appDark = if (Color.alpha(splash) == 0) darkAppThemeColor(pkg, ai.applicationInfo.theme, themeRes) else null
                if (appDark != null) {
                    resolvedColor = appDark
                    resolvedSource = "dark app theme override (over $resolvedSource)"
                } else if (animIconRes != 0 && iconBg == null) {
                    val d = try { pkg.resources.getDrawable(animIconRes, theme) } catch (_: Exception) { null }
                    if (d != null && d !is AdaptiveIconDrawable) {
                        val m = iconMetrics.getOrPut(key(info)) { analyzeSplashDrawable(d, false) }
                        if (m.avgLum > 0.72f && m.avgSat < 0.22f) {
                            resolvedColor = DARK_SURFACE
                            resolvedSource = "dark surface for pale splash logo (over $resolvedSource)"
                        }
                    }
                }
            }
            Look(resolvedColor, translucent, resolvedSource, iconBg, animIconRes)
        } catch (e: Exception) {
            Look(fallback, false, "default, theme unreadable: $e")
        }
    }

    /** Returns an app's explicit dark background color if its application theme is dark while its launcher splash was light. */
    private fun darkAppThemeColor(pkg: Context, appThemeRes: Int, actThemeRes: Int): Int? {
        if (appThemeRes == 0 || appThemeRes == actThemeRes) return null
        return try {
            val t = pkg.resources.newTheme()
            t.applyStyle(appThemeRes, true)
            val isLight = t.obtainStyledAttributes(intArrayOf(android.R.attr.isLightTheme)).let {
                val b = it.getBoolean(0, true); it.recycle(); b
            }
            val cb = t.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground)).let {
                val c = it.getColor(0, Color.TRANSPARENT); it.recycle(); c
            }
            if (Color.alpha(cb) == 255 && Color.luminance(cb) < 0.18f) return cb
            if (!isLight) return DARK_SURFACE
            null
        } catch (_: Exception) { null }
    }

    /** A plain colour, or the most common colour of the drawable drawn small (a translucent background counts as none). */
    private fun dominant(d: Drawable): Int? {
        if (d is ColorDrawable) return d.color.takeIf { Color.alpha(it) == 255 }
        val n = 24
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, n, n)
        d.draw(Canvas(bmp))
        val px = IntArray(n * n)
        bmp.getPixels(px, 0, n, 0, 0, n, n)
        bmp.recycle()
        val buckets = HashMap<Int, IntArray>()                        // 4 bits per channel → count, r, g, b sums
        for (c in px) {
            if (Color.alpha(c) < 250) continue
            val b = (Color.red(c) shr 4 shl 8) or (Color.green(c) shr 4 shl 4) or (Color.blue(c) shr 4)
            val s = buckets.getOrPut(b) { IntArray(4) }
            s[0]++; s[1] += Color.red(c); s[2] += Color.green(c); s[3] += Color.blue(c)
        }
        val top = buckets.values.maxByOrNull { it[0] } ?: return null
        if (top[0] < px.size / 4) return null
        return Color.rgb(top[1] / top[0], top[2] / top[0], top[3] / top[0])
    }

    companion object {
        /** Side of the picture [plainScale] looks at, as Android's. */
        private const val SAMPLE = 40
        /** Rich neutral dark slate for always-dark apps or pale white monochrome splash icons in Light Mode. */
        const val DARK_SURFACE = 0xFF161B24.toInt()
        /** Apps whose runtime UI is dark even when their Light Mode manifest theme reports white (e.g. Waze night map). */
        private val PACKAGE_OVERRIDES = mapOf(
            "com.waze" to 0xFF1C2331.toInt(),
        )
    }
}
