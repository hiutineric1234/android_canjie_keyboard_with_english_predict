package com.cangjievoice.ime.engine

internal const val PREDICTION_CONTEXT = 4

/** The asset holds ranked continuations. No typing history or full in-memory index. */
internal class ChinesePredictor(
    private val source: DictionaryDataSource,
    private val simplify: (String) -> String,
) {
    fun predict(context: String, simplified: Boolean, limit: Int): List<Candidate> {
        val tail = context.takeLast(PREDICTION_CONTEXT).takeLastWhile {
            it in '一'..'鿿' || it in '㐀'..'䶿'
        }
        if (tail.isEmpty() || limit <= 0) return emptyList()
        val key = simplify(tail)
        val suffixes = Array(2 * PREDICTION_CONTEXT) { "" }
        for (length in 1..key.length) {
            val offset = (length - 1) * 2
            if (!simplified) suffixes[offset] = "@" + tail.takeLast(length)
            suffixes[offset + 1] = key.takeLast(length)
        }
        return source.queryContinuations(suffixes).asSequence()
            .flatMap { it.splitToSequence(' ') }
            .map { if (simplified) simplify(it) else it }
            .distinct()
            .take(limit)
            .map { Candidate(it, CandidateType.NEXT_WORD) }
            .toList()
    }
}
