package com.oneuiclone.home

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import com.oneuiclone.home.debug.AnimLog
import com.oneuiclone.home.model.AppInfo
import com.oneuiclone.home.model.QuickOpenRecents
import com.oneuiclone.home.settings.BUBBLE_OPT_IN
import com.oneuiclone.home.settings.Prefs
import com.oneuiclone.home.settings.beforeBubbleAccess

/**
 * The quick options' "Bubble": opens an app in a floating bubble, as the Pixel Launcher's does. Pixel's goes
 * through System UI's IBubbles.showAppBubble, which only the system's recents launcher can reach, so this posts
 * a conversation bubble instead (the public API): a long-lived shortcut per app whose intent is the app's main
 * activity, and a MessagingStyle notification on it that expands at once with its own notification hidden.
 * NotificationManagerService only checks that the bubble's activity is resizable (BubbleExtractor), not whose it
 * is. Android 16+ System UI starts the bubble from the shortcut (BubbleTaskViewHelper), older ones from the
 * PendingIntent, so both point at the app.
 *
 * Publishing shortcuts needs a MAIN/LAUNCHER activity of our own (ShortcutService), hence the settings alias in
 * the manifest; our own Apps screen skips our package, so it only shows in other launchers.
 */
object AppBubbles {
    private const val CHANNEL = "app_bubbles"
    private const val ID = 1
    const val REQUEST_NOTIFICATIONS = 4203

    /** Work-profile apps can't be started from our shortcuts (they're published in our profile). */
    fun supports(app: AppInfo) = app.user == Process.myUserHandle()

    private fun optedIn(context: Context) = !BUBBLE_OPT_IN || Prefs.bubblesEnabled(context)

    /** Notifications allowed, bubbles on, and every Launchii conversation may bubble ("All conversations"). */
    fun ready(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        return optedIn(context) && nm.areNotificationsEnabled() && nm.areBubblesEnabled() &&
            nm.bubblePreference == NotificationManager.BUBBLE_PREFERENCE_ALL
    }

    /** What's still missing, for the setting's summary (null once [ready]). */
    fun missing(context: Context): String? {
        val nm = context.getSystemService(NotificationManager::class.java)
        return when {
            !nm.areNotificationsEnabled() -> "Allow notifications for ${context.getString(R.string.app_name)} to use bubbles"
            !nm.areBubblesEnabled() || nm.bubblePreference != NotificationManager.BUBBLE_PREFERENCE_ALL ->
                "Set bubbles for ${context.getString(R.string.app_name)} to All conversations can bubble"
            !optedIn(context) -> "Turn on App bubbles in Launchii"
            else -> null
        }
    }

    /** Only dismiss notifications created by this feature. Leave unrelated notifications alone. */
    fun disable(context: Context) {
        Prefs(context).appBubbles = false
        if (!BUBBLE_OPT_IN) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.activeNotifications.filter { it.id == ID && it.tag?.startsWith("bubble:") == true }
            .forEach { nm.cancel(it.tag, it.id) }
    }

    /**
     * One step of setup: the notification permission (asked once, then the app's notification settings), then
     * the app's bubble settings. [onPermissionResult] carries on after the permission dialog.
     */
    fun setUp(activity: Activity, enableMenu: Boolean = false, onCancel: () -> Unit = {}, onReady: () -> Unit = {}) =
        activity.beforeBubbleAccess(onCancel) {
            if (enableMenu || BUBBLE_OPT_IN) Prefs(activity).appBubbles = true
            if (ready(activity)) onReady() else requestSystemAccess(activity)
        }

    private fun requestSystemAccess(activity: Activity) {
        val nm = activity.getSystemService(NotificationManager::class.java)
        val sp = activity.getSharedPreferences("home_settings", Context.MODE_PRIVATE)
        val permission = android.Manifest.permission.POST_NOTIFICATIONS
        when {
            activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
                (!sp.getBoolean("asked_notifications", false) || activity.shouldShowRequestPermissionRationale(permission)) -> {
                sp.edit().putBoolean("asked_notifications", true).apply()
                activity.requestPermissions(arrayOf(permission), REQUEST_NOTIFICATIONS)
            }
            !nm.areNotificationsEnabled() -> open(activity, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS))
            !ready(activity) -> open(activity, Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS))
        }
    }

    fun onPermissionResult(activity: Activity, granted: Boolean) {
        if (!granted && BUBBLE_OPT_IN) disable(activity)
        if (granted && optedIn(activity) && !ready(activity)) open(activity, Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS))
    }

    private fun open(activity: Activity, intent: Intent) {
        try {
            activity.startActivity(intent.putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
        } catch (_: Exception) {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", activity.packageName, null)))
        }
    }

    private fun key(app: AppInfo) = "bubble:" + app.key.component.flattenToShortString()

    /**
     * Whether a start from Home would take [app] out of its bubble: its activity is singleTask or singleInstance, so it
     * has one task, and that's the bubble's. Android moves it full screen and the bubble is left blank (Skipii up to
     * 0.5.32, seen on the phone). Such an app's bubble is opened instead; other apps start in a task of their own.
     */
    fun inSingleTaskBubble(context: Context, app: AppInfo): Boolean {
        if (!optedIn(context)) return false
        val mode = (homeBehind(context, app) ?: app.activityInfo.activityInfo).launchMode
        if (mode != android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK && mode != android.content.pm.ActivityInfo.LAUNCH_SINGLE_INSTANCE) return false
        val key = key(app)
        return context.getSystemService(NotificationManager::class.java).activeNotifications
            .any { it.tag == key && it.id == ID && it.notification.flags and Notification.FLAG_BUBBLE != 0 }
    }

    /**
     * Apps whose launcher activity only starts their real home screen, a singleTask activity, and finishes. In a bubble
     * that home screen joins the app's full-screen task (WhatsApp is nearly always running), the launcher activity
     * finishes, and the bubble is left empty: it shows whatever is behind it (user recording 8520.mp4, WhatsApp). Their
     * bubble starts the home screen itself (the exported alias), which brings that task into the bubble.
     */
    private val trampolines = mapOf(
        "com.whatsapp" to "com.whatsapp.HomeActivity",          // Main → home.ui.HomeActivity (singleTask)
        "com.whatsapp.w4b" to "com.whatsapp.HomeActivity")      // WhatsApp Business, same classes

    /** The home screen behind [app]'s known trampoline, if it's installed, exported and enabled. */
    private fun homeBehind(context: Context, app: AppInfo): android.content.pm.ActivityInfo? {
        val pkg = app.key.component.packageName
        val home = android.content.ComponentName(pkg, trampolines[pkg] ?: return null)
        val info = try { context.packageManager.getActivityInfo(home, 0) } catch (_: PackageManager.NameNotFoundException) { return null }
        return info.takeIf { it.exported && it.isEnabled }
    }

    /** What [app]'s bubble starts: its launcher activity, or the home screen behind a known trampoline. */
    private fun bubbleIntent(context: Context, app: AppInfo): Intent {
        if (homeBehind(context, app) == null)
            return Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.key.component)
        // no category: the alias has no intent filter, and explicit intents must match the target's filters (Android 14+)
        return Intent(Intent.ACTION_MAIN).setComponent(android.content.ComponentName(app.key.component.packageName,
            trampolines.getValue(app.key.component.packageName)))
    }

    /**
     * Posts [app]'s bubble, opened at once unless [expand] is false (it then waits in the stack); [onShown] runs once
     * the system has made it a bubble. If the system turns it down (the app isn't resizable, bubbles got switched off)
     * the notification is withdrawn and [fallback] runs instead. Exactly one of the two runs. Posting a bubble that's
     * already up opens it.
     */
    fun show(context: Context, app: AppInfo, expand: Boolean = true, onShown: (() -> Unit)? = null, fallback: () -> Unit) {
        // Widget batches are staggered. Recheck the switch before each queued post.
        if (BUBBLE_OPT_IN && !optedIn(context)) return
        if (BUBBLE_OPT_IN && (!ready(context) || !supports(app))) { fallback(); return }
        val nm = context.getSystemService(NotificationManager::class.java)
        val key = key(app)
        val label = app.label
        try {
            val icon = adaptiveIcon(context, app)
            val launch = bubbleIntent(context, app)
            val person = Person.Builder().setName(if (BUBBLE_OPT_IN) "Launchii · $label" else label)
                .setIcon(icon).setKey(key).setBot(BUBBLE_OPT_IN).build()
            context.getSystemService(ShortcutManager::class.java).pushDynamicShortcut(
                ShortcutInfo.Builder(context, key)
                    .setShortLabel(label)
                    .setIcon(icon)
                    .setIntent(launch)
                    // Play publishes an app shortcut with no contact attached. The notification
                    // separately identifies Launchii as its automated sender.
                    .apply { if (!BUBBLE_OPT_IN) setPerson(person) }
                    .setLongLived(true)
                    .build())
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "App bubbles", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Apps you open in a bubble from the Home screen"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                })
            }
            // a bubble the user dismissed can leave its notification behind, and that one won't bubble again
            nm.activeNotifications.firstOrNull { it.tag == key && it.id == ID && it.notification.flags and Notification.FLAG_BUBBLE == 0 }
                ?.let { nm.cancel(key, ID) }
            val pi = PendingIntent.getActivity(context, key.hashCode(), launch,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val metadata = Notification.BubbleMetadata.Builder(pi, icon)
                .setDesiredHeight(context.resources.displayMetrics.heightPixels)     // capped at the tallest bubble
                .setAutoExpandBubble(expand)
                .setSuppressNotification(true)
                .build()
            val me = Person.Builder().setName(if (BUBBLE_OPT_IN) "Launchii" else "You").build()
            val action = if (BUBBLE_OPT_IN) "Open $label in a floating window" else "Open in a bubble"
            nm.notify(key, ID, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_mono)
                .setContentTitle(label)
                .setContentText(action)
                .setContentIntent(pi)
                .setShortcutId(key)
                .setStyle(Notification.MessagingStyle(me).addMessage(action, System.currentTimeMillis(), person))
                .setBubbleMetadata(metadata)
                .setOnlyAlertOnce(true)
                .build())
        } catch (e: Exception) {
            AnimLog.log("bubble $label: couldn't post (${e.javaClass.simpleName}: ${e.message})")
            fallback()
            return
        }
        // getActiveNotifications also returns enqueued notifications, before the ranking (BubbleExtractor) has set
        // FLAG_BUBBLE, and posting waits ~200 ms for the notification assistant; so only judge after that
        val handler = Handler(Looper.getMainLooper())
        var tries = 0
        lateinit var check: Runnable
        check = Runnable {
            if (!optedIn(context)) return@Runnable
            val sbn = nm.activeNotifications.firstOrNull { it.tag == key && it.id == ID }
            when {
                sbn != null && sbn.notification.flags and Notification.FLAG_BUBBLE != 0 -> {
                    AnimLog.log("bubble $label: shown")
                    QuickOpenRecents(context).bubbled(app)
                    onShown?.invoke()
                }
                ++tries < 8 -> handler.postDelayed(check, 150)
                sbn != null -> {
                    AnimLog.log("bubble $label: not allowed to bubble, opening normally")
                    nm.cancel(key, ID)
                    fallback()
                }
                else -> { AnimLog.log("bubble $label: never posted, opening normally"); fallback() }
            }
        }
        handler.postDelayed(check, 150)
    }

    /** The app's icon as an adaptive bitmap (108dp, both layers), so System UI can mask it like any bubble. */
    private fun adaptiveIcon(context: Context, app: AppInfo): Icon {
        val size = (108 * context.resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val d = com.oneuiclone.home.icons.DynamicCalendarIcon.loadOrDefault(context, app.activityInfo, context.resources.displayMetrics.densityDpi)
        if (d is AdaptiveIconDrawable) {
            d.background?.apply { setBounds(0, 0, size, size); draw(c) }
            d.foreground?.apply { setBounds(0, 0, size, size); draw(c) }
        } else {
            // a legacy icon sits on white inside the 72dp safe zone
            c.drawColor(Color.WHITE)
            val inset = size * 22 / 108
            d.setBounds(inset, inset, size - inset, size - inset)
            d.draw(c)
        }
        return Icon.createWithAdaptiveBitmap(bmp)
    }
}
