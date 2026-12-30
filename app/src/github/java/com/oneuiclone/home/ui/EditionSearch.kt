package com.oneuiclone.home.ui

import android.content.Context
import com.oneuiclone.home.model.PlayStoreNames
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

internal val onlineSearch: OnlineSearch? = object : OnlineSearch {
    override fun names(context: Context) = PlayStoreNames.get(context)

    /** Fetches the Play Store apps search page and extracts its featured hero app, if any. */
    override fun playHero(q: String): SearchAnswers.PlayApp? {
        val lang = Locale.getDefault().toLanguageTag()
        val url = URL("https://play.google.com/store/search?c=apps&hl=$lang&q=" + URLEncoder.encode(q, "UTF-8"))
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 2500; c.readTimeout = 2500
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36")
        return try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw java.io.IOException("HTTP ${c.responseCode}")
            val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            SearchAnswers.parsePlayHero(body)
        } finally {
            c.disconnect()
        }
    }

    /** Google's public autocomplete endpoint: `["query", ["suggestion", …]]`. */
    override fun suggest(q: String): List<String> {
        val lang = Locale.getDefault().toLanguageTag()
        val url = URL("https://suggestqueries.google.com/complete/search?client=firefox&ie=UTF-8&oe=UTF-8&hl=$lang&q=" +
            URLEncoder.encode(q, "UTF-8"))
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 2500; c.readTimeout = 2500
        return try {
            val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = org.json.JSONArray(body).getJSONArray(1)
            (0 until arr.length()).map { arr.getString(it) }
        } finally {
            c.disconnect()
        }
    }
}

internal val manualSearch = emptyList<SearchAction>()

internal const val FAVORITES_FIRST = false
internal const val CONTACTS_SUMMARY = "Find people from search"
