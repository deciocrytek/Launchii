package com.oneuiclone.home.model

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.oneuiclone.home.icons.DynamicCalendarIcon
import com.oneuiclone.home.icons.IconFactory
import com.oneuiclone.home.icons.IconPackManager
import com.oneuiclone.home.settings.Prefs
import java.text.Collator
import java.util.concurrent.Executors

/** Stable key for an app entry: component + user serial. */
data class AppKey(val component: ComponentName, val userSerial: Long) {
    fun flatten() = component.flattenToString() + "#" + userSerial

    companion object {
        fun parse(s: String): AppKey? {
            val i = s.lastIndexOf('#')
            if (i < 0) return null
            val cn = ComponentName.unflattenFromString(s.substring(0, i)) ?: return null
            return AppKey(cn, s.substring(i + 1).toLongOrNull() ?: return null)
        }
    }
}

class AppInfo(
    val key: AppKey,
    val user: UserHandle,
    val label: String,
    /** Home screen / folder icon (themed when theme icons are on). */
    var icon: Bitmap,
    val activityInfo: LauncherActivityInfo,
    /** Apps screen icon: always the app's own colours, even with theme icons on. */
    val drawerIcon: Bitmap = icon,
    /**
     * In a closed folder's preview: [icon], but for the see-through themes (Frosted, Clear Colour) the symbol alone
     * (Minimal, Minimal Colour), so the folder's own glass is the only plate there (user, 0.238), with the icons'
     * faint contour along each app's edge when Icon contour is on (user, 0.250).
     */
    val previewIcon: Bitmap = icon,
    /** True when this individual icon needs blurred wallpaper glass behind it (e.g. unthemed pack app completed with a glass Launchii theme). */
    val needsPlateGlass: Boolean = false,
    /** Application-level label when it differs from [label] (e.g. "Bank of America" when the launcher activity is "BofA"). */
    val appLabel: String? = null,
    /** The settings the icons were drawn with ([AppRepository.IconSpec]); null for ones from before it. */
    val spec: AppRepository.IconSpec? = null,
)

/**
 * Loads all launchable activities for every profile, renders One UI icons off the main thread, and
 * keeps them in memory (icons are pre-baked so drawing never re-applies mask/emboss).
 */
class AppRepository(private val context: Context, private val iconFactory: IconFactory, var iconSizePx: Int) {

    /**
     * Everything an icon is drawn from (0.362): the size, dark mode, the theme settings, the statics a space keeps
     * ([com.oneuiclone.home.icons.RenderScope]) and the palette colour when the theme takes it. Icons drawn for one
     * are kept per spec ([cache]), so a space switch back to a look already drawn needs no redraw, and the other
     * spaces' Home icons are drawn ahead ([prerender]).
     */
    data class IconSpec(
        val size: Int, val night: Boolean, val themed: Boolean, val themeAll: Boolean, val plateAlpha: Float,
        val dark: Boolean, val minimal: Boolean, val look: String, val mode: String, val pack: String,
        val maskUnthemed: Boolean, val fallback: IconFactory.PackFallback,
        val scope: com.oneuiclone.home.icons.RenderScope, val accent: Int, val quiet: com.oneuiclone.home.icons.QuietStyle,
    )

    /** Icons drawn for a spec. */
    private class Rendered(val icon: Bitmap, val plain: Bitmap, val preview: Bitmap, val needsGlass: Boolean)

    /** Spec → app → its icons; the spec in use holds all apps, the others only what [retain] keeps. Guarded by itself. */
    private val cache = HashMap<IconSpec, HashMap<AppKey, Rendered>>()

    /**
     * The other spaces' specs and the apps on their Homes (set by Home): their icons are kept and drawn ahead; specs
     * not in it are let go once they aren't the one in use.
     */
    @Volatile var retain: Map<IconSpec, Set<AppKey>> = emptyMap()

    /** Recently active Spaces' specs → their Home keys (LRU of up to 4), so rapid switches never evict a Space just left. */
    private val recentRetain = LinkedHashMap<IconSpec, Set<AppKey>>(6, 0.75f, true)

    /** Monotonic generation bumped on every [reload] and [adopt] so stale background reloads abort and never overwrite a newer Space. */
    private val reloadGen = java.util.concurrent.atomic.AtomicInteger(0)

    /** Records [spec]'s Home [keys] so switching away before idle prep runs never evicts this Space's Home icons. */
    fun retainHomeKeys(spec: IconSpec, keys: Set<AppKey>) {
        if (keys.isEmpty()) return
        synchronized(cache) {
            recentRetain[spec] = HashSet(keys)
            while (recentRetain.size > Layouts.MAX) {
                val oldest = recentRetain.keys.firstOrNull() ?: break
                recentRetain.remove(oldest)
            }
        }
    }

    /** The spec the repository's own settings make now (statics as saved, read on this thread). */
    fun currentSpec(night: Boolean = iconFactory.isNight(), size: Int = iconSizePx, pack: String = iconPack): IconSpec =
        specOf(size, night, themedIcons, themeAllApps, plateAlpha, darkIcons, minimalIcons, iconLook, iconMode, pack,
            iconPackMaskUnthemed, packFallback, quietStyle, com.oneuiclone.home.icons.RenderScope(
                com.oneuiclone.home.icons.IconShape.current, com.oneuiclone.home.icons.IconShape.keepSquircle,
                IconFactory.comicBorder, IconFactory.iconShine, IconFactory.themeColor, IconFactory.themeGlyphDark,
                IconFactory.clearInstagramWhite))

    /** A spec from another space's settings ([p], read-only), at [size]. */
    fun specFor(p: Prefs, size: Int, night: Boolean = iconFactory.isNight()): IconSpec =
        specOf(size, night, p.themedIcons, p.themeAllApps, p.iconPlateAlpha, p.darkIcons, p.minimalIcons, p.iconLook, p.iconMode,
            p.iconPack, p.iconPackMaskUnthemed, com.oneuiclone.home.settings.IconThemeActivity.packFallback(p), p.quietStyle,
            com.oneuiclone.home.icons.RenderScope(p.iconShape, p.keepSquircle, p.comicBorder, p.iconShine, p.themeColor, p.themeGlyphDark, p.clearInstagramWhite))

    private fun specOf(size: Int, night: Boolean, themed: Boolean, themeAll: Boolean, plateAlpha: Float, dark: Boolean,
                       minimal: Boolean, look: String, mode: String, pack: String, mask: Boolean, fb: IconFactory.PackFallback,
                       quiet: com.oneuiclone.home.icons.QuietStyle, scope: com.oneuiclone.home.icons.RenderScope): IconSpec {
        // the colour palette only matters to themes that actually read system_accent1_400 (a wallpaper change mustn't
        // evict or redraw non-palette themes like Quiet, Puffy, Fluid, Glass, Minimal, Dark, etc.)
        val palette = scope.themeColor == 0 && (
            (pack.isEmpty() && IconFactory.usesPalette(themed, dark, minimal, look)) ||
            (pack.isNotEmpty() && fb.enabled && IconFactory.usesPalette(fb.themed, fb.dark, fb.minimal, fb.look))
        )
        val accent = if (palette) try { context.getColor(android.R.color.system_accent1_400) } catch (_: Exception) { 0 } else 0
        val effectiveQuiet = if (look == IconFactory.LOOK_QUIET) quiet else com.oneuiclone.home.icons.QuietStyle()
        return IconSpec(size, night, themed, themeAll, plateAlpha, dark, minimal, look, mode, pack, mask, fb, scope, accent, effectiveQuiet)
    }

    /** One UI "theme icons" (colour palette icons). */
    @Volatile var themedIcons = false
    /** Also theme apps without a monochrome layer (tonal recolour, see IconFactory.createTonal). */
    @Volatile var themeAllApps = true
    /** Dark icons for every app (IconFactory.createDark). */
    @Volatile var darkIcons = false
    /** Minimal icons: the themed glyph alone (IconFactory.homeIcon). */
    @Volatile var minimalIcons = false
    /** Dot, Prism or Stencil icons (IconFactory.homeIcon's look), or empty. */
    @Volatile var iconLook = ""
    /** Light or dark for Dot and Prism (IconFactory.MODE_*). */
    @Volatile var iconMode = com.oneuiclone.home.icons.IconFactory.MODE_AUTO
    /** The icon shape the icons were last cut to (IconFactory reads IconShape.current as it draws). */
    @Volatile var iconShape = com.oneuiclone.home.icons.IconShape.SQUIRCLE
    /** Whether Comic icons were last drawn with their ink border (IconFactory reads IconFactory.comicBorder as it draws). */
    @Volatile var comicBorder = true
    /** Whether the app's own icons were last drawn with their shine (IconFactory reads IconFactory.iconShine as it draws). */
    @Volatile var iconShine = true
    /** The Themed / Frosted colour the icons were last drawn in (IconFactory reads IconFactory.themeColor as it draws; 0 = palette). */
    @Volatile var themeColor = 0
    /** Whether Themed / Frosted centre symbols were last drawn in dark charcoal instead of white (IconFactory.themeGlyphDark). */
    @Volatile var themeGlyphDark = false
    /** Whether Instagram renders in classic frosted white in Clear Colour (IconFactory.clearInstagramWhite). */
    @Volatile var clearInstagramWhite = false
    @Volatile var quietStyle = com.oneuiclone.home.icons.QuietStyle()
    /** Glass icons: how opaque a themed icon's plate is (1 = solid). */
    @Volatile var plateAlpha = 1f
    /** Active third-party icon pack package name, or empty when using a built-in theme. */
    @Volatile var iconPack = ""
    /** Apply the third-party pack's own fallback mask (iconback/iconmask/iconupon/scale) to unthemed icons. */
    @Volatile var iconPackMaskUnthemed = false
    /** Optional Launchii first-party theme used to complete icons not covered by [iconPack]. */
    @Volatile var packFallback = IconFactory.PackFallback()
    /** Calendar date stamp (`year * 1000 + dayOfYear`) when icons were last rendered (refreshes dynamic calendar icons on day rollover). */
    @Volatile private var calendarDate = DynamicCalendarIcon.dateStamp()
    /** Set when the active icon pack itself is updated/removed so the next reload forces a full redraw. */
    @Volatile private var iconPackChanged = false

    interface Listener { fun onAppsChanged(apps: List<AppInfo>) }

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "app-loader").apply { priority = Thread.NORM_PRIORITY } }
    private val listeners = mutableListOf<Listener>()

    @Volatile var apps: List<AppInfo> = emptyList(); private set
    /** Packages installed, updated or changed since the reload before the one [apps] came from (main thread). */
    var lastChangedPackages: Set<String> = emptySet(); private set
    private val byKey = HashMap<AppKey, AppInfo>()

    /**
     * Packages whose icons must be drawn again on the next reload: an update can change the icon and keep the label,
     * which the cache check below can't see.
     */
    private val changedPkgs = HashSet<Pair<String, UserHandle?>>()
    private val reloadChanged = Runnable { reload() }

    /** A package changed: one reload for a burst of them (Play's auto-updates arrive one after another). */
    private fun packagesChanged(pkgs: Array<out String>?, user: UserHandle?, removed: Array<out String>? = null) {
        val activePack = iconPack
        var packTouched = false
        pkgs?.forEach {
            IconPackManager.invalidate(it)
            if (activePack.isNotEmpty() && it == activePack) packTouched = true
        }
        removed?.forEach {
            IconPackManager.invalidate(it)
            if (activePack.isNotEmpty() && it == activePack) packTouched = true
        }
        if (packTouched) iconPackChanged = true
        synchronized(changedPkgs) { pkgs?.forEach { changedPkgs += it to user } }
        main.removeCallbacks(reloadChanged)
        main.postDelayed(reloadChanged, 250)
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = packagesChanged(null, user, packageName?.let { arrayOf(it) })
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = packagesChanged(packageName?.let { arrayOf(it) }, user)
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = packagesChanged(packageName?.let { arrayOf(it) }, user)
        override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = packagesChanged(packageNames, user)
        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = packagesChanged(null, user, packageNames)
    }

    private val dateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshIfDateChanged()
        }
    }

    init {
        launcherApps.registerCallback(callback, main)
        context.registerReceiver(
            dateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
            Context.RECEIVER_EXPORTED,
        )
    }

    fun addListener(l: Listener) { listeners += l; if (apps.isNotEmpty()) l.onAppsChanged(apps) }

    fun get(key: AppKey): AppInfo? = synchronized(byKey) { byKey[key] }

    fun serialOf(user: UserHandle) = userManager.getSerialNumberForUser(user)

    fun findByPackage(pkg: String, user: UserHandle = Process.myUserHandle()): AppInfo? =
        apps.firstOrNull { it.key.component.packageName == pkg && it.user == user }

    /** Where an app missing from [apps] is (see [whereIs]). */
    sealed class Missing
    /** Uninstalled, or its profile is gone. */
    object Gone : Missing()
    /** Still installed, under another activity (an update renamed it). */
    class Moved(val key: AppKey) : Missing()
    /** Still installed but not listed for now: being updated, disabled, or its profile paused or locked. */
    object Away : Missing()

    fun whereIs(key: AppKey): Missing {
        val user = userManager.getUserForSerialNumber(key.userSerial) ?: return Gone
        if (!userManager.isUserUnlocked(user) || userManager.isQuietModeEnabled(user)) return Away
        val pkg = key.component.packageName
        val installed = try { launcherApps.getApplicationInfo(pkg, 0, user) != null }
            catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }
            catch (_: Exception) { return Away }
        if (!installed) return Gone
        return findByPackage(pkg, user)?.let { Moved(it.key) } ?: Away
    }

    /** Re-renders dynamic calendar icons when the local calendar date changed (midnight, manual date, or timezone change). */
    fun refreshIfDateChanged() {
        val today = DynamicCalendarIcon.dateStamp()
        if (today != calendarDate) reload()
    }

    /**
     * Copies cached icons from the previous spec for every app NOT in [changedPackages] into [currentSpec],
     * then reloads with [priorityKeys] so toggling a single-app style (like Instagram's Clear Colour icon)
     * redraws only that app instead of re-rendering every installed app.
     */
    fun invalidatePackages(changedPackages: Set<String>, priorityKeys: Set<AppKey> = emptySet()) {
        val prevSpec = synchronized(byKey) { apps.firstOrNull()?.spec }
        val nextSpec = currentSpec()
        if (prevSpec != null && prevSpec != nextSpec) {
            synchronized(cache) {
                val prevMap = cache[prevSpec]
                if (prevMap != null) {
                    val nextMap = cache.getOrPut(nextSpec) { HashMap() }
                    for ((k, rendered) in prevMap) {
                        if (k.component.packageName !in changedPackages && k !in nextMap) {
                            nextMap[k] = rendered
                        }
                    }
                }
            }
        }
        reload(force = false, priorityKeys = priorityKeys)
    }

    /**
     * [force]: re-render every icon. [priorityKeys]: when non-empty (e.g. a Space switch whose Home icons weren't
     * cached yet), renders those Home icons first in a fast Phase 1 (~20–60 ms) and publishes immediately so the
     * Space never shows another Space's icons while the remaining Apps-drawer icons finish in Phase 2.
     */
    fun reload(night: Boolean = iconFactory.isNight(), force: Boolean = false, priorityKeys: Set<AppKey> = emptySet()) {
        val size = iconSizePx
        val gen = reloadGen.incrementAndGet()
        worker.execute {
            if (gen != reloadGen.get()) return@execute
            val today = DynamicCalendarIcon.dateStamp()
            var activePack = iconPack
            var forceAll = force || iconPackChanged
            iconPackChanged = false
            if (activePack.isNotEmpty() && !IconPackManager.isInstalled(context, activePack)) {
                IconPackManager.invalidate(activePack)
                Prefs(context).iconPack = ""
                iconPack = ""
                activePack = ""
                forceAll = true
            }
            val dateChanged = today != calendarDate
            calendarDate = today
            val activePackObj = if (dateChanged && !forceAll && activePack.isNotEmpty()) {
                IconPackManager.load(context, activePack, IconFactory.lookNight(iconMode, night))
            } else null

            val spec = currentSpec(night, size, activePack)
            val changedNow = synchronized(changedPkgs) { HashSet(changedPkgs) }
            synchronized(cache) {
                when {
                    forceAll -> cache.clear()
                    // a new day: other specs' calendar icons are stale; they're drawn ahead again
                    dateChanged -> cache.keys.retainAll { it == spec }
                    changedNow.isNotEmpty() -> cache.values.forEach { m -> m.keys.removeAll { k -> changedNow.any { it.first == k.component.packageName } } }
                }
                // keep specs in [retain] plus the last 4 visited Spaces ([recentRetain]), trimmed to their Home apps
                val keep = HashMap<IconSpec, MutableSet<AppKey>>()
                for ((sp, ks) in retain) keep.getOrPut(sp) { HashSet() } += ks
                for ((sp, ks) in recentRetain) keep.getOrPut(sp) { HashSet() } += ks
                cache.keys.retainAll { it == spec || it in keep }
                for ((sp, m) in cache) if (sp != spec) keep[sp]?.let { keys -> m.keys.retainAll(keys) }
            }
            val cachedFor = synchronized(cache) { cache[spec]?.let { HashMap(it) } ?: HashMap() }
            val old = synchronized(byKey) { HashMap(byKey) }

            // Phase 1 (fast path for uncached Space switches): render only the active Space's Home icons first
            // (~5–25 icons) and publish right away so Home slides in with its real icons in ~25–60 ms.
            if (priorityKeys.isNotEmpty() && old.isNotEmpty() && !forceAll && !dateChanged && changedNow.isEmpty()) {
                val missing = priorityKeys.filter { k ->
                    val prev = old[k]
                    prev != null && !(prev.icon.width == size && prev.spec == spec) && k !in cachedFor
                }
                if (missing.isNotEmpty()) {
                    com.oneuiclone.home.icons.RenderScope.with(spec.scope) {
                        for (k in missing) {
                            if (gen != reloadGen.get()) return@with
                            val prev = old[k] ?: continue
                            val r = render(prev.activityInfo, prev.user, k.component.packageName, spec)
                            cachedFor[k] = r
                            synchronized(cache) { cache.getOrPut(spec) { HashMap() }[k] = r }
                        }
                    }
                    if (gen != reloadGen.get()) return@execute
                    val currentApps = apps
                    if (currentApps.isNotEmpty()) {
                        val fastOut = currentApps.map { a ->
                            cachedFor[a.key]?.let { r -> AppInfo(a.key, a.user, a.label, r.icon, a.activityInfo, r.plain, r.preview, r.needsGlass, a.appLabel, spec) } ?: a
                        }
                        main.post {
                            if (gen != reloadGen.get()) return@post
                            synchronized(byKey) { byKey.clear(); fastOut.forEach { byKey[it.key] = it } }
                            apps = fastOut
                            lastChangedPackages = emptySet()
                            listeners.forEach { it.onAppsChanged(fastOut) }
                        }
                    }
                }
            }

            if (gen != reloadGen.get()) return@execute
            val collator = Collator.getInstance()
            val result = ArrayList<AppInfo>()
            val changed = synchronized(changedPkgs) { HashSet(changedPkgs).also { changedPkgs.clear() } }
            val thread = Thread.currentThread()
            val prevPriority = thread.priority
            // Lower priority when finishing Phase 2 behind an already-visible Space so UI animations stay silky.
            if (priorityKeys.isNotEmpty()) thread.priority = Thread.NORM_PRIORITY - 1
            try {
                com.oneuiclone.home.icons.RenderScope.with(spec.scope) {
                    for (user in userManager.userProfiles) {
                        val serial = userManager.getSerialNumberForUser(user)
                        for (info in launcherApps.getActivityList(null, user)) {
                            if (gen != reloadGen.get()) return@with
                            if (info.componentName.packageName == context.packageName) continue
                            val key = AppKey(info.componentName, serial)
                            val prev = old[key]
                            val pkg = info.componentName.packageName
                            val label = info.label.toString()
                            val calendarRefresh = dateChanged && (
                                DynamicCalendarIcon.isCandidatePackage(pkg) ||
                                    (activePackObj != null && activePackObj.filter.calendarCandidates(pkg, info.componentName.className, 1).isNotEmpty())
                            )
                            // drawn again: the app changed, its calendar date did, or everything must be
                            val fresh = forceAll || calendarRefresh || (pkg to user) in changed
                            val kept = prev != null && prev.icon.width == size && prev.spec == spec && prev.label == label && !fresh
                            val appLabel = if (kept) prev!!.appLabel else try {
                                info.applicationInfo.loadLabel(context.packageManager)
                                    ?.toString()?.trim()?.takeIf { it.isNotEmpty() && !it.equals(label, ignoreCase = true) }
                            } catch (_: Exception) { null }
                            val hit = if (kept || fresh) null else cachedFor[key]
                            val r = when {
                                kept -> Rendered(prev!!.icon, prev.drawerIcon, prev.previewIcon, prev.needsPlateGlass)
                                hit != null -> hit
                                else -> render(info, user, pkg, spec)
                            }
                            if (gen != reloadGen.get()) return@with
                            // (kept ones too: once another space is in use, this one's Home icons are kept from here)
                            synchronized(cache) { cache.getOrPut(spec) { HashMap() }[key] = r }
                            result += AppInfo(key, user, label, r.icon, info, r.plain, r.preview, r.needsGlass, appLabel, spec)
                        }
                    }
                }
            } finally {
                thread.priority = prevPriority
            }
            if (gen != reloadGen.get()) return@execute
            result.sortWith { a, b -> collator.compare(a.label, b.label) }
            main.post {
                // Re-check generation on the main thread so a stale reload can never overwrite a newer Space.
                if (gen != reloadGen.get()) return@post
                synchronized(byKey) {
                    byKey.clear()
                    result.forEach { byKey[it.key] = it }
                }
                apps = result
                lastChangedPackages = changed.mapTo(HashSet()) { it.first }
                listeners.forEach { it.onAppsChanged(result) }
            }
        }
    }

    /** One app's icons drawn for [spec] (the statics as this thread sees them: see [prerender]). */
    private fun render(info: LauncherActivityInfo, user: UserHandle, pkg: String, spec: IconSpec): Rendered {
        val size = spec.size; val night = spec.night
        val raw = DynamicCalendarIcon.loadOrDefault(context, info, context.resources.displayMetrics.densityDpi)
        val d = if (user == Process.myUserHandle()) raw else context.packageManager.getUserBadgedIcon(raw, user)
        val fb = spec.fallback
        val activePack = spec.pack
        val themedIcons = spec.themed; val themeAllApps = spec.themeAll; val plateAlpha = spec.plateAlpha
        val darkIcons = spec.dark; val minimalIcons = spec.minimal; val iconLook = spec.look; val iconMode = spec.mode
        val rendered = iconFactory.homeIconResult(d, size, night, themedIcons, themeAllApps, plateAlpha, darkIcons, pkg, minimalIcons, iconLook, iconMode, activePack, info.componentName, user, fb, spec.maskUnthemed, spec.quiet)
        // the see-through themes' folder previews: the symbol alone (see AppInfo.previewIcon)
        // Puffy: the sticker alone on the folder's smoked glass (no added contour: it has its own rim)
        val preview = if (activePack.isNotEmpty()) {
            if (rendered.needsGlass && fb.enabled) {
                if (fb.look == com.oneuiclone.home.icons.IconFactory.LOOK_PUFFY) iconFactory.puffyPreview(d, size, pkg)
                else when {
                    fb.look == com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR -> iconFactory.clearPreview(d, size, night, themeAllApps, pkg, iconMode)
                    fb.look.isEmpty() && fb.plateAlpha < 1f -> iconFactory.frostedPreview(d, size, night, themeAllApps, pkg)
                    else -> null
                }?.let { iconFactory.withContour(it) }
            } else null
        } else if (themedIcons && !darkIcons && !minimalIcons && iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_PUFFY)
            iconFactory.puffyPreview(d, size, pkg) else when {
            !themedIcons || darkIcons || minimalIcons -> null
            iconLook == com.oneuiclone.home.icons.IconFactory.LOOK_CLEAR_COLOUR -> iconFactory.clearPreview(d, size, night, themeAllApps, pkg, iconMode)
            iconLook.isEmpty() && plateAlpha < 1f -> iconFactory.frostedPreview(d, size, night, themeAllApps, pkg)
            else -> null
        }?.let { iconFactory.withContour(it) }      // a faint edge round each app in the folder, no plate
        return Rendered(rendered.icon, rendered.plain, preview ?: rendered.icon, rendered.needsGlass)
    }

    /**
     * Main thread: the apps in [spec]'s cache take its icons now (a space switch to a look drawn before or ahead), and
     * listeners hear at once. False when nothing is cached for it; then [reload] has to draw them. Call [reload] after
     * either way for the apps not cached (the Apps screen's).
     */
    fun adopt(spec: IconSpec): Boolean {
        val m = synchronized(cache) { cache[spec]?.let { HashMap(it) } } ?: return false
        if (m.isEmpty() || apps.isEmpty()) return false
        // Invalidate any in-flight reload from an earlier Space so it aborts and cannot overwrite these icons.
        reloadGen.incrementAndGet()
        iconSizePx = spec.size
        val out = apps.map { a ->
            m[a.key]?.let { r -> AppInfo(a.key, a.user, a.label, r.icon, a.activityInfo, r.plain, r.preview, r.needsGlass, a.appLabel, spec) } ?: a
        }
        synchronized(byKey) { byKey.clear(); out.forEach { byKey[it.key] = it } }
        apps = out
        lastChangedPackages = emptySet()
        listeners.forEach { it.onAppsChanged(out) }
        return true
    }

    /** Whether [adopt] has icons ready for [spec] (and for all of [keys] when supplied). */
    fun canAdopt(spec: IconSpec, keys: Collection<AppKey> = emptyList()): Boolean {
        if (apps.isEmpty()) return false
        return synchronized(cache) {
            val m = cache[spec] ?: return false
            if (keys.isEmpty()) m.isNotEmpty() else keys.all { it in m || get(it) == null }
        }
    }

    /** Whether every currently loaded app already has its icon rendered for [spec]. */
    fun hasAllCached(spec: IconSpec): Boolean {
        val list = apps
        if (list.isEmpty()) return false
        return synchronized(cache) {
            val m = cache[spec] ?: return false
            m.size >= list.size && list.all { it.key in m }
        }
    }

    /**
     * Background: draws [keys]' icons for another space's [spec] (its statics in place on the worker only), so
     * switching to it shows them at once ([adopt]). Apps already drawn for it are skipped. Runs behind any reload.
     */
    fun prerender(spec: IconSpec, keys: Collection<AppKey>) {
        val gen = reloadGen.get()
        worker.execute {
            if (gen != reloadGen.get() || spec == currentSpec()) return@execute
            val todo = synchronized(cache) { val m = cache[spec]; keys.filter { m?.containsKey(it) != true } }
            if (todo.isEmpty()) return@execute
            val thread = Thread.currentThread()
            val prevPriority = thread.priority
            thread.priority = Thread.NORM_PRIORITY - 1
            try {
                val t0 = android.os.SystemClock.uptimeMillis()
                var n = 0
                com.oneuiclone.home.icons.RenderScope.with(spec.scope) {
                    for (k in todo) {
                        if (gen != reloadGen.get()) return@with
                        val a = get(k) ?: continue
                        val r = try { render(a.activityInfo, a.user, k.component.packageName, spec) } catch (e: Exception) {
                            android.util.Log.w("OneUiHome", "prerender ${k.component.packageName} failed: $e"); continue
                        }
                        synchronized(cache) { cache.getOrPut(spec) { HashMap() }[k] = r }
                        n++
                    }
                }
                if (gen != reloadGen.get()) return@execute
                android.util.Log.i("OneUiHome", "space icons: drew $n ahead in ${android.os.SystemClock.uptimeMillis() - t0} ms")
            } finally {
                thread.priority = prevPriority
            }
        }
    }

    /** Re-render all icons (size, dark mode change). */
    fun invalidateIcons(newSize: Int, force: Boolean = true, priorityKeys: Set<AppKey> = emptySet()) {
        iconSizePx = newSize
        reload(force = force, priorityKeys = priorityKeys)
    }

    fun destroy() {
        main.removeCallbacks(reloadChanged)
        try { context.unregisterReceiver(dateReceiver) } catch (_: Exception) {}
        launcherApps.unregisterCallback(callback)
        worker.shutdownNow()
    }
}
