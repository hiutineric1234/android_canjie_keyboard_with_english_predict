package com.cangjievoice.ime.learning

import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType
import com.cangjievoice.ime.engine.InputMode
import org.junit.Assert.*
import org.junit.Test

class AdaptiveRankingTest {
    private val votes = LearningScores()
    private fun rank(rows: List<Candidate>, mode: InputMode, raw: String? = null) =
        AdaptiveRanking.rank(rows, mode, raw, votes, 1)

    @Test fun preservesChineseSpaceAndExactPrefixGroups() {
        for (mode in listOf(InputMode.CANGJIE_3, InputMode.CANGJIE_5, InputMode.QUICK)) {
            val rows = listOf("甲", "乙", "丙").map { Candidate(it, CandidateType.CANGJIE_EXACT) } +
                listOf("丁", "戊").map { Candidate(it, CandidateType.CANGJIE_PREFIX) }
            val original = rank(rows, mode, "a")
            assertNull(original.idFor(rows.first()))
            repeat(3) { votes.record(original.idFor(rows.last())!!) }
            repeat(2) { votes.record(original.idFor(rows[2])!!) }
            assertEquals(listOf("甲", "丙", "乙", "戊", "丁"), rank(rows, mode, "a").rows.map { it.text })
        }
    }

    @Test fun correctionsHaveNoLearningIdsAndKeepTheirOrder() {
        val rows = listOf(
            Candidate("儳", CandidateType.CANGJIE_PREFIX),
            Candidate("你", CandidateType.CANGJIE_CORRECTION),
            Candidate("可", CandidateType.CANGJIE_CORRECTION),
        )
        val batch = rank(rows, InputMode.CANGJIE_3, "onr")
        assertNull(batch.idFor(rows[1]))
        assertNull(batch.idFor(rows[2]))
        assertEquals(rows, batch.rows)
    }

    @Test fun excludesRawInputAndPersonalChoicesFromLearningAndMovement() {
        val rows = listOf(
            Candidate("answer", CandidateType.ENGLISH_WORD),
            Candidate("alex@example.com", CandidateType.PERSONAL),
            Candidate("AN", CandidateType.ENGLISH_WORD),
            Candidate("another", CandidateType.ENGLISH_WORD),
        )
        val original = rank(rows, InputMode.ENGLISH, "an")
        assertNull(original.idFor(rows[1]))
        assertNull(original.idFor(rows[2]))
        assertNull(original.idFor(rows.last().copy()))
        repeat(2) { votes.record(original.idFor(rows.last())!!) }
        assertEquals(listOf(rows.last(), rows[1], rows[2], rows.first()), rank(rows, InputMode.ENGLISH, "an").rows)
    }

    @Test fun promotesOnlyWithinComparableNextWordsAndPreservesSpaces() {
        val rows = listOf("book", "買", "問").map { Candidate(it, CandidateType.NEXT_WORD) }
        val mode = InputMode.CANGJIE_3
        val id = rank(rows, mode).idFor(rows.last())!!
        votes.record(id)
        assertEquals(rows, rank(rows, mode).rows)
        votes.record(id)
        assertSame(rows.last(), rank(rows, mode).rows.first())
        assertEquals(rows, rank(rows, InputMode.QUICK).rows)
        val different = listOf(Candidate("去", CandidateType.NEXT_WORD)) + rows.drop(1)
        assertEquals(different, rank(different, mode).rows)
        assertFalse(rank(rows, mode).rows.any { it.appendSpace })
        val english = listOf("morning", "night").map { Candidate(it, CandidateType.ENGLISH_WORD, appendSpace = true) }
        repeat(2) { votes.record(rank(english, InputMode.ENGLISH).idFor(english.last())!!) }
        assertSame(english.last(), rank(english, InputMode.ENGLISH).rows.first())
    }

    @Test fun tiesAreStableAndTheTypedPrefixDoesNotIdentifyTheSelection() {
        val rows = listOf("help", "hello", "helpful").map { Candidate(it, CandidateType.ENGLISH_WORD) }
        val batch = rank(rows, InputMode.ENGLISH, "he")
        for (c in rows.reversed()) {
            val id = batch.idFor(c)!!
            assertEquals(64, id.length)
            assertEquals(id, rank(rows, InputMode.ENGLISH, "hel").idFor(c))
            repeat(2) { votes.record(id) }
        }
        assertEquals(rows, rank(rows, InputMode.ENGLISH, "hel").rows)
    }
}
