package com.oneuiclone.home.ui

import android.content.Context
import com.oneuiclone.home.model.StoreNames

internal interface OnlineSearch {
    fun names(context: Context): StoreNames
    fun playHero(q: String): SearchAnswers.PlayApp?
    fun suggest(q: String): List<String>
}

/** An external destination opened only by tapping its labelled search row. */
internal data class SearchAction(val label: String, val url: String, val market: Boolean = false)
