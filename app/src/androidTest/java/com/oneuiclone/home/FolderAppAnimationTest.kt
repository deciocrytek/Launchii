package com.oneuiclone.home

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.test.platform.app.InstrumentationRegistry
import com.oneuiclone.home.device.DeviceProfile
import com.oneuiclone.home.model.AppKey
import com.oneuiclone.home.ui.IconSource
import com.oneuiclone.home.ui.IconView
import com.oneuiclone.home.ui.LargeFolderIconView
import org.junit.Assert.*
import org.junit.Test

class FolderAppAnimationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val dp = DeviceProfile(900, 2000, 2f, Rect(), wholeCols = 4)

    private fun folder(count: Int) = LargeFolderIconView(context, dp).apply {
        apps = List(count) { i ->
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888) to AppKey(ComponentName("test", "App$i"), 0)
        }
        layout(0, 0, 2 * dp.wholeCellWidth, 2 * dp.wholeCellHeight)
    }

    @Test fun sourceMatchesTappedIconAndLeavesItsNeighborsVisible() = instrumentation.runOnMainSync {
        val folder = folder(9)
        for (i in 0..8) {
            val source = IconSource(folder, i)
            val bounds = source.bounds()
            assertEquals(i, folder.hitApp(bounds.exactCenterX(), bounds.exactCenterY()))
            assertTrue(bounds.width() < folder.iconSizePx() / 3)
            assertSame(folder.apps[i].first, source.displayedIcon())
            source.setHidden(true)
            assertTrue(folder.iconVisible)
            assertEquals(i, folder.hiddenSlot)
            source.setHidden(false)
            assertEquals(-1, folder.hiddenSlot)
        }
    }

    @Test fun lateCleanupCannotUnhideAnotherAppInTheSameFolder() = instrumentation.runOnMainSync {
        val folder = folder(12)
        val first = IconSource(folder, 0)
        val next = IconSource(folder, 7)
        assertNotEquals(first, next)
        assertEquals(first, IconSource(folder, 0))
        first.setHidden(true)
        next.setHidden(true)
        first.setHidden(false)
        assertEquals(7, folder.hiddenSlot)
        next.setHidden(false)
        assertEquals(-1, folder.hiddenSlot)
    }

    @Test fun returnFollowsAppAfterReorderAndSkipsOverflow() = instrumentation.runOnMainSync {
        val folder = folder(12)
        val key = folder.apps[6].second as AppKey
        assertEquals(6, folder.slotForKey(key))
        folder.apps = folder.apps.reversed()
        assertEquals(5, folder.slotForKey(key))
        assertEquals(-1, folder.slotForKey(key.copy(userSerial = 1)))
        assertEquals(-1, folder.slotForKey(folder.apps[8].second as AppKey))
    }

    @Test fun regularIconStillUsesItsWholeViewArtwork() = instrumentation.runOnMainSync {
        val view = IconView(context, dp).apply {
            icon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            layout(0, 0, dp.wholeCellWidth, dp.wholeCellHeight)
        }
        val source = IconSource(view)
        assertNull(source.part())
        assertSame(view.icon, source.displayedIcon())
        assertEquals(dp.iconSizePx, source.bounds().width())
        source.setHidden(true)
        assertFalse(view.iconVisible)
        source.setHidden(false)
        assertTrue(view.iconVisible)
    }
}
