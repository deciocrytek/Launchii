package com.oneuiclone.home.leftpage

import org.junit.Assert.assertEquals
import org.junit.Test

class SkipiiFeedClientTest {

    @Test
    fun formatDurationHandlesMinutesAndHours() {
        assertEquals("", SkipiiFeedClient.formatDuration(0))
        assertEquals("0:42", SkipiiFeedClient.formatDuration(42))
        assertEquals("12:05", SkipiiFeedClient.formatDuration(12 * 60 + 5))
        assertEquals("1:02:09", SkipiiFeedClient.formatDuration(3600 + 2 * 60 + 9))
    }

    @Test
    fun formatMetaFormatsViewsAndLive() {
        val regular = SkipiiFeedClient.Video(
            id = "abc",
            title = "Title",
            channel = "Veritasium",
            channelUrl = null,
            thumbnail = null,
            avatar = null,
            durationSec = 900,
            views = 1_540_000,
            uploaded = "2 days ago",
            live = false,
            upcoming = false,
            startsAt = 0,
            resumeRatio = 0f,
        )
        assertEquals("Veritasium · 1.5M views · 2 days ago", SkipiiFeedClient.formatMeta(regular))

        val live = regular.copy(live = true, views = 42_300, uploaded = null)
        assertEquals("Veritasium · 42K watching", SkipiiFeedClient.formatMeta(live))
    }
}
