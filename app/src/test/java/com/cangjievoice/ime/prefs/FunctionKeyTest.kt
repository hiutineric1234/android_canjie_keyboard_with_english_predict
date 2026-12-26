package com.cangjievoice.ime.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

class FunctionKeyTest {
    @Test
    fun stableIdsFollowTheSettingsOrderAndRoundTrip() {
        val options = FunctionKey.options(offline = false)
        assertEquals(
            listOf("all", "emoji", "clipboard", "handwriting", "voice", "numpad", "trad_simp", "settings", "language",
                "currency", "phrases", "symbols", "date_time"),
            options.map { it.id },
        )
        for (key in options) assertEquals(key, FunctionKey.fromId(key.id))
        for (id in listOf(null, "", "retired_tool")) assertEquals(FunctionKey.ALL, FunctionKey.fromId(id))
    }

    @Test
    fun toolbarShortcutsShareTheirToolIdentityAndLabel() {
        assertEquals(ToolbarTool.entries.toSet(), FunctionKey.entries.mapNotNull { it.tool }.toSet())
        for (tool in ToolbarTool.entries) {
            val key = FunctionKey.fromId(tool.id)
            assertEquals(tool, key.tool)
            assertEquals(tool.label, key.label)
        }
        assertEquals(
            listOf("全部工具", "語音輸入", "中/英切換"),
            FunctionKey.entries.filter { it.tool == null }.map { it.label },
        )
    }

    @Test
    fun offlineOptionsKeepLocalToolsAndDirectClipboardPasteInOrder() {
        assertEquals(
            listOf("all", "emoji", "clipboard", "numpad", "trad_simp", "settings", "language",
                "currency", "phrases", "symbols", "date_time"),
            FunctionKey.options(offline = true).map { it.id },
        )
    }

    @Test
    fun unavailableToolsTemporarilyFallBackWithoutLosingTheSavedChoice() {
        for (selected in FunctionKey.entries) {
            val saved = selected.id
            val restricted = selected == FunctionKey.HANDWRITING || selected == FunctionKey.VOICE
            val fallback = if (restricted) FunctionKey.ALL else selected
            assertEquals(fallback, FunctionKey.effective(selected, offline = false, privateField = true))
            assertEquals(fallback, FunctionKey.effective(selected, offline = true, privateField = false))
            assertEquals(fallback, FunctionKey.effective(selected, offline = true, privateField = true))
            assertEquals(selected, FunctionKey.effective(FunctionKey.fromId(saved), offline = false, privateField = false))
        }
    }
}
