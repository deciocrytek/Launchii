package com.oneuiclone.home.settings

internal const val LEFT_OFF = "off"
internal const val LEFT_DISCOVER = "discover"
internal const val LEFT_SKIPII = "skipii"
private val LEFT_PAGES = setOf(LEFT_OFF, LEFT_DISCOVER, LEFT_SKIPII)

/** Swiping right past page 0: [LEFT_OFF], [LEFT_DISCOVER] (Google Discover) or [LEFT_SKIPII] (Skipii Home feed). */
internal var Prefs.leftPage: String
    get() = sp.getString("left_page", LEFT_OFF)?.takeIf { it in LEFT_PAGES } ?: LEFT_OFF
    set(v) = sp.edit().putString("left_page", if (v in LEFT_PAGES) v else LEFT_OFF).apply()
