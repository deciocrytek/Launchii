package com.oneuiclone.home

import android.content.Context

/** Google Play manages updates. The shared Home and Settings pills stay hidden. */
@Suppress("UNUSED_PARAMETER")
internal object AppUpdate {
    class Release(val version: String)
    enum class Phase { Ready, Downloading, Installing, Failed }
    val available: Release? get() = null
    val phase get() = Phase.Ready
    val progress get() = 0f
    var onChanged: (() -> Unit)?
        get() = null
        set(value) = Unit
    fun init(context: Context) = Unit
    fun onResumed(context: Context) = Unit
    fun checkIfDue() = Unit
    fun install(context: Context) = Unit
}
