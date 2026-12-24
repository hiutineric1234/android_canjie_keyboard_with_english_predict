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

interface DictionaryDataSource {
    fun queryCangjieExact(table: String, code: String, limit: Int): List<CangjieRow>
    fun queryCangjiePrefix(table: String, prefix: String, limit: Int): List<CangjieRow>
    fun queryCangjieWildcard(table: String, likePattern: String, limit: Int): List<CangjieRow>
    fun queryEnglishExact(key: String, limit: Int): List<EnglishRow>
    fun queryEnglishPrefix(prefix: String, limit: Int): List<EnglishRow>
    fun queryEnglishFuzzyCandidates(firstChar: String, minLen: Int, maxLen: Int, limit: Int): List<EnglishRow>
    fun queryEnZhExact(term: String, limit: Int): List<EnZhRow>
    fun queryEnZhPrefix(prefix: String, limit: Int): List<EnZhRow>
    fun loadTradToSimpMap(): Map<Char, Char>
}
