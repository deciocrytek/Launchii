package com.oneuiclone.home.settings

import android.content.Context

// Keep the GitHub edition's direct handoff to Android Settings.
@Suppress("UNUSED_PARAMETER")
internal fun Context.beforeNotificationAccess(cancel: () -> Unit = {}, proceed: () -> Unit) = proceed()

internal fun Context.beforeUsageAccess(proceed: () -> Unit) = proceed()

internal const val APP_DISCOVERY_NOTICE = ""
internal const val BUBBLE_OPT_IN = false
internal const val BUBBLE_DESCRIPTION = "Open apps in floating bubbles"

internal fun Context.beforeContactsAccess(proceed: () -> Unit) = proceed()

@Suppress("UNUSED_PARAMETER")
internal fun Context.beforeBubbleAccess(cancel: () -> Unit, proceed: () -> Unit) = proceed()
