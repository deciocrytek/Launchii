package com.oneuiclone.home.model

import android.content.Context

/**
 * Learns how long each app naturally takes to cover Home (`onStop - startActivity`) using a rolling median of the
 * last [MAX_SAMPLES] launches per app.
 *
 * - On an app's first unmeasured open, keeps the style's safe default [baseLeadMs] and [baseDurMs] (no drop to 0 ms).
 * - Once measured, trims unnecessary pre-launch lead-in on slower apps (clamped to `0..baseLeadMs`, so splash time
 *   can only stay the same or get shorter) and paces card duration to match the app's real cover window.
 */
class AppOpenTiming(context: Context) {
    private val prefs = context.getSharedPreferences("app_open_timing", Context.MODE_PRIVATE)
    private val cache = HashMap<String, IntArray>()

    /** Records a valid `onStop - launchSentAt` cover time for [key] (component or package). */
    fun record(key: String, coverMs: Long) {
        if (coverMs !in MIN_VALID_MS..MAX_VALID_MS) return
        val cur = samples(key)
        val next = appendSample(cur, coverMs.toInt())
        cache[key] = next
        prefs.edit().putString(key, next.joinToString(",")).apply()
    }

    /** Rolling median cover time in ms for [key], or null when this app has never been measured yet. */
    fun medianCoverMs(key: String): Long? {
        val s = samples(key)
        return if (s.isEmpty()) null else medianOf(s).toLong()
    }

    /**
     * Records how long after the start call Android said [key]'s app was about to show ([ArrivalSignal]). [warm]: opened
     * again soon after the last time. Those are kept apart, or cold starts would teach that a warm app needs no lead.
     */
    fun recordArrival(key: String, warm: Boolean, ms: Long) {
        if (ms !in 0L..MAX_VALID_MS) return
        val k = arrivalKey(key, warm)
        val next = appendSample(samples(k), ms.toInt())
        cache[k] = next
        prefs.edit().putString(k, next.joinToString(",")).apply()
    }

    /** How long to hold the start of [key]'s app so that the floating sheet is up when it shows. */
    fun arrivalLeadMs(key: String?, warm: Boolean): Long = arrivalLead(key?.let { samples(arrivalKey(it, warm)) } ?: IntArray(0))

    private fun arrivalKey(key: String, warm: Boolean) = ARRIVAL + key + if (warm) "#warm" else ""

    /** Computes the adapted `(leadInMs, cardDurMs)` for [key] given the style's safe defaults. */
    fun pace(key: String?, baseLeadMs: Long, baseDurMs: Long): Pacing {
        val med = key?.let { medianCoverMs(it) }
        return paceFromMedian(med, baseLeadMs, baseDurMs)
    }

    /** Clears learned timings for [pkg] after an update/reinstall (its startup speed may have changed). */
    fun invalidatePackage(pkg: String) {
        val prefix = "$pkg/"
        val toRemove = prefs.all.keys.filter { it.removePrefix(ARRIVAL).let { k -> k == pkg || k.startsWith(prefix) } }
        if (toRemove.isEmpty()) return
        val ed = prefs.edit()
        for (k in toRemove) {
            cache.remove(k)
            ed.remove(k)
        }
        ed.apply()
    }

    private fun samples(key: String): IntArray = cache.getOrPut(key) {
        val raw = prefs.getString(key, null) ?: return@getOrPut IntArray(0)
        raw.split(',').mapNotNull { it.toIntOrNull() }.takeLast(MAX_SAMPLES).toIntArray()
    }

    data class Pacing(val leadInMs: Long, val cardDurMs: Long, val learnedCoverMs: Long?)

    companion object {
        const val MAX_SAMPLES = 5
        const val MIN_VALID_MS = 60L
        const val MAX_VALID_MS = 1200L
        /** Approximate Android crossfade tail included in `onStop - startActivity` before Home fully hides. */
        const val CROSSFADE_TAIL_MS = 80L
        /** Fast/warm window-appearance baseline that [baseLeadMs] was originally calibrated against. */
        const val FAST_APPEAR_MS = 75L
        /** Floor on lead-in trimming so warm launches of an app with slower cold history never swallow the card. */
        const val MIN_LEAD_FRACTION = 0.80f

        private const val ARRIVAL = "arrive:"
        /** When the sheet wants the app to show, in ms after the tap: just as it has finished rising. */
        const val ARRIVAL_TARGET_MS = 150L
        /** Assumed for an app never timed: as quick as one already in memory. */
        const val ARRIVAL_GUESS_MS = 30L
        const val ARRIVAL_MAX_LEAD_MS = 135L
        const val ARRIVAL_ENOUGH = 3

        /**
         * The app should never beat the sheet, and being late costs nothing (the sheet floats), so this goes by the
         * quickest of the recent [arrivals], not their median, and allows for a quicker one until there are enough.
         */
        fun arrivalLead(arrivals: IntArray): Long {
            val seen = arrivals.minOrNull()?.toLong() ?: ARRIVAL_GUESS_MS
            val quickest = if (arrivals.size < ARRIVAL_ENOUGH) minOf(seen, ARRIVAL_GUESS_MS) else seen
            return (ARRIVAL_TARGET_MS - quickest).coerceIn(0L, ARRIVAL_MAX_LEAD_MS)
        }

        fun appendSample(existing: IntArray, value: Int): IntArray {
            val keep = existing.size.coerceAtMost(MAX_SAMPLES - 1)
            val out = IntArray(keep + 1)
            val start = existing.size - keep
            for (i in 0 until keep) out[i] = existing[start + i]
            out[keep] = value
            return out
        }

        fun medianOf(values: IntArray): Int {
            val sorted = values.copyOf().also { it.sort() }
            return sorted[sorted.size / 2]
        }

        /**
         * Pure pacing calculation:
         * - Unmeasured (`medianCoverMs == null`): returns exact safe `(baseLeadMs, baseDurMs)`.
         * - Measured: gently trims lead-in on slower apps down to `[0.80×, 1.0×]` of [baseLeadMs] (never dropping to
         *   0 ms so a warm launch can never swallow Glass Unfold/expressive styles, and never adding delay beyond
         *   [baseLeadMs]). Adapts card duration smoothly within `[0.82×, 1.18×]` of [baseDurMs].
         */
        fun paceFromMedian(medianCoverMs: Long?, baseLeadMs: Long, baseDurMs: Long): Pacing {
            if (medianCoverMs == null) return Pacing(baseLeadMs, baseDurMs, null)
            val estAppear = (medianCoverMs - CROSSFADE_TAIL_MS).coerceAtLeast(40L)
            val minLead = (baseLeadMs * MIN_LEAD_FRACTION).toLong()
            val lead = if (baseLeadMs <= 0L) 0L
                else (baseLeadMs + FAST_APPEAR_MS - estAppear).coerceIn(minLead, baseLeadMs)
            val minDur = (baseDurMs * 0.82f).toLong().coerceAtLeast(220L)
            val maxDur = (baseDurMs * 1.18f).toLong()
            val dur = (lead + medianCoverMs).coerceIn(minDur, maxDur)
            return Pacing(lead, dur, medianCoverMs)
        }
    }
}
