package com.cangjievoice.ime.learning

import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType
import com.cangjievoice.ime.engine.InputMode
import java.security.MessageDigest
import java.util.IdentityHashMap
import java.util.Locale

/** Only objects from this particular strip/grid can earn a count. */
internal class RankedSuggestions(
    val rows: List<Candidate>,
    private val ids: Map<Candidate, String> = emptyMap(),
    val generation: Long? = null,
) {
    fun idFor(candidate: Candidate): String? = ids[candidate]
}

/** Only the dictionary's options identify a choice. Neither input nor preceding text is hashed. */
internal object AdaptiveRanking {
    private const val HEX = "0123456789abcdef"
    private fun MessageDigest.key(value: String): String {
        val bytes = digest(value.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                append(HEX[(b.toInt() ushr 4) and 15])
                append(HEX[b.toInt() and 15])
            }
        }
    }

    /** A null composing value denotes next words, including English follow-ups. */
    fun rank(
        rows: List<Candidate>,
        mode: InputMode,
        composing: String?,
        scores: LearningScores,
        generation: Long,
    ): RankedSuggestions {
        val next = composing == null
        val positions = rows.indices.filter { i ->
            val c = rows[i]
            c.type != CandidateType.PERSONAL &&
                c.type != CandidateType.CANGJIE_CORRECTION &&
                !(c.type == CandidateType.ENGLISH_WORD && c.text.equals(composing, ignoreCase = true)) &&
                c.text.isNotBlank()
        }
        if (positions.size < 2) return RankedSuggestions(rows)
        // Partition follow-ups by their two default suggestions, not by a user's sentence.
        val scope = if (next) "next|" + positions.take(2).joinToString("|") {
            rows[it].text.lowercase(Locale.ROOT)
        } else "word"
        val digest = MessageDigest.getInstance("SHA-256")
        val ids = IdentityHashMap<Candidate, String>()
        val out = rows.toMutableList()
        // Preserve exact/prefix/translation lanes, raw English spelling, and Chinese Space.
        for ((kind, slots) in positions.groupBy { rows[it].type }) {
            val movable = slots.filterNot { it == 0 && !next && mode.isChinese }
            if (movable.size < 2) continue
            val byScore = movable.map { index ->
                val item = rows[index]
                val id = digest.key(mode.id + "|" + scope + "|" + kind.name + "|" +
                    item.text.lowercase(Locale.ROOT))
                ids[item] = id
                // A single accidental tap should not reorder a list. Ties retain dictionary order.
                item to scores.score(id).let { if (it >= 2) it else 0 }
            }.sortedByDescending { it.second }
            movable.forEachIndexed { i, index -> out[index] = byScore[i].first }
        }
        return RankedSuggestions(out, ids, generation)
    }
}
