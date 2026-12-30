package com.oneuiclone.home.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayStoreNamesParseTest {
    @Test fun parsesItempropNameAndEntities() {
        val html = """
            <html><head>
            <meta property="og:title" content="Bank of America Mobile Banking - Apps on Google Play">
            </head><body>
            <div class="F5UCq"><h1><span class="AfwdI" itemprop="name">Bank of America Mobile Banking</span></h1></div>
            </body></html>
        """.trimIndent()
        assertEquals("Bank of America Mobile Banking", com.oneuiclone.home.model.PlayStoreNames.parseTitle(html))

        val entities = """<h1><span class="AfwdI" itemprop="name">TikTok - Videos, Shop &amp; LIVE</span></h1>"""
        assertEquals("TikTok - Videos, Shop & LIVE", com.oneuiclone.home.model.PlayStoreNames.parseTitle(entities))
    }

    @Test fun fallsBackToOgTitleAndStripsLocalizedSuffix() {
        val en = """<meta property="og:title" content="TikTok - Videos, Shop &amp; LIVE - Apps on Google Play">"""
        assertEquals("TikTok - Videos, Shop & LIVE", com.oneuiclone.home.model.PlayStoreNames.parseTitle(en))

        val pt = """<meta content="Google Maps – Apps no Google Play" property="og:title">"""
        assertEquals("Google Maps", com.oneuiclone.home.model.PlayStoreNames.parseTitle(pt))

        assertNull(com.oneuiclone.home.model.PlayStoreNames.parseTitle("<html><body>Not Found</body></html>"))
    }

    @Test fun streamsAcrossChunkBoundary() {
        // Place itemprop="name" right across the 8192-char chunk boundary to verify overlap handling
        val padding = "x".repeat(8180)
        val html = padding + """<h1><span class="AfwdI" itemprop="name">Bank of America Mobile Banking</span></h1>""" + "y".repeat(5000)
        assertEquals("Bank of America Mobile Banking", com.oneuiclone.home.model.PlayStoreNames.parseTitle(html))
    }
}
