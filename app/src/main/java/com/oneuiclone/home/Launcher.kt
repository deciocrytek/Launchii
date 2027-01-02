package com.oneuiclone.home

import com.oneuiclone.home.settings.beforeContactsAccess
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.graphics.RectF
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.Toast
import com.oneuiclone.home.debug.AnimLog
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.widgets.WidgetPalette
import com.oneuiclone.home.widgets.WidgetStyles
import com.oneuiclone.home.model.AppInfo
import com.oneuiclone.home.model.AppKey
import com.oneuiclone.home.model.AppRepository
import com.oneuiclone.home.model.Container
import com.oneuiclone.home.model.HomeItem
import com.oneuiclone.home.model.WorkspaceModel
import com.oneuiclone.home.motion.Easing
import com.oneuiclone.home.ui.BackgroundController
import com.oneuiclone.home.ui.CellLayout
import com.oneuiclone.home.ui.FolderIconView
import com.oneuiclone.home.ui.HomeSearchButton
import com.oneuiclone.home.ui.IconSource
import com.oneuiclone.home.ui.IconView
import com.oneuiclone.home.ui.LargeFolderIconView
import com.oneuiclone.home.ui.PageIndicator
import com.oneuiclone.home.ui.PagedView
import com.oneuiclone.home.ui.ScrimView
import com.oneuiclone.home.ui.SearchPill
import com.oneuiclone.home.ui.StateController
import androidx.core.view.doOnLayout
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Whether app closes zoom the launcher's wallpaper copy out. Off: they leave the real wallpaper to the system, as they
 * always did for a wallpaper set from another app (no copy). The copy is drawn in the launcher window, which the
 * system fades in during the close, so it cross-dissolved with the real wallpaper at another zoom (a double image).
 * The open zoom is kept (the user likes it). Set to true for the 0.139 close; 0.158 tried that again and the user
 * chose to leave the close to the Pixel (0.159), even though the Pixel draws no wallpaper zoom of its own.
 */
private const val CLOSE_ZOOMS_WALLPAPER = false
/**
 * Whether Home also plays the close zoom for apps it didn't open (Recents, a quick switch, a notification), as in
 * 0.156. 0.160 switched it off as a test: the Pixel still drew no wallpaper zoom on closes, so it wasn't the cause.
 */
private const val RECENTS_CLOSE_ZOOM = true
/** Home shrink + wallpaper zoom when an app is opened. */
private const val OPEN_ZOOM_MS = 280L
private const val OPEN_SCALE = 0.85f
/** How far Home shrinks while a launch is held for a close to finish (half the open zoom). */
private const val OPEN_HOLD_SCALE = 0.925f
/** Longest a system close into Home is assumed to run, and longest a launch tapped during one waits for it. */
private const val CLOSE_MAX_MS = 1200L
private const val LAUNCH_WAIT_MS = 400L
/** Longest the close zoom waits for Home to be put back on screen, on phones that never send a gesture contract. */
private const val RETURN_WAIT_MS = 2000L
private const val KEY_CONTRACT_SEEN = "contract_seen"
private const val KEY_SLOW_RETURN = "slow_return"
private const val KEY_SLOW_STREAK = "slow_return_streak"
/** Slow full first frames back in a row before returns count as slow. */
private const val SLOW_RETURN_STREAK = 3
/** A full first frame back slower than this marks returns on this phone as slow (half of it clears the mark). */
private const val SLOW_RETURN_MS = 350L
/** Longest Home stays empty waiting for its first frame back to be drawn. */
private const val LIGHT_FRAME_MAX_MS = 1000L
/**
 * Home-button close: longest Home's wallpaper copy covers for the hidden real one (the close normally finishes in
 * ~225 ms; enter-complete came up to ~770 ms after the home intent on the Pixel), and its fade off the real one.
 */
private const val COVER_MAX_MS = 1500L
private const val COVER_FADE_MS = 150L
/** A launch within this long of the Home press keeps the copy until then (the slide is 225 ms, plus start latency). */
private const val COVER_AFTER_LAUNCH_MS = 600L
/**
 * Home-button close, Home's drop (round 3 A2a, all of Home at once): from [DROP_UP] × screen width above, on a
 * stiffness 400 / damping 0.66 spring (~1.5 dp bounce; 0.223 had 340 / 0.62, user: "speed up the ending a little"), after [DROP_DELAY_MS]; scale 0.97 → 1 and blur ([DROP_BLUR] × width, a sigma) → sharp
 * over [DROP_FOCUS_MS]; alpha 0.55 → 1 over [DROP_FADE_MS]. The mockup was 286 px wide: 18 px up, 6 px blur.
 */
private const val DROP_UP = 18f / 286f
private const val DROP_BLUR = 6f / 286f
private const val DROP_SCALE = 0.03f
private const val DROP_STIFFNESS = 400f
private const val DROP_DAMPING = 0.66f
private const val DROP_FOCUS_MS = 230f
private const val DROP_FADE_MS = 140f
private const val DROP_ALPHA = 0.55f
private const val DROP_MS = 440L
/**
 * Home holds its start pose this long before dropping. On the Pixel (user recording 6856.mp4, two closes, same
 * timing) the home intent reaches Home ~65 ms before the system starts sliding the app away, and the slide only
 * uncovers the middle of the screen ~100 ms in: a drop started at the intent was ~95 % sharp and nearly landed
 * before most of Home showed. Started here (~35 ms into the slide, as the top row shows) its focus and bounce
 * play while Home is being uncovered and just after.
 */
private const val DROP_DELAY_MS = 100L
/** Zoom In open: crisp stock-launcher spring (≈ 96 % open by 190 ms, subtle overshoot) and Home zooming toward the icon. */
private const val ZOOM_IN_STIFFNESS = 340f
private const val ZOOM_IN_DAMPING = 0.86f
private const val ZOOM_IN_MS = 480L
private const val ZOOM_IN_SCALE = 1.15f
/**
 * The card aims past the screen's edges, so they're covered most of the way through the spring instead of only
 * at its slow tail (recording 6024: a thin strip of Home showed at the edges for ~100 ms). 0.9 (0.45/0.46) was
 * rejected.
 */
private const val ZOOM_IN_CARD_SCALE = 1.2f
/** Glass Unfold (0.302, mockup 4): weighted keycap dip + 3D tilting glass card over a softly blurred, parting Home plane. */
private const val UNFOLD_MS = 370L
private const val UNFOLD_LEAD_MS = 105L
private const val UNFOLD_HOME_SCALE = 0.89f
private const val UNFOLD_CARD_SCALE = 1.08f
private const val UNFOLD_PART_DP = 7f
private const val UNFOLD_BLUR_DP = 7f
/** Magnetic Shelf (0.303, mockup 4): bottom-up sheet + upward icon arc over a gently lifted, blurred Home shelf. */
private const val SHELF_MS = 390L
private const val SHELF_LEAD_MS = 140L
private const val SHELF_HOME_SCALE = 0.90f
private const val SHELF_HOME_LIFT_DP = 44f
private const val SHELF_BLUR_DP = 5.5f
/** Polaroid Frame (0.303, mockup 7): editorial portrait card over fast-clearing Home & blurred wallpaper mat. */
private const val POLAROID_MS = 420L
private const val POLAROID_LEAD_MS = 185L
private const val POLAROID_HOME_SCALE = 0.94f
private const val POLAROID_HOME_FADE_MS = 160L
private const val POLAROID_CARD_SCALE = 1.04f
private const val POLAROID_BLUR_DP = 8f
/** Mercury Tether (0.303, mockup 8): liquid surface-tension bridge + snap-off + inward neighbor tug. */
private const val TETHER_MS = 400L
private const val TETHER_LEAD_MS = 165L
private const val TETHER_HOME_SCALE = 0.94f
private const val TETHER_CARD_SCALE = 1.06f
private const val TETHER_TUG_DP = 9f
private const val TETHER_BLUR_DP = 4f
/** Floating Sheet (0.318, mockup 3): weightless VisionOS levitation over creamy optical bokeh + soft outward parting. */
private const val FLOATING_MS = 380L
private const val FLOATING_LEAD_MS = 135L
private const val FLOATING_HOME_SCALE = 0.92f
private const val FLOATING_CARD_SCALE = 1.04f
private const val FLOATING_PART_DP = 5.5f
private const val FLOATING_BLUR_DP = 8f
/**
 * Floating Sheet Met (0.399, "openings around arrival" mockup 1; motion/SheetMotion): Home goes back behind the sheet
 * over the sheet's own rise. Nothing here is timed to the app: [arrived] tells the sheet when it shows.
 */
private const val SHEET_MET_MS = 900L
private const val SHEET_MET_HOME_SCALE = 0.92f
private const val SHEET_MET_HOME_MS = 170L
private const val SHEET_MET_BLUR_DP = 8f
/** The rest of the sheet's way once the app shows (Android's 275 ms, and a little for a late first frame). */
private const val SHEET_MET_REST_MS = 340L
/** The status and navigation bars take the card's side once it covers them, this long after the app starts to show. */
private const val SHEET_MET_BARS_MS = 90L
/** Android Alone (0.399, mockup 5): Home and the wallpaper move toward you with Android's window, on its curve. */
private const val ALONE_HOME_SCALE = 1.10f
private val ALONE_CURVE = android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)
/**
 * From Android's start signal to the sheet following its window. System UI needs a moment to start its animation, about
 * as long as Home's own frame takes to reach the screen; a sheet a hair ahead shows as a rim around the app, one behind
 * lets the app stick out of it, so this errs on ahead.
 */
private const val ARRIVAL_LAG_MS = 0L
/** Android 13 has no start signal: roughly when an app in memory shows after the start call. */
private const val ARRIVAL_BLIND_MS = 90L
/** Snowglobe Bloom (0.321, Christmas N4): 3D mahogany-and-brass snowglobe double-shake + crystal glass melt. */
private const val SNOWGLOBE_MS = 500L
private const val SNOWGLOBE_LEAD_MS = 185L
private const val SNOWGLOBE_HOME_SCALE = 0.90f
private const val SNOWGLOBE_CARD_SCALE = 1.04f
private const val SNOWGLOBE_PART_DP = 10.5f
private const val SNOWGLOBE_BLUR_DP = 8.5f
/** Bauble Bloom (0.321, Christmas C3): braided gold cord + swinging Venetian glass bauble + shatter bloom. */
private const val BAUBLE_MS = 500L
private const val BAUBLE_LEAD_MS = 190L
private const val BAUBLE_HOME_SCALE = 0.90f
private const val BAUBLE_CARD_SCALE = 1.05f
private const val BAUBLE_TUG_DP = 10f
private const val BAUBLE_BLUR_DP = 9f
/** Short calibrated lead-in for live-wallpaper effects so warm apps don't cut in before the effect blooms. */
private const val EFFECT_LEAD_MS = 130L
/** Apps launched within this window are likely warm in memory (Android skips their splash screen for live UI). */
private const val WARM_LAUNCH_WINDOW_MS = 90_000L
/**
 * Widgets (e.g. Google Weather) often launch a short-lived translucent trampoline Activity that immediately starts
 * the real target Activity and finishes, causing Home to receive onPause → onResume (~20–180 ms after launch) right
 * before the real app covers it. Keep the opening card steady during this grace window instead of retracting mid-open.
 */
private const val TRAMPOLINE_GRACE_MS = 700L
private const val TRAMPOLINE_RETRACT_DELAY_MS = 500L
/**
 * Opens drawn by the live wallpaper (Aura 0.177; Shutter, Orbit, Anticipate, Scan, Mist 0.178), from the 2026-11-06
 * mockups: Home moves and fades out over them as [effectHome] says. Aura's wallpaper zooms to the open zoom over its
 * glow's 420 ms.
 */
private const val AURA_MS = 420L
/** Anticipate: Home bulges to 1.04 over the wind-up, then flies back to 0.8. */
private val ANTICIPATE_HOME = android.view.animation.Interpolator { t ->
    val m = t * 410f
    val wind = 1f - (1f - (m / 110f).coerceIn(0f, 1f)).let { it * it * it }
    val go = Easing.STANDARD.getInterpolation(((m - 110f) / 300f).coerceIn(0f, 1f))
    (1f - (1f + 0.04f * wind + (0.8f - 1.04f) * go)) / 0.2f
}
/**
 * The card goes when the app covers Home (onStop). Translucent apps never do and get Smooth instead; this only
 * catches anything else that leaves Home showing. Slow starts can stop Home seconds after the start.
 */
private const val CARD_TIMEOUT_MS = 8000L
/**
 * Home back before the app covered it (a swipe home or Back mid-open, or an app that closed at once): the card
 * shrinks back into its icon on the close's curve and length, in step with Home zooming back (playReturnAnimation).
 */
private const val CARD_RETRACT_MS = 450L

class Launcher(val activity: LauncherActivity, initialPage: Int = 0) : AppRepository.Listener {

    companion object {
        /** The running Home, for windows that preview it (Wallpaper and style draws its widgets). */
        @Volatile var live: java.lang.ref.WeakReference<Launcher>? = null

        /** Lift-Off: let go past 30% and it opens, unless heading back faster than 0.0015 progress/ms; a flick
         *  toward it faster than 0.0012/ms (~340 dp/s) opens from anywhere. The spring is critically damped. */
        private const val LIFT_COMMIT = 0.3f
        /** Delay before starting the icon touch ripple on ACTION_DOWN so horizontal/vertical swipes cancel before icons twitch. */
        private const val PRESS_RIPPLE_DELAY_MS = 90L
        /** How long Home may stay resumed after losing the top spot before that counts as the nav-bar swipe up. */
        private const val NAV_SWIPE_CHECK_MS = 120L
        /** Glide: the finger must rest this long after the long-press buzz before sliding onto the menu picks. */
        private const val GLIDE_SETTLE_MS = 250L
        /** Settings › Folders & widgets › Add a widget: Home opens its widget list. */
        const val EXTRA_OPEN_WIDGETS = "app.launchii.OPEN_WIDGETS"
        /** The wallpaper starts this far in; icons ripple out from here (the under-display fingerprint sensor). */
        private const val UNLOCK_ZOOM = 1.06f
        private const val UNLOCK_SENSOR_Y = 0.84f
        /** 0.264: all three 1.2× the 0.262 lengths (user: "a tad slower"); 0.276: 1.15× again (900, 312, 504 before). */
        private const val UNLOCK_WALLPAPER_MS = 1035L
        private const val UNLOCK_RIPPLE_MS = 359f
        private const val UNLOCK_ICON_MS = 580L
        /** Bloom Rise unlock settle (0.335–0.337): same timing as Ripple, with radial-upward spring fan + calm top-widget descent. */
        private const val UNLOCK_BLOOM_ZOOM = 1.09f
        private const val LIFT_FLICK = 0.0012f
        private const val LIFT_BACK_FLICK = 0.0015f
        private const val LIFT_STIFFNESS = 420f
        /**
         * Fastest Lift-Off may advance while a finger drags it (progress/s), and fastest the release spring may start
         * (progress/s): regular drags stay 1:1 with the finger, while a fast flick can't teleport most of the lift in
         * 1–2 frames or slam through 1.0 into the clamp without playing the animation.
         */
        private const val LIFT_MAX_DRAG_RATE = 6f
        private const val LIFT_MAX_SPRING_VELOCITY = 8f
        /** The bar's landing bounce: none below 0.0015 progress/ms, the full 8 dp from 0.01/ms. */
        private const val LIFT_BOUNCE_FROM = 0.0015f
        private const val LIFT_BOUNCE_RANGE = 0.0085f
        private const val LIFT_BOUNCE_DP = 8f
    }

    val iconFactory = IconFactory(activity)
    val prefs = com.oneuiclone.home.settings.Prefs(activity)
    private var prefsSnapshot = ""
    /** Settings that need the views rebuilt (live ones, like the wallpaper blur, are applied in place). */
    private fun snapshot() = prefs.sp.all.filterKeys { !com.oneuiclone.home.settings.Prefs.isLive(it) }.toSortedMap().toString()
    lateinit var dp: DeviceProfile; private set
    var repo: AppRepository? = null; private set
    var model: WorkspaceModel? = null; private set
    private val launcherApps = activity.getSystemService(LauncherApps::class.java)
    private val usage = com.oneuiclone.home.model.AppUsage(activity)
    private val openTiming = com.oneuiclone.home.model.AppOpenTiming(activity)
    private val quickOpenRecents = com.oneuiclone.home.model.QuickOpenRecents(activity)
    /** Search suggestions, worked out while search isn't on screen (see [SearchSources.refresh]). */
    /** The Update pill's listener, kept so destroy() can let go of it. */
    private val updateChanged: () -> Unit = { syncUpdatePill() }
    private val searchSources = com.oneuiclone.home.ui.SearchSources(activity, usage) { repo?.apps ?: emptyList() }
    /** Play Store titles cached per package so apps can always be searched by their Play Store name. */
    private val playStoreNames = com.oneuiclone.home.ui.onlineSearch?.names(activity)

    val root = RootLayout()
    val scrim = ScrimView(activity)
    val wallpaper = com.oneuiclone.home.ui.WallpaperLayer(activity).apply { drivesLive = true }
    /** Blurred wallpaper behind widgets set to Style › Blur. */
    private val widgetGlass = com.oneuiclone.home.ui.WidgetGlass().also { g -> wallpaper.onLoaded = { g.rebuild(wallpaper); syncBlurredWallpaper() } }
    val background = BackgroundController(activity, scrim, wallpaper)
    val homeLayer = FrameLayout(activity)
    val appsLayer = FrameLayout(activity)
    val overlay = FrameLayout(activity)
    private val leftPage = createHomeFeed(
        activity = activity,
        homeLayer = homeLayer,
        background = background,
        canOpenNow = {
            state.state == StateController.State.HOME && !state.isTransitioning &&
                !edit.isActive && !folders.isOpen && search == null && popup == null &&
                homeMenu == null && quickOpen == null && resizeFrame == null && !drag.isDragging
        },
    )

    lateinit var workspace: PagedView; private set
    lateinit var indicator: PageIndicator; private set
    lateinit var hotseat: CellLayout; private set
    /** Apps screen: alphabetical grid scrolling vertically (ScrollView) or horizontally (PagedView). */
    private var appsScroll: android.widget.ScrollView? = null
    private var appsGrid: CellLayout? = null
    private var appsPager: PagedView? = null
    private var appsIndicator: PageIndicator? = null
    private var appsLayerBuilt = false
    private val appsContentView: View? get() = appsPager ?: appsScroll
    /** The Apps screen's A–Z rail (null in horizontal mode or when turned off in Settings). */
    private var letterRail: com.oneuiclone.home.ui.LetterRail? = null
    private var railHooked = false
    lateinit var searchPill: SearchPill; private set
    /** One UI 9 Finder-style Search button left of the page dots. */
    lateinit var homeSearch: HomeSearchButton; private set
    /** "Update" left of [homeSearch] while GitHub has a newer release ([AppUpdate]); gone otherwise. */
    private lateinit var updatePill: HomeSearchButton
    /** It pops in only the first time it shows in this process. */
    private var updateAnnounced = false
    private lateinit var moreButton: SearchPill

    val state = StateController(homeLayer, appsLayer, background) { dp.swipeTransitionY }
    val folders = com.oneuiclone.home.ui.FolderController(
        activity, overlay, { dp }, background,
        { if (state.state == StateController.State.APPS) appsLayer else homeLayer },
        { v, app -> launch(v, app) },
        { folder, title -> folder.title = title.trim(); model?.save(); bindWorkspace() },
        { v, item, app ->
            v.item = item
            attachItem(v, item, app, false) { folderSiblings(v) }
            applyBadge(v, listOf(app.key.component.packageName to app.user))   // folder contents are built on open
        },
        { folder -> addAppsToFolder(folder) },
        { folder -> pickFolderColor(folder) },
        { prefs.popupFolders },
        { rect, done -> snapshotBehind(rect, done) },
        { folder -> com.oneuiclone.home.widgets.WidgetStyles.folderTransparency(activity, folder.id) },
        onReorder = { folder, ordered ->
            model?.let { m ->
                val rest = m.appsInFolder(folder.id).filter { a -> ordered.none { it === a } }
                (ordered + rest).forEachIndexed { i, a -> a.rank = i }
                m.save(); bindWorkspace()
            }
        },
        onOpenness = { h ->
            // all of Home shrinks behind a pop-up, dock and page dots too (unless an app opening or closing has it:
            // one tapped while a folder closes)
            val v = if (state.state == StateController.State.APPS) appsLayer else homeLayer
            if (contentAnim?.isRunning != true) {
                centrePivot(v)
                val s = 1f - (1f - com.oneuiclone.home.ui.FolderController.POPUP_HOME_SCALE) * h
                v.scaleX = s; v.scaleY = s
            }
        },
    )

    /** Folder "+" (folder_add_apps): multi-select app picker. */
    private fun addAppsToFolder(folder: HomeItem.Folder) {
        if (prefs.lockLayout) return
        val m = model ?: return
        val r = repo ?: return
        val inFolder = m.appsInFolder(folder.id).map { it.key }.toSet()
        val apps = r.apps
        val checked = BooleanArray(apps.size) { apps[it].key in inFolder }
        android.app.AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Add apps")
            .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Done") { _, _ ->
                m.items.removeAll { it is HomeItem.App && it.folderId == folder.id && it.container == Container.FOLDER &&
                    apps.indexOfFirst { a -> a.key == it.key }.let { i -> i >= 0 && !checked[i] } }
                apps.forEachIndexed { i, a ->
                    if (checked[i] && a.key !in inFolder) {
                        m.items += HomeItem.App(m.newId(), a.key, Container.FOLDER, 0, 0, 0, folder.id, m.appsInFolder(folder.id).size)
                    }
                }
                m.dissolveFolderIfNeeded(folder.id)
                m.save(); bindWorkspace()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun folderSiblings(v: View): List<View> {
        val g = v.parent as? ViewGroup ?: return emptyList()
        return (0 until g.childCount).map { g.getChildAt(it) }
    }

    private var ripple = com.oneuiclone.home.ui.TouchRipple(1f)
    private var pendingPressRipple: Runnable? = null

    /** Schedules the icon touch ripple after a short beat so swipes across icons cancel cleanly before icons move. */
    private fun schedulePressRipple(siblings: () -> List<View>, rawX: Float, rawY: Float) {
        pendingPressRipple?.let { root.removeCallbacks(it) }
        val task = Runnable {
            pendingPressRipple = null
            if (!drag.isDragging && (!::workspace.isInitialized || !workspace.isDragging) && !tracking && leftPage?.isActive != true) {
                ripple.bounce(siblings(), rawX, rawY)
            }
        }
        pendingPressRipple = task
        root.postDelayed(task, PRESS_RIPPLE_DELAY_MS)
    }

    /** Cancels any queued press ripple and optionally eases an already-started ripple smoothly back to rest. */
    private fun cancelPressRipple(settle: Boolean = true) {
        pendingPressRipple?.let { root.removeCallbacks(it); pendingPressRipple = null }
        if (settle) ripple.settle()
    }
    val drag = com.oneuiclone.home.ui.DragController(
        activity, overlay, { dp }, { model }, { workspace }, { hotseat }, background,
        { bindWorkspace() }, { findView(it) }, { widgets.delete(it.appWidgetId) }, { findItemView(it) },
        openFolderForDrop = { view, folder, app, dragged ->
            val m = model; val r = repo
            if (m == null || r == null) null else {
                // the folder's apps as it opens normally, then an empty cell for the one being dragged in
                val its = m.appsInFolder(folder.id).filter { it !== dragged && r.get(it.key) != null }
                folders.openForDrop(view, folder, its.mapNotNull { r.get(it.key) } + app, its + dragged)
            }
        },
        openFolderAfterDrop = { view, folder ->
            val m = model; val r = repo
            if (m != null && r != null && view.isAttachedToWindow && !folders.isOpen) {
                val its = m.appsInFolder(folder.id).filter { r.get(it.key) != null }
                if (its.isNotEmpty()) folders.open(view, folder, its.mapNotNull { r.get(it.key) }, its)
            }
        },
    ).also { it.glass = widgetGlass }
    private var popup: com.oneuiclone.home.ui.QuickOptionPopup? = null
    // ---- Undo after a removal (0.263, design opinion 2) ----
    private var undoPill: com.oneuiclone.home.ui.UndoPill? = null
    /** A folder being dragged: its apps, so Undo can put the whole folder back if it's dropped on Remove. */
    private var dragFolderApps: List<HomeItem.App> = emptyList()

    /** After [item] left Home (and [inside], a folder's apps): the Undo pill above the dock for a few seconds. */
    private fun offerUndo(item: HomeItem, inside: List<HomeItem.App>) {
        if (item is HomeItem.Widget) return
        val label = when (item) {
            is HomeItem.App -> repo?.get(item.key)?.label?.toString() ?: "App"
            is HomeItem.Folder -> item.title.ifBlank { "Folder" }
            else -> return
        }
        showUndo("$label removed") { undoRemove(item, inside) }
    }

    private fun showUndo(message: String, undo: () -> Unit) {
        undoPill?.hide(now = true)
        lateinit var pill: com.oneuiclone.home.ui.UndoPill
        pill = com.oneuiclone.home.ui.UndoPill(activity, dp, message, onUndo = undo, onGone = { if (undoPill === pill) undoPill = null })
        val h = dp.dpi(48f)
        overlay.addView(pill, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, h).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            // above the dock, or with the dock hidden, above the grid's bottom row
            topMargin = (if (dp.dockHidden) dp.workspaceGrid.bottom - dp.wholeCellHeight else dp.hotseatRect.top) - h - dp.dpi(14f)
        })
        pill.show()
        undoPill = pill
    }

    /** Puts [item] back where it was; if that spot was taken meanwhile, in the first free one (a new page if need be). */
    private fun undoRemove(item: HomeItem, inside: List<HomeItem.App>) {
        val m = model ?: return
        if (m.items.any { it.id == item.id }) return
        if (item.container == Container.HOTSEAT) {
            val dock = m.items.filter { it.container == Container.HOTSEAT }.sortedBy { it.x }.toMutableList()
            if (dock.size < 7) {
                dock.add(item.x.coerceIn(0, dock.size), item)
                dock.forEachIndexed { i, it -> it.x = i; it.y = 0 }
                m.items += item
                m.items += inside.filter { a -> m.items.none { it.id == a.id } }
                m.save(); bindWorkspace()
                AnimLog.log("undo: put back ${item.id} in dock")
                return
            }
            item.container = Container.WORKSPACE
        }
        val cellTaken = item.container == Container.WORKSPACE &&
            (item.screen !in 0 until m.pageCount || m.isBlocked(item.screen, item.x, item.y, item.spanX, item.spanY, WorkspaceModel.isLoose(item), item))
        if (cellTaken) {
            val spot = (0 until m.pageCount).firstNotNullOfOrNull { p -> m.findSpace(p, item.spanX, item.spanY, dp.homeCols, dp.homeRows)?.let { p to it } }
            if (spot != null) { item.screen = spot.first; item.x = spot.second.first; item.y = spot.second.second }
            else { m.pageCount++; item.screen = m.pageCount - 1; item.x = 0; item.y = 0 }
        }
        m.items += item
        m.items += inside.filter { a -> m.items.none { it.id == a.id } }
        m.save(); bindWorkspace()
        AnimLog.log("undo: put back ${item.id}")
    }

    // ---- names while touching (0.263, design opinion 3) ----
    private var peek = 0f
    private var peekAnim: ValueAnimator? = null

    /**
     * Home labels › While touching: with labels off, the Home pages' app names fade in while a finger is down (after a
     * beat, so a quick tap doesn't flash them) and out a moment after it lifts. The dock stays without names.
     */
    private fun peekLabels(down: Boolean) {
        if (!::dp.isInitialized || prefs.homeLabels || !prefs.homeLabelsPeek) { if (peek > 0f) { peek = 0f; applyPeek() }; return }
        val show = down && state.state == StateController.State.HOME && !edit.isActive && search == null && !folders.isOpen
        val to = if (show) 1f else 0f
        if (peek == to && peekAnim?.isRunning != true) return
        peekAnim?.cancel()
        peekAnim = ValueAnimator.ofFloat(peek, to).apply {
            startDelay = if (show) 120 else 450
            duration = if (show) 180 else 320
            interpolator = Easing.STANDARD
            addUpdateListener { peek = it.animatedValue as Float; applyPeek() }
            start()
        }
    }

    private fun applyPeek() {
        for (i in 0 until workspace.pageCount) {
            val g = workspace.pageAt(i) as? ViewGroup ?: continue
            for (j in 0 until g.childCount) (g.getChildAt(j) as? IconView)?.peekLabel = peek
        }
    }

    /** Hold an empty spot: recent wallpapers and shortcuts (0.263). */
    private var homeMenu: com.oneuiclone.home.ui.HomeMenu? = null
    private val shortcutLoader = com.oneuiclone.home.ui.ShortcutLoader(activity, (52 * activity.resources.displayMetrics.density).toInt())
    val widgets = com.oneuiclone.home.widgets.WidgetManager(activity).also {
        it.onLaunch = { appWidgetId, sender, send -> launchFromWidget(appWidgetId, sender, send) }
    }
    private var picker: com.oneuiclone.home.widgets.WidgetPicker? = null
    private var firstRun = false
    /** The first run's search bar is waiting to be added (its bind dialog may follow). */
    private var seeding = false
    /** Home is loaded and no system dialog of its own (widget bind or configure) is coming or up: setup may show. */
    val readyForSetup get() = bound && !seeding && widgets.pending == null
    val edit = com.oneuiclone.home.ui.EditModeController(
        activity, { dp }, { workspace }, { hotseat }, { indicator }, homeLayer, background,
        { model?.let { it.pageCount++; it.save() }; bindWorkspace() },
        listOf(
            "Wallpaper and style" to { onStyleButton() },
            "Icons" to { onIconsButton() },
            "Widgets" to { onWidgetsButton() },
            "Space" to { onLayoutButton() },
            "Settings" to { onSettingsButton() },
        ),
        { deletePage(it) },
        ::openRewind,
        {
            if (!::homeSearch.isInitialized) emptyList()
            else listOfNotNull(homeSearch.takeIf { !searchRowHidden }, updatePill.takeIf { AppUpdate.available != null })
        },
    )

    /** Page edit bin: an empty page goes straight away, otherwise confirm (apps stay on the Apps screen). */
    private fun deletePage(page: Int) {
        val m = model ?: return
        if (m.pageCount <= 1) return
        val onPage = m.items.filter { it.container == Container.WORKSPACE && it.screen == page }
        val remove = {
            for (it in onPage) {
                if (it is HomeItem.Folder) m.removeFolder(it.id) else m.items.remove(it)
                if (it is HomeItem.Widget) widgets.delete(it.appWidgetId)
            }
            m.items.filter { it.container == Container.WORKSPACE && it.screen > page }.forEach { it.screen-- }
            m.pageCount--
            m.save()
            bindWorkspace()
            workspace.post { workspace.snapToPage(page.coerceAtMost(m.pageCount - 1)) }
        }
        if (onPage.isEmpty()) { remove(); return }
        android.app.AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Remove page?")
            .setMessage("The apps, folders, and widgets on this page will be removed from the Home screen. Apps stay on the Apps screen.")
            .setPositiveButton("Remove") { _, _ -> remove() }
            .setNegativeButton("Cancel", null)
            .show()
    }
    private var dragArmed: View? = null
    /** The long-press finger has slid onto the quick option card: it picks a row instead of dragging. */
    private var gliding = false
    /** When the long-press fired, and whether this touch may glide (decided once, when the finger first moves). */
    private var longPressAt = 0L
    private var glideOk: Boolean? = null
    private var armX = 0f
    private var armY = 0f
    private var lastLaunchedApp: AppInfo? = null
    // The task can report an alias and Home can rebind while away. Re-resolve the actual slot on return.
    private data class FolderLaunch(val folderId: Long, val key: AppKey)
    private var lastFolderLaunch: FolderLaunch? = null
    /** The widget the last app was opened from, and the packages its window may report (Launcher3's launch cookie). */
    private class WidgetLaunch(val appWidgetId: Int, val packages: Set<String>)
    private var lastWidgetLaunch: WidgetLaunch? = null
    private var insets = Rect()
    private var bound = false
    private var pendingReturnAnim = false
    private var contentAnim: ValueAnimator? = null
    /**
     * Process-wide, so removed in [destroy]. Uses [WallpaperLayer.reloadIfChanged] so a wallpaper we already loaded
     * via `ownCopyRecorded` doesn't redundantly decode the PNG and rebuild [widgetGlass] a second time.
     */
    private val wallpaperColorsListener = android.app.WallpaperManager.OnColorsChangedListener { _, _ ->
        pendingSpaceColors = null
        wallpaper.reloadIfChanged(); if (::indicator.isInitialized) updateWallpaperColors(); syncBlurredWallpaper()
    }

    /** A Bubbles widget's apps changed (its configuration saves every pick): redraw it. */
    private val bubblesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> if (bound) bindWorkspace() }

    // ---- unlock settle (0.262), declared before init, which registers the receiver ----
    private val unlockGate = UnlockSettleGate()
    /** Views currently animating in an unlock settle, tracked so an immediate tap or stop snaps them cleanly to rest. */
    private var unlockSettlingViews: List<View> = emptyList()
    private val unlockSettleDone = Runnable { unlockSettlingViews = emptyList() }
    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            val now = android.os.SystemClock.uptimeMillis()
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> unlockGate.onScreenOff(awake = awake())
                Intent.ACTION_DREAMING_STARTED -> unlockGate.onDreamingStarted(now)
                Intent.ACTION_DREAMING_STOPPED -> unlockGate.onDreamingStopped()
                // the keyguard has gone: ~1 s after Home came up for it, or before Home shows (a trusted device, an
                // instant dismiss), or for an app
                Intent.ACTION_USER_PRESENT -> {
                    if (unlockGate.onUserPresent(now, homeResumed)) settleOnUnlock("user present")
                }
            }
        }
    }

    init {
        live = java.lang.ref.WeakReference(this)
        drag.onRemoved = { offerUndo(it, dragFolderApps) }
        // Exported: USER_PRESENT comes from SystemUI, which isn't the system uid, so a not-exported receiver never
        // got it (0.262–0.272). All are protected broadcasts: only the system can send them.
        activity.registerReceiver(unlockReceiver, android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_DREAMING_STARTED); addAction(Intent.ACTION_DREAMING_STOPPED)
        }, android.content.Context.RECEIVER_EXPORTED)
        // made while the screen is off or locked (recreated overnight): the unlock still settles in
        unlockGate.onInit(awake = awake())
        com.oneuiclone.home.widgets.BubblesWidget.prefs(activity).registerOnSharedPreferenceChangeListener(bubblesListener)
        root.clipChildren = false
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { centerWallpaper(); leftPage?.onAttachedToWindow() }
            override fun onViewDetachedFromWindow(v: View) { leftPage?.onDetachedFromWindow() }
        })
        // Home's window is hidden once an app's open has finished, before onStop (~300 ms later on the emulator)
        // (the listener is API 34; Android 13 gets the same call from RootLayout.onWindowVisibilityChanged)
        if (android.os.Build.VERSION.SDK_INT >= 34) root.viewTreeObserver.addOnWindowVisibilityChangeListener {
            onWindowVisibility(it)
        }
        root.addView(wallpaper, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(scrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(homeLayer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        leftPage?.let { root.addView(it.leftLayer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        root.addView(appsLayer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        leftPage?.refreshMode(prefs)
        appsLayer.visibility = View.INVISIBLE
        appsLayer.alpha = 0f
        homeLayer.clipChildren = false
        appsLayer.clipChildren = false
        overlay.clipChildren = false // flying and dragged icons cast shadows beyond their bitmap bounds
        root.setOnApplyWindowInsetsListener { _, wi ->
            // ignoring visibility: the status bar hides during a drag (Remove, 0.291) and Home mustn't move
            val sb = wi.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars())
            val r = Rect(sb.left, sb.top, sb.right, sb.bottom)
            if (r != insets) {
                insets = r
                leftPage?.applyInsets(r.top, r.bottom)
                if (root.width > 0) setupProfile(root.width, root.height)
            }
            wi
        }
        android.app.WallpaperManager.getInstance(activity).addOnColorsChangedListener(
            wallpaperColorsListener, android.os.Handler(android.os.Looper.getMainLooper()))
        state.onTransitionStart = { toApps ->
            if (toApps) {
                flushPendingSpaceReload()
                if (!state.liftHome) ensureAppsReady()
            }
        }
        state.onStateChanged = { s ->
            applyTextMode()
            if (s == StateController.State.HOME) {
                appsScroll?.scrollTo(0, 0)
                appsPager?.setCurrentPageImmediately(0)
                appsIndicator?.setPage(0, animate = false)
                // Home was reached without the search closing first (a result dragged out, an app's return):
                // the bar isn't part of either screen, so it goes at once
                search?.takeIf { it.isOpen }?.let { it.visibility = View.INVISIBLE; it.close() }
                if (search == null) restoreAppsChrome()
            }
        }
    }

    /** Shared low-priority background executor for lightweight async tasks (usage prewarm, space key scans). */
    private val bgExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "launcher-bg").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private var appsLayoutSig = ""
    private var appsNeedsRebuild = false
    private var appsDirty = false
    private var pendingSpaceReload = false
    /** Precomputed WallpaperColors for a warm Space switch while SystemUI's delayed Monet notification settles. */
    private var pendingSpaceColors: android.app.WallpaperColors? = null
    private val settlePostSwapRun: Runnable = Runnable {
        if (busyForRebind()) {
            root.postDelayed(settlePostSwapRun, 500L)
            return@Runnable
        }
        flushPendingSpaceReload()
    }

    private fun flushPendingSpaceReload() {
        if (!pendingSpaceReload) return
        pendingSpaceReload = false
        repo?.reload()
    }

    private fun ensureAppsReady() {
        if (appsNeedsRebuild && ::dp.isInitialized) {
            appsNeedsRebuild = false
            buildAppsLayer()
            appsDirty = true
        }
        if (appsDirty && appsLayerBuilt) {
            appsDirty = false
            bindApps()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // profile + binding
    // ---------------------------------------------------------------------------------------------

    private fun setupProfile(w: Int, h: Int) {
        dismissRewind()
        root.removeCallbacks(settlePostSwapRun)
        val layoutId = com.oneuiclone.home.model.Layouts.activeId(activity)   // (sets up layout 0 on first use)
        prefsSnapshot = snapshot()
        val spaceCount = com.oneuiclone.home.model.Layouts.list(activity, includeLiveIcons = false).size
        val newDp = DeviceProfile(w, h, activity.resources.displayMetrics.density, insets,
            wholeCols = prefs.homeCols, wholeRows = prefs.homeRows, appsCols = prefs.appsCols, appsRows = prefs.appsRows,
            iconScale = prefs.iconScale / 100f, dockHidden = prefs.hideDock, searchHidden = prefs.hideSearchRow,
            unit = if (prefs.gridHalves) 2 else 1, spacePill = spaceCount > 1,
            reserveHomeLabel = prefs.homeLabels || prefs.homeLabelsPeek)
        ripple = com.oneuiclone.home.ui.TouchRipple(newDp.samsungPxScale)
        val iconChanged = !::dp.isInitialized || dp.renderIconSizePx != newDp.renderIconSizePx
        dp = newDp
        HomeItem.unit = newDp.unit
        com.oneuiclone.home.ui.FolderIconView.bare = prefs.bareIcons
        iconsPending = false
        pendingSpaceReload = false
        // the layout in use (switched here or in Settings) and its grid, before any view is bound to it
        repo?.let { r -> loadLayout(r, layoutId) }
        model?.takeIf { it.ready }?.let { adaptModel(it); reflowGrid(it) }
        // the repository takes the new settings first: when its icons for them are drawn already (a space switch,
        // drawn ahead), Home is bound once, with them, rather than first with the old ones
        val r = repo
        val themeChanged = r != null && syncRepo(r)
        val targetHomeKeys = homeAppKeys()
        val adoptSpec = if (r != null && (iconChanged || themeChanged)) {
            r.iconSizePx = dp.renderIconSizePx
            r.currentSpec().takeIf { r.canAdopt(it, targetHomeKeys) }
        } else null
        // Don't bind Home with the previous Space's icons while Phase 1 renders the new Space's Home icons (~25–50 ms).
        suppressBuildBind = adoptSpec != null || (layoutSwitching && r != null && (iconChanged || themeChanged) && targetHomeKeys.isNotEmpty())
        try { buildViews() } finally { suppressBuildBind = false }
        if (r == null) {
            val nr = AppRepository(activity, iconFactory, dp.renderIconSizePx).also {
                it.themedIcons = prefs.themedIcons; it.themeAllApps = prefs.themeAllApps; it.plateAlpha = prefs.iconPlateAlpha
                it.darkIcons = prefs.darkIcons; it.minimalIcons = prefs.minimalIcons; it.iconLook = prefs.iconLook; it.iconMode = prefs.iconMode
                it.iconShape = prefs.iconShape; it.comicBorder = prefs.comicBorder; it.iconShine = prefs.iconShine
                it.quietStyle = prefs.quietStyle
                it.themeColor = prefs.themeColor; it.themeGlyphDark = prefs.themeGlyphDark; it.clearInstagramWhite = prefs.clearInstagramWhite; it.iconPack = prefs.iconPack
                it.iconPackMaskUnthemed = prefs.iconPackMaskUnthemed
                it.packFallback = com.oneuiclone.home.settings.IconThemeActivity.packFallback(prefs)
            }
            repo = nr
            // read the layout now, not when the app list arrives: until then the model is empty, and a save in between
            // (a new page, a widget) wrote that over the real layout
            model = WorkspaceModel(activity, nr, layoutId).also { if (it.load()) adaptModel(it) }
            nr.addListener(this)
            nr.reload()
        } else {
            // a smaller grid (Settings › Layout, 4×6 → 4×5): items in the rows or columns that went move into the
            // grid now, or they'd sit below it on the page dots and dock until the app list next changes
            model?.takeIf { it.ready }?.let { reflowGrid(it) }
            if (iconChanged || themeChanged) {
                // a space switch (or a look used before): icons drawn ahead for it go on at once, the rest follow
                if (adoptSpec != null && r.adopt(adoptSpec)) {
                    adoptedHome = homeAppKeys().associateWith { r.get(it)?.icon }
                    android.util.Log.i("OneUiHome", "space icons: Home took ${adoptedHome?.size} drawn ahead")
                    if (!r.hasAllCached(adoptSpec)) {
                        // Defer background rendering of non-Home apps until the Space swap animation finishes
                        // so nothing steals CPU or triggers GC mid-transition.
                        if (layoutSwitching) pendingSpaceReload = true else r.reload()
                    }
                } else if (layoutSwitching && targetHomeKeys.isEmpty()) {
                    // Space has only widgets on Home: already bound by buildViews; defer full icon reload until after swap.
                    pendingSpaceReload = true
                } else {
                    if (adoptSpec != null && !layoutSwitching) bindAll()
                    android.util.Log.i("OneUiHome", "space icons: Home-first render for ${targetHomeKeys.size} keys")
                    iconsPending = true
                    phase1Pending = targetHomeKeys.isNotEmpty()
                    r.invalidateIcons(dp.renderIconSizePx, force = false, priorityKeys = targetHomeKeys)
                }
            } else bindAll()
        }
    }

    /** True while waiting for Phase 1 (Home-only fast render) so Phase 2 skips redundantly rebuilding Home. */
    private var phase1Pending = false

    /** Set while [buildViews] runs ahead of an [AppRepository.adopt]: it doesn't bind Home with the old icons. */
    private var suppressBuildBind = false

    /** Gives the repository the icon settings in use; true when any changed (its icons must be drawn again). */
    private fun syncRepo(r: AppRepository): Boolean {
        val fb = com.oneuiclone.home.settings.IconThemeActivity.packFallback(prefs)
        val themeChanged = r.themedIcons != prefs.themedIcons || r.themeAllApps != prefs.themeAllApps ||
            r.plateAlpha != prefs.iconPlateAlpha || r.darkIcons != prefs.darkIcons ||
            r.minimalIcons != prefs.minimalIcons || r.iconLook != prefs.iconLook || r.iconMode != prefs.iconMode ||
            r.iconShape != prefs.iconShape || r.comicBorder != prefs.comicBorder || r.iconShine != prefs.iconShine ||
            r.quietStyle != prefs.quietStyle || r.themeColor != prefs.themeColor || r.themeGlyphDark != prefs.themeGlyphDark ||
            r.clearInstagramWhite != prefs.clearInstagramWhite || r.iconPack != prefs.iconPack ||
            r.iconPackMaskUnthemed != prefs.iconPackMaskUnthemed || r.packFallback != fb
        r.themedIcons = prefs.themedIcons
        r.iconShape = prefs.iconShape
        r.comicBorder = prefs.comicBorder
        r.iconShine = prefs.iconShine
        r.quietStyle = prefs.quietStyle
        r.themeColor = prefs.themeColor
        r.themeGlyphDark = prefs.themeGlyphDark
        r.clearInstagramWhite = prefs.clearInstagramWhite
        r.iconLook = prefs.iconLook
        r.iconMode = prefs.iconMode
        r.darkIcons = prefs.darkIcons
        r.minimalIcons = prefs.minimalIcons
        r.themeAllApps = prefs.themeAllApps
        r.plateAlpha = prefs.iconPlateAlpha
        r.iconPack = prefs.iconPack
        r.iconPackMaskUnthemed = prefs.iconPackMaskUnthemed
        r.packFallback = fb
        return themeChanged
    }

    /** Home's icons as [AppRepository.adopt] put them on: the reload after it needn't rebuild Home if they're the same. */
    private var adoptedHome: Map<com.oneuiclone.home.model.AppKey, android.graphics.Bitmap?>? = null

    /** The apps on Home (pages, dock, folders). */
    private fun homeAppKeys(): Set<com.oneuiclone.home.model.AppKey> =
        model?.items?.mapNotNullTo(HashSet()) { (it as? HomeItem.App)?.key } ?: emptySet()

    private val prepareSpacesRun = Runnable { prepareSpaces() }

    /** Soon, when Home is idle: [prepareSpaces]. */
    private fun scheduleSpacesPrep(delay: Long = 450) {
        root.removeCallbacks(prepareSpacesRun)
        root.postDelayed(prepareSpacesRun, delay)
    }

    /**
     * Keeps the other spaces ready to switch to (0.362): their Home icons drawn in their own look and size (kept in
     * the repository per look, [AppRepository.retain] / [AppRepository.prerender]) and their wallpapers written ready
     * to copy into place ([com.oneuiclone.home.ui.WallpaperHistory.prepareAll]), so a switch only swaps things over.
     */
    private fun prepareSpaces() {
        val r = repo ?: return
        val m = model ?: return
        if (!::dp.isInitialized || root.width == 0 || layoutSwitching) return
        if (!homeResumed || state.isTransitioning || busyForRebind()) { scheduleSpacesPrep(1500); return }
        val L = com.oneuiclone.home.model.Layouts
        val list = L.list(activity, includeLiveIcons = false)
        if (list.size < 2) { r.retain = emptyMap(); return }
        val currentSpec = r.currentSpec()
        val currentHomeKeys = homeAppKeys()
        val currentId = m.layoutId
        val w = root.width; val h = root.height
        val density = activity.resources.displayMetrics.density
        val insetsCopy = Rect(insets)
        val appsCols = prefs.appsCols; val appsRows = prefs.appsRows
        val blurLevel = prefs.homeBlurLevel
        val otherSpecs = ArrayList<Pair<Int, com.oneuiclone.home.model.AppRepository.IconSpec>>()
        for (l in list) {
            if (l.id == currentId) continue
            val p = L.iconPrefs(activity, l)
            val sdp = DeviceProfile(w, h, density, insetsCopy,
                wholeCols = l.cols, wholeRows = l.rows, appsCols = appsCols, appsRows = appsRows,
                iconScale = p.iconScale / 100f, dockHidden = l.hideDock, searchHidden = l.hideSearch, unit = if (l.halves) 2 else 1, spacePill = true,
                reserveHomeLabel = p.homeLabels || p.homeLabelsPeek)
            otherSpecs += l.id to r.specFor(p, sdp.renderIconSizePx)
        }
        // Read other spaces' workspace JSON files off the main thread before kicking off icon prerender.
        bgExecutor.execute {
            val retain = HashMap<com.oneuiclone.home.model.AppRepository.IconSpec, MutableSet<com.oneuiclone.home.model.AppKey>>()
            retain.getOrPut(currentSpec) { HashSet() } += currentHomeKeys
            val others = ArrayList<Pair<com.oneuiclone.home.model.AppRepository.IconSpec, Set<com.oneuiclone.home.model.AppKey>>>(otherSpecs.size)
            for ((id, spec) in otherSpecs) {
                val keys = L.homeKeys(activity, id)
                retain.getOrPut(spec) { HashSet() } += keys
                others += spec to keys
            }
            r.retain = retain
            others.forEach { (spec, keys) -> r.prerender(spec, keys) }
        }
        com.oneuiclone.home.ui.WallpaperHistory.prepareAll(activity, blurLevel, w, h)
    }

    private fun buildViews() {
        homeLayer.removeAllViews()

        workspace = PagedView(activity)
        workspace.leftPageDelegate = leftPage
        workspace.onDragStart = { cancelPressRipple(settle = true) }
        homeLayer.addView(workspace, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // beside the Search button the dots sit closer together and a little fainter (One UI 9 Finder row)
        indicator = PageIndicator(activity, dp.indicatorSlotPx * 0.7f, dp.indicatorDotPx).apply { opacity = 0.8f }
        homeLayer.addView(indicator, FrameLayout.LayoutParams(MATCH_PARENT, dp.indicatorRect.height()).apply {
            topMargin = dp.indicatorRect.top
        })
        homeSearch = HomeSearchButton(activity, dp, activity.getString(R.string.search_hint))
        val spaces = com.oneuiclone.home.model.Layouts
        homeSearch.configure(spaces.list(activity, includeLiveIcons = false), spaces.activeId(activity), 1, 0, prefs.compactSearch,
            onSearch = { openSearch(fromHome = true) }, onSpaces = { showLayoutPanel(homeSearch) })
        // the folders' glass at the folders' default transparency
        homeSearch.folderTint = themedFolderTint() ?: FolderIconView.defaultGlassTint
        homeSearch.glass = widgetGlass
        homeLayer.addView(homeSearch, FrameLayout.LayoutParams(homeSearch.pillWidth, homeSearch.touchHeight).apply {
            topMargin = dp.indicatorRect.top + (dp.indicatorRect.height() - homeSearch.touchHeight) / 2
        })
        // not part of the centred Search + dots row: it hangs off the Search pill's left, so nothing moves for it
        updatePill = HomeSearchButton(activity, dp, "Update", icon = null)
        updatePill.setOnClickListener {
            if (state.state == StateController.State.HOME && !state.isTransitioning && !edit.isActive && !folders.isOpen)
                AppUpdate.install(activity)
        }
        updatePill.folderTint = homeSearch.folderTint
        updatePill.glass = widgetGlass
        homeLayer.addView(updatePill, FrameLayout.LayoutParams(updatePill.pillWidth, updatePill.pillHeight).apply {
            topMargin = dp.indicatorRect.top + (dp.indicatorRect.height() - updatePill.pillHeight) / 2
        })
        indicator.leadingGapPx = dp.dp(6f)
        indicator.leadingPx = homeSearch.pillWidth.toFloat()
        indicator.onLeadingMoved = { x -> homeSearch.translationX = x; placeUpdatePill() }
        // Hide search bar and page indicators: both stay laid out (search still takes its origin from the button), unseen
        searchRowHidden = prefs.hideSearchRow
        if (searchRowHidden) { indicator.visibility = View.INVISIBLE; homeSearch.visibility = View.INVISIBLE }
        AppUpdate.onChanged = updateChanged
        syncUpdatePill()
        hotseat = CellLayout(activity, 5, 1)
        if (dp.dockHidden) hotseat.visibility = View.GONE
        homeLayer.addView(hotseat, FrameLayout.LayoutParams(dp.hotseatRect.width(), dp.hotseatRect.height()).apply {
            leftMargin = dp.hotseatRect.left
            topMargin = dp.hotseatRect.top
        })
        workspace.listener = object : PagedView.Listener {
            override fun onPageChanged(page: Int) = indicator.setPage(page)
            override fun onScrollProgress(position: Float) = edit.onWorkspaceScroll()
        }
        edit.reset()
        workspace.onEmptyLongPress = { x, y ->
            if (!edit.isActive && state.state == StateController.State.HOME && !folders.isOpen && homeMenu == null) {
                workspace.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                showHomeMenu(x, y)
            }
        }
        workspace.onEmptyTap = { x, _ ->
            if (edit.isActive) {
                // tap on a side page selects it, otherwise stay on the current one
                val page = when {
                    x < dp.widthPx * 0.12f -> workspace.currentPage - 1
                    x > dp.widthPx * 0.88f -> workspace.currentPage + 1
                    else -> workspace.currentPage
                }
                edit.exit(page.coerceAtLeast(0))
            }
        }

        val nextAppsSig = "${dp.widthPx}x${dp.heightPx}_${insets}_${dp.appsCols}x${dp.appsRows}_${prefs.iconScale}_${prefs.appsLetterRail}_${prefs.appsHorizontal}"
        if (!appsLayerBuilt) {
            buildAppsLayer()
            appsLayoutSig = nextAppsSig
            appsNeedsRebuild = false
        } else if (nextAppsSig != appsLayoutSig) {
            appsLayoutSig = nextAppsSig
            if (state.state == StateController.State.HOME && !state.isTransitioning) {
                appsNeedsRebuild = true
            } else {
                buildAppsLayer()
                appsNeedsRebuild = false
            }
        }
        bound = false
        if (repo?.apps?.isNotEmpty() == true && !suppressBuildBind) bindAll()
    }

    private fun buildAppsLayer() {
        appsLayer.removeAllViews()
        appsScroll = null
        appsGrid = null
        appsPager = null
        appsIndicator = null
        letterRail = null
        appsLayerBuilt = true
        val listTop = insets.top
        val contentHeight = (dp.searchBarTop - dp.dpi(8f) - listTop).coerceAtLeast(1)
        if (prefs.appsHorizontal) {
            val pager = PagedView(activity).apply {
                downwardHorizontalBias = 1.6f
                onDragStart = { cancelPressRipple(settle = true) }
            }
            appsPager = pager
            appsLayer.addView(pager, FrameLayout.LayoutParams(MATCH_PARENT, contentHeight).apply {
                topMargin = listTop
            })
            val dots = PageIndicator(activity, dp.indicatorSlotPx, dp.indicatorDotPx).apply {
                darkWallpaper = wallpaperDark
                scrubEnabled = true
                enabledNow = { state.state == StateController.State.APPS && !state.isTransitioning && search == null && alpha > 0.5f }
                onScrub = { pos ->
                    cancelPressRipple(settle = true)
                    pager.scrubTo(pos)
                }
                onScrubEnd = { target ->
                    pager.snapToPage(target, 240)
                }
            }
            appsIndicator = dots
            appsLayer.addView(dots, FrameLayout.LayoutParams(MATCH_PARENT, dp.appsIndicatorRect.height()).apply {
                topMargin = dp.appsIndicatorRect.top
            })
            pager.listener = object : PagedView.Listener {
                override fun onPageChanged(page: Int) { if (!dots.isScrubbing) dots.setPage(page) }
                override fun onScrollProgress(position: Float) { if (!dots.isScrubbing) dots.setScrollPosition(position) }
            }
        } else {
            val scroll = android.widget.ScrollView(activity).apply {
                isVerticalScrollBarEnabled = false
                isVerticalFadingEdgeEnabled = true
                setFadingEdgeLength(dp.dpi(24f))
                clipToPadding = false
                overScrollMode = View.OVER_SCROLL_NEVER
                // no padding: fading edges are drawn inside it, so the gap above row 1 lives in the grid instead
                // appsLayer doesn't clip its children (ripple, transitions), so clip the list to its own box:
                // otherwise rows draw behind the search pill and past the fading edge
                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> v.clipBounds = Rect(0, 0, v.width, v.height) }
            }
            val grid = CellLayout(activity, dp.appsCols, 1)
            scroll.addView(grid, FrameLayout.LayoutParams(MATCH_PARENT, dp.appsGrid.height() / dp.appsRows))
            appsScroll = scroll
            appsGrid = grid
            // the list ends just above the floating search pill
            appsLayer.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, contentHeight).apply {
                topMargin = listTop
            })
            letterRail = if (!prefs.appsLetterRail) null else com.oneuiclone.home.ui.LetterRail(activity, dp).also { rail ->
                // the lower part of the list, where a thumb reaches; letters stack up from just above the search pill
                val bottom = dp.searchBarTop - dp.dpi(14f)
                val top = listTop + (dp.searchBarTop - listTop) * 0.3f
                appsLayer.addView(rail, FrameLayout.LayoutParams(dp.dpi(150f), (bottom - top).toInt()).apply {
                    gravity = android.view.Gravity.END; topMargin = top.toInt()
                })
                rail.enabledNow = { state.state == StateController.State.APPS && !state.isTransitioning && search == null && (appsScroll?.alpha ?: 0f) > 0.5f }
                rail.onLetter = { i -> scrollAppsTo(i) }
            }
        }
        // the rail shows and hides with the list (search fades the list, not the layer); hooked once, as views rebuild
        if (!railHooked) {
            railHooked = true
            root.viewTreeObserver.addOnPreDrawListener {
                val scroll = appsScroll
                val rail = letterRail
                if (scroll != null && rail != null && rail.alpha != scroll.alpha) rail.alpha = scroll.alpha
                true
            }
        }
        searchPill = SearchPill(activity, dp, activity.getString(R.string.search_hint)).apply {
            if (search != null) visibility = View.INVISIBLE
        }
        searchPill.setOnClickListener { openSearch() }
        val gap = dp.dpi(8f)
        val total = dp.searchBarWidth + gap + dp.searchBarHeight
        appsLayer.addView(searchPill, FrameLayout.LayoutParams(dp.searchBarWidth, dp.searchBarHeight).apply {
            leftMargin = (dp.widthPx - total) / 2
            topMargin = dp.searchBarTop
        })
        moreButton = SearchPill(activity, dp, "", circle = true).apply {
            contentDescription = "Settings"
            setOnClickListener { onSettingsButton() }
        }
        appsLayer.addView(moreButton, FrameLayout.LayoutParams(dp.searchBarHeight, dp.searchBarHeight).apply {
            leftMargin = (dp.widthPx - total) / 2 + dp.searchBarWidth + gap
            topMargin = dp.searchBarTop
        })
    }

    /** An app list that arrived mid-drag / with a folder or menu open, applied once Home is idle again. */
    private var deferredApps: List<AppInfo>? = null
    private val applyDeferredApps = Runnable { deferredApps?.let { deferredApps = null; onAppsChanged(it) } }

    /** Rebinding now would pull views out from under a drag, an open folder or a long-press menu. */
    private fun busyForRebind() = drag.isDragging || folders.isOpen || popup != null ||
        launchCard != null || launchLeadIn != null || pendingLaunch != null || effectContent != null || state.isTransitioning

    override fun onAppsChanged(apps: List<AppInfo>) {
        if (model?.ready == true && busyForRebind()) {
            deferredApps = apps
            if (folders.isOpen && popup == null && !drag.isDragging) {
                val m = model
                val r = repo
                if (m != null && r != null) {
                    folders.sync(
                        findIcon = { findView(it) as? FolderIconView },
                        findFolder = { id -> m.items.firstOrNull { it is HomeItem.Folder && it.id == id } as? HomeItem.Folder },
                        loadApps = { f ->
                            val its = m.appsInFolder(f.id).filter { r.get(it.key) != null }
                            its.mapNotNull { r.get(it.key) } to its
                        },
                    )
                }
            }
            root.removeCallbacks(applyDeferredApps)
            root.postDelayed(applyDeferredApps, 300)
            return
        }
        root.removeCallbacks(applyDeferredApps)
        deferredApps = null
        iconsPending = false
        val changedPkgs = repo?.lastChangedPackages ?: emptySet()
        // the rest of the icons after a space switch took its Home's drawn-ahead ones: Home already shows them, so only
        // the Apps screen is bound again (rebuilding Home mid-switch would cost frames)
        val adopted = adoptedHome
        adoptedHome = null
        if (adopted != null && changedPkgs.isEmpty() && model?.ready == true && apps.size == knownApps.size &&
            apps.all { it.key in knownApps } && adopted.all { (k, b) -> repo?.get(k)?.icon === b }) {
            if (state.state == StateController.State.HOME && !state.isTransitioning) appsDirty = true
            else { appsDirty = false; bindApps() }
            afterBind?.let { afterBind = null; it() }
            return
        }
        val wasPhase1 = phase1Pending
        phase1Pending = false
        changedPkgs.forEach { pkg ->
            splashLook.invalidate(pkg)   // an update may bring a new splash colour or icon
            recentLaunches.keys.removeIf { it.packageName == pkg }
            openTiming.invalidatePackage(pkg)
        }
        playStoreNames?.sync(apps.map { it.key.component.packageName }, forcePackages = changedPkgs)
        searchSources.refresh()                        // first run: suggestions ready before search first opens
        if (prefs.cardOpen || prefs.wallpaperOpen) splashLook.prefetch(apps.map { it.activityInfo })
        val m = model ?: return
        if (!m.ready && !m.load()) {
            if (m.layoutId == 0) { m.createDefault(dp.wholeCols, dp.wholeRows - com.oneuiclone.home.model.Layouts.extraRows(dp.dockHidden, dp.searchHidden)); firstRun = true }
            else m.startEmpty()
        }
        adaptModel(m)
        m.prune()
        if (knownApps.isNotEmpty() && prefs.addNewApps) {
            // an app back from an update was "new" to the last list but kept its spot (prune): not a second icon
            val onHome = m.items.mapNotNullTo(HashSet()) { (it as? HomeItem.App)?.key }
            apps.filter { it.key !in knownApps && it.key !in onHome }.forEach { addToHome(it, rebind = false) }
        }
        knownApps = apps.map { it.key }.toHashSet()
        reflowGrid(m)
        bindAll()
        if (wasPhase1) adoptedHome = homeAppKeys().associateWith { repo?.get(it)?.icon }
    }

    private var knownApps: Set<com.oneuiclone.home.model.AppKey> = emptySet()

    /** Move items that no longer fit after a grid change into free cells (One UI keeps everything). */
    private fun reflowGrid(m: WorkspaceModel) {
        var changed = false
        for (it in m.items.filter { it.container == Container.WORKSPACE }) {
            if (it.x + it.spanX > dp.homeCols || it.y + it.spanY > dp.homeRows) {
                if (it is HomeItem.Widget) { it.sx = it.sx.coerceAtMost(dp.homeCols); it.sy = it.sy.coerceAtMost(dp.homeRows) }
                var page = it.screen
                var pos = m.findSpace(page, it.spanX, it.spanY, dp.homeCols, dp.homeRows)
                while (pos == null) { page++; if (page >= m.pageCount) m.pageCount = page + 1; pos = m.findSpace(page, it.spanX, it.spanY, dp.homeCols, dp.homeRows) }
                it.screen = page; it.x = pos.first; it.y = pos.second
                changed = true
            }
        }
        if (changed) m.save()
    }

    private var wallpaperBright = false
    private var wallpaperDark = false

    /** WallpaperColors → One UI white-background mode for labels, dots and status bar. */
    fun updateWallpaperColors() {
        val colors = pendingSpaceColors ?: try { android.app.WallpaperManager.getInstance(activity).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM) } catch (_: Exception) { null }
        wallpaperBright = colors != null && (colors.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
        val dark = colors != null && (colors.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_THEME) != 0
        wallpaperDark = dark
        applyTextMode()
        indicator.darkWallpaper = dark
        appsIndicator?.darkWallpaper = dark
        val sysAccent = try { activity.getColor(android.R.color.system_accent1_400) } catch (_: Exception) { 0 }
        if (sysAccent != 0) com.oneuiclone.home.ui.WallpaperHistory.recordCurrentAccent(activity, sysAccent)
        if (::homeSearch.isInitialized) homeSearch.setSpaceInk(com.oneuiclone.home.ui.SpaceInk.active(activity))
    }

    private fun applyTextMode() {
        val homeDark = wallpaperBright && rewind == null && state.state == StateController.State.HOME && !folders.isOpen && !edit.isActive
        fun walk(g: ViewGroup, darkLabels: Boolean) {
            for (i in 0 until g.childCount) {
                val c = g.getChildAt(i)
                if (c is IconView) c.darkText = darkLabels else if (c is ViewGroup) walk(c, darkLabels)
            }
        }
        walk(homeLayer, wallpaperBright)
        indicator.darkDots = wallpaperBright
        homeSearch.darkInk = wallpaperBright
        updatePill.darkInk = wallpaperBright
        @Suppress("DEPRECATION")
        val flags = activity.window.decorView.systemUiVisibility
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = if (homeDark)
            flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        else flags and (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
    }

    private fun applyBadge(v: IconView, pkgs: List<Pair<String, android.os.UserHandle>>) {
        v.badgeNumber = prefs.badgeNumbers
        v.badgeStyle = prefs.badgeStyle
        v.badgeCount = if (!prefs.badges) 0 else pkgs.sumOf { BadgeService.count(it.first, it.second) }
    }

    /** Refresh badge counts on icons in the requested layers. */
    fun updateBadges(home: Boolean = true, apps: Boolean = true, overlays: Boolean = true) {
        val r = repo ?: return
        val m = model
        fun walk(g: ViewGroup) {
            for (i in 0 until g.childCount) {
                val c = g.getChildAt(i)
                if (c is IconView) {
                    when (val it = c.item) {
                        is HomeItem.App -> r.get(it.key)?.let { a -> applyBadge(c, listOf(a.key.component.packageName to a.user)) }
                        is HomeItem.Folder -> applyBadge(c, m?.appsInFolder(it.id)?.mapNotNull { f -> r.get(f.key) }?.map { a -> a.key.component.packageName to a.user } ?: emptyList())
                        else -> c.appInfo?.let { a -> applyBadge(c, listOf(a.key.component.packageName to a.user)) }
                    }
                } else if (c is ViewGroup) walk(c)
            }
        }
        if (home) walk(homeLayer)
        if (apps) walk(appsLayer)
        if (overlays) walk(overlay)
    }

    private val badgeListener = { updateBadges() }

    private fun bindAll() {
        bindWorkspace()
        if (state.state == StateController.State.HOME && !state.isTransitioning) {
            // Defer instantiating 100+ Apps-drawer IconViews until the user actually opens the Apps screen.
            appsDirty = true
        } else {
            appsDirty = false
            bindApps()
        }
        bound = true
        if (!iconsPending) afterBind?.let { afterBind = null; it() }
        scheduleLayoutThumb()
        scheduleSpacesPrep()
        updateWallpaperColors()
        if (firstRun) {
            firstRun = false
            val queue = ArrayDeque(model?.defaultWidgets.orEmpty().mapNotNull { w -> defaultProvider(w)?.let { w to it } })
            if (queue.isNotEmpty()) {
                seeding = true
                root.postDelayed({ addDefaultWidgets(queue) }, 600)
            }
        }
        activity.showSetupIfDue()
    }

    /** The installed provider for a default-layout widget, if any (see WorkspaceModel.DefaultWidget). */
    private fun defaultProvider(w: com.oneuiclone.home.model.WorkspaceModel.DefaultWidget): android.appwidget.AppWidgetProviderInfo? =
        widgets.providers()
            .filter { it.provider.packageName in w.packages && it.provider.className.contains(w.classHint, ignoreCase = true) }
            .sortedBy { w.packages.indexOf(it.provider.packageName) }
            .maxByOrNull { if (it.targetCellWidth == w.sx && it.targetCellHeight == w.sy) 1 else 0 }

    /**
     * The default layout's widgets one after another: each may ask the user to allow it (one dialog at a time, and
     * none after "Always allow"); one they turn down just leaves its spot empty. Setup shows once they're all in.
     */
    private fun addDefaultWidgets(queue: ArrayDeque<Pair<com.oneuiclone.home.model.WorkspaceModel.DefaultWidget, android.appwidget.AppWidgetProviderInfo>>) {
        val (w, info) = queue.removeFirstOrNull() ?: run {
            seeding = false
            activity.showSetupIfDue()
            return
        }
        widgets.add(info, onCancel = { addDefaultWidgets(queue) }) { id, i ->
            placeWidget(id, i, 0, w.x to w.y, w.sx to w.sy)
            addDefaultWidgets(queue)
        }
    }

    fun placeWidget(appWidgetId: Int, info: android.appwidget.AppWidgetProviderInfo, page: Int = workspace.currentPage,
                    at: Pair<Int, Int>? = null, span: Pair<Int, Int>? = null) {
        val m = model ?: return
        val (sx, sy) = span ?: widgets.spanFor(info, dp)
        var p = page
        var pos = at?.takeIf { !m.isOccupied(p, it.first, it.second, sx, sy) } ?: m.findSpace(p, sx, sy, dp.homeCols, dp.homeRows)
        while (pos == null) {
            p++
            if (p >= m.pageCount) m.pageCount = p + 1
            pos = m.findSpace(p, sx, sy, dp.homeCols, dp.homeRows)
        }
        m.items += HomeItem.Widget(m.newId(), appWidgetId, info.provider, Container.WORKSPACE, p, pos.first, pos.second, sx, sy,
            repo?.serialOf(info.profile) ?: -1)
        m.save()
        bindWorkspace()
        workspace.post { workspace.snapToPage(p) }
    }

    private fun pagePadding(cl: CellLayout, grid: Rect) {
        cl.setPadding(grid.left, grid.top, dp.widthPx - grid.right, dp.heightPx - grid.bottom)
    }

    private var pendingInitialPage: Int? = initialPage.takeIf { it > 0 }

    fun currentPage(): Int = if (::workspace.isInitialized) workspace.currentPage else (pendingInitialPage ?: 0)

    private var widgetPalette: WidgetPalette? = null

    fun bindWorkspace() {
        val m = model ?: return
        val r = repo ?: return
        widgetPalette = WidgetPalette.from(activity, prefs, iconFactory.isNight())
        // dark mode or the palette may have changed since the pills were made: Pixel Match's plate follows both
        if (::homeSearch.isInitialized) {
            val tint = themedFolderTint() ?: FolderIconView.defaultGlassTint
            if (homeSearch.folderTint != tint) { homeSearch.folderTint = tint; updatePill.folderTint = tint }
        }
        val keep = pendingInitialPage?.also { pendingInitialPage = null } ?: workspace.currentPage
        workspace.removeAllViews()
        val pages = maxOf(m.pageCount, (m.items.filter { it.container == Container.WORKSPACE }.maxOfOrNull { it.screen } ?: 0) + 1)
        m.pageCount = pages
        for (p in 0 until pages) {
            val cl = CellLayout(activity, dp.homeCols, dp.homeRows, subdivisions = dp.unit > 1)
            pagePadding(cl, dp.workspaceGrid)
            workspace.addView(cl, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        hotseat.removeAllViews()
        val dock = m.items.filter { it.container == Container.HOTSEAT }.sortedBy { it.x }
        hotseat.cols = dock.size.coerceIn(1, 7)
        dock.forEachIndexed { i, it -> it.x = i }
        for (item in m.items) {
            if (item is HomeItem.Widget) {
                if (item.container != Container.WORKSPACE) continue
                val hv = builtInWidget(item)
                    ?: widgets.createView(activity, item.appWidgetId, dp, item.sx, item.sy, widgetPalette) ?: continue
                val wc = com.oneuiclone.home.ui.WidgetContainer(activity, item, hv, dp.widgetPaddingPx)
                if (hv is com.oneuiclone.home.widgets.WidgetManager.RoundedWidgetView) applyWidgetStyle(wc)
                applyWidgetAlign(wc)
                wc.onLongPress = { showWidgetOptions(it) }
                wc.onDragStart = { c, x, y ->
                    if (prefs.lockLayout || edit.isActive) false else {
                        popup?.dismiss(); resizeFrame?.dismiss(); ripple.reset()
                        drag.startWidget(c, x, y); true
                    }
                }
                wc.onDragMove = { x, y -> drag.move(x, y) }
                wc.onDragEnd = { drag.drop() }
                (workspace.pageAt(item.screen) as? CellLayout)?.addCell(wc, item.x, item.y, item.sx, item.sy)
                continue
            }
            val v = createItemView(item, r) ?: continue
            when (item.container) {
                Container.WORKSPACE -> { v.showLabel = prefs.homeLabels; v.sizeOverride = 0; (workspace.pageAt(item.screen) as? CellLayout)?.addCell(v, item.x, item.y, item.spanX, item.spanY) }
                Container.HOTSEAT -> { v.showLabel = false; v.sizeOverride = dp.dockIconSizePx(dock.size); hotseat.addCell(v, item.x, 0) }
                Container.FOLDER -> Unit
            }
        }
        indicator.count = pages
        fitSearchRow()
        edit.refreshPages()
        val targetPage = keep.coerceAtMost(pages - 1)
        workspace.setCurrentPageImmediately(targetPage)
        indicator.setPage(targetPage, false)
        folders.sync(
            findIcon = { findView(it) as? FolderIconView },
            findFolder = { id -> m.items.firstOrNull { it is HomeItem.Folder && it.id == id } as? HomeItem.Folder },
            loadApps = { f ->
                val its = m.appsInFolder(f.id).filter { r.get(it.key) != null }
                its.mapNotNull { r.get(it.key) } to its
            },
        )
        updateBadges(home = true, apps = false, overlays = true) // new views: an edit mustn't drop badges until the next resume
    }

    private var resizeFrame: com.oneuiclone.home.ui.WidgetResizeFrame? = null

    private fun showWidgetOptions(wc: com.oneuiclone.home.ui.WidgetContainer) {
        popup?.dismiss()
        val m = model ?: return
        val info = widgets.appWidgetManager.getAppWidgetInfo(wc.item.appWidgetId)
        val bubbles = wc.item.provider == bubblesProvider
        val iconLike = bubbles || com.oneuiclone.home.widgets.QuickOpenWidget.kindOf(activity, wc.item.provider) != null ||
            wc.item.provider == quickPairProvider
        val opts = arrayListOf(
            com.oneuiclone.home.ui.QuickOption("Remove", com.oneuiclone.home.ui.QuickOption.REMOVE) {
                m.items.remove(wc.item); widgets.delete(wc.item.appWidgetId); m.save(); bindWorkspace()
            },
        )
        opts += com.oneuiclone.home.ui.QuickOption("Style", com.oneuiclone.home.ui.QuickOption.STYLE) { showWidgetStyle(wc) }
        // centred in its rows, or level with the icons beside it. The 2×1 pill keeps its own setting (it moves the
        // pill inside its view); the Bubbles widget is a labelled icon already, so it's always level with them.
        val pair = wc.getChildAt(0) as? com.oneuiclone.home.ui.QuickOpenPairView
        if (pair != null) {
            opts += com.oneuiclone.home.ui.QuickOption(if (pair.centred) "Align with icons" else "Centre in row",
                com.oneuiclone.home.ui.QuickOption.STYLE) {
                pair.centred = !pair.centred
                com.oneuiclone.home.widgets.QuickOpenWidget.setPairCentred(activity, wc.item.appWidgetId, pair.centred)
            }
        } else if (!bubbles) {
            val styles = com.oneuiclone.home.widgets.WidgetStyles
            val aligned = styles.iconAligned(activity, wc.item.appWidgetId)
            opts += com.oneuiclone.home.ui.QuickOption(if (aligned) "Centre in row" else "Align with icons",
                com.oneuiclone.home.ui.QuickOption.STYLE) {
                styles.setIconAligned(activity, wc.item.appWidgetId, !aligned)
                applyWidgetAlign(widgetContainer(wc.item.appWidgetId) ?: wc)
            }
        }
        // Bubble, Split and the 2×1's settings are for other launchers (name under it); here Align with icons does that
        if (info?.configure != null && (bubbles || !iconLike)) {
            opts += com.oneuiclone.home.ui.QuickOption(if (bubbles) "Configure" else "Settings", com.oneuiclone.home.ui.QuickOption.EDIT) {
                configureWidget(wc.item.appWidgetId)
            }
        }
        if (info != null && info.resizeMode != android.appwidget.AppWidgetProviderInfo.RESIZE_NONE && !prefs.lockLayout) {
            val minX = maxOf(1, kotlin.math.ceil(info.minResizeWidth.coerceAtLeast(1) / dp.cellWidth.toFloat()).toInt())
            val minY = maxOf(1, kotlin.math.ceil(info.minResizeHeight.coerceAtLeast(1) / dp.cellHeight.toFloat()).toInt())
            resizeFrame?.dismiss()
            val f = com.oneuiclone.home.ui.WidgetResizeFrame(activity, dp, m, wc.item,
                if ((info.resizeMode and android.appwidget.AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0) minX else wc.item.sx,
                if ((info.resizeMode and android.appwidget.AppWidgetProviderInfo.RESIZE_VERTICAL) != 0) minY else wc.item.sy,
                { bindWorkspace() }, { resizeFrame = null })
            overlay.addView(f, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            resizeFrame = f
        }
        val title = info?.loadLabel(activity.packageManager) ?: "Widget"
        val p = com.oneuiclone.home.ui.QuickOptionPopup(activity, dp, iconFactory, title, emptyList(), opts, { popup = null }, null,
            { rect, done -> snapshotBehind(rect, done) })
        p.passThroughOutside = true                     // the resize handles sit under the popup's scrim
        overlay.addView(p, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val loc = IntArray(2); wc.getLocationInWindow(loc)
        p.showFor(Rect(loc[0], loc[1], loc[0] + wc.width, loc[1] + wc.height), false)
        popup = p
    }

    private fun configureWidget(appWidgetId: Int) {
        try { widgets.host.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, 0, null) } catch (_: Exception) {}
    }

    private val bubblesProvider by lazy { com.oneuiclone.home.widgets.BubblesWidget.provider(activity) }
    /** Each widget's cascade (icons and their shadows), kept while it shows the same icon bitmaps (bindWorkspace runs often). */
    private class BubbleLayers(val icons: List<android.graphics.Bitmap>, val plate: Int?, val minimal: Boolean, val stencil: Boolean) {
        val layers = com.oneuiclone.home.widgets.BubblesWidget.layers(
            if (plate == null) icons else icons.map { com.oneuiclone.home.widgets.BubblesWidget.framedIcon(it, plate) },
            minimal, stencil)
    }
    private val bubbleLayers = HashMap<Int, BubbleLayers>()

    /**
     * The Bubbles widget on Home: its apps' Home icons cascading back from the first, labelled like an icon and
     * following the icon style, Frosted glass included ([BubblesIconView]); it opens them in bubbles, or its
     * configuration while it has none.
     */
    private fun bubblesView(item: HomeItem.Widget, style: WidgetStyles.BuiltIn): IconView {
        val bw = com.oneuiclone.home.widgets.BubblesWidget
        // This cascade lives on Home, independently of the Apps screen's icon choice.
        val apps = bw.apps(activity, item.appWidgetId).mapNotNull { repo?.get(it) }.take(bw.MAX)
        val colors = style.colors
        val plain = colors.takeIf { style.iconTransparency == null }
        val icons = apps.map { if (plain == null) it.icon else it.drawerIcon }
        val minimal = plain == null && widgetPalette?.bare == true
        val stencil = plain == null && prefs.themedIcons && prefs.iconLook == IconFactory.LOOK_STENCIL
        val cascade = bubbleLayers[item.appWidgetId]?.takeIf {
            it.icons == icons && it.plate == plain?.plate && it.minimal == minimal && it.stencil == stencil
        } ?: BubbleLayers(icons, plain?.plate, minimal, stencil).also { bubbleLayers[item.appWidgetId] = it }
        return com.oneuiclone.home.ui.BubblesIconView(activity, dp).apply {
            layers = cascade.layers
            containerShape = layers.isEmpty()
            label = activity.getString(R.string.bubbles_widget)
            contentDescription = label
            showLabel = prefs.homeLabels
            isLongClickable = false                       // the widget container owns the long-press
            setOnClickListener { openBubbles(item.appWidgetId, this) }
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { cancelUnlockSettle(); schedulePressRipple({ homeSiblings() }, ev.rawX, ev.rawY) }
                    MotionEvent.ACTION_CANCEL -> cancelPressRipple(settle = true)
                    MotionEvent.ACTION_UP -> cancelPressRipple(settle = false)
                }
                false
            }
        }
    }

    /** A tap on a Bubbles widget: its apps open in bubbles, and [view] shows it until the system has answered for each. */
    private fun openBubbles(appWidgetId: Int, view: com.oneuiclone.home.ui.BubblesIconView) {
        val r = repo ?: return
        if (prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val bw = com.oneuiclone.home.widgets.BubblesWidget
        val apps = bw.apps(activity, appWidgetId).mapNotNull { r.get(it) }.filter { AppBubbles.supports(it) }.take(bw.MAX)
        if (apps.isEmpty()) { configureWidget(appWidgetId); return }
        if (bw.open(activity, apps) { i, _ -> view.appDone(i) }) view.startOpening(apps.size)
    }

    private var quickOpen: com.oneuiclone.home.ui.QuickOpenPanel? = null

    /** The Bubble / Split widgets' and panel's frosted tint (QuickOpenWidget.frost). */
    private fun quickOpenFrost() = com.oneuiclone.home.widgets.QuickOpenWidget.frost(activity, iconFactory.isNight(), prefs.iconPlateAlpha)

    /** Smoked glass on uncoloured folders for Puffy, Dark and dark Glass. */
    private fun smokedHomeGlass(): Boolean =
        prefs.darkIcons ||
        (prefs.themedIcons && (prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_PUFFY ||
            (prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_IOS &&
                com.oneuiclone.home.icons.IconFactory.lookNight(prefs.iconMode, iconFactory.isNight()))))

    private fun builtInStyle(item: HomeItem.Widget): WidgetStyles.BuiltIn {
        val pkg = item.provider.packageName
        return WidgetStyles.builtIn(WidgetStyles.theme(activity, item.appWidgetId, pkg),
            WidgetStyles.transparency(activity, item.appWidgetId, pkg), widgetPalette, iconFactory.isNight())
    }

    private fun builtInWidget(item: HomeItem.Widget): View? {
        if (item.provider.packageName != activity.packageName) return null
        val style = builtInStyle(item)
        val quick = com.oneuiclone.home.widgets.QuickOpenWidget.kindOf(activity, item.provider)
        if (item.provider == quickPairProvider) return quickPairView(item.appWidgetId, style)
        if (item.provider == layoutsGridProvider) return layoutTilesView(style)
        val tile = when {
            item.provider == bubblesProvider -> bubblesView(item, style)
            quick != null -> quickOpenView(quick)
            item.provider == layoutSwitchProvider -> layoutSwitchView()
            else -> return null
        }
        applyTileStyle(tile, quick, style)
        return tile
    }

    /** Single symbols follow plate-less themes. Multi-control widgets retain a subtle shared surface. */
    private fun WidgetPalette.singleTileTint() = if (bare) 0 else plate
    private fun widgetMask() = com.oneuiclone.home.icons.IconShape.path(dp.iconSizePx.toFloat(),
        com.oneuiclone.home.icons.IconShape.container)

    /** Pixel Match's plate and symbol colours as Home's icons have them now, in [colour] (0 = the palette's). */
    private fun pixelTones(colour: Int = prefs.themeColor) = com.oneuiclone.home.icons.PixelMatch.tones(activity, colour,
        com.oneuiclone.home.icons.IconFactory.lookNight(prefs.iconMode, iconFactory.isNight()))

    private fun themedFolderTint(): Int? = if (smokedHomeGlass())
        com.oneuiclone.home.icons.Puffy.FOLDER_TINT       // Puffy, Dark, Glass dark mode: smoked dark glass
    else if (prefs.themedIcons && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CARBON)
        com.oneuiclone.home.icons.Carbon.FOLDER
    else if (prefs.themedIcons && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CLOUD_CLAY)
        com.oneuiclone.home.icons.Neumorph.CLAY_FOLDER
    else if (prefs.themedIcons && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_OBSIDIAN_TACTILE)
        com.oneuiclone.home.icons.Neumorph.OBSIDIAN_FOLDER
    else if (prefs.isPixelMatch) pixelTones().plate       // the icons' own plate, so a folder reads as one of them
    else if (prefs.themedIcons && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_FLUID)
        com.oneuiclone.home.icons.Fluid.FOLDER_TINT       // Liquid Silk: light frosted glass
    else if (!prefs.seeThroughPlates) null else
        (com.oneuiclone.home.icons.IconFactory.themeAccent(activity) and 0x00FFFFFF) or ((prefs.iconTintAlpha.coerceIn(0f, 1f) * 255).toInt() shl 24)

    /** A Bubble or Split widget's tile, in the folders' and widgets' shape. */
    private fun quickOpenTile(kind: com.oneuiclone.home.widgets.QuickOpenWidget.Kind, style: WidgetStyles.BuiltIn): android.graphics.Bitmap {
        val colors = style.colors
        val styledSplit = style.iconTransparency == 100 && kind == com.oneuiclone.home.widgets.QuickOpenWidget.Kind.SPLIT
        return if (styledSplit &&
            prefs.themedIcons && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CARBON)
            com.oneuiclone.home.icons.Carbon.split(activity, dp.iconSizePx)
        else if (styledSplit && prefs.neumorphStyle != null)
            com.oneuiclone.home.icons.Neumorph.split(prefs.neumorphStyle!!, dp.iconSizePx)
        else com.oneuiclone.home.widgets.QuickOpenWidget.tile(
            kind, dp.iconSizePx, colors.singleTileTint(), mask = widgetMask(), ink = colors.ink, rim = colors.rim)
    }

    /** The Bubble or Split widget on Home: its tile alone (no name), centred in its cell; a tap opens its panel ([openQuickOpen]). */
    private fun quickOpenView(kind: com.oneuiclone.home.widgets.QuickOpenWidget.Kind): IconView =
        IconView(activity, dp).apply {
            containerShape = true
            label = com.oneuiclone.home.widgets.QuickOpenWidget.label(activity, kind)
            contentDescription = label
            showLabel = false                             // no name: the icon sits centred in its cell
            isLongClickable = false                       // the widget container owns the long-press
            val icon = this
            setOnClickListener { openQuickOpen(kind, QuickOpenSource(
                bounds = { Rect().also { icon.iconBoundsOnScreen(it) } },
                look = { icon.displayedIcon() ?: requireNotNull(icon.icon) },
                shadow = icon.outerShadow(),
                // and its shadow
                hole = { Rect().also { icon.iconBoundsOnScreen(it) }.apply { inset(-width() / 8, -height() / 8) } },
                hide = { icon.iconVisible = !it })) }
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { cancelUnlockSettle(); schedulePressRipple({ homeSiblings() }, ev.rawX, ev.rawY) }
                    MotionEvent.ACTION_CANCEL -> cancelPressRipple(settle = true)
                    MotionEvent.ACTION_UP -> cancelPressRipple(settle = false)
                }
                false
            }
        }

    private val quickPairProvider by lazy { com.oneuiclone.home.widgets.QuickOpenWidget.pairProvider(activity) }

    /** The 2×1 Multi Bubble & Split widget on Home: one frosted pill, each half opening its own panel, which Home zooms out behind. */
    private fun quickPairView(appWidgetId: Int, style: WidgetStyles.BuiltIn): com.oneuiclone.home.ui.QuickOpenPairView =
        com.oneuiclone.home.ui.QuickOpenPairView(activity, dp, style.colors.plate, style.colors.ink, style.colors.rim).apply {
            if (style.glass) glass = widgetGlass
            centred = com.oneuiclone.home.widgets.QuickOpenWidget.pairCentred(activity, appWidgetId)
            label = ""
            contentDescription = activity.getString(R.string.quick_pair_widget)
            onPress = { ev, down ->
                if (down) { cancelUnlockSettle(); schedulePressRipple({ homeSiblings() }, ev.rawX, ev.rawY) }
                else cancelPressRipple(settle = ev.actionMasked == MotionEvent.ACTION_CANCEL)
            }
            onTap = { kind -> openQuickOpen(kind, null) }
        }

    /**
     * What a 1×1 widget's panel comes out of on Home: its icon. [bounds] in window coordinates; [look] as it shows
     * (glass included); [hole] what Home's blurred picture leaves out; [hide] takes it off Home while the panel
     * stands for it.
     */
    private class QuickOpenSource(val bounds: () -> Rect, val look: () -> android.graphics.Bitmap,
                                  val shadow: com.oneuiclone.home.icons.Neumorph.OuterShadow?,
                                  val hole: () -> Rect, val hide: (Boolean) -> Unit)

    /**
     * The Bubble / Split panel over Home (iOS 27's Search or Ask, mockup A): Home blurred behind it, the bar out of the
     * widget ([src]); with no [src] (the 2×1) Home shrinks and fades out behind it instead. Bubble first needs bubbles
     * set up, as the Bubbles widget does.
     */
    private fun openQuickOpen(kind: com.oneuiclone.home.widgets.QuickOpenWidget.Kind, src: QuickOpenSource?) {
        val r = repo ?: return
        val qo = com.oneuiclone.home.widgets.QuickOpenWidget
        if (quickOpen != null || quickOpenPending || search != null || edit.isActive || folders.isOpen || drag.isDragging || popup != null) return
        if (prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        if (kind != com.oneuiclone.home.widgets.QuickOpenWidget.Kind.SPLIT && qo.needsBubbleSetup(activity)) return
        if (src == null) { showQuickOpen(kind, r, null, null); return }
        // Home's picture first (a frame or two), so the blur fades in with the bar instead of popping in after it
        quickOpenPending = true
        // the widget's icon flies off as the bar, so Home's blurred picture is taken without it
        val icon = src.hole()
        val loc = IntArray(2); root.getLocationInWindow(loc)
        icon.offset(-loc[0], -loc[1])
        snapshotBehind(Rect(0, 0, root.width, root.height), { shot ->
            quickOpenPending = false
            if (quickOpen == null && search == null && !edit.isActive && !folders.isOpen) showQuickOpen(kind, r, shot, src)
        }, holes = listOf(icon))
        root.postDelayed({ quickOpenPending = false }, 500)          // PixelCopy turned down: let the next tap try again
    }

    private var quickOpenPending = false

    private fun showQuickOpen(kind: com.oneuiclone.home.widgets.QuickOpenWidget.Kind, r: com.oneuiclone.home.model.AppRepository,
                              shot: android.graphics.Bitmap?, src: QuickOpenSource?) {
        val qo = com.oneuiclone.home.widgets.QuickOpenWidget
        lateinit var p: com.oneuiclone.home.ui.QuickOpenPanel
        p = com.oneuiclone.home.ui.QuickOpenPanel(activity, kind == com.oneuiclone.home.widgets.QuickOpenWidget.Kind.SPLIT, qo.candidates(r.apps), searchSources.snapshot.scores,
            backdrop = shot,
            // the icon as it shows (its frosted plate with the glass in it), for the bar to leave and land back as
            origin = src?.let { com.oneuiclone.home.ui.QuickOpenPanel.Origin(it.bounds(), it.look(), shadow = it.shadow) },
            glass = widgetGlass,
            frost = quickOpenFrost(),
            onBubble = { app ->
                usage.launched(app.key)
                p.close()
                qo.openBubble(activity, app) { a -> launcherApps.startMainActivity(a.key.component, a.user, null, null) }
            },
            onSplit = { top, bottom ->
                usage.launched(top.key); usage.launched(bottom.key)
                quickOpenRecents.split(top, bottom)
                // the panel stays up until the apps cover Home (onStop closes it), so Home never flashes in between
                com.oneuiclone.home.widgets.SplitLaunch.fromHome(activity, top, bottom)
                root.postDelayed({ p.close(animate = false) }, 2000)
            },
            onClosed = { _ ->
                overlay.removeView(p)
                if (quickOpen === p) quickOpen = null
                // the bar has landed exactly as the icon, so it simply takes over (no bounce)
                src?.hide(false)
                if (src == null) quickOpenHome(1f, 0f)
            },
            home = if (src == null) { scale, gone -> quickOpenHome(scale, gone) } else null,
            multi = kind == com.oneuiclone.home.widgets.QuickOpenWidget.Kind.MULTI,
            onBubbles = { apps ->
                apps.forEach { usage.launched(it.key) }
                p.close()
                com.oneuiclone.home.widgets.BubblesWidget.open(activity, apps)
            },
            // the apps' own icons unless Icons › Apply to Apps screen and search is on, so they're quick to tell apart
            iconOf = if (appsScreenThemed) { a -> a.icon } else { a -> a.drawerIcon },
            recent = if (kind == com.oneuiclone.home.widgets.QuickOpenWidget.Kind.SPLIT) quickOpenRecents.splits() else quickOpenRecents.bubbles())
        overlay.addView(p, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        quickOpen = p
        p.requestApplyInsets()
        p.open()
        src?.hide(true)                                 // the bar is the widget now, until it lands back
    }

    /** Home behind the 2×1's panel: shrunk to [scale] about its centre and [gone] faded, the wallpaper blurring in. */
    private fun quickOpenHome(scale: Float, gone: Float) {
        val away = scale != 1f || gone > 0f
        if (away && homeLayer.layerType != View.LAYER_TYPE_HARDWARE) { centrePivot(homeLayer); homeLayer.setLayerType(View.LAYER_TYPE_HARDWARE, null) }
        homeLayer.scaleX = scale; homeLayer.scaleY = scale
        homeLayer.alpha = 1f - gone
        background.set(if (away) BackgroundController.Kind.QUICK_OPEN else BackgroundController.Kind.NONE, gone)
        if (!away) homeLayer.setLayerType(View.LAYER_TYPE_NONE, null)
    }

    /** The widget's saved style: Original, or Blur (its background faded by the transparency over [widgetGlass]). */
    private fun applyWidgetStyle(wc: com.oneuiclone.home.ui.WidgetContainer) {
        val child = wc.getChildAt(0)
        val item = wc.item
        if (child is com.oneuiclone.home.widgets.WidgetManager.RoundedWidgetView) {
            val id = item.appWidgetId
            val pkg = item.provider.packageName
            child.style(WidgetStyles.blur(WidgetStyles.theme(activity, id, pkg),
                WidgetStyles.transparency(activity, id, pkg), widgetPalette), widgetGlass)
            return
        }
        // Slider previews update only this tile. Original/Blur and theme switches rebind the views.
        val style = builtInStyle(item)
        val colors = style.colors
        when (child) {
            is com.oneuiclone.home.ui.QuickOpenPairView -> child.frost = colors.plate
            is com.oneuiclone.home.widgets.LayoutsWidget.TilesView -> child.frost = colors.plate
            is IconView -> applyTileStyle(child, com.oneuiclone.home.widgets.QuickOpenWidget.kindOf(activity, item.provider), style)
        }
    }

    private fun applyTileStyle(tile: IconView, quick: com.oneuiclone.home.widgets.QuickOpenWidget.Kind?, style: WidgetStyles.BuiltIn) {
        val colors = style.colors
        tile.plateGlass = widgetGlass.takeIf { style.glass && !colors.bare }
        when {
            tile is com.oneuiclone.home.ui.BubblesIconView -> {
                if (tile.layers.isEmpty()) tile.icon = com.oneuiclone.home.widgets.BubblesWidget.emptyTile(dp.iconSizePx, widgetMask(), colors)
                val t = style.iconTransparency ?: 100
                tile.setBacking(colors.plate, .12f * (100 - t) / 100f)
            }
            quick != null -> tile.icon = quickOpenTile(quick, style)
            else -> tile.icon = com.oneuiclone.home.widgets.LayoutsWidget.tile(com.oneuiclone.home.model.Layouts.active(activity).symbol,
                dp.iconSizePx, colors.singleTileTint(), widgetMask(), colors.ink)
        }
    }

    /** Widget long-press › Align with icons / Centre in row: with Home labels off the icons are centred, so is it. */
    private fun applyWidgetAlign(wc: com.oneuiclone.home.ui.WidgetContainer) {
        if (wc.getChildAt(0) is com.oneuiclone.home.ui.QuickOpenPairView || wc.item.provider == bubblesProvider) return
        val aligned = prefs.homeLabels && com.oneuiclone.home.widgets.WidgetStyles.iconAligned(activity, wc.item.appWidgetId)
        wc.lift = if (aligned) kotlin.math.round(com.oneuiclone.home.ui.IconView.labelLift(activity, dp)).toInt() else 0
    }

    /** Widget long-press › Style. */
    private fun showWidgetStyle(wc: com.oneuiclone.home.ui.WidgetContainer) {
        resizeFrame?.dismiss()
        val id = wc.item.appWidgetId
        val styles = WidgetStyles
        fun addThemes(body: android.widget.LinearLayout, setFixedTransparency: (Int?) -> Unit) {
            val theme = styles.theme(activity, id, wc.item.provider.packageName)
            setFixedTransparency(styles.fixedTransparency(theme))
            body.addView(android.widget.TextView(activity).apply { text = "Theme"; setPadding(0, dp.dpi(16f), 0, dp.dpi(4f)) })
            val group = android.widget.RadioGroup(activity).apply { orientation = android.widget.RadioGroup.HORIZONTAL }
            val choices = listOf(styles.THEME_ICONS to "Icons", styles.THEME_AUTO to "Auto", styles.THEME_LIGHT to "Light", styles.THEME_DARK to "Dark")
            val ids = choices.map { (theme, label) ->
                val b = android.widget.RadioButton(activity).apply { text = label; this.id = View.generateViewId() }
                group.addView(b, android.widget.RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                theme to b.id
            }
            group.check(ids.first { it.first == theme }.second)
            group.setOnCheckedChangeListener { _, checked ->
                val selected = ids.first { it.second == checked }.first
                styles.setTheme(activity, id, selected)
                setFixedTransparency(styles.fixedTransparency(selected))
                bindWorkspace()                                  // re-inflates the widget in that version
            }
            body.addView(group)
        }

        saveWidgetDiagnostics(activity, backdropHandler, wc)
        // a Theme change re-creates the widget's views, so changes go to whichever container shows it now
        val current = { widgetContainer(id) ?: wc }
        var original = styles.transparency(activity, id, wc.item.provider.packageName) == null
        showStyleSheet("Widget style", wc, styles.transparency(activity, id, wc.item.provider.packageName), { t -> styles.set(activity, id, t) },
            {
                val nowOriginal = styles.transparency(activity, id, wc.item.provider.packageName) == null
                if (nowOriginal != original) bindWorkspace() else applyWidgetStyle(current())
                original = nowOriginal
            }, ::addThemes)
    }

    /** The container showing widget [appWidgetId] on the Home screen, if it's there. */
    private fun widgetContainer(appWidgetId: Int): com.oneuiclone.home.ui.WidgetContainer? {
        for (p in 0 until workspace.childCount) {
            val page = workspace.getChildAt(p) as? ViewGroup ?: continue
            for (i in 0 until page.childCount) {
                val c = page.getChildAt(i) as? com.oneuiclone.home.ui.WidgetContainer ?: continue
                if (c.item.appWidgetId == appWidgetId) return c
            }
        }
        return null
    }

    /** A folder's saved style on its closed icon: Blur shows the blurred wallpaper under its colour, faded by the transparency. */
    private fun applyFolderStyle(icon: FolderIconView, folder: HomeItem.Folder) {
        if (icon is LargeFolderIconView) {
            icon.hasCustomTint = folder.color != 0
            icon.glass = widgetGlass
            val t = com.oneuiclone.home.widgets.WidgetStyles.folderTransparency(activity, folder.id)
            icon.fillOpacity = if (t == null) 1f else 1f - t / 100f
            return
        }
        if (folder.color == 0) themedFolderTint()?.let {
            icon.bgColor = it
            icon.fillOpacity = 1f
            icon.glass = widgetGlass
            return
        }
        val t = com.oneuiclone.home.widgets.WidgetStyles.folderTransparency(activity, folder.id)
        icon.fillOpacity = if (t == null) 1f else 1f - t / 100f
        icon.glass = if (t == null) null else widgetGlass
    }

    /**
     * The Style sheet (widgets and folders), as One UI's widget settings: Original or Blur, and Blur's transparency
     * ([saved]: null = Original). [save] stores each change and [apply] shows it at once; the sheet sits at the
     * bottom (the top for an [item] in the lower half) without dimming Home, so the item stays in view.
     */
    private fun showStyleSheet(title: String, item: View, saved: Int?, save: (Int?) -> Unit, apply: () -> Unit,
                               extra: ((android.widget.LinearLayout, (Int?) -> Unit) -> Unit)? = null) {
        var transparency = saved ?: com.oneuiclone.home.widgets.WidgetStyles.DEFAULT_TRANSPARENCY
        val body = styleBody()
        val value = android.widget.TextView(activity).apply { text = "Transparency  $transparency%"; setPadding(0, dp.dpi(16f), 0, 0) }
        val slider = android.widget.SeekBar(activity).apply {
            max = 100; progress = transparency
            // room for the thumb at 0 % and 100 %, which would otherwise be cut in half
            val thumb = dp.dpi(12f)
            setPadding(thumb, dp.dpi(12f), thumb, dp.dpi(8f))
        }
        val group = android.widget.RadioGroup(activity).apply { orientation = android.widget.RadioGroup.HORIZONTAL }
        val original = android.widget.RadioButton(activity).apply { text = "Original"; this.id = View.generateViewId() }
        val blur = android.widget.RadioButton(activity).apply { text = "Blur"; this.id = View.generateViewId() }
        group.addView(original, android.widget.RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        group.addView(blur, android.widget.RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        group.check(if (saved == null) original.id else blur.id)
        var fixed: Int? = null
        fun refreshSlider() {
            slider.progress = fixed ?: transparency
            slider.isEnabled = blur.isChecked && fixed == null
            value.alpha = if (blur.isChecked) 1f else 0.4f
            slider.alpha = if (slider.isEnabled) 1f else 0.4f
        }
        refreshSlider()
        group.setOnCheckedChangeListener { _, checked ->
            save(if (checked == blur.id) transparency else null)
            refreshSlider()
            apply()
        }
        slider.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                value.text = "Transparency  $p%"
                if (fromUser) { transparency = p; save(p); apply() }
            }
            override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
        })
        body.addView(group)
        body.addView(value)
        body.addView(slider)
        extra?.invoke(body) { fixed = it; refreshSlider() }
        showStyleDialog(title, item, body)
    }

    private fun styleBody() = android.widget.LinearLayout(activity).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        setPadding(dp.dpi(24f), dp.dpi(8f), dp.dpi(24f), 0)
    }

    private fun showStyleDialog(title: String, item: View, body: View) {
        val dialog = android.app.AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(body)
            .setPositiveButton("Done", null)
            .create()
        val loc = IntArray(2)
        item.getLocationOnScreen(loc)
        val low = loc[1] + item.height / 2 > root.height / 2
        dialog.window?.apply {
            setGravity(if (low) android.view.Gravity.TOP else android.view.Gravity.BOTTOM)
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
    }

    private fun createItemView(item: HomeItem, r: AppRepository): IconView? = when (item) {
        is HomeItem.App -> {
            val app = r.get(item.key) ?: return null
            IconView(activity, dp).apply {
                this.item = item
                icon = app.icon
                // glass icons: the blurred wallpaper under the see-through plate (or Stencil's cut-out)
                if (prefs.iconGlass || app.needsPlateGlass) plateGlass = widgetGlass
                label = app.label
                contentDescription = app.label
                setOnClickListener { launch(this, app) }
                attachItem(this, item, app, false) { homeSiblings() }
            }
        }
        is HomeItem.Widget -> null
        is HomeItem.Folder -> if (item.large) {
            val content = model!!.appsInFolder(item.id).mapNotNull { r.get(it.key) }
            com.oneuiclone.home.ui.LargeFolderIconView(activity, dp).apply {
                this.item = item
                label = item.title
                apps = content.map { it.icon to it }
                if (prefs.iconGlass || content.any { it.needsPlateGlass }) plateGlass = widgetGlass
                if (item.color != 0) bgColor = item.color
                applyFolderStyle(this, item)
                setOnClickListener {
                    val i = hitApp(lastTouchX, lastTouchY)
                    val tapped = if (i >= 0) apps.getOrNull(i)?.second as? AppInfo else null
                    if (tapped != null) launch(this, tapped, slotFor(i))
                    else {
                        val its = model!!.appsInFolder(item.id).filter { r.get(it.key) != null }
                        ripple.settle(snap = this)            // a tap opens the folder: no press bounce behind it
                        folders.open(this, item, its.mapNotNull { r.get(it.key) }, its)
                    }
                }
                attachItem(this, item, null, false) { homeSiblings() }
            }
        } else {
            val content = model!!.appsInFolder(item.id).mapNotNull { r.get(it.key) }
            FolderIconView(activity, dp).apply {
                this.item = item
                label = item.title
                previews = content.map { it.previewIcon }
                previewKeys = content.map { it.key }
                if (item.color != 0) bgColor = item.color
                applyFolderStyle(this, item)
                setOnClickListener {
                    val its = model!!.appsInFolder(item.id).filter { r.get(it.key) != null }
                    // a tap opens the folder: the press bounce stops (Home eases still behind the pop-up) and the
                    // card comes out of the icon where it rests, which is also where the close lands
                    ripple.settle(snap = this)
                    folders.open(this, item, its.mapNotNull { r.get(it.key) }, its)
                }
                attachItem(this, item, null, false) { homeSiblings() }
            }
        }
    }

    private fun homeSiblings(): List<View> {
        val out = ArrayList<View>()
        (workspace.pageAt(workspace.currentPage) as? ViewGroup)?.let { g -> for (i in 0 until g.childCount) out += g.getChildAt(i) }
        for (i in 0 until hotseat.childCount) out += hotseat.getChildAt(i)
        return out
    }

    /** Apps-screen icons currently on screen (the ripple only moves what can be seen). */
    private fun appsSiblings(): List<View> {
        appsPager?.let { pager ->
            val page = pager.pageAt(pager.currentPage) as? ViewGroup ?: return emptyList()
            return (0 until page.childCount).map { page.getChildAt(it) }
        }
        val scroll = appsScroll ?: return emptyList()
        val grid = appsGrid ?: return emptyList()
        val top = scroll.scrollY - grid.top
        val bottom = top + scroll.height
        return (0 until grid.childCount).map { grid.getChildAt(it) }.filter { it.bottom > top && it.top < bottom }
    }

    /**
     * Touch handling shared by every icon: press bounce, long-press → quick options, then drag once
     * the finger moves past the touch slop (popup dismisses, One UI behaviour).
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun attachItem(v: IconView, item: HomeItem?, app: AppInfo?, fromApps: Boolean, siblings: () -> List<View>) {
        v.setOnLongClickListener {
            v.parent?.requestDisallowInterceptTouchEvent(true)
            showQuickOptions(v, item, app, fromApps)
            dragArmed = v
            longPressAt = android.os.SystemClock.uptimeMillis()
            true
        }
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    armX = ev.rawX; armY = ev.rawY
                    gliding = false
                    glideOk = null
                    app?.let { shortcutLoader.prefetch(it) }      // ready by the time a long-press fires
                    cancelUnlockSettle()
                    schedulePressRipple(siblings, ev.rawX, ev.rawY)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (drag.isDragging) { drag.move(ev.rawX, ev.rawY); return@setOnTouchListener true }
                    val moved = dragArmed === v && kotlin.math.hypot(ev.rawX - armX, ev.rawY - armY) > slop
                    // Glide: sliding onto the card picks a row; anywhere else drags the icon as before. Only when
                    // the finger rested a moment after the buzz (it read the menu): moving straight off on the
                    // buzz is always a drag, so moving an icon a row up (under the card) still works. On the
                    // icon or the gap up to the card it waits, but only if the finger set off towards the card
                    // (sideways and away-from-card moves drag at once). Leaving the card off its far sides
                    // picks the icon up from there.
                    if (moved && glideOk == null) glideOk = popup != null && android.os.SystemClock.uptimeMillis() - longPressAt >= GLIDE_SETTLE_MS
                    val p = popup
                    if (moved && p != null && glideOk == true) {
                        when (p.glideZone(ev.rawX, ev.rawY, slop.toFloat())) {
                            com.oneuiclone.home.ui.QuickOptionPopup.ZONE_CARD -> {
                                gliding = true
                                p.glideAt(ev.rawX, ev.rawY)
                                return@setOnTouchListener true
                            }
                            com.oneuiclone.home.ui.QuickOptionPopup.ZONE_PATH -> {
                                val towards = if (p.cardAbove()) armY - ev.rawY else ev.rawY - armY
                                if (gliding || towards > kotlin.math.abs(ev.rawX - armX)) {
                                    p.glideCancel()
                                    return@setOnTouchListener true
                                }
                            }
                        }
                        p.glideCancel()
                    }
                    if (moved && !(prefs.lockLayout && !fromApps)) {
                        gliding = false
                        popup?.dismiss()
                        cancelPressRipple(settle = false)
                        ripple.reset()                           // neighbours may slide aside to make room
                        if (fromApps) state.setImmediate(StateController.State.HOME)
                        // from an open folder: it stays up while the drag is on it, to rearrange its apps
                        dragFolderApps = (item as? HomeItem.Folder)?.let { f -> model?.appsInFolder(f.id) } ?: emptyList()
                        drag.start(v, item, app, fromApps, ev.rawX, ev.rawY,
                            if (item?.container == Container.FOLDER) folders.beginDrag(v) else null)
                        return@setOnTouchListener true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (gliding) {
                        gliding = false
                        dragArmed = null
                        v.isPressed = false
                        val picked = ev.actionMasked == MotionEvent.ACTION_UP && popup?.glideRelease() == true
                        if (!picked) popup?.glideCancel()
                        return@setOnTouchListener true
                    }
                    val wasDragging = drag.isDragging
                    if (wasDragging) {
                        if (ev.actionMasked == MotionEvent.ACTION_CANCEL) drag.cancel() else drag.drop()
                        folders.finishDetached()
                    }
                    // Touch cancelled (page swipe, overscroll, left page, scroll or pull to Apps): stop the press ripple
                    // and ease any moved icons straight back instead of playing the long-press bounce while swiping.
                    if (!wasDragging) cancelPressRipple(settle = ev.actionMasked == MotionEvent.ACTION_CANCEL)
                    dragArmed = null
                    if (wasDragging) return@setOnTouchListener true
                }
            }
            false
        }
    }

    private fun showQuickOptions(v: IconView, item: HomeItem?, app: AppInfo?, fromApps: Boolean) {
        popup?.dismiss()
        val m = model ?: return
        val opts = ArrayList<com.oneuiclone.home.ui.QuickOption>()
        // the row's order is always Bubble, Widgets, Remove (or Add to Home), Uninstall; each only when it applies
        if (app != null && prefs.appBubbles && AppBubbles.supports(app)) {
            opts += com.oneuiclone.home.ui.QuickOption("Bubble", com.oneuiclone.home.ui.QuickOption.BUBBLE) { bubble(v, app) }
        }
        // Widgets: the widget list, opened at this app's widgets (only for apps that have some; not from search)
        if (app != null && search == null && widgets.hasWidgets(app.key.component.packageName, app.user)) {
            opts += com.oneuiclone.home.ui.QuickOption("Widgets", com.oneuiclone.home.ui.QuickOption.WIDGETS) {
                openWidgetsFor(app.key.component.packageName)
            }
        }
        if (fromApps && app != null) {
            opts += com.oneuiclone.home.ui.QuickOption("Add to Home", com.oneuiclone.home.ui.QuickOption.ADD) { addToHome(app) }
        } else if (item != null && !prefs.lockLayout) {
            opts += com.oneuiclone.home.ui.QuickOption("Remove", com.oneuiclone.home.ui.QuickOption.REMOVE) {
                val inside = if (item is HomeItem.Folder) m.appsInFolder(item.id) else emptyList()
                val fromFolder = (item as? HomeItem.App)?.takeIf { it.container == Container.FOLDER }?.folderId ?: -1L
                if (item is HomeItem.Folder) m.removeFolder(item.id) else m.items.remove(item)
                if (fromFolder >= 0) m.dissolveFolderIfNeeded(fromFolder)
                m.save(); bindWorkspace()
                // from inside an open folder it may dissolve the folder: no undo for that one
                if (fromFolder < 0) offerUndo(item, inside)
            }
        }
        if (item is HomeItem.Folder && !fromApps) {
            if (!prefs.lockLayout) {
                opts += com.oneuiclone.home.ui.QuickOption(if (item.large) "Shrink" else "Enlarge", com.oneuiclone.home.ui.QuickOption.EDIT) {
                    toggleLargeFolder(item)
                }
            }
            opts += com.oneuiclone.home.ui.QuickOption("Rename", com.oneuiclone.home.ui.QuickOption.RENAME) { renameFolder(item) }
            if (!prefs.lockLayout) {
                opts += com.oneuiclone.home.ui.QuickOption("Add", com.oneuiclone.home.ui.QuickOption.ADD) { addAppsToFolder(item) }
            }
            opts += com.oneuiclone.home.ui.QuickOption("Color", com.oneuiclone.home.ui.QuickOption.SELECT) { pickFolderColor(item) }
            opts += com.oneuiclone.home.ui.QuickOption("Style", com.oneuiclone.home.ui.QuickOption.STYLE) {
                showStyleSheet("Folder style", v, com.oneuiclone.home.widgets.WidgetStyles.folderTransparency(activity, item.id),
                    { t -> com.oneuiclone.home.widgets.WidgetStyles.setFolder(activity, item.id, t) },
                    { ((findView(item) as? FolderIconView) ?: (v as? FolderIconView))?.let { applyFolderStyle(it, item) } })
            }
        }
        if (canToggleInstagramClearIcon(app)) {
            val label = if (prefs.clearInstagramWhite) "Color icon" else "White icon"
            opts += com.oneuiclone.home.ui.QuickOption(label, com.oneuiclone.home.ui.QuickOption.STYLE) {
                toggleInstagramClearIcon()
            }
        }
        if (app != null && (app.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) {
            opts += com.oneuiclone.home.ui.QuickOption("Uninstall", com.oneuiclone.home.ui.QuickOption.UNINSTALL) {
                activity.startActivity(Intent(Intent.ACTION_DELETE, android.net.Uri.fromParts("package", app.key.component.packageName, null)))
            }
        }
        val title = when { app != null -> app.label; item is HomeItem.Folder -> item.title; else -> "" }
        val p = com.oneuiclone.home.ui.QuickOptionPopup(activity, dp, iconFactory, title,
            app?.let { shortcutLoader.get(it) } ?: emptyList(), opts, {
                popup = null
                deferredApps?.let { pending ->
                    root.removeCallbacks(applyDeferredApps)
                    deferredApps = null
                    onAppsChanged(pending)
                }
            },
            app?.let { a -> { launcherApps.startAppDetailsActivity(a.key.component, a.user, null, null) } },
            { rect, done -> snapshotBehind(rect, done) })
        overlay.addView(p, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val r = Rect(); v.iconBoundsOnScreen(r)
        p.showFor(r, v.parent === hotseat)
        popup = p
    }

    private fun canToggleInstagramClearIcon(app: AppInfo?): Boolean {
        val pkg = app?.key?.component?.packageName ?: return false
        if (!com.oneuiclone.home.icons.IconFactory.isInstagram(pkg)) return false
        return com.oneuiclone.home.icons.IconFactory.supportsInstagramClearToggle(
            themed = prefs.themedIcons,
            dark = prefs.darkIcons,
            minimal = prefs.minimalIcons,
            look = prefs.iconLook,
            iconPack = prefs.iconPack,
            packFallback = com.oneuiclone.home.settings.IconThemeActivity.packFallback(prefs),
        )
    }

    private fun toggleInstagramClearIcon() {
        prefs.clearInstagramWhite = !prefs.clearInstagramWhite
        val r = repo ?: return
        syncRepo(r)
        r.invalidatePackages(com.oneuiclone.home.icons.IconFactory.INSTAGRAM_PACKAGES, homeAppKeys())
    }

    private val backdropThread = android.os.HandlerThread("backdrop").apply { start() }
    private val backdropHandler = android.os.Handler(backdropThread.looper)

    /**
     * What's behind [rect] (window coords) at 1/4 scale, for the popup's blurred glass. PixelCopy reads the last
     * frame on the GPU instead of redrawing the whole screen in software on the main thread (8–60 ms per
     * long-press); the window is translucent, so the wallpaper copy is composited underneath off-thread.
     */
    fun snapshotBehind(rect: Rect, done: (android.graphics.Bitmap) -> Unit, scale: Float = 0.25f, holes: List<Rect> = emptyList(),
                       noWallpaper: ((android.graphics.Canvas, Int, Int) -> Unit)? = null) {
        if (rect.isEmpty) return
        val r = Rect(rect)
        if (!r.intersect(0, 0, root.width, root.height) || r.isEmpty) return
        val rootW = root.width
        val rootH = root.height
        val w = maxOf(1, (r.width() * scale).toInt())
        val h = maxOf(1, (r.height() * scale).toInt())
        val shot = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            android.view.PixelCopy.request(activity.window, r, shot, { result ->
                if (result != android.view.PixelCopy.SUCCESS) return@request
                val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(out)
                c.save()
                c.scale(w / r.width().toFloat(), h / r.height().toFloat())
                c.translate(-r.left.toFloat(), -r.top.toFloat())
                if (!wallpaper.drawSnapshot(c, rootW, rootH)) noWallpaper?.invoke(c, rootW, rootH) ?: c.drawColor(0xFF2A2A30.toInt())
                c.restore()
                c.drawBitmap(shot, null, Rect(0, 0, w, h), null)
                shot.recycle()
                // [holes] (window coords) show the wallpaper alone: what's there is about to leave (the Bubble /
                // Split widget's icon turns into the panel's bar), so the picture mustn't keep a copy of it
                for (hole in holes) {
                    c.save()
                    c.scale(w / r.width().toFloat(), h / r.height().toFloat())
                    c.translate(-r.left.toFloat(), -r.top.toFloat())
                    c.clipRect(hole)
                    if (!wallpaper.drawSnapshot(c, rootW, rootH)) c.drawColor(0xFF2A2A30.toInt())
                    c.restore()
                }
                root.post { done(out) }
            }, backdropHandler)
        } catch (_: Exception) {}
    }

    private fun toggleLargeFolder(f: HomeItem.Folder) {
        val m = model ?: return
        if (f.large) { f.large = false; m.save(); bindWorkspace(); return }
        if (f.container != Container.WORKSPACE) { Toast.makeText(activity, "Only folders on the Home screen can be enlarged.", Toast.LENGTH_SHORT).show(); return }
        // keep the folder's cell as the top-left if possible, otherwise shift up/left
        val u = dp.unit
        val cands = listOf(f.x to f.y, f.x - u to f.y, f.x to f.y - u, f.x - u to f.y - u)
            .filter { (x, y) -> x >= 0 && y >= 0 && x + 2 * u <= dp.homeCols && y + 2 * u <= dp.homeRows }
        val spot = cands.firstOrNull { (x, y) -> !m.isOccupied(f.screen, x, y, 2 * u, 2 * u, f) }
            ?: if (u > 1) cands.firstOrNull { (x, y) -> !m.isBlocked(f.screen, x, y, 2 * u, 2 * u, true, f) } else null
        if (spot == null) { Toast.makeText(activity, "Not enough space to enlarge this folder.", Toast.LENGTH_SHORT).show(); return }
        f.x = spot.first; f.y = spot.second; f.large = true
        m.save(); bindWorkspace()
    }

    /** Folder long-press › Rename (the pop-up folder has no name field to edit). */
    private fun renameFolder(f: HomeItem.Folder) {
        val field = android.widget.EditText(activity).apply {
            setText(f.title)
            setSelectAllOnFocus(true)
            isSingleLine = true
        }
        val box = FrameLayout(activity).apply {
            setPadding(dp.dpi(24f), dp.dpi(8f), dp.dpi(24f), 0)
            addView(field)
        }
        val dialog = android.app.AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Rename folder")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                f.title = field.text.toString().trim()
                model?.save(); bindWorkspace()
            }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        // the keyboard's done key saves too
        field.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        field.setOnEditorActionListener { _, _, _ -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.performClick(); true }
        dialog.show()
        field.requestFocus()
    }

    private fun pickFolderColor(f: HomeItem.Folder) {
        val names = arrayOf("White", "Blue", "Green", "Orange", "Yellow")
        android.app.AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Folder color")
            .setItems(names) { _, i ->
                f.color = if (i == 0) 0 else com.oneuiclone.home.ui.FolderIconView.PALETTE[i]
                model?.save(); bindWorkspace()
            }.show()
    }

    private fun addToHome(app: AppInfo, rebind: Boolean = true) {
        val m = model ?: return
        for (page in 0 until m.pageCount) {
            val spot = m.findSpace(page, dp.unit, dp.unit, dp.homeCols, dp.homeRows) ?: continue
            m.items += HomeItem.App(m.newId(), app.key, Container.WORKSPACE, page, spot.first, spot.second)
            m.save(); if (rebind) bindWorkspace(); return
        }
        m.pageCount++
        m.items += HomeItem.App(m.newId(), app.key, Container.WORKSPACE, m.pageCount - 1, 0, 0)
        m.save(); if (rebind) bindWorkspace()
    }

    /** Icons › Apply to Apps screen and search: there (and in the Bubble and Split panels) apps get Home's icons, not their own. */
    private val appsScreenThemed get() = (prefs.themedIcons || prefs.darkIcons || prefs.iconPack.isNotEmpty()) && prefs.themeAppsScreen

    /**
     * Apps screen and search icons: the app's own colours, or Home's (theme, glass or dark) with Icon theme ›
     * Apply to Apps screen and search on.
     */
    private fun setAppsIcon(v: IconView, app: AppInfo) {
        val themed = appsScreenThemed
        v.icon = if (themed) app.icon else app.drawerIcon
        if (themed && (prefs.iconGlass || app.needsPlateGlass)) v.plateGlass = widgetGlass
    }

    private fun makeAppsIcon(app: AppInfo) = IconView(activity, dp).apply {
        inAppsDrawer = true
        sizeOverride = dp.drawerIconSizePx(prefs.appsLabels)
        setAppsIcon(this, app)
        label = app.label
        contentDescription = app.label
        appInfo = app
        showLabel = prefs.appsLabels
        setOnClickListener { launch(this, app) }
        attachItem(this, null, app, true) { appsSiblings() }
    }

    fun bindApps() {
        val r = repo ?: return
        val apps = r.apps                                       // already sorted A–Z (Collator)
        val topGap = (dp.appsGrid.top - insets.top).coerceAtLeast(0)
        val pager = appsPager
        if (pager != null) {
            val prevPage = pager.currentPage
            val pageCount = com.oneuiclone.home.ui.AppsPaging.pageCount(apps.size, dp.appsCols, dp.appsRows)
            val bottomGap = ((dp.searchBarTop - dp.dpi(8f)) - dp.appsGrid.bottom).coerceAtLeast(0)
            pager.removeAllViews()
            val pages = List(pageCount) {
                CellLayout(activity, dp.appsCols, dp.appsRows).apply {
                    setPadding(dp.appsGrid.left, topGap, dp.widthPx - dp.appsGrid.right, bottomGap)
                }.also { pager.addView(it) }
            }
            apps.forEachIndexed { i, app ->
                val slot = com.oneuiclone.home.ui.AppsPaging.position(i, dp.appsCols, dp.appsRows)
                pages[slot.page].addCell(makeAppsIcon(app), slot.col, slot.row)
            }
            val restored = com.oneuiclone.home.ui.AppsPaging.clampPage(prevPage, pageCount)
            appsIndicator?.count = pageCount
            pager.setCurrentPageImmediately(restored)
            appsIndicator?.setPage(restored, animate = false)
            updateBadges(home = false, apps = true, overlays = false)
            return
        }
        val grid = appsGrid ?: return
        val rows = maxOf(1, (apps.size + dp.appsCols - 1) / dp.appsCols)
        grid.removeAllViews()
        grid.rows = rows
        grid.setPadding(dp.appsGrid.left, topGap, dp.widthPx - dp.appsGrid.right, 0)
        grid.layoutParams = grid.layoutParams.apply { height = topGap + rows * (dp.appsGrid.height() / dp.appsRows) }
        apps.forEachIndexed { i, app ->
            grid.addCell(makeAppsIcon(app), i % dp.appsCols, i / dp.appsCols)
        }
        letterRail?.letters = com.oneuiclone.home.ui.LetterRail.sections(apps.map { it.label })
        updateBadges(home = false, apps = true, overlays = false)
    }

    /** Letter rail: scrolls the Apps list so the row with app [index] sits where the first row does at the top. */
    private fun scrollAppsTo(index: Int) {
        val scroll = appsScroll ?: return
        val grid = appsGrid ?: return
        val row = grid.getChildAt(index) ?: return
        val first = grid.getChildAt(0) ?: return
        val max = (grid.height - scroll.height).coerceAtLeast(0)
        scroll.smoothScrollTo(0, (row.top - first.top).coerceIn(0, max))
    }

    // ---------------------------------------------------------------------------------------------
    // launching (HighEndOpenParams: home scale 0.85 / 800 ms / (0.4,0,0,1), shortened to 280 ms cubic-out; close content 350 ms)
    // ---------------------------------------------------------------------------------------------

    /** An open folder stays up and zooms with the open ([openContent]); onStop closes it once Home is off screen. */
    fun launch(v: IconView, app: AppInfo, largeSlot: Int = -1) {
        if (prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        if (AppBubbles.inSingleTaskBubble(activity, app)) {
            AnimLog.log("tap ${app.label}: single-task app in a bubble, opening the bubble")
            usage.launched(app.key)
            AppBubbles.show(activity, app) { start(v, app, largeSlot) }
            return
        }
        start(v, app, largeSlot)
    }

    private fun start(v: IconView, app: AppInfo, largeSlot: Int = -1) {
        val source = IconSource(v, largeSlot)
        val bounds = source.bounds()
        usage.launched(app.key)
        open(app.label.toString(), app, "Can't open ${app.label}", source) { launcherApps.startMainActivity(app.key.component, app.user, bounds, it) }
    }

    /** Quick options › Bubble; the first time, setup instead (notification permission, then bubble settings). */
    private fun bubble(v: IconView, app: AppInfo) {
        if (!AppBubbles.ready(activity)) {
            AppBubbles.missing(activity)?.let { Toast.makeText(activity, it, Toast.LENGTH_LONG).show() }
            AppBubbles.setUp(activity)
            return
        }
        usage.launched(app.key)
        AppBubbles.show(activity, app) {
            Toast.makeText(activity, "${app.label} can't open in a bubble", Toast.LENGTH_SHORT).show()
            launch(v, app)
        }
    }

    /** Opens something that isn't an app icon (a search contact) from [v]. */
    private fun launchFrom(v: View, start: (Rect, android.os.Bundle?) -> Unit) {
        val loc = IntArray(2)
        v.getLocationInWindow(loc)
        val bounds = Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
        open("shortcut/contact", null, "Can't open that") { start(bounds, it) }
    }

    /**
     * A widget click that opens an app gets the same open as an icon (and its close lands back on the widget).
     * Clicks that only send a broadcast or start a service (play/pause, toggles) are left alone.
     */
    private fun launchFromWidget(appWidgetId: Int, sender: android.content.IntentSender, send: (android.os.Bundle?) -> Unit): Boolean {
        if (prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val activityLaunch = opensActivity(sender)
        AnimLog.log("widget click from ${sender.creatorPackage}: " + if (activityLaunch) "opens an app" else "not an app launch, left alone")
        if (!activityLaunch) return false
        val provider = widgets.appWidgetManager.getAppWidgetInfo(appWidgetId)?.provider?.packageName
        val packages = setOfNotNull(sender.creatorPackage, provider)
        val launch = WidgetLaunch(appWidgetId, packages)
        // Zoom In grows the card out of the widget, as the app that owns it (its splash colour and icon): where
        // the click goes isn't public, but a widget's clicks open its own app
        val widget = (widgetTarget(launch)?.view as? com.oneuiclone.home.ui.WidgetContainer)?.getChildAt(0)
        val owner = repo?.apps?.let { apps ->
            apps.firstOrNull { it.key.component.packageName == sender.creatorPackage && it.user == sender.creatorUserHandle }
                ?: apps.firstOrNull { it.key.component.packageName == provider }
        }
        open("widget ${sender.creatorPackage}", null, "Can't open that", widget = widget, widgetApp = owner) { send(it) }
        lastWidgetLaunch = launch
        return true
    }

    /** IntentSender and PendingIntent parcel the same binder, so the public PendingIntent type check applies. */
    private fun opensActivity(sender: android.content.IntentSender): Boolean {
        val p = android.os.Parcel.obtain()
        return try {
            sender.writeToParcel(p, 0)
            p.setDataPosition(0)
            android.app.PendingIntent.readPendingIntentOrNullFromParcel(p)?.isActivity == true
        } catch (_: Exception) {
            false
        } finally {
            p.recycle()
        }
    }

    /**
     * A gesture contract has come at least once, so this phone's recents lands closing apps on their icons with
     * Home showing (the Pixel's). Kept apart from the settings, whose changes rebuild Home.
     */
    private val closeState = activity.getSharedPreferences("close_state", android.content.Context.MODE_PRIVATE)
    private var contractSeen = closeState.getBoolean(KEY_CONTRACT_SEEN, false)

    /**
     * A slow phone's way back from an app (Redmi A5, Android 15 Go; traced on the emulator, 2026-11-15): Home's
     * window has to draw a frame before the system can fold it into the close (the recents transition merges Home's
     * opening only once that frame is in). Behind an app Home was trimmed (TRIM_MEMORY_BACKGROUND drops the renderer's
     * whole GPU context) or killed, so the first frame back rebuilt everything: 440–780 ms on the emulator, more on
     * the Go phone. The close was over by then, Home showed separately afterwards (the "blank screen" between the app
     * and Home), and on a cold start the contract reply was too late to land the window on its icon.
     * So the first frame back is quick: a picture of Home taken when it was stopped ([returnPicture]), or empty (the
     * wallpaper the close shows anyway) without one. Home's views follow on the next frame while the close is still
     * running, and until that slow frame is in, the picture stands in for them. There's no landing surface (see
     * [handleContract]).
     * Only where returns are slow: a low-RAM (Go) phone, or one whose full first frame back took over
     * [SLOW_RETURN_MS] three times running. The Pixel's first frame is quick, and its close is left exactly as it was.
     */
    private val lowRam = activity.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
    private var slowReturns = closeState.getBoolean(KEY_SLOW_RETURN, false)
    private var slowStreak = closeState.getInt(KEY_SLOW_STREAK, 0)
    /** The empty first frame is up: Home's content waits for it to be drawn. */
    private var lightFrame = false
    private val lightFrameCap = Runnable { endLightFrame("cap") }
    /** When the frame being timed (Home's first full frame back) was asked for; 0 when not timing. */
    private var returnFrameAt = 0L
    /** This Launcher has drawn a frame (a new one after the process was killed hasn't). */
    private var drawnOnce = false
    /**
     * Home's layer as the way back will show it (closed folder, Home screen, at rest inside the layer), drawn when Home
     * was stopped with a close armed. A hardware bitmap: its pixels live in a graphics buffer, not in the renderer's
     * GPU context, so the trim that empties that context leaves it alone, and drawing it costs no upload.
     */
    private var returnPicture: android.graphics.Bitmap? = null
    /** Drawn by [RootLayout] in place of all of Home's views while the first frame back is up. */
    private var pictureFrame: android.graphics.Bitmap? = null
    private val picturePaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    /** Bumped whenever a picture being drawn is no longer wanted. */
    private var pictureGen = 0
    private val pictureThread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "home-picture") }

    private fun lightReturns() = lowRam || slowReturns

    /** The first frame back from an app: a picture of Home (or empty) where returns are slow, timed everywhere. */
    private fun returningToHome(why: String) {
        if (lightFrame) return
        val now = android.os.SystemClock.uptimeMillis()
        if (!lightReturns()) {
            if (returnFrameAt == 0L) { returnFrameAt = now; afterNextCommit { timeReturnFrame() } }
            return
        }
        lightFrame = true
        val pic = returnPicture?.takeIf { !it.isRecycled && it.width == homeLayer.width && it.height == homeLayer.height }
        if (pic != null) returnPicture = null
        dropReturnPicture()   // (a picture still being drawn is too late for this frame)
        if (pic != null) { pictureFrame = pic; root.invalidate() } else root.visibility = View.INVISIBLE
        root.removeCallbacks(lightFrameCap)
        root.postDelayed(lightFrameCap, LIGHT_FRAME_MAX_MS)
        val what = "light first frame ($why): ${if (pic != null) "Home's picture" else "empty"}"
        AnimLog.log(what)
        android.util.Log.i("OneUiHome", what)
        afterNextCommit { endLightFrame("drawn") }
    }

    private fun endLightFrame(source: String) {
        if (!lightFrame) return
        lightFrame = false
        root.removeCallbacks(lightFrameCap)
        root.visibility = View.VISIBLE
        pictureFrame?.let { pic ->
            pictureFrame = null
            root.invalidate()
            // on screen until the next frame replaces it
            afterNextCommit { pic.recycle() }
        }
        AnimLog.log("light frame over ($source): Home's content draws")
        android.util.Log.i("OneUiHome", "light frame over ($source)")
        returnFrameAt = android.os.SystemClock.uptimeMillis()
        afterNextCommit { timeReturnFrame() }
    }

    /**
     * Draws [returnPicture] from Home's layer as it stands (stopped with the close armed: Home screen, folders closed,
     * at the open scale, which the layer's own transform holds). The views are recorded into a Picture, which the GPU
     * renders while its context is still up (widgets can hold hardware bitmaps, which a software canvas can't draw).
     * View effects (RenderEffect) aren't part of a Picture: a glass-keyed widget shows its own background for that
     * one frame.
     */
    private fun takeReturnPicture() {
        dropReturnPicture()
        val v = homeLayer
        if (v.width == 0 || v.height == 0) return
        val t0 = android.os.SystemClock.uptimeMillis()
        val w = v.width; val h = v.height
        val gen = pictureGen
        // drawn as Home will settle: glass plates sample the wallpaper where they sit on screen, so at the open
        // scale they'd pick up the wrong part of it (darker dock plates that lighten when the views take over)
        val sx = v.scaleX; val sy = v.scaleY
        v.scaleX = 1f; v.scaleY = 1f
        val pic = try {
            android.graphics.Picture().also { p -> v.draw(p.beginRecording(w, h)); p.endRecording() }
        } catch (e: Exception) {
            android.util.Log.w("OneUiHome", "Home picture failed", e)
            null
        } finally {
            v.scaleX = sx; v.scaleY = sy
        } ?: return
        val recorded = android.os.SystemClock.uptimeMillis() - t0
        // the GPU render (up to 300 ms on the emulator) off the main thread, so a quick way back isn't held up by it
        pictureThread.execute {
            val bmp = try {
                android.graphics.Bitmap.createBitmap(pic, w, h, android.graphics.Bitmap.Config.HARDWARE)
            } catch (e: Exception) {
                android.util.Log.w("OneUiHome", "Home picture failed", e)
                null
            }
            val ms = android.os.SystemClock.uptimeMillis() - t0
            root.post {
                // a way back already under way (or Home stopped again) has moved on: this one is too late
                if (bmp == null || gen != pictureGen) { bmp?.recycle(); return@post }
                returnPicture = bmp
                val what = "Home's picture for the way back: recorded $recorded ms, ready $ms ms"
                AnimLog.log(what)
                android.util.Log.i("OneUiHome", what)
            }
        }
    }

    /** No [returnPicture], and none still being drawn will be kept. */
    private fun dropReturnPicture() {
        pictureGen++
        returnPicture?.recycle()
        returnPicture = null
    }

    /** [pictureFrame] where Home's layer is, with its transform; the wallpaper copy only while it covers a button close. */
    private fun drawPictureFrame(canvas: android.graphics.Canvas, pic: android.graphics.Bitmap, drawChild: (View) -> Unit) {
        if (wallpaper.cover) drawChild(wallpaper)
        drawChild(scrim)
        val v = homeLayer
        if (v.visibility != View.VISIBLE || v.alpha <= 0f) return
        canvas.save()
        canvas.translate(v.left.toFloat(), v.top.toFloat())
        canvas.concat(v.matrix)
        picturePaint.alpha = (v.alpha * 255).toInt().coerceIn(0, 255)
        canvas.drawBitmap(pic, null, Rect(0, 0, pic.width, pic.height), picturePaint)
        canvas.restore()
    }

    /** Home's first full frame back is in: remember whether returns on this phone are slow. */
    private fun timeReturnFrame() {
        val at = returnFrameAt
        if (at == 0L) return
        returnFrameAt = 0L
        val ms = android.os.SystemClock.uptimeMillis() - at
        // one slow return (the first after an update, a cold process) doesn't mark a quick phone: it takes a streak
        val streak = if (ms > SLOW_RETURN_MS) slowStreak + 1 else 0
        val slow = if (slowReturns) ms > SLOW_RETURN_MS / 2 else streak >= SLOW_RETURN_STREAK
        AnimLog.log("full frame back took $ms ms (streak $streak)${if (slow != slowReturns) ", slow returns: $slow" else ""}")
        slowStreak = streak
        if (slow != slowReturns) slowReturns = slow
        closeState.edit().putBoolean(KEY_SLOW_RETURN, slow).putInt(KEY_SLOW_STREAK, streak).apply()
    }

    /** [block] on the main thread once the next frame has been handed to the renderer and drawn. */
    private fun afterNextCommit(block: () -> Unit) {
        if (!root.isAttachedToWindow) {
            // a new Home's window isn't added until after onResume
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { v.removeOnAttachStateChangeListener(this); afterNextCommit(block) }
                override fun onViewDetachedFromWindow(v: View) {}
            })
            return
        }
        val vto = root.viewTreeObserver
        if (!vto.isAlive) { root.post(block); return }
        vto.registerFrameCommitCallback { root.post(block) }
        root.invalidate()
    }
    /** Home was stopped behind an app with a close zoom armed, and the system hasn't finished putting it back. */
    private var homeCovered = false
    /** The close zoom is held until Home is on screen again (see [playReturnAnimation]). */
    private var returnWaiting = false
    private val returnWaitCap = Runnable { homeShown("wait cap") }

    /** Home was stopped and hasn't been resumed since: a home intent now brings it back from an app. */
    private var stoppedSinceResume = false
    private var coverAnim: ValueAnimator? = null
    private val coverCap = Runnable { uncoverWallpaper("cap") }
    private var coveredAt = 0L

    /**
     * A Home-button close (3-button navigation) into a launcher that isn't the recents provider plays Shell's default
     * wallpaper-open transition: the app slides down (wallpaper_open_exit) over Home at full alpha. But Shell's
     * setupStartState sets every opening change of an OPEN transition to alpha 0, the wallpaper included
     * (ensureWallpaperInTransitions), and the default handler never animates the wallpaper, so it stays hidden until
     * the finish transaction: Home sat on black for the whole 225 ms slide, then the wallpaper popped in (user
     * recording 6853.mp4; reproduced on the Android 17 emulator with the system's own image wallpaper too). Home's
     * window is the one thing on screen, so its copy stands in for the wallpaper until the close has finished.
     * Without a copy (a wallpaper set outside Launchii) there's nothing to draw.
     */
    private fun coverWallpaper() {
        if (!wallpaper.available) return
        root.removeCallbacks(coverCap)
        coverAnim?.cancel()
        // the copy shows what the real one will: Launchii's live wallpaper waits at the zoom it was parked at
        // (the close zoom then plays on both, from here or once Home is back)
        if (com.oneuiclone.home.ui.LiveWallpaper.drives && zoomAnim?.isRunning != true) {
            wallpaperZoom = com.oneuiclone.home.ui.LiveWallpaper.zoom
            wallpaper.setZoom(wallpaperZoom)
        }
        wallpaper.copyAlpha = 1f
        wallpaper.cover = true
        coveredAt = android.os.SystemClock.uptimeMillis()
        root.postDelayed(coverCap, COVER_MAX_MS)
        AnimLog.log("wallpaper covered for a home-button close")
    }

    /** This return is a Home-button close (button navigation, no gesture contract): Home drops in ([playButtonDrop]). */
    private var buttonClose = false
    /** The drop while it runs: a launch stops it, whichever way it then zooms Home. */
    private var dropAnim: ValueAnimator? = null

    /** 3- or 2-button navigation (config_navBarInteractionMode 0 / 1; 2 is gestures). */
    private fun buttonNavigation(): Boolean = try {
        val res = activity.resources
        val id = res.getIdentifier("config_navBarInteractionMode", "integer", "android")
        (if (id != 0) res.getInteger(id) else android.provider.Settings.Secure.getInt(activity.contentResolver, "navigation_mode", 2)) != 2
    } catch (_: Exception) { false }

    /**
     * Home's part of a Home-button close (user's pick 2026-11-13, "A2a, not layered, with a slight focus shift"; mockups
     * "OneUI Home - Button close mockups round 3"): while the system slides the app down, all of Home drops into place
     * from a little above on a soft spring (one small bounce), growing from 0.97 and going from blurred to sharp.
     * Sizes follow the 286 px-wide mockup as fractions of the screen width.
     */
    private fun playButtonDrop() {
        contentAnim?.cancel()
        val v = homeLayer
        val w = root.width.takeIf { it > 0 } ?: dp.widthPx
        val up = w * DROP_UP
        val sigma = w * DROP_BLUR
        centrePivot(v)
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        fun frame(ms: Float) {
            val y = springOffset(ms / 1000f, -up, DROP_STIFFNESS, DROP_DAMPING)
            val q = Easing.CUBIC_OUT.getInterpolation((ms / DROP_FOCUS_MS).coerceIn(0f, 1f))
            v.translationY = y
            val s = 1f - DROP_SCALE * (1f - q)
            v.scaleX = s; v.scaleY = s
            v.alpha = DROP_ALPHA + (1f - DROP_ALPHA) * (ms / DROP_FADE_MS).coerceIn(0f, 1f)
            // RenderEffect takes a radius; Skia's sigma = 0.57735 × radius + 0.5 (the mockup's CSS blur is a sigma)
            val r = (sigma * (1f - q) - 0.5f) / 0.57735f
            v.setRenderEffect(if (r > 0.5f) android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.DECAL) else null)
        }
        fun rest() {
            v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
            v.setRenderEffect(null)
            v.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        frame(0f)
        AnimLog.log("button close: Home drops in")
        contentAnim = ValueAnimator.ofFloat(0f, DROP_MS.toFloat()).also { dropAnim = it }.apply {
            duration = DROP_MS
            startDelay = DROP_DELAY_MS   // held at frame(0) under the app until the slide is under way
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { frame(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                // a launch cancels it and zooms Home from where it is; the drop's offset, fade and blur go
                override fun onAnimationEnd(animation: android.animation.Animator) { if (dropAnim === animation) dropAnim = null; rest() }
            })
            start()
        }
    }

    /** An underdamped spring's offset at [t] s, from [x0] at rest velocity toward 0. */
    private fun springOffset(t: Float, x0: Float, stiffness: Float, damping: Float): Float {
        val w = kotlin.math.sqrt(stiffness)
        val wd = w * kotlin.math.sqrt(1f - damping * damping)
        val b = damping * w * x0 / wd
        return kotlin.math.exp(-damping * w * t) * (x0 * kotlin.math.cos(wd * t) + b * kotlin.math.sin(wd * t))
    }

    /** The real wallpaper is back: the copy fades off it (a launch takes it away at once). */
    private fun uncoverWallpaper(source: String, fade: Boolean = true) {
        if (!wallpaper.cover || (fade && coverAnim != null)) return   // gone, or already fading
        root.removeCallbacks(coverCap)
        coverAnim?.cancel()
        AnimLog.log("wallpaper uncovered ($source)")
        if (!fade) { wallpaper.cover = false; wallpaper.copyAlpha = 1f; return }
        coverAnim = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = COVER_FADE_MS
            addUpdateListener { wallpaper.copyAlpha = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (coverAnim !== animation) return
                    coverAnim = null
                    wallpaper.cover = false
                    wallpaper.copyAlpha = 1f
                }
            })
            start()
        }
    }

    private fun homeShown(source: String) {
        homeCovered = false
        if (!returnWaiting) return
        returnWaiting = false
        root.removeCallbacks(returnWaitCap)
        AnimLog.log("Home shown ($source): return animation")
        playReturnAnimation(shown = true)
    }

    /** Until when the system may still be drawing a close into Home (cleared early by [closeFinished]). */
    private var closingUntil = 0L
    /**
     * Home's window was hidden (or Home stopped) since the last open. If not, the open was interrupted before the app
     * covered Home and there's no system close coming back into it: a tap on the way back needn't wait for one.
     */
    private var hiddenSinceOpen = true
    private var pendingLaunch: (() -> Unit)? = null
    private val launchFallback = Runnable { closeFinished("wait cap") }
    /** Short lead-in timer before startActivity on expressive styles so warm apps don't cut off the choreography. */
    private var launchLeadIn: Runnable? = null
    /** When the current launch actually called start() / send() (for trampoline resume grace & open timing). */
    private var launchSentAt = 0L
    /** Component key of the currently launching app, recorded in onStop() into [openTiming]. */
    private var launchTimingKey: String? = null
    /** Deferred retraction if Home briefly resumes after a widget/shortcut trampoline and no target app follows. */
    private val trampolineFallback = Runnable {
        if (homeResumed && !homeCovered && (launchCard != null || effectContent != null)) {
            AnimLog.log("trampoline grace expired while still on Home: retracting open")
            launchSentAt = 0L
            launchTimingKey = null
            retractLaunchCard("trampoline timeout")
            endEffect(animate = true)
            playReturnAnimation()
        }
    }
    /** Recent app launch timestamps (uptimeMillis) to detect warm re-opens where Android skips the splash screen. */
    private val recentLaunches = HashMap<android.content.ComponentName, Long>()

    private fun armTrampolineFallback() {
        root.removeCallbacks(trampolineFallback)
        root.postDelayed(trampolineFallback, TRAMPOLINE_RETRACT_DELAY_MS)
    }

    private fun cancelTrampolineFallback() {
        root.removeCallbacks(trampolineFallback)
    }

    private fun cancelLeadIn(why: String? = null) {
        val r = launchLeadIn ?: return
        launchLeadIn = null
        root.removeCallbacks(r)
        if (why != null) AnimLog.log("launch lead-in cancelled ($why)")
    }

    private fun isWarmLaunch(app: AppInfo, now: Long): Boolean {
        val last = recentLaunches[app.key.component] ?: return false
        return now - last in 1L..WARM_LAUNCH_WINDOW_MS
    }

    private fun markClosing(why: String) {
        closingUntil = android.os.SystemClock.uptimeMillis() + CLOSE_MAX_MS
        AnimLog.log("closing window opened ($why)")
    }

    /**
     * The system's close into Home has finished (the activity's enter transition completed). A launch tapped while
     * the close was still running goes out now. The gesture contract's finish callback is too early for this: it
     * can come ~200 ms before the recents transition ends, and the home intent's own transition can follow it.
     */
    fun closeFinished(source: String = "enter complete") {
        AnimLog.log("close finished ($source) heldLaunch=${pendingLaunch != null}")
        if (source == "enter complete") uncoverWallpaper(source)
        closingUntil = 0L
        root.removeCallbacks(launchFallback)
        if (source != "wait cap") homeShown("enter complete")
        val start = pendingLaunch ?: return
        pendingLaunch = null
        start()
    }

    /**
     * Home zooms out at once, but an app started while the system is still closing the previous one is merged
     * into that close and snaps in without its open animation. So the start waits for the close to finish (at
     * most [LAUNCH_WAIT_MS]); the close itself is the system's and can't be sped up. While it waits, Home only
     * shrinks part of the way, and the rest of the zoom plays from the start, in step with the app fading in.
     */
    private fun open(label: String, app: AppInfo?, failure: String, icon: IconSource? = null,
                     widget: View? = null, widgetApp: AppInfo? = null, start: (android.os.Bundle?) -> Unit) {
        // Settle an ending Space swap immediately so it cannot reset homeLayer scale or ghost over the opening card.
        if (homeSwapAnim?.isRunning == true) homeSwapAnim?.end()
        cancelLeadIn("new tap")
        cancelTrampolineFallback()
        launchSentAt = 0L
        launchTimingKey = null
        val tapAt = android.os.SystemClock.uptimeMillis()
        val closingFor = closingUntil - tapAt
        val hold = closingFor > 0
        val warm = icon != null && app != null && isWarmLaunch(app, tapAt)
        val timingKey = (app ?: widgetApp)?.key?.component?.flattenToShortString()
        // Zoom In needs an app icon or a widget to grow from (search contacts open with Smooth), and an app that
        // covers Home: a translucent one would leave the card showing behind it
        val look = when {
            !prefs.cardOpen && !prefs.wallpaperOpen -> null
            icon != null && app != null -> {
                val cold = timedLook(app)
                if (warm && !cold.translucent) warmLook(app, cold) else cold
            }
            widget != null && widgetApp != null -> widgetLook(widgetApp).also {
                AnimLog.log("zoom in: widget card colour #%06X from %s".format(it.color and 0xFFFFFF, it.source))
            }
            else -> null
        }
        // Silk Bloom, Aura, Shutter, Orbit… are drawn by Launchii's live wallpaper; with another wallpaper they're Zoom In
        val effect = if (look != null && !look.translucent && com.oneuiclone.home.ui.LiveWallpaper.drives) prefs.openEffect else null
        val zoomIn = look != null && !look.translucent && effect == null
        val met = zoomIn && prefs.floatingSheetMetOpen
        val alone = prefs.androidAloneOpen
        val arrival = if (met || alone) com.oneuiclone.home.motion.AppArrival(tapAt, logoStays = !warm,
            windowPace = android.provider.Settings.Global.getFloat(activity.contentResolver, android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f),
            ownPace = ValueAnimator.getDurationScale()) else null
        openArrival = arrival
        val baseLeadMs = when {
            effect != null -> EFFECT_LEAD_MS
            !zoomIn -> 0L
            else -> when (prefs.launchCardStyle) {
                com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> 0L
                com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> UNFOLD_LEAD_MS
                com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> SHELF_LEAD_MS
                com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> POLAROID_LEAD_MS
                com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> TETHER_LEAD_MS
                com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET -> FLOATING_LEAD_MS
                com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> openTiming.arrivalLeadMs(timingKey, warm)
                com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> SNOWGLOBE_LEAD_MS
                com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> BAUBLE_LEAD_MS
            }
        }
        val baseDurMs = when (prefs.launchCardStyle) {
            com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> UNFOLD_MS
            com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> SHELF_MS
            com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> POLAROID_MS
            com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> TETHER_MS
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET -> FLOATING_MS
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> SHEET_MET_MS
            com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> SNOWGLOBE_MS
            com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> BAUBLE_MS
            com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> ZOOM_IN_MS
        }
        val pacing = openTiming.pace(timingKey, baseLeadMs, baseDurMs)
        // the sheet's lead already comes from when this app shows ([AppOpenTiming.arrivalLead]), not from when it covers Home
        val leadInMs = if (met) (baseLeadMs * arrival!!.ownPace).toLong() else pacing.leadInMs
        val minLaunchAt = tapAt + leadInMs
        AnimLog.log("tap $label " + (if (hold) "during close (window ${closingFor}ms left, min lead ${leadInMs}ms) -> hold"
            else if (leadInMs > 0L) "-> lead-in ${leadInMs}ms" else "-> start now") +
            (pacing.learnedCoverMs?.let { " [learned ${it}ms -> dur ${pacing.cardDurMs}ms]" } ?: " [first/safe]") +
            (if (warm) " [warm]" else "") +
            if (effect != null) " ($effect)" else if (zoomIn) " (${prefs.launchCardStyle.name.lowercase()})" else if (alone) " (android alone)" else "")
        lastFolderLaunch = if (icon != null && icon.slot >= 0 && app != null) {
            icon.view.item?.let { FolderLaunch(it.id, app.key) }
        } else null
        launched(app) {
            // a held Zoom In or wallpaper-drawn launch just waits with its card or effect up, like a slow app
            if (effect != null && icon != null) effectOpen(icon, app!!, effect, look!!.color)
            else if (effect != null) effectOpenFromWidget(widget!!, widgetApp!!, effect, look!!.color)
            else if (zoomIn && icon != null) zoomIn(icon, app!!, look!!, warm, pacing.cardDurMs)
            else if (zoomIn) zoomInFromWidget(widget!!, widgetApp!!, look!!.color, pacing.cardDurMs)
            else if (alone) Unit             // Home stays as it is until Android's window moves ([arrived])
            else zoomOpen(if (hold) OPEN_HOLD_SCALE else OPEN_SCALE, if (hold) LAUNCH_WAIT_MS else OPEN_ZOOM_MS)
        }
        logFrames()
        val go = {
            try {
                AnimLog.log("start $label after ${android.os.SystemClock.uptimeMillis() - tapAt}ms")
                if (hold && !zoomIn && !alone && effect == null) zoomOpen(OPEN_SCALE, OPEN_ZOOM_MS)
                launchSentAt = android.os.SystemClock.uptimeMillis()
                launchTimingKey = timingKey
                start(arrival?.let { a -> arrivalOptions(a, label, timingKey, warm, launchSentAt) })
                if (arrival != null && !com.oneuiclone.home.model.ArrivalSignal.supported) {
                    arrival.at = launchSentAt + ARRIVAL_BLIND_MS
                    root.postDelayed({ arrived(arrival) }, ARRIVAL_BLIND_MS)
                }
                app?.let { recentLaunches[it.key.component] = launchSentAt }
                if (launchCard != null) { root.removeCallbacks(cardTimeout); root.postDelayed(cardTimeout, CARD_TIMEOUT_MS) }
                if (effectContent != null) { root.removeCallbacks(effectTimeout); root.postDelayed(effectTimeout, CARD_TIMEOUT_MS) }
            } catch (e: Exception) {
                launchSentAt = 0L
                launchTimingKey = null
                AnimLog.log("start $label failed: $e")
                Toast.makeText(activity, failure, Toast.LENGTH_SHORT).show()
                cancelOpen()
            }
        }
        if (hold) {
            // Keep at least leadInMs even if the previous close finishes a few ms after the tap
            pendingLaunch = {
                val rem = minLaunchAt - android.os.SystemClock.uptimeMillis()
                if (rem > 0L) {
                    val r = Runnable { launchLeadIn = null; go() }
                    launchLeadIn = r
                    root.postDelayed(r, rem)
                } else {
                    go()
                }
            }
            root.removeCallbacks(launchFallback)
            root.postDelayed(launchFallback, LAUNCH_WAIT_MS)
        } else if (leadInMs > 0L) {
            pendingLaunch = null
            val r = Runnable { launchLeadIn = null; go() }
            launchLeadIn = r
            root.postDelayed(r, leadInMs)
        } else {
            pendingLaunch = null
            go()
        }
    }

    /** The clock of the launch in flight, for the two openings that follow Android's window (0.399); null for the rest. */
    private var openArrival: com.oneuiclone.home.motion.AppArrival? = null

    /** Launch options that report when [label]'s app is about to show: [a] is set at once, Home follows on its next frame. */
    private fun arrivalOptions(a: com.oneuiclone.home.motion.AppArrival, label: String, key: String?, warm: Boolean, sentAt: Long) =
        com.oneuiclone.home.model.ArrivalSignal.options(activity) { signalAt ->
            a.at = signalAt + ARRIVAL_LAG_MS
            AnimLog.log("arrival signal for $label ${signalAt - sentAt}ms after the start")
            root.post {
                // (times from a slowed-down or sped-up phone say nothing about the usual ones)
                if (key != null && a.windowPace == 1f && a.ownPace == 1f) openTiming.recordArrival(key, warm, signalAt - sentAt)
                arrived(a)
            }
        }

    /** The app [a] stands for is about to show: the sheet goes the rest of the way with it, or Home moves with it. */
    private fun arrived(a: com.oneuiclone.home.motion.AppArrival) {
        if (openArrival !== a) return AnimLog.log("arrival ignored: that open is over")
        val card = launchCard
        if (card != null) {
            if (card.arrival === a && !card.retracting) driveSheet(card, (SHEET_MET_REST_MS * maxOf(1f, a.windowPace / a.ownPace.coerceAtLeast(0.1f))).toLong())
            return
        }
        if (!prefs.androidAloneOpen) return
        val wait = (a.at - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L)
        // on Android's transition clock, whatever the animators' own scale is
        val ms = (com.oneuiclone.home.motion.SheetMotion.WINDOW_MS * a.windowPace / a.ownPace.coerceAtLeast(0.1f)).toLong()
        root.postDelayed({
            if (openArrival === a) {
                animateContentScale(openContent(), ALONE_HOME_SCALE, ms, ALONE_CURVE)
                animateWallpaperZoom(wallpaperOpenZoom, ms, ALONE_CURVE)
            }
        }, wait)
    }

    /** Runs Floating Sheet Met's [card], and Home behind it, for [ms]: from the tap, then again once the app shows. */
    private fun driveSheet(card: com.oneuiclone.home.ui.LaunchCard, ms: Long) {
        val a = card.arrival ?: return
        val content = sheetContent ?: return
        // picked up while shrinking back: from there
        val risen = if (card.progress > 0f) com.oneuiclone.home.motion.SheetMotion.riseTime(card.progress).toLong() else 0L          // (at normal speed)
        var calls = 0
        cardAnim?.cancel()
        cardAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val now = android.view.animation.AnimationUtils.currentAnimationTimeMillis()
                if (!a.started) {
                    // the clock starts with the first frame (the second call; start() makes the first), not with the
                    // work before it
                    a.startAt = now - risen
                    if (calls++ > 0) a.started = true
                }
                val p = card.poseSheet(now)
                card.progress = p.rise
                applyCardBlur(content, dp.dp(SHEET_MET_BLUR_DP) * p.behind)
                if (sheetBlurHome) applySecondaryCardBlur(homeLayer, dp.dp(SHEET_MET_BLUR_DP) * 0.85f * p.behind)
                if (cardFolderDimmed === content) content.alpha = 1f - 0.58f * p.behind
                if (cardWallpaperBlurActive) background.set(BackgroundController.Kind.OPEN, p.behind * 0.6f)
                if (!sheetBarsSet && a.arrivedFor(now) > SHEET_MET_BARS_MS) { sheetBarsSet = true; setLightBars(card.isLight) }
            }
            start()
        }
    }
    /** What Floating Sheet Met moves back (an open folder, search or a Home layer), and whether Home blurs behind a folder. */
    private var sheetContent: View? = null
    private var sheetBlurHome = false
    private var sheetBarsSet = false

    /** Lets go of the wallpaper's copy of the sheet, if that's what it's drawing: Home is back in front. */
    private fun endSheetWallpaper() {
        if (com.oneuiclone.home.ui.LiveWallpaper.effect?.kind == com.oneuiclone.home.ui.LiveWallpaper.Kind.SHEET) com.oneuiclone.home.ui.LiveWallpaper.endEffect()
    }

    /** The zoomed content's scale on each frame for 800 ms after a tap (F: the folder is still up), as one log line. */
    private fun logFrames() {
        if (!AnimLog.enabled) return                   // release builds keep no log: no 800 ms frame loop for nothing
        val t0 = android.os.SystemClock.uptimeMillis()
        val sb = StringBuilder("frames after tap (ms:scale):")
        var maxGap = 0L
        var prev = t0
        android.view.Choreographer.getInstance().postFrameCallback(object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val now = android.os.SystemClock.uptimeMillis()
                maxGap = maxOf(maxGap, now - prev); prev = now
                sb.append(' ').append(now - t0).append(':').append("%.2f".format(openContent().scaleX)).append(if (folders.isOpen) "F" else "")
                effectContent?.let { sb.append("/a %.2f".format(it.alpha)) }
                launchCard?.let { sb.append("/card %.2f".format(it.progress)) }
                if (now - t0 < 800) android.view.Choreographer.getInstance().postFrameCallback(this)
                else AnimLog.log("$sb | longest frame gap ${maxGap}ms")
            }
        })
    }

    /** What the open zoom scales: an open folder or active search (kept still behind the card until onStop), otherwise the current layer. */
    private fun openContent(): View = when {
        folders.isOpen -> overlay
        search?.isOpen == true -> search!!
        state.state == StateController.State.APPS -> appsLayer
        else -> homeLayer
    }

    private var launchCard: com.oneuiclone.home.ui.LaunchCard? = null
    /** The tapped icon, hidden while the card stands in for it. */
    private var cardIcon: IconSource? = null
    /** The tapped widget view, hidden while the card morphs its captured snapshot into the app. */
    private var cardWidget: View? = null
    /** Home layer whose translationY / alpha was animated by Magnetic Shelf or Polaroid Frame. */
    private var cardContent: View? = null
    /** Home layer currently carrying a live RenderEffect depth blur during a card-style open. */
    private var cardBlurContent: View? = null
    private var cardBlurSigma = -1f
    /** Secondary Home layer blurred behind an open popup folder during an expressive card open. */
    private var cardBlurSecondary: View? = null
    private var cardBlurSecondarySigma = -1f
    /** Open folder overlay softly dimmed during an expressive card open so it melts into the backdrop. */
    private var cardFolderDimmed: View? = null
    /** Neighboring icons parted by Glass Unfold or tugged inward by Mercury Tether. */
    private var cardNeighbors: List<View> = emptyList()
    /** Whether an expressive card open temporarily blurred the wallpaper in sync with the Home icons. */
    private var cardWallpaperBlurActive = false
    private var cardAnim: ValueAnimator? = null
    private val splashLook = com.oneuiclone.home.icons.SplashLook(activity)
    private val cardTimeout = Runnable {
        AnimLog.log("zoom in: Home still not covered ${CARD_TIMEOUT_MS}ms after the start, card faded")
        dropLaunchCard(fade = true)
    }

    /**
     * Zoom In open: the icon grows into a card that ends as the app's splash screen while Home zooms toward the
     * icon and dims, the wallpaper zooming with it. All three share one spring, started on the tap. Android's own
     * crossfade to the app then plays over it whenever the app is ready.
     */
    private fun timedLook(app: AppInfo): com.oneuiclone.home.icons.SplashLook.Look {
        val cached = splashLook.isCached(app.activityInfo)
        val t0 = System.nanoTime()
        val look = splashLook.look(app.activityInfo)
        AnimLog.log("zoom in: splash colour #%06X from %s%s (%s, %.1fms)".format(look.color and 0xFFFFFF, look.source,
            if (look.translucent) ", translucent -> smooth" else "", if (cached) "cached" else "resolved now", (System.nanoTime() - t0) / 1e6))
        return look
    }

    /**
     * The card colour for a Zoom In from one of [app]'s widgets: its ordinary screens' background. Apps that go
     * dark at run time (Keep) declare a light background they don't show in dark mode, so in dark mode a light
     * colour isn't trusted: the launch screen's colour is used if it's dark, else a neutral dark surface. A dark
     * colour in light mode is kept (Clock is always dark).
     */
    private fun widgetLook(app: AppInfo): com.oneuiclone.home.icons.SplashLook.Look {
        val night = iconFactory.isNight()
        fun fits(c: Int) = !night || android.graphics.Color.luminance(c) < 0.35f
        val surface = splashLook.surfaceLook(app.activityInfo)
        if (fits(surface.color)) return surface
        val splash = splashLook.look(app.activityInfo)
        if (fits(splash.color)) return com.oneuiclone.home.icons.SplashLook.Look(splash.color, false,
            "${splash.source} (${surface.source} doesn't fit the mode)")
        val neutral = activity.getColor(if (night) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_10)
        return com.oneuiclone.home.icons.SplashLook.Look(neutral, false, "neutral surface (neither ${surface.source} nor ${splash.source} fits the mode)")
    }

    /**
     * Warm re-open card colour: Android skips the splash screen when resuming a warm app and shows its live UI
     * surface directly, so prefer [SplashLook.surfaceLook] when it fits the current light/dark mode.
     */
    private fun warmLook(app: AppInfo, cold: com.oneuiclone.home.icons.SplashLook.Look): com.oneuiclone.home.icons.SplashLook.Look {
        val night = iconFactory.isNight()
        // Keep an explicitly dark card (dark-UI app or pale-logo override) in Light Mode rather than flashing white
        if (!night && android.graphics.Color.luminance(cold.color) < 0.25f) return cold
        fun fits(c: Int) = !night || android.graphics.Color.luminance(c) < 0.35f
        val surface = splashLook.surfaceLook(app.activityInfo)
        if (fits(surface.color)) return com.oneuiclone.home.icons.SplashLook.Look(
            surface.color, false, "warm ${surface.source}", cold.iconBackground, cold.animatedIconRes
        )
        return cold
    }

    private fun zoomIn(source: IconSource, app: AppInfo, splash: com.oneuiclone.home.icons.SplashLook.Look, warm: Boolean = false, cardDurMs: Long? = null) {
        val themedHomeIcon = source.bitmap === app.icon && app.icon !== app.drawerIcon
        // a see-through (glass) icon: the card comes in half see-through too, so it grows out of the glass
        val glass = source.view.plateGlass != null && themedHomeIcon
        // a Minimal or plate-less icon has no plate: the card starts invisible behind the silhouette and fills in as it grows
        val minimal = prefs.themedIcons && (prefs.minimalIcons ||
            prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_MINIMAL_COLOUR ||
            prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_QUIET_CURRENT) &&
            themedHomeIcon
        // a dark icon: the card starts as its dark plate
        val dark = prefs.darkIcons && themedHomeIcon
        // a Dot, Prism or Stencil icon: the card starts as its plate
        val look = prefs.themedIcons && prefs.iconLook.isNotEmpty() && themedHomeIcon
        // a plain Themed icon (not Frosted, Minimal or a look): the card starts as its theme-colour plate and fills in
        val themed = prefs.themedIcons && !prefs.glassIcons && !prefs.minimalIcons && !prefs.darkIcons && prefs.iconLook.isEmpty() &&
            themedHomeIcon
        val fromAlpha = when {
            minimal -> com.oneuiclone.home.ui.LaunchCard.MINIMAL_FROM_ALPHA
            themed -> com.oneuiclone.home.ui.LaunchCard.THEMED_FROM_ALPHA
            // a Stencil icon's cut-out shows the wallpaper: an opaque card under it would fill the symbol in at the tap
            look && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_STENCIL -> com.oneuiclone.home.ui.LaunchCard.STENCIL_FROM_ALPHA
            look && prefs.iconLook in com.oneuiclone.home.icons.IconFactory.PLAYFUL -> com.oneuiclone.home.ui.LaunchCard.PLAYFUL_FROM_ALPHA
            // Clear Colour: as Themed's, the card starts see-through in the Icon colour (its glass's tint) and fills in,
            // turning into the app's colour (user, 0.243)
            look && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR -> com.oneuiclone.home.ui.LaunchCard.THEMED_FROM_ALPHA
            // Pixel Match: the same, in its own plate's colour
            look && prefs.isPixelMatch -> com.oneuiclone.home.ui.LaunchCard.THEMED_FROM_ALPHA
            glass -> com.oneuiclone.home.ui.LaunchCard.GLASS_FROM_ALPHA
            else -> 1f
        }
        zoomIn(source.bounds(), source.displayedIcon(), app, splash.color, source, fromAlpha,
            when {
                dark -> com.oneuiclone.home.icons.IconFactory.DARK_PLATE
                themed -> com.oneuiclone.home.icons.IconFactory.themeAccent(activity)
                look && prefs.iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR -> com.oneuiclone.home.icons.IconFactory.themeAccent(activity)
                look && prefs.isPixelMatch -> pixelTones().plate
                look -> com.oneuiclone.home.icons.IconFactory.lookCard(prefs.iconLook, com.oneuiclone.home.icons.IconFactory.lookNight(prefs.iconMode, iconFactory.isNight()))
                else -> null
            }, warm = warm, splashIconBg = splash.iconBackground, cardDurMs = cardDurMs)
    }

    /**
     * Zoom In / card open from a widget: captures a live GPU-ready snapshot of the widget, trims empty transparent
     * padding so the card hugs the widget's exact visible pill/card bounds, hides the live widget underneath, and
     * morphs the widget seamlessly into the app's surface colour.
     */
    private fun zoomInFromWidget(widget: View, app: AppInfo, splashColor: Int, cardDurMs: Long? = null) {
        val loc = IntArray(2)
        widget.getLocationOnScreen(loc)
        val fullW = (widget.width * homeLayer.scaleX).coerceAtLeast(1f)
        val fullH = (widget.height * homeLayer.scaleY).coerceAtLeast(1f)
        val rv = widget as? com.oneuiclone.home.widgets.WidgetManager.RoundedWidgetView
        val cap = rv?.capture(scale = 0.65f)
        val toWin = android.graphics.Matrix()
        if (cap != null) widget.transformMatrixToGlobal(toWin)
        var cropL = 0f; var cropT = 0f; var cropR = 0f; var cropB = 0f
        if (cap != null) {
            val probe = cap.glassMask ?: cap.content
            val trim = visibleInsets(probe)
            if (trim != null) {
                cropL = trim.left * fullW
                cropT = trim.top * fullH
                cropR = trim.right * fullW
                cropB = trim.bottom * fullH
            }
        }
        val from = Rect(
            (loc[0] + cropL).toInt(),
            (loc[1] + cropT).toInt(),
            (loc[0] + fullW - cropR).toInt(),
            (loc[1] + fullH - cropB).toInt(),
        )
        zoomIn(from, null, app, splashColor, null,
            cardDurMs = cardDurMs,
            widgetView = widget, widgetCapture = cap, widgetToWindow = toWin,
            widgetFullW = fullW, widgetFullH = fullH, widgetCropLeft = cropL, widgetCropTop = cropT)
    }

    /** Fractional transparent border insets (left, top, right, bottom) of [bmp], or null if full-bleed / unreadable. */
    private fun visibleInsets(bmp: android.graphics.Bitmap): RectF? {
        val w = bmp.width; val h = bmp.height
        if (w < 8 || h < 8) return null
        val step = maxOf(2, minOf(w, h) / 48)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if ((bmp.getPixel(x, y) ushr 24) >= 20) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }
        if (maxX <= minX || maxY <= minY) return null
        // Pad outward by one sample step so anti-aliased rounded corners are never shaved
        minX = (minX - step).coerceAtLeast(0)
        minY = (minY - step).coerceAtLeast(0)
        maxX = (maxX + step).coerceAtMost(w - 1)
        maxY = (maxY + step).coerceAtMost(h - 1)
        val spanW = (maxX - minX + 1) / w.toFloat()
        val spanH = (maxY - minY + 1) / h.toFloat()
        if (spanW < 0.25f || spanH < 0.20f) return null
        return RectF(minX / w.toFloat(), minY / h.toFloat(), (w - 1 - maxX) / w.toFloat(), (h - 1 - maxY) / h.toFloat())
    }

    /**
     * The Zoom In / card open from [from] (screen coordinates). [source]: the tapped icon, hidden while the card stands in
     * for it; [widgetView]/[widgetCapture]: the tapped widget, hidden while its captured snapshot morphs into the app.
     */
    private fun zoomIn(from: Rect, iconBitmap: android.graphics.Bitmap?, app: AppInfo, splashColor: Int, source: IconSource?,
                       fromAlpha: Float = 1f, fromColor: Int? = null, warm: Boolean = false, splashIconBg: Int? = null,
                       cardDurMs: Long? = null,
                       widgetView: View? = null,
                       widgetCapture: com.oneuiclone.home.widgets.WidgetManager.WidgetCapture? = null,
                       widgetToWindow: android.graphics.Matrix? = null,
                       widgetFullW: Float = 0f, widgetFullH: Float = 0f,
                       widgetCropLeft: Float = 0f, widgetCropTop: Float = 0f) {
        // tapped again while its card was still shrinking back: the new card carries on from there, no restart
        val v = source?.view
        val old = launchCard?.takeIf { it.retracting && source != null && cardIcon == source }
        dropLaunchCard(fade = false)
        val content = openContent()
        val icon = Rect(from)
        val rootLoc = IntArray(2)
        root.getLocationInWindow(rootLoc)
        icon.offset(-rootLoc[0], -rootLoc[1])
        // Home zooms around the icon/widget so it stays under the card; mid-close (already scaled) it keeps its pivot
        val pivot = if (content.scaleX == 1f) {
            val loc = IntArray(2)
            content.getLocationInWindow(loc)
            android.graphics.PointF(icon.exactCenterX() + rootLoc[0] - loc[0], icon.exactCenterY() + rootLoc[1] - loc[1])
        } else null
        val cardStyle = prefs.launchCardStyle
        val card = com.oneuiclone.home.ui.LaunchCard(activity).apply {
            this.from.set(icon)
            this.style = cardStyle
            color = splashColor
            this.fromAlpha = fromAlpha
            this.fromColor = fromColor
            this.icon = iconBitmap
            sourceShadow = v?.outerShadow()
            this.splashIconBg = splashIconBg
            this.warmLaunch = warm
            this.showSplashLogo = prefs.splashLogo
            if (v != null) {
                startRadius = icon.width() * com.oneuiclone.home.icons.IconShape.corner(com.oneuiclone.home.ui.LaunchCard.ICON_RADIUS)
                // the card starts as the icon's own shape
                if (!com.oneuiclone.home.icons.IconShape.isSquircle) fromShape = com.oneuiclone.home.icons.IconShape.current
            } else {
                val maxWidgetRad = 26f * activity.resources.displayMetrics.density        // the widget's clip (RoundedWidgetView)
                startRadius = minOf(maxWidgetRad, icon.height() * 0.5f)
                fromIconPx = dp.iconSizePx.toFloat()
                fadeIn = true
                if (widgetCapture != null) {
                    this.widgetCapture = widgetCapture
                    this.widgetGlass = this@Launcher.widgetGlass
                    widgetToWindow?.let { this.widgetToWindow.set(it) }
                    this.widgetFullW = widgetFullW
                    this.widgetFullH = widgetFullH
                    this.widgetCropLeft = widgetCropLeft
                    this.widgetCropTop = widgetCropTop
                }
            }
            endRadius = root.rootWindowInsets?.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
            arrival = if (cardStyle == com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET) openArrival else null
            endScale = when (cardStyle) {
                com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> UNFOLD_CARD_SCALE
                com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> 1f
                com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> POLAROID_CARD_SCALE
                com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> TETHER_CARD_SCALE
                com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET -> FLOATING_CARD_SCALE
                com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> 1f
                com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> SNOWGLOBE_CARD_SCALE
                com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> BAUBLE_CARD_SCALE
                com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> ZOOM_IN_CARD_SCALE
            }
            // the splash's 160 dp circle, centred on the screen when the spring settles
            splashIconPx = 160f * activity.resources.displayMetrics.density
            if (old != null) {
                progress = old.progress
                old.splashIcon?.let {
                    this.splashIconBg = old.splashIconBg
                    this.splashIconScale = old.splashIconScale
                    this.splashPlain = old.splashPlain
                    splashIcon = it
                }
            }
        }
        AnimLog.log("${cardStyle.name.lowercase()}: card from ${if (v == null) "widget " else ""}${icon.toShortString()}" +
            (if (widgetCapture != null) " (live snapshot)" else "") +
            (if (warm) ", warm" else "") +
            (if (fromAlpha < 1f) ", glass or minimal icon: from $fromAlpha opacity" else "") +
            if (old != null) ", picked up while shrinking back at %.2f".format(old.progress) else "")
        root.addView(card, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        launchCard = card
        source?.setHidden(true)
        cardIcon = source
        if (widgetView != null && widgetCapture != null) {
            widgetView.visibility = View.INVISIBLE
            cardWidget = widgetView
        }
        val loadAt = android.os.SystemClock.uptimeMillis()
        if (v != null) splashLook.loadSplashIcon(app.activityInfo, card.color, still = cardStyle == com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET) { si ->
            AnimLog.log("zoom in: splash icon (${if (si.fromTheme) "theme" else "launcher"}, scale=%.2f) after ${android.os.SystemClock.uptimeMillis() - loadAt}ms".format(si.scale) +
                if (launchCard === card) "" else " (card gone)")
            if (launchCard === card) {
                card.splashIconBg = si.iconBackground
                card.splashIconScale = si.scale
                card.splashPlain = si.plain
                if (si.animatedOnScreen) card.arrival?.logoStays = false       // the splash plays its own from the start
                card.splashIcon = si.drawable
                val e = com.oneuiclone.home.ui.LiveWallpaper.effect
                if (e != null && e.arrival != null && e.arrival === card.arrival) {
                    e.splashIconScale = if (si.plain > 0f) si.plain else 1f
                    e.splashIcon = splashCircle(si, plain = true)
                }
            }
        }

        val cardDur = cardDurMs ?: when (cardStyle) {
            com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> UNFOLD_MS
            com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> SHELF_MS
            com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> POLAROID_MS
            com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> TETHER_MS
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET -> FLOATING_MS
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> SHEET_MET_MS
            com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> SNOWGLOBE_MS
            com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> BAUBLE_MS
            com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> ZOOM_IN_MS
        }
        val fromOpenFolder = folders.isOpen
        val blurBehindFolder = fromOpenFolder && cardStyle != com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN &&
            homeLayer.visibility == View.VISIBLE && homeLayer.alpha > 0.05f
        if (fromOpenFolder && cardStyle != com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN &&
            cardStyle != com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME) {
            cardFolderDimmed = content
        }
        if (state.state == StateController.State.HOME &&
            // (a closed folder or Apps screen leaves its kind behind, at nothing)
            background.atRest &&
            cardStyle != com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN) {
            cardWallpaperBlurActive = true
        }
        if (cardStyle == com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET) {
            sheetContent = content
            sheetBlurHome = blurBehindFolder
            sheetBarsSet = false
            if (com.oneuiclone.home.ui.LiveWallpaper.drives) {
                // Launchii's wallpaper softens itself, and carries the card on while Android fades Home's window out
                val soft = cardWallpaperBlurActive
                cardWallpaperBlurActive = false
                card.sheetDim = if (soft) 0f else com.oneuiclone.home.ui.SHEET_DIM * 0.6f
                com.oneuiclone.home.ui.LiveWallpaper.startEffect(com.oneuiclone.home.ui.LiveWallpaper.OpenEffect(
                    com.oneuiclone.home.ui.LiveWallpaper.Kind.SHEET, iconBitmap ?: app.drawerIcon, from.exactCenterX(), from.exactCenterY(),
                    from.width().toFloat(), android.os.SystemClock.uptimeMillis(), splashColor).apply { arrival = card.arrival; this.soft = soft })
            } else card.sheetDim = com.oneuiclone.home.ui.SHEET_DIM * 0.6f
            animateContentScale(content, SHEET_MET_HOME_SCALE, SHEET_MET_HOME_MS,
                android.view.animation.Interpolator { com.oneuiclone.home.motion.SheetMotion.smooth(it) }, null)
            animateWallpaperZoom(1.05f, 420L, Easing.STANDARD)
            driveSheet(card, SHEET_MET_MS)
            return
        }
        val excludeSibling: View? = v ?: (widgetView?.parent as? View)
        when (cardStyle) {
            com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> {
                animateContentScale(content, UNFOLD_HOME_SCALE, cardDur, Easing.STANDARD, null)
                animateWallpaperZoom(1f, cardDur, Easing.STANDARD)
                if (excludeSibling != null && state.state == StateController.State.HOME && !fromOpenFolder) {
                    nudgeNeighbors(excludeSibling, from, dp.dp(UNFOLD_PART_DP), inward = false, delayMs = 35L, outMs = 190L, backMs = 180L)
                }
            }
            com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> {
                animateContentScale(content, SHELF_HOME_SCALE, cardDur, Easing.STANDARD, null)
                cardContent = content
                content.animate().cancel()
                content.animate().translationY(-dp.dp(SHELF_HOME_LIFT_DP)).setDuration(cardDur).setInterpolator(Easing.STANDARD).start()
                animateWallpaperZoom(1.04f, cardDur, Easing.STANDARD)
            }
            com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> {
                animateContentScale(content, POLAROID_HOME_SCALE, cardDur, Easing.STANDARD, null)
                cardContent = content
                content.animate().cancel()
                content.animate().alpha(0f).setDuration(POLAROID_HOME_FADE_MS).setInterpolator(Easing.STANDARD).start()
                animateWallpaperZoom(1.07f, cardDur, Easing.STANDARD)
            }
            com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> {
                animateContentScale(content, TETHER_HOME_SCALE, cardDur, Easing.STANDARD, null)
                animateWallpaperZoom(1.05f, cardDur, Easing.STANDARD)
                if (excludeSibling != null && state.state == StateController.State.HOME && !fromOpenFolder) {
                    nudgeNeighbors(excludeSibling, from, dp.dp(TETHER_TUG_DP), inward = true, delayMs = 0L, outMs = 155L, backMs = 180L)
                }
            }
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET -> {
                animateContentScale(content, FLOATING_HOME_SCALE, cardDur, Easing.STANDARD, null)
                animateWallpaperZoom(1.045f, cardDur, Easing.STANDARD)
                if (excludeSibling != null && state.state == StateController.State.HOME && !fromOpenFolder) {
                    nudgeNeighbors(excludeSibling, from, dp.dp(FLOATING_PART_DP), inward = false, delayMs = 20L, outMs = 220L, backMs = 200L)
                }
            }
            com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> {
                animateContentScale(content, SNOWGLOBE_HOME_SCALE, cardDur, Easing.STANDARD, null)
                animateWallpaperZoom(1.045f, cardDur, Easing.STANDARD)
                if (excludeSibling != null && state.state == StateController.State.HOME && !fromOpenFolder) {
                    nudgeNeighbors(excludeSibling, from, dp.dp(SNOWGLOBE_PART_DP), inward = false, delayMs = 20L, outMs = 240L, backMs = 220L)
                }
            }
            com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> {
                animateContentScale(content, BAUBLE_HOME_SCALE, cardDur, Easing.STANDARD, null)
                animateWallpaperZoom(1.055f, cardDur, Easing.STANDARD)
                if (excludeSibling != null && state.state == StateController.State.HOME && !fromOpenFolder) {
                    nudgeNeighbors(excludeSibling, from, dp.dp(BAUBLE_TUG_DP), inward = true, delayMs = 0L, outMs = 190L, backMs = 210L)
                }
            }
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> Unit
            com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> {
                val spring = Easing.spring(ZOOM_IN_STIFFNESS, ZOOM_IN_DAMPING, cardDur)
                animateContentScale(content, ZOOM_IN_SCALE, cardDur, spring, pivot)
                animateWallpaperZoom(wallpaperOpenZoom, cardDur, spring)
            }
        }
        var barsSet = false
        val barThreshold = when (cardStyle) {
            com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> 0.52f
            com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> 0.50f
            com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> 0.58f
            com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> 0.55f
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET, com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> 0.54f
            com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> 0.62f
            com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> 0.62f
            com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> 0.60f
        }
        val maxBlurPx = when (cardStyle) {
            com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD -> dp.dp(UNFOLD_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF -> dp.dp(SHELF_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> dp.dp(POLAROID_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER -> dp.dp(TETHER_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET, com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> dp.dp(FLOATING_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM -> dp.dp(SNOWGLOBE_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM -> dp.dp(BAUBLE_BLUR_DP)
            com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN -> 0f
        }
        cardAnim = ValueAnimator.ofFloat(card.progress, 1f).apply {
            duration = cardDur
            interpolator = if (cardStyle == com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN)
                Easing.spring(ZOOM_IN_STIFFNESS, ZOOM_IN_DAMPING, cardDur)
            else android.view.animation.LinearInterpolator()
            addUpdateListener {
                card.progress = it.animatedValue as Float
                val bf = when (cardStyle) {
                    com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD ->
                        ((card.progress - com.oneuiclone.home.ui.LaunchCard.UNFOLD_DIP) / 0.55f).coerceIn(0f, 1f)
                    com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME ->
                        (card.progress / 0.36f).coerceIn(0f, 1f)
                    com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET ->
                        (card.progress / 0.54f).coerceIn(0f, 1f)
                    com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM,
                    com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM ->
                        (card.progress / 0.45f).coerceIn(0f, 1f)
                    else -> (card.progress / 0.6f).coerceIn(0f, 1f)
                }
                if (maxBlurPx > 0f) {
                    applyCardBlur(content, maxBlurPx * (if (fromOpenFolder) 1.15f else 1f) * bf)
                    if (blurBehindFolder) applySecondaryCardBlur(homeLayer, maxBlurPx * 0.85f * bf)
                }
                if (cardFolderDimmed === content) {
                    content.alpha = 1f - 0.58f * bf
                }
                if (cardWallpaperBlurActive) {
                    when (cardStyle) {
                        com.oneuiclone.home.ui.LaunchCard.Style.POLAROID_FRAME -> {
                            val b = (card.progress / 0.42f).coerceIn(0f, 1f)
                            background.set(BackgroundController.Kind.FOLDER, b * 0.78f)
                        }
                        com.oneuiclone.home.ui.LaunchCard.Style.GLASS_UNFOLD ->
                            background.set(BackgroundController.Kind.OPEN, bf * 0.72f)
                        com.oneuiclone.home.ui.LaunchCard.Style.MAGNETIC_SHELF ->
                            background.set(BackgroundController.Kind.OPEN, bf * 0.62f)
                        com.oneuiclone.home.ui.LaunchCard.Style.MERCURY_TETHER ->
                            background.set(BackgroundController.Kind.OPEN, bf * 0.45f)
                        com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET ->
                            background.set(BackgroundController.Kind.OPEN, bf * 0.74f)
                        com.oneuiclone.home.ui.LaunchCard.Style.SNOWGLOBE_BLOOM ->
                            background.set(BackgroundController.Kind.OPEN, bf * 0.76f)
                        com.oneuiclone.home.ui.LaunchCard.Style.BAUBLE_BLOOM ->
                            background.set(BackgroundController.Kind.OPEN, bf * 0.72f)
                        com.oneuiclone.home.ui.LaunchCard.Style.ZOOM_IN, com.oneuiclone.home.ui.LaunchCard.Style.FLOATING_SHEET_MET -> Unit
                    }
                }
                // once the card fills most of the screen the status and navigation bars go dark on a light card
                if (!barsSet && card.progress > barThreshold) { barsSet = true; setLightBars(card.isLight) }
            }
            start()
        }
    }

    /** Parting (outward) or tugging (inward) impulse on nearby Home icons around the tapped icon or widget. */
    private fun nudgeNeighbors(tapped: View, from: Rect, pushPx: Float, inward: Boolean, delayMs: Long, outMs: Long, backMs: Long) {
        val tx = from.exactCenterX(); val ty = from.exactCenterY()
        val maxDist = maxOf(dp.iconSizePx * 2.8f, maxOf(from.width(), from.height()) * 1.15f)
        val loc = IntArray(2)
        val moved = ArrayList<View>()
        val dir = if (inward) 1f else -1f
        for (sib in homeSiblings()) {
            if (sib === tapped || sib.visibility != View.VISIBLE) continue
            sib.getLocationOnScreen(loc)
            val cx = loc[0] + sib.width / 2f; val cy = loc[1] + sib.height / 2f
            val dist = kotlin.math.hypot(tx - cx, ty - cy)
            if (dist in 1f..maxDist) {
                val strength = 1f - (dist / maxDist) * 0.5f
                val dx = (tx - cx) / dist * pushPx * strength * dir
                val dy = (ty - cy) / dist * pushPx * strength * dir
                sib.animate().cancel()
                sib.animate().translationX(dx).translationY(dy).setStartDelay(delayMs).setDuration(outMs)
                    .setInterpolator(Easing.STANDARD)
                    .withEndAction {
                        sib.animate().translationX(0f).translationY(0f).setStartDelay(0L).setDuration(backMs)
                            .setInterpolator(Easing.STANDARD).start()
                    }.start()
                moved += sib
            }
        }
        cardNeighbors = moved
    }

    /** Live GPU depth blur on the receding Home plane behind expressive launch cards (cleared on reset/stop). */
    private fun applyCardBlur(content: View, sigmaPx: Float) {
        if (cardBlurContent === content && kotlin.math.abs(sigmaPx - cardBlurSigma) < 0.75f) return
        if (cardBlurContent != null && cardBlurContent !== content) cardBlurContent?.setRenderEffect(null)
        cardBlurContent = content
        cardBlurSigma = sigmaPx
        val r = (sigmaPx - 0.5f) / 0.57735f
        content.setRenderEffect(if (r > 0.5f) android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.DECAL) else null)
    }

    /** Secondary depth blur on Home behind an open popup folder during an expressive card open. */
    private fun applySecondaryCardBlur(content: View, sigmaPx: Float) {
        if (cardBlurSecondary === content && kotlin.math.abs(sigmaPx - cardBlurSecondarySigma) < 0.75f) return
        if (cardBlurSecondary != null && cardBlurSecondary !== content) cardBlurSecondary?.setRenderEffect(null)
        cardBlurSecondary = content
        cardBlurSecondarySigma = sigmaPx
        val r = (sigmaPx - 0.5f) / 0.57735f
        content.setRenderEffect(if (r > 0.5f) android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.DECAL) else null)
    }

    @Suppress("DEPRECATION")
    private fun setLightBars(light: Boolean) {
        val bars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val decor = activity.window.decorView
        decor.systemUiVisibility = if (light) decor.systemUiVisibility or bars else decor.systemUiVisibility and bars.inv()
    }

    /** Restores any Home translation, alpha, depth blur, neighbor nudge, folder dim, or wallpaper blur applied by a card-style open. */
    private fun resetCardHome(animate: Boolean) {
        val c = cardContent
        if (c != null) {
            cardContent = null
            c.animate().cancel()
            if (animate) c.animate().translationY(0f).alpha(1f).setDuration(CARD_RETRACT_MS).setInterpolator(Easing.APP_CLOSE_POSITION).start()
            else { c.translationY = 0f; c.alpha = 1f }
        }
        val fd = cardFolderDimmed
        if (fd != null) {
            cardFolderDimmed = null
            if (fd !== c) {
                fd.animate().cancel()
                if (animate) fd.animate().alpha(1f).setDuration(CARD_RETRACT_MS).setInterpolator(Easing.APP_CLOSE_POSITION).start()
                else fd.alpha = 1f
            }
        }
        val bc = cardBlurContent
        if (bc != null) {
            cardBlurContent = null
            cardBlurSigma = -1f
            bc.setRenderEffect(null)
        }
        val bs = cardBlurSecondary
        if (bs != null) {
            cardBlurSecondary = null
            cardBlurSecondarySigma = -1f
            bs.setRenderEffect(null)
        }
        if (cardNeighbors.isNotEmpty()) {
            val ns = cardNeighbors
            cardNeighbors = emptyList()
            for (n in ns) {
                n.animate().cancel()
                if (animate) n.animate().translationX(0f).translationY(0f).setStartDelay(0L).setDuration(180L).setInterpolator(Easing.STANDARD).start()
                else { n.translationX = 0f; n.translationY = 0f }
            }
        }
        if (cardWallpaperBlurActive) {
            cardWallpaperBlurActive = false
            if (state.state == StateController.State.HOME &&
                (background.current == BackgroundController.Kind.OPEN || background.current == BackgroundController.Kind.FOLDER) &&
                !edit.isActive && search == null) {
                background.set(BackgroundController.Kind.NONE, 0f)
            }
        }
    }

    /** Removes the Zoom In card (at once when Home is out of sight, faded otherwise) and gives the icon/widget back. */
    private fun dropLaunchCard(fade: Boolean) {
        root.removeCallbacks(cardTimeout)
        resetCardHome(animate = fade)
        if (fade) search?.unfreezeLaunch()
        val card = launchCard ?: run {
            cardWidget?.visibility = View.VISIBLE
            cardWidget = null
            return
        }
        launchCard = null
        sheetContent = null
        if (fade) endSheetWallpaper()
        cardAnim?.cancel()
        cardAnim = null
        cardIcon?.takeUnless { iconSurface != null && contractTarget?.source == it }?.setHidden(false)
        cardIcon = null
        cardWidget?.visibility = View.VISIBLE
        cardWidget = null
        if (fade) card.animate().alpha(0f).setDuration(150).withEndAction { root.removeView(card) }.start()
        else root.removeView(card)
        applyTextMode()
    }

    /**
     * The open was interrupted before the app covered Home: the card shrinks back into its icon or widget from
     * its exact current bounds (zero jump), rather than standing full screen until it fades. False when there's no card.
     */
    private fun retractLaunchCard(why: String): Boolean {
        cancelLeadIn(why)
        cancelTrampolineFallback()
        val card = launchCard ?: return false
        if (card.retracting) return true
        root.removeCallbacks(cardTimeout)
        resetCardHome(animate = true)
        search?.unfreezeLaunch()
        endSheetWallpaper()
        card.beginRetract()
        cardAnim?.cancel()
        AnimLog.log("zoom in: open interrupted ($why) at card %.2f, back into source".format(card.progress))
        var barsReset = false
        cardAnim = ValueAnimator.ofFloat(card.progress, 0f).apply {
            duration = CARD_RETRACT_MS
            interpolator = Easing.APP_CLOSE_POSITION
            addUpdateListener {
                card.progress = it.animatedValue as Float
                if (!barsReset && card.progress < 0.6f) { barsReset = true; applyTextMode() }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { if (launchCard === card) dropLaunchCard(fade = false) }
            })
            start()
        }
        return true
    }

    /** The layer a wallpaper-drawn open faded out (given back its opacity once the app covers it), or null. */
    private var effectContent: View? = null
    /** Shutter's tapped icon, hidden while the wallpaper's copy of it slides to the middle. */
    private var effectIcon: IconSource? = null
    /** Whether the status and navigation bars go dark-on-light over the effect (Shutter on a light splash). */
    private var effectBarsLight = false
    private val effectTimeout = Runnable {
        AnimLog.log("open effect: Home still not covered ${CARD_TIMEOUT_MS}ms after the start, Home brought back")
        endEffect(animate = true)
    }
    private val effectBars = Runnable { if (effectContent != null) setLightBars(effectBarsLight) }

    /** How Home goes for a wallpaper-drawn open: shrinks to [scale] over [scaleMs], fades out over [fadeMs] from [fadeDelay]. */
    private class EffectHome(val scale: Float, val scaleMs: Long, val curve: android.view.animation.Interpolator,
                             val fadeDelay: Long, val fadeMs: Long)

    private fun effectHome(kind: com.oneuiclone.home.ui.LiveWallpaper.Kind) = when (kind) {
        com.oneuiclone.home.ui.LiveWallpaper.Kind.AURA -> EffectHome(OPEN_SCALE, OPEN_ZOOM_MS, Easing.CUBIC_OUT, 80, 220)
        com.oneuiclone.home.ui.LiveWallpaper.Kind.SHUTTER -> EffectHome(0.97f, 300, Easing.STANDARD, 60, 200)
        com.oneuiclone.home.ui.LiveWallpaper.Kind.ORBIT -> EffectHome(0.88f, 320, Easing.STANDARD, 80, 220)
        com.oneuiclone.home.ui.LiveWallpaper.Kind.ANTICIPATE -> EffectHome(0.8f, 410, ANTICIPATE_HOME, 140, 200)
        com.oneuiclone.home.ui.LiveWallpaper.Kind.SCAN -> EffectHome(0.96f, 300, Easing.STANDARD, 80, 220)
        com.oneuiclone.home.ui.LiveWallpaper.Kind.MIST -> EffectHome(0.95f, 320, Easing.STANDARD, 100, 220)
        com.oneuiclone.home.ui.LiveWallpaper.Kind.SILK_BLOOM -> EffectHome(0.92f, 240, Easing.STANDARD, 20, 200)
        // drawn with a card ([driveSheet]), never through [effectOpen]
        com.oneuiclone.home.ui.LiveWallpaper.Kind.SHEET -> EffectHome(SHEET_MET_HOME_SCALE, SHEET_MET_HOME_MS, Easing.STANDARD, 0, 0)
    }

    private fun effectOpen(source: IconSource, app: AppInfo, kind: com.oneuiclone.home.ui.LiveWallpaper.Kind, splash: Int) {
        effectOpen(source.bounds(), source.bitmap ?: app.drawerIcon, kind, splash, app, source)
    }

    /** From a widget: the effect starts at the widget's middle, in the colours of the app that owns it. */
    private fun effectOpenFromWidget(widget: View, app: AppInfo, kind: com.oneuiclone.home.ui.LiveWallpaper.Kind, splash: Int) {
        val loc = IntArray(2)
        widget.getLocationOnScreen(loc)
        val cx = loc[0] + widget.width * homeLayer.scaleX / 2f
        val cy = loc[1] + widget.height * homeLayer.scaleY / 2f
        val half = dp.iconSizePx / 2
        effectOpen(Rect((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt()), app.drawerIcon, kind, splash, app, null)
    }

    /**
     * An open drawn by Launchii's live wallpaper ([kind]: Aura, Shutter, Orbit, Anticipate, Scan, Mist), starting at
     * [from] (screen coordinates); Home moves and fades out over it. The wallpaper draws on its own thread, and
     * Android never fades the wallpaper during an open, so the app grows out of it whenever it's ready. Home gets its
     * opacity (and Shutter's icon) back in onStop, out of sight.
     */
    private fun effectOpen(from: Rect, icon: android.graphics.Bitmap, kind: com.oneuiclone.home.ui.LiveWallpaper.Kind, splash: Int,
                           app: AppInfo, source: IconSource?) {
        dropLaunchCard(fade = false)
        val content = openContent()
        val shadow = source?.view?.outerShadow()?.let { com.oneuiclone.home.icons.Neumorph.OuterShadow(it.style, it.shape, it.size) }
        val e = com.oneuiclone.home.ui.LiveWallpaper.OpenEffect(kind, icon, from.exactCenterX(), from.exactCenterY(),
            from.width().toFloat(), android.os.SystemClock.uptimeMillis(), splash, shadow)
        com.oneuiclone.home.ui.LiveWallpaper.startEffect(e)
        AnimLog.log("open effect $kind: from ${from.toShortString()}")
        val hm = effectHome(kind)
        animateContentScale(content, hm.scale, hm.scaleMs, hm.curve)
        if (kind == com.oneuiclone.home.ui.LiveWallpaper.Kind.AURA) animateWallpaperZoom(wallpaperOpenZoom, AURA_MS, Easing.STANDARD)
        content.animate().cancel()
        content.animate().alpha(0f).setStartDelay(hm.fadeDelay).setDuration(hm.fadeMs)
            .setInterpolator(android.view.animation.LinearInterpolator()).start()
        effectContent = content
        val hasIcon = kind == com.oneuiclone.home.ui.LiveWallpaper.Kind.SHUTTER ||
            kind == com.oneuiclone.home.ui.LiveWallpaper.Kind.SILK_BLOOM
        if (hasIcon) {
            // the wallpaper's copy of the icon slides/glides to the middle, then becomes the full icon in its splash circle
            source?.setHidden(true)
            effectIcon = source
            val loadAt = android.os.SystemClock.uptimeMillis()
            splashLook.loadSplashIcon(app.activityInfo) { si ->
                AnimLog.log("open effect: splash icon (${if (si.fromTheme) "theme" else "launcher"}) after ${android.os.SystemClock.uptimeMillis() - loadAt}ms")
                if (com.oneuiclone.home.ui.LiveWallpaper.effect === e) {
                    e.splashIcon = splashCircle(si)
                    e.splashIconAt = android.os.SystemClock.uptimeMillis()
                }
            }
        }
        // the bars over the effect: light on the dark ones, Shutter/Silk Bloom after the splash colour
        effectBarsLight = hasIcon && android.graphics.Color.luminance(splash) > 0.5f
        root.removeCallbacks(effectBars)
        root.postDelayed(effectBars, if (hasIcon) 250L else AURA_MS / 3)
    }

    /**
     * [si] at the splash's 160 dp, in a circle: an adaptive icon's layers without the system mask (they reach a
     * quarter of the size past each side, as in [com.oneuiclone.home.ui.LaunchCard]), or a theme splash icon with
     * optional icon-background colour and Android 12+ safe-zone scaling.
     */
    private fun splashCircle(si: com.oneuiclone.home.icons.SplashLook.SplashIcon, plain: Boolean = false): android.graphics.Bitmap {
        val d = si.drawable
        val noPlate = plain && si.plain > 0f            // as Android draws it on the splash: no plate, a larger symbol
        val px = (160f * (if (noPlate) si.plain else 1f) * activity.resources.displayMetrics.density).toInt()
        val full = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(full)
        si.iconBackground?.let { c.drawColor(it) }
        if (d is android.graphics.drawable.AdaptiveIconDrawable) {
            val out = px / 4
            val bounds = Rect(-out, -out, px + out, px + out)
            if (!noPlate) d.background?.let { it.bounds = bounds; it.draw(c) }
            d.foreground?.let { it.bounds = bounds; it.draw(c) }
        } else if (si.scale > 1.01f) {
            val scaled = (px * si.scale).toInt()
            val off = (scaled - px) / 2
            d.setBounds(-off, -off, px + off, px + off)
            d.draw(c)
        } else {
            d.setBounds(0, 0, px, px)
            d.draw(c)
        }
        // drawn through the circle: a DST_IN circle only touches pixels inside it, which left the corners (0.178, 6696.mp4)
        val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bmp).drawCircle(px / 2f, px / 2f, px / 2f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.BitmapShader(full, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        })
        return bmp
    }

    /** Gives the faded layer its opacity back (faded in when Home is showing) and lets the effect go. */
    private fun endEffect(animate: Boolean) {
        root.removeCallbacks(effectTimeout)
        com.oneuiclone.home.ui.LiveWallpaper.endEffect()
        root.removeCallbacks(effectBars)
        effectIcon?.setHidden(false)
        effectIcon = null
        val content = effectContent ?: return
        effectContent = null
        applyTextMode()
        content.animate().cancel()
        if (animate) content.animate().alpha(1f).setStartDelay(0).setDuration(OPEN_ZOOM_MS).start()
        else content.alpha = 1f
    }

    /** Home content to [scale], the wallpaper zooming by the same fraction of the open zoom. */
    private fun zoomOpen(scale: Float, duration: Long) {
        val content = openContent()
        val fraction = (1f - scale) / (1f - OPEN_SCALE)
        animateContentScale(content, scale, duration, Easing.CUBIC_OUT)
        animateWallpaperZoom(1f + (wallpaperOpenZoom - 1f) * fraction, duration, Easing.CUBIC_OUT)
    }

    /** The app didn't start: Home comes back from the open zoom. */
    private fun cancelOpen() {
        cancelLeadIn("didn't start")
        cancelTrampolineFallback()
        launchSentAt = 0L
        launchTimingKey = null
        openArrival = null
        pendingReturnAnim = false
        lastLaunchedApp = null
        lastFolderLaunch = null
        if (!retractLaunchCard("didn't start")) dropLaunchCard(fade = true)
        endEffect(animate = true)
        animateContentScale(openContent(), 1f, OPEN_ZOOM_MS, Easing.CUBIC_OUT)
        animateWallpaperZoom(1f, OPEN_ZOOM_MS, Easing.CUBIC_OUT)
    }

    /**
     * Android 16+ drops scale-up (and every other ActivityOptions animation) for task launches and plays its default
     * open, which on the Pixel is a ~70–100 ms crossfade once the app has drawn. The home zoom therefore runs from
     * the tap and is kept short and front-loaded, so it has mostly played before the app covers it, however fast
     * the app starts.
     */
    private fun launched(app: AppInfo?, zoom: () -> Unit) {
        // Opened straight after a close: the landing icon's surface doesn't scale with Home, and the ripple is stale.
        finishContract()
        // tapped mid-close: the real wallpaper is still hidden until the system's slide is over (a launch fast-forwards
        // it), so the copy stays up a little and follows the open's zoom; after that it can go at once
        if (wallpaper.cover) {
            val keep = coveredAt + COVER_AFTER_LAUNCH_MS - android.os.SystemClock.uptimeMillis()
            if (keep > 0) { root.removeCallbacks(coverCap); root.postDelayed(coverCap, keep) }
            else uncoverWallpaper("launch", fade = false)
        }
        dropAnim?.let { dropAnim = null; it.cancel() }
        returnRipple?.let { root.removeCallbacks(it); returnRipple = null }
        // a close still waiting for Home to show is overtaken by this open
        returnWaiting = false
        root.removeCallbacks(returnWaitCap)
        zoom()
        hiddenSinceOpen = false
        lastWidgetLaunch = null
        pendingReturnAnim = true
        lastLaunchedApp = app
    }

    private var zoomAnim: ValueAnimator? = null
    private var returnRipple: Runnable? = null
    private var wallpaperZoom = 1f
    /** HighEndOpenParams.wallpaperScale is 1.3; toned down to 20 % of that zoom (+6 %). */
    private val wallpaperOpenZoom = 1.06f

    private fun animateWallpaperZoom(to: Float, duration: Long, interp: android.view.animation.Interpolator, delay: Long = 0L) {
        // Cancelling a return settles the copy at rest (zoom 1); an app opened mid-return carries on from where it was.
        val from = wallpaperZoom
        zoomAnim?.cancel()
        wallpaperZoom = from
        wallpaper.setZoom(from)
        zoomAnim = ValueAnimator.ofFloat(wallpaperZoom, to).apply {
            startDelay = delay
            this.duration = duration
            interpolator = interp
            addUpdateListener { wallpaperZoom = it.animatedValue as Float; wallpaper.setZoom(wallpaperZoom) }
            start()
        }
    }

    /**
     * Scales [v] around [pivot], by default its centre. A view still scaled around another pivot (the Zoom In
     * open's icon) keeps it, so it doesn't jump.
     */
    private fun animateContentScale(v: View, to: Float, duration: Long, interp: android.view.animation.Interpolator,
                                    pivot: android.graphics.PointF? = null) {
        contentAnim?.cancel()
        if (pivot != null) { v.pivotX = pivot.x; v.pivotY = pivot.y }
        else if (v.scaleX == 1f) centrePivot(v)
        val from = v.scaleX
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        contentAnim = ValueAnimator.ofFloat(from, to).apply {
            this.duration = duration
            interpolator = interp
            addUpdateListener { val s = it.animatedValue as Float; v.scaleX = s; v.scaleY = s }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    v.setLayerType(View.LAYER_TYPE_NONE, null)
                    // back at rest: the centre again for anything else that scales it (the Home ↔ Apps swipe)
                    if (to == 1f) centrePivot(v)
                }
                override fun onAnimationCancel(animation: android.animation.Animator) = v.setLayerType(View.LAYER_TYPE_NONE, null)
            })
            start()
        }
    }

    private fun centrePivot(v: View) {
        v.pivotX = v.width / 2f
        v.pivotY = v.height / 2f
    }

    /**
     * Search follows a swipe up on the nav bar from its start, as it does a swipe down: the system's gesture takes
     * the top spot from Home (about 100 ms in) but leaves it resumed, its window shown live in the gesture's card,
     * until the home intent at the very end. Anything else that takes the top spot (a permission dialog, an app)
     * pauses Home at once.
     */
    private val navSwipeOverSearch = Runnable {
        if (homeResumed && !homeTopResumed && search?.isOpen == true) {
            AnimLog.log("nav-bar swipe over search: back to Home")
            closeSearch(toHome = true)
        }
    }
    private var homeResumed = false
    private var homeTopResumed = false

    fun onTopResumedChanged(top: Boolean) {
        homeTopResumed = top
        if (top) settleOnUnlock("top")
        root.removeCallbacks(navSwipeOverSearch)
        if (!top && homeResumed && search?.isOpen == true) root.postDelayed(navSwipeOverSearch, NAV_SWIPE_CHECK_MS)
    }

    fun onPause() {
        homeResumed = false
        cancelPressRipple(settle = false)
        leftPage?.onPause()
        root.removeCallbacks(navSwipeOverSearch)
        leftHomeAt = System.currentTimeMillis()
        BadgeService.removeListener(badgeListener)
    }

    /** Before the first frame back: a close into Home (Home was stopped behind an app with the close armed). */
    fun onStart() {
        leftPage?.onStart()
        if (homeCovered && awake()) returningToHome("start")
        playStoreNames?.syncIfNeeded { repo?.apps?.map { it.key.component.packageName } ?: emptyList() }
    }

    fun onStop() {
        if (homeSwapAnim?.isRunning == true) homeSwapAnim?.end()
        dismissRewind()
        leftPage?.onStop()
        cancelUnlockSettle()
        drag.cancel()
        folders.cancelDetachedDrag()
        homeMenu?.let { (it.parent as? ViewGroup)?.removeView(it); homeMenu = null }
        layoutPanel?.let { it.dismissNow(); overlay.removeView(it); layoutPanel = null; homeSearch.showExpanded(false); homeLayer.scaleX = 1f; homeLayer.scaleY = 1f }
        layoutSheet?.let { it.dismissNow(); overlay.removeView(it); layoutSheet = null; sheetHome(0f) }
        sheetFrame?.let { overlay.removeView(it) }; sheetFrame = null
        undoPill?.hide(now = true)
        endLightFrame("stopped")
        returnFrameAt = 0L
        drawnOnce = true
        stoppedSinceResume = true
        buttonClose = false
        dropAnim?.let { dropAnim = null; it.cancel() }   // settles Home before the close is armed below
        com.oneuiclone.home.widgets.SplitLaunch.homeStopped()   // a split's top app covers Home: the bottom one can go
        searchSources.refresh()                        // Home is off screen: suggestions can change unseen
        playStoreNames?.syncIfNeeded { repo?.apps?.map { it.key.component.packageName } ?: emptyList() }
        quickOpen?.close(animate = false)
        cancelLeadIn("stopped")
        if (pendingLaunch != null) AnimLog.log("stopped with a held launch: dropped")
        pendingLaunch = null
        root.removeCallbacks(launchFallback)
        if (launchSentAt > 0L && launchTimingKey != null && !activity.isChangingConfigurations && awake() && !unlockGate.dreaming) {
            val coverMs = android.os.SystemClock.uptimeMillis() - launchSentAt
            val key = launchTimingKey!!
            openTiming.record(key, coverMs)
            AnimLog.log("open timing: $key covered in ${coverMs}ms (median=${openTiming.medianCoverMs(key)}ms)")
        }
        homeHidden()
        // Left for an app Home didn't open (Recents, a quick switch, a notification): the way back zooms in all the same.
        // Not for the screen going off or a screen saver, so unlocking doesn't play a close.
        if (RECENTS_CLOSE_ZOOM && !pendingReturnAnim && !edit.isActive && search?.isOpen != true && awake() && !unlockGate.dreaming &&
            !activity.isChangingConfigurations) {   // recreated (new wallpaper colours): Home stays on screen
            pendingReturnAnim = true
            lastLaunchedApp = null
            lastFolderLaunch = null
            lastWidgetLaunch = null
            AnimLog.log("stopped without a launch: return animation armed")
        }
        unlockGate.onStop(pendingReturnAnim, awake(), activity.isChangingConfigurations)
        if (pendingReturnAnim) {
            contentAnim?.cancel()
            // A folder or search screen the app was opened from closes out of sight, so the way back lands cleanly on Home.
            folders.closeNow()
            closeSearchNow()
            overlay.scaleX = 1f; overlay.scaleY = 1f; centrePivot(overlay)
            // One UI returns to the Home screen after an app is left with the home gesture.
            if (state.state == StateController.State.APPS) state.setImmediate(StateController.State.HOME)
            homeLayer.pivotX = homeLayer.width / 2f
            homeLayer.pivotY = homeLayer.height / 2f
            homeLayer.translationY = 0f; homeLayer.alpha = 1f
            homeLayer.scaleX = OPEN_SCALE; homeLayer.scaleY = OPEN_SCALE
            appsLayer.scaleX = 1f; appsLayer.scaleY = 1f; centrePivot(appsLayer)
            // The way back is drawn by the system (recents / back) over the real wallpaper, so keep our copy at
            // rest while away; playReturnAnimation() brings the zoom back in step with the close.
            zoomAnim?.cancel()
            wallpaperZoom = 1f
            wallpaper.setZoom(1f)
            // Launchii's live wallpaper waits, out of sight, at the open zoom, so every close zooms it back
            if (com.oneuiclone.home.ui.LiveWallpaper.drives) com.oneuiclone.home.ui.LiveWallpaper.park(wallpaperOpenZoom)
            homeCovered = true
        }
        // where returns are slow, the first frame back shows Home as it is now (see [returningToHome])
        if (homeCovered && lightReturns()) takeReturnPicture()
        else dropReturnPicture()
    }

    /** Home's window hidden behind an app (or Home stopped): the open's card and effect go, out of sight. */
    private fun homeHidden() {
        hiddenSinceOpen = true
        cancelTrampolineFallback()
        launchSentAt = 0L
        launchTimingKey = null
        openArrival = null
        if (launchCard != null) AnimLog.log("zoom in: Home covered, card removed")
        // an app that shows the wallpaper never hides it: the sheet's copy mustn't stay up behind it
        com.oneuiclone.home.ui.LiveWallpaper.effect?.takeIf { it.kind == com.oneuiclone.home.ui.LiveWallpaper.Kind.SHEET }?.let { e ->
            root.postDelayed({ if (com.oneuiclone.home.ui.LiveWallpaper.effect === e) com.oneuiclone.home.ui.LiveWallpaper.endEffect() }, 500L)
        }
        dropLaunchCard(fade = false)
        // Home is out of sight: its layer is opaque again for the close (the wallpaper drops its effect once hidden)
        effectIcon?.let { it.setHidden(false); effectIcon = null }
        effectContent?.let { root.removeCallbacks(effectTimeout); root.removeCallbacks(effectBars); it.animate().cancel(); it.alpha = 1f; effectContent = null; applyTextMode() }
    }

    private fun awake(): Boolean =
        activity.getSystemService(android.os.PowerManager::class.java).isInteractive &&
            !activity.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked

    private fun fitSearchRow() {
        val update = if (AppUpdate.available != null) updatePill.layoutParams.width else 0
        homeSearch.fit(indicator.count, update, prefs.compactSearch)
        val w = homeSearch.pillWidth
        if (homeSearch.layoutParams.width != w) homeSearch.layoutParams = homeSearch.layoutParams.apply { width = w }
        indicator.leadingPx = w.toFloat()
    }

    private fun placeUpdatePill() {
        // with the Search button hidden the pill has the row to itself: centred
        updatePill.translationX = if (searchRowHidden) (dp.widthPx - updatePill.layoutParams.width) / 2f
            else homeSearch.translationX - dp.dp(6f) - updatePill.layoutParams.width
    }

    /** The pill as [AppUpdate] stands: hidden with nothing newer, else Update / 42 % / Installing / Retry. */
    private fun syncUpdatePill() {
        if (!::updatePill.isInitialized) return
        val p = updatePill
        if (AppUpdate.available == null) { p.animate().cancel(); p.visibility = View.GONE; fitSearchRow(); return }
        p.label = when (AppUpdate.phase) {
            AppUpdate.Phase.Ready -> "Update"
            AppUpdate.Phase.Downloading -> "${(AppUpdate.progress * 100).toInt()}%"
            AppUpdate.Phase.Installing -> "Installing"
            AppUpdate.Phase.Failed -> "Retry"
        }
        p.progress = if (AppUpdate.phase == AppUpdate.Phase.Downloading) AppUpdate.progress else -1f
        // wide enough for "100%" while downloading, so the pill doesn't twitch with each percent
        val natural = if (AppUpdate.phase == AppUpdate.Phase.Downloading) maxOf(p.pillWidth, p.pillWidth("100%")) else p.pillWidth
        val width = if (dp.spacePill && !searchRowHidden)
            minOf(natural, dp.dpi(com.oneuiclone.home.ui.SearchRowSize.updateLimit(dp.widthPx / dp.density)))
        else natural
        if (p.layoutParams.width != width) { p.layoutParams = p.layoutParams.apply { this.width = width } }
        fitSearchRow()
        placeUpdatePill()
        if (p.visibility == View.VISIBLE) return
        p.visibility = if (edit.isActive) View.INVISIBLE else View.VISIBLE
        if (!updateAnnounced) {
            updateAnnounced = true
            p.alpha = 0f; p.scaleX = 0.6f; p.scaleY = 0.6f
            p.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
        }
    }

    fun onResume() {
        homeResumed = true
        val wasStopped = stoppedSinceResume
        stoppedSinceResume = false
        AppUpdate.onResumed(activity)
        AppUpdate.checkIfDue()
        leftPage?.refreshMode(prefs)
        leftPage?.onResume()
        val now = android.os.SystemClock.uptimeMillis()
        val trampolineResume = !wasStopped && (launchCard != null || effectContent != null) &&
            launchSentAt != 0L && (now - launchSentAt) in 0L..TRAMPOLINE_GRACE_MS
        if (trampolineResume) {
            AnimLog.log("resume ${now - launchSentAt}ms after launch (trampoline grace): holding open card")
            armTrampolineFallback()
        } else {
            cancelTrampolineFallback()
            launchSentAt = 0L
            launchTimingKey = null
            openArrival = null
            // back before the app covered Home (an app that closed at once, Back mid-open): the card shrinks back
            retractLaunchCard("resumed")
            endEffect(animate = true)
        }
        if (prefs.cardOpen || prefs.wallpaperOpen) repo?.let { r -> splashLook.prefetch(r.apps.map { it.activityInfo }) }
        centerWallpaper()
        BadgeService.addListener(badgeListener)
        updateBadges()
        // back from split screen: its pair is ready for the Split panel; the close handshake's package list is warmed too
        bgExecutor.execute { usage.prewarm(); quickOpenRecents.scan(usage) }
        if (::dp.isInitialized && prefsSnapshot.isNotEmpty() && snapshot() != prefsSnapshot) {
            folders.closeNow()
            edit.reset()
            setupProfile(root.width, root.height)
        } else {
            repo?.refreshIfDateChanged()
        }
        wallpaper.reloadIfChanged()
        syncBlurredWallpaper()
        // Home is showing with no close to play (a new instance after a recreate, or a return already under way):
        // Launchii's live wallpaper follows Home's zoom rather than a parked one.
        if (!pendingReturnAnim && com.oneuiclone.home.ui.LiveWallpaper.drives) com.oneuiclone.home.ui.LiveWallpaper.setZoom(wallpaperZoom)
        val returningFromApp = unlockGate.onResume(pendingReturnAnim, now)
        if (!trampolineResume) playReturnAnimation()
        if (!returningFromApp) settleOnUnlock("resume")
        scheduleLayoutThumb()
    }

    // ---- unlock settle (0.262, design opinion 10) ----


    /**
     * Unlocked straight to Home: the wallpaper eases out from [UNLOCK_ZOOM] and Home's icons, widgets and search row
     * ripple in from the fingerprint sensor (nearest first), instead of Home just being there. Called on resume, on
     * becoming the top activity and when the keyguard goes, whichever finds Home in front first; not over a return,
     * edit mode, search or a folder, nor when unlocking into an app.
     *
     * Behind a PIN, Home resumes and becomes top as the keyguard starts going away, while it still reports locked, and
     * plays then, with the keyguard's exit. A screen saver ending resumes Home under the still-showing keyguard
     * without making it top, so locked + not top waits. (0.262 waited for "unlocked" and a 4 s window from the
     * wake, so it skipped whenever the lock screen was up a while; 0.274 missed screen savers, fixed in 0.276.)
     */
    /** Snaps any in-flight unlock settle back to its resting layout before a touch ripple, drag, or stop. */
    private fun cancelUnlockSettle() {
        if (unlockSettlingViews.isEmpty()) return
        root.removeCallbacks(unlockSettleDone)
        val views = unlockSettlingViews
        unlockSettlingViews = emptyList()
        for (v in views) {
            v.animate().cancel()
            v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f; v.translationY = 0f
            if (v !== homeSearch && v !== indicator && (!::updatePill.isInitialized || v !== updatePill)) {
                v.translationX = 0f
            }
        }
    }

    private fun settleOnUnlock(why: String) {
        // (a resume while [dreaming] is the screen saver ending: DREAMING_STOPPED comes ~0.7 s later)
        val interactive = activity.getSystemService(android.os.PowerManager::class.java).isInteractive
        val locked = activity.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (!unlockGate.consumeForSettle(interactive, locked, homeTopResumed, pendingReturnAnim, android.os.SystemClock.uptimeMillis())) return
        val style = prefs.unlockSettleStyle
        if (style == com.oneuiclone.home.settings.Prefs.SETTLE_OFF) return
        if (!::dp.isInitialized || pendingReturnAnim || edit.isActive || search != null || folders.isOpen || drag.isDragging ||
            state.state != StateController.State.HOME || state.isTransitioning) return
        cancelUnlockSettle()
        AnimLog.log("unlock settle ($why, $style)")
        zoomAnim?.cancel()
        val ox = dp.widthPx / 2f
        val oy = dp.heightPx * UNLOCK_SENSOR_Y
        val loc = IntArray(2)
        val views = homeSiblings() + listOfNotNull(indicator, homeSearch, if (::updatePill.isInitialized) updatePill else null)
        val settling = ArrayList<View>(views.size)
        var maxEndMs = 0L

        val far = kotlin.math.hypot(ox, oy).coerceAtLeast(1f)
        if (style == com.oneuiclone.home.settings.Prefs.SETTLE_BLOOM_RISE) {
            wallpaperZoom = UNLOCK_BLOOM_ZOOM
            wallpaper.setZoom(wallpaperZoom)
            animateWallpaperZoom(1f, UNLOCK_WALLPAPER_MS, Easing.CUBIC_OUT)
            val bloomSpring = Easing.spring(260f, 0.72f, UNLOCK_ICON_MS)
            val maxTx = dp.dp(34f)
            for (v in views) {
                if (v.visibility != View.VISIBLE || v.alpha < 0.99f || !v.isAttachedToWindow) continue
                settling += v
                v.getLocationOnScreen(loc)
                val cx = loc[0] + v.width / 2f
                val cy = loc[1] + v.height / 2f
                val dx = cx - ox
                val dy = cy - oy
                val delay = (kotlin.math.hypot(dx, dy) / far * UNLOCK_RIPPLE_MS).toLong()
                val isChrome = v === indicator || v === homeSearch || (::updatePill.isInitialized && v === updatePill)
                val isDock = v.parent === hotseat
                val wc = v as? com.oneuiclone.home.ui.WidgetContainer
                val isMultiCellWidget = wc != null && (wc.item.spanX > dp.unit || wc.item.spanY > dp.unit)
                v.animate().cancel()
                if (isMultiCellWidget && cy < dp.heightPx * 0.42f) {
                    // Act 2: upper multi-cell widgets glide calmly down on the top beat of the wave
                    v.alpha = 0f; v.scaleX = 0.93f; v.scaleY = 0.93f; v.translationX = 0f; v.translationY = -dp.dp(22f)
                    v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setStartDelay(delay).setDuration(UNLOCK_ICON_MS)
                        .setInterpolator(Easing.STANDARD).start()
                } else if (isMultiCellWidget) {
                    v.alpha = 0f; v.scaleX = 0.84f; v.scaleY = 0.84f; v.translationX = 0f; v.translationY = dp.dp(24f)
                    v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setStartDelay(delay).setDuration(UNLOCK_ICON_MS)
                        .setInterpolator(bloomSpring).start()
                } else if (isChrome) {
                    // homeSearch and updatePill use translationX for their horizontal slot: only lift on Y
                    v.alpha = 0f; v.scaleX = 0.88f; v.scaleY = 0.88f; v.translationY = dp.dp(14f)
                    v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setStartDelay(delay).setDuration(UNLOCK_ICON_MS)
                        .setInterpolator(bloomSpring).start()
                } else {
                    val hFrac = ((oy - cy) / (oy * 0.72f)).coerceIn(0f, 1f)
                    val startSc = if (isDock) 0.66f else Easing.lerp(0.56f, 0.50f, hFrac)
                    val startTy = dp.dp(if (isDock) 18f else Easing.lerp(24f, 38f, hFrac))
                    val startTx = (-dx * if (isDock) 0.08f else 0.125f).coerceIn(-maxTx, maxTx)
                    v.alpha = 0f; v.scaleX = startSc; v.scaleY = startSc; v.translationX = startTx; v.translationY = startTy
                    v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                        .setStartDelay(delay).setDuration(UNLOCK_ICON_MS)
                        .setInterpolator(bloomSpring).start()
                }
                maxEndMs = maxOf(maxEndMs, delay + UNLOCK_ICON_MS)
            }
        } else {
            wallpaperZoom = UNLOCK_ZOOM
            wallpaper.setZoom(wallpaperZoom)
            animateWallpaperZoom(1f, UNLOCK_WALLPAPER_MS, Easing.CUBIC_OUT)
            for (v in views) {
                if (v.visibility != View.VISIBLE || v.alpha < 0.99f || !v.isAttachedToWindow) continue
                settling += v
                v.getLocationOnScreen(loc)
                val d = kotlin.math.hypot(loc[0] + v.width / 2f - ox, loc[1] + v.height / 2f - oy)
                val delay = (d / far * UNLOCK_RIPPLE_MS).toLong()
                v.animate().cancel()
                v.alpha = 0f; v.scaleX = 0.86f; v.scaleY = 0.86f
                v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setStartDelay(delay).setDuration(UNLOCK_ICON_MS)
                    .setInterpolator(Easing.STANDARD).start()
                maxEndMs = maxOf(maxEndMs, delay + UNLOCK_ICON_MS)
            }
        }
        if (settling.isNotEmpty()) {
            unlockSettlingViews = settling
            root.postDelayed(unlockSettleDone, maxEndMs + 60L)
        }
    }

    /**
     * Blur wallpaper is baked into the system Home wallpaper (nothing blurs at runtime). If it was replaced from
     * elsewhere while blur is on, the new one gets the same treatment.
     */
    private fun syncBlurredWallpaper() =
        com.oneuiclone.home.ui.WallpaperBlur.apply(activity, prefs.homeBlurLevel, onlyIfReplaced = true) {
            if (it == com.oneuiclone.home.ui.WallpaperBlur.Result.DONE) wallpaper.reload()
        }

    /**
     * One UI doesn't scroll the wallpaper with pages. Without offsets the system shows the left edge of its
     * parallax crop, which our launcher-drawn copy (centred) wouldn't match.
     */
    private fun centerWallpaper() {
        val token = root.windowToken ?: return
        android.app.WallpaperManager.getInstance(activity).setWallpaperOffsets(token, 0.5f, 0.5f)
    }

    private fun settleWallpaper() {
        wallpaperZoom = 1f
        wallpaper.holdCopy = false
        wallpaper.setZoom(1f)
        wallpaper.copyAlpha = 1f
    }

    /**
     * Reverse of the open: home content scales back 0.85 → 1 and the wallpaper zooms out 1.3 → 1 while the app
     * window flies into its icon. Runs from the home intent (as soon as the system commits to going home), or from
     * onResume otherwise. The swipe itself showed the real, un-zoomed wallpaper, so the zoomed copy dissolves in
     * over the first 150 ms, eases out over 600 ms, then fades off the real wallpaper over 250 ms so any
     * difference between the two (crop, offset) dissolves instead of snapping.
     * @param landing the icon the window closes into (the reverse ripple's centre); by default the launched
     * app's, for returns without a gesture contract.
     */
    private fun playReturnAnimation(landing: CloseTarget? = lastLaunchedApp?.let { closeTargetFor(it.key.component, it.user) }
        ?: lastWidgetLaunch?.let { widgetTarget(it) }, shown: Boolean = false) {
        if (!pendingReturnAnim) return
        unlockGate.onReturnAnimation(android.os.SystemClock.uptimeMillis())
        // (not a Home-button close: Shell's default slide shows Home from its first frame, contract or not)
        if (homeCovered && !contractSeen && !buttonClose) {
            // No gesture contract on this phone (Redmi A5, Android Go): its close shows only the wallpaper and puts
            // Home back after it, 0.3–0.6 s after the window is gone, so a zoom started now was over before Home
            // showed (it popped in at rest). Home waits, out of sight, at the open scale and grows once it's back.
            if (!returnWaiting) {
                returnWaiting = true
                root.removeCallbacks(returnWaitCap)
                root.postDelayed(returnWaitCap, RETURN_WAIT_MS)
                AnimLog.log("return animation waits for Home to show")
            }
            return
        }
        pendingReturnAnim = false
        // once Home is back the system's close is over: a tap now needn't be held for it
        if (!shown && hiddenSinceOpen && !buttonClose) markClosing("return animation")
        AnimLog.log("return animation to ${(landing?.view as? com.oneuiclone.home.ui.WidgetContainer)?.let { "widget " + it.item.provider.packageName } ?: landing?.view?.contentDescription ?: "screen centre"}")
        // A Home-button close drops Home in under the system's slide (no zoom, no ripple); everything else zooms back.
        val drop = buttonClose && !folders.isOpen
        buttonClose = false
        // The folder is still open only if Home was never stopped (a translucent app); it un-zooms in place.
        if (drop) playButtonDrop()
        else animateContentScale(if (folders.isOpen) overlay else homeLayer, 1f, 450, Easing.APP_CLOSE_POSITION)
        // Recents may have left the real wallpaper at another offset: re-centre it now, while our copy covers it.
        centerWallpaper()
        if (com.oneuiclone.home.ui.LiveWallpaper.drives) {
            // Launchii's live wallpaper is the real one: parked at the open zoom while the app covered it, it zooms
            // back with Home (from wherever it is; a return from Recents without an app has nothing to undo).
            wallpaperZoom = com.oneuiclone.home.ui.LiveWallpaper.zoom
            AnimLog.log("live wallpaper close zoom from $wallpaperZoom")
            animateWallpaperZoom(1f, 600, Easing.CUBIC_OUT)
        } else if (!CLOSE_ZOOMS_WALLPAPER) {
            // Already at rest once Home was stopped; a translucent app leaves the open zoom up, which follows Home back.
            animateWallpaperZoom(1f, 450, Easing.APP_CLOSE_POSITION)
        } else if (wallpaper.available) {
            zoomAnim?.cancel()
            wallpaperZoom = wallpaperOpenZoom
            wallpaper.copyAlpha = 0f
            wallpaper.holdCopy = true
            wallpaper.setZoom(wallpaperZoom)
            zoomAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                // 600 ms zoom-out, then the copy fades off the real wallpaper (250 ms) rather than being cut
                duration = 850
                addUpdateListener {
                    val ms = it.animatedFraction * 850f
                    val z = (ms / 600f).coerceAtMost(1f)
                    wallpaperZoom = wallpaperOpenZoom + (1f - wallpaperOpenZoom) * Easing.CUBIC_OUT.getInterpolation(z)
                    wallpaper.setZoom(if (z >= 1f) 1f else wallpaperZoom)
                    wallpaper.copyAlpha = if (ms < 600f) (ms / 150f).coerceAtMost(1f) else 1f - ((ms - 600f) / 250f).coerceIn(0f, 1f)
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) = settleWallpaper()
                    override fun onAnimationCancel(animation: android.animation.Animator) = settleWallpaper()
                })
                start()
            }
        }
        // REVERSE ripple from the icon the app returns to, or the screen centre (AppCloseAnimationDelegate.itemTouchEvent)
        returnRipple?.let { root.removeCallbacks(it); returnRipple = null }
        if (!drop) {
            val r = Rect()
            if (landing != null) landing.boundsOnScreen(r) else r.set(0, 0, root.width, root.height)
            // Keep the landing slot still while the surrounding icons ripple.
            val anchor = landing?.view as? LargeFolderIconView
            returnRipple = Runnable {
                returnRipple = null
                val siblings = homeSiblings()
                ripple.pulse(if (anchor == null) siblings else siblings - anchor, r.exactCenterX(), r.exactCenterY())
            }
                .also { root.postDelayed(it, 120) }
        }
        lastLaunchedApp = null
    }

    // ---------------------------------------------------------------------------------------------
    // intents / back
    // ---------------------------------------------------------------------------------------------

    fun onNewIntent(intent: Intent, alreadyOnHome: Boolean) {
        dismissRewind()
        if (intent.getBooleanExtra(EXTRA_OPEN_WIDGETS, false)) {
            intent.removeExtra(EXTRA_OPEN_WIDGETS)
            // once Home is back in front (and anything the home intent closes has closed)
            root.postDelayed({ if (state.state == StateController.State.HOME && picker == null) onWidgetsButton() }, 450)
        }
        android.util.Log.i("OneUiHome", "onNewIntent extras=" + intent.extras?.keySet() + " onHome=" + alreadyOnHome)
        // a new Home (its process was killed behind the app) starts drawing from nothing: same empty first frame
        if (!alreadyOnHome && !drawnOnce) returningToHome("new instance")
        drawnOnce = true
        if (alreadyOnHome && (launchLeadIn != null || ((launchCard != null || effectContent != null) && launchSentAt != 0L))) {
            cancelOpen()
            return
        }
        if (!alreadyOnHome) {
            // Home asked for while an open is still in flight: an app tapped during a close and still held never
            // starts, and a card that hasn't been covered yet shrinks back into its icon with the close
            cancelLeadIn("home intent")
            cancelTrampolineFallback()
            launchSentAt = 0L
            launchTimingKey = null
            pendingLaunch?.let {
                AnimLog.log("home intent with a held launch: dropped")
                pendingLaunch = null
                root.removeCallbacks(launchFallback)
            }
            openArrival = null
            retractLaunchCard("home intent")
            endEffect(animate = true)
            markClosing("home intent")
            // Going home from an app opened in edit mode (Settings, wallpaper) lands on the plain Home screen.
            edit.exitNow()
        }
        val contract = GestureNavContract.fromIntent(intent)
        unlockGate.onNewIntent(alreadyOnHome, contract != null, awake(), android.os.SystemClock.uptimeMillis())
        if (contract != null) {
            android.util.Log.i("OneUiHome", "gesture contract for " + contract.componentName)
            if (!contractSeen) {
                contractSeen = true
                closeState.edit().putBoolean(KEY_CONTRACT_SEEN, true).apply()
            }
            playReturnAnimation(handleContract(contract))
        } else {
            // no contract: the Home button (or another home intent) over an app, which the system slides away
            if (!alreadyOnHome && stoppedSinceResume) {
                coverWallpaper()
                buttonClose = buttonNavigation()
                // Shell's default close isn't merged into: an app started during it fast-forwards the slide, then opens
                // with its own animation (DefaultTransitionHandler.mergeAnimation ends the running one). So a tap
                // mid-close starts at once instead of being held for the close to finish.
                if (buttonClose) { closingUntil = 0L; AnimLog.log("button close: taps start at once") }
            }
            playReturnAnimation()
        }
        popup?.dismiss()
        homeMenu?.dismiss()
        resizeFrame?.dismiss()
        drag.cancel()
        folders.cancelDetachedDrag()                 // an app dragged out of a folder: its panel and state go too
        quickOpen?.close(animate = alreadyOnHome)
        // A swipe up on the nav bar over search: the system's swipe-up gesture holds the window focus while it runs,
        // so anything but a quick flick arrives as not "already on Home". Home was still in front if no app stopped it.
        if (search?.isOpen == true && (alreadyOnHome || !stoppedSinceResume)) {
            AnimLog.log("home intent over search: back to Home")
            closeSearch(toHome = true)
        } else if (alreadyOnHome) {
            when {
                leftPage?.isOpen == true -> leftPage?.close(animate = true)
                edit.isActive -> edit.exit()
                folders.isOpen -> folders.close()
                state.state == StateController.State.APPS -> state.goTo(StateController.State.HOME)
                workspace.currentPage != 0 -> workspace.snapToPage(0)
            }
        } else if (leftPage?.isOpen == true) {
            leftPage?.close(animate = false)
        }
    }

    private var iconSurface: android.view.SurfaceView? = null
    private var contractTarget: CloseTarget? = null
    private var contractShadowAnim: ValueAnimator? = null
    /** When Home last went to the background: the start of the usage events that tell a split-screen close. */
    private var leftHomeAt = 0L

    /** Where a closing app lands: [view]'s icon (or slot [slot] of a large folder), or the widget it was opened from. */
    private inner class CloseTarget(val view: View, val slot: Int = -1) {
        private val widget get() = (view as? com.oneuiclone.home.ui.WidgetContainer)?.getChildAt(0)
        val isWidget get() = widget != null

        val source = (view as? IconView)?.let { IconSource(it, slot) }

        /** The landing rect in Home layer coordinates. */
        fun rect(): Rect {
            widget?.let { w -> return Rect(0, 0, w.width, w.height).also { homeLayer.offsetDescendantRectToMyCoords(w, it) } }
            val icon = view as IconView
            val r = source?.part() ?: Rect(0, 0, icon.iconSizePx(), icon.iconHeightPx())
            r.offset(icon.iconLeft(), icon.iconTop())
            homeLayer.offsetDescendantRectToMyCoords(icon, r)
            return r
        }

        fun boundsOnScreen(out: Rect) {
            val w = widget ?: return (view as IconView).iconBoundsOnScreen(out, source?.part())
            val loc = IntArray(2); w.getLocationOnScreen(loc)
            out.set(loc[0], loc[1], loc[0] + (w.width * homeLayer.scaleX).toInt(), loc[1] + (w.height * homeLayer.scaleY).toInt())
        }

        /** The landing rect in the window, with Home at rest (it may still be at the open scale). */
        fun rectAtRest(): Rect = rect().also { r ->
            val loc = IntArray(2); root.getLocationInWindow(loc)
            r.offset(loc[0] + homeLayer.left, loc[1] + homeLayer.top)
        }

        /** What an icon's landing surface shows, drawn to fill it. */
        fun snapshot(): ((android.graphics.Canvas) -> Unit)? {
            val wholeFolder = view is FolderIconView && slot < 0
            val bmp = if (wholeFolder) (view as FolderIconView).renderIcon(rectAtRest())
                else source?.displayedIcon() ?: return null
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            if (wholeFolder) return { c -> c.drawBitmap(bmp, null, Rect(0, 0, c.width, c.height), paint) }
            val shaped = com.oneuiclone.home.icons.ShapedIcon()          // the Pixel 10's white corners (0.181)
            return { c -> shaped.draw(c, bmp, Rect(0, 0, c.width, c.height), paint) }
        }

        fun setHidden(hidden: Boolean) { source?.setHidden(hidden) }
    }

    /** The widget [launch] came from, if it's on the current page. */
    private fun widgetTarget(launch: WidgetLaunch): CloseTarget? {
        val page = workspace.pageAt(workspace.currentPage) as? ViewGroup ?: return null
        for (i in 0 until page.childCount) {
            val c = page.getChildAt(i) as? com.oneuiclone.home.ui.WidgetContainer ?: continue
            if (c.item.appWidgetId == launch.appWidgetId) return CloseTarget(c)
        }
        return null
    }

    /**
     * Launcher3's getFirstMatchForAppClose: the app's own icon on the current page or the dock, otherwise the
     * folder there that holds it (for a large folder, the slot showing it, or the stack). Matched by package, as
     * the system can report the task's real activity rather than the launcher alias (Google Calendar). An app opened
     * from a widget goes back into that widget first, like Launcher3's launch-cookie match.
     */
    private fun closeTargetFor(component: android.content.ComponentName, user: android.os.UserHandle): CloseTarget? {
        lastWidgetLaunch?.takeIf { component.packageName in it.packages && !folders.isOpen }?.let { w ->
            widgetTarget(w)?.let { return it }
        }
        val m = model ?: return null
        val r = repo ?: return null
        val serial = r.serialOf(user)
        val apps = m.items.filterIsInstance<HomeItem.App>()
            .filter { it.key.userSerial == serial && it.key.component.packageName == component.packageName }
            .sortedByDescending { it.key.component == component }
        fun onScreen(it: HomeItem) =
            it.container == Container.HOTSEAT || (it.container == Container.WORKSPACE && it.screen == workspace.currentPage)
        fun folderTarget(a: HomeItem.App): CloseTarget? {
            if (a.container != Container.FOLDER) return null
            val folder = m.items.firstOrNull { it is HomeItem.Folder && it.id == a.folderId && onScreen(it) } ?: return null
            val view = findView(folder) ?: return null
            if (view !is LargeFolderIconView) return CloseTarget(view)
            val slot = view.slotForKey(a.key)
            return if (slot >= 0) CloseTarget(view, slot) else null
        }
        // A direct tap in a large folder wins over duplicates in the dock or elsewhere on this page.
        if (!folders.isOpen) lastFolderLaunch?.let { origin ->
            apps.firstOrNull { it.folderId == origin.folderId && it.key == origin.key }
                ?.let { folderTarget(it) }?.let { return it }
        }
        apps.firstOrNull { onScreen(it) }?.let { return CloseTarget(findView(it) ?: return null) }
        if (folders.isOpen) return null
        return apps.firstNotNullOfOrNull { folderTarget(it) }
    }

    /**
     * Launcher3's FloatingSurfaceView: the icon is hidden and drawn into a surface that the recents process
     * moves along with the closing window, so the icon never blinks out between the window landing and the
     * finish callback. Returns the icon the window closes into, if any.
     */
    private fun handleContract(c: GestureNavContract): CloseTarget? {
        AnimLog.log("gesture contract for ${c.componentName.packageName}")
        // A split pair closes as two windows, and Quickstep moves our one landing surface with each of them every
        // frame (only the last one is retargeted, so the other heads for its default spot above the dock): the icon
        // flickered between its slot and the middle of the screen. Launcher3 gives up its floating icon for split
        // closes too, so leave the contract unanswered: both windows go to the default spot, the icon stays shown.
        val t0 = android.os.SystemClock.uptimeMillis()
        val front = usage.frontApps(leftHomeAt - 1000)
        if (front != null && front.size >= 2 && c.componentName.packageName in front) {
            AnimLog.log("split screen ($front, ${android.os.SystemClock.uptimeMillis() - t0} ms): no landing icon")
            return null
        }
        layOutNow()
        val target = closeTargetFor(c.componentName, c.user) ?: return null
        android.util.Log.i("OneUiHome", "contract target found: " + target.view + " slot " + target.slot)
        AnimLog.log("close target: " + ((target.view as? com.oneuiclone.home.ui.WidgetContainer)?.let { "widget ${it.item.provider.packageName}" }
            ?: target.view.contentDescription))
        val rect = target.rect()
        AnimLog.log("close rect $rect")
        if (target.isWidget) {
            // The system lands the window as a square (icon-shaped) whatever the rect, fading it out on the way, so
            // a wide target overflowed the widget and a snapshot stretched to the window's rect snapped back to the
            // widget's shape at the end. The window goes into a square at the widget's centre instead, over the
            // real widget, which stays visible: no surface, nothing hidden, nothing to swap.
            val side = minOf(rect.width(), rect.height())
            val sq = Rect(rect.centerX() - side / 2, rect.centerY() - side / 2, rect.centerX() + side / 2, rect.centerY() + side / 2)
            finishContract()
            c.sendEndPosition(RectF(sq), null) { AnimLog.log("gesture contract finished") }
            return target
        }
        val draw = target.snapshot() ?: return null
        val pos = RectF(rect)
        finishContract()
        contractTarget = target
        // position first, surface as soon as it exists (the recents process takes the latest message)
        c.sendEndPosition(pos, null) { finishContract() }
        // A slow phone has no time for the surface: its own buffer and draw held Home's content back by 150–200 ms
        // on the emulator, past the end of the close. The window lands on the real icon, which stays shown.
        if (lightReturns()) {
            AnimLog.log("slow returns: no landing surface")
            return target
        }
        addLandingSurface(c, target, rect, pos, draw)
        return target
    }

    private fun addLandingSurface(c: GestureNavContract, target: CloseTarget, rect: Rect, pos: RectF,
                                  draw: (android.graphics.Canvas) -> Unit) {
        target.setHidden(true)
        contractShadowAnim?.cancel()
        contractShadowAnim = null
        val shadowView = (target.view as? IconView)?.takeIf { it.outerShadow() != null }
        if (shadowView != null) {
            shadowView.hiddenShadowAlpha = 0f
            contractShadowAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                startDelay = 130L
                duration = 120L
                interpolator = Easing.CUBIC_OUT
                addUpdateListener { shadowView.hiddenShadowAlpha = it.animatedValue as Float }
                start()
            }
        }
        val sv = android.view.SurfaceView(activity)
        sv.setZOrderOnTop(true)
        sv.holder.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        sv.holder.addCallback(object : android.view.SurfaceHolder.Callback {
            override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                drawIconSurface(holder, draw)
                if (iconSurface === sv) c.sendEndPosition(pos, sv.surfaceControl) {
                    android.util.Log.i("OneUiHome", "contract finished")
                    AnimLog.log("gesture contract finished")
                    finishContract()
                }
            }
            override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) = drawIconSurface(holder, draw)
            override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {}
        })
        overlay.addView(sv, FrameLayout.LayoutParams(rect.width(), rect.height()).apply { leftMargin = rect.left; topMargin = rect.top })
        iconSurface = sv
        root.postDelayed({ if (iconSurface === sv) finishContract() }, 2000)
    }

    /**
     * A stopped activity gets no layout passes, so icons rebound while an app was open (a package update reloading
     * the apps) are still 0×0 at 0,0 when the contract arrives, and the window flew into the top-left corner before
     * snapping to the real icon. Lay out now so the landing rect is real.
     */
    private fun layOutNow() {
        if (!root.isLayoutRequested || root.width == 0) return
        AnimLog.log("layout pending at contract: laying out now")
        root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY))
        root.layout(root.left, root.top, root.right, root.bottom)
    }

    private fun drawIconSurface(holder: android.view.SurfaceHolder, draw: (android.graphics.Canvas) -> Unit) {
        val canvas = try { holder.lockHardwareCanvas() } catch (_: Exception) { null } ?: return
        canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
        draw(canvas)
        holder.unlockCanvasAndPost(canvas)
    }

    /** The window has landed: show the real icon, then drop the surface on the next frame (no gap). */
    private fun finishContract() {
        contractShadowAnim?.cancel()
        contractShadowAnim = null
        (contractTarget?.view as? IconView)?.hiddenShadowAlpha = 0f
        contractTarget?.setHidden(false)
        contractTarget = null
        val sv = iconSurface ?: return
        iconSurface = null
        root.postOnAnimation { overlay.removeView(sv) }
    }

    /** Icon or widget view of a Home screen item. */
    private fun findItemView(item: HomeItem): View? {
        if (item.container != Container.WORKSPACE) return findView(item)
        val page = workspace.pageAt(item.screen) as? CellLayout ?: return null
        for (i in 0 until page.childCount) {
            val c = page.getChildAt(i)
            if ((c as? IconView)?.item?.id == item.id || (c as? com.oneuiclone.home.ui.WidgetContainer)?.item?.id == item.id) return c
        }
        return null
    }

    fun findView(item: HomeItem): IconView? {
        val parent = if (item.container == Container.HOTSEAT) hotseat else workspace.pageAt(item.screen) as? CellLayout ?: return null
        for (i in 0 until parent.childCount) {
            val v = parent.getChildAt(i) as? IconView ?: continue
            if (v.item?.id == item.id) return v
        }
        return null
    }


    // ---------------------------------------------------------------------------------------------
    // Layouts (0.352): up to four Homes, the 2×2 and 1×1 Layouts widgets, and Edit › Layout's options sheet
    // ---------------------------------------------------------------------------------------------

    private val layoutsGridProvider by lazy { com.oneuiclone.home.widgets.LayoutsWidget.gridProvider(activity) }
    private val layoutSwitchProvider by lazy { com.oneuiclone.home.widgets.LayoutsWidget.switchProvider(activity) }
    private var layoutPanel: com.oneuiclone.home.ui.LayoutSwitchPanel? = null
    private var layoutSheet: com.oneuiclone.home.ui.LayoutOptionsSheet? = null
    /** Home is being swapped ([replaceHome]): a picture of the old one is leaving while the new one comes in. */
    private var layoutSwitching = false
    private var homeSwapAnim: ValueAnimator? = null
    private var homeSwapGen = 0
    private var homeGhost: View? = null
    /** Icons are being drawn again at a new size (a grid change): the next bind with them is the one to wait for. */
    private var iconsPending = false
    /** Run once the next bind is done (a new layout's icons can be drawn off the main thread first). */
    private var afterBind: (() -> Unit)? = null

    /** The layout [id]'s Home in place of the model, if it isn't already (switched here, or in Settings). */
    private fun loadLayout(r: AppRepository, id: Int) {
        if (model?.layoutId == id) return
        WorkspaceModel.flush()
        model = WorkspaceModel(activity, r, id).also { m ->
            if (!m.load() && id != 0) m.startEmpty()
            if (m.ready && r.apps.isNotEmpty()) m.prune()
        }
    }

    /** Fits the items to the layout's grid: halves on or off, the dock hidden or back (WorkspaceModel.adapt). */
    private fun adaptModel(m: WorkspaceModel) {
        if (m.ready) m.adapt(dp.unit, dp.dockHidden, dp.homeCols, dp.homeRows)
    }

    /** The 2×2: a tile per layout; a tap switches Home, a free slot makes a new layout. */
    private fun layoutTilesView(style: WidgetStyles.BuiltIn): View = com.oneuiclone.home.widgets.LayoutsWidget.TilesView(
        activity, style.colors.plate, style.colors.ink).apply {
        if (style.glass) glass = widgetGlass
        onPress = { ev, down ->
            if (down) { cancelUnlockSettle(); schedulePressRipple({ homeSiblings() }, ev.rawX, ev.rawY) }
            else cancelPressRipple(settle = ev.actionMasked == MotionEvent.ACTION_CANCEL)
        }
        onTapHaptic = { if (prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
        onPick = { l -> if (l == null) { openLayoutSettings(newLayout = true); true } else switchLayout(l.id, haptic = false) }
    }

    /** The 1×1: the layout in use's symbol on a frosted plate (no name, like Split); a tap lists the layouts. */
    private fun layoutSwitchView(): IconView {
        val active = com.oneuiclone.home.model.Layouts.active(activity)
        return IconView(activity, dp).apply {
            containerShape = true
            label = active.name
            contentDescription = "Space: ${active.name}"
            showLabel = false
            isLongClickable = false
            val v = this
            setOnClickListener { showLayoutPanel(v) }
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { cancelUnlockSettle(); schedulePressRipple({ homeSiblings() }, ev.rawX, ev.rawY) }
                    MotionEvent.ACTION_CANCEL -> cancelPressRipple(settle = true)
                    MotionEvent.ACTION_UP -> cancelPressRipple(settle = false)
                }
                false
            }
        }
    }

    private fun loadThumb(id: Int): android.graphics.Bitmap? =
        com.oneuiclone.home.model.Layouts.cachedThumb(activity, id)

    /** A preview deck from the Home pill, or the existing list from a 1×1 widget. */
    private fun showLayoutPanel(src: View) {
        if (layoutPanel != null || layoutSheet != null || layoutSwitching || edit.isActive || folders.isOpen || drag.isDragging ||
            search != null || quickOpen != null || popup != null || state.state != StateController.State.HOME) return
        val L = com.oneuiclone.home.model.Layouts
        val r = Rect()
        if (src is IconView) src.iconBoundsOnScreen(r) else src.getGlobalVisibleRect(r)
        if (src === homeSearch) r.inset(0, homeSearch.plateInset)
        val list = L.list(activity, includeLiveIcons = false)
        val active = L.activeId(activity)
        val inks = com.oneuiclone.home.ui.SpaceInk.of(activity, list, active)
        val entries = list.mapIndexed { i, l ->
            com.oneuiclone.home.ui.LayoutSwitchPanel.Entry(l.id, l.name, L.describe(activity, l.id), L.accentAt(i), l.symbol, loadThumb(l.id), l.id == active, inks[i])
        }
        lateinit var p: com.oneuiclone.home.ui.LayoutSwitchPanel
        p = com.oneuiclone.home.ui.LayoutSwitchPanel(activity, dp, iconFactory.isNight(), r, entries, list.size < L.MAX,
            searchBounds = if (src === homeSearch) homeSearch.searchBounds() else null,
            onSearch = { openSearch(fromHome = true) },
            onIcons = { onIconsButton() },
            onPick = { id -> switchLayout(id) },
            onEdit = { openLayoutSettings(newLayout = false) },
            onNew = { openLayoutSettings(newLayout = true) },
            onHome = { t ->
                if (!layoutSwitching) { centrePivot(homeLayer); val s = 1f - 0.025f * t; homeLayer.scaleX = s; homeLayer.scaleY = s }
            },
            onDismissed = {
                overlay.removeView(p)
                if (layoutPanel === p) layoutPanel = null
                if (src === homeSearch) homeSearch.showExpanded(false)
            },
            backdrop = { rect, done -> snapshotBehind(rect, done) })
        overlay.addView(p, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        layoutPanel = p
        if (src === homeSearch) homeSearch.showExpanded(true)
        p.post { if (layoutPanel === p) p.open() }
    }

    private fun openLayoutSettings(newLayout: Boolean) {
        open("Spaces", null, "Can't open settings") {
            activity.startActivity(com.oneuiclone.home.settings.SettingsSectionActivity.intent(activity, com.oneuiclone.home.settings.SettingsSectionActivity.LAYOUT)
                .putExtra(com.oneuiclone.home.settings.SettingsSectionActivity.EXTRA_NEW_LAYOUT, newLayout)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK), it)
        }
    }

    /**
     * Home becomes layout [id]: the one leaving slides away like a card in a deck (towards the left when the new one
     * comes later in the list) as the new one comes in from the other side, settling in place; the wallpaper stays.
     */
    fun switchLayout(id: Int, haptic: Boolean = true): Boolean {
        val m = model ?: return false
        if (repo == null || layoutSwitching || id == m.layoutId || state.state != StateController.State.HOME) return false
        val L = com.oneuiclone.home.model.Layouts
        val list = L.list(activity, includeLiveIcons = false)
        val from = list.indexOfFirst { it.id == m.layoutId }
        val to = list.indexOfFirst { it.id == id }
        if (to < 0) return false
        // Retain the leaving Space's Home icons before Layouts.switchTo swaps static icon prefs, so rapid switches
        // back to this Space always hit the memory cache even before idle prep has run.
        repo?.let { r -> r.retainHomeKeys(r.currentSpec(), homeAppKeys()) }
        // Avoid synchronous PixelCopy + WallpaperManager IPC at switch time when the leaving Space already has a thumb.
        if (!L.thumbFile(activity, m.layoutId).exists()) captureLayoutThumb(force = true)
        // a space with another wallpaper (0.362): start the wallpaper + glass crossfade on frame 0 of playHomeSwap
        // (AFTER replaceHome records the outgoing Space's ghost picture, so the outgoing Space never flashes the new glass).
        val toOwner = list[to].wallpaperOwner
        val fromOwner = list.getOrNull(from)?.wallpaperOwner ?: ""
        val H = com.oneuiclone.home.ui.WallpaperHistory
        val wallChanges = toOwner != fromOwner && H.wouldChange(activity, toOwner)
        val warm = if (wallChanges) H.warmForOwner(activity, toOwner, prefs.homeBlurLevel, root.width, root.height) else null
        val canFastWall = warm != null && warm.liveHardware != null && !warm.liveHardware.isRecycled &&
            com.oneuiclone.home.ui.LiveWallpaper.drives
        if (canFastWall) {
            pendingSpaceColors = warm!!.colors
            H.markShownNow(activity, warm.entry.hash)
        } else if (wallChanges) {
            pendingSpaceColors = null
        }
        val blurLevel = prefs.homeBlurLevel
        val onSwapStart: (() -> Unit)? = if (!wallChanges) null else {
            {
                com.oneuiclone.home.ui.LiveWallpaper.setNextCrossfadeStyle(
                    com.oneuiclone.home.ui.LiveWallpaper.SPACE_CROSSFADE_MS, standardCurve = true
                )
                widgetGlass.armFade()
                if (canFastWall && warm != null && warm.liveHardware != null &&
                    com.oneuiclone.home.ui.LiveWallpaper.crossfadeTo(
                        warm.liveHardware, warm.lockHardware, warm.colors,
                        durationMs = com.oneuiclone.home.ui.LiveWallpaper.SPACE_CROSSFADE_MS, standardCurve = true
                    )
                ) {
                    widgetGlass.publishPrepared(warm.glassStandard, warm.glassScale, warm.glassCrystal, warm.crystalScale)
                    wallpaper.applyPrepared(warm.small, warm.homeFile)
                    H.applyOwner(activity, toOwner, blurLevel, skipLiveReload = true)
                } else {
                    H.applyOwner(activity, toOwner, blurLevel)
                }
            }
        }
        if (!L.switchTo(activity, id, applyWallpaper = false)) return false
        if (haptic && prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        replaceHome(if (to >= from) 1 else -1, onSwapStart) { pendingInitialPage = 0; setupProfile(root.width, root.height) }
        return true
    }

    /** A view that draws a recorded [android.graphics.Picture] (Home as it was, while the new one comes in). */
    private class PictureView(context: android.content.Context, private val pic: android.graphics.Picture) : View(context) {
        init {
            // Rasterize the recorded Picture once into a GPU texture so every swap frame is a single textured quad.
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }
        override fun onDraw(canvas: android.graphics.Canvas) { canvas.drawPicture(pic) }
    }

    /**
     * Swaps what Home shows ([rebuild]) under a picture of it as it was, then plays the change: [dir] ±1 is a layout
     * switch (see [switchLayout]); 0 crossfades in place (an option changed under the options sheet).
     */
    private fun replaceHome(dir: Int, onSwapStart: (() -> Unit)? = null, rebuild: () -> Unit) {
        homeSwapAnim?.end()
        homeGhost?.let { root.removeView(it) }; homeGhost = null      // one whose swap never got to play
        val gen = ++homeSwapGen
        layoutSwitching = true
        undoPill?.hide(now = true)                       // its item belongs to the Home that's going
        popup?.dismiss(); resizeFrame?.dismiss()
        if (folders.isOpen) folders.closeNow()
        if (edit.isActive) edit.exitNow()
        val v = homeLayer
        val w = v.width; val h = v.height
        val sx = v.scaleX; val sy = v.scaleY
        val pic = if (w > 0 && h > 0) try {
            v.scaleX = 1f; v.scaleY = 1f
            android.graphics.Picture().also { p -> v.draw(p.beginRecording(w, h)); p.endRecording() }
        } catch (e: Exception) { null } finally { v.scaleX = sx; v.scaleY = sy } else null
        val ghost = pic?.let { PictureView(activity, it) }?.also { g ->
            root.addView(g, root.indexOfChild(homeLayer) + 1, FrameLayout.LayoutParams(w, h))
            g.pivotX = v.pivotX; g.pivotY = v.pivotY; g.scaleX = sx; g.scaleY = sy
            val r = dp.cornerRadius / sx.coerceAtLeast(0.3f)
            g.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, view.width, view.height, r)
            }
            g.clipToOutline = true
            homeGhost = g
        }
        rebuild()
        // the new Home waits out of sight until it's bound (a new icon size is drawn off the main thread first)
        v.alpha = 0f
        var started = false
        val go = Runnable {
            if (started || gen != homeSwapGen) return@Runnable
            started = true
            afterBind = null
            playHomeSwap(ghost, dir, gen, onSwapStart)
        }
        if (bound && !iconsPending) root.post(go) else afterBind = { root.post(go) }
        root.postDelayed(go, 700)                           // never longer than this
    }

    private fun playHomeSwap(ghost: View?, dir: Int, gen: Int, onSwapStart: (() -> Unit)? = null) {
        val v = homeLayer
        val w = v.width.toFloat()
        val inPlace = dir == 0
        if (!inPlace) { centrePivot(v); v.scaleX = 0.94f; v.scaleY = 0.94f; v.translationX = dir * w * 0.16f }
        v.alpha = 0f
        val g0 = ghost?.scaleX ?: 1f
        // Launch wallpaper + glass crossfade on exact frame 0 of the slide so every layer moves in lockstep.
        onSwapStart?.invoke()
        // Keep homeLayer on LAYER_TYPE_NONE so glass children update/crossfade directly without full-screen FBO churn
        // (PictureView ghost stays hardware-cached as a single GPU texture).
        var done = false
        val finish = {
            if (!done) {
                done = true
                ghost?.let { root.removeView(it); if (homeGhost === it) homeGhost = null }
                if (!inPlace) { v.translationX = 0f; v.scaleX = 1f; v.scaleY = 1f }
                v.alpha = 1f
                if (gen == homeSwapGen) { layoutSwitching = false; homeSwapAnim = null }
                applyTextMode()
                scheduleLayoutThumb()
                scheduleSpacesPrep(1200L)
                // After the swap settles, kick off any deferred background icon reload (never rebuild Apps on Home).
                root.removeCallbacks(settlePostSwapRun)
                root.postDelayed(settlePostSwapRun, 350L)
            }
        }
        homeSwapAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (inPlace) 240 else com.oneuiclone.home.ui.LiveWallpaper.SPACE_CROSSFADE_MS
            interpolator = Easing.LINEAR
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                if (inPlace) {
                    val e = Easing.STANDARD.getInterpolation(t)
                    v.alpha = e
                    ghost?.alpha = 1f - e
                } else {
                    // Two-beat spatial handoff: outgoing clears briskly (0..36%) so incoming glides cleanly into view
                    // (12..100%) without a muddy double-exposure of both grids stacked at 50% opacity.
                    val exitT = (t / 0.36f).coerceIn(0f, 1f)
                    val exitMove = Easing.STANDARD.getInterpolation(exitT)
                    ghost?.let { g ->
                        g.alpha = 1f - exitT * exitT
                        val s = g0 * (1f - 0.065f * exitMove)
                        g.scaleX = s; g.scaleY = s
                        g.translationX = -dir * w * 0.14f * exitMove
                    }
                    val inMoveT = ((t - 0.12f) / 0.88f).coerceIn(0f, 1f)
                    val inMove = Easing.SINE_OUT_90.getInterpolation(inMoveT)
                    val inAlphaT = ((t - 0.16f) / 0.42f).coerceIn(0f, 1f)
                    v.alpha = Easing.SINE_OUT_70.getInterpolation(inAlphaT)
                    val s = 0.94f + 0.06f * inMove
                    v.scaleX = s; v.scaleY = s
                    v.translationX = dir * w * 0.16f * (1f - inMove)
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) = finish()
                override fun onAnimationCancel(a: android.animation.Animator) = finish()
            })
            start()
        }
    }

    // ---- Edit › Layout: the options sheet (mockup 5E) ----

    private var sheetScale = 1f
    private var sheetPivotY = 0f
    /** A thin light edge round Home while it's fitted above the sheet, so it reads as a preview (mockup 5E). */
    private var sheetFrame: View? = null

    private inner class SheetFrame : View(activity) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; color = 0xD9FFFFFF.toInt(); strokeWidth = dp.dp(1.6f)
            setShadowLayer(dp.dp(10f), 0f, dp.dp(2f), 0x40000000)
        }
        override fun onDraw(canvas: android.graphics.Canvas) {
            val v = homeLayer
            val s = v.scaleX
            if (s >= 0.999f) return
            val l = v.pivotX * (1 - s); val t = v.pivotY * (1 - s)
            val r = dp.dp(28f)
            canvas.drawRoundRect(l, t, l + v.width * s, t + v.height * s, r, r, p)
        }
    }

    private var rewind: com.oneuiclone.home.ui.RewindPanel? = null

    private fun dismissRewind() {
        val panel = rewind ?: return
        overlay.removeView(panel)
        rewind = null
        applyTextMode()
    }

    private fun openRewind() {
        val m = model ?: return
        val r = repo ?: return
        if (!m.ready || rewind != null || widgets.pending != null || seeding) return
        if (prefs.lockLayout) {
            Toast.makeText(activity, "Unlock the Home screen layout to rewind", Toast.LENGTH_SHORT).show()
            return
        }
        val page = workspace.currentPage.coerceIn(0, m.pageCount - 1)
        edit.exit()
        undoPill?.hide(now = true)
        val panel = com.oneuiclone.home.ui.RewindPanel(activity, dp, r, widgets, wallpaper, m, page,
            iconFactory.isNight(), ::dismissRewind) { plan, before, label ->
            dismissRewind()
            restoreSelection(m, plan, before, label)
        }
        rewind = panel
        setLightBars(false)
        overlay.addView(panel, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(180).start()
    }

    /** Widget ids are revoked on deletion. Bind new ones before committing any of the selected items. */
    private fun restoreSelection(m: WorkspaceModel, plan: com.oneuiclone.home.model.Rewind.Draft,
                                 before: com.oneuiclone.home.model.RewindLayout, label: String) {
        val newlyBound = mutableListOf<Int>()
        val grid = dp
        fun stillHere() = !activity.isDestroyed && !activity.isFinishing && m === model &&
            m.layoutId == com.oneuiclone.home.model.Layouts.activeId(activity) && !prefs.lockLayout &&
            grid.unit == dp.unit && grid.homeCols == dp.homeCols && grid.homeRows == dp.homeRows && grid.dockHidden == dp.dockHidden
        fun abort(reason: String) {
            newlyBound.forEach { widgets.delete(it) }
            Toast.makeText(activity, reason, Toast.LENGTH_SHORT).show()
        }
        fun commit() {
            val result = plan.finish()
            val previousIds = before.items.mapTo(hashSetOf()) { it.id }
            val added = result.items.filterIsInstance<HomeItem.App>().filter { it.id !in previousIds }
            if (added.any { repo?.get(it.key) == null }) return abort("An app is unavailable. Home is unchanged.")
            m.applyRewind(result)
            val restored = plan.restored.first()
            val focus = if (restored is HomeItem.App && restored.container == Container.FOLDER)
                m.items.firstOrNull { it.id == restored.folderId } ?: restored else restored
            if (focus.container == Container.WORKSPACE) pendingInitialPage = focus.screen
            bindWorkspace()
            scheduleLayoutThumb()
            val after = m.currentLayout()
            findItemView(focus)?.let { v ->
                val glow = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp.dp(22f)
                    setStroke(dp.dpi(2f), 0xffdaffb3.toInt())
                    setColor(0x20daffb3)
                }
                v.doOnLayout {
                    val inset = dp.dpi(3f)
                    glow.setBounds(inset, inset, v.width - inset, v.height - inset)
                    v.overlay.add(glow)
                    ValueAnimator.ofInt(255, 0).apply {
                        startDelay = 1000; duration = 450
                        addUpdateListener { glow.alpha = it.animatedValue as Int }
                        addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: android.animation.Animator) { v.overlay.remove(glow) }
                        })
                        start()
                    }
                }
            }
            showUndo("$label restored") {
                if (stillHere() && m.currentLayout() == after && !drag.isDragging) {
                    m.applyRewind(before)
                    newlyBound.forEach { widgets.delete(it) }
                    bindWorkspace()
                    scheduleLayoutThumb()
                } else Toast.makeText(activity, "Home changed. Open Rewind to review.", Toast.LENGTH_SHORT).show()
            }
        }
        fun bind(index: Int) {
            if (!stillHere() || m.currentLayout() != before || widgets.pending != null)
                return abort("Home changed. Open Rewind again.")
            val target = plan.widgets.getOrNull(index) ?: return commit()
            val info = widgets.savedProvider(target)
                ?: return abort("Widget unavailable. Home is unchanged.")
            widgets.add(info, onCancel = { abort("Restore canceled. Home is unchanged.") }) { id, _ ->
                target.appWidgetId = id
                newlyBound += id
                bind(index + 1)
            }
        }
        bind(0)
    }

    private fun onLayoutButton() {
        if (layoutSheet != null) return
        edit.exit()
        root.postDelayed({ showLayoutSheet() }, 140)
    }

    private fun showLayoutSheet() {
        if (layoutSheet != null || edit.isActive || state.state != StateController.State.HOME) return
        val L = com.oneuiclone.home.model.Layouts
        val active = L.active(activity)
        val index = L.list(activity).indexOfFirst { it.id == active.id }
        lateinit var sh: com.oneuiclone.home.ui.LayoutOptionsSheet
        sh = com.oneuiclone.home.ui.LayoutOptionsSheet(activity, dp, iconFactory.isNight(), active.name, L.accentAt(index),
            com.oneuiclone.home.ui.LayoutOptionsSheet.Options(prefs.homeCols, prefs.homeRows, prefs.hideDock, prefs.hideSearchRow, prefs.gridHalves),
            onChange = { o -> applyLayoutOptions(o) },
            onProgress = { t -> sheetHome(t) },
            onClosed = {
                overlay.removeView(sh)
                if (layoutSheet === sh) layoutSheet = null
                sheetHome(0f)
                sheetFrame?.let { overlay.removeView(it) }; sheetFrame = null
                scheduleLayoutThumb()
            })
        sheetFrame?.let { overlay.removeView(it) }
        sheetFrame = SheetFrame().also { overlay.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); it.alpha = 0f }
        overlay.addView(sh, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        layoutSheet = sh
        // Home fits in the room above the sheet, its top just under the status bar
        val top = insets.top + dp.dp(10f)
        val avail = root.height - sh.sheetHeight() - top - dp.dp(14f)
        sheetScale = (avail / root.height).coerceIn(0.3f, 0.95f)
        sheetPivotY = top / (1f - sheetScale)
        val r = dp.dp(28f) / sheetScale
        homeLayer.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, view.width, view.height, r)
        }
        sh.post { sh.open() }
    }

    /** Home stepping back into the room above the sheet: 0 at rest, 1 fitted above it (with rounded corners). */
    private fun sheetHome(t: Float) {
        val v = homeLayer
        if (t <= 0.001f) {
            v.clipToOutline = false
            v.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            v.scaleX = 1f; v.scaleY = 1f
            centrePivot(v)
            sheetFrame?.alpha = 0f
            return
        }
        v.clipToOutline = true
        v.pivotX = v.width / 2f; v.pivotY = sheetPivotY
        val s = 1f - (1f - sheetScale) * t
        v.scaleX = s; v.scaleY = s
        sheetFrame?.let { it.alpha = t.coerceIn(0f, 1f); it.invalidate() }
    }

    /** An option changed in the sheet: the layout in use takes it, and Home is rebuilt under the sheet with a crossfade. */
    private fun applyLayoutOptions(o: com.oneuiclone.home.ui.LayoutOptionsSheet.Options) {
        val L = com.oneuiclone.home.model.Layouts
        L.update(activity, L.activeId(activity)) {
            it.cols = o.cols; it.rows = o.rows; it.hideDock = o.hideDock; it.hideSearch = o.hideSearch; it.halves = o.halves
        }
        val page = workspace.currentPage
        replaceHome(0) { pendingInitialPage = page; setupProfile(root.width, root.height) }
    }

    // ---- the layout's picture (Settings › Layout's deck, the 1×1's list) ----

    private val layoutThumbTask = Runnable { captureLayoutThumb() }

    private fun scheduleLayoutThumb() {
        root.removeCallbacks(layoutThumbTask)
        root.postDelayed(layoutThumbTask, 1500)
    }

    /**
     * Home's first page as it shows now, wallpaper included, saved small for the layout in use. Only when Home is
     * at rest on page 1 with nothing over it ([force]: right before a switch, from whatever page it's on).
     */
    private fun captureLayoutThumb(force: Boolean = false) {
        val m = model ?: return
        if (!bound || root.width == 0) return
        val busy = !homeResumed || state.state != StateController.State.HOME || state.isTransitioning || edit.isActive ||
            folders.isOpen || popup != null || search != null || quickOpen != null || layoutPanel != null || layoutSheet != null ||
            drag.isDragging || layoutSwitching || homeMenu != null || picker != null ||
            homeLayer.scaleX != 1f || homeLayer.alpha != 1f || homeLayer.translationX != 0f
        val file = com.oneuiclone.home.model.Layouts.thumbFile(activity, m.layoutId)
        // busy: only a layout with no picture yet takes one now (forced, before it's switched away from)
        if (busy && (!force || file.exists())) return
        if (!force && workspace.currentPage != 0 && file.exists()) return
        // no copy of the wallpaper to draw (it can't always be read): its own colours, top to bottom
        val colors = try { android.app.WallpaperManager.getInstance(activity).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM) } catch (_: Exception) { null }
        val tones = listOfNotNull(colors?.secondaryColor, colors?.primaryColor, colors?.tertiaryColor).map { it.toArgb() }
            .ifEmpty { listOf(0xFF2A2A30.toInt(), 0xFF3A3A44.toInt()) }.let { if (it.size == 1) it + it else it }
        snapshotBehind(Rect(0, 0, root.width, root.height), { b ->
            com.oneuiclone.home.model.Layouts.putThumb(m.layoutId, b)
            pictureThread.execute {
                try { file.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 82, it) } } catch (_: Exception) {}
            }
        }, scale = 0.3f, noWallpaper = { c, w, h ->
            c.drawPaint(android.graphics.Paint().apply {
                shader = android.graphics.LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), tones.toIntArray(), null, android.graphics.Shader.TileMode.CLAMP)
            })
        })
    }

    fun onBack(): Boolean {
        rewind?.let { it.back(); return true }
        if (launchLeadIn != null || ((launchCard != null || effectContent != null) && launchSentAt != 0L)) { cancelOpen(); return true }
        quickOpen?.takeIf { it.isOpen }?.let { it.close(); return true }
        layoutPanel?.let { it.close(); return true }
        layoutSheet?.let { it.close(); return true }
        if (search?.isOpen == true) { closeSearch(); return true }
        popup?.let { it.dismiss(); return true }
        homeMenu?.let { it.dismiss(); return true }
        resizeFrame?.let { it.dismiss(); return true }
        picker?.let { it.dismiss(); return true }
        if (edit.isActive) { edit.exit(); return true }
        if (folders.isOpen) { folders.close(); return true }
        if (leftPage?.onBack() == true) return true
        if (state.state == StateController.State.APPS) {
            state.goTo(StateController.State.HOME)
            return true
        }
        return false
    }

    fun onUiModeChanged() {
        leftPage?.onUiModeChanged()
        shortcutLoader.clear()
        com.oneuiclone.home.icons.IconPackManager.invalidate()
        repo?.invalidateIcons(dp.renderIconSizePx)
        // widgets re-inflate in the new mode (their own day/night resources and colours)
        widgets.clearViews()
        bindWorkspace()
    }

    /**
     * System Material You dynamic colours changed (new wallpaper RRO overlay, handled via `assetsPaths` without
     * recreating the activity). Updates only what actually reads `system_accent*`, cleanly in place.
     */
    fun onDynamicColorsChanged() {
        val sysAccent = try { activity.getColor(android.R.color.system_accent1_400) } catch (_: Exception) { 0 }
        if (sysAccent != 0) com.oneuiclone.home.ui.WallpaperHistory.recordCurrentAccent(activity, sysAccent)
        if (::homeSearch.isInitialized) homeSearch.setSpaceInk(com.oneuiclone.home.ui.SpaceInk.active(activity))
        if (prefs.badges && prefs.badgeStyle == com.oneuiclone.home.settings.Prefs.BADGE_MATCHED && prefs.themeColor == 0) {
            fun invalidateBadges(g: ViewGroup) {
                for (i in 0 until g.childCount) {
                    val c = g.getChildAt(i)
                    if (c is IconView && c.badgeCount > 0) c.invalidate()
                    else if (c is ViewGroup) invalidateBadges(c)
                }
            }
            invalidateBadges(homeLayer); invalidateBadges(appsLayer); invalidateBadges(overlay)
        }
        if (prefs.iconPack.isNotEmpty()) {
            com.oneuiclone.home.icons.IconPackManager.invalidate(prefs.iconPack)
            if (::dp.isInitialized) {
                if (busyForRebind()) { root.removeCallbacks(deferredDynamicIcons); root.postDelayed(deferredDynamicIcons, 400L) }
                else repo?.invalidateIcons(dp.renderIconSizePx)
            }
        } else if (usesDynamicPalette() && ::dp.isInitialized) {
            // (the palette colour is part of the icons' spec: only icons drawn with another colour are drawn again)
            if (busyForRebind()) { root.removeCallbacks(deferredDynamicIcons); root.postDelayed(deferredDynamicIcons, 400L) }
            else repo?.invalidateIcons(dp.renderIconSizePx, force = false)
        }
    }

    private val deferredDynamicIcons: Runnable = Runnable {
        if (!::dp.isInitialized) return@Runnable
        if (busyForRebind()) { root.postDelayed(deferredDynamicIcons, 400L); return@Runnable }
        if (prefs.iconPack.isNotEmpty()) repo?.invalidateIcons(dp.renderIconSizePx)
        else if (usesDynamicPalette()) repo?.invalidateIcons(dp.renderIconSizePx, force = false)
    }

    fun onConfigurationChanged() {
        leftPage?.onConfigurationChanged()
    }

    /** True when the active icon theme (or icon-pack Launchii fallback) tints icons with the system colour palette. */
    private fun usesDynamicPalette(): Boolean {
        if (prefs.themeColor != 0) return false
        if (prefs.iconPack.isEmpty()) {
            return com.oneuiclone.home.icons.IconFactory.usesPalette(
                prefs.themedIcons, prefs.darkIcons, prefs.minimalIcons, prefs.iconLook
            )
        }
        val fb = com.oneuiclone.home.settings.IconThemeActivity.packFallback(prefs)
        return fb.enabled && com.oneuiclone.home.icons.IconFactory.usesPalette(fb.themed, fb.dark, fb.minimal, fb.look)
    }

    // ---------------------------------------------------------------------------------------------
    // vertical gestures (home ⇄ apps, notification shade)
    // ---------------------------------------------------------------------------------------------

    private val slop = ViewConfiguration.get(activity).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var trackToApps = true
    private var consumed = false
    private var vt: VelocityTracker? = null
    /** The touch went down on a widget's list, grid or stack: its vertical swipes scroll it, not Home. */
    private var downOnWidgetScroller = false

    private fun interceptVertical(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; tracking = false; consumed = false
                downOnWidgetScroller = state.state == StateController.State.HOME && widgetScrollerAt(ev.rawX.toInt(), ev.rawY.toInt())
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(ev)
                if (tracking || consumed) return true
                // a swipe while search is springing back to Home, or against it as it springs in: take hold of it
                // where it is (a second swipe its own way goes on to Apps: search handles that one)
                if (search?.isLifting == true && liftSpring != null && !liftClosing && ev.pointerCount == 1) {
                    val dy = ev.y - downY
                    val towardSearch = if (liftFromAbove) dy > 0 else dy < 0
                    if (abs(dy) > slop && abs(dy) > abs(ev.x - downX) * 1.2f && (liftTarget < 1f || !towardSearch)) {
                        catchLift(ev.y); consumed = true; return true
                    }
                    return false
                }
                // sheets/popups own their vertical gestures (the widget list scrolls, resize handles drag)
                if (leftPage?.isActive == true || folders.isOpen || edit.isActive || search != null || picker != null || popup != null || homeMenu != null || quickOpen != null ||
                    resizeFrame != null || drag.isDragging) return false
                if (ev.pointerCount >= 2) return checkPinch(ev)
                val dx = ev.x - downX
                val dy = ev.y - downY
                val horizontalAppsDismiss = state.state == StateController.State.APPS && appsPager != null && dy > 0
                val verticalBias = if (horizontalAppsDismiss) 0.85f else 1.2f
                if (abs(dy) > slop && abs(dy) > abs(dx) * verticalBias && !workspace.isDragging && appsPager?.isDragging != true && appsIndicator?.isScrubbing != true) {
                    // even at the list's end, so scrolling a widget never opens Apps or the shade by accident (Launcher3)
                    if (downOnWidgetScroller) return false
                    // Just below the dock icons and down, swiping up belongs to the system's home / recents gesture
                    if (state.state == StateController.State.HOME && dy < 0 && downY >= swipeUpDeadLine()) return false
                    if (state.state == StateController.State.HOME && dy < 0) {
                        cancelPressRipple(settle = true)
                        if (prefs.swipeUpSearch && !prefs.swipeDownSearch) { startSearchLift(fromAbove = false, startY = ev.y); consumed = true } else startTracking(true)
                        return true
                    }
                    if (state.state == StateController.State.HOME && dy > 0 && prefs.swipeDownSearch) {
                        cancelPressRipple(settle = true)
                        startSearchLift(fromAbove = true, startY = ev.y); consumed = true; return true
                    }
                    if (state.state == StateController.State.HOME && dy > 0 && prefs.swipeDownNotifications) {
                        cancelPressRipple(settle = true)
                        expandNotifications(); consumed = true; return true
                    }
                    // pulling down returns Home from any horizontal page, or from the top of the vertical list
                    val appsAtTop = appsScroll?.canScrollVertically(-1)?.not() ?: true
                    if (state.state == StateController.State.APPS && dy > 0 && appsAtTop) {
                        cancelPressRipple(settle = true)
                        startTracking(false); return true
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (ev.pointerCount == 2) pinchStart = spread(ev)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vt?.recycle(); vt = null; pinchStart = 0f }
        }
        return false
    }

    /**
     * Whether screen point ([x], [y]) is over a view in a widget on the current page that scrolls vertically: a
     * collection with more rows than fit (ListView, GridView) or a StackView, which flips cards on vertical swipes.
     */
    private fun widgetScrollerAt(x: Int, y: Int): Boolean {
        val page = workspace.pageAt(workspace.currentPage) as? ViewGroup ?: return false
        val r = Rect()
        fun hit(v: View) = v.isShown && v.getGlobalVisibleRect(r) && r.contains(x, y)
        fun scrolls(v: View): Boolean {
            if (!hit(v)) return false
            if (v is android.widget.StackView || v.canScrollVertically(1) || v.canScrollVertically(-1)) return true
            return v is ViewGroup && (0 until v.childCount).any { scrolls(v.getChildAt(it)) }
        }
        return (0 until page.childCount).any { (page.getChildAt(it) as? com.oneuiclone.home.ui.WidgetContainer)?.let(::scrolls) == true }
    }

    /** Root y below which a swipe up on Home is left to the system: 10 dp under the dock icons' bottom edge. */
    private fun swipeUpDeadLine(): Float {
        val icon = (0 until hotseat.childCount).map { hotseat.getChildAt(it) }.firstOrNull { it is IconView } as? IconView
        val iconBottom = if (icon != null) hotseat.top + icon.top + icon.iconTop() + icon.iconSizePx()
            else if (dp.dockHidden) dp.workspaceGrid.bottom - (dp.wholeCellHeight - dp.iconSizePx) / 2   // the bottom row's icons
            else dp.hotseatRect.top + (dp.hotseatRect.height() + dp.iconSizePx) / 2
        return iconBottom + 10f * dp.density
    }

    private var pinchStart = 0f
    private fun spread(ev: MotionEvent) = kotlin.math.hypot(ev.getX(0) - ev.getX(1), ev.getY(0) - ev.getY(1))

    /** Pinch-in on Home enters page edit (One UI). */
    private fun checkPinch(ev: MotionEvent): Boolean {
        if (pinchStart <= 0f || state.state != StateController.State.HOME) return false
        if (spread(ev) < pinchStart * 0.8f) {
            pinchStart = 0f
            consumed = true
            edit.enter()
            return true
        }
        return false
    }

    /** Cached miniature re-tinted icons for Recent wallpapers previews, keyed by (accent + icon settings + visible keys). */
    private val tileIconCache = android.util.LruCache<String, Map<AppKey, android.graphics.Bitmap>>(6)

    /**
     * Hold an empty spot on Home (0.263, design opinion 4 C): the card with the last few wallpapers set through
     * Launchii, each shown with Home on it, and the shortcuts that edit mode's buttons have. Pinch opens edit mode.
     */
    private fun showHomeMenu(x: Float, y: Float) {
        snapshotHome { shot ->
            if (homeMenu != null || edit.isActive || state.state != StateController.State.HOME || !homeResumed) return@snapshotHome
            val m = com.oneuiclone.home.ui.HomeMenu(activity, dp, iconFactory.isNight(), shot,
                onStyle = { onStyleButton() },
                onWidgets = { onWidgetsButton() },
                onIcons = { onIconsButton() },
                onEdit = { edit.enter() },
                onSettings = { onSettingsButton() },
                onPick = { e ->
                    // icons' and widgets' frosted glass fades with the wallpaper instead of switching first
                    widgetGlass.armFade()
                    com.oneuiclone.home.ui.WallpaperHistory.pick(activity, e, prefs.homeBlurLevel) { ok ->
                        if (!ok) Toast.makeText(activity, "Couldn't set that wallpaper", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismissed = { homeMenu = null },
                backdrop = { rect, done -> snapshotBehind(rect, done) },
                layouts = if (!searchRowHidden) emptyList() else model?.let { md ->
                    com.oneuiclone.home.model.Layouts.list(activity).map {
                        com.oneuiclone.home.ui.HomeMenu.LayoutChoice(it.id, it.name, it.symbol, it.id == md.layoutId)
                    }
                } ?: emptyList(),
                onLayoutTap = { if (prefs.openAppHaptics) root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) },
                onLayout = { id -> switchLayout(id, haptic = false) })
            overlay.addView(m, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            m.showAt(x, y)
            homeMenu = m
            val hasOwn = com.oneuiclone.home.ui.WallpaperLayer.hasOwnCopy(activity)
            val wantPalette = prefs.themeColor == 0 && com.oneuiclone.home.icons.IconFactory.usesPalette(
                prefs.themedIcons, prefs.darkIcons, prefs.minimalIcons, prefs.iconLook)
            val visibleKeys = if (wantPalette) visibleHomeAppKeys() else emptyList()
            val night = iconFactory.isNight()
            val themed = prefs.themedIcons; val themeAll = prefs.themeAllApps; val plateAlpha = prefs.iconPlateAlpha
            val dark = prefs.darkIcons; val minimal = prefs.minimalIcons; val look = prefs.iconLook; val mode = prefs.iconMode
            val shape = prefs.iconShape; val shine = prefs.iconShine; val comic = prefs.comicBorder; val darkGlyph = prefs.themeGlyphDark
            val igWhite = prefs.clearInstagramWhite
            val thumbIconSize = maxOf(48, dp.iconSizePx / 2)
            val perTileIcons = HashMap<String, Map<AppKey, android.graphics.Bitmap>>()
            com.oneuiclone.home.ui.WallpaperHistory.loadForMenu(
                activity, root.width, root.height, skipFirstGlass = hasOwn,
                extraWork = { loaded ->
                    if (!wantPalette || visibleKeys.isEmpty()) return@loadForMenu
                    var factory: com.oneuiclone.home.icons.IconFactory? = null
                    var rawDrawables: Map<AppKey, android.graphics.drawable.Drawable>? = null
                    loaded.forEachIndexed { i, lt ->
                        if (hasOwn && i == 0) return@forEachIndexed
                        val acc = lt.accent
                        if (acc == 0) return@forEachIndexed
                        val ck = "$acc|$thumbIconSize|$look|$mode|$plateAlpha|$shape|$shine|$comic|$darkGlyph|$igWhite|$night|${visibleKeys.hashCode()}"
                        val cached = tileIconCache.get(ck)
                        if (cached != null) { perTileIcons[lt.entry.hash] = cached; return@forEachIndexed }
                        val f = factory ?: com.oneuiclone.home.icons.IconFactory(activity).also { factory = it }
                        val drawables = rawDrawables ?: resolveDrawables(visibleKeys).also { rawDrawables = it }
                        f.ownColour = acc
                        val built = HashMap<AppKey, android.graphics.Bitmap>(drawables.size)
                        for ((k, d) in drawables) {
                            try {
                                built[k] = f.homeIcon(d, thumbIconSize, night, themed, themeAll, plateAlpha, dark,
                                    k.component.packageName, minimal, look, mode).first
                            } catch (_: Exception) {}
                        }
                        tileIconCache.put(ck, built)
                        perTileIcons[lt.entry.hash] = built
                    }
                },
            ) { list ->
                if (homeMenu !== m || m.isDismissing) return@loadForMenu
                val keyedMap = captureCurrentPageKeyedWidgets()
                fun tileOverlay(lt: com.oneuiclone.home.ui.WallpaperHistory.LoadedTile): android.graphics.Bitmap? {
                    val g = lt.glass ?: return null
                    val fTint = if (wantPalette && prefs.seeThroughPlates && lt.accent != 0) {
                        (lt.accent and 0x00FFFFFF) or ((prefs.iconTintAlpha.coerceIn(0f, 1f) * 255).toInt() shl 24)
                    } else if (wantPalette && prefs.isPixelMatch && lt.accent != 0) pixelTones(lt.accent).plate
                    else 0
                    return renderTileOverlay(g, lt.crystal, perTileIcons[lt.entry.hash], fTint, lt.bright, keyedMap)
                }
                // the current wallpaper is the newest entry while Launchii's copy is what's showing; one set elsewhere
                // comes first as its colours (Launchii can't read it), and the history follows
                val tiles = ArrayList<com.oneuiclone.home.ui.HomeMenu.Tile>()
                if (hasOwn && list.isNotEmpty()) {
                    list.forEachIndexed { i, lt ->
                        val ov = if (i == 0) null else tileOverlay(lt)
                        tiles += com.oneuiclone.home.ui.HomeMenu.Tile(lt.entry, lt.thumb, current = i == 0, overlay = ov)
                    }
                } else {
                    val c = try { android.app.WallpaperManager.getInstance(activity).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM) } catch (_: Exception) { null }
                    val cols = listOfNotNull(c?.primaryColor, c?.secondaryColor, c?.tertiaryColor).map { it.toArgb() }.toIntArray()
                    tiles += com.oneuiclone.home.ui.HomeMenu.Tile(null, null, current = true, colours = cols)
                    list.take(com.oneuiclone.home.ui.WallpaperHistory.MAX - 1).forEach { lt ->
                        tiles += com.oneuiclone.home.ui.HomeMenu.Tile(lt.entry, lt.thumb, current = false, overlay = tileOverlay(lt))
                    }
                }
                if (tiles.size < com.oneuiclone.home.ui.WallpaperHistory.MAX) tiles += com.oneuiclone.home.ui.HomeMenu.Tile(null, null, current = false, add = true)
                m.setTiles(tiles)
            }
        }
    }

    /** App keys currently visible on Home's active page and dock (including inside folders), for per-tile icon tinting. */
    private fun visibleHomeAppKeys(): List<AppKey> {
        val m = model ?: return emptyList()
        val page = if (::workspace.isInitialized) workspace.currentPage else 0
        val out = LinkedHashSet<AppKey>()
        for (it in m.items) {
            val onScreen = it.container == Container.HOTSEAT || (it.container == Container.WORKSPACE && it.screen == page)
            if (!onScreen) continue
            when (it) {
                is HomeItem.App -> out += it.key
                is HomeItem.Folder -> m.appsInFolder(it.id).forEach { a -> out += a.key }
                else -> {}
            }
        }
        return out.toList()
    }

    /** Resolves raw launcher icon drawables for [keys] off the main thread. */
    private fun resolveDrawables(keys: List<AppKey>): Map<AppKey, android.graphics.drawable.Drawable> {
        val la = activity.getSystemService(android.content.pm.LauncherApps::class.java)
        val um = activity.getSystemService(android.os.UserManager::class.java)
        val dpi = activity.resources.displayMetrics.densityDpi
        val out = HashMap<AppKey, android.graphics.drawable.Drawable>(keys.size)
        for (k in keys) {
            val user = um.getUserForSerialNumber(k.userSerial) ?: continue
            val info = try { la.resolveActivity(Intent(Intent.ACTION_MAIN).setComponent(k.component), user) } catch (_: Exception) { null } ?: continue
            val raw = com.oneuiclone.home.icons.DynamicCalendarIcon.loadOrDefault(activity, info, dpi)
            out[k] = if (user == Process.myUserHandle()) raw else activity.packageManager.getUserBadgedIcon(raw, user)
        }
        return out
    }

    /** Pre-captures any colour-key widgets on the active Home page once so all non-current tile overlays share them. */
    private fun captureCurrentPageKeyedWidgets(): Map<Int, com.oneuiclone.home.widgets.WidgetManager.WidgetCapture> {
        if (!::workspace.isInitialized) return emptyMap()
        val page = workspace.pageAt(workspace.currentPage) as? ViewGroup ?: return emptyMap()
        val out = HashMap<Int, com.oneuiclone.home.widgets.WidgetManager.WidgetCapture>()
        for (i in 0 until page.childCount) {
            val wc = page.getChildAt(i) as? com.oneuiclone.home.ui.WidgetContainer ?: continue
            val rv = wc.getChildAt(0) as? com.oneuiclone.home.widgets.WidgetManager.RoundedWidgetView ?: continue
            if (rv.isKeyed) rv.capture(0.35f)?.let { out[wc.item.appWidgetId] = it }
        }
        return out
    }

    /** Renders [homeLayer] at 1/3 screen size frosted against a tile's own blurred wallpaper, without touching live views. */
    private fun renderTileOverlay(
        glassBmp: android.graphics.Bitmap,
        crystalBmp: android.graphics.Bitmap?,
        icons: Map<AppKey, android.graphics.Bitmap>?,
        folderTint: Int,
        bright: Boolean,
        keyedMap: Map<Int, com.oneuiclone.home.widgets.WidgetManager.WidgetCapture>,
    ): android.graphics.Bitmap? {
        if (root.width == 0 || root.height == 0) return null
        val w = maxOf(1, root.width / 3); val h = maxOf(1, root.height / 3)
        return try {
            val pic = android.graphics.Picture()
            val c = pic.beginRecording(w, h)
            c.scale(w / root.width.toFloat(), h / root.height.toFloat())
            com.oneuiclone.home.ui.GlassPaint.withOverride(
                bitmap = glassBmp,
                scale = root.width / glassBmp.width.toFloat(),
                crystalBitmap = crystalBmp,
                crystalScale = if (crystalBmp != null) root.width / crystalBmp.width.toFloat() else 1f,
                icons = icons,
                folderTint = folderTint,
                darkText = bright,
                keyedWidgets = keyedMap,
            ) {
                homeLayer.draw(c)
            }
            pic.endRecording()
            // kept as a hardware bitmap: the menu only draws it on its (GPU) canvas, so the copy back to memory each
            // tile used to make (a GPU→CPU readback on the main thread) bought nothing
            android.graphics.Bitmap.createBitmap(pic, w, h, android.graphics.Bitmap.Config.HARDWARE)
        } catch (e: Exception) {
            android.util.Log.w("OneUiHome", "home menu tile overlay failed", e)
            null
        }
    }

    /** Home as drawn now, without the wallpaper (the window is see-through there), at a third of its size. */
    private fun snapshotHome(done: (android.graphics.Bitmap?) -> Unit) {
        val w = maxOf(1, root.width / 3); val h = maxOf(1, root.height / 3)
        val shot = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            android.view.PixelCopy.request(activity.window, Rect(0, 0, root.width, root.height), shot, { result ->
                root.post { done(if (result == android.view.PixelCopy.SUCCESS) shot else null) }
            }, backdropHandler)
        } catch (_: Exception) { done(null) }
    }

    private var search: com.oneuiclone.home.ui.AppsSearch? = null
    /** Opened from the Home screen Search button: closing goes back Home, into that button. */
    private var searchFromHome = false
    /** Hide search bar and page indicators is on (read when Home is built). */
    private var searchRowHidden = false

    /** Origins in root coordinates from layout positions (falling back to layout margins if just rebuilt), so they're right even mid-transition. */
    private fun drawerSearchOrigin(): com.oneuiclone.home.ui.AppsSearch.Origin {
        val lp = searchPill.layoutParams as? FrameLayout.LayoutParams
        val left = if (searchPill.width > 0) searchPill.left.toFloat() else (lp?.leftMargin ?: 0).toFloat()
        val top = if (searchPill.height > 0) searchPill.top.toFloat() else (lp?.topMargin ?: dp.searchBarTop).toFloat()
        return searchPill.origin(left, top)
    }
    /** With the button hidden ([searchRowHidden]) the bar doesn't grow out of it: it fades in and out in place. */
    private fun homeSearchOrigin() = homeSearch.origin(homeSearch.left + homeSearch.translationX, homeSearch.top.toFloat(), fade = searchRowHidden)

    /**
     * The bar grows out of the pill that was tapped. From Home, the screen crossfades to the Apps screen's
     * blurred background in step with the bar (whose grid stays hidden): Home → search in one motion.
     * [fromAbove]: opened by a swipe down, so the results come down into place instead of rising.
     *
     * From Home it is Lift-Off: Home grows toward the viewer, blurs and fades while search rises out of the bar
     * underneath. [follow]: a finger drives it ([dragLift]); otherwise (the Search button) a spring plays it.
     */
    private fun openSearch(fromHome: Boolean = false, fromAbove: Boolean = false, follow: Boolean = false) {
        if (search != null) return
        if (fromHome && (state.state != StateController.State.HOME || state.isTransitioning || edit.isActive ||
                folders.isOpen || drag.isDragging || popup != null)) return
        flushPendingSpaceReload()
        if (!follow) root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        val origin = if (fromHome) homeSearchOrigin() else drawerSearchOrigin()
        lateinit var s: com.oneuiclone.home.ui.AppsSearch
        s = com.oneuiclone.home.ui.AppsSearch(activity, dp, { repo?.apps ?: emptyList() },
            onLaunch = { v, a ->
                if (s.isLifting && !liftClosing) landLift()
                s.freezeForLaunch()
                launch(v, a)
            },
            configureIcon = { v, a -> setAppsIcon(v, a); v.appInfo = a; attachItem(v, null, a, true) { folderSiblings(v) } },
            sources = searchSources,
            firstPage = { model?.firstPageApps() ?: emptySet() },
            spaceApps = if (fromHome && dp.spacePill)
                model?.items.orEmpty().mapNotNullTo(linkedSetOf()) { (it as? HomeItem.App)?.key }
            else emptySet(),
            glass = widgetGlass,
            onOpenIntent = { v, intent ->
                if (s.isLifting && !liftClosing) landLift()
                s.freezeForLaunch()
                launchFrom(v) { _, opts -> activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), opts) }
            },
            onRequestContacts = {
                activity.beforeContactsAccess {
                    activity.requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS), LauncherActivity.REQUEST_CONTACTS)
                }
            },
            canSwipeHome = { !drag.isDragging && popup == null && homeMenu == null && dragArmed == null },
            onSwipeHome = { closeSearch(toHome = true) },
            // with Swipe down for search a swipe up undoes it (the Apps screen is a swipe up from Home)
            onSwipeUp = { if (prefs.swipeDownSearch) closeSearch(lift = true) else searchToApps() },
            onDismiss = { closeSearch() },
        ) {
            // the bar has landed exactly on its pill: swap them in the same frame
            searchPill.visibility = View.VISIBLE
            if (!searchRowHidden) homeSearch.visibility = View.VISIBLE
            removeSearch(s)
            if (search === s) search = null
            if (state.state == StateController.State.HOME && !state.isTransitioning) restoreAppsChrome()
        }
        // above both screens, so the bar isn't faded or scaled by the Home ⇄ Apps transition
        root.addView(s, root.indexOfChild(overlay), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        search = s
        searchFromHome = fromHome
        searchPill.visibility = View.INVISIBLE
        if (fromHome) {
            homeSearch.visibility = View.INVISIBLE
            appsContentView?.let { it.animate().cancel(); it.alpha = 0f; it.translationY = 0f }
            appsIndicator?.let { it.animate().cancel(); it.alpha = 0f; it.translationY = 0f }
            moreButton.animate().cancel(); moreButton.alpha = 0f; moreButton.translationY = 0f
            s.requestApplyInsets()
            liftSpring?.cancel(); liftSpring = null
            searchLift = true; liftClosing = false
            state.liftHome = true
            state.begin(true)
            s.beginLift(origin, fromAbove)
            applyLift(0f)
            if (!follow) springLift(1f)
            return
        } else {
            moreButton.animate().alpha(0f).setDuration(150).start()
            appsContentView?.animate()?.alpha(0f)?.setDuration(200)?.start()
            appsIndicator?.animate()?.alpha(0f)?.setDuration(150)?.start()
        }
        s.requestApplyInsets()
        s.open(origin, fromAbove)
    }

    fun onContactsPermission(granted: Boolean) { search?.onContactsPermission(granted) }

    /** Apps screen as it is without search (after the bar went back Home over a hidden Apps screen). */
    private fun restoreAppsChrome() {
        appsContentView?.let { it.animate().cancel(); it.alpha = 1f; it.translationY = 0f }
        appsIndicator?.let { it.animate().cancel(); it.alpha = 1f; it.translationY = 0f }
        moreButton.animate().cancel(); moreButton.alpha = 1f; moreButton.translationY = 0f
    }

    /** A result being dragged to Home still owns the touch stream, so its view stays attached until the drop. */
    private fun removeSearch(s: View) {
        if (drag.isDragging) { s.visibility = View.INVISIBLE; root.postDelayed({ removeSearch(s) }, 100); return }
        root.removeView(s)
    }

    /** Closes an open search view immediately out of sight once an app launched from search has covered Home. */
    private fun closeSearchNow() {
        val s = search ?: return
        liftSpring?.cancel(); liftSpring = null
        liftTracking = false
        liftHapticFired = false
        liftClosing = false
        searchLift = false
        state.liftHome = false
        s.scaleX = 1f; s.scaleY = 1f
        s.closeNow()
        searchPill.visibility = View.VISIBLE
        if (!searchRowHidden) homeSearch.visibility = View.VISIBLE
        removeSearch(s)
        if (search === s) search = null
        restoreAppsChrome()
    }

    // ---------------------------------------------------------------------------------------------
    // Lift-Off (search from Home)
    // ---------------------------------------------------------------------------------------------

    /** 0 = Home, 1 = search: the finger sets it, then [liftSpring] takes it the rest of the way. */
    private var lift = 0f
    private var liftSpring: SpringAnimation? = null
    private var liftTarget = 0f
    /** A finger is driving it, measured from [liftDownY] (down for a swipe down: [liftFromAbove]). */
    private var liftTracking = false
    private var liftDownY = 0f
    private var liftFromAbove = false
    /** Unsmoothed finger progress during a drag (used for [LIFT_COMMIT] even when a fast flick is rate-limited). */
    private var liftRaw = 0f
    private var liftDragAt = 0L
    /** Whether the current swipe-to-search lift has already played its commit haptic. */
    private var liftHapticFired = false
    /** The open search came in by Lift-Off, so it goes back to Home the same way; [liftClosing] while it does. */
    private var searchLift = false
    private var liftClosing = false

    /** Tactile tick for crossing a gesture threshold (swipe to search or notifications), with an API 33 fallback. */
    private fun gestureHaptic() {
        val code = if (android.os.Build.VERSION.SDK_INT >= 34) {
            android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            android.view.HapticFeedbackConstants.VIRTUAL_KEY
        }
        root.performHapticFeedback(code)
    }

    /** Finger travel for the whole lift: the bar rises at 0.9× the finger (at least 180 dp). */
    private fun liftDistance() = maxOf(dp.dp(180f), (search?.liftTravel ?: 0f) / 0.9f)

    private fun applyLift(p: Float) {
        lift = p
        state.drag(if (liftClosing) 1f - p else p)
        search?.setLift(p)
    }

    private fun startSearchLift(fromAbove: Boolean, startY: Float) {
        openSearch(fromHome = true, fromAbove = fromAbove, follow = true)
        if (search?.isLifting != true) return
        liftTracking = true
        liftDownY = startY
        liftFromAbove = fromAbove
        liftRaw = 0f
        liftHapticFired = false
        liftDragAt = SystemClock.uptimeMillis()
    }

    /** A finger caught the lift mid-spring at [y]: it carries on from where it is. */
    private fun catchLift(y: Float) {
        liftSpring?.cancel(); liftSpring = null
        search?.bounceBar(0f)
        liftTracking = true
        liftRaw = lift
        liftHapticFired = lift >= LIFT_COMMIT
        liftDragAt = SystemClock.uptimeMillis()
        val d = lift * liftDistance()
        liftDownY = if (liftFromAbove) y - d else y + d
    }

    /** Follows the finger 1:1 up to [LIFT_MAX_DRAG_RATE] (a soft stop past the end); fast flicks advance smoothly instead of jumping past the animation. */
    private fun dragLift(y: Float) {
        val r = (if (liftFromAbove) y - liftDownY else liftDownY - y) / liftDistance()
        val target = if (r > 1f) 1f + 0.16f * (1f - exp(-(r - 1f) * 2.4f)) else r.coerceAtLeast(0f)
        liftRaw = target
        if (!liftHapticFired && liftRaw >= LIFT_COMMIT) {
            liftHapticFired = true
            gestureHaptic()
        } else if (liftHapticFired && liftRaw < LIFT_COMMIT * 0.5f) {
            liftHapticFired = false
        }
        val now = SystemClock.uptimeMillis()
        val dt = ((now - liftDragAt) / 1000f).coerceIn(0f, 0.02f)
        liftDragAt = now
        val maxStep = LIFT_MAX_DRAG_RATE * dt
        applyLift(lift + (target - lift).coerceIn(-maxStep, maxStep))
    }

    /** [velocity]: px/ms toward search. */
    private fun releaseLift(velocity: Float) {
        liftTracking = false
        val pv = velocity / liftDistance()
        val open = pv > LIFT_FLICK || (pv > -LIFT_BACK_FLICK && liftRaw > LIFT_COMMIT)
        if (open && !liftHapticFired) {
            liftHapticFired = true
            gestureHaptic()
        }
        // the harder the swipe, the more the bar overshoots when it lands (none for a slow let-go)
        val bounce = if (open) ((pv - LIFT_BOUNCE_FROM) / LIFT_BOUNCE_RANGE).coerceIn(0f, 1f) else 0f
        springLift(if (open) 1f else 0f, pv * 1000f, bounce)
    }

    /**
     * Carries the lift to [target] from the finger's [velocity] (progress/s), without overshoot; only the bar
     * bounces as it lands, by [bounce] (0–1) of [LIFT_BOUNCE_DP]: it takes itself over on the way in, so the
     * overshoot comes with the arrival rather than after it.
     */
    private fun springLift(target: Float, velocity: Float = 0f, bounce: Float = 0f) {
        liftSpring?.cancel()
        liftTarget = target
        search?.bounceBar(if (target >= 1f) dp.dp(LIFT_BOUNCE_DP) * bounce else 0f)
        // Cap flick speed and keep it within the critically damped no-overshoot bound ω·|target − lift| so a hard
        // flick never slams through 1.0 (or 0.0) into the visual clamp and skips the animation.
        val w = sqrt(LIFT_STIFFNESS)
        val startVelocity = if (target >= 1f) {
            velocity.coerceIn(-LIFT_MAX_SPRING_VELOCITY, minOf(LIFT_MAX_SPRING_VELOCITY, w * maxOf(0f, target - lift)))
        } else {
            velocity.coerceIn(-minOf(LIFT_MAX_SPRING_VELOCITY, w * maxOf(0f, lift - target)), LIFT_MAX_SPRING_VELOCITY)
        }
        lateinit var a: SpringAnimation
        a = SpringAnimation(FloatValueHolder(lift)).apply {
            spring = SpringForce(target).setStiffness(LIFT_STIFFNESS).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
            setStartVelocity(startVelocity)
            setMinimumVisibleChange(0.002f)
            addUpdateListener { _, value, _ ->
                if (liftSpring !== a) return@addUpdateListener
                applyLift(value)
            }
            addEndListener { _, canceled, _, _ ->
                if (canceled || liftSpring !== a) return@addEndListener
                liftSpring = null
                applyLift(target)
                liftDone(target >= 1f)
            }
        }
        liftSpring = a
        a.start()
    }

    /** Ends a lift on its way in at once, open. */
    private fun landLift() {
        liftSpring?.cancel(); liftSpring = null; liftTracking = false
        applyLift(1f)
        liftDone(true)
    }

    /** The lift has landed: search open over the Apps screen, or back on Home (after a close, or let go early). */
    private fun liftDone(opened: Boolean) {
        val s = search
        when {
            liftClosing -> { liftClosing = false; searchLift = false; s?.endLift(false); state.settle(true) }
            opened -> { state.settle(true); s?.endLift(true) }
            else -> { searchLift = false; s?.endLift(false); state.settle(false) }
        }
    }

    /**
     * [toHome]: the bar shrinks back into the Home screen Search button while the Apps screen gives way to
     * Home; otherwise it returns to the apps-screen pill and the grid fades back in. [lift]: closed by a swipe up,
     * so the results rise away as they fade.
     */
    private fun closeSearch(toHome: Boolean = searchFromHome, lift: Boolean = false) {
        val s = search ?: return
        if (s.isLifting) {
            if (liftClosing) return
            // still lifting in: a result was tapped (it lands open first), or it goes back Home the way it came
            if (toHome) { liftTracking = false; springLift(0f); return }
            landLift()
        }
        if (!s.isOpen) return
        if (toHome && searchLift && state.state == StateController.State.APPS && !state.isTransitioning) {
            liftClosing = true
            state.liftHome = true
            state.begin(false)
            s.beginLiftClose(homeSearchOrigin(), away = lift)
            applyLift(1f)
            springLift(0f)
            return
        }
        if (toHome) {
            s.close(homeSearchOrigin(), lift)
            if (state.state == StateController.State.APPS || state.isTransitioning)
                state.goTo(StateController.State.HOME, com.oneuiclone.home.ui.AppsSearch.MORPH_MS)
        } else {
            appsContentView?.animate()?.alpha(1f)?.setDuration(200)?.start()
            appsIndicator?.animate()?.alpha(1f)?.setDuration(150)?.start()
            moreButton.animate().alpha(1f).setDuration(150).start()
            s.close(drawerSearchOrigin(), lift)
        }
    }

    /**
     * A second swipe up: search gives way to the Apps screen (already underneath). The bar settles into the
     * apps-screen pill while the grid fades and slides up just as search's results came in.
     */
    private fun searchToApps() {
        val s = search ?: return
        // a quick second swipe can come while search is still springing in: land it and carry on
        if (s.isLifting) { if (liftClosing) return; landLift() }
        if (!s.isOpen) return
        searchFromHome = false
        searchLift = false
        ensureAppsReady()
        if (state.state != StateController.State.APPS) state.goTo(StateController.State.APPS, com.oneuiclone.home.ui.AppsSearch.MORPH_MS)
        for (v in listOfNotNull(appsContentView, appsIndicator, moreButton)) {
            v.animate().cancel()
            v.alpha = 0f
            v.translationY = dp.dp(com.oneuiclone.home.ui.AppsSearch.OPEN_RISE_DP)
            v.animate().alpha(1f).translationY(0f).setDuration(com.oneuiclone.home.ui.AppsSearch.OPEN_MS)
                .setInterpolator(Easing.IME).start()
        }
        s.close(drawerSearchOrigin())
    }

    /** Icons: icon style, size and labels. Opened like an app, as Settings is. */
    private fun onIconsButton() {
        open("Icons", null, "Can't open Icons") {
            startSettingsPage(com.oneuiclone.home.settings.IconThemeActivity::class.java, it)
        }
    }

    /** Wallpaper and style: previews, wallpaper, blur and colour palette. Opened like an app, as Settings is. */
    private fun onStyleButton() {
        open("Wallpaper and style", null, "Can't open Wallpaper and style") {
            startSettingsPage(com.oneuiclone.home.settings.WallpaperStyleActivity::class.java, it)
        }
    }

    /** The long-press menu's Widgets: back to Home first (from the Apps screen or a folder), then the list at [pkg]. */
    private fun openWidgetsFor(pkg: String) {
        val fromApps = state.state == StateController.State.APPS
        val inFolder = folders.isOpen
        if (inFolder) folders.close()
        if (fromApps) state.goTo(StateController.State.HOME)
        if (!fromApps && !inFolder) { onWidgetsButton(pkg); return }
        root.postDelayed({ if (state.state == StateController.State.HOME && !state.isTransitioning && picker == null) onWidgetsButton(pkg) }, 400)
    }

    private fun onWidgetsButton(focusPackage: String? = null) {
        if (picker != null) return
        val page = workspace.currentPage
        edit.exit(keepBackground = true)
        background.set(BackgroundController.Kind.WIDGETS, 1f)
        homeLayer.animate().alpha(0f).setDuration(200).start()
        lateinit var wp: com.oneuiclone.home.widgets.WidgetPicker
        wp = com.oneuiclone.home.widgets.WidgetPicker(activity, dp, widgets,
            onPick = { info ->
                wp.dismiss()
                widgets.add(info) { id, i -> placeWidget(id, i, page) }
            },
            onClose = {
                picker = null
                homeLayer.animate().alpha(1f).setDuration(200).start()
                background.set(BackgroundController.Kind.WIDGETS, 0f)
            },
            focusPackage = focusPackage)
        overlay.addView(wp, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        wp.show()
        picker = wp
    }

    /**
     * Settings, Icons and Wallpaper and style share one task, so NEW_TASK alone would bring back whichever page was
     * left on top of it; CLEAR_TASK starts that task over with just the page that was tapped.
     */
    private fun startSettingsPage(page: Class<*>, options: android.os.Bundle?) {
        activity.startActivity(Intent(activity, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK), options)
    }

    /** Opened like an app (Home zooms out and back), in its own task so the home gesture closes it like one. */
    private fun onSettingsButton() {
        open("Settings", null, "Can't open settings") {
            startSettingsPage(com.oneuiclone.home.settings.SettingsActivity::class.java, it)
        }
    }

    private fun startTracking(toApps: Boolean) {
        tracking = true
        trackToApps = toApps
        state.begin(toApps)
    }

    private fun touchVertical(ev: MotionEvent): Boolean {
        vt?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (liftTracking) dragLift(ev.y) else if (tracking) {
                val d = if (trackToApps) downY - ev.y else ev.y - downY
                state.drag(d / dp.swipeProgressDistance)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (liftTracking) {
                    vt?.computeCurrentVelocity(1)
                    val vy = vt?.yVelocity ?: 0f
                    if (ev.actionMasked == MotionEvent.ACTION_CANCEL) { liftTracking = false; springLift(0f) }
                    else { dragLift(ev.y); releaseLift(if (liftFromAbove) vy else -vy) }
                }
                if (tracking) {
                    vt?.computeCurrentVelocity(1)
                    val vy = vt?.yVelocity ?: 0f
                    val toward = if (trackToApps) -vy else vy
                    state.release(if (ev.actionMasked == MotionEvent.ACTION_CANCEL) -2f else toward / dp.samsungPxScale)
                }
                tracking = false; consumed = false
                vt?.recycle(); vt = null
            }
        }
        return true
    }

    private fun expandNotifications() {
        try {
            val sb = activity.getSystemService("statusbar")
            sb.javaClass.getMethod("expandNotificationsPanel").invoke(sb)
            gestureHaptic()
        } catch (_: Throwable) {
        }
    }

    private fun onWindowVisibility(visibility: Int) {
        AnimLog.log("window visibility=$visibility")
        if (visibility != View.VISIBLE) homeHidden()
    }

    inner class RootLayout : FrameLayout(activity) {
        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(visibility)
            if (android.os.Build.VERSION.SDK_INT < 34 && isAttachedToWindow) onWindowVisibility(visibility)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0 && (w != oldw || h != oldh)) post { setupProfile(w, h) }
        }

        override fun dispatchDraw(canvas: android.graphics.Canvas) {
            val pic = pictureFrame
            if (pic == null) { super.dispatchDraw(canvas); return }
            val t = drawingTime
            drawPictureFrame(canvas, pic) { drawChild(canvas, it, t) }
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> peekLabels(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> peekLabels(false)
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
            (rewind == null && layoutPanel == null && interceptVertical(ev)) || super.onInterceptTouchEvent(ev)

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) { interceptVertical(ev); return true }
            if (!tracking && !consumed) {
                interceptVertical(ev)
                return true
            }
            return touchVertical(ev)
        }
    }

    /**
     * Hardware-safe, glass-aware capture of widget [appWidgetId] on Home so Set wallpaper and Wallpaper & style
     * previews can re-frost it live against any wallpaper.
     */
    fun widgetCapture(appWidgetId: Int): com.oneuiclone.home.widgets.WidgetManager.WidgetCapture? {
        if (!::workspace.isInitialized) return null
        for (p in 0 until workspace.childCount) {
            val page = workspace.getChildAt(p) as? ViewGroup ?: continue
            for (i in 0 until page.childCount) {
                val wc = page.getChildAt(i) as? com.oneuiclone.home.ui.WidgetContainer ?: continue
                if (wc.item.appWidgetId != appWidgetId || wc.width == 0 || wc.height == 0) continue
                val child = wc.getChildAt(0) ?: return null
                if (child is com.oneuiclone.home.widgets.WidgetManager.RoundedWidgetView) {
                    return child.capture(scale = 1f, pad = wc.paddingLeft, lift = wc.lift)
                }
                return try {
                    val w = child.width; val h = child.height
                    if (w == 0 || h == 0) return null
                    val noGlass = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    com.oneuiclone.home.ui.GlassPaint.withOverride(null, 1f) { child.draw(android.graphics.Canvas(noGlass)) }
                    val white = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
                    val withGlass = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    com.oneuiclone.home.ui.GlassPaint.withOverride(white, 1f) { child.draw(android.graphics.Canvas(withGlass)) }
                    val n = w * h
                    val p0 = IntArray(n); val p1 = IntArray(n)
                    noGlass.getPixels(p0, 0, w, 0, 0, w, h)
                    withGlass.getPixels(p1, 0, w, 0, 0, w, h)
                    var anyGlass = false
                    for (k in 0 until n) {
                        val a0 = p0[k] ushr 24; val a1 = p1[k] ushr 24
                        if (a1 > a0) { anyGlass = true; p1[k] = (a1 shl 24) or 0x00FFFFFF } else p1[k] = 0
                    }
                    val mask = if (anyGlass) android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).apply {
                        setPixels(p1, 0, w, 0, 0, w, h)
                    } else null
                    com.oneuiclone.home.widgets.WidgetManager.WidgetCapture(
                        content = noGlass, glassMask = mask, hasGlass = anyGlass, pad = wc.paddingLeft, lift = wc.lift,
                    )
                } catch (e: Exception) {
                    android.util.Log.w("OneUiHome", "widget capture failed", e)
                    null
                }
            }
        }
        return null
    }

    /**
     * Settings › Restore Home screen layout. Null when [snap] is of a space Home doesn't have loaded: one picked in
     * Settings only loads on the next resume, and until then [model] is still the space before it.
     */
    fun restoreLayout(snap: WorkspaceModel.Snapshot): Boolean? {
        val m = model?.takeIf { it.layoutId == snap.layoutId } ?: return null
        if (!m.restore(snap)) return false
        adaptModel(m)                                    // a snapshot from before halves / a hidden dock
        reflowGrid(m)
        bindWorkspace()
        return true
    }

    /** Memory is short: release warm Space wallpaper caches (rebuilt lazily on idle). */
    fun onTrimMemory(level: Int) {
        widgetGlass.onTrimMemory(level)
        com.oneuiclone.home.ui.WallpaperHistory.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
            com.oneuiclone.home.model.Layouts.trimThumbs()
        }
    }

    fun destroy() {
        dismissRewind()
        homeSwapAnim?.cancel()
        contentAnim?.cancel()
        root.removeCallbacks(settlePostSwapRun)
        root.removeCallbacks(deferredDynamicIcons)
        bgExecutor.shutdownNow()
        if (live?.get() === this) live = null
        leftPage?.destroy()
        // Statics and threads that would otherwise keep this Home (activity, views, bitmaps) alive after a recreate
        if (AppUpdate.onChanged === updateChanged) AppUpdate.onChanged = null
        com.oneuiclone.home.widgets.SplitLaunch.homeDestroyed(activity)
        BadgeService.removeListener(badgeListener)
        search?.shutdown()
        searchSources.shutdown()
        splashLook.shutdown()
        dropReturnPicture()
        pictureThread.shutdown()
        pictureFrame = null
        try { activity.unregisterReceiver(unlockReceiver) } catch (_: Exception) {}
        android.app.WallpaperManager.getInstance(activity).removeOnColorsChangedListener(wallpaperColorsListener)
        com.oneuiclone.home.widgets.BubblesWidget.prefs(activity).unregisterOnSharedPreferenceChangeListener(bubblesListener)
        shortcutLoader.destroy()
        backdropThread.quitSafely()
        wallpaper.destroy()
        widgetGlass.destroy()
        repo?.destroy()
    }
}
