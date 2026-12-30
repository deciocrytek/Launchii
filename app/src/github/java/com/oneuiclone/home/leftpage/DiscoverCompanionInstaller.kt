package com.oneuiclone.home.leftpage

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.oneuiclone.home.UpdateReceiver
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * In-app downloader & installer for Launchii's companion APKs from GitHub releases:
 * - [Target.DISCOVER_COMPANION]: `app.launchii.discover` (`LaunchiiDiscover.apk` on tag `discover-companion`)
 * - [Target.SKIPII]: `com.skipii` (`Skipii.apk` on `deciocrytek/Skipii` latest release)
 *
 * Uses the same verified-download + `PackageInstaller` session flow as `AppUpdate.kt`.
 */
object CompanionInstaller {
    private const val TAG = "CompanionInstaller"
    internal const val ACTION_RESULT = "app.launchii.COMPANION_INSTALL_RESULT"
    private const val EXTRA_TARGET = "target"

    enum class Target(
        val packageName: String,
        val apiUrl: String,
        val fallbackUrl: String,
        val assetName: String,
        val displayName: String,
    ) {
        DISCOVER_COMPANION(
            packageName = DiscoverOverlayClient.LAUNCHII_COMPANION_PKG,
            apiUrl = "https://api.github.com/repos/deciocrytek/Launchii/releases/tags/discover-companion",
            fallbackUrl = "https://github.com/deciocrytek/Launchii/releases/download/discover-companion/LaunchiiDiscover.apk",
            assetName = "LaunchiiDiscover.apk",
            displayName = "Launchii Discover",
        ),
        SKIPII(
            packageName = SkipiiFeedClient.SKIPII_PKG,
            apiUrl = "https://api.github.com/repos/deciocrytek/Skipii/releases/latest",
            fallbackUrl = "https://github.com/deciocrytek/Skipii/releases/latest/download/Skipii.apk",
            assetName = "Skipii.apk",
            displayName = "Skipii",
        ),
    }

    enum class Phase { Idle, Downloading, Installing, Installed, Failed }

    data class State(
        val phase: Phase = Phase.Idle,
        val progress: Float = 0f,
        val error: String? = null,
    )

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val states = mutableMapOf<Target, State>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var pendingPermissionTarget: Target? = null

    fun state(target: Target): State = synchronized(states) { states[target] ?: State() }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    private fun setState(target: Target, state: State) {
        synchronized(states) { states[target] = state }
        main.post { listeners.forEach { it() } }
    }

    fun onResumed(context: Context) {
        val t = pendingPermissionTarget ?: return
        pendingPermissionTarget = null
        if (context.packageManager.canRequestPackageInstalls()) {
            install(context, t)
        }
    }

    fun install(context: Context, target: Target) {
        val cur = state(target).phase
        if (cur == Phase.Downloading || cur == Phase.Installing) return
        val app = context.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            pendingPermissionTarget = target
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        setState(target, State(Phase.Downloading, 0f))
        io.execute {
            runCatching {
                val (url, size, sha256) = resolveAsset(target)
                val apk = download(app, target, url, size, sha256)
                setState(target, State(Phase.Installing, 1f))
                commit(app, target, apk)
            }.onFailure { e ->
                Log.w(TAG, "install ${target.displayName} failed", e)
                setState(target, State(Phase.Failed, 0f, e.message ?: "Download failed"))
            }
        }
    }

    internal fun onInstallResult(context: Context, intent: Intent) {
        val target = intent.getStringExtra(EXTRA_TARGET)?.let { runCatching { Target.valueOf(it) }.getOrNull() }
            ?: Target.DISCOVER_COMPANION
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm == null) {
                    setState(target, State(Phase.Failed, 0f, "Install confirmation missing"))
                    return
                }
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Log.i(TAG, "installed ${target.displayName}")
                setState(target, State(Phase.Installed, 1f))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                setState(target, State(Phase.Idle, 0f))
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install failed ($status)"
                Log.w(TAG, "install ${target.displayName} failed: $status $msg")
                setState(target, State(Phase.Failed, 0f, msg))
            }
        }
    }

    private data class AssetInfo(val url: String, val size: Long, val sha256: String?)

    private fun resolveAsset(target: Target): AssetInfo {
        val meta = runCatching {
            val c = open(target.apiUrl).apply { setRequestProperty("Accept", "application/vnd.github+json") }
            try {
                check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
                val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val assets = json.optJSONArray("assets") ?: return@runCatching null
                val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name") == target.assetName } ?: return@runCatching null
                val url = asset.optString("browser_download_url").ifBlank { return@runCatching null }
                val size = asset.optLong("size", -1L)
                val sha = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
                AssetInfo(url, size, sha)
            } finally {
                c.disconnect()
            }
        }.getOrNull()
        return meta ?: AssetInfo(target.fallbackUrl, -1L, null)
    }

    private fun download(app: Context, target: Target, url: String, expectedSize: Long, sha256: String?): File {
        val dir = File(app.cacheDir, "companions").apply { mkdirs() }
        val file = File(dir, target.assetName)
        val part = File(dir, target.assetName + ".part")
        val c = open(url)
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val total = expectedSize.takeIf { it > 0 } ?: c.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            var lastPct = -1
            part.outputStream().use { out ->
                c.inputStream.use { input ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        read += n
                        val pct = if (total > 0) ((read * 100) / total).toInt().coerceIn(0, 100) else 0
                        if (pct != lastPct) {
                            lastPct = pct
                            setState(target, State(Phase.Downloading, pct / 100f))
                        }
                    }
                }
            }
            check(read > 0L) { "Empty download" }
            check(expectedSize <= 0L || read == expectedSize) { "Incomplete download" }
            if (sha256 != null) {
                val got = digest.digest().joinToString("") { "%02x".format(it) }
                check(got.equals(sha256, ignoreCase = true)) { "Checksum mismatch" }
            }
        } finally {
            c.disconnect()
        }
        if (file.exists()) file.delete()
        check(part.renameTo(file)) { "Couldn't save APK" }
        return file
    }

    private fun commit(app: Context, target: Target, apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(target.packageName)
            setSize(apk.length())
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite(target.assetName, 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val resultIntent = Intent(app, UpdateReceiver::class.java)
                .setAction(ACTION_RESULT)
                .putExtra(EXTRA_TARGET, target.name)
            val pi = PendingIntent.getBroadcast(
                app,
                sessionId,
                resultIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pi.intentSender)
            session.close()
        } catch (e: Exception) {
            session.abandon()
            throw e
        }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Launchii")
    }
}
