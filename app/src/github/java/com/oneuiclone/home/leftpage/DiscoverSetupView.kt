package com.oneuiclone.home.leftpage

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.oneuiclone.home.ui.Fonts
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shown on the left page when Google Discover is selected, until the Launchii Discover companion
 * bridge (`app.launchii.discover`) is installed and connected.
 *
 * Lets the user download & install `LaunchiiDiscover.apk` from GitHub in one tap directly from the
 * left page, and automatically hands off to the real Google Discover overlay once installed.
 */
class DiscoverSetupView(
    context: Context,
    private val onRetryConnect: () -> Unit,
    private val onSwipeBackStart: () -> Unit,
    private val onSwipeBackMove: (Float) -> Unit,
    private val onSwipeBackEnd: (Float, Float) -> Unit,
    private val onSwipeBackCancel: () -> Unit,
) : FrameLayout(context) {

    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).roundToInt()

    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val primaryText get() = if (dark) 0xFFF5F6F8.toInt() else 0xFF141518.toInt()
    private val secondaryText get() = if (dark) 0xB8E5E8EE.toInt() else 0x9E1C1E24.toInt()
    private val surfaceBg get() = if (dark) 0xCC121318.toInt() else 0xD9F4F5F8.toInt()
    private val cardBg get() = if (dark) 0xCC1E2028.toInt() else 0xEBFFFFFF.toInt()
    private val accentColor: Int
        get() = try {
            context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
        } catch (_: Exception) {
            0xFF4285F4.toInt()
        }
    private val accentOnText get() = if (dark) 0xFF141518.toInt() else 0xFFFFFFFF.toInt()

    private val card: LinearLayout
    private val titleView: TextView
    private val bodyView: TextView
    private val actionBtn: TextView
    private val secondaryBtn: TextView

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var swipingBack = false
    private var vt: VelocityTracker? = null

    private val installerListener: () -> Unit = { syncState() }

    init {
        setBackgroundColor(surfaceBg)
        isClickable = true
        setPadding(dp(24f), dp(24f), dp(24f), dp(24f))

        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = pill(cardBg, dp(26f).toFloat())
            setPadding(dp(24f), dp(28f), dp(24f), dp(24f))
        }
        card.addView(DiscoverMark(context), LinearLayout.LayoutParams(dp(52f), dp(52f)))

        titleView = TextView(context).apply {
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Fonts.ui(context, 700)
            gravity = Gravity.CENTER
            setPadding(0, dp(16f), 0, dp(8f))
        }
        bodyView = TextView(context).apply {
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(context, 400)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2f).toFloat(), 1f)
            setPadding(0, 0, 0, dp(22f))
        }
        actionBtn = TextView(context).apply {
            setTextColor(accentOnText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Fonts.ui(context, 600)
            gravity = Gravity.CENTER
            background = pill(accentColor, dp(22f).toFloat())
            setPadding(dp(22f), dp(12f), dp(22f), dp(12f))
        }
        secondaryBtn = TextView(context).apply {
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Fonts.ui(context, 600)
            gravity = Gravity.CENTER
            setPadding(dp(16f), dp(12f), dp(16f), dp(4f))
            visibility = View.GONE
        }

        card.addView(titleView)
        card.addView(bodyView)
        card.addView(actionBtn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        card.addView(secondaryBtn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        syncState()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        CompanionInstaller.addListener(installerListener)
        syncState()
    }

    override fun onDetachedFromWindow() {
        CompanionInstaller.removeListener(installerListener)
        super.onDetachedFromWindow()
    }

    fun syncState() {
        setBackgroundColor(surfaceBg)
        card.background = pill(cardBg, dp(26f).toFloat())
        titleView.setTextColor(primaryText)
        bodyView.setTextColor(secondaryText)
        actionBtn.background = pill(accentColor, dp(22f).toFloat())
        actionBtn.setTextColor(accentOnText)
        secondaryBtn.setTextColor(primaryText)

        val googleOk = DiscoverOverlayClient.isGoogleAppInstalled(context)
        val bridgeInstalled = DiscoverOverlayClient.installedBridgePackage(context) != null
        val st = CompanionInstaller.state(CompanionInstaller.Target.DISCOVER_COMPANION)

        when {
            !googleOk -> {
                titleView.text = "Google app required"
                bodyView.text = "Install or enable the Google app on your phone to show Google Discover here."
                actionBtn.text = "Check again"
                actionBtn.setOnClickListener { onRetryConnect(); syncState() }
                secondaryBtn.visibility = View.GONE
            }
            bridgeInstalled -> {
                titleView.text = "Connecting to Google Discover…"
                bodyView.text = "The Launchii Discover companion is installed. Make sure Discover is turned on in the Google app's settings."
                actionBtn.text = "Reconnect"
                actionBtn.setOnClickListener { onRetryConnect() }
                secondaryBtn.text = "Open Google app"
                secondaryBtn.visibility = View.VISIBLE
                secondaryBtn.setOnClickListener {
                    context.packageManager.getLaunchIntentForPackage(DiscoverOverlayClient.GOOGLE_PKG)?.let {
                        context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            else -> {
                titleView.text = "Google Discover"
                bodyView.text = when (st.phase) {
                    CompanionInstaller.Phase.Failed -> "Download failed (${st.error ?: "try again"}). Launchii uses a tiny 16 KB companion app so Google Discover can connect."
                    else -> "Install the tiny Launchii Discover companion (~16 KB) so Launchii can show Google Discover on your left page."
                }
                actionBtn.text = when (st.phase) {
                    CompanionInstaller.Phase.Downloading -> "Downloading ${(st.progress * 100).roundToInt()}%…"
                    CompanionInstaller.Phase.Installing -> "Installing…"
                    CompanionInstaller.Phase.Failed -> "Retry download"
                    else -> "Download & install"
                }
                actionBtn.setOnClickListener {
                    CompanionInstaller.install(context, CompanionInstaller.Target.DISCOVER_COMPANION)
                }
                secondaryBtn.visibility = View.GONE
            }
        }
    }

    private fun addScreenVelocity(ev: MotionEvent) {
        val tracker = vt ?: VelocityTracker.obtain().also { vt = it }
        val screenEv = MotionEvent.obtain(ev)
        screenEv.setLocation(ev.rawX, ev.rawY)
        tracker.addMovement(screenEv)
        screenEv.recycle()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX; downY = ev.rawY; swipingBack = false
                vt?.recycle(); vt = null
                addScreenVelocity(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                addScreenVelocity(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (dx < -touchSlop && abs(dx) > abs(dy)) {
                    swipingBack = true
                    onSwipeBackStart()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vt?.recycle(); vt = null }
        }
        return swipingBack
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!swipingBack) return super.onTouchEvent(ev)
        addScreenVelocity(ev)
        val w = width.toFloat().coerceAtLeast(1f)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> onSwipeBackMove((1f + (ev.rawX - downX) / w).coerceIn(0f, 1f))
            MotionEvent.ACTION_UP -> {
                vt?.computeCurrentVelocity(1000)
                val vx = vt?.xVelocity ?: 0f
                val p = (1f + (ev.rawX - downX) / w).coerceIn(0f, 1f)
                swipingBack = false; vt?.recycle(); vt = null
                onSwipeBackEnd(p, vx)
            }
            MotionEvent.ACTION_CANCEL -> {
                swipingBack = false; vt?.recycle(); vt = null
                onSwipeBackCancel()
            }
        }
        return true
    }

    private fun pill(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }

    /** Minimal four-colour Google-style Discover spark emblem. */
    private class DiscoverMark(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val r = w * 0.17f
            p.color = 0xFF4285F4.toInt(); c.drawCircle(w * 0.30f, h * 0.34f, r * 1.15f, p)
            p.color = 0xFFEA4335.toInt(); c.drawCircle(w * 0.68f, h * 0.32f, r * 0.90f, p)
            p.color = 0xFFFBBC05.toInt(); c.drawCircle(w * 0.66f, h * 0.68f, r * 1.05f, p)
            p.color = 0xFF34A853.toInt(); c.drawCircle(w * 0.32f, h * 0.68f, r * 0.82f, p)
        }
    }
}
