package com.cangjievoice.ime.emoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiHistoryTest {
    @Test fun upgradesLegacyRecentsWithoutChangingOrderOrInventingRepeats() {
        val legacy = "🐶\u001F😄\u001F🐶\u001F⚽"
        val history = EmojiHistory(legacyRecent = legacy)
        assertEquals(listOf("🐶", "😄", "⚽"), history.recent)
        assertTrue(history.frequent.isEmpty())
        history.record("⚽")
        val restored = EmojiHistory(history.encode(), legacy)
        assertEquals(listOf("⚽", "🐶", "😄"), restored.recent)
        assertEquals(listOf("⚽"), restored.frequent)
    }

    @Test fun frequencyWinsAndTiesAreResolvedByRecencyAfterRestart() {
        val history = EmojiHistory()
        listOf("🥇", "🥇", "🥇", "😄", "🌟", "😄", "🌟", "⚽").forEach { history.record(it) }
        val restored = EmojiHistory(history.encode())
        assertEquals(listOf("⚽", "🌟", "😄", "🥇"), restored.recent)
        assertEquals(listOf("🥇", "🌟", "😄"), restored.frequent)
    }

    @Test fun preservesVariantsFlagsKeycapsAndJoinedSequencesExactly() {
        val choices = listOf("👍", "👍🏾", "🐈‍⬛", "🇭🇰", "1️⃣", "#️⃣", "ℹ️", "🧑🏽‍🤝‍🧑🏻", "👨‍👩‍👧‍👦")
        val history = EmojiHistory()
        choices.forEach { assertTrue(history.record(it)) }
        assertEquals(choices.asReversed(), EmojiHistory(history.encode()).recent)
    }

    @Test fun boundedCountsAndHistoryStillAdmitNewFavorites() {
        val history = EmojiHistory()
        val choices = (0..70).map { String(Character.toChars(0x1F600 + it)) }
        choices.forEach { emoji -> repeat(2) { history.record(emoji) } }
        val restored = EmojiHistory(history.encode())
        assertEquals(64, restored.encode().split(' ').size)
        assertEquals(choices.takeLast(28).asReversed(), restored.recent)
        assertEquals(restored.recent, restored.frequent)
        restored.record(choices.first())
        assertFalse(choices.first() in restored.frequent)
        repeat(1200) { restored.record(choices.first()) }
        assertEquals(choices.first(), restored.frequent.first())
        assertTrue(restored.encode().endsWith("999:" + choices.first()))
    }

    @Test fun malformedPreferencesAndOrdinaryTextAreIgnored() {
        val history = EmojiHistory("0:🐶 -2:😄 1:bad 2:🐱 broken 1: 1:hello 1:你好")
        listOf("", " ", "cat", "🐱 😄", "1", "123456", "你好", "🐱\u001F⚽", "🐱:2").forEach {
            assertFalse(history.record(it))
        }
        assertEquals("2:🐱", history.encode())
        assertEquals(listOf("🐱"), history.frequent)
        assertTrue(EmojiHistory().recent.isEmpty())
        assertTrue(EmojiHistory().frequent.isEmpty())
    }
}
