package com.cangjievoice.ime.ime

import com.cangjievoice.ime.engine.InputMode
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelQueryTest {
    @Test fun englishSearchAcceptsWordsAndOnlyOneSpace() {
        val search = PanelQuery()
        search.accept(null)
        "hong".forEach { search.type(it, InputMode.CANGJIE_3) }
        repeat(3) { search.accept(null) }
        "kong".forEach { search.type(it, InputMode.CANGJIE_3) }
        assertEquals("hong kong", search.display)
        assertEquals("", search.code)
        search.clear()
        assertEquals("", search.display)
    }

    @Test fun cangjieChoiceKeepsUnfinishedCodesSeparateFromSearchText() {
        val search = PanelQuery()
        search.toggleLanguage()
        search.type('p', InputMode.CANGJIE_3)
        assertEquals("心", search.display)
        assertEquals("", search.text)
        search.accept("心")
        search.type('a', InputMode.CANGJIE_5)
        assertEquals("心日", search.display)
        search.delete()
        assertEquals("心", search.text)
        search.type('h', InputMode.QUICK)
        search.accept("𠮷")
        search.delete()
        assertEquals("心", search.display)
    }

    @Test fun codeLengthFollowsTheLayoutAndSwitchingDiscardsIncompleteCodes() {
        val search = PanelQuery()
        search.toggleLanguage()
        "abcdefff".forEach { search.type(it, InputMode.QUICK) }
        assertEquals("ab", search.code)
        search.clear()
        "abcdefff".forEach { search.type(it, InputMode.CANGJIE_5) }
        assertEquals("abcde", search.code)
        search.toggleLanguage()
        assertEquals("", search.display)
    }

    @Test fun pickerQueriesAreIndependentAndSwitchingKeepsOnlyAcceptedText() {
        val first = PanelQuery()
        val second = PanelQuery()
        "try".forEach { first.type(it, InputMode.CANGJIE_3) }
        first.toggleLanguage()
        first.type('a', InputMode.CANGJIE_3)
        assertEquals("try日", first.display)
        first.toggleLanguage()
        assertEquals("try", first.display)
        second.type('s', InputMode.CANGJIE_3)
        first.clear()
        assertEquals("", first.display)
        assertEquals("s", second.display)
    }
}
