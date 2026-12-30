package com.oneuiclone.home.ui

import org.junit.Assert.*
import org.junit.Test

class EditionSearchTest {
    @Test fun noAutomaticLookups() {
        assertNull(onlineSearch)
        assertEquals(listOf("Search Google", "Search Play Store"), manualSearch.map { it.label })
        assertTrue(manualSearch.single { it.market }.url.startsWith("https://play.google.com/store/search?"))
    }

    @Test fun favoritesComeFirstWithoutDuplicates() {
        val result = priorityContacts(6, { sequenceOf(1L, 2L, 3L) }, { sequenceOf(3L, 4L, 2L, 5L, 6L, 7L) }) { it }
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), result)
    }

    @Test fun sixFavoritesSkipHistoryAndLimitResults() {
        val result = priorityContacts(6, { (1L..8L).asSequence() }, { error("History should not be read") }) { it }
        assertEquals((1L..6L).toList(), result)
    }

    @Test fun withoutStarsHistoryStillWorks() {
        assertEquals(listOf(4L, 2L), priorityContacts(6, { emptySequence() }, { sequenceOf(4L, 2L) }) { it })
    }
}
