package com.cangjievoice.ime.engine

enum class CandidateType {
    CANGJIE_EXACT,
    CANGJIE_PREFIX,
    NEXT_WORD,
    ENGLISH_WORD,
    PERSONAL,
    EN_TO_ZH,
}

enum class CapitalizeMode {
    NONE,
    FIRST_UPPER,
    ALL_UPPER,
}

data class Candidate(
    val text: String,
    val type: CandidateType,
    val hint: String = "",
    val appendSpace: Boolean = false,
)

data class QueryOptions(
    val inlineEnglishEnabled: Boolean = true,
    val enToZhEnabled: Boolean = true,
    val outputSimplified: Boolean = false,
    val capitalizeMode: CapitalizeMode = CapitalizeMode.NONE,
    val limit: Int = 45,
)
