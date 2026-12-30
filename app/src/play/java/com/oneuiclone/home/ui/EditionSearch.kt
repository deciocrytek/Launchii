package com.oneuiclone.home.ui

// No network provider, including on upgrade from a version with web suggestions enabled.
internal val onlineSearch: OnlineSearch? = null

internal val manualSearch = listOf(
    SearchAction("Search Google", "https://www.google.com/search?q="),
    SearchAction("Search Play Store", "https://play.google.com/store/search?c=apps&q=", market = true)
)

internal const val FAVORITES_FIRST = true
internal const val CONTACTS_SUMMARY = "Show starred contacts first and search all contacts on this device"
