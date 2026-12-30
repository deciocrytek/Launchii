package com.oneuiclone.home.leftpage

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import android.util.Log
import android.view.WindowManager

/**
 * Client for Google's `ILauncherOverlay` / `ILauncherOverlayCallback` minus-one protocol (v10 / cv19).
 *
 * Binds to the best available Discover bridge on the device:
 * 1. `app.launchii.discover` (Launchii's own 16 KB debuggable companion bridge, downloadable in-app)
 * 2. `app.lawnchair.lawnfeed` or `amirz.aidlbridge` (compatible third-party bridges if already installed)
 * 3. `com.google.android.googlequicksearchbox` directly (works on debug builds or privileged installs)
 */
class DiscoverOverlayClient(
    private val activity: Activity,
    private val onScrollChanged: (Float) -> Unit,
    private val onStatusChanged: (Boolean) -> Unit,
) {
    companion object {
        private const val TAG = "DiscoverOverlay"
        const val LAUNCHII_COMPANION_PKG = "app.launchii.discover"
        const val GOOGLE_PKG = "com.google.android.googlequicksearchbox"
        private val BRIDGE_CANDIDATES = listOf(
            LAUNCHII_COMPANION_PKG,
            "app.lawnchair.lawnfeed",
            "amirz.aidlbridge",
        )
        private const val ACTION_OVERLAY = "com.android.launcher3.WINDOW_OVERLAY"
        private const val DESCRIPTOR = "com.google.android.libraries.launcherclient.ILauncherOverlay"
        private const val CB_DESCRIPTOR = "com.google.android.libraries.launcherclient.ILauncherOverlayCallback"

        private const val TX_START_SCROLL = 1
        private const val TX_ON_SCROLL = 2
        private const val TX_END_SCROLL = 3
        private const val TX_WINDOW_ATTACHED = 4
        private const val TX_WINDOW_DETACHED = 5
        private const val TX_CLOSE_OVERLAY = 6
        private const val TX_ON_PAUSE = 7
        private const val TX_ON_RESUME = 8
        private const val TX_OPEN_OVERLAY = 9
        private const val TX_WINDOW_ATTACHED_2 = 14
        private const val TX_SET_ACTIVITY_STATE = 16
        private const val TX_OPEN_OVERLAY_BUNDLE = 18
        private const val TX_CLOSE_OVERLAY_BUNDLE = 19

        private const val CLIENT_OPTIONS = 7 // feed enabled (1) | prewarm (2) | sync (4)
        private const val ANIM_SLIDE = 1

        fun isGoogleAppInstalled(context: Context): Boolean = isPackageInstalled(context, GOOGLE_PKG)

        fun installedBridgePackage(context: Context): String? =
            BRIDGE_CANDIDATES.firstOrNull { hasOverlayService(context, it) }

        private fun isPackageInstalled(context: Context, pkg: String): Boolean = try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }

        private fun hasOverlayService(context: Context, pkg: String): Boolean {
            if (!isPackageInstalled(context, pkg)) return false
            val intent = overlayIntent(context, pkg)
            val resolved = context.packageManager.resolveService(intent, PackageManager.GET_META_DATA)
            return resolved != null
        }

        private fun overlayIntent(context: Context, pkg: String): Intent {
            val uri = Uri.parse("app://${context.packageName}:${Process.myUid()}")
                .buildUpon()
                .appendQueryParameter("v", "10")
                .appendQueryParameter("cv", "19")
                .build()
            return Intent(ACTION_OVERLAY).setPackage(pkg).setData(uri)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var remote: IBinder? = null
    private var bound = false
    private var enabled = false
    private var destroyed = false
    private var serviceApiVersion = 10
    private var activityState = 0 // bit 0 = started, bit 1 = resumed
    private var windowAttrs: WindowManager.LayoutParams? = null
    private var serviceStatus = 0
    private var lastOverlayProgress = 0f

    var boundPackage: String? = null
        private set

    val isReady: Boolean get() = remote != null && (serviceStatus and 1) != 0
    val isOverlayOpen: Boolean get() = lastOverlayProgress > 0.01f

    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code > FIRST_CALL_TRANSACTION + 0x00ffffff) {
                return super.onTransact(code, data, reply, flags)
            }
            data.enforceInterface(CB_DESCRIPTOR)
            when (code) {
                1 -> {
                    val p = data.readFloat().coerceIn(0f, 1f)
                    main.post {
                        if (destroyed) return@post
                        lastOverlayProgress = p
                        onScrollChanged(p)
                    }
                    return true
                }
                2 -> {
                    val status = data.readInt()
                    main.post { updateStatus(status) }
                    return true
                }
                3 -> {
                    val bundle = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                    val status = bundle?.getInt("service_status", -1) ?: -1
                    if (status != -1) main.post { updateStatus(status) }
                    return true
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (destroyed || !enabled) {
                unbind()
                return
            }
            remote = service
            Log.i(TAG, "connected to ${name?.packageName}")
            attachWindowIfReady()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
            updateStatus(0)
            Log.i(TAG, "disconnected from ${name?.packageName}")
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            if (pkg == GOOGLE_PKG || pkg in BRIDGE_CANDIDATES) {
                if (enabled && !destroyed) reconnect()
            }
        }
    }
    private var receiverRegistered = false

    fun setEnabled(enable: Boolean) {
        if (destroyed) return
        if (enabled == enable) {
            if (enabled && !bound) reconnect()
            return
        }
        enabled = enable
        if (enable) {
            registerPackageWatch()
            windowAttrs = activity.window?.attributes
            reconnect()
        } else {
            if (isOverlayOpen) closeOverlay(animate = false)
            detachWindow(isChangingConfigurations = false)
            unbind()
            unregisterPackageWatch()
            lastOverlayProgress = 0f
            updateStatus(0)
        }
    }

    fun reconnect() {
        if (destroyed || !enabled) return
        unbind()
        val pkg = resolveTargetPackage() ?: run {
            boundPackage = null
            updateStatus(0)
            return
        }
        val intent = overlayIntent(activity, pkg)
        val info = activity.packageManager.resolveService(intent, PackageManager.GET_META_DATA)
        serviceApiVersion = info?.serviceInfo?.metaData?.getInt("service.api.version", 10) ?: 10
        boundPackage = pkg
        try {
            bound = activity.bindService(intent, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
            Log.i(TAG, "bind $pkg bound=$bound api=$serviceApiVersion")
        } catch (e: Exception) {
            Log.w(TAG, "bind $pkg failed: ${e.message}")
            bound = false
            boundPackage = null
        }
    }

    private fun resolveTargetPackage(): String? {
        if (!isGoogleAppInstalled(activity)) return null
        // Prefer our companion or another installed bridge so release builds work with Google Discover.
        installedBridgePackage(activity)?.let { return it }
        // Direct fallback (works if this launcher build is debuggable or privileged).
        val isDebuggable = (activity.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return if (isDebuggable && hasOverlayService(activity, GOOGLE_PKG)) GOOGLE_PKG else null
    }

    fun onStart() {
        activityState = activityState or 1
        if (enabled) {
            if (!bound) reconnect()
            sendActivityState()
        }
    }

    fun onResume() {
        activityState = activityState or 3
        if (enabled) {
            if (!bound) reconnect()
            if (windowAttrs == null) attachWindow(activity.window?.attributes)
            sendActivityState()
        }
    }

    fun onPause() {
        activityState = activityState and 2.inv()
        if (enabled) sendActivityState()
    }

    fun onStop() {
        activityState = 0
        if (enabled) sendActivityState()
    }

    fun onAttachedToWindow() {
        if (!enabled) return
        attachWindow(activity.window?.attributes)
    }

    fun onDetachedFromWindow() {
        if (!enabled) return
        detachWindow(activity.isChangingConfigurations)
    }

    fun onConfigurationChanged() {
        if (!enabled) return
        windowAttrs = activity.window?.attributes
        attachWindowIfReady()
    }

    fun startScroll() {
        if (!isReady) return
        transact(TX_START_SCROLL) {}
    }

    fun onScroll(progress: Float) {
        if (!isReady) return
        transact(TX_ON_SCROLL) { it.writeFloat(progress.coerceIn(0f, 1f)) }
    }

    fun endScroll() {
        if (!isReady) return
        transact(TX_END_SCROLL) {}
    }

    fun openOverlay(animate: Boolean = true) {
        if (!isReady) return
        if (serviceApiVersion >= 10) {
            val b = Bundle().apply {
                putInt("overlay_animation_type", ANIM_SLIDE)
                putInt("overlay_animation_duration", if (animate) 300 else 0)
            }
            transact(TX_OPEN_OVERLAY_BUNDLE) { writeParcelable(it, b) }
        } else {
            transact(TX_OPEN_OVERLAY) { it.writeInt(if (animate) 1 else 0) }
        }
    }

    fun closeOverlay(animate: Boolean = true) {
        if (remote == null) return
        if (serviceApiVersion >= 10) {
            val b = Bundle().apply {
                putInt("overlay_animation_type", ANIM_SLIDE)
                putInt("overlay_animation_duration", if (animate) 300 else 0)
            }
            transact(TX_CLOSE_OVERLAY_BUNDLE) { writeParcelable(it, b) }
        } else {
            transact(TX_CLOSE_OVERLAY) { it.writeInt(if (animate) 1 else 0) }
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        enabled = false
        detachWindow(activity.isChangingConfigurations)
        unbind()
        unregisterPackageWatch()
    }

    private fun attachWindow(attrs: WindowManager.LayoutParams?) {
        windowAttrs = attrs
        if (attrs != null) attachWindowIfReady() else detachWindow(activity.isChangingConfigurations)
    }

    private fun attachWindowIfReady() {
        val attrs = windowAttrs ?: activity.window?.attributes?.also { windowAttrs = it } ?: return
        if (attrs.token == null) return
        val r = remote ?: return
        if (serviceApiVersion >= 3) {
            val bundle = Bundle().apply {
                putParcelable("layout_params", attrs)
                putParcelable("configuration", activity.resources.configuration)
                putInt("client_options", CLIENT_OPTIONS)
            }
            transact(TX_WINDOW_ATTACHED_2, r) {
                writeParcelable(it, bundle)
                it.writeStrongBinder(callback)
            }
        } else {
            transact(TX_WINDOW_ATTACHED, r) {
                writeParcelable(it, attrs)
                it.writeStrongBinder(callback)
                it.writeInt(CLIENT_OPTIONS)
            }
        }
        sendActivityState()
    }

    private fun detachWindow(isChangingConfigurations: Boolean) {
        windowAttrs = null
        if (remote != null) {
            transact(TX_WINDOW_DETACHED) { it.writeInt(if (isChangingConfigurations) 1 else 0) }
        }
    }

    private fun sendActivityState() {
        val r = remote ?: return
        if (serviceApiVersion >= 4) {
            transact(TX_SET_ACTIVITY_STATE, r) { it.writeInt(activityState) }
        } else if ((activityState and 2) != 0) {
            transact(TX_ON_RESUME, r) {}
        } else {
            transact(TX_ON_PAUSE, r) {}
        }
    }

    private fun updateStatus(status: Int) {
        if (serviceStatus == status) return
        val wasReady = (serviceStatus and 1) != 0
        serviceStatus = status
        val nowReady = (status and 1) != 0
        if (!nowReady && lastOverlayProgress > 0f) {
            lastOverlayProgress = 0f
            onScrollChanged(0f)
        }
        if (wasReady != nowReady) {
            Log.i(TAG, "service ready=$nowReady (status=$status pkg=$boundPackage)")
            onStatusChanged(nowReady)
        }
    }

    private fun unbind() {
        if (bound) {
            bound = false
            try { activity.unbindService(connection) } catch (_: Exception) {}
        }
        remote = null
    }

    private fun registerPackageWatch() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        activity.registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    private fun unregisterPackageWatch() {
        if (!receiverRegistered) return
        receiverRegistered = false
        try { activity.unregisterReceiver(packageReceiver) } catch (_: Exception) {}
    }

    private fun transact(code: Int, target: IBinder? = remote, write: (Parcel) -> Unit) {
        val r = target ?: return
        val p = Parcel.obtain()
        try {
            p.writeInterfaceToken(DESCRIPTOR)
            write(p)
            r.transact(code, p, null, IBinder.FLAG_ONEWAY)
        } catch (e: RemoteException) {
            Log.w(TAG, "tx=$code failed: ${e.message}")
        } finally {
            p.recycle()
        }
    }

    private fun writeParcelable(p: Parcel, value: android.os.Parcelable?) {
        if (value == null) {
            p.writeInt(0)
        } else {
            p.writeInt(1)
            value.writeToParcel(p, 0)
        }
    }
}
