package com.cangjievoice.ime.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarChoicesTest {
    private val initial = ToolbarLayoutHelper.parse("emoji,handwriting,numpad", "settings,currency")

    @Test fun openingAndCancellingLeaveBothListsUntouched() {
        val choices = ToolbarChoices(initial, offline = false)
        assertEquals(initial.pinned + initial.folder, choices.tools)
        assertEquals(initial.pinned, choices.tools.filter(choices::checked))
        assertEquals(initial, choices.layout())
        choices.change(ToolbarTool.EMOJI, false)
        choices.change(ToolbarTool.CURRENCY, true)
        assertEquals("emoji,handwriting,numpad", ToolbarLayoutHelper.serialize(initial.pinned))
        assertEquals(ToolbarTool.SETTINGS, initial.folder.first())
    }

    @Test fun preservesRetainedOrderAndAppendsNewPinsInSelectionOrder() {
        val choices = ToolbarChoices(initial, offline = false)
        choices.change(ToolbarTool.EMOJI, false)
        choices.change(ToolbarTool.CURRENCY, true)
        choices.change(ToolbarTool.SETTINGS, true)
        choices.change(ToolbarTool.EMOJI, true)
        assertFalse(choices.change(ToolbarTool.PHRASES, true))
        assertFalse(choices.checked(ToolbarTool.PHRASES))
        assertEquals("emoji,handwriting,numpad,currency,settings",
            ToolbarLayoutHelper.serialize(choices.layout().pinned))
        choices.change(ToolbarTool.NUMPAD, false)
        assertTrue(choices.change(ToolbarTool.PHRASES, true))
        assertEquals(ToolbarTool.NUMPAD, choices.layout().folder.last())
        assertEquals(ToolbarTool.entries.size, choices.layout().folderItems(true).distinct().size)
    }

    @Test fun offlineRetainsHiddenHandwritingPinAndReservesItsSlot() {
        val choices = ToolbarChoices(initial, offline = true)
        assertFalse(ToolbarTool.HANDWRITING in choices.tools)
        assertFalse(choices.change(ToolbarTool.HANDWRITING, false))
        assertEquals(initial, choices.layout())
        assertEquals(4, choices.limit)
        choices.change(ToolbarTool.CURRENCY, true)
        choices.change(ToolbarTool.DATE_TIME, true)
        assertFalse(choices.change(ToolbarTool.PHRASES, true))
        assertEquals("emoji,handwriting,numpad,currency,date_time",
            ToolbarLayoutHelper.serialize(choices.layout().pinned))
        val idle = ToolbarChoices(ToolbarLayoutHelper.defaultLayout(), offline = true)
        assertEquals(ToolbarTool.MAX_PINNED, idle.limit)
        assertFalse(idle.change(ToolbarTool.HANDWRITING, true))
    }
}
