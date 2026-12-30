package com.oneuiclone.home.model

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.oneuiclone.home.ui.SearchAnswers
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.Reader
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Fetches and caches each installed app's Google Play Store title so apps whose launcher label is shortened or
 * branded differently (e.g. "BofA" vs "Bank of America Mobile Banking") can always be found by their Play Store name.
 *
 * Titles are persisted in SharedPreferences and refreshed only for newly installed/updated apps, after [REFRESH_MS],
 * or when the phone's locale changes. Apps absent from Play Store (HTTP 404, such as system or sideloaded apps) are
 * remembered in [checked] so they aren't re-queried on every launch.
 */
internal class PlayStoreNames private constructor(private val appContext: Context) : StoreNames {

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val coordinator = Executors.newSingleThreadExecutor { r ->
        Thread(r, "play-names-coord").apply { priority = Thread.NORM_PRIORITY - 2 }
    }
    private val workers = Executors.newFixedThreadPool(WORKERS) { r ->
        Thread(r, "play-names-fetch").apply { priority = Thread.NORM_PRIORITY - 2 }
    }

    private val names = ConcurrentHashMap<String, String>()
    private val checked = ConcurrentHashMap<String, Long>()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val versionCounter = AtomicLong(0L)

    @Volatile private var loaded = false
    @Volatile private var cachedLocale = ""
    @Volatile private var hasPending = false
    @Volatile private var retryAfterMs = 0L

    /** Monotonic counter incremented whenever the cached names map changes. */
    override val version: Long get() = versionCounter.get()

    init {
        coordinator.execute { loadFromDisk() }
    }

    /** Cached Play Store title for [pkg], or null if unknown / not listed on Play Store. */
    override fun get(pkg: String): String? = names[pkg]

    override fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    override fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /**
     * Immediately caches a Play Store [title] discovered outside the background sync (e.g. from live Play Store hero
     * search in AppsSearch), making it searchable right away and persisting it to disk.
     */
    override fun remember(pkg: String, title: String) {
        val clean = title.trim()
        if (pkg.isEmpty() || clean.isEmpty()) return
        val prev = names.put(pkg, clean)
        checked[pkg] = System.currentTimeMillis()
        if (prev != clean) {
            versionCounter.incrementAndGet()
            notifyListeners()
        }
        coordinator.execute {
            ensureLoaded()
            if (cachedLocale.isEmpty()) cachedLocale = Locale.getDefault().toLanguageTag()
            saveToDisk()
        }
    }

    /**
     * Ensures every package in [packages] has a fresh Play Store lookup cached. Packages in [forcePackages] (newly
     * installed or updated) are always re-checked; uninstalled packages are pruned from the cache.
     */
    override fun sync(packages: Collection<String>, forcePackages: Set<String>) {
        val snapshot = packages.filterTo(LinkedHashSet()) { it.isNotEmpty() }
        if (snapshot.isEmpty()) return
        val forced = if (forcePackages.isEmpty()) emptySet() else HashSet(forcePackages)
        coordinator.execute { runSync(snapshot, forced) }
    }

    /**
     * Cheap main-thread resume hook: does nothing unless a previous sync was deferred (e.g. offline or rate-limited)
     * and the retry cooldown has elapsed.
     */
    override fun syncIfNeeded(packages: () -> Collection<String>) {
        if (!hasPending || System.currentTimeMillis() < retryAfterMs) return
        val list = packages()
        if (list.isNotEmpty()) sync(list)
    }

    private fun ensureLoaded() {
        if (!loaded) loadFromDisk()
    }

    private fun loadFromDisk() {
        if (loaded) return
        loaded = true
        try {
            cachedLocale = prefs.getString(KEY_LOCALE, "") ?: ""
            var any = false
            prefs.getString(KEY_NAMES, null)?.let { JSONObject(it) }?.let { obj ->
                for (k in obj.keys()) {
                    val v = obj.optString(k, "").trim()
                    if (v.isNotEmpty()) {
                        names.putIfAbsent(k, v)
                        any = true
                    }
                }
            }
            prefs.getString(KEY_CHECKED, null)?.let { JSONObject(it) }?.let { obj ->
                for (k in obj.keys()) {
                    val t = obj.optLong(k, 0L)
                    if (t > 0L) checked.putIfAbsent(k, t)
                }
            }
            if (any) {
                versionCounter.incrementAndGet()
                notifyListeners()
            }
        } catch (_: Exception) {
            // corrupt prefs: start fresh
        }
    }

    private fun saveToDisk() {
        try {
            val namesJson = JSONObject()
            for ((k, v) in names) namesJson.put(k, v)
            val checkedJson = JSONObject()
            for ((k, v) in checked) checkedJson.put(k, v)
            prefs.edit()
                .putString(KEY_LOCALE, cachedLocale)
                .putString(KEY_NAMES, namesJson.toString())
                .putString(KEY_CHECKED, checkedJson.toString())
                .apply()
        } catch (_: Exception) {}
    }

    private fun notifyListeners() {
        if (listeners.isEmpty()) return
        main.post { listeners.forEach { it() } }
    }

    private fun runSync(allPackages: Set<String>, forcePackages: Set<String>) {
        ensureLoaded()
        val now = System.currentTimeMillis()
        val locale = Locale.getDefault().toLanguageTag()

        var prunedOrLocaleChanged = false
        if (cachedLocale.isEmpty()) {
            cachedLocale = locale
        } else if (cachedLocale != locale) {
            // Locale changed: refresh all packages lazily while keeping existing titles usable until overwritten.
            checked.clear()
            cachedLocale = locale
            prunedOrLocaleChanged = true
        }

        // Drop entries for uninstalled packages so the persisted cache stays bounded to installed apps.
        for (pkg in names.keys.toList()) {
            if (pkg !in allPackages) {
                names.remove(pkg)
                prunedOrLocaleChanged = true
            }
        }
        for (pkg in checked.keys.toList()) {
            if (pkg !in allPackages) {
                checked.remove(pkg)
                prunedOrLocaleChanged = true
            }
        }

        val stale = allPackages.filter { pkg ->
            pkg in forcePackages || (now - (checked[pkg] ?: 0L)) >= REFRESH_MS
        }
        if (stale.isEmpty()) {
            hasPending = false
            if (prunedOrLocaleChanged) saveToDisk()
            return
        }

        if (!isOnline() || (now < retryAfterMs && forcePackages.isEmpty())) {
            hasPending = true
            if (prunedOrLocaleChanged) saveToDisk()
            return
        }

        // Prioritize Play Store-installed apps first so user-downloaded apps (e.g. banking apps) land immediately.
        val pm = appContext.packageManager
        val queue = stale.sortedBy { pkg -> if (isFromPlayStore(pm, pkg)) 0 else 1 }

        val cursor = AtomicInteger(0)
        val aborted = AtomicBoolean(false)
        val consecutiveErrors = AtomicInteger(0)
        val hadError = AtomicBoolean(false)
        val dirtySinceSave = AtomicInteger(0)
        val anyNameChanged = AtomicBoolean(false)
        val workerCount = minOf(WORKERS, queue.size)
        val latch = CountDownLatch(workerCount)

        repeat(workerCount) {
            workers.execute {
                try {
                    while (!aborted.get()) {
                        val idx = cursor.getAndIncrement()
                        if (idx >= queue.size) break
                        val pkg = queue[idx]
                        when (val res = fetchTitle(pkg, locale)) {
                            is FetchResult.Found -> {
                                consecutiveErrors.set(0)
                                val prev = names.put(pkg, res.title)
                                checked[pkg] = System.currentTimeMillis()
                                if (prev != res.title) {
                                    versionCounter.incrementAndGet()
                                    anyNameChanged.set(true)
                                }
                                if (dirtySinceSave.incrementAndGet() % SAVE_BATCH == 0) {
                                    saveToDisk()
                                    if (anyNameChanged.getAndSet(false)) notifyListeners()
                                }
                            }
                            FetchResult.NotFound -> {
                                consecutiveErrors.set(0)
                                if (names.remove(pkg) != null) {
                                    versionCounter.incrementAndGet()
                                    anyNameChanged.set(true)
                                }
                                checked[pkg] = System.currentTimeMillis()
                                if (dirtySinceSave.incrementAndGet() % SAVE_BATCH == 0) {
                                    saveToDisk()
                                    if (anyNameChanged.getAndSet(false)) notifyListeners()
                                }
                            }
                            FetchResult.RateLimited -> {
                                hadError.set(true)
                                retryAfterMs = System.currentTimeMillis() + RATE_LIMIT_BACKOFF_MS
                                aborted.set(true)
                            }
                            FetchResult.Error -> {
                                hadError.set(true)
                                if (consecutiveErrors.incrementAndGet() >= MAX_CONSECUTIVE_ERRORS) {
                                    retryAfterMs = System.currentTimeMillis() + ERROR_BACKOFF_MS
                                    aborted.set(true)
                                }
                            }
                        }
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        try {
            latch.await()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            aborted.set(true)
        }

        hasPending = aborted.get() || hadError.get()
        if (dirtySinceSave.get() > 0 || prunedOrLocaleChanged) saveToDisk()
        if (anyNameChanged.get()) notifyListeners()
    }

    private fun isOnline(): Boolean = try {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) {
        true
    }

    private fun isFromPlayStore(pm: android.content.pm.PackageManager, pkg: String): Boolean = try {
        pm.getInstallSourceInfo(pkg).installingPackageName == PLAY_STORE_PKG
    } catch (_: Exception) {
        false
    }

    private sealed class FetchResult {
        class Found(val title: String) : FetchResult()
        object NotFound : FetchResult()
        object RateLimited : FetchResult()
        object Error : FetchResult()
    }

    private fun fetchTitle(pkg: String, locale: String): FetchResult {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://play.google.com/store/apps/details?id=" +
                URLEncoder.encode(pkg, "UTF-8") + "&hl=" + URLEncoder.encode(locale, "UTF-8"))
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            val host = conn.url?.host.orEmpty()
            if (!host.endsWith("play.google.com")) return FetchResult.Error
            when (code) {
                HttpURLConnection.HTTP_OK -> {
                    val title = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { parseTitle(it) }
                    if (title != null) FetchResult.Found(title) else FetchResult.Error
                }
                HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_GONE -> FetchResult.NotFound
                429, HttpURLConnection.HTTP_UNAVAILABLE -> FetchResult.RateLimited
                else -> FetchResult.Error
            }
        } catch (_: Exception) {
            FetchResult.Error
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        private const val PREFS_NAME = "play_store_names"
        private const val KEY_LOCALE = "locale"
        private const val KEY_NAMES = "names"
        private const val KEY_CHECKED = "checked"
        private const val PLAY_STORE_PKG = "com.android.vending"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36"
        private const val TIMEOUT_MS = 5000
        private const val WORKERS = 3
        private const val SAVE_BATCH = 8
        private const val MAX_CONSECUTIVE_ERRORS = 4
        private const val REFRESH_MS = 30L * 24 * 60 * 60 * 1000L
        private const val RATE_LIMIT_BACKOFF_MS = 10L * 60 * 1000L
        private const val ERROR_BACKOFF_MS = 2L * 60 * 1000L
        private const val CHUNK_SIZE = 8192
        private const val OVERLAP_SIZE = 512

        private val ITEMPROP_NAME = Regex("""itemprop="name"[^>]*>([^<]+)<""")
        private val OG_TITLE_1 = Regex("""<meta[^>]+property="og:title"[^>]+content="([^"]+)"""")
        private val OG_TITLE_2 = Regex("""<meta[^>]+content="([^"]+)"[^>]+property="og:title"""")
        private val PLAY_SUFFIX = Regex("""\s+[-–—]\s+[^-–—]*Google Play\s*$""", RegexOption.IGNORE_CASE)

        @Volatile private var instance: PlayStoreNames? = null

        fun get(context: Context): PlayStoreNames =
            instance ?: synchronized(this) {
                instance ?: PlayStoreNames(context.applicationContext).also { instance = it }
            }

        /** Extracts the app title from a Google Play Store details HTML string. */
        fun parseTitle(html: String): String? = parseTitle(StringReader(html))

        /**
         * Streams a Google Play Store details HTML document in fixed-size chunks with overlap, stopping as soon as
         * `itemprop="name"` is found (avoiding reading or buffering the entire ~1.2 MB page in memory). Falls back
         * to `og:title` (stripped of the localized "- Apps on Google Play" suffix) if `itemprop="name"` is absent.
         */
        fun parseTitle(reader: Reader): String? {
            val buf = CharArray(CHUNK_SIZE)
            var tail = ""
            var ogFallback: String? = null
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                val window = if (tail.isEmpty()) String(buf, 0, n) else tail + String(buf, 0, n)
                ITEMPROP_NAME.find(window)?.let { m ->
                    val title = SearchAnswers.unescapeHtml(m.groupValues[1]).trim()
                    if (title.isNotEmpty()) return title
                }
                if (ogFallback == null) {
                    val ogMatch = OG_TITLE_1.find(window) ?: OG_TITLE_2.find(window)
                    if (ogMatch != null) {
                        ogFallback = stripPlaySuffix(SearchAnswers.unescapeHtml(ogMatch.groupValues[1]))
                    }
                }
                tail = if (window.length > OVERLAP_SIZE) window.substring(window.length - OVERLAP_SIZE) else window
            }
            return ogFallback
        }

        internal fun stripPlaySuffix(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val stripped = PLAY_SUFFIX.replace(trimmed, "").trim()
            return stripped.ifEmpty { trimmed }
        }
    }
}
