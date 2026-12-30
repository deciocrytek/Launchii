package com.oneuiclone.home.ui

/** Resolve history lazily. A full set of favorites needs no individual contact lookups. */
internal fun <T> priorityContacts(
    limit: Int,
    favorites: () -> Sequence<T>,
    history: () -> Sequence<T>,
    id: (T) -> Long,
): List<T> = sequence {
    if (FAVORITES_FIRST) yieldAll(favorites())
    yieldAll(history())
    if (!FAVORITES_FIRST) yieldAll(favorites())
}.distinctBy(id).take(limit).toList()
