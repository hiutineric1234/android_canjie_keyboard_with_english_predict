package com.cangjievoice.ime.learning

/** Ordered by last selection. Looking up a score must not count as an interaction. */
internal class LearningScores(initial: Map<String, Int> = emptyMap()) {
    private val counts = LinkedHashMap<String, Int>()

    init {
        require(initial.size <= CAPACITY)
        for ((id, count) in initial) {
            validate(id, count)
            counts[id] = count
        }
    }

    fun score(id: String): Int = counts[id] ?: 0

    fun record(id: String) {
        val next = (score(id) + 1).coerceAtMost(MAX_SCORE)
        validate(id, next)
        counts.remove(id)
        if (counts.size >= CAPACITY) {
            // minByOrNull returns the oldest of the least frequently selected entries.
            val victim = counts.entries.minByOrNull { it.value }
            if (victim != null) counts.remove(victim.key)
        }
        counts[id] = next
    }

    fun snapshot(): Map<String, Int> = LinkedHashMap(counts)

    companion object {
        const val CAPACITY = 512
        const val MAX_SCORE = 32
        const val ID_LENGTH = 64

        fun validate(id: String, score: Int) {
            require(score in 1..MAX_SCORE)
            require(id.length == ID_LENGTH && id.all { it in '0'..'9' || it in 'a'..'f' })
        }
    }
}
