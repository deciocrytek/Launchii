package com.oneuiclone.home.leftpage

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.oneuiclone.home.settings.GlyphDrawable
import com.oneuiclone.home.ui.Fonts
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Native Skipii Home page rendered directly on Launchii's minus-one page.
 *
 * Reads the user's real signed-in (or guest Top Videos) Home feed from `com.skipii` over
 * [SkipiiFeedClient], keeping all video extraction, playback and account storage inside Skipii
 * while giving Launchii 120 Hz native paging, blurred-wallpaper integration, and instant tap-to-play.
 */
class SkipiiFeedView(
    context: Context,
    private val onSwipeBackStart: () -> Unit,
    private val onSwipeBackMove: (Float) -> Unit,
    private val onSwipeBackEnd: (Float, Float) -> Unit,
    private val onSwipeBackCancel: () -> Unit,
) : FrameLayout(context) {

    companion object {
        // Material Rounded 24x24 vector paths matching Skipii's in-app icon set.
        private const val ICON_SEARCH =
            "M15.5,14 h-0.79 l-0.28,-0.27 c1.2,-1.4,1.82,-3.31,1.48,-5.34 c-0.47,-2.78,-2.79,-5,-5.59,-5.34 c-4.23,-0.52,-7.79,3.04,-7.27,7.27 c0.34,2.8,2.56,5.12,5.34,5.59 c2.03,0.34,3.94,-0.28,5.34,-1.48 l0.27,0.28 v0.79 l4.25,4.25 c0.41,0.41,1.08,0.41,1.49,0 c0.41,-0.41,0.41,-1.08,0,-1.49 L15.5,14 Z M9.5,14 C7.01,14,5,11.99,5,9.5 S7.01,5,9.5,5 S14,7.01,14,9.5 S11.99,14,9.5,14 Z"
        private const val ICON_OPEN_IN_NEW =
            "M18,19 H6 c-0.55,0,-1,-0.45,-1,-1 V6 c0,-0.55,0.45,-1,1,-1 h5 c0.55,0,1,-0.45,1,-1 s-0.45,-1,-1,-1 H5 c-1.11,0,-2,0.9,-2,2 v14 c0,1.1,0.9,2,2,2 h14 c1.1,0,2,-0.9,2,-2 v-6 c0,-0.55,-0.45,-1,-1,-1 s-1,0.45,-1,1 v5 c0,0.55,-0.45,1,-1,1 Z M14,4 c0,0.55,0.45,1,1,1 h2.59 l-9.13,9.13 c-0.39,0.39,-0.39,1.02,0,1.41 c0.39,0.39,1.02,0.39,1.41,0 L19,6.41 V9 c0,0.55,0.45,1,1,1 s1,-0.45,1,-1 V4 c0,-0.55,-0.45,-1,-1,-1 h-5 c-0.55,0,-1,0.45,-1,1 Z"

        // Matches Skipii's in-app page vignette (Header.kt / MainActivity.kt): 12-stop smoothstep ramp peaking at 76%.
        private const val VIGNETTE_ALPHA = 0.76f
        private const val VIGNETTE_STOPS = 12
        private const val TOP_VIGNETTE_EXTRA_DP = 72f
        private const val BOTTOM_VIGNETTE_EXTRA_DP = 130f

        private val imagePool = Executors.newFixedThreadPool(4)
        private val feedIo = Executors.newSingleThreadExecutor()
        private val imageCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
        private val main = Handler(Looper.getMainLooper())
    }

    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).roundToInt()

    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val primaryText get() = if (dark) 0xFFF5F6F8.toInt() else 0xFF141518.toInt()
    private val secondaryText get() = if (dark) 0xB8E5E8EE.toInt() else 0x9E1C1E24.toInt()
    private val surfaceBg get() = if (dark) 0xCC121318.toInt() else 0xD9F4F5F8.toInt()
    private val cardBg get() = if (dark) 0xB81E2028.toInt() else 0xE6FFFFFF.toInt()
    private val pillBg get() = if (dark) 0x33FFFFFF else 0x1A000000
    private val accentColor: Int
        get() = try {
            context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
        } catch (_: Exception) {
            0xFFFF2442.toInt()
        }
    private val accentOnText: Int get() = if (dark) 0xFF141518.toInt() else 0xFFFFFFFF.toInt()
    private val refreshContainerColor: Int
        get() = try {
            context.getColor(if (dark) android.R.color.system_accent1_700 else android.R.color.system_accent1_100)
        } catch (_: Exception) {
            if (dark) 0xFF282B36.toInt() else 0xFFFFFFFF.toInt()
        }
    private val refreshIndicatorColor: Int
        get() = try {
            context.getColor(if (dark) android.R.color.system_accent1_100 else android.R.color.system_accent1_700)
        } catch (_: Exception) {
            if (dark) 0xFFF5F6F8.toInt() else 0xFFFF2442.toInt()
        }

    private val swipeRefresh: SwipeRefreshLayout
    private val recycler: RecyclerView
    private val topVignette: VignetteView
    private val bottomVignette: VignetteView
    private val stateContainer: FrameLayout
    private val adapter = FeedAdapter()

    private var videos: MutableList<SkipiiFeedClient.Video> = ArrayList()
    private var nextToken: String? = null
    private var loading = false
    private var loadingMore = false
    private var lastAttemptAt = 0L
    private var allowTopSignedOut = false
    private var requestSerial = 0
    private var topInset = 0
    private var bottomInset = 0

    // Horizontal swipe-back to Home tracking
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var swipingBack = false
    private var verticalDrag = false
    private var vt: VelocityTracker? = null

    private val installerListener: () -> Unit = {
        if (stateContainer.visibility == View.VISIBLE) {
            val st = CompanionInstaller.state(CompanionInstaller.Target.SKIPII)
            if (st.phase == CompanionInstaller.Phase.Installed) {
                load(fresh = false)
            } else {
                refreshInstallButtonIfShown()
            }
        }
    }
    private var activeInstallBtn: TextView? = null
    private var activeInstallModeUpdate = false

    init {
        setBackgroundColor(surfaceBg)
        isClickable = true

        // Full-page scrolling RecyclerView (header scrolls with the feed) wrapped in Material pull-to-refresh.
        recycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            clipToPadding = false
            setPadding(0, 0, 0, dp(56f))
            this.adapter = this@SkipiiFeedView.adapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    updateTopVignette()
                    if (dy <= 0 || loading || loadingMore || nextToken == null) return
                    val lm = rv.layoutManager as? LinearLayoutManager ?: return
                    val last = lm.findLastVisibleItemPosition()
                    if (last >= videos.size - 3) loadMore()
                }
            })
        }

        swipeRefresh = SwipeRefreshLayout(context).apply {
            setProgressBackgroundColorSchemeColor(refreshContainerColor)
            setColorSchemeColors(refreshIndicatorColor)
            setProgressViewOffset(true, dp(8f), dp(64f))
            isEnabled = false
            setOnRefreshListener {
                if (loading) return@setOnRefreshListener
                load(fresh = true)
            }
            addView(recycler, ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        addView(swipeRefresh, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Top & bottom page vignettes matching the Skipii app: smoothstep fade of the surface
        // color behind the status bar (fading in as the header scrolls away) and over the bottom edge.
        topVignette = VignetteView(context, opaqueAtTop = true).apply {
            setBaseColor(surfaceBg)
            alpha = 0f
        }
        addView(
            topVignette,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(TOP_VIGNETTE_EXTRA_DP / 2f), Gravity.TOP),
        )

        bottomVignette = VignetteView(context, opaqueAtTop = false).apply {
            setBaseColor(surfaceBg)
            visibility = View.GONE
        }
        addView(
            bottomVignette,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(BOTTOM_VIGNETTE_EXTRA_DP), Gravity.BOTTOM),
        )

        // Overlay for initial loading / install / sign-in / error states, positioned below the header.
        stateContainer = FrameLayout(context).apply {
            visibility = View.GONE
            setPadding(dp(24f), dp(12f), dp(24f), dp(24f))
        }
        addView(stateContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            topMargin = dp(72f)
        })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        CompanionInstaller.addListener(installerListener)
    }

    override fun onDetachedFromWindow() {
        CompanionInstaller.removeListener(installerListener)
        super.onDetachedFromWindow()
    }

    fun applyInsets(top: Int, bottom: Int) {
        topInset = top
        bottomInset = bottom
        recycler.setPadding(0, top, 0, bottom + dp(56f))
        swipeRefresh.setProgressViewOffset(true, top + dp(8f), top + dp(64f))
        (topVignette.layoutParams as LayoutParams).height = (top + dp(TOP_VIGNETTE_EXTRA_DP)) / 2
        topVignette.requestLayout()
        (bottomVignette.layoutParams as LayoutParams).height = bottom + dp(BOTTOM_VIGNETTE_EXTRA_DP)
        bottomVignette.requestLayout()
        (stateContainer.layoutParams as LayoutParams).topMargin = top + dp(72f)
        stateContainer.setPadding(dp(24f), dp(12f), dp(24f), bottom + dp(24f))
        stateContainer.requestLayout()
        updateTopVignette()
    }

    /**
     * Loads the initial feed once when empty (e.g. cold open or returning after signing in / installing).
     * Never auto-refreshes an already-loaded feed: recommendations stay put until the user pulls to refresh.
     */
    fun onPageShown() {
        if (loading || videos.isNotEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (lastAttemptAt != 0L && now - lastAttemptAt < 1500L) return
        load(fresh = false)
    }

    fun onUiModeChanged() {
        setBackgroundColor(surfaceBg)
        topVignette.setBaseColor(surfaceBg)
        bottomVignette.setBaseColor(surfaceBg)
        swipeRefresh.setProgressBackgroundColorSchemeColor(refreshContainerColor)
        swipeRefresh.setColorSchemeColors(refreshIndicatorColor)
        adapter.notifyDataSetChanged()
    }

    private fun updateVignettesForFeedState() {
        val showFeedVignette = videos.isNotEmpty() && stateContainer.visibility != View.VISIBLE
        bottomVignette.visibility = if (showFeedVignette) View.VISIBLE else View.GONE
        updateTopVignette()
    }

    private fun updateTopVignette() {
        if (videos.isEmpty() || stateContainer.visibility == View.VISIBLE) {
            topVignette.alpha = 0f
            return
        }
        val headerVh = recycler.findViewHolderForAdapterPosition(0)
        if (headerVh == null) {
            val lm = recycler.layoutManager as? LinearLayoutManager
            topVignette.alpha = if (lm != null && lm.findFirstVisibleItemPosition() > 0) 1f else 0f
            return
        }
        val headerView = headerVh.itemView
        val headerSpan = (topInset + headerView.height).coerceAtLeast(1)
        val scrolled = (topInset - headerView.top).coerceAtLeast(0)
        topVignette.alpha = (scrolled.toFloat() / headerSpan.toFloat()).coerceIn(0f, 1f)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun circleButton(iconView: ImageView, description: String, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            background = pillDrawable(pillBg, dp(21f).toFloat())
            contentDescription = description
            isClickable = true
            isFocusable = true
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                }
                false
            }
            setOnClickListener { onClick() }
            addView(iconView, LayoutParams(dp(22f), dp(22f), Gravity.CENTER))
        }

    private fun load(fresh: Boolean) {
        if (loading) return
        loading = true
        loadingMore = false
        lastAttemptAt = SystemClock.elapsedRealtime()
        val serial = ++requestSerial
        if (videos.isEmpty()) {
            swipeRefresh.isRefreshing = false
            showLoadingState()
        } else if (fresh) {
            swipeRefresh.isRefreshing = true
        }

        val allowTop = allowTopSignedOut
        feedIo.execute {
            val resp = SkipiiFeedClient.loadHome(
                context = context,
                next = null,
                chipToken = null,
                fresh = fresh,
                allowTop = allowTop,
            )
            main.post {
                if (serial != requestSerial) return@post
                loading = false
                swipeRefresh.isRefreshing = false
                handleInitialResponse(resp)
            }
        }
    }

    private fun loadMore() {
        val token = nextToken ?: return
        if (loading || loadingMore) return
        loadingMore = true
        adapter.showFooter = true
        val serial = requestSerial
        feedIo.execute {
            val resp = SkipiiFeedClient.loadHome(context = context, next = token)
            main.post {
                if (serial != requestSerial) return@post
                loadingMore = false
                adapter.showFooter = false
                if (resp.ok && resp.videos.isNotEmpty()) {
                    val existing = videos.mapTo(HashSet()) { it.id }
                    val added = resp.videos.filter { it.id !in existing }
                    if (added.isNotEmpty()) {
                        val start = 1 + videos.size
                        videos.addAll(added)
                        adapter.notifyItemRangeInserted(start, added.size)
                    }
                    nextToken = resp.next
                } else {
                    nextToken = null
                }
            }
        }
    }

    private fun handleInitialResponse(resp: SkipiiFeedClient.FeedResponse) {
        if (!resp.installed) {
            videos.clear(); adapter.notifyDataSetChanged()
            showInstallCard(updateOnly = false)
            return
        }
        if (!resp.providerAvailable) {
            videos.clear(); adapter.notifyDataSetChanged()
            showInstallCard(updateOnly = true)
            return
        }
        if (!resp.ok) {
            if (videos.isEmpty()) showErrorCard(resp.error ?: "Couldn't load Skipii feed")
            return
        }
        if (!resp.signedIn && !resp.guest && !allowTopSignedOut) {
            videos.clear(); adapter.notifyDataSetChanged()
            showSignedOutCard()
            return
        }

        stateContainer.visibility = View.GONE
        swipeRefresh.isEnabled = true

        videos.clear()
        videos.addAll(resp.videos)
        nextToken = resp.next
        adapter.showFooter = false
        adapter.notifyDataSetChanged()
        recycler.scrollToPosition(0)

        if (videos.isEmpty()) {
            showErrorCard("No videos to show right now.")
        } else {
            updateVignettesForFeedState()
            recycler.post { updateTopVignette() }
        }
    }

    private fun showLoadingState() {
        activeInstallBtn = null
        swipeRefresh.isEnabled = false
        stateContainer.removeAllViews()
        stateContainer.visibility = View.VISIBLE
        updateVignettesForFeedState()
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        box.addView(ProgressBar(context), LinearLayout.LayoutParams(dp(36f), dp(36f)))
        box.addView(TextView(context).apply {
            text = "Loading Skipii…"
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(context, 500)
            setPadding(0, dp(12f), 0, 0)
        })
        stateContainer.addView(box, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    private fun showSignedOutCard() {
        activeInstallBtn = null
        swipeRefresh.isEnabled = false
        stateContainer.removeAllViews()
        stateContainer.visibility = View.VISIBLE
        updateVignettesForFeedState()
        val card = statusCard(
            title = "Sign in to Skipii",
            body = "Sign in with Google inside Skipii to see your personal YouTube recommendations here.",
            primaryLabel = "Open Skipii",
            onPrimary = { SkipiiFeedClient.openSkipii(context) },
            secondaryLabel = "Browse Top Videos",
            onSecondary = {
                allowTopSignedOut = true
                load(fresh = false)
            },
        )
        stateContainer.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    private fun showInstallCard(updateOnly: Boolean) {
        activeInstallModeUpdate = updateOnly
        swipeRefresh.isEnabled = false
        stateContainer.removeAllViews()
        stateContainer.visibility = View.VISIBLE
        updateVignettesForFeedState()
        val card = statusCard(
            title = if (updateOnly) "Update Skipii" else "Install Skipii",
            body = if (updateOnly) {
                "Your installed version of Skipii needs an update to share your Home feed with Launchii."
            } else {
                "Install Skipii to browse your ad-free YouTube Home feed right on your left Home page."
            },
            primaryLabel = if (updateOnly) "Download latest Skipii" else "Download & install Skipii",
            onPrimary = { CompanionInstaller.install(context, CompanionInstaller.Target.SKIPII) },
            secondaryLabel = if (updateOnly) "Open Skipii" else null,
            onSecondary = if (updateOnly) ({ SkipiiFeedClient.openSkipii(context) }) else null,
            capturePrimary = { activeInstallBtn = it },
        )
        refreshInstallButtonIfShown()
        stateContainer.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    private fun refreshInstallButtonIfShown() {
        val btn = activeInstallBtn ?: return
        val st = CompanionInstaller.state(CompanionInstaller.Target.SKIPII)
        btn.text = when (st.phase) {
            CompanionInstaller.Phase.Downloading -> "Downloading ${(st.progress * 100).roundToInt()}%…"
            CompanionInstaller.Phase.Installing -> "Installing…"
            CompanionInstaller.Phase.Failed -> "Retry download"
            else -> if (activeInstallModeUpdate) "Download latest Skipii" else "Download & install Skipii"
        }
    }

    private fun showErrorCard(message: String) {
        activeInstallBtn = null
        swipeRefresh.isEnabled = true
        stateContainer.removeAllViews()
        stateContainer.visibility = View.VISIBLE
        updateVignettesForFeedState()
        val card = statusCard(
            title = "Couldn't load Skipii",
            body = message,
            primaryLabel = "Try again",
            onPrimary = { load(fresh = false) },
            secondaryLabel = "Open Skipii",
            onSecondary = { SkipiiFeedClient.openSkipii(context) },
        )
        stateContainer.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    private fun statusCard(
        title: String,
        body: String,
        primaryLabel: String,
        onPrimary: () -> Unit,
        secondaryLabel: String? = null,
        onSecondary: (() -> Unit)? = null,
        capturePrimary: ((TextView) -> Unit)? = null,
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = pillDrawable(cardBg, dp(24f).toFloat())
        setPadding(dp(24f), dp(28f), dp(24f), dp(24f))

        addView(SkipiiBrandMark(context), LinearLayout.LayoutParams(dp(48f), dp(36f)))
        addView(TextView(context).apply {
            text = title
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Fonts.ui(context, 700)
            gravity = Gravity.CENTER
            setPadding(0, dp(16f), 0, dp(8f))
        })
        addView(TextView(context).apply {
            text = body
            setTextColor(secondaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Fonts.ui(context, 400)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2f).toFloat(), 1f)
            setPadding(0, 0, 0, dp(20f))
        })
        val primaryBtn = TextView(context).apply {
            text = primaryLabel
            setTextColor(accentOnText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Fonts.ui(context, 600)
            gravity = Gravity.CENTER
            background = pillDrawable(accentColor, dp(22f).toFloat())
            setPadding(dp(22f), dp(12f), dp(22f), dp(12f))
            setOnClickListener { onPrimary() }
        }
        capturePrimary?.invoke(primaryBtn)
        addView(primaryBtn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        if (secondaryLabel != null && onSecondary != null) {
            addView(TextView(context).apply {
                text = secondaryLabel
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Fonts.ui(context, 600)
                gravity = Gravity.CENTER
                setPadding(dp(18f), dp(12f), dp(18f), dp(6f))
                setOnClickListener { onSecondary() }
            }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
        }
    }

    // ---------------- swipe left to close back to Home ----------------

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
                downX = ev.rawX
                downY = ev.rawY
                swipingBack = false
                verticalDrag = false
                vt?.recycle(); vt = null
                addScreenVelocity(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                addScreenVelocity(ev)
                if (!verticalDrag) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (dx < -touchSlop && abs(dx) > abs(dy) * 1.15f) {
                        swipingBack = true
                        onSwipeBackStart()
                        return true
                    } else if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        verticalDrag = true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                verticalDrag = false
                vt?.recycle(); vt = null
            }
        }
        return swipingBack
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!swipingBack) return super.onTouchEvent(ev)
        addScreenVelocity(ev)
        val w = width.toFloat().coerceAtLeast(1f)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val p = (1f + dx / w).coerceIn(0f, 1f)
                onSwipeBackMove(p)
            }
            MotionEvent.ACTION_UP -> {
                vt?.computeCurrentVelocity(1000)
                val vx = vt?.xVelocity ?: 0f
                val dx = ev.rawX - downX
                val p = (1f + dx / w).coerceIn(0f, 1f)
                swipingBack = false
                verticalDrag = false
                vt?.recycle(); vt = null
                onSwipeBackEnd(p, vx)
            }
            MotionEvent.ACTION_CANCEL -> {
                swipingBack = false
                verticalDrag = false
                vt?.recycle(); vt = null
                onSwipeBackCancel()
            }
        }
        return true
    }

    // ---------------- RecyclerView adapter ----------------

    private inner class FeedAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val TYPE_HEADER = 0
        private val TYPE_VIDEO = 1
        private val TYPE_FOOTER = 2

        var showFooter = false
            set(v) {
                if (field == v) return
                field = v
                val footerPos = 1 + videos.size
                if (v) notifyItemInserted(footerPos) else notifyItemRemoved(footerPos)
            }

        override fun getItemCount(): Int = 1 + videos.size + if (showFooter) 1 else 0

        override fun getItemViewType(position: Int): Int = when {
            position == 0 -> TYPE_HEADER
            position <= videos.size -> TYPE_VIDEO
            else -> TYPE_FOOTER
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
            TYPE_HEADER -> HeaderVH(context)
            TYPE_FOOTER -> {
                val box = FrameLayout(context).apply {
                    setPadding(0, dp(14f), 0, dp(18f))
                    layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                    addView(ProgressBar(context), LayoutParams(dp(28f), dp(28f), Gravity.CENTER))
                }
                object : RecyclerView.ViewHolder(box) {}
            }
            else -> VideoVH(context)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is HeaderVH -> holder.bind()
                is VideoVH -> {
                    val idx = position - 1
                    if (idx in videos.indices) holder.bind(videos[idx])
                }
            }
        }
    }

    private inner class HeaderVH(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
        private val bar = itemView as LinearLayout
        private val titleView: TextView
        private val searchBtn: FrameLayout
        private val searchIcon: ImageView
        private val openBtn: FrameLayout
        private val openIcon: ImageView

        init {
            bar.orientation = LinearLayout.HORIZONTAL
            bar.gravity = Gravity.CENTER_VERTICAL
            bar.setPadding(dp(18f), dp(10f), dp(14f), dp(12f))
            bar.layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)

            val brand = SkipiiBrandMark(ctx)
            bar.addView(brand, LinearLayout.LayoutParams(dp(34f), dp(26f)))

            titleView = TextView(ctx).apply {
                text = "Skipii"
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
                typeface = Fonts.ui(ctx, 700)
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), 0, dp(8f), 0)
            }
            bar.addView(titleView, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

            searchIcon = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER }
            searchBtn = circleButton(searchIcon, "Search Skipii") { SkipiiFeedClient.openSearch(context) }
            bar.addView(searchBtn, LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { marginEnd = dp(10f) })

            openIcon = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER }
            openBtn = circleButton(openIcon, "Open Skipii") { SkipiiFeedClient.openSkipii(context) }
            bar.addView(openBtn, LinearLayout.LayoutParams(dp(42f), dp(42f)))
        }

        fun bind() {
            titleView.setTextColor(primaryText)

            val btnRadius = dp(21f).toFloat()
            val iconSize = dp(22f)
            searchBtn.background = pillDrawable(pillBg, btnRadius)
            openBtn.background = pillDrawable(pillBg, btnRadius)
            searchIcon.setImageDrawable(GlyphDrawable(ICON_SEARCH, primaryText, iconSize))
            openIcon.setImageDrawable(GlyphDrawable(ICON_OPEN_IN_NEW, primaryText, iconSize))
        }
    }

    private inner class VideoVH(ctx: Context) : RecyclerView.ViewHolder(LinearLayout(ctx)) {
        private val card = itemView as LinearLayout
        private val thumbFrame: AspectFrame
        private val thumbImage: ImageView
        private val badgeView: TextView
        private val progressTrack: View
        private val progressFill: View
        private val avatarView: ImageView
        private val avatarFallback: TextView
        private val titleView: TextView
        private val metaView: TextView

        private var boundThumbUrl: String? = null
        private var boundAvatarUrl: String? = null

        init {
            card.orientation = LinearLayout.VERTICAL
            card.background = pillDrawable(cardBg, dp(20f).toFloat())
            card.setPadding(dp(10f), dp(10f), dp(10f), dp(12f))
            card.layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(14f)
                marginEnd = dp(14f)
                bottomMargin = dp(12f)
            }

            thumbFrame = AspectFrame(ctx).apply {
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(14f).toFloat())
                    }
                }
                setBackgroundColor(if (dark) 0xFF23262F.toInt() else 0xFFE3E6EC.toInt())
            }
            thumbImage = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            thumbFrame.addView(thumbImage, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

            badgeView = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Fonts.ui(ctx, 700)
                setPadding(dp(7f), dp(2.5f), dp(7f), dp(2.5f))
            }
            thumbFrame.addView(badgeView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(8f)
                bottomMargin = dp(8f)
            })

            progressTrack = View(ctx).apply { setBackgroundColor(0x55FFFFFF); visibility = View.GONE }
            progressFill = View(ctx).apply { setBackgroundColor(0xFFFF2442.toInt()); visibility = View.GONE }
            thumbFrame.addView(progressTrack, LayoutParams(LayoutParams.MATCH_PARENT, dp(3f), Gravity.BOTTOM))
            thumbFrame.addView(progressFill, LayoutParams(0, dp(3f), Gravity.BOTTOM or Gravity.START))

            card.addView(thumbFrame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(dp(4f), dp(10f), dp(4f), 0)
            }
            val avatarBox = FrameLayout(ctx).apply {
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
                setBackgroundColor(if (dark) 0xFF2D313D.toInt() else 0xFFDCE0E8.toInt())
            }
            avatarFallback = TextView(ctx).apply {
                gravity = Gravity.CENTER
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Fonts.ui(ctx, 700)
            }
            avatarView = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            avatarBox.addView(avatarFallback, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            avatarBox.addView(avatarView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            row.addView(avatarBox, LinearLayout.LayoutParams(dp(36f), dp(36f)).apply {
                marginEnd = dp(10f)
                topMargin = dp(2f)
            })

            val textCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            titleView = TextView(ctx).apply {
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Fonts.ui(ctx, 600)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(1.5f).toFloat(), 1f)
            }
            metaView = TextView(ctx).apply {
                setTextColor(secondaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Fonts.ui(ctx, 400)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(3f), 0, 0)
            }
            textCol.addView(titleView)
            textCol.addView(metaView)
            row.addView(textCol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            card.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        fun bind(v: SkipiiFeedClient.Video) {
            card.background = pillDrawable(cardBg, dp(20f).toFloat())
            titleView.setTextColor(primaryText)
            metaView.setTextColor(secondaryText)
            titleView.text = v.title
            metaView.text = SkipiiFeedClient.formatMeta(v)

            // Badge
            when {
                v.live -> {
                    badgeView.text = "LIVE"
                    badgeView.background = pillDrawable(0xE6E52130.toInt(), dp(6f).toFloat())
                    badgeView.visibility = View.VISIBLE
                }
                v.upcoming -> {
                    badgeView.text = "UPCOMING"
                    badgeView.background = pillDrawable(0xCC181A20.toInt(), dp(6f).toFloat())
                    badgeView.visibility = View.VISIBLE
                }
                v.durationSec > 0L -> {
                    badgeView.text = SkipiiFeedClient.formatDuration(v.durationSec)
                    badgeView.background = pillDrawable(0xCC121318.toInt(), dp(6f).toFloat())
                    badgeView.visibility = View.VISIBLE
                }
                else -> badgeView.visibility = View.GONE
            }

            // Watch progress bar
            if (v.resumeRatio > 0.02f) {
                progressTrack.visibility = View.VISIBLE
                progressFill.visibility = View.VISIBLE
                thumbFrame.post {
                    val w = (thumbFrame.width * v.resumeRatio).roundToInt().coerceAtLeast(dp(4f))
                    progressFill.layoutParams = (progressFill.layoutParams as LayoutParams).apply { width = w }
                }
            } else {
                progressTrack.visibility = View.GONE
                progressFill.visibility = View.GONE
            }

            // Thumbnail
            val thumbUrl = v.thumbnail ?: "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg"
            boundThumbUrl = thumbUrl
            loadImage(thumbUrl, thumbImage) { boundThumbUrl == thumbUrl }

            // Avatar
            avatarFallback.text = v.channel.trim().firstOrNull()?.uppercase() ?: "S"
            val avUrl = v.avatar
            boundAvatarUrl = avUrl
            if (avUrl != null) {
                avatarView.visibility = View.VISIBLE
                loadImage(avUrl, avatarView) { boundAvatarUrl == avUrl }
            } else {
                avatarView.setImageDrawable(null)
                avatarView.visibility = View.GONE
            }

            card.setOnClickListener {
                card.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).withEndAction {
                    card.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }.start()
                SkipiiFeedClient.openVideo(context, v.id)
            }
        }
    }

    private fun loadImage(url: String, target: ImageView, stillMatches: () -> Boolean) {
        val cached = imageCache.get(url)
        if (cached != null) {
            target.alpha = 1f
            target.setImageBitmap(cached)
            return
        }
        target.setImageDrawable(null)
        imagePool.execute {
            val bmp = runCatching {
                val c = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 10000
                    instanceFollowRedirects = true
                }
                try {
                    if (c.responseCode != 200) null
                    else c.inputStream.use { BitmapFactory.decodeStream(it) }
                } finally {
                    c.disconnect()
                }
            }.getOrNull() ?: return@execute
            imageCache.put(url, bmp)
            main.post {
                if (!stillMatches()) return@post
                target.alpha = 0f
                target.setImageBitmap(bmp)
                target.animate().alpha(1f).setDuration(160).start()
            }
        }
    }

    private fun pillDrawable(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    /**
     * Smoothstep vertical vignette matching Skipii's `vignetteBrush` (Header.kt):
     * fades the page surface RGB from [VIGNETTE_ALPHA] to 0 over [VIGNETTE_STOPS] stops so
     * both ends have zero slope and no hard edge line is ever visible. Touch-transparent.
     */
    private class VignetteView(
        ctx: Context,
        private val opaqueAtTop: Boolean,
    ) : View(ctx) {
        private val paint = Paint(Paint.DITHER_FLAG)
        private var rgb = 0

        init {
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun setBaseColor(color: Int) {
            rgb = color and 0x00FFFFFF
            rebuildShader(height)
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (h != oldh || paint.shader == null) rebuildShader(h)
        }

        private fun rebuildShader(h: Int) {
            if (h <= 0) {
                paint.shader = null
                return
            }
            val colors = IntArray(VIGNETTE_STOPS + 1)
            val positions = FloatArray(VIGNETTE_STOPS + 1)
            for (i in 0..VIGNETTE_STOPS) {
                val t = i / VIGNETTE_STOPS.toFloat()
                val s = if (opaqueAtTop) 1f - t else t
                val alpha = (VIGNETTE_ALPHA * s * s * (3f - 2f * s) * 255f).roundToInt().coerceIn(0, 255)
                colors[i] = (alpha shl 24) or rgb
                positions[i] = t
            }
            paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), colors, positions, Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            if (paint.shader != null && width > 0 && height > 0) {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
        }
    }

    /** 16:9 thumbnail frame. */
    private class AspectFrame(ctx: Context) : FrameLayout(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = max(1, (w * 9f / 16f).roundToInt())
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
            )
        }
    }

    /** Skipii red rounded brand mark with double-play fast-forward triangles. */
    private class SkipiiBrandMark(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF1E38.toInt() }
        private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val rect = RectF()
        private val tri = Path()

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, h * 0.34f, h * 0.34f, bgPaint)

            val cy = h * 0.5f
            val halfH = h * 0.24f
            val triW = w * 0.20f
            val x1 = w * 0.31f
            val x2 = w * 0.52f
            drawTri(canvas, x1, cy, triW, halfH)
            drawTri(canvas, x2, cy, triW, halfH)
        }

        private fun drawTri(c: Canvas, x: Float, cy: Float, tw: Float, hh: Float) {
            tri.reset()
            tri.moveTo(x, cy - hh)
            tri.lineTo(x + tw, cy)
            tri.lineTo(x, cy + hh)
            tri.close()
            c.drawPath(tri, fgPaint)
        }
    }
}
