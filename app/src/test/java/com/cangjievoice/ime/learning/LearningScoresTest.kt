package com.cangjievoice.ime.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LearningScoresTest {
    private fun id(n: Int) = n.toString(16).padStart(64, '0')

    @Test fun countsSaturateAndSnapshotsDoNotFollowLaterSelections() {
        val scores = LearningScores()
        assertEquals(0, scores.score(id(1)))
        scores.record(id(1))
        val snapshot = scores.snapshot()
        repeat(100) { scores.record(id(1)) }
        assertEquals(1, snapshot[id(1)])
        assertEquals(32, scores.score(id(1)))
        assertEquals(0, scores.score(id(2)))
    }

    @Test fun preservesFrequentChoicesAndEvictsOldestOnTiesAfterReload() {
        val scores = LearningScores()
        repeat(512) { scores.record(id(it)) }
        scores.record(id(0))
        scores.record(id(511))
        assertEquals(1, scores.score(id(1)))
        val restored = LearningScores(scores.snapshot())
        restored.record(id(512))
        assertEquals(2, restored.score(id(0)))
        assertEquals(0, restored.score(id(1)))
        assertEquals(1, restored.score(id(2)))
        assertEquals(1, restored.score(id(512)))
        assertEquals(512, restored.snapshot().size)
    }

    @Test fun rejectsFreeTextMalformedIdsAndInvalidCountsBeforeMutation() {
        val scores = LearningScores()
        for (invalid in listOf("word", "你", "f".repeat(65), "X".repeat(64), "")) {
            assertThrows(IllegalArgumentException::class.java) { scores.record(invalid) }
        }
        for (invalid in listOf(-1, 0, 33)) {
            assertThrows(IllegalArgumentException::class.java) { LearningScores(mapOf(id(1) to invalid)) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            LearningScores((0..512).associate { id(it) to 1 })
        }
        assertEquals(emptyMap<String, Int>(), scores.snapshot())
    }
}
