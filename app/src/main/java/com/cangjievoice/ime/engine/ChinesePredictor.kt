package com.cangjievoice.ime.engine

internal const val PREDICTION_CONTEXT = 4

/** Combine the optional Hong Kong phrases with the existing ranked dictionary. */
internal class ChinesePredictor(
    private val source: DictionaryDataSource,
    private val simplify: (String) -> String,
) {
    private val local by lazy { HongKongPredictions(simplify) }

    fun predict(
        context: String,
        simplified: Boolean,
        limit: Int,
        hongKong: Boolean = true,
        includeEnglish: Boolean = true,
    ): List<Candidate> {
        if (context.isEmpty() || limit <= 0) return emptyList()
        val tail = context.takeLast(PREDICTION_CONTEXT).takeLastWhile(::isPredictionHan)
        val key = simplify(tail)
        val phrases = when {
            !hongKong -> emptyList()
            tail.isEmpty() -> if (includeEnglish) local.afterEnglish(context) else emptyList()
            else -> local.chinese(key)
        }
        val choices = sequence {
            yieldAll(phrases)
            if (tail.isNotEmpty()) {
                for (row in dictionary(tail, key, simplified)) yieldAll(row.splitToSequence(' '))
            }
        }
        return choices
            .filter { word -> includeEnglish || word.none { it in 'A'..'Z' || it in 'a'..'z' } }
            .map { if (simplified) simplify(it) else it }
            .distinct()
            .take(limit)
            .map { Candidate(it, CandidateType.NEXT_WORD) }
            .toList()
    }

    private fun dictionary(tail: String, key: String, simplified: Boolean): List<String> {
        val suffixes = Array(2 * PREDICTION_CONTEXT) { "" }
        for (length in 1..key.length) {
            val offset = (length - 1) * 2
            if (!simplified) suffixes[offset] = "@" + tail.takeLast(length)
            suffixes[offset + 1] = key.takeLast(length)
        }
        return source.queryContinuations(suffixes)
    }
}
