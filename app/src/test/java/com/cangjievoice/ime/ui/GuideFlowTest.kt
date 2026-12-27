package com.cangjievoice.ime.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideFlowTest {
    @Test fun newAndReadyUsersGetTheAppropriateFirstStep() {
        val newUser = GuideFlow(includeSetup = true, toolbarOnly = false)
        assertEquals(GuidePage.SETUP, newUser.page)
        assertTrue(newUser.first)
        val ready = GuideFlow(includeSetup = false, toolbarOnly = false)
        assertEquals(GuidePage.TYPING, ready.page)
        assertEquals(newUser.total - 1, ready.total)
        newUser.next()
        assertEquals(ready.page, newUser.page)
        ready.next()
        assertEquals(GuidePage.TOOLBAR, ready.page)
    }

    @Test fun restoredPageKeepsTheOriginalRouteEvenAfterEnablingTheKeyboard() {
        val first = GuideFlow(true, false)
        first.next()
        first.next()
        val restored = GuideFlow(first.includeSetup, false, first.page.name)
        assertEquals(GuidePage.TOOLBAR, restored.page)
        assertEquals(3, restored.number)
        restored.next()
        assertEquals(GuidePage.SPACEBAR, restored.page)
        restored.next()
        assertEquals(GuidePage.TOOLS, restored.page)
        assertTrue(restored.last)
        restored.next()
        assertTrue(restored.last)
        repeat(8) { restored.back() }
        assertEquals(GuidePage.SETUP, restored.page)
    }

    @Test fun replayToolbarIndependentlyAndRecoverFromInvalidPages() {
        val practice = GuideFlow(true, true, "TYPING")
        assertTrue(practice.first && practice.last)
        assertEquals(GuidePage.TOOLBAR, practice.page)
        assertEquals(GuidePage.TYPING, GuideFlow(false, false, "old").page)
    }
}
