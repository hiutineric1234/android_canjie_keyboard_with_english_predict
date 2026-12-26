package com.cangjievoice.ime.ime

import com.cangjievoice.ime.ime.ToolGridShape.Drop
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolGridShapeTest {
    @Test fun expandsToThreeRowsThenFourColumns() {
        for (count in 0..40) {
            val grid = ToolGridShape(count)
            val columns = if (count <= 9) 3 else 4
            assertEquals(columns, grid.columns)
            assertEquals(maxOf(2, (count + columns - 1) / columns), grid.rows)
        }
    }

    @Test fun sixToolsKeepTheOriginalDropTargets() {
        val grid = ToolGridShape(6)
        assertEquals(Drop(5, 2, 1), grid.drop(2.2f / 3, 0.75f))
        assertEquals(Drop(6, 3, 1), grid.drop(2.8f / 3, 0.75f))
        assertEquals(Drop(0, 0, 0), grid.drop(-0.3f, -1f))
        assertEquals(Drop(6, 3, 1), grid.drop(2f, 2f))
    }

    @Test fun sharedSlotsFollowTheTouchedRow() {
        val grid = ToolGridShape(9)
        assertEquals(Drop(6, 3, 1), grid.drop(1f, 0.6f))
        assertEquals(Drop(6, 0, 2), grid.drop(0f, 0.7f))
        assertEquals(Drop(9, 3, 2), grid.drop(1f, 1f))
    }

    @Test fun emptySpaceClampsToTheLastAvailableSlot() {
        assertEquals(Drop(0, 0, 0), ToolGridShape(0).drop(1f, 1f))
        assertEquals(Drop(2, 2, 0), ToolGridShape(2).drop(0f, 0.9f))
        assertEquals(Drop(7, 1, 2), ToolGridShape(7).drop(0.9f, 0.8f))
        assertEquals(Drop(10, 2, 2), ToolGridShape(10).drop(1f, 1f))
        assertEquals(Drop(13, 1, 3), ToolGridShape(13).drop(1f, 1f))
    }

    @Test fun bothEdgesOfEveryTileAreReachableAfterPinningOrFiltering() {
        for (count in 1..24) {
            val grid = ToolGridShape(count)
            for (slot in 0 until count) {
                val row = slot / grid.columns
                val col = slot % grid.columns
                val y = (row + 0.5f) / grid.rows
                assertEquals(Drop(slot, col, row), grid.drop((col + 0.25f) / grid.columns, y))
                assertEquals(Drop(slot + 1, col + 1, row), grid.drop((col + 0.75f) / grid.columns, y))
            }
        }
    }
}
