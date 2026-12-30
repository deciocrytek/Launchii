package com.oneuiclone.home

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.Toast
import com.oneuiclone.home.model.WorkspaceModel

/**
 * Settings › Restart Launchii: ends the whole app (Home, Settings, the live wallpaper, the badge listener — all one
 * process) and opens a fresh Home, for when something is stuck.
 *
 * The process can't start its own replacement, so it hands that to [RestartActivity] in a separate `:restart`
 * process (the ProcessPhoenix way), which waits for this one to be gone, then opens Home and exits. Android
 * rebinds the live wallpaper on its own once its process dies.
 *
 * Android falls back to the built-in wallpaper if the wallpaper's process dies twice within 10 s
 * (WallpaperManagerService.MIN_WALLPAPER_CRASH_TIME), so a restart soon after the last death (an earlier restart or
 * a crash) waits until [GAP_MS] has passed.
 */
object Restart {
    private const val GAP_MS = 15_000L

    fun request(activity: Activity) {
        val app = activity.applicationContext
        val wait = (lastDeath(app) + GAP_MS - System.currentTimeMillis()).coerceIn(0L, GAP_MS)
        if (wait > 500) {
            Toast.makeText(app, "Restarting in ${(wait + 999) / 1000} s, so your wallpaper is kept", Toast.LENGTH_SHORT).show()
        }
        Handler(Looper.getMainLooper()).postDelayed({ go(activity, app) }, wait)
    }

    private fun go(activity: Activity, app: Context) {
        Thread {
            // Let pending writes land first: the Home layout and every preferences file.
            WorkspaceModel.flush()
            try {
                app.dataDir.resolve("shared_prefs").list()?.forEach { f ->
                    if (f.endsWith(".xml")) app.getSharedPreferences(f.removeSuffix(".xml"), Context.MODE_PRIVATE).edit().commit()
                }
            } catch (_: Exception) {}
            Handler(Looper.getMainLooper()).post {
                app.startActivity(Intent(app, RestartActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(RestartActivity.EXTRA_PID, Process.myPid()))
                if (!activity.isDestroyed) activity.finishAndRemoveTask()
                Runtime.getRuntime().exit(0)
            }
        }.start()
    }

    /** When the main process last ended (wall clock), or 0. */
    private fun lastDeath(context: Context): Long = try {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .getHistoricalProcessExitReasons(context.packageName, 0, 5)
            .filter { it.processName == context.packageName }
            .maxOfOrNull { it.timestamp } ?: 0L
    } catch (_: Exception) { 0L }
}

/** Runs in `:restart`: makes sure the old Launchii process is gone, opens Home, and ends itself. */
class RestartActivity : Activity() {
    companion object { const val EXTRA_PID = "pid" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, -1)
        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid)
        startActivity(Intent(this, LauncherActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
        Runtime.getRuntime().exit(0)
    }
}
