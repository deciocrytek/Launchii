package com.oneuiclone.home.model

import android.content.ComponentName
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubdivisionsTest {
    @After fun reset() { HomeItem.unit = 1 }

    private val provider = ComponentName("com.example", "com.example.Widget")

    private fun app(id: Long, x: Int, y: Int) =
        HomeItem.App(id, AppKey(provider, 0), Container.WORKSPACE, 0, x, y)

    private fun folder(id: Long, x: Int, y: Int, large: Boolean = false) =
        HomeItem.Folder(id, "F$id", Container.WORKSPACE, 0, x, y, large = large)

    private fun widget(id: Long, x: Int, y: Int, sx: Int, sy: Int) =
        HomeItem.Widget(id, id.toInt(), provider, Container.WORKSPACE, 0, x, y, sx, sy)

    @Test fun widgetAndAppCanShareHalfSpaceWithoutPushing() {
        HomeItem.unit = 2
        val split = widget(1, 4, 6, 2, 2)
        val battery = widget(2, 0, 6, 4, 2)
        val weather = widget(3, 0, 0, 8, 6)
        assertTrue(WorkspaceModel.isLoose(split))
        assertTrue(WorkspaceModel.isLoose(battery))
        assertTrue(WorkspaceModel.isLoose(weather))

        // App placed in any of the 8 half-space positions around a 1×1 widget does not block/push it.
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            assertFalse("dx=$dx dy=$dy", WorkspaceModel.blocks(4 + dx, 6 + dy, 2, 2, loose = true, split))
        }
        // Same exact spot still clashes.
        assertTrue(WorkspaceModel.blocks(4, 6, 2, 2, loose = true, split))

        // App placed half a space below or beside a 2×1 widget does not push it; full space inside does.
        assertFalse(WorkspaceModel.blocks(0, 7, 2, 2, loose = true, battery))
        assertFalse(WorkspaceModel.blocks(1, 7, 2, 2, loose = true, battery))
        assertFalse(WorkspaceModel.blocks(3, 6, 2, 2, loose = true, battery))
        assertTrue(WorkspaceModel.blocks(0, 6, 2, 2, loose = true, battery))
        assertTrue(WorkspaceModel.blocks(1, 6, 2, 2, loose = true, battery))
        assertTrue(WorkspaceModel.blocks(2, 6, 2, 2, loose = true, battery))

        // Widgets placed half a space into another widget or app do not block/push each other.
        assertFalse(WorkspaceModel.blocks(0, 5, 4, 2, loose = true, weather))
        assertFalse(WorkspaceModel.blocks(3, 6, 2, 2, loose = true, battery))
        assertFalse(WorkspaceModel.blocks(1, 6, 4, 2, loose = true, split))
        assertTrue(WorkspaceModel.blocks(2, 6, 4, 2, loose = true, split))

        // A widget moved half a space down over a row of apps does not push those apps.
        val below = app(4, 0, 8)
        assertFalse(WorkspaceModel.blocks(0, 7, 4, 2, loose = true, below))
        assertTrue(WorkspaceModel.blocks(0, 8, 4, 2, loose = true, below))
    }

    @Test fun thinSubdivisionWidgetStillBlocksFullHeightOverlap() {
        HomeItem.unit = 2
        val thin = widget(1, 0, 6, 4, 1)
        // Horizontally offset by a half-space edge is allowed.
        assertFalse(WorkspaceModel.blocks(3, 6, 4, 1, loose = true, thin))
        // Covering its full 1-subdivision height blocks.
        assertTrue(WorkspaceModel.blocks(0, 6, 2, 2, loose = true, thin))
        assertTrue(WorkspaceModel.blocks(0, 5, 2, 2, loose = true, thin))
        // Adjacent non-overlapping row does not block.
        assertFalse(WorkspaceModel.blocks(0, 7, 2, 2, loose = true, thin))
    }

    @Test fun wholeGridStaysStrictWithoutSubdivisions() {
        HomeItem.unit = 1
        val battery = widget(1, 0, 3, 2, 1)
        val largeFolder = folder(2, 2, 3, large = true)
        assertFalse(WorkspaceModel.isLoose(battery))
        assertFalse(WorkspaceModel.isLoose(largeFolder))
        assertTrue(WorkspaceModel.blocks(1, 3, 1, 1, loose = false, battery))
        assertFalse(WorkspaceModel.blocks(2, 3, 1, 1, loose = false, battery))
    }
}
