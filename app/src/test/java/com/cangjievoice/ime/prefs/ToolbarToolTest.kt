package com.cangjievoice.ime.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarToolTest {
    @Test
    fun simpleLayoutKeepsPinnedToolsAccessibleWithoutChangingTheirOrder() {
        val layout = ToolbarLayoutHelper.parse("emoji,numpad", "settings")
        assertEquals(layout.pinned + layout.folder, layout.folderItems(true))
        assertEquals(layout.folder, layout.folderItems(false))
        assertEquals(ToolbarTool.entries.toSet(), layout.folderItems(true).toSet())
    }

    @Test
    fun upgradingPreservesPinOrderAndAddsUtilitiesExactlyOnce() {
        val pinned = "emoji,clipboard,trad_simp"
        val folder = "settings,handwriting,numpad"
        val updated = ToolbarLayoutHelper.parse(pinned, folder)
        assertEquals(pinned, ToolbarLayoutHelper.serialize(updated.pinned))
        assertEquals(folder + ",currency,phrases,symbols,date_time", ToolbarLayoutHelper.serialize(updated.folder))
        assertEquals(updated, ToolbarLayoutHelper.parse(pinned, ToolbarLayoutHelper.serialize(updated.folder)))
    }

    @Test
    fun defaultLayoutPutsAllToolsInFolder() {
        val layout = ToolbarLayoutHelper.defaultLayout()
        assertTrue(layout.pinned.isEmpty())
        assertEquals(ToolbarTool.entries.toList(), layout.folder)
    }

    @Test
    fun parseSerializeRoundTripDeduplicatesCapsAndRecoversMissing() {
        val rawPinned = "numpad,emoji,numpad,handwriting,clipboard,trad_simp,settings"
        val rawFolder = "emoji,unknown,trad_simp"
        val parsed = ToolbarLayoutHelper.parse(rawPinned, rawFolder)

        assertEquals(ToolbarTool.MAX_PINNED, parsed.pinned.size)
        assertEquals(
            listOf(
                ToolbarTool.NUMPAD,
                ToolbarTool.EMOJI,
                ToolbarTool.HANDWRITING,
                ToolbarTool.CLIPBOARD,
                ToolbarTool.TRAD_SIMP,
            ),
            parsed.pinned,
        )
        assertEquals(listOf(ToolbarTool.SETTINGS, ToolbarTool.CURRENCY, ToolbarTool.PHRASES,
            ToolbarTool.SYMBOLS, ToolbarTool.DATE_TIME), parsed.folder)

        val roundTrip = ToolbarLayoutHelper.parse(
            ToolbarLayoutHelper.serialize(parsed.pinned),
            ToolbarLayoutHelper.serialize(parsed.folder),
        )
        assertEquals(parsed, roundTrip)

        val missingRecovered = ToolbarLayoutHelper.parse("emoji", "")
        assertEquals(listOf(ToolbarTool.EMOJI), missingRecovered.pinned)
        assertEquals(ToolbarTool.entries.size - 1, missingRecovered.folder.size)
    }

    @Test
    fun pinToToolbarInsertsAtRequestedPositionAndEvictsOverflow() {
        var layout = ToolbarLayoutHelper.defaultLayout()
        layout = ToolbarLayoutHelper.pinToToolbar(layout, ToolbarTool.EMOJI, 0)
        layout = ToolbarLayoutHelper.pinToToolbar(layout, ToolbarTool.NUMPAD, 0)
        layout = ToolbarLayoutHelper.pinToToolbar(layout, ToolbarTool.TRAD_SIMP, 1)
        assertEquals(
            listOf(ToolbarTool.NUMPAD, ToolbarTool.TRAD_SIMP, ToolbarTool.EMOJI),
            layout.pinned,
        )

        layout = ToolbarLayoutHelper.pinToToolbar(layout, ToolbarTool.HANDWRITING, 99)
        layout = ToolbarLayoutHelper.pinToToolbar(layout, ToolbarTool.CLIPBOARD, 99)
        assertEquals(ToolbarTool.MAX_PINNED, layout.pinned.size)

        // Pinning a 6th tool evicts the last non-new tool (CLIPBOARD) to the front of folder
        layout = ToolbarLayoutHelper.pinToToolbar(layout, ToolbarTool.SETTINGS, 0)
        assertEquals(ToolbarTool.MAX_PINNED, layout.pinned.size)
        assertEquals(ToolbarTool.SETTINGS, layout.pinned.first())
        assertEquals(ToolbarTool.CLIPBOARD, layout.folder.first())
    }

    @Test
    fun reorderToolbarReorderFolderAndMoveToFolder() {
        var layout = ToolbarLayout(
            pinned = listOf(ToolbarTool.TRAD_SIMP, ToolbarTool.EMOJI, ToolbarTool.NUMPAD),
            folder = listOf(ToolbarTool.HANDWRITING, ToolbarTool.CLIPBOARD, ToolbarTool.SETTINGS),
        )

        layout = ToolbarLayoutHelper.reorderToolbar(layout, ToolbarTool.NUMPAD, 0)
        assertEquals(
            listOf(ToolbarTool.NUMPAD, ToolbarTool.TRAD_SIMP, ToolbarTool.EMOJI),
            layout.pinned,
        )

        layout = ToolbarLayoutHelper.reorderFolder(layout, ToolbarTool.SETTINGS, 0)
        assertEquals(
            listOf(ToolbarTool.SETTINGS, ToolbarTool.HANDWRITING, ToolbarTool.CLIPBOARD),
            layout.folder,
        )

        layout = ToolbarLayoutHelper.moveToFolder(layout, ToolbarTool.EMOJI, 1)
        assertEquals(listOf(ToolbarTool.NUMPAD, ToolbarTool.TRAD_SIMP), layout.pinned)
        assertEquals(
            listOf(ToolbarTool.SETTINGS, ToolbarTool.EMOJI, ToolbarTool.HANDWRITING, ToolbarTool.CLIPBOARD),
            layout.folder,
        )
    }
}
