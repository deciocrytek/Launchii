package com.oneuiclone.home.settings

import android.content.Context
import android.app.AlertDialog

internal fun Context.beforeNotificationAccess(cancel: () -> Unit = {}, proceed: () -> Unit) {
    disclose("Allow notification access?",
        "Android gives Launchii access to notifications from other apps, including their content, even in the background. " +
        "Launchii counts notifications for icon badges and remembers which apps use bubbles so it can tell them apart from split screen. " +
        "It keeps this information on your device and does not save message text.",
        cancel, proceed)
}

internal fun Context.beforeUsageAccess(proceed: () -> Unit) {
    disclose("Allow usage access?",
        "Launchii reads which apps you use and when, including apps opened outside Launchii. " +
        "It uses the last 14 days to rank apps in search and widgets. It also checks up to 30 days of activity to remember split-screen pairs " +
        "and checks recent activity to detect when you leave split screen. This information stays on your device.",
        {}, proceed)
}

internal const val APP_DISCOVERY_NOTICE =
    "Launchii uses the list of installed apps on your device to build the Apps screen, find apps and open them. "
internal const val BUBBLE_OPT_IN = true
internal const val BUBBLE_DESCRIPTION = "Use notifications to open supported apps in floating windows"

internal fun Context.beforeContactsAccess(proceed: () -> Unit) {
    disclose("Search your contacts?",
        "Launchii reads names, photos and favorites across your address book to match people as you type. " +
        "It shows up to six suggestions, starred contacts first, and uses recent conversation shortcuts and your selections to rank them. " +
        "Contact references and selection counts stay on this device. You can still search apps without contacts.",
        {}, proceed, "Continue")
}

internal fun Context.beforeBubbleAccess(cancel: () -> Unit, proceed: () -> Unit) {
    disclose("Turn on app bubbles?",
        "When you choose Bubble or tap a bubble widget, Launchii creates a shortcut and posts a notification with the app’s name and icon. " +
        "Android may list it under Conversations. This shortcut opens an app and sends no messages. " +
        "Some apps can only open full screen. Turn off App bubbles in Badges & bubbles to close Launchii’s bubbles.",
        cancel, proceed, "Continue")
}

private fun Context.disclose(title: String, message: String, cancel: () -> Unit, proceed: () -> Unit,
                             confirm: String = "Continue to Settings") {
    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(title)
        .setMessage("$message\n\nThis is optional. You can change access later in Android Settings.")
        .setNegativeButton("Not now") { _, _ -> cancel() }
        .setOnCancelListener { cancel() }
        .setPositiveButton(confirm) { _, _ -> proceed() }
        .show()
}
