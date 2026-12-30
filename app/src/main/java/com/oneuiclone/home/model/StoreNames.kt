package com.oneuiclone.home.model

/** Optional store aliases. Local labels, package matching and built-in aliases work without this cache. */
internal interface StoreNames {
    val version: Long
    fun get(pkg: String): String?
    fun addListener(listener: () -> Unit)
    fun removeListener(listener: () -> Unit)
    fun remember(pkg: String, title: String)
    fun sync(packages: Collection<String>, forcePackages: Set<String> = emptySet())
    fun syncIfNeeded(packages: () -> Collection<String>)
}
