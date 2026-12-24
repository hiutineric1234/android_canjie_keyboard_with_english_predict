package com.cangjievoice.ime.engine

data class CangjieRow(
    val code: String,
    val ch: String,
    val score: Int,
)

data class EnglishRow(
    val key: String,
    val word: String,
    val freq: Int,
)

data class EnZhRow(
    val term: String,
    val trad: String,
    val cj3Radicals: String,
    val cj5Radicals: String,
    val score: Double,
)

// One indexed read per prediction. Try longer matches before generic suffixes.
internal const val PREDICTION_SQL =
    "WITH keys_in_order(priority, exact_key, base_key) AS (VALUES (1,?,?), (2,?,?), (3,?,?), (4,?,?)) " +
        "SELECT coalesce(e.choices, b.choices) FROM keys_in_order k " +
        "JOIN predictions b ON b.prefix = k.base_key " +
        "LEFT JOIN predictions e ON e.prefix = k.exact_key ORDER BY k.priority DESC"

interface DictionaryDataSource {
    fun queryContinuations(suffixes: Array<String>): List<String>
    fun queryCangjieExact(table: String, code: String, limit: Int): List<CangjieRow>
    fun queryCangjiePrefix(table: String, prefix: String, limit: Int): List<CangjieRow>
    fun queryCangjieWildcard(table: String, likePattern: String, limit: Int): List<CangjieRow>
    fun queryEnglishExact(key: String, limit: Int): List<EnglishRow>
    fun queryEnglishPrefix(prefix: String, limit: Int): List<EnglishRow>
    fun queryEnglishFuzzyCandidates(firstChar: String, minLen: Int, maxLen: Int, limit: Int): List<EnglishRow>
    fun queryEnZhExact(term: String, limit: Int): List<EnZhRow>
    fun queryEnZhPrefix(prefix: String, limit: Int): List<EnZhRow>
    fun loadTradToSimpMap(): Map<Char, Char>
    fun lookupCangjieCode(table: String, ch: String): String?
}
