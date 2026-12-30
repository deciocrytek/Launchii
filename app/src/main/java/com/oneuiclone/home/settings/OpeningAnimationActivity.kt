package com.oneuiclone.home.settings

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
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
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.oneuiclone.home.icons.SplashLook
import com.oneuiclone.home.motion.Easing
import com.oneuiclone.home.motion.SheetMotion
import com.oneuiclone.home.ui.FestiveOpenArt
import com.oneuiclone.home.ui.Fonts
import com.oneuiclone.home.ui.LaunchCard
import com.oneuiclone.home.ui.LiveWallpaper
import com.oneuiclone.home.ui.OpenEffectPainter
import com.oneuiclone.home.ui.WallpaperLayer
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Settings › Animations (0.263; App opening animation, 0.262, design opinion 7): your own Home in a big preview that keeps opening an app
 * from the dock in the chosen style, and a chip for each of the 8 styles; tapping a chip picks it and plays it. The
 * wallpaper effects are drawn by the same [OpenEffectPainter] as Launchii's live wallpaper, so the preview is the real
 * thing; Home's part (scale and fade) and the app's arrival follow Launcher's open paths.
 */
class OpeningAnimationActivity : OneUiPage() {

    private class Style(val key: String, val name: String, val what: String, val kind: LiveWallpaper.Kind?)

    private val styles = listOf(
        Style(Prefs.OPEN_SMOOTH, "Smooth", "Home sinks back a little and the app fades in. Quick and quiet.", null),
        Style(Prefs.OPEN_ZOOM_IN, "Zoom In", "The icon grows into a card in the app's colour, which becomes the app.", null),
        Style(Prefs.OPEN_GLASS_UNFOLD, "Glass Unfold", "The icon dips like a keycap, then unfolds as a 3D tilting glass card with a sweeping specular glint.", null),
        Style(Prefs.OPEN_MAGNETIC_SHELF, "Magnetic Shelf", "The icon whips upward in an arc while a full-width app sheet sweeps up from the bottom to catch it.", null),
        Style(Prefs.OPEN_POLAROID_FRAME, "Polaroid Frame", "Frames the opening app as a portrait gallery card with corner ticks over blurred wallpaper, then locks edge-to-edge.", null),
        Style(Prefs.OPEN_MERCURY_TETHER, "Mercury Tether", "Pulls away from its grid slot with a thinning liquid bridge that snaps free before springing full screen.", null),
        Style(Prefs.OPEN_FLOATING_SHEET, "Floating Sheet", "Lifts smoothly into a luminous top-lit floating sheet over soft optical bokeh, then seals effortlessly edge-to-edge.", null),
        Style(Prefs.OPEN_FLOATING_SHEET_MET, "Floating Sheet Met", "A sheet that floats until the app arrives, then grows to full screen together with it. Best with Launchii's live wallpaper.", null),
        Style(Prefs.OPEN_ANDROID_ALONE, "Android Alone", "The app starts the moment you tap, and Home moves with Android's own opening. Nothing drawn in front.", null),
        Style(Prefs.OPEN_SNOWGLOBE_BLOOM, "Snowglobe Bloom", "A 3D mahogany-and-brass snowglobe cradles the icon, shakes swirling snow over winter bokeh, then melts edge-to-edge.", null),
        Style(Prefs.OPEN_BAUBLE_BLOOM, "Bauble Bloom", "A gold cord drops a crown cap onto the icon, swings it as a Venetian ruby bauble, and pops it in shards and sparkles.", null),
        Style(Prefs.OPEN_SILK_BLOOM, "Silk Bloom", "Three soft colour lobes from the icon diffuse across frosted wallpaper while the icon glides to the middle.", LiveWallpaper.Kind.SILK_BLOOM),
        Style(Prefs.OPEN_AURA, "Aura", "Your wallpaper blurs and dims while a glow in the app's colours rises to the middle.", LiveWallpaper.Kind.AURA),
        Style(Prefs.OPEN_SHUTTER, "Shutter", "Slats in the app's colour roll down from the icon's row, and the icon slides to the middle.", LiveWallpaper.Kind.SHUTTER),
        Style(Prefs.OPEN_ORBIT, "Orbit", "Lights in the app's colours circle a point that glides to the middle of a darker wallpaper.", LiveWallpaper.Kind.ORBIT),
        Style(Prefs.OPEN_ANTICIPATE, "Anticipate", "Your wallpaper pulls back a touch, then lunges toward you.", LiveWallpaper.Kind.ANTICIPATE),
        Style(Prefs.OPEN_SCAN, "Scan", "Two glowing lines split from the icon and frost the wallpaper between them.", LiveWallpaper.Kind.SCAN),
        Style(Prefs.OPEN_MIST, "Mist", "Soft clouds in white and the app's colours roll in from the edges.", LiveWallpaper.Kind.MIST),
    )

    private val settleStyles = listOf(
        Triple(Prefs.SETTLE_OFF, "Off", "Home appears right away when you unlock."),
        Triple(Prefs.SETTLE_RIPPLE, "Ripple", "Your wallpaper eases in and your apps ripple in from the fingerprint sensor."),
        Triple(Prefs.SETTLE_BLOOM_RISE, "Bloom Rise", "Lower icons burst upward from the fingerprint sensor, then top widgets glide down into place."),
    )

    private lateinit var stylePreview: StylePreview
    private lateinit var player: Player
    private lateinit var settlePlayer: SettlePlayer
    private lateinit var name: TextView
    private lateinit var what: TextView
    private lateinit var note: TextView
    private lateinit var settleName: TextView
    private lateinit var settleSummary: TextView
    /** The Live wallpaper link's state, shown on every resume. */
    private var liveShown: () -> Unit = {}
    private val chips = ArrayList<TextView>()
    private val settleChips = ArrayList<TextView>()
    private val io = Executors.newSingleThreadExecutor()
    private var built = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stylePreview = StylePreview(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        stylePreview.destroy()
        io.shutdownNow()
    }

    override fun build() {
        if (!built) { built = true; layout() }
        liveShown()
        stylePreview.load {
            stylePreview.openScene(StylePreview.Look.of(prefs), 0.5f) { scene -> if (scene != null) prepare(scene) }
        }
        select(prefs.openAnimation, play = false)
        selectSettle(prefs.unlockSettleStyle, play = false)
    }

    /** The app's splash colour and its glow and colours for the effects, off the main thread; then it plays. */
    private fun prepare(scene: StylePreview.OpenScene) {
        io.execute {
            val splash = try {
                val la = getSystemService(LauncherApps::class.java)
                val user = getSystemService(android.os.UserManager::class.java).getUserForSerialNumber(scene.key.userSerial)
                val info = la.resolveActivity(Intent(Intent.ACTION_MAIN).setComponent(scene.key.component), user)
                SplashLook(this).look(info).color
            } catch (_: Exception) { if (night) 0xFF1C1C1C.toInt() else Color.WHITE }
            val glow = try { player.painter.buildGlow(scene.icon) } catch (_: Exception) { null }
            val palette = try { player.painter.buildPalette(scene.icon) } catch (_: Exception) { null }
            val wall = scene.wallpaper.copy(Bitmap.Config.HARDWARE, false) ?: scene.wallpaper
            val lockWall = if (scene.settle.lockWallpaper === scene.wallpaper) wall
                else scene.settle.lockWallpaper.copy(Bitmap.Config.HARDWARE, false) ?: scene.settle.lockWallpaper
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                player.painter.glow = glow
                player.painter.palette = palette
                player.set(scene, wall, splash)
                settlePlayer.set(scene.settle, wall, lockWall)
                select(prefs.openAnimation, play = true)
                selectSettle(prefs.unlockSettleStyle, play = true)
            }
        }
    }

    private fun select(key: String, play: Boolean) {
        val i = styles.indexOfFirst { it.key == key }.coerceAtLeast(0)
        val s = styles[i]
        chips.forEachIndexed { j, c -> styleChip(c, j == i) }
        name.text = s.name
        what.text = s.what
        note.visibility = if (s.kind != null && !LiveWallpaper.isActive(this)) View.VISIBLE else View.GONE
        player.style = s.kind
        player.showSplashLogo = prefs.splashLogo
        player.cardStyle = when (s.key) {
            Prefs.OPEN_ZOOM_IN -> LaunchCard.Style.ZOOM_IN
            Prefs.OPEN_GLASS_UNFOLD -> LaunchCard.Style.GLASS_UNFOLD
            Prefs.OPEN_MAGNETIC_SHELF -> LaunchCard.Style.MAGNETIC_SHELF
            Prefs.OPEN_POLAROID_FRAME -> LaunchCard.Style.POLAROID_FRAME
            Prefs.OPEN_MERCURY_TETHER -> LaunchCard.Style.MERCURY_TETHER
            Prefs.OPEN_FLOATING_SHEET -> LaunchCard.Style.FLOATING_SHEET
            Prefs.OPEN_FLOATING_SHEET_MET -> LaunchCard.Style.FLOATING_SHEET_MET
            Prefs.OPEN_SNOWGLOBE_BLOOM -> LaunchCard.Style.SNOWGLOBE_BLOOM
            Prefs.OPEN_BAUBLE_BLOOM -> LaunchCard.Style.BAUBLE_BLOOM
            else -> null
        }
        player.alone = s.key == Prefs.OPEN_ANDROID_ALONE
        if (play) player.restart()
    }

    private fun layout() {
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12f), 0, dp(12f), dp(24f)) }
        appBar("Animations")
        groupHeader("App opening animation")

        // the preview: as big as fits with the chips still on screen
        val dm = resources.displayMetrics
        val ratio = stylePreview.height / stylePreview.width.toFloat()
        val maxH = dm.heightPixels * 0.56f
        val w = minOf(dm.widthPixels - dp(12f) * 2 - dp(48f) * 2, (maxH / ratio).toInt())
        player = Player(this, dp(26f).toFloat())
        player.setOnClickListener { player.restart() }
        player.contentDescription = "Preview of the app opening animation"
        list.addView(player, LinearLayout.LayoutParams(w, (w * ratio).toInt()).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(4f); bottomMargin = dp(20f)
        })

        name = TextView(this).apply {
            setTextColor(this@OpeningAnimationActivity.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Fonts.ui(this@OpeningAnimationActivity, 650)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        list.addView(name)
        what = TextView(this).apply {
            setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24f), dp(4f), dp(24f), dp(16f))
            minLines = 2
        }
        list.addView(what)
        // the chips: 11 any-wallpaper styles (3 + 2 + 2 + 2 + 2), then 7 live wallpaper styles (3 + 4) so longer names never clip
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8f), 0, dp(8f), 0) }
        val rows = listOf(styles.subList(0, 3), styles.subList(3, 5), styles.subList(5, 7), styles.subList(7, 9), styles.subList(9, 11), styles.subList(11, 14), styles.subList(14, styles.size))
        rows.forEach { rowStyles ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowStyles.forEach { s ->
                val chip = TextView(this).apply {
                    text = s.name
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Fonts.ui(this@OpeningAnimationActivity, 600)
                    isSingleLine = true
                    setPadding(dp(4f), 0, dp(4f), 0)
                    setOnClickListener {
                        prefs.openAnimation = s.key
                        select(s.key, play = true)
                    }
                }
                chips += chip
                row.addView(chip, LinearLayout.LayoutParams(0, dp(44f), 1f).apply { marginStart = dp(4f); marginEnd = dp(4f) })
            }
            grid.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8f) })
        }
        list.addView(grid)
        note = TextView(this).apply {
            text = "Drawn by Launchii's live wallpaper, which is off, so apps open with Zoom In for now. Turn it on in Wallpaper › Live wallpaper."
            setTextColor(primary); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24f), dp(10f), dp(24f), 0)
        }
        list.addView(note, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(20f) })

        // the live wallpaper draws six of the styles: its switch is in Wallpaper, linked here (0.263)
        card {
            val r = linkRow("Live wallpaper", "") {
                startActivity(android.content.Intent(this, WallpaperStyleActivity::class.java).putExtra(EXTRA_HIGHLIGHT, "Live wallpaper"))
            }
            val icon = View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(primarySoft) }
                foreground = GlyphDrawable(Glyphs.IMAGE, primary, dp(22f))
            }
            r.setPadding(dp(18f), r.paddingTop, r.paddingRight, r.paddingBottom)
            r.addView(icon, 0, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginEnd = dp(16f) })
            val summary = (r.getChildAt(1) as LinearLayout).getChildAt(1) as TextView
            liveShown = {
                summary.text = (if (LiveWallpaper.isActive(this)) "On" else "Off") +
                    " · Silk Bloom, Aura, Shutter, Orbit, Anticipate, Scan and Mist are drawn by it. In Wallpaper."
            }
        }
        card {
            toggle("Logo on splash screen", "Keep the app's logo centered while opening. Turn off to fade the logo out before the card fills the screen. Floating Sheet Met always keeps it until the app shows.",
                prefs.splashLogo) {
                prefs.splashLogo = it
                player.showSplashLogo = it
                player.restart()
            }
        }
        card {
            toggle("Haptic feedback on app & widget tap", "Vibrate with long-press intensity when tapping an app or widget.",
                prefs.openAppHaptics) {
                prefs.openAppHaptics = it
                if (it) list.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
        val settleSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        settleSection.addView(TextView(this).apply {
            text = "Settle in on unlock"
            setTextColor(primary); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(this@OpeningAnimationActivity, 600)
            setPadding(dp(24f), dp(8f), dp(24f), dp(8f))
        })
        settlePlayer = SettlePlayer(this, dp(26f).toFloat())
        settlePlayer.setOnClickListener { settlePlayer.restart() }
        settlePlayer.contentDescription = "Preview of the unlock settling animation"
        settleSection.addView(settlePlayer, LinearLayout.LayoutParams(w, (w * ratio).toInt()).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(4f); bottomMargin = dp(20f)
        })
        settleName = TextView(this).apply {
            setTextColor(this@OpeningAnimationActivity.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Fonts.ui(this@OpeningAnimationActivity, 650)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        settleSection.addView(settleName)
        settleSummary = TextView(this).apply {
            setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24f), dp(4f), dp(24f), dp(16f))
            minLines = 2
        }
        settleSection.addView(settleSummary)
        val settleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8f), 0, dp(8f), dp(8f))
        }
        settleStyles.forEach { (key, label, _) ->
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Fonts.ui(this@OpeningAnimationActivity, 600)
                isSingleLine = true
                setPadding(dp(4f), 0, dp(4f), 0)
                setOnClickListener {
                    prefs.unlockSettleStyle = key
                    selectSettle(key, play = true)
                }
            }
            settleChips += chip
            settleRow.addView(chip, LinearLayout.LayoutParams(0, dp(44f), 1f).apply { marginStart = dp(4f); marginEnd = dp(4f) })
        }
        settleSection.addView(settleRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        list.addView(settleSection, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        register("Settle in on unlock", settleSection)

        val scroll = ScrollView(this).apply { setBackgroundColor(bg); addView(list); isVerticalScrollBarEnabled = false; clipToPadding = false }
        val statusScrim = View(this).apply { setBackgroundColor(bg); translationZ = dp(8f).toFloat(); outlineProvider = null }
        val root = FrameLayout(this)
        root.addView(scroll)
        root.addView(statusScrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            scroll.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            statusScrim.layoutParams.height = bars.top
            root.requestLayout()
            insets
        }
        setContentView(root)
    }

    private fun styleChip(c: TextView, on: Boolean, offBg: Int = cardColor) {
        c.background = GradientDrawable().apply {
            cornerRadius = dp(22f).toFloat()
            setColor(if (on) primary else offBg)
        }
        c.setTextColor(if (on) onPrimary else text)
    }

    private fun selectSettle(key: String, play: Boolean) {
        val i = settleStyles.indexOfFirst { it.first == key }.coerceAtLeast(0)
        settleChips.forEachIndexed { j, c -> styleChip(c, j == i) }
        settleName.text = settleStyles[i].second
        settleSummary.text = settleStyles[i].third
        settlePlayer.style = settleStyles[i].first
        if (play) settlePlayer.restart()
    }

    /**
     * Plays the open on a loop: Home at rest, a tap on the app, the open in [style] (or Smooth / [zoomIn]), the app's
     * splash for a moment, then back to Home. Draws in display coordinates scaled to the view.
     */
    private class Player(context: Context, private val radius: Float) : View(context) {
        val painter = OpenEffectPainter(context.resources.displayMetrics.density)
        var style: LiveWallpaper.Kind? = null
        var cardStyle: LaunchCard.Style? = null
        /** Android Alone: no card; Home and the wallpaper move with the app's window. */
        var alone = false
        private val sheet = SheetMotion.Pose()
        var showSplashLogo = false
        private var scene: StylePreview.OpenScene? = null
        private var wall: Bitmap? = null
        private var splash = Color.WHITE
        private var t0 = 0L
        private val clip = Path()
        private val cardClip = Path()
        private val tetherPath = Path()
        private val tickPath = Path()
        private val bmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        private val topGlow = Paint(Paint.ANTI_ALIAS_FLAG)
        private var topGlowH = 0f
        private val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var vigW = 0f; private var vigH = 0f
        private val camera = Camera()
        private val camMatrix = Matrix()
        private val unfoldSpring = Easing.spring(360f, 0.86f, 350L)
        private val shelfSpring = Easing.spring(340f, 0.88f, 380L)
        private val tetherSpring = Easing.spring(380f, 0.85f, 260L)
        private val wallMatrix = Matrix()
        private val base = WallpaperLayer.systemScale()
        private val rect = RectF()
        private val shRect = RectF()
        private val iconRect = RectF()
        private val festiveArt by lazy(LazyThreadSafetyMode.NONE) { FestiveOpenArt(context) }
        private var effect: LiveWallpaper.OpenEffect? = null

        fun set(s: StylePreview.OpenScene, w: Bitmap, splashColour: Int) {
            scene = s; wall = w; splash = splashColour
            restart()
        }

        fun restart() {
            val s = scene ?: return
            t0 = SystemClock.uptimeMillis()
            val k = style
            effect = if (k == null) null else LiveWallpaper.OpenEffect(k, s.icon, s.iconRect.centerX(), s.iconRect.centerY(),
                s.iconRect.width(), TAP_MS, splash).also {
                if (k == LiveWallpaper.Kind.SHUTTER || k == LiveWallpaper.Kind.SILK_BLOOM) { it.splashIcon = s.icon; it.splashIconAt = TAP_MS }
            }
            // Floating Sheet Met: the wallpaper softens as Launchii's live wallpaper does it
            if (cardStyle == LaunchCard.Style.FLOATING_SHEET_MET) effect = LiveWallpaper.OpenEffect(LiveWallpaper.Kind.SHEET, s.icon,
                s.iconRect.centerX(), s.iconRect.centerY(), s.iconRect.width(), TAP_MS, splash).also { it.arrival = com.oneuiclone.home.motion.AppArrival(TAP_MS, false) }
            postInvalidateOnAnimation()
        }

        /** Android's window: when it starts to show for the two openings that follow it (as measured on a Pixel), else never. */
        private fun arrivesAt() = when {
            cardStyle == LaunchCard.Style.FLOATING_SHEET_MET -> 190f
            alone -> 45f
            else -> -1f
        }

        /** When the app has covered the screen, in ms after the tap. */
        private fun appAt() = when {
            style != null -> 1050f
            arrivesAt() >= 0f -> arrivesAt() + SheetMotion.WINDOW_MS
            cardStyle == LaunchCard.Style.ZOOM_IN -> 460f
            cardStyle == LaunchCard.Style.GLASS_UNFOLD -> 370f
            cardStyle == LaunchCard.Style.MAGNETIC_SHELF -> 390f
            cardStyle == LaunchCard.Style.POLAROID_FRAME -> 420f
            cardStyle == LaunchCard.Style.MERCURY_TETHER -> 400f
            cardStyle == LaunchCard.Style.FLOATING_SHEET -> 380f
            cardStyle == LaunchCard.Style.FLOATING_SHEET_MET -> 465f
            cardStyle == LaunchCard.Style.SNOWGLOBE_BLOOM -> 500f
            cardStyle == LaunchCard.Style.BAUBLE_BLOOM -> 500f
            else -> 230f
        }

        override fun onDraw(c: Canvas) {
            val s = scene ?: return
            val wallBmp = wall ?: return
            clip.reset(); clip.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Path.Direction.CW)
            c.save()
            c.clipPath(clip)
            val k = width / s.width.toFloat()
            c.scale(k, k)
            val W = s.width.toFloat(); val H = s.height.toFloat()
            val now = SystemClock.uptimeMillis() - t0
            val m = (now - TAP_MS).toFloat()                       // since the tap
            val app = appAt()
            val back = m - (app + HOLD_MS)                           // since the return began
            val loop = TAP_MS + app + HOLD_MS + RETURN_MS + REST_MS
            val cs = cardStyle

            // ---- the wallpaper ----
            wallMatrix.setScale(W / wallBmp.width, H / wallBmp.height)
            val e = effect
            if (e != null && m >= 0f && back < 0f) {
                wallMatrix.postScale(base, base, W / 2f, H / 2f)
                painter.draw(c, wallBmp, wallMatrix, e, W, H, now = now, minZoom = 1f / base)
            } else {
                val maxZ = when (cs) {
                    LaunchCard.Style.GLASS_UNFOLD -> 0f
                    LaunchCard.Style.MAGNETIC_SHELF -> 0.04f
                    LaunchCard.Style.POLAROID_FRAME -> 0.07f
                    LaunchCard.Style.MERCURY_TETHER -> 0.05f
                    LaunchCard.Style.FLOATING_SHEET -> 0.045f
                    LaunchCard.Style.SNOWGLOBE_BLOOM -> 0.045f
                    LaunchCard.Style.BAUBLE_BLOOM -> 0.055f
                    else -> 0.06f
                }
                val z = if (alone && back <= 0f) 1f + maxZ * SheetMotion.windowCurve((m - arrivesAt()) / SheetMotion.WINDOW_MS)
                    else if ((e == null || back > 0f) && maxZ > 0f && m > 0f) 1f + maxZ * Easing.CUBIC_OUT.getInterpolation(((if (back > 0f) RETURN_MS - back else m) / 280f).coerceIn(0f, 1f)) else 1f
                wallMatrix.postScale(base * z, base * z, W / 2f, H / 2f)
                c.drawBitmap(wallBmp, wallMatrix, bmp)
            }

            // ---- Home: scale, translation and fade as Launcher's open paths do ----
            var scale = 1f; var alpha = 1f; var liftY = 0f
            if (m > 0f) {
                val (to, ms, delay, fade) = homeMotion()
                val p = Easing.STANDARD.getInterpolation((m / ms).coerceIn(0f, 1f))
                scale = 1f + (to - 1f) * p
                if (alone) scale = 1f + 0.10f * SheetMotion.windowCurve((m - arrivesAt()) / SheetMotion.WINDOW_MS)
                if (cs == LaunchCard.Style.FLOATING_SHEET_MET) scale = 1f - 0.08f * SheetMotion.smooth(m / 170f)
                if (cs == LaunchCard.Style.MAGNETIC_SHELF) liftY = -H * 0.05f * p
                if (fade > 0f) alpha = 1f - ((m - delay) / fade).coerceIn(0f, 1f)
            }
            if (back > 0f) {
                val p = Easing.CUBIC_OUT.getInterpolation((back / RETURN_MS).coerceIn(0f, 1f))
                scale = 0.92f + 0.08f * p; alpha = p; liftY = 0f
            }
            if (alpha > 0.01f) {
                c.save()
                c.translate(0f, liftY)
                c.scale(scale, scale, W / 2f, H / 2f)
                bmp.alpha = (alpha * 255).toInt()
                c.drawBitmap(s.home, null, RectF(0f, 0f, W, H), bmp)
                bmp.alpha = 255
                c.restore()
            }

            // ---- the tap: a soft press on the icon ----
            if (m > -160f && m < 200f) {
                val p = ((m + 160f) / 360f).coerceIn(0f, 1f)
                fill.color = Color.argb((0.28f * (1f - p) * 255).toInt(), 255, 255, 255)
                c.drawCircle(s.iconRect.centerX(), s.iconRect.centerY(), s.iconRect.width() * (0.4f + 0.5f * p), fill)
            }

            // ---- Built-in card animations ----
            if (cs != null && m > 0f && m < app) {
                val t = (m / app).coerceIn(0f, 1f)
                val ir = s.iconRect
                val endRad = radius / k
                val lightSplash = Color.luminance(splash) > 0.5f
                when (cs) {
                    LaunchCard.Style.ZOOM_IN -> {
                        val p = Easing.STANDARD.getInterpolation(t)
                        rect.set(ir.left * (1f - p), ir.top * (1f - p), ir.right + (W - ir.right) * p, ir.bottom + (H - ir.bottom) * p)
                        val r = ir.width() * 0.3f * (1f - p) + endRad * p
                        fill.color = splash; fill.alpha = (255 * (p * 3f).coerceAtMost(1f)).toInt()
                        c.drawRoundRect(rect, r, r, fill)
                        val size = ir.width() * (1f + 0.9f * p)
                        val a = logoFade(p)
                        if (a > 0.01f) {
                            bmp.alpha = (a * 255).toInt()
                            c.drawBitmap(s.icon, null, RectF(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f), bmp)
                            bmp.alpha = 255
                        }
                    }
                    LaunchCard.Style.GLASS_UNFOLD -> {
                        val side = ((ir.centerX() - W / 2f) / (W / 2f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
                        if (t < LaunchCard.UNFOLD_DIP) {
                            val d = smoothstep(t / LaunchCard.UNFOLD_DIP)
                            c.save()
                            camera.save(); camera.setLocation(0f, 0f, -12f * (W / 450f).coerceAtLeast(1f))
                            camera.rotateX(-10f * d); camera.rotateY(6f * side * d); camera.getMatrix(camMatrix); camera.restore()
                            camMatrix.preTranslate(-ir.centerX(), -ir.centerY())
                            camMatrix.postScale(1f - 0.11f * d, 1f - 0.11f * d)
                            camMatrix.postTranslate(ir.centerX(), ir.centerY())
                            c.concat(camMatrix)
                            c.drawBitmap(s.icon, null, ir, bmp)
                            c.restore()
                        } else {
                            val u = ((t - LaunchCard.UNFOLD_DIP) / (1f - LaunchCard.UNFOLD_DIP)).coerceIn(0f, 1f)
                            val p = unfoldSpring.getInterpolation(u); val pc = p.coerceIn(0f, 1f)
                            fill.color = Color.argb((0.36f * u * 255).toInt(), 0, 0, 0)
                            c.drawRect(0f, 0f, W, H, fill)
                            rect.set(ir.left * (1f - p), ir.top * (1f - p), ir.right + (W - ir.right) * p, ir.bottom + (H - ir.bottom) * p)
                            val r = ir.width() * 0.3f * (1f - pc) + endRad * pc
                            val tiltU = (u / 0.56f).coerceIn(0f, 1f)
                            val tiltEnv = (sin(tiltU * PI) * (1.0 - 0.35 * tiltU)).toFloat().coerceAtLeast(0f)
                            c.save()
                            camera.save(); camera.setLocation(0f, 0f, -12f * (W / 450f).coerceAtLeast(1f))
                            camera.rotateX(14f * tiltEnv); camera.rotateY(-14f * side * tiltEnv); camera.getMatrix(camMatrix); camera.restore()
                            camMatrix.preTranslate(-rect.centerX(), -rect.centerY()); camMatrix.postTranslate(rect.centerX(), rect.centerY())
                            c.concat(camMatrix)
                            val sIn = smoothstep((u / 0.16f).coerceIn(0f, 1f))
                            fill.color = splash; fill.alpha = (255 * (0.55f + 0.45f * sIn)).toInt()
                            c.drawRoundRect(rect, r, r, fill)
                            if (u > 0.04f && u < 0.60f) {
                                val su = Easing.STANDARD.getInterpolation(((u - 0.04f) / 0.56f).coerceIn(0f, 1f))
                                val bandW = rect.width().coerceAtLeast(ir.width()) * 0.65f
                                sheen.shader = LinearGradient(-bandW / 2f, 0f, bandW / 2f, 0f,
                                    intArrayOf(0x00FFFFFF, 0xFFFFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                                sheen.alpha = (sin(su * PI).toFloat() * (if (lightSplash) 0.78f else 0.32f) * 255).toInt()
                                cardClip.rewind(); cardClip.addRoundRect(rect, r, r, Path.Direction.CW)
                                c.save(); c.clipPath(cardClip)
                                val travel = -rect.width() * 0.75f + rect.width() * 1.5f * su
                                c.translate(rect.centerX() + travel, rect.centerY() + travel * 0.35f); c.rotate(28f)
                                val bh = hypot(rect.width(), rect.height()) * 1.2f
                                c.drawRect(-bandW / 2f, -bh / 2f, bandW / 2f, bh / 2f, sheen)
                                c.restore()
                            }
                            border.strokeWidth = W * 0.005f
                            border.color = Color.argb((148f * (1f - u)).toInt().coerceAtLeast(0), 255, 255, 255)
                            c.drawRoundRect(rect, r, r, border)
                            val size = ir.width() + (W * 0.3f - ir.width()) * pc
                            val la = logoFade(pc)
                            if (la > 0.01f) {
                                bmp.alpha = (la * 255).toInt()
                                c.drawBitmap(s.icon, null, RectF(rect.centerX() - size / 2f, rect.centerY() - size / 2f, rect.centerX() + size / 2f, rect.centerY() + size / 2f), bmp)
                                bmp.alpha = 255
                            }
                            c.restore()
                        }
                    }
                    LaunchCard.Style.MAGNETIC_SHELF -> {
                        fill.color = Color.argb((0.34f * smoothstep(t / 0.82f) * 255).toInt(), 0, 0, 0)
                        c.drawRect(0f, 0f, W, H, fill)
                        val sp = shelfSpring.getInterpolation(t); val spc = sp.coerceIn(0f, 1f)
                        val sheetTop = (H * (1f - sp)).coerceAtLeast(-W * 0.02f)
                        val topRad = W * 0.11f * (1f - spc) + endRad * spc
                        rect.set(0f, sheetTop, W, H + W * 0.06f)
                        fill.color = splash; fill.alpha = (255 * smoothstep(t / 0.12f)).toInt()
                        c.drawRoundRect(rect, topRad, topRad, fill)
                        val hv = (1f - smoothstep((t - 0.66f) / 0.28f)).coerceAtLeast(0f)
                        if (hv > 0.01f) {
                            fill.color = if (lightSplash) Color.argb((45f * hv).toInt(), 15, 23, 42) else Color.argb((78f * hv).toInt(), 255, 255, 255)
                            val hw = W * 0.11f; val hh = W * 0.011f
                            shRect.set(W / 2f - hw / 2f, sheetTop + W * 0.032f, W / 2f + hw / 2f, sheetTop + W * 0.032f + hh)
                            c.drawRoundRect(shRect, hh / 2f, hh / 2f, fill)
                        }
                        val ex = PREVIEW_IOS_X.getInterpolation(t); val ey = PREVIEW_EMPH.getInterpolation(t)
                        val lift = (sin(t * PI) * (1.0 - 0.3 * t)).toFloat().coerceAtLeast(0f) * H * 0.082f
                        val cx = ir.centerX() + (W / 2f - ir.centerX()) * ex
                        val cy = ir.centerY() + (H / 2f - ir.centerY()) * ey - lift
                        val sz = (ir.width() + (W * 0.3f - ir.width()) * ey) * (1f + 0.09f * sin(t * PI).toFloat().coerceAtLeast(0f))
                        val la = logoFade(spc)
                        if (la > 0.01f) {
                            bmp.alpha = (la * 255).toInt()
                            c.drawBitmap(s.icon, null, RectF(cx - sz / 2f, cy - sz / 2f, cx + sz / 2f, cy + sz / 2f), bmp)
                            bmp.alpha = 255
                        }
                    }
                    LaunchCard.Style.POLAROID_FRAME -> {
                        if (W != vigW || H != vigH) {
                            vigW = W; vigH = H
                            vigPaint.shader = RadialGradient(W * 0.5f, H * 0.48f, hypot(W, H) * 0.56f,
                                intArrayOf(0x100C0E14, 0x960C0E14.toInt()), null, Shader.TileMode.CLAMP)
                        }
                        vigPaint.alpha = (smoothstep(t / 0.52f) * 255).toInt()
                        c.drawRect(0f, 0f, W, H, vigPaint)
                        val gw = W * 0.82f; val gh = H * 0.74f
                        val gl = (W - gw) / 2f; val gt = (H - gh) / 2f
                        val gr = W * 0.068f
                        val r: Float; val shVis: Float
                        if (t < LaunchCard.POLAROID_STAGE_A) {
                            val u = PREVIEW_FAST_OUT.getInterpolation((t / LaunchCard.POLAROID_STAGE_A).coerceIn(0f, 1f))
                            rect.set(ir.left + (gl - ir.left) * u, ir.top + (gt - ir.top) * u, ir.right + (gl + gw - ir.right) * u, ir.bottom + (gt + gh - ir.bottom) * u)
                            r = ir.width() * 0.3f * (1f - u) + gr * u; shVis = smoothstep(u)
                        } else if (t < LaunchCard.POLAROID_STAGE_B) {
                            val b = (t - LaunchCard.POLAROID_STAGE_A) / (LaunchCard.POLAROID_STAGE_B - LaunchCard.POLAROID_STAGE_A)
                            val px = gw * 0.012f * b; val py = gh * 0.012f * b
                            rect.set(gl - px, gt - py, gl + gw + px, gt + gh + py); r = gr; shVis = 1f
                        } else {
                            val u = PREVIEW_EMPH.getInterpolation(((t - LaunchCard.POLAROID_STAGE_B) / (1f - LaunchCard.POLAROID_STAGE_B)).coerceIn(0f, 1f))
                            val px = gw * 0.012f; val py = gh * 0.012f
                            rect.set((gl - px) * (1f - u), (gt - py) * (1f - u), (gl + gw + px) + (W - (gl + gw + px)) * u, (gt + gh + py) + (H - (gt + gh + py)) * u)
                            r = gr * (1f - u) + endRad * u; shVis = 1f - smoothstep(u)
                        }
                        if (shVis > 0.01f) {
                            shRect.set(rect.left - W * 0.01f, rect.top + W * 0.02f, rect.right + W * 0.01f, rect.bottom + W * 0.05f)
                            shadow.alpha = (64f * shVis).toInt()
                            c.drawRoundRect(shRect, r, r, shadow)
                        }
                        fill.color = splash; fill.alpha = 255
                        c.drawRoundRect(rect, r, r, fill)
                        val tv = smoothstep((t - 0.12f) / 0.18f) * (1f - smoothstep((t - 0.62f) / 0.28f))
                        if (tv > 0.01f) {
                            val ins = W * 0.036f; val len = W * 0.042f
                            tickPaint.strokeWidth = W * 0.005f
                            tickPaint.color = if (lightSplash) Color.argb((84f * tv).toInt(), 24, 24, 34) else Color.argb((120f * tv).toInt(), 255, 255, 255)
                            tickPath.rewind()
                            val l = rect.left + ins; val tp = rect.top + ins; val rg = rect.right - ins; val bt = rect.bottom - ins
                            tickPath.moveTo(l, tp + len); tickPath.lineTo(l, tp); tickPath.lineTo(l + len, tp)
                            tickPath.moveTo(rg - len, tp); tickPath.lineTo(rg, tp); tickPath.lineTo(rg, tp + len)
                            tickPath.moveTo(l, bt - len); tickPath.lineTo(l, bt); tickPath.lineTo(l + len, bt)
                            tickPath.moveTo(rg - len, bt); tickPath.lineTo(rg, bt); tickPath.lineTo(rg, bt - len)
                            c.drawPath(tickPath, tickPaint)
                        }
                        val sz = ir.width() + (W * 0.3f - ir.width()) * PREVIEW_EMPH.getInterpolation(t)
                        val polaroidPc = when {
                            t < LaunchCard.POLAROID_STAGE_A -> PREVIEW_FAST_OUT.getInterpolation((t / LaunchCard.POLAROID_STAGE_A).coerceIn(0f, 1f)) * 0.72f
                            t < LaunchCard.POLAROID_STAGE_B -> 0.72f + 0.06f * ((t - LaunchCard.POLAROID_STAGE_A) / (LaunchCard.POLAROID_STAGE_B - LaunchCard.POLAROID_STAGE_A))
                            else -> 0.78f + 0.22f * PREVIEW_EMPH.getInterpolation(((t - LaunchCard.POLAROID_STAGE_B) / (1f - LaunchCard.POLAROID_STAGE_B)).coerceIn(0f, 1f))
                        }
                        val la = logoFade(polaroidPc)
                        if (la > 0.01f) {
                            bmp.alpha = (la * 255).toInt()
                            c.drawBitmap(s.icon, null, RectF(rect.centerX() - sz / 2f, rect.centerY() - sz / 2f, rect.centerX() + sz / 2f, rect.centerY() + sz / 2f), bmp)
                            bmp.alpha = 255
                        }
                    }
                    LaunchCard.Style.MERCURY_TETHER -> {
                        fill.color = Color.argb((0.26f * smoothstep(t / 0.72f) * 255).toInt(), 0, 0, 0)
                        c.drawRect(0f, 0f, W, H, fill)
                        val sx = ir.centerX(); val sy = ir.centerY()
                        val headSnapD = W * 0.34f
                        val snapCx = sx + (W / 2f - sx) * 0.72f; val snapCy = sy + (H / 2f - sy) * 0.72f
                        fill.color = splash; fill.alpha = 255
                        if (t < LaunchCard.TETHER_SNAP) {
                            val u = PREVIEW_EMPH.getInterpolation((t / LaunchCard.TETHER_SNAP).coerceIn(0f, 1f))
                            val hx = sx + (snapCx - sx) * u; val hy = sy + (snapCy - sy) * u
                            val r2 = ir.width() * 0.5f + (headSnapD * 0.5f - ir.width() * 0.5f) * u
                            val r1 = ir.width() * 0.46f + (ir.width() * 0.15f - ir.width() * 0.46f) * smoothstep(u)
                            val dx = hx - sx; val dy = hy - sy; val dist = hypot(dx, dy)
                            if (dist > 3f) {
                                val ux = dx / dist; val uy = dy / dist; val px = -uy; val py = ux
                                val s1 = r1 * 0.88f; val s2 = r2 * 0.84f
                                val nh = r1 * 0.78f + (W * 0.008f - r1 * 0.78f) * smoothstep(t / LaunchCard.TETHER_SNAP)
                                val mx = sx + dx * 0.44f; val my = sy + dy * 0.44f
                                tetherPath.rewind()
                                tetherPath.moveTo(sx + px * s1, sy + py * s1)
                                tetherPath.quadTo(mx + px * nh, my + py * nh, hx + px * s2, hy + py * s2)
                                tetherPath.lineTo(hx - px * s2, hy - py * s2)
                                tetherPath.quadTo(mx - px * nh, my - py * nh, sx - px * s1, sy - py * s1)
                                tetherPath.close()
                                c.drawCircle(sx, sy, r1, fill); c.drawPath(tetherPath, fill)
                            }
                            c.drawCircle(hx, hy, r2, fill)
                            val sz = ir.width() + (W * 0.3f - ir.width()) * u * 0.55f
                            val la = logoFade(u * 0.55f)
                            if (la > 0.01f) {
                                bmp.alpha = (la * 255).toInt()
                                c.drawBitmap(s.icon, null, RectF(hx - sz / 2f, hy - sz / 2f, hx + sz / 2f, hy + sz / 2f), bmp)
                                bmp.alpha = 255
                            }
                        } else {
                            val postU = ((t - LaunchCard.TETHER_SNAP) / (1f - LaunchCard.TETHER_SNAP)).coerceIn(0f, 1f)
                            if (postU < 0.42f) {
                                val ru = postU / 0.42f
                                val rr = (ir.width() * 0.22f * (1f - ru) * (1f + 0.35f * sin(ru * 2f * PI).toFloat())).coerceAtLeast(0f)
                                if (rr > 1f) { fill.alpha = ((1f - ru) * 230).toInt(); c.drawCircle(sx, sy, rr, fill); fill.alpha = 255 }
                            }
                            val p = tetherSpring.getInterpolation(postU); val pc = p.coerceIn(0f, 1f)
                            val cx = snapCx + (W / 2f - snapCx) * pc; val cy = snapCy + (H / 2f - snapCy) * pc
                            val bw = (headSnapD + (W - headSnapD) * p).coerceAtLeast(ir.width())
                            val bh = (headSnapD + (H - headSnapD) * p).coerceAtLeast(ir.height())
                            rect.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f)
                            val rad = headSnapD * 0.5f * (1f - pc) + endRad * pc
                            c.drawRoundRect(rect, rad, rad, fill)
                            val sz = ir.width() + (W * 0.3f - ir.width()) * (0.55f + 0.45f * pc)
                            val la = logoFade(0.55f + 0.45f * pc)
                            if (la > 0.01f) {
                                bmp.alpha = (la * 255).toInt()
                                c.drawBitmap(s.icon, null, RectF(rect.centerX() - sz / 2f, rect.centerY() - sz / 2f, rect.centerX() + sz / 2f, rect.centerY() + sz / 2f), bmp)
                                bmp.alpha = 255
                            }
                        }
                    }
                    LaunchCard.Style.FLOATING_SHEET -> {
                        fill.color = Color.argb((LaunchCard.FLOATING_DIM * smoothstep(t / 0.72f) * 255).toInt(), 0, 0, 0)
                        c.drawRect(0f, 0f, W, H, fill)
                        val flW = W * 0.88f; val flH = H * 0.80f
                        val flL = (W - flW) * 0.5f; val flT = (H - flH) * 0.48f
                        val flRad = W * 0.078f
                        val pc: Float; val r: Float; val lev: Float
                        if (t < LaunchCard.FLOATING_STAGE) {
                            val u = PREVIEW_FLOAT_RISE.getInterpolation((t / LaunchCard.FLOATING_STAGE).coerceIn(0f, 1f))
                            rect.set(ir.left + (flL - ir.left) * u, ir.top + (flT - ir.top) * u, ir.right + (flL + flW - ir.right) * u, ir.bottom + (flT + flH - ir.bottom) * u)
                            r = ir.width() * 0.3f * (1f - smoothstep(u)) + flRad * smoothstep(u)
                            lev = sin(u * PI * 0.5).toFloat().coerceIn(0f, 1f)
                            pc = u * 0.68f
                        } else {
                            val u = PREVIEW_FLOAT_SEAL.getInterpolation(((t - LaunchCard.FLOATING_STAGE) / (1f - LaunchCard.FLOATING_STAGE)).coerceIn(0f, 1f))
                            rect.set(flL * (1f - u), flT * (1f - u), (flL + flW) + (W - (flL + flW)) * u, (flT + flH) + (H - (flT + flH)) * u)
                            r = flRad * (1f - smoothstep(u)) + endRad * smoothstep(u)
                            lev = (1f - smoothstep(u)).coerceAtLeast(0f)
                            pc = 0.68f + 0.32f * u
                        }
                        if (lev > 0.01f) {
                            shRect.set(rect.left - W * 0.016f * lev, rect.top + W * 0.02f * lev, rect.right + W * 0.016f * lev, rect.bottom + W * 0.055f * lev)
                            shadow.alpha = (60f * lev).toInt()
                            c.drawRoundRect(shRect, r, r, shadow)
                        }
                        fill.color = splash; fill.alpha = 255
                        c.drawRoundRect(rect, r, r, fill)
                        if (lev > 0.01f) {
                            val gh = (W * 0.22f).coerceAtMost(rect.height() * 0.55f)
                            if (gh > 4f) {
                                if (kotlin.math.abs(gh - topGlowH) > 4f) {
                                    topGlowH = gh
                                    topGlow.shader = LinearGradient(0f, 0f, 0f, gh,
                                        intArrayOf(0xFFFFFFFF.toInt(), 0x52EEF4FF, 0x00FFFFFF),
                                        floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
                                }
                                cardClip.rewind(); cardClip.addRoundRect(rect, r, r, Path.Direction.CW)
                                c.save(); c.clipPath(cardClip); c.translate(rect.left, rect.top)
                                topGlow.alpha = (lev * (if (lightSplash) 0.56f else 0.16f) * 255).toInt()
                                c.drawRect(0f, 0f, rect.width(), gh, topGlow)
                                c.restore()
                            }
                            border.strokeWidth = W * 0.0045f
                            border.color = Color.argb(((if (lightSplash) 170f else 112f) * lev).toInt(), 255, 255, 255)
                            c.drawRoundRect(rect, r, r, border)
                        }
                        val sz = ir.width() + (W * 0.3f - ir.width()) * pc
                        val la = logoFade(pc)
                        if (la > 0.01f) {
                            bmp.alpha = (la * 255).toInt()
                            c.drawBitmap(s.icon, null, RectF(rect.centerX() - sz / 2f, rect.centerY() - sz / 2f, rect.centerX() + sz / 2f, rect.centerY() + sz / 2f), bmp)
                            bmp.alpha = 255
                        }
                    }
                    LaunchCard.Style.FLOATING_SHEET_MET -> {
                        val p = SheetMotion.pose(sheet, m, m - arrivesAt(), false)
                        val u = p.rise
                        val mx = W * (1f - p.scale) / 2f; val my = H * (1f - p.scale) / 2f
                        rect.set(ir.left + (mx - ir.left) * u, ir.top + (my - ir.top) * u, ir.right + (W - mx - ir.right) * u, ir.bottom + (H - my - ir.bottom) * u)
                        val dens = resources.displayMetrics.density
                        val r = (ir.width() * 0.3f * (1f - p.corner) + SheetMotion.CORNER_DP * dens * p.corner) * p.round
                        fill.color = splash
                        if (p.shadow > 0.01f) fill.setShadowLayer(LaunchCard.SHEET_SHADOW_DP * dens, 0f, LaunchCard.SHEET_SHADOW_DROP_DP * dens,
                            Color.argb((LaunchCard.SHEET_SHADOW * p.shadow * 255).toInt(), 0, 0, 0))
                        c.drawRoundRect(rect, r, r, fill)
                        fill.clearShadowLayer()
                        if (p.logo > 0.01f) {
                            val sz = ir.width() + (160f * dens * p.scale - ir.width()) * u
                            bmp.alpha = (p.logo * 255).toInt()
                            c.drawBitmap(s.icon, null, RectF(rect.centerX() - sz / 2f, rect.centerY() - sz / 2f, rect.centerX() + sz / 2f, rect.centerY() + sz / 2f), bmp)
                            bmp.alpha = 255
                        }
                    }
                    LaunchCard.Style.SNOWGLOBE_BLOOM, LaunchCard.Style.BAUBLE_BLOOM -> {
                        val previewDrawer = object : FestiveOpenArt.CardDrawer {
                            override fun recordPose(bounds: RectF, radius: Float, dimFrac: Float) {}
                            override fun drawCardBody(canvas: Canvas, bounds: RectF, radius: Float, pc: Float, surfaceAlpha: Float) {
                                fill.color = splash
                                fill.alpha = (255f * surfaceAlpha.coerceIn(0f, 1f)).toInt()
                                if (fill.alpha > 1) canvas.drawRoundRect(bounds, radius, radius, fill)
                            }
                            override fun drawIconOrWidget(canvas: Canvas, bounds: RectF, radius: Float, pc: Float, fadePc: Float, iconAlpha: Float) {
                                val sz = ir.width() + (W * 0.3f - ir.width()) * pc
                                val la = logoFade(fadePc) * iconAlpha
                                if (la > 0.01f) {
                                    bmp.alpha = (la * 255).toInt()
                                    iconRect.set(bounds.centerX() - sz / 2f, bounds.centerY() - sz / 2f, bounds.centerX() + sz / 2f, bounds.centerY() + sz / 2f)
                                    canvas.drawBitmap(s.icon, null, iconRect, bmp)
                                    bmp.alpha = 255
                                }
                            }
                        }
                        if (cs == LaunchCard.Style.SNOWGLOBE_BLOOM) {
                            festiveArt.drawSnowglobe(c, W, H, ir, ir.width() * 0.3f, endRad, 1.04f, t, false, previewDrawer)
                        } else {
                            festiveArt.drawBauble(c, W, H, ir, ir.width() * 0.3f, endRad, 1.05f, t, false, previewDrawer)
                        }
                    }
                }
            }

            // ---- the app: its splash, faded in as Android shows a launched app, out again on the way back ----
            val appIn = ((m - app) / 120f).coerceIn(0f, 1f)
            val appOut = if (back > 0f) 1f - (back / (RETURN_MS * 0.6f)).coerceIn(0f, 1f) else 1f
            val window = if (arrivesAt() >= 0f && m < app) m - arrivesAt() else -1f        // Android's window, still opening
            val appAlpha = if (window >= 0f) SheetMotion.windowAlpha(window) else if ((cs != null || alone) && m >= app) appOut else appIn * appOut
            if (appAlpha > 0.01f) {
                c.saveLayerAlpha(0f, 0f, W, H, (appAlpha * 255).toInt())
                if (window >= 0f) { val z = SheetMotion.windowScale(window); c.scale(z, z, W / 2f, H / 2f) }
                c.clipRect(0f, 0f, W, H)
                c.drawColor(splash)
                if (showSplashLogo || (cs == null && !alone)) {
                    val size = W * 0.3f
                    c.drawBitmap(s.icon, null, RectF(W / 2f - size / 2f, H / 2f - size / 2f, W / 2f + size / 2f, H / 2f + size / 2f), bmp)
                }
                c.restore()
            }
            c.restore()

            if (now >= loop) restart() else postInvalidateOnAnimation()
        }

        private fun logoFade(progress: Float): Float =
            if (showSplashLogo) 1f else 1f - smoothstep(((progress - LaunchCard.LOGO_FADE_START) / LaunchCard.LOGO_FADE_SPAN).coerceIn(0f, 1f))

        private fun smoothstep(v: Float): Float { val c = v.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

        /** Home's scale target, scale ms, fade delay and fade ms (Launcher.effectHome; Smooth and Zoom In keep it). */
        private fun homeMotion(): Motion = when (style) {
            LiveWallpaper.Kind.AURA -> Motion(0.85f, 280f, 80f, 220f)
            LiveWallpaper.Kind.SHUTTER -> Motion(0.97f, 300f, 60f, 200f)
            LiveWallpaper.Kind.ORBIT -> Motion(0.88f, 320f, 80f, 220f)
            LiveWallpaper.Kind.ANTICIPATE -> Motion(0.8f, 410f, 140f, 200f)
            LiveWallpaper.Kind.SCAN -> Motion(0.96f, 300f, 80f, 220f)
            LiveWallpaper.Kind.MIST -> Motion(0.95f, 320f, 100f, 220f)
            LiveWallpaper.Kind.SILK_BLOOM -> Motion(0.92f, 240f, 20f, 200f)
            LiveWallpaper.Kind.SHEET -> Motion(0.92f, 170f, 0f, 0f)            // a card, drawn below
            null -> when (cardStyle) {
                LaunchCard.Style.GLASS_UNFOLD -> Motion(0.89f, 400f, 0f, 0f)
                LaunchCard.Style.MAGNETIC_SHELF -> Motion(0.90f, 390f, 0f, 0f)
                LaunchCard.Style.POLAROID_FRAME -> Motion(0.94f, 420f, 0f, 160f)
                LaunchCard.Style.MERCURY_TETHER -> Motion(0.94f, 400f, 0f, 0f)
                LaunchCard.Style.FLOATING_SHEET, LaunchCard.Style.FLOATING_SHEET_MET -> Motion(0.92f, 380f, 0f, 0f)
                LaunchCard.Style.SNOWGLOBE_BLOOM -> Motion(0.90f, 500f, 0f, 0f)
                LaunchCard.Style.BAUBLE_BLOOM -> Motion(0.90f, 500f, 0f, 0f)
                LaunchCard.Style.ZOOM_IN -> Motion(0.92f, 460f, 0f, 0f)
                null -> Motion(0.85f, 280f, 0f, 0f)
            }
        }

        private data class Motion(val scale: Float, val ms: Float, val fadeDelay: Float, val fadeMs: Float)

        companion object {
            /** Home at rest before the tap, the app held, the way back, and a pause before the next play. */
            private const val TAP_MS = 700L
            private const val HOLD_MS = 700f
            private const val RETURN_MS = 380f
            private const val REST_MS = 300f
            private val PREVIEW_EMPH = PathInterpolator(0.20f, 0f, 0f, 1f)
            private val PREVIEW_FAST_OUT = PathInterpolator(0.05f, 0.85f, 0.18f, 1f)
            private val PREVIEW_IOS_X = PathInterpolator(0.18f, 0.88f, 0.22f, 1f)
            private val PREVIEW_FLOAT_RISE = PathInterpolator(0.22f, 0f, 0.45f, 0.82f)
            private val PREVIEW_FLOAT_SEAL = PathInterpolator(0.35f, 0.18f, 0.20f, 1f)
        }
    }

    /**
     * Live looping preview of "Settle in on unlock" using the user's real Home icons, widgets, and wallpaper,
     * following the exact same timing and spring curves as [com.oneuiclone.home.Launcher.settleOnUnlock].
     */
    private class SettlePlayer(context: Context, private val radius: Float) : View(context) {
        var style: String = Prefs.SETTLE_RIPPLE
        private var scene: StylePreview.SettleScene? = null
        private var wall: Bitmap? = null
        private var lockWall: Bitmap? = null
        private var t0 = 0L
        private val clip = Path()
        private val bmp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.CENTER
            typeface = Fonts.ui(context, 300)
        }
        private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.CENTER
            typeface = Fonts.ui(context, 500)
        }
        private val wallMatrix = Matrix()
        private val base = WallpaperLayer.systemScale()
        private val bloomSpring = Easing.spring(260f, 0.72f, ICON_MS.toLong())
        private val clockTime: String
        private val clockDate: String

        init {
            val now = java.util.Date()
            clockTime = java.text.SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", java.util.Locale.getDefault()).format(now)
            clockDate = java.text.SimpleDateFormat("EEE, MMMM d", java.util.Locale.getDefault()).format(now)
        }

        fun set(s: StylePreview.SettleScene, w: Bitmap, lw: Bitmap) {
            scene = s; wall = w; lockWall = lw
            restart()
        }

        fun restart() {
            if (scene == null) return
            // Start just ahead of the fingerprint touch so tapping a chip plays the unlock right away
            t0 = SystemClock.uptimeMillis() - 220L
            postInvalidateOnAnimation()
        }

        override fun onDraw(c: Canvas) {
            val s = scene ?: return
            val wallBmp = wall ?: return
            val lockBmp = lockWall ?: wallBmp
            clip.reset(); clip.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Path.Direction.CW)
            c.save()
            c.clipPath(clip)
            val k = width / s.width.toFloat()
            c.scale(k, k)
            val W = s.width.toFloat(); val H = s.height.toFloat()
            val dens = s.density
            val elapsed = (SystemClock.uptimeMillis() - t0).coerceAtLeast(0L)
            val loopMs = UNLOCK_MS + SETTLE_SPAN_MS + HOLD_MS + RELOCK_MS
            if (elapsed >= loopMs) t0 = SystemClock.uptimeMillis()
            val t = (elapsed % loopMs).toFloat()

            val m = t - UNLOCK_MS                                    // ms since unlock fired
            val relockU = ((t - (UNLOCK_MS + SETTLE_SPAN_MS + HOLD_MS)) / RELOCK_MS).coerceIn(0f, 1f)
            val relockFade = if (relockU > 0f) smoothstep(relockU) else 0f
            val zoomFrom = when (style) {
                Prefs.SETTLE_BLOOM_RISE -> 1.09f
                Prefs.SETTLE_RIPPLE -> 1.06f
                else -> 1f
            }

            // ---- Wallpaper ----
            val wallZoom = when {
                m < 0f -> zoomFrom
                relockU > 0f -> Easing.lerp(1f, zoomFrom, relockFade)
                zoomFrom == 1f -> 1f
                else -> Easing.lerp(zoomFrom, 1f, Easing.CUBIC_OUT.getInterpolation((m / WALLPAPER_MS).coerceIn(0f, 1f)))
            }
            val lockExit = if (m < 0f) 0f else Easing.STANDARD.getInterpolation((m / LOCK_EXIT_MS).coerceIn(0f, 1f))
            val lockVis = if (relockU > 0f) relockFade else (1f - lockExit)

            wallMatrix.setScale(W / wallBmp.width, H / wallBmp.height)
            wallMatrix.postScale(base * wallZoom, base * wallZoom, W / 2f, H / 2f)
            bmp.alpha = 255
            c.drawBitmap(wallBmp, wallMatrix, bmp)
            if (lockBmp !== wallBmp && lockVis > 0.01f) {
                wallMatrix.setScale(W / lockBmp.width, H / lockBmp.height)
                wallMatrix.postScale(base * wallZoom, base * wallZoom, W / 2f, H / 2f)
                bmp.alpha = (lockVis * 255).toInt()
                c.drawBitmap(lockBmp, wallMatrix, bmp)
                bmp.alpha = 255
            }

            // ---- Home items (exact Launcher.settleOnUnlock math) ----
            val ox = W / 2f
            val oy = H * SENSOR_Y
            val far = hypot(ox, oy).coerceAtLeast(1f)
            val maxTx = 34f * dens
            if (m >= 0f) {
                val homeAlpha = 1f - relockFade
                for (item in s.items) {
                    val r = item.rect
                    val cx = r.centerX(); val cy = r.centerY()
                    val dx = cx - ox; val dy = cy - oy
                    val delay = hypot(dx, dy) / far * RIPPLE_MS
                    var a = 1f; var sc = 1f; var tx = 0f; var ty = 0f
                    when (style) {
                        Prefs.SETTLE_OFF -> {}
                        Prefs.SETTLE_RIPPLE -> {
                            val u = ((m - delay) / ICON_MS).coerceIn(0f, 1f)
                            val p = Easing.STANDARD.getInterpolation(u)
                            a = p; sc = Easing.lerp(0.86f, 1f, p)
                        }
                        Prefs.SETTLE_BLOOM_RISE -> {
                            val u = ((m - delay) / ICON_MS).coerceIn(0f, 1f)
                            if (u <= 0f) {
                                a = 0f
                            } else if (item.isMultiCellWidget && cy < H * 0.42f) {
                                val p = Easing.STANDARD.getInterpolation(u)
                                a = p; sc = Easing.lerp(0.93f, 1f, p); ty = Easing.lerp(-22f * dens, 0f, p)
                            } else {
                                val p = bloomSpring.getInterpolation(u)
                                a = p.coerceIn(0f, 1f)
                                if (item.isMultiCellWidget) {
                                    sc = Easing.lerp(0.84f, 1f, p); ty = Easing.lerp(24f * dens, 0f, p)
                                } else if (item.isChrome) {
                                    sc = Easing.lerp(0.88f, 1f, p); ty = Easing.lerp(14f * dens, 0f, p)
                                } else {
                                    val hFrac = ((oy - cy) / (oy * 0.72f)).coerceIn(0f, 1f)
                                    val startSc = if (item.isDock) 0.66f else Easing.lerp(0.56f, 0.50f, hFrac)
                                    val startTy = (if (item.isDock) 18f else Easing.lerp(24f, 38f, hFrac)) * dens
                                    val startTx = (-dx * if (item.isDock) 0.08f else 0.125f).coerceIn(-maxTx, maxTx)
                                    sc = Easing.lerp(startSc, 1f, p)
                                    tx = Easing.lerp(startTx, 0f, p)
                                    ty = Easing.lerp(startTy, 0f, p)
                                }
                            }
                        }
                    }
                    val finalA = (a * homeAlpha).coerceIn(0f, 1f)
                    if (finalA <= 0.01f) continue
                    c.save()
                    c.translate(tx, ty)
                    c.scale(sc, sc, cx, cy)
                    bmp.alpha = (finalA * 255).toInt()
                    c.drawBitmap(item.bitmap, null, r, bmp)
                    c.restore()
                }
                bmp.alpha = 255
            }

            // ---- Lock screen scrim, clock, and fingerprint pulse ----
            if (lockVis > 0.01f) {
                fill.color = Color.argb((0.24f * lockVis * 255).toInt(), 0, 0, 0)
                c.drawRect(0f, 0f, W, H, fill)
                val clockShift = if (relockU > 0f) Easing.lerp(-18f * dens, 0f, relockFade) else Easing.lerp(0f, 18f * dens, lockExit)
                val clockScale = if (relockU > 0f) Easing.lerp(0.95f, 1f, relockFade) else Easing.lerp(1f, 0.86f, lockExit)
                c.save()
                c.translate(0f, clockShift)
                c.scale(clockScale, clockScale, W / 2f, H * 0.19f)
                datePaint.textSize = W * 0.044f
                datePaint.alpha = (lockVis * 235).toInt()
                datePaint.setShadowLayer(12f, 0f, 3f, Color.argb((lockVis * 110).toInt(), 0, 0, 0))
                c.drawText(clockDate, W / 2f, H * 0.155f, datePaint)
                timePaint.textSize = W * 0.22f
                timePaint.alpha = (lockVis * 248).toInt()
                timePaint.setShadowLayer(18f, 0f, 6f, Color.argb((lockVis * 120).toInt(), 0, 0, 0))
                c.drawText(clockTime, W / 2f, H * 0.255f, timePaint)
                c.restore()

                // Subtle in-display fingerprint sensor glyph
                val fpR = W * 0.068f
                stroke.strokeWidth = W * 0.005f
                stroke.color = Color.argb((lockVis * 140).toInt(), 255, 255, 255)
                c.drawCircle(ox, oy, fpR, stroke)
                stroke.color = Color.argb((lockVis * 185).toInt(), 255, 255, 255)
                c.drawCircle(ox, oy, fpR * 0.62f, stroke)
            }

            // Fingerprint touch pulse right across the unlock beat
            if (t >= FP_START_MS && t <= UNLOCK_MS + 240f) {
                val p = ((t - FP_START_MS) / (UNLOCK_MS + 240f - FP_START_MS)).coerceIn(0f, 1f)
                val ringR = W * (0.055f + 0.095f * Easing.CUBIC_OUT.getInterpolation(p))
                val ringA = sin(p * PI).toFloat().coerceIn(0f, 1f)
                fill.color = Color.argb((ringA * 0.28f * 255).toInt(), 255, 255, 255)
                c.drawCircle(ox, oy, ringR, fill)
                stroke.strokeWidth = W * 0.006f
                stroke.color = Color.argb((ringA * 0.85f * 255).toInt(), 255, 255, 255)
                c.drawCircle(ox, oy, ringR, stroke)
            }

            c.restore()
            if (isAttachedToWindow) postInvalidateOnAnimation()
        }

        private fun smoothstep(v: Float): Float { val c = v.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

        private companion object {
            const val FP_START_MS = 320f
            const val UNLOCK_MS = 650f
            const val LOCK_EXIT_MS = 180f
            const val SENSOR_Y = 0.84f
            const val WALLPAPER_MS = 1035f
            const val RIPPLE_MS = 359f
            const val ICON_MS = 580f
            const val SETTLE_SPAN_MS = 1050f
            const val HOLD_MS = 1150f
            const val RELOCK_MS = 450f
        }
    }
}
