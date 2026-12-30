package com.oneuiclone.home.model

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RewindTest {
    @After fun reset() { HomeItem.unit = 1 }

    private fun folder(id: Long, x: Int, y: Int = 0) =
        HomeItem.Folder(id, "Folder $id", Container.WORKSPACE, 0, x, y)

    private fun frame(vararg items: HomeItem, unit: Int = 1) =
        RewindFrame(100, items.toList(), 2, unit, 4*unit, 6*unit, false)

    @Test fun selectedOnlyAndTheOriginalNeverChanges() {
        val kept = folder(1, 0)
        val before = RewindLayout(listOf(kept), 1)
        val engine = Rewind(before, 4, 6, false)
        val changes = engine.changes(frame(kept, folder(2,1), folder(3,2)), 0)
        val result = engine.Draft(changes.take(1)).finish()
        assertEquals(listOf(1L,2L), result.items.map { it.id })
        result.items.first().x = 3
        assertEquals(0, kept.x)
        assertEquals(1, before.items.size)
    }

    @Test fun occupiedSlotReservesOtherSelectionsAndOffersNewPage() {
        val engine = Rewind(RewindLayout(listOf(folder(1,0)),1), 4, 6, false)
        val draft = engine.Draft(engine.changes(frame(folder(2,0), folder(3,1)), 0))
        assertEquals(2L, draft.conflicts.first().id)
        assertFalse(draft.choose(0,0,0))
        assertFalse(draft.choose(0,1,0))
        assertFalse(draft.choose(1,4,0))
        assertEquals(1, draft.pages)
        assertTrue(draft.choose(1,0,0))
        assertEquals(2, draft.finish().pages)
        assertEquals(0, draft.items.first().x)
        assertEquals(1, draft.items.last().screen)
    }

    @Test fun largeFolderRequiresEntireFreeArea() {
        val engine = Rewind(RewindLayout(listOf(folder(1,1,1)),1), 4, 6, false)
        val draft = engine.Draft(engine.changes(frame(folder(2,0).apply { large = true }),0))
        assertFalse(draft.choose(0,0,0))
        assertFalse(draft.choose(0,3,0))
        assertTrue(draft.choose(0,2,0))
        assertEquals(2, draft.finish().items.size)
    }

    @Test fun moveAcrossPagesReturnsPositionOnlyAndDoesNotDuplicate() {
        val live = folder(1,1).apply { screen = 1; title = "Today" }
        val engine = Rewind(RewindLayout(listOf(live),2),4,6,false)
        val changes = engine.changes(frame(folder(1,0)),0)
        assertNotNull(changes.single().current)
        val result = engine.Draft(changes).finish().items.single() as HomeItem.Folder
        assertEquals("Today", result.title)
        assertEquals(0, result.screen)
        assertEquals(1, live.screen)
    }

    @Test fun simultaneousSwapDoesNotCreateFalseConflicts() {
        val engine = Rewind(RewindLayout(listOf(folder(1,0),folder(2,1)),1),4,6,false)
        val changes = engine.changes(frame(folder(1,1),folder(2,0)),0)
        val result = engine.Draft(changes).finish()
        assertEquals(listOf(1,0), result.items.map { it.x })
        assertEquals(1, engine.Draft(changes.take(1)).conflicts.size)
    }

    @Test fun olderGridScalesIntoSubdivisionsAndBack() {
        HomeItem.unit = 2
        val engine = Rewind(RewindLayout(listOf(folder(1,4)),1),8,12,false)
        val changes = engine.changes(frame(folder(1,2),folder(2,1,3)),0)
        assertEquals(2, changes.single().target.x)
        assertEquals(6, changes.single().target.y)
        HomeItem.unit = 1
        val whole = Rewind(RewindLayout(emptyList(),1),4,6,false)
        assertEquals(1,whole.changes(frame(folder(1,3),unit=2),0).single().target.x)
    }

    @Test fun hiddenDockAndDeletedPageNeedExplicitPlacement() {
        val engine = Rewind(RewindLayout(emptyList(),1),4,7,true)
        val dock = folder(1,0).apply { container = Container.HOTSEAT }
        val item = folder(2,2).apply { screen = 1 }
        val draft = engine.Draft(engine.changes(frame(dock,item),1))
        assertEquals(2,draft.conflicts.size)
        assertTrue(draft.choose(0,1,2))
        assertTrue(draft.choose(0,2,2))
        assertTrue(draft.finish().items.all { it.container == Container.WORKSPACE })
    }
}
