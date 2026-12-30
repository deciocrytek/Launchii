package com.oneuiclone.home.model

import android.app.ActivityOptions
import android.content.Context
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock

/**
 * Launch options through which Android says when an app is about to show (0.399). WM sends a custom-animation launch's
 * start callback from Transition.onTransitionReady, as it hands the finished first frame to System UI's animation. Only
 * a Bundle key, no hidden API, as SplitLaunch does for the end of a transition. The animation itself (none, resource 0)
 * is not used for an app launch, so the app opens with Android's own as usual; that's only so with Shell transitions
 * (Android 14+), and on Android 13 the options would switch the animation off, so there are none there.
 */
object ArrivalSignal {
    val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /** [onArrival] gets the uptime of the signal, once, on a binder thread. Null where it isn't [supported]. */
    fun options(context: Context, onArrival: (Long) -> Unit): Bundle? {
        if (!supported) return null
        return ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle().apply {
            putBinder(KEY_START_LISTENER, object : Binder(REMOTE_CALLBACK) {
                private var told = false
                override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                    if (code != IBinder.FIRST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
                    val now = SystemClock.uptimeMillis()          // IRemoteCallback.sendResult
                    synchronized(this) { if (told) return true; told = true }
                    onArrival(now)
                    return true
                }
            })
        }
    }

    /** A widget click's own options ([base]: how its PendingIntent may start) with [signal]'s callback added. */
    fun merge(base: Bundle?, signal: Bundle?): Bundle? {
        if (signal == null) return base
        if (base == null) return signal
        return Bundle(base).apply {
            for (k in KEYS) if (signal.containsKey(k)) {
                @Suppress("DEPRECATION")
                when (val v = signal.get(k)) {
                    is Int -> putInt(k, v)
                    is String -> putString(k, v)
                    is IBinder -> putBinder(k, v)
                }
            }
        }
    }

    private const val KEY_START_LISTENER = "android:activity.animStartListener"
    private const val REMOTE_CALLBACK = "android.os.IRemoteCallback"
    private val KEYS = listOf("android:activity.packageName", "android:activity.animType",
        "android:activity.animEnterRes", "android:activity.animExitRes", KEY_START_LISTENER)
}
