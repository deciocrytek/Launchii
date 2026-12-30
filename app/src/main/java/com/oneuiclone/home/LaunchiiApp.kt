package com.oneuiclone.home

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View

/**
 * Every Launchii screen is laid out left-to-right, whatever the phone's language. Home and Settings place their
 * views at measured left/top spots (FrameLayout margins, cell lefts), and in an Arabic or Hebrew phone Android
 * mirrors those: the dock slid right and the Search pill went off-screen (Pixel 7 Pro in Arabic, 2026-11-30).
 * The words are English anyway. Text still runs in its own direction (app names in Arabic read right-to-left),
 * and Home's widgets are set back to the phone's direction in WidgetManager.
 */
class LaunchiiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.oneuiclone.home.settings.Prefs.migrate(getSharedPreferences("home_settings", MODE_PRIVATE))
        com.oneuiclone.home.ui.onlineSearch?.names(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                activity.window?.peekDecorView()?.layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
