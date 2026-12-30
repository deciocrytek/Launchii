package com.oneuiclone.home.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.oneuiclone.home.R
import java.util.Calendar

/** A46. Vector marks are independent of the user's chosen icon shape. */
internal object Carbon {
    const val PLATE = 0xff191918.toInt()
    const val INK = 0xfff2ede3.toInt()
    const val ACCENT = 0xffff512c.toInt()
    const val FOLDER = 0xb3151514.toInt()

    private fun mark(pkg: String?) = when (pkg) {
        "com.google.android.apps.accessibility.magnifier", "com.google.android.apps.magnifier" -> R.drawable.carbon_zoom
        "com.google.android.apps.youtube.music" -> R.drawable.carbon_ytmusic
        "app.feedii" -> R.drawable.carbon_feedii
        "com.t3tools.t3code" -> R.drawable.carbon_t3
        "com.instagram.android" -> R.drawable.carbon_instagram
        "com.waze" -> R.drawable.carbon_waze
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary" -> R.drawable.carbon_chrome
        "com.google.android.apps.photos" -> R.drawable.carbon_photos
        "com.decio.twincamera" -> R.drawable.carbon_twincam
        "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging" -> R.drawable.carbon_messages
        "com.museapp.muse" -> R.drawable.carbon_muse
        "com.skipii" -> R.drawable.carbon_fastforward
        "com.derek.arrudaledger", "com.decio.ledgii", "app.ledgii" -> R.drawable.carbon_ledgii
        "com.google.android.googlequicksearchbox" -> R.drawable.carbon_google
        "com.google.android.apps.maps" -> R.drawable.carbon_maps
        "com.google.android.youtube" -> R.drawable.carbon_youtube
        "com.google.android.apps.docs" -> R.drawable.carbon_drive
        "com.google.android.calendar", "com.android.calendar", "com.samsung.android.calendar" -> R.drawable.carbon_calendar
        "com.google.android.keep" -> R.drawable.carbon_keep
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer" -> R.drawable.carbon_gphone
        "com.google.android.gm" -> R.drawable.carbon_gmail
        "com.google.android.apps.bard" -> R.drawable.carbon_gemini
        "com.twitter.android" -> R.drawable.carbon_x
        "com.instagram.barcelona" -> R.drawable.carbon_threads
        "com.life360.android.safetymapd" -> R.drawable.carbon_life360
        "com.facebook.katana" -> R.drawable.carbon_facebook
        "com.scopely.monopolygo" -> R.drawable.carbon_monopoly
        "com.github.android" -> R.drawable.carbon_github
        else -> null
    }

    fun render(context: Context, size: Int, pkg: String?, fallback: () -> Bitmap): Bitmap =
        draw(context, size, mark(pkg), IconShape.current, fallback)

    fun split(context: Context, size: Int) =
        draw(context, size, R.drawable.carbon_split, IconShape.container) { error("Missing Split vector") }

    private fun draw(context: Context, size: Int, id: Int?, shape: String, fallback: () -> Bitmap): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val s = size.toFloat()
        p.color = PLATE
        if (shape == IconShape.SQUIRCLE) {
            canvas.drawRoundRect(s * .01f, s * .01f, s * .99f, s * .99f, s * .31f, s * .31f, p)
        } else canvas.drawPath(IconShape.path(s, shape), p)
        if (id == null) {
            Quiet.drawOutline(canvas, fallback(), s, INK, p, .63f)
        } else {
            requireNotNull(context.getDrawable(id)).apply {
                setBounds(0, 0, size, size)
                draw(canvas)
            }
            if (id == R.drawable.carbon_calendar) {
                p.color = INK
                p.textSize = s * .33f
                p.textAlign = Paint.Align.CENTER
                p.typeface = Typeface.DEFAULT_BOLD
                canvas.drawText(Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString(), s / 2, s * .68f, p)
            }
        }
        return out
    }
}
