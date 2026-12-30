package com.oneuiclone.home.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMatchTest {
    @Test fun bankOfAmericaWorksWithoutStoreData() {
        val bank = SearchMatch.Entry("BofA", "BofA", "com.infonow.bofa")
        for (query in listOf("Bank of America", "bank america", "BankOfAmerica", "bank of amrica", "bnak", "BOA", "BofA")) {
            assertTrue(query, SearchMatch.tier(bank, SearchMatch.normalize(query)) >= 0)
        }
        val other = SearchMatch.Entry("BofA", "BofA", "other.package")
        assertEquals(-1, SearchMatch.tier(other, "bank of america"))
        val cached = SearchMatch.Entry("BofA", "BofA", "com.infonow.bofa", listOf("Bank of America Mobile Banking"))
        assertEquals(1, cached.extras.size)
    }

    private val apps = listOf(
        "Chrome" to "com.android.chrome",
        "WhatsApp" to "com.whatsapp",
        "Instagram" to "com.instagram.android",
        "YouTube" to "com.google.android.youtube",
        "YouTube Music" to "com.google.android.apps.youtube.music",
        "Wallet" to "com.google.android.apps.walletnfcrel",
        "Photos" to "com.google.android.apps.photos",
        "Clock" to "com.google.android.deskclock",
        "Calculator" to "com.google.android.calculator",
        "Spotify" to "com.spotify.music",
        "Slack" to "com.Slack",
        "Uber Eats" to "com.ubercab.eats",
        "Gmail" to "com.google.android.gm",
        "Netflix" to "com.netflix.mediaclient",
        "Settings" to "com.android.settings",
        "Waze" to "com.waze",
        "Google Pay" to "com.google.android.apps.nbu.paisa.user",
        "Phone" to "com.google.android.dialer",
        "Calendar" to "com.google.android.calendar",
    ).map { (l, p) -> SearchMatch.Entry(l, l, p) }

    private fun find(q: String) = apps.mapNotNull { e -> SearchMatch.tier(e, SearchMatch.normalize(q)).takeIf { it >= 0 }?.let { e.item to it } }
        .sortedBy { it.second }.map { it.first }

    private fun tierOf(app: String, q: String) = SearchMatch.tier(apps.first { it.item == app }, SearchMatch.normalize(q))

    @Test fun spaceCuePromotesMailWithoutAddingUnrelatedMatches() {
        val mail = apps.first { it.item == "Gmail" }
        assertEquals(SearchMatch.INSIDE, SearchMatch.tier(mail, "m"))
        assertEquals(SearchMatch.START, SearchMatch.tier(mail, "m", inSpace = true))
        assertEquals(SearchMatch.ALIAS, SearchMatch.tier(mail, "mail", inSpace = true))
        assertEquals(-1, SearchMatch.tier(mail, "e", inSpace = true))
        assertEquals(SearchMatch.INSIDE, SearchMatch.tier(apps.first { it.item == "Chrome" }, "m", inSpace = true))
    }

    @Test fun nameStart() = assertEquals(SearchMatch.START, tierOf("Chrome", "chr"))
    @Test fun capitalsStartWords() {
        assertEquals(SearchMatch.WORD, tierOf("YouTube", "tube"))
        assertEquals(SearchMatch.WORD, tierOf("YouTube", "yt"))
        assertEquals(SearchMatch.WORD, tierOf("YouTube Music", "ytm"))
        assertEquals(SearchMatch.WORD, tierOf("WhatsApp", "app"))
    }
    @Test fun spacedWords() = assertEquals(SearchMatch.WORD, tierOf("Google Pay", "goo pay"))
    @Test fun otherNames() {
        assertEquals(SearchMatch.ALIAS, tierOf("Photos", "gallery"))
        assertEquals(SearchMatch.ALIAS, tierOf("Wallet", "pay"))
        assertEquals(SearchMatch.ALIAS, tierOf("Clock", "alarm"))
        assertEquals(SearchMatch.ALIAS, tierOf("Calculator", "maths"))
        assertEquals(SearchMatch.ALIAS, tierOf("Gmail", "email"))
    }
    @Test fun typos() {
        assertEquals(SearchMatch.TYPO, tierOf("Instagram", "instgram"))
        assertEquals(SearchMatch.TYPO, tierOf("Spotify", "spotfy"))
        assertEquals(SearchMatch.TYPO, tierOf("Gmail", "gmial"))
        assertEquals(SearchMatch.TYPO, tierOf("WhatsApp", "whatapp"))
        assertEquals(SearchMatch.TYPO, tierOf("Netflix", "netflx"))
    }
    @Test fun noFalseTypos() {
        assertEquals(-1, tierOf("Slack", "black"))      // first letter must be right below 6 letters
        assertEquals(-1, tierOf("Waze", "wav"))         // no typos below 4 letters
        assertEquals(-1, tierOf("Chrome", "xyzzy"))
        // a short query that starts another word, or is one letter off another name, is not a typo
        assertEquals(-1, tierOf("Phone", "calc"))
        assertEquals(-1, tierOf("Calendar", "calc"))
        assertEquals(listOf("Calculator"), find("calc"))
    }
    @Test fun inside() {
        assertEquals(SearchMatch.INSIDE, tierOf("Instagram", "gram"))
        assertEquals(SearchMatch.INSIDE, tierOf("Uber Eats", "ubereats"))
        assertEquals(SearchMatch.INSIDE, tierOf("Netflix", "mediaclient"))   // package word
    }
    @Test fun accentsAndCase() = assertEquals(SearchMatch.START, tierOf("Settings", "SÉT"))
    @Test fun exactBeatsTypo() {
        val r = find("wall")
        assertEquals("Wallet", r.first())
    }
    @Test fun ytFindsBothYouTubes() = assertEquals(listOf("YouTube", "YouTube Music"), find("yt"))
    @Test fun distance() {
        assertEquals(1, SearchMatch.distance("instgram", "instagram"))
        assertEquals(1, SearchMatch.distance("gmial", "gmail"))
        assertEquals(2, SearchMatch.distance("abc", "cab", 1))
    }

    @Test fun playStoreNamesMatchAndRankCleanly() {
        val storeApps = listOf(
            SearchMatch.Entry("BofA", "BofA", "com.infonow.bofa", listOf("Bank of America Mobile Banking")),
            SearchMatch.Entry("WSJ", "WSJ", "wsj.reader_sp", listOf("The Wall Street Journal")),
            SearchMatch.Entry("Wells Fargo", "WF", "com.wf.wellsfargomobile", listOf("Wells Fargo Mobile®")),
            SearchMatch.Entry("TikTok", "TikTok", "com.zhiliaoapp.musically", listOf("TikTok - Videos, Shop & LIVE")),
            SearchMatch.Entry("Duolingo", "Duolingo", "com.duolingo", listOf("Duolingo: Learn Languages")),
            SearchMatch.Entry("Uber", "Uber", "com.ubercab", listOf("Uber: Rides, eats, hotels")),
            SearchMatch.Entry("Discord", "Discord", "com.discord", listOf("Discord - Talk, Play, Hang Out")),
            SearchMatch.Entry("Keep", "Keep", "com.google.android.keep", listOf("Google Keep - Notes and lists")),
            SearchMatch.Entry("Google", "Google", "com.google.android.googlequicksearchbox", listOf("Google")),
            SearchMatch.Entry("Call of Duty", "CODM", "com.activision.callofduty.shooter", listOf("Call of Duty: Mobile")),
        )
        fun search(q: String) = storeApps
            .mapNotNull { e -> SearchMatch.tier(e, SearchMatch.normalize(q)).takeIf { it >= 0 }?.let { e.item to it } }
            .sortedBy { it.second }.map { it.first }
        fun tierFor(item: String, q: String) =
            SearchMatch.tier(storeApps.first { it.item == item }, SearchMatch.normalize(q))

        // Bank of America -> BofA
        assertEquals(SearchMatch.STORE_START, tierFor("BofA", "Bank of America"))
        assertEquals(SearchMatch.STORE_START, tierFor("BofA", "bank"))
        assertEquals(SearchMatch.STORE_WORD, tierFor("BofA", "bank america"))
        assertEquals(SearchMatch.STORE_WORD, tierFor("BofA", "america"))
        assertEquals(SearchMatch.STORE_WORD, tierFor("BofA", "boa"))
        assertEquals(SearchMatch.INSIDE, tierFor("BofA", "bankofamerica"))
        assertEquals(SearchMatch.TYPO, tierFor("BofA", "bank of amrica"))
        assertEquals(SearchMatch.TYPO, tierFor("BofA", "bnak"))
        assertEquals(listOf("BofA"), search("Bank of America"))

        // Leading "The" and trademark symbols
        assertEquals(SearchMatch.STORE_WORD, tierFor("WSJ", "wall street"))
        assertEquals(SearchMatch.STORE_WORD, tierFor("WSJ", "wall street journal"))
        assertEquals(SearchMatch.TYPO, tierFor("WSJ", "wall stret"))
        assertEquals(SearchMatch.STORE_START, tierFor("Wells Fargo", "wells fargo mobile"))

        // Launcher label START outranks Play Store name START ("google" -> Google before Keep)
        val googleHits = search("google")
        assertEquals("Google", googleHits.first())
        assertTrue("Keep" in googleHits)
        assertEquals(listOf("Keep"), search("google keep"))

        // Full Play Store title anchored on first word works ("Call of Duty Mobile", "Duolingo Learn")
        assertEquals(SearchMatch.STORE_WORD, tierFor("Call of Duty", "call of duty mobile"))
        assertEquals(SearchMatch.STORE_WORD, tierFor("Duolingo", "duolingo learn"))
        assertEquals(SearchMatch.STORE_START, tierFor("TikTok", "tiktok - videos"))

        // ASO marketing taglines after ": " / " - " do NOT pollute unrelated searches
        assertEquals(-1, tierFor("TikTok", "shop"))
        assertEquals(-1, tierFor("TikTok", "live"))
        assertEquals(-1, tierFor("TikTok", "videos"))
        assertEquals(-1, tierFor("Uber", "hotels"))
        assertEquals(-1, tierFor("Uber", "eats"))
        assertEquals(-1, tierFor("Discord", "play"))
        assertEquals(-1, tierFor("Discord", "hang"))
        // Curated aliases still work as ALIAS (not promoted to STORE_WORD by the tagline)
        assertEquals(SearchMatch.ALIAS, tierFor("Duolingo", "learn"))
        assertEquals(SearchMatch.ALIAS, tierFor("Keep", "lists"))
    }
}

class SearchAnswersTest {
    @Test fun sums() {
        assertEquals("96", SearchAnswers.calc("12*8")?.value)
        assertEquals("96", SearchAnswers.calc("12 x 8")?.value)
        assertEquals("49", SearchAnswers.calc("(3+4)^2")?.value)
        assertEquals("2.5", SearchAnswers.calc("5/2")?.value)
        assertEquals("10", SearchAnswers.calc("20%*50")?.value)
        assertEquals("-1", SearchAnswers.calc("2-3")?.value)
        assertEquals("0.3333333333", SearchAnswers.calc("1/3")?.value)
    }
    @Test fun percentOf() = assertEquals("12", SearchAnswers.calc("15% of 80")?.value)
    @Test fun conversions() {
        assertEquals("3.107 mi", SearchAnswers.calc("5 km in miles")?.value)
        assertEquals("22.046 lb", SearchAnswers.calc("10 kg to lbs")?.value)
        assertEquals("21.111 °C", SearchAnswers.calc("70 f in c")?.value)
        assertNull(SearchAnswers.calc("5 km in kg"))
    }
    @Test fun notSums() {
        assertNull(SearchAnswers.calc("2024"))
        assertNull(SearchAnswers.calc("-3"))
        assertNull(SearchAnswers.calc("spotify"))
        assertNull(SearchAnswers.calc("12*"))
        assertNull(SearchAnswers.calc("1/0"))
    }
    @Test fun settings() {
        assertEquals("Wi‑Fi", SearchAnswers.setting("wifi")?.title)
        assertEquals("Wi‑Fi", SearchAnswers.setting("wif")?.title)
        assertEquals("Bluetooth", SearchAnswers.setting("bt")?.title)
        assertEquals("Dark theme", SearchAnswers.setting("dark")?.title)
        assertEquals("Battery", SearchAnswers.setting("battery")?.title)
        assertEquals("Hotspot & tethering", SearchAnswers.setting("hots")?.title)
        assertNull(SearchAnswers.setting("w"))
        assertNull(SearchAnswers.setting("spotify"))
        assertTrue(SearchAnswers.SETTINGS.all { it.actions.isNotEmpty() })
    }
    @Test fun mayBeApp() {
        assertTrue(SearchAnswers.mayBeApp("strava"))
        assertTrue(SearchAnswers.mayBeApp("Clash Royale"))
        assertTrue(SearchAnswers.mayBeApp("Clash of Clans"))
        assertTrue(SearchAnswers.mayBeApp("1.1.1.1"))
        assertTrue(SearchAnswers.mayBeApp("Disney+"))
        assertFalse(SearchAnswers.mayBeApp("what is ozenpic?"))
        assertFalse(SearchAnswers.mayBeApp("what is ozempic"))
        assertFalse(SearchAnswers.mayBeApp("weather tomorrow"))
        assertFalse(SearchAnswers.mayBeApp("how to tie a tie"))
        assertFalse(SearchAnswers.mayBeApp("2026"))
        assertFalse(SearchAnswers.mayBeApp("ab"))
    }
    @Test fun suggestsApp() {
        assertTrue(SearchAnswers.suggestsApp("strava", listOf("strava", "strava login", "strava app")))
        assertTrue(SearchAnswers.suggestsApp("duolingo", listOf("duolingo", "duolingo apk")))
        assertTrue(SearchAnswers.suggestsApp("spotify", listOf("spotify play store")))
        assertFalse(SearchAnswers.suggestsApp("ozempic", listOf("ozempic", "ozempic side effects", "ozempic face")))
        assertFalse(SearchAnswers.suggestsApp("what is ozenpic?", listOf("what is ozempic app")))
        assertFalse(SearchAnswers.suggestsApp("whats", listOf("whatsapp")))
        assertFalse(SearchAnswers.suggestsApp("apple", listOf("apple store", "apple pay")))
    }
    @Test fun parsePlayHero() {
        val heroHtml = """
            <div><a href="/store/apps/details?id=com.duolingo" aria-label="Duolingo: Learn &amp; Play" class="Qfxief"></a>
            <div class="Y4A2mc"><img src="https://example.com/icon.png" alt="Icon image" itemprop="image" />
            <div class="vWM94c">Duolingo: Learn &amp; Play</div></div></div>
        """.trimIndent()
        assertEquals(SearchAnswers.PlayApp("Duolingo: Learn & Play", "com.duolingo"), SearchAnswers.parsePlayHero(heroHtml))

        val fallbackHtml = """
            <a href="/store/apps/details?id=com.strava"></a>
            <div class="vWM94c">Strava: Run, Bike &amp; Walk</div>
        """.trimIndent()
        assertEquals(SearchAnswers.PlayApp("Strava: Run, Bike & Walk", "com.strava"), SearchAnswers.parsePlayHero(fallbackHtml))

        val listOnlyHtml = """
            <a class="Si6A0c Gy4nib" href="/store/apps/details?id=com.example.ozempic">
            <span class="DdYX5">GLP-1 Tracker: Ozempic</span></a>
        """.trimIndent()
        assertNull(SearchAnswers.parsePlayHero(listOnlyHtml))
    }
    @Test fun shouldEnableAutoCorrect() {
        assertFalse(SearchAnswers.shouldEnableAutoCorrect(""))
        assertFalse(SearchAnswers.shouldEnableAutoCorrect("strava"))
        assertFalse(SearchAnswers.shouldEnableAutoCorrect("strava "))
        assertFalse(SearchAnswers.shouldEnableAutoCorrect("clash royale"))
        assertFalse(SearchAnswers.shouldEnableAutoCorrect("what"))
        assertTrue(SearchAnswers.shouldEnableAutoCorrect("what "))
        assertTrue(SearchAnswers.shouldEnableAutoCorrect("how "))
        assertTrue(SearchAnswers.shouldEnableAutoCorrect("clash royale "))
        assertTrue(SearchAnswers.shouldEnableAutoCorrect("best coffee "))
        assertTrue(SearchAnswers.shouldEnableAutoCorrect("what is ozenpic"))
    }
}
