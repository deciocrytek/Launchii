package com.oneuiclone.home.settings

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.oneuiclone.home.AppUpdate
import com.oneuiclone.home.ui.Fonts

abstract class EditionSettingsPage : OneUiPage() {
    protected abstract val section: String
    protected val homeAppsSummary = "Apps screen grid, Left page, lock and new apps"
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val companionListener: () -> Unit = { if (section == SettingsSectionActivity.GESTURES || section == SettingsSectionActivity.HOME_APPS) build() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppUpdate.init(this)
    }

    override fun onResume() {
        super.onResume()
        if (section == SettingsSectionActivity.ABOUT) AppUpdate.onResumed(this)
        if (section == SettingsSectionActivity.GESTURES || section == SettingsSectionActivity.HOME_APPS) {
            com.oneuiclone.home.leftpage.CompanionInstaller.onResumed(this)
            com.oneuiclone.home.leftpage.CompanionInstaller.addListener(companionListener)
        }
    }

    override fun onPause() {
        super.onPause()
        com.oneuiclone.home.leftpage.CompanionInstaller.removeListener(companionListener)
        handler.removeCallbacksAndMessages(null)
    }

    protected fun leftPageCard() {
        val modes = listOf(LEFT_OFF, LEFT_DISCOVER, LEFT_SKIPII)
        val labels = listOf("Off", "Google Discover", "Skipii")
        val selected = modes.indexOf(prefs.leftPage).coerceAtLeast(0)
        groupHeader("Left page", labels[selected])
        card {
            pictureTiles(labels, selected, 58f, 92f,
                draw = { i, c, w, h, on -> drawLeftPage(c, w, h, i, on) }) { i ->
                prefs.leftPage = modes[i]
                build()
            }
            current?.let { register("Left page", it) }

            when (prefs.leftPage) {
                LEFT_DISCOVER -> {
                    val googleOk = com.oneuiclone.home.leftpage.DiscoverOverlayClient.isGoogleAppInstalled(this)
                    val bridge = com.oneuiclone.home.leftpage.DiscoverOverlayClient.installedBridgePackage(this)
                    val st = com.oneuiclone.home.leftpage.CompanionInstaller.state(
                        com.oneuiclone.home.leftpage.CompanionInstaller.Target.DISCOVER_COMPANION
                    )
                    when {
                        !googleOk -> {
                            statusRow(
                                "Google app required",
                                "Install or enable the Google app on your phone to use Google Discover.",
                                ok = false,
                                action = "Check",
                                fix = { build() },
                            )
                        }
                        bridge != null -> {
                            val bridgeLabel = when (bridge) {
                                com.oneuiclone.home.leftpage.DiscoverOverlayClient.LAUNCHII_COMPANION_PKG -> "Launchii Discover companion"
                                "app.lawnchair.lawnfeed" -> "Lawnfeed"
                                "amirz.aidlbridge" -> "AIDLBridge"
                                else -> bridge
                            }
                            statusRow(
                                "Discover companion ready",
                                "Connected via $bridgeLabel. Swipe right from your first Home page.",
                                ok = true,
                                fix = {},
                            )
                        }
                        else -> {
                            val actionLabel = when (st.phase) {
                                com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Downloading -> "${(st.progress * 100).toInt()}%"
                                com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Installing -> "Installing"
                                com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Failed -> "Retry"
                                else -> "Install"
                            }
                            val summary = when (st.phase) {
                                com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Failed ->
                                    "Download failed (${st.error ?: "try again"}). Tap Retry to download the 16 KB companion from GitHub."
                                else ->
                                    "Install the tiny 16 KB Launchii Discover companion from GitHub so Google Discover can connect."
                            }
                            statusRow(
                                "Launchii Discover companion",
                                summary,
                                ok = false,
                                action = actionLabel,
                                fix = {
                                    com.oneuiclone.home.leftpage.CompanionInstaller.install(
                                        this,
                                        com.oneuiclone.home.leftpage.CompanionInstaller.Target.DISCOVER_COMPANION,
                                    )
                                },
                            )
                        }
                    }
                }
                LEFT_SKIPII -> {
                    val installed = com.oneuiclone.home.leftpage.SkipiiFeedClient.isInstalled(this)
                    val hasProvider = installed && com.oneuiclone.home.leftpage.SkipiiFeedClient.hasProvider(this)
                    val st = com.oneuiclone.home.leftpage.CompanionInstaller.state(
                        com.oneuiclone.home.leftpage.CompanionInstaller.Target.SKIPII
                    )
                    val actionLabel = when (st.phase) {
                        com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Downloading -> "${(st.progress * 100).toInt()}%"
                        com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Installing -> "Installing"
                        com.oneuiclone.home.leftpage.CompanionInstaller.Phase.Failed -> "Retry"
                        else -> if (installed) "Update" else "Install"
                    }
                    when {
                        hasProvider -> statusRow(
                            "Skipii connected",
                            "Swipe right from your first Home page to browse your Skipii Home feed.",
                            ok = true,
                            fix = {},
                            onTap = { com.oneuiclone.home.leftpage.SkipiiFeedClient.openSkipii(this) },
                        )
                        installed -> statusRow(
                            "Update Skipii",
                            "Install the newest Skipii release so it can share your Home feed with Launchii.",
                            ok = false,
                            action = actionLabel,
                            fix = {
                                com.oneuiclone.home.leftpage.CompanionInstaller.install(
                                    this,
                                    com.oneuiclone.home.leftpage.CompanionInstaller.Target.SKIPII,
                                )
                            },
                        )
                        else -> statusRow(
                            "Skipii not installed",
                            "Download Skipii from GitHub to show your ad-free YouTube Home feed on the left page.",
                            ok = false,
                            action = actionLabel,
                            fix = {
                                com.oneuiclone.home.leftpage.CompanionInstaller.install(
                                    this,
                                    com.oneuiclone.home.leftpage.CompanionInstaller.Target.SKIPII,
                                )
                            },
                        )
                    }
                }
                else -> {
                    current?.addView(TextView(this).apply {
                        text = "Choose Google Discover or Skipii to show a feed when you swipe right from your first Home page."
                        setTextColor(sub); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        typeface = Fonts.ui(this@EditionSettingsPage, 400)
                        setPadding(dp(20f), 0, dp(20f), dp(14f))
                    })
                }
            }
        }
    }

    /** Phone outline with a minus-one card sliding from the left: 0 = Off, 1 = Google Discover, 2 = Skipii. */
    private fun drawLeftPage(c: Canvas, w: Float, h: Float, kind: Int, on: Boolean) {
        val ink = if (on) primary else sub
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = ink; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val inset = p.strokeWidth
        c.drawRoundRect(RectF(inset, inset, w - inset, h - inset), 9f * d, 9f * d, p)
        if (kind == 0) {
            val g = GlyphDrawable(Glyphs.BLOCK, ink, dp(24f))
            g.setBounds(0, 0, w.toInt(), h.toInt())
            g.draw(c)
            return
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ink }
        if (kind == 1) {
            // Google Discover: 4 dots + stacked card lines
            val cx = w * 0.5f
            val r = 2.6f * d
            fill.color = if (on) 0xFF4285F4.toInt() else ink; c.drawCircle(cx - 5f * d, h * 0.28f, r, fill)
            fill.color = if (on) 0xFFEA4335.toInt() else ink; c.drawCircle(cx + 5f * d, h * 0.28f, r * 0.85f, fill)
            fill.color = if (on) 0xFFFBBC05.toInt() else ink; c.drawCircle(cx + 5f * d, h * 0.39f, r * 0.95f, fill)
            fill.color = if (on) 0xFF34A853.toInt() else ink; c.drawCircle(cx - 5f * d, h * 0.39f, r * 0.8f, fill)
            fill.color = ink; fill.alpha = if (on) 140 else 95
            c.drawRoundRect(RectF(w * 0.18f, h * 0.52f, w * 0.82f, h * 0.68f), 4f * d, 4f * d, fill)
            c.drawRoundRect(RectF(w * 0.18f, h * 0.73f, w * 0.82f, h * 0.86f), 4f * d, 4f * d, fill)
        } else {
            // Skipii: red rounded pill with double-play + card below
            val pillRect = RectF(w * 0.22f, h * 0.22f, w * 0.78f, h * 0.48f)
            fill.color = if (on) 0xFFFF1E38.toInt() else ink
            fill.alpha = if (on) 255 else 180
            c.drawRoundRect(pillRect, 6f * d, 6f * d, fill)
            val tri = android.graphics.Path()
            val cy = pillRect.centerY()
            val hh = pillRect.height() * 0.24f
            val tw = pillRect.width() * 0.22f
            fun addTri(x: Float) { tri.moveTo(x, cy - hh); tri.lineTo(x + tw, cy); tri.lineTo(x, cy + hh); tri.close() }
            addTri(pillRect.left + pillRect.width() * 0.30f)
            addTri(pillRect.left + pillRect.width() * 0.52f)
            fill.color = if (on) Color.WHITE else cardColor
            fill.alpha = 255
            c.drawPath(tri, fill)
            fill.color = ink; fill.alpha = if (on) 140 else 95
            c.drawRoundRect(RectF(w * 0.18f, h * 0.56f, w * 0.82f, h * 0.72f), 4f * d, 4f * d, fill)
            c.drawRoundRect(RectF(w * 0.18f, h * 0.77f, w * 0.65f, h * 0.85f), 3f * d, 3f * d, fill)
        }
    }

    /**
     * Software update: mirrors Home's Update pill (AppUpdate, which stays on Home as it is). Tapping checks GitHub
     * right away (bypassing the 6-hour timer), or installs when a newer version is ready.
     */
    protected fun updateRow() {
        var manualCheck = false
        val trigger = {
            val busy = AppUpdate.isChecking || AppUpdate.phase == AppUpdate.Phase.Downloading || AppUpdate.phase == AppUpdate.Phase.Installing
            if (!busy) {
                if (AppUpdate.available != null) {
                    AppUpdate.install(this)
                } else {
                    manualCheck = true
                    AppUpdate.checkNow(this) { if (!isDestroyed) handler.post(updateTicker) }
                }
                handler.post(updateTicker)
            }
        }
        val refreshIcon = ImageView(this).apply {
            setImageDrawable(GlyphDrawable(Glyphs.REFRESH, sub, dp(20f)))
            scaleType = ImageView.ScaleType.CENTER
        }
        val spin = android.animation.ObjectAnimator.ofFloat(refreshIcon, View.ROTATION, 0f, 360f).apply {
            duration = 900L
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
        }
        val updateButton = pill("Update", glyph = Glyphs.DOWNLOAD) { trigger() }
        val actions = FrameLayout(this).apply {
            addView(refreshIcon, FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.END or Gravity.CENTER_VERTICAL))
            addView(updateButton, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36f), Gravity.END or Gravity.CENTER_VERTICAL))
        }
        val r = row("Software update", "", primary, actions, { trigger() })
        val summary = (r.getChildAt(0) as LinearLayout).getChildAt(1) as TextView
        updateShown = {
            val rel = AppUpdate.available
            val checking = AppUpdate.isChecking
            val busy = AppUpdate.phase == AppUpdate.Phase.Downloading || AppUpdate.phase == AppUpdate.Phase.Installing
            summary.text = when {
                checking -> "Checking for updates…"
                rel != null && AppUpdate.phase == AppUpdate.Phase.Downloading -> "Downloading version ${rel.version}… ${(AppUpdate.progress * 100).toInt()}%"
                rel != null && AppUpdate.phase == AppUpdate.Phase.Installing -> "Installing version ${rel.version}…"
                rel != null && AppUpdate.phase == AppUpdate.Phase.Failed -> "Couldn't update to version ${rel.version}. Tap Update to try again."
                rel != null -> "Version ${rel.version} is ready. The Update pill on Home does the same."
                AppUpdate.lastCheckFailed -> "Couldn't check for updates. Tap to try again."
                manualCheck && AppUpdate.lastCheckedAt > 0L -> "Up to date · checked just now"
                else -> "Up to date · tap to check"
            }
            updateButton.visibility = if (!checking && rel != null && !busy) View.VISIBLE else View.GONE
            refreshIcon.visibility = if (checking || (rel == null && !busy)) View.VISIBLE else View.GONE
            if (checking) {
                if (!spin.isStarted) spin.start()
            } else if (spin.isStarted) {
                spin.cancel()
                refreshIcon.rotation = 0f
            }
            checking || busy
        }
        handler.post(updateTicker)
    }

    /** Shows the update's state in the Software update row; true while checking, downloading, or installing. */
    private var updateShown: (() -> Boolean)? = null
    private val updateTicker = object : Runnable {
        override fun run() {
            if (isDestroyed) return
            if (updateShown?.invoke() == true) handler.postDelayed(this, 300)
        }
    }
}

internal fun editionSettings(app: String): List<SettingsIndex.Entry> = listOf(
    SettingsIndex.Entry("Left page", "Gestures", "Off, Google Discover or Skipii when swiping right from your first Home page", Glyphs.TOUCH, SettingsSectionActivity::class.java, SettingsSectionActivity.GESTURES, words = "discover google stories news feed skipii youtube minus one companion"),
    SettingsIndex.Entry("Software update", "About", "Check for or install the newest version of $app", Glyphs.INFO, SettingsSectionActivity::class.java, SettingsSectionActivity.ABOUT, words = "upgrade version github check"),
)
