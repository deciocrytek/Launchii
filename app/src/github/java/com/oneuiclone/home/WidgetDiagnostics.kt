package com.oneuiclone.home

import android.content.Context
import android.os.Handler
import com.oneuiclone.home.ui.WidgetContainer

/**
 * Writes how the widget is built to Download/Launchii-widget-<package>.txt, so a widget Style can't handle can
 * be looked at from the user's phone.
 */
internal fun saveWidgetDiagnostics(activity: Context, backdropHandler: Handler, wc: WidgetContainer) {
    val hv = wc.getChildAt(0) as? com.oneuiclone.home.widgets.WidgetManager.RoundedWidgetView ?: return
    val text = try { hv.describe() } catch (e: Exception) { "describe failed: $e" }
    val pkg = wc.item.provider.packageName
    backdropHandler.post {
        try {
            val resolver = activity.contentResolver
            val downloads = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val name = "Launchii-widget-$pkg.txt"
            resolver.delete(downloads, "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(name))
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            }
            resolver.insert(downloads, values)?.let { uri -> resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } }
        } catch (e: Exception) {
            android.util.Log.w("OneUiHome", "widget diagnostics failed", e)
        }
    }
}
