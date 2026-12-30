package com.oneuiclone.home.settings

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsMigrationTest {

    @Test
    fun freshInstallEnablesSwipeUpSearchAndFloatingSheet() {
        val sp = FakeSharedPreferences()

        Prefs.migrate(sp)

        val prefs = Prefs.readOnly(sp, emptyMap(), emptySet())
        assertTrue(prefs.swipeUpSearch)
        assertFalse(prefs.swipeDownSearch)
        assertTrue(prefs.floatingSheetOpen)
        assertFalse(sp.getBoolean("splash_logo", true))
        assertTrue(sp.getBoolean("open_app_haptics", false))
        assertTrue(sp.getBoolean("unlock_settle", false))
        assertEquals(Prefs.MOTION_DEFAULTS_VERSION, sp.getInt(Prefs.KEY_PREFS_VERSION, 0))
    }

    @Test
    fun existingInstallWithoutSwipePreferenceKeepsAppsScreenAndGlassUnfold() {
        val sp = FakeSharedPreferences()
        sp.edit().putInt(Prefs.KEY_PREFS_VERSION, Prefs.MOTION_DEFAULTS_VERSION)
            .putString("open_animation", Prefs.OPEN_GLASS_UNFOLD).apply()

        Prefs.migrate(sp)

        val prefs = Prefs.readOnly(sp, emptyMap(), emptySet())
        assertFalse(prefs.swipeUpSearch)
        assertTrue(prefs.glassUnfoldOpen)
    }

    @Test
    fun upgradeFromOlderVersionForcesMotionSettingsOnceAndKeepsOtherPrefs() {
        val sp = FakeSharedPreferences().apply {
            edit()
                .putString("open_animation", Prefs.OPEN_SMOOTH)
                .putBoolean("splash_logo", true)
                .putBoolean("open_app_haptics", false)
                .putBoolean("unlock_settle", false)
                .putInt("home_cols", 5)
                .apply()
        }

        Prefs.migrate(sp)

        assertEquals(Prefs.OPEN_GLASS_UNFOLD, sp.getString("open_animation", null))
        assertFalse(sp.getBoolean("splash_logo", true))
        assertTrue(sp.getBoolean("open_app_haptics", false))
        assertTrue(sp.getBoolean("unlock_settle", false))
        assertEquals(5, sp.getInt("home_cols", 4))
        assertEquals(Prefs.MOTION_DEFAULTS_VERSION, sp.getInt(Prefs.KEY_PREFS_VERSION, 0))
    }

    @Test
    fun upgradeFromRecordedOlderVersionMigratesOnce() {
        val sp = FakeSharedPreferences().apply {
            edit()
                .putInt(Prefs.KEY_PREFS_VERSION, Prefs.MOTION_DEFAULTS_VERSION - 1)
                .putString("open_animation", Prefs.OPEN_ZOOM_IN)
                .putBoolean("splash_logo", true)
                .putBoolean("open_app_haptics", false)
                .putBoolean("unlock_settle", false)
                .apply()
        }

        Prefs.migrate(sp)

        assertEquals(Prefs.OPEN_GLASS_UNFOLD, sp.getString("open_animation", null))
        assertFalse(sp.getBoolean("splash_logo", true))
        assertTrue(sp.getBoolean("open_app_haptics", false))
        assertTrue(sp.getBoolean("unlock_settle", false))
        assertEquals(Prefs.MOTION_DEFAULTS_VERSION, sp.getInt(Prefs.KEY_PREFS_VERSION, 0))
    }

    @Test
    fun subsequentRunsRespectUserChoicesAfterMigration() {
        val sp = FakeSharedPreferences()
        Prefs.migrate(sp)

        // User changes the defaults after migration
        sp.edit()
            .putBoolean("swipe_up_search", false)
            .putString("open_animation", Prefs.OPEN_ZOOM_IN)
            .putBoolean("splash_logo", true)
            .putBoolean("open_app_haptics", false)
            .putBoolean("unlock_settle", false)
            .apply()

        // Running migrate again (next app start / future version) must not overwrite user choices
        Prefs.migrate(sp)

        assertFalse(sp.getBoolean("swipe_up_search", true))
        assertEquals(Prefs.OPEN_ZOOM_IN, sp.getString("open_animation", null))
        assertTrue(sp.getBoolean("splash_logo", false))
        assertFalse(sp.getBoolean("open_app_haptics", true))
        assertFalse(sp.getBoolean("unlock_settle", true))
    }

    @Test
    fun unlockSettleStyleIsLiveAndValidatesChoices() {
        assertTrue(Prefs.isLive("unlock_settle"))
        assertTrue(Prefs.isLive("unlock_settle_style"))
        assertTrue(Prefs.SETTLE_OFF in Prefs.UNLOCK_SETTLE_STYLES)
        assertTrue(Prefs.SETTLE_RIPPLE in Prefs.UNLOCK_SETTLE_STYLES)
        assertTrue(Prefs.SETTLE_BLOOM_RISE in Prefs.UNLOCK_SETTLE_STYLES)
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? =
            if (data.containsKey(key)) data[key] as? String else defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            if (data.containsKey(key)) (data[key] as? Set<String>)?.toMutableSet() else defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removed = HashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) { pending[key] = value; removed.remove(key) } }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) { pending[key] = values?.toSet(); removed.remove(key) } }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) { pending[key] = value; removed.remove(key) } }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) { pending[key] = value; removed.remove(key) } }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) { pending[key] = value; removed.remove(key) } }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) { pending[key] = value; removed.remove(key) } }
            override fun remove(key: String?) = apply { if (key != null) { removed.add(key); pending.remove(key) } }
            override fun clear() = apply { clearAll = true; pending.clear(); removed.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                removed.forEach { data.remove(it) }
                data.putAll(pending)
            }
        }
    }
}
