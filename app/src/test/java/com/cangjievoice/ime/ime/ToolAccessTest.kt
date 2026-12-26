package com.cangjievoice.ime.ime

import com.cangjievoice.ime.prefs.FunctionKey
import com.cangjievoice.ime.prefs.ToolbarTool
import org.junit.Assert.*
import org.junit.Test

class ToolAccessTest {
    private val normal = ToolAccess(active = true, locked = false, InputPrivacy.NORMAL, offline = false)

    @Test fun everyToolHasOneShortcutAndIsIndependentOfToolbarPinning() {
        assertEquals(FunctionKey.entries, normal.shortcuts())
        assertEquals(ToolbarTool.entries.toSet(), normal.shortcuts().mapNotNull { it.tool }.toSet())
        assertTrue(normal.history(true))
        assertFalse(normal.history(false))
    }

    @Test fun directPasteIsDistinctFromOpeningHistory() {
        val history = FunctionKeyFace.of(FunctionKey.CLIPBOARD, history = true, simplified = false)
        val paste = FunctionKeyFace.of(FunctionKey.CLIPBOARD, history = false, simplified = false)
        assertNotEquals(history, paste)
        assertEquals("貼上", paste.badge)
        assertEquals("直接貼上", paste.label)
        assertTrue(history.badge.isEmpty())
    }

    @Test fun staleClicksCannotRunAfterLockOrSessionEnd() {
        for (state in listOf(normal.copy(active = false), normal.copy(locked = true),
            normal.copy(privacy = InputPrivacy.PASSWORD))) {
            assertFalse(state.media)
            assertFalse(state.history(true))
            assertTrue(state.shortcuts().isEmpty())
            assertTrue(ToolbarTool.entries.none(state::allows))
        }
    }

    @Test fun privateAndOfflineModesHaveNoHistoryOrMediaEvenWithSavedShortcut() {
        for (state in listOf(normal.copy(privacy = InputPrivacy.PRIVATE), normal.copy(offline = true))) {
            assertFalse(state.allows(FunctionKey.VOICE))
            assertFalse(state.allows(ToolbarTool.HANDWRITING))
            assertFalse(state.history(true))
            assertTrue(state.allows(ToolbarTool.CLIPBOARD)) // Explicit system paste only.
            assertTrue(state.allows(FunctionKey.EMOJI))
            assertEquals(FunctionKey.ALL, state.shortcut(FunctionKey.VOICE))
            assertEquals(FunctionKey.ALL, state.shortcut(FunctionKey.HANDWRITING))
            assertEquals(FunctionKey.VOICE, normal.shortcut(FunctionKey.VOICE))
        }
    }
}
