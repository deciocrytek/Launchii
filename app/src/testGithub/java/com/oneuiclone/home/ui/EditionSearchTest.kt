package com.oneuiclone.home.ui

import org.junit.Assert.*
import org.junit.Test

class EditionSearchTest {
    @Test fun keepsOnlineSearch() {
        assertNotNull(onlineSearch)
        assertTrue(manualSearch.isEmpty())
    }

    @Test fun preservesHistoryBeforeFavorites() {
        val result = priorityContacts(3, { sequenceOf(1L, 2L, 3L) }, { sequenceOf(3L, 4L) }) { it }
        assertEquals(listOf(3L, 4L, 1L), result)
    }
}
