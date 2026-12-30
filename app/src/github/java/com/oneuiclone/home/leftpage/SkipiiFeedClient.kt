package com.oneuiclone.home.leftpage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import org.json.JSONArray
import java.util.Locale

/**
 * IPC client for Skipii's read-only Home feed provider (`content://com.skipii.homefeed`).
 */
object SkipiiFeedClient {
    private const val TAG = "SkipiiFeedClient"
    const val SKIPII_PKG = "com.skipii"
    private const val AUTHORITY = "com.skipii.homefeed"
    private val providerUri: Uri get() = Uri.parse("content://$AUTHORITY")
    private const val EXTRA_OPEN_SEARCH = "com.skipii.widget.SEARCH"

    data class Video(
        val id: String,
        val title: String,
        val channel: String,
        val channelUrl: String?,
        val thumbnail: String?,
        val avatar: String?,
        val durationSec: Long,
        val views: Long,
        val uploaded: String?,
        val live: Boolean,
        val upcoming: Boolean,
        val startsAt: Long,
        val resumeRatio: Float,
    )

    data class Chip(val title: String, val token: String?)

    data class Status(
        val installed: Boolean,
        val providerAvailable: Boolean,
        val signedIn: Boolean = false,
        val guest: Boolean = false,
        val accountName: String? = null,
        val accountAvatar: String? = null,
        val version: String? = null,
    )

    data class FeedResponse(
        val ok: Boolean,
        val installed: Boolean = true,
        val providerAvailable: Boolean = true,
        val signedIn: Boolean = false,
        val guest: Boolean = false,
        val accountName: String? = null,
        val accountAvatar: String? = null,
        val videos: List<Video> = emptyList(),
        val chips: List<Chip> = emptyList(),
        val next: String? = null,
        val error: String? = null,
    )

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SKIPII_PKG, 0)
        true
    } catch (_: Exception) {
        false
    }

    fun hasProvider(context: Context): Boolean =
        context.packageManager.resolveContentProvider(AUTHORITY, 0) != null

    fun status(context: Context): Status {
        if (!isInstalled(context)) return Status(installed = false, providerAvailable = false)
        if (!hasProvider(context)) return Status(installed = true, providerAvailable = false)
        return try {
            val b = context.contentResolver.call(providerUri, "status", null, null)
            if (b == null || !b.getBoolean("ok", false)) {
                Status(installed = true, providerAvailable = true)
            } else {
                Status(
                    installed = true,
                    providerAvailable = true,
                    signedIn = b.getBoolean("signedIn", false),
                    guest = b.getBoolean("guest", false),
                    accountName = b.getString("accountName"),
                    accountAvatar = b.getString("accountAvatar"),
                    version = b.getString("version"),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "status failed: ${e.message}")
            Status(installed = true, providerAvailable = true)
        }
    }

    fun loadHome(
        context: Context,
        next: String? = null,
        chipToken: String? = null,
        fresh: Boolean = false,
        allowTop: Boolean = false,
    ): FeedResponse {
        if (!isInstalled(context)) {
            return FeedResponse(ok = false, installed = false, providerAvailable = false)
        }
        if (!hasProvider(context)) {
            return FeedResponse(ok = false, installed = true, providerAvailable = false)
        }
        return try {
            val args = Bundle().apply {
                if (next != null) putString("next", next)
                if (chipToken != null) putString("chipToken", chipToken)
                putBoolean("fresh", fresh)
                putBoolean("allowTop", allowTop)
            }
            val b = context.contentResolver.call(providerUri, "home", null, args)
                ?: return FeedResponse(ok = false, error = "Skipii didn't respond")
            val ok = b.getBoolean("ok", false)
            if (!ok) {
                return FeedResponse(
                    ok = false,
                    signedIn = b.getBoolean("signedIn", false),
                    guest = b.getBoolean("guest", false),
                    error = b.getString("error") ?: "Couldn't load Skipii feed",
                )
            }
            val videos = parseVideos(b.getString("videosJson"))
            val chips = parseChips(b.getString("chipsJson"))
            FeedResponse(
                ok = true,
                signedIn = b.getBoolean("signedIn", false),
                guest = b.getBoolean("guest", false),
                accountName = b.getString("accountName"),
                accountAvatar = b.getString("accountAvatar"),
                videos = videos,
                chips = chips,
                next = b.getString("next"),
            )
        } catch (e: Exception) {
            Log.w(TAG, "loadHome failed", e)
            FeedResponse(ok = false, error = e.message ?: "Couldn't reach Skipii")
        }
    }

    fun openVideo(context: Context, videoId: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId"))
            .setPackage(SKIPII_PKG)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { openSkipii(context) }
    }

    fun openSearch(context: Context) {
        val intent = Intent()
            .setClassName(SKIPII_PKG, "com.decio.skipii.MainActivity")
            .putExtra(EXTRA_OPEN_SEARCH, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        runCatching { context.startActivity(intent) }
            .onFailure { openSkipii(context) }
    }

    fun openSkipii(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(SKIPII_PKG)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
        runCatching { context.startActivity(intent) }
    }

    fun formatDuration(sec: Long): String {
        if (sec <= 0L) return ""
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun formatMeta(v: Video): String {
        val parts = ArrayList<String>(3)
        if (v.channel.isNotBlank()) parts += v.channel
        if (v.views > 0L) {
            parts += if (v.live) "${formatCount(v.views)} watching"
            else if (v.upcoming) "${formatCount(v.views)} waiting"
            else "${formatCount(v.views)} views"
        }
        if (!v.uploaded.isNullOrBlank()) parts += v.uploaded
        return parts.joinToString(" · ")
    }

    private fun formatCount(n: Long): String = when {
        n >= 1_000_000_000L -> trimDecimal(n / 1_000_000_000.0) + "B"
        n >= 1_000_000L -> trimDecimal(n / 1_000_000.0) + "M"
        n >= 1_000L -> trimDecimal(n / 1_000.0) + "K"
        else -> n.toString()
    }

    private fun trimDecimal(v: Double): String {
        val s = if (v >= 10.0) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
        return s.removeSuffix(".0")
    }

    private fun parseVideos(json: String?): List<Video> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = JSONArray(json)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Video(
                id = o.optString("id"),
                title = o.optString("title"),
                channel = o.optString("channel"),
                channelUrl = o.optString("channelUrl").takeIf { it.isNotBlank() && it != "null" },
                thumbnail = o.optString("thumbnail").takeIf { it.isNotBlank() && it != "null" },
                avatar = o.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
                durationSec = o.optLong("durationSec", 0L),
                views = o.optLong("views", 0L),
                uploaded = o.optString("uploaded").takeIf { it.isNotBlank() && it != "null" },
                live = o.optBoolean("live", false),
                upcoming = o.optBoolean("upcoming", false),
                startsAt = o.optLong("startsAt", 0L),
                resumeRatio = o.optDouble("resumeRatio", 0.0).toFloat().coerceIn(0f, 1f),
            )
        }
    }

    private fun parseChips(json: String?): List<Chip> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = JSONArray(json)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Chip(
                title = o.optString("title"),
                token = o.optString("token").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    }
}
