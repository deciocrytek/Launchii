package com.oneuiclone.home

import android.content.Context
import android.os.Handler
import com.oneuiclone.home.ui.WidgetContainer

// Style works directly on the widget. Never read its text or create a diagnostic file.
@Suppress("UNUSED_PARAMETER")
internal fun saveWidgetDiagnostics(activity: Context, backdropHandler: Handler, wc: WidgetContainer) = Unit
