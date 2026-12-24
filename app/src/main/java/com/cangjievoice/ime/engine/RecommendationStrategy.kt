package com.cangjievoice.ime.engine

import java.util.Locale

/**
 * Context passed into [RecommendationStrategy.rank] for every keystroke.
 *
 * This file is intentionally self-contained pure Kotlin (zero Android imports) so you can
 * share it directly with ChatGPT or another LLM to customize candidate ranking, merging,
 * typo correction, context-aware boosts, or user-habit scoring.
 */
data class RecommendationContext(
    /** Exact text currently in the composing buffer (e.g. "oiar", "Hello", "o*r"). */
    val rawInput: String,
    /** Lowercased ASCII letters extracted from [rawInput] (empty if wildcard-only). */
    val normalizedAlpha: String,
    /** Active keyboard mode (CANGJIE_3, CANGJIE_5, QUICK, or ENGLISH). */
    val mode: InputMode,
    /** Up to 64 characters immediately before the cursor in the active text field. */
    val beforeCursorText: String,
    /** Runtime preferences & query limits. */
    val options: QueryOptions,
)

/**
 * Raw SQLite lookup results gathered by [ImeEngine] before ranking and merging.
 */
data class RawLookupPool(
    val cangjieExact: List<CangjieRow> = emptyList(),
    val cangjiePrefix: List<CangjieRow> = emptyList(),
    val englishExact: List<EnglishRow> = emptyList(),
    val englishPrefix: List<EnglishRow> = emptyList(),
    val englishFuzzy: List<EnglishRow> = emptyList(),
    val enToZhExact: List<EnZhRow> = emptyList(),
    val enToZhPrefix: List<EnZhRow> = emptyList(),
)

/**
 * Pluggable candidate recommendation & ranking interface.
 * Swap out [BasicRecommendationStrategy] in [ImeEngine] with your improved implementation.
 */
interface RecommendationStrategy {
    fun rank(ctx: RecommendationContext, pool: RawLookupPool): List<Candidate>
}

/**
 * Clean baseline recommendation algorithm:
 * - Cangjie 3 / 5:
 *   - Wildcard (`*`) returns exact matches with full radical hints.
 *   - Exact Cangjie code (<= 5 chars) stays FIRST to protect muscle memory on Space.
 *   - When no exact Cangjie match exists (e.g. "hello", "apple"), inline English & EN->ZH
 *     move to the front automatically.
 *   - Prefix preview matches follow with remaining radical hints.
 * - Quick (速成):
 *   - 1-2 char codes show top 12 Quick characters first, then inline English / EN->ZH,
 *     then the remaining Quick candidates.
 *   - 3+ char inputs (exceeding Quick's 2-key max) surface inline English & EN->ZH first.
 * - English:
 *   - Exact match -> frequency-ranked prefix matches -> Damerau-Levenshtein <= 1 typo fallback.
 *   - Always keeps the exact raw typed word selectable.
 */
class BasicRecommendationStrategy : RecommendationStrategy {

    override fun rank(ctx: RecommendationContext, pool: RawLookupPool): List<Candidate> {
        return when (ctx.mode) {
            InputMode.CANGJIE_3 -> rankCangjie(ctx, pool, useCj5Hint = false)
            InputMode.CANGJIE_5 -> rankCangjie(ctx, pool, useCj5Hint = true)
            InputMode.QUICK -> rankQuick(ctx, pool)
            InputMode.ENGLISH -> rankEnglish(ctx, pool)
        }
    }

    private fun rankCangjie(
        ctx: RecommendationContext,
        pool: RawLookupPool,
        useCj5Hint: Boolean,
    ): List<Candidate> {
        val alpha = ctx.normalizedAlpha
        val isWildcard = '*' in ctx.rawInput
        val seenChars = HashSet<String>()
        val exact = mutableListOf<Candidate>()
        val prefix = mutableListOf<Candidate>()

        for (row in pool.cangjieExact) {
            if (seenChars.add(row.ch)) {
                val hint = if (isWildcard) CangjieRadicals.codeToRadicals(row.code) else ""
                exact.add(Candidate(text = row.ch, type = CandidateType.CANGJIE_EXACT, hint = hint))
            }
        }

        if (isWildcard) {
            return exact.take(ctx.options.limit)
        }

        for (row in pool.cangjiePrefix) {
            if (row.code == alpha) continue
            if (seenChars.add(row.ch)) {
                val remaining = if (row.code.startsWith(alpha)) {
                    row.code.substring(alpha.length)
                } else {
                    row.code
                }
                prefix.add(
                    Candidate(
                        text = row.ch,
                        type = CandidateType.CANGJIE_PREFIX,
                        hint = CangjieRadicals.codeToRadicals(remaining),
                    )
                )
            }
        }

        val inlineEnglish = if (ctx.options.inlineEnglishEnabled && alpha.length >= 2) {
            mergeInlineEnglishAndZh(pool, useCj5Hint, ctx.options.enToZhEnabled)
        } else {
            emptyList()
        }

        val result = ArrayList<Candidate>(exact.size + inlineEnglish.size + prefix.size)
        if (exact.isNotEmpty()) {
            // Exact Cangjie matches stay #1 so Space always commits expected Chinese characters.
            result.addAll(exact)
            result.addAll(inlineEnglish)
            result.addAll(prefix)
        } else {
            // No exact Cangjie match (likely typing an English word mid-Cangjie): show English/EN->ZH first.
            result.addAll(inlineEnglish)
            result.addAll(prefix)
        }
        return result.take(ctx.options.limit)
    }

    private fun rankQuick(ctx: RecommendationContext, pool: RawLookupPool): List<Candidate> {
        val alpha = ctx.normalizedAlpha
        val isWildcard = '*' in ctx.rawInput
        val seenChars = HashSet<String>()
        val exact = mutableListOf<Candidate>()

        for (row in pool.cangjieExact) {
            if (seenChars.add(row.ch)) {
                val hint = if (isWildcard) CangjieRadicals.codeToRadicals(row.code) else ""
                exact.add(Candidate(text = row.ch, type = CandidateType.CANGJIE_EXACT, hint = hint))
            }
        }

        if (isWildcard) {
            return exact.take(60)
        }

        val inlineEnglish = if (ctx.options.inlineEnglishEnabled && alpha.length >= 2) {
            mergeInlineEnglishAndZh(pool, useCj5Hint = false, enToZhEnabled = ctx.options.enToZhEnabled)
        } else {
            emptyList()
        }

        val result = ArrayList<Candidate>(exact.size + inlineEnglish.size)
        if (alpha.length <= 2 && exact.isNotEmpty()) {
            result.addAll(exact.take(12))
            result.addAll(inlineEnglish)
            result.addAll(exact.drop(12))
        } else {
            // Quick codes are max 2 letters -> surface inline English & EN->ZH immediately.
            result.addAll(inlineEnglish)
            result.addAll(exact)
        }
        return result.take(maxOf(ctx.options.limit, 60))
    }

    private fun mergeInlineEnglishAndZh(
        pool: RawLookupPool,
        useCj5Hint: Boolean,
        enToZhEnabled: Boolean,
    ): List<Candidate> {
        val enWords = ArrayList<Candidate>(4)
        val seenWords = HashSet<String>()

        for (row in pool.englishExact) {
            if (seenWords.add(row.word.lowercase(Locale.ROOT))) {
                enWords.add(
                    Candidate(
                        text = row.word,
                        type = CandidateType.ENGLISH_WORD,
                        hint = "EN",
                        appendSpace = true,
                    )
                )
            }
        }
        if (enWords.size < 4) {
            for (row in pool.englishPrefix) {
                if (seenWords.add(row.word.lowercase(Locale.ROOT))) {
                    enWords.add(
                        Candidate(
                            text = row.word,
                            type = CandidateType.ENGLISH_WORD,
                            hint = "EN",
                            appendSpace = true,
                        )
                    )
                    if (enWords.size >= 4) break
                }
            }
        }

        val zhHints = ArrayList<Candidate>(3)
        if (enToZhEnabled) {
            val seenTrad = HashSet<String>()
            for (row in pool.enToZhExact) {
                if (seenTrad.add(row.trad)) {
                    val rad = if (useCj5Hint) row.cj5Radicals else row.cj3Radicals
                    zhHints.add(Candidate(text = row.trad, type = CandidateType.EN_TO_ZH, hint = rad))
                    if (zhHints.size >= 3) break
                }
            }
            if (zhHints.size < 3) {
                for (row in pool.enToZhPrefix) {
                    if (seenTrad.add(row.trad)) {
                        val rad = if (useCj5Hint) row.cj5Radicals else row.cj3Radicals
                        zhHints.add(Candidate(text = row.trad, type = CandidateType.EN_TO_ZH, hint = rad))
                        if (zhHints.size >= 3) break
                    }
                }
            }
        }

        // Interleave Windows-style: top EN word, top EN->ZH translation with radicals, then remaining.
        val merged = ArrayList<Candidate>(enWords.size + zhHints.size)
        if (zhHints.isNotEmpty() && enWords.isNotEmpty()) {
            merged.add(enWords[0])
            merged.add(zhHints[0])
            merged.addAll(enWords.drop(1))
            merged.addAll(zhHints.drop(1))
        } else {
            merged.addAll(enWords)
            merged.addAll(zhHints)
        }
        return merged
    }

    private fun rankEnglish(ctx: RecommendationContext, pool: RawLookupPool): List<Candidate> {
        val key = ctx.normalizedAlpha
        val result = mutableListOf<Candidate>()
        val seen = HashSet<String>()

        for (row in pool.englishExact) {
            val formatted = applyCapitalization(row.word, ctx.options.capitalizeMode)
            if (seen.add(formatted)) {
                result.add(Candidate(formatted, CandidateType.ENGLISH_WORD, appendSpace = true))
            }
        }

        for (row in pool.englishPrefix) {
            val formatted = applyCapitalization(row.word, ctx.options.capitalizeMode)
            if (seen.add(formatted)) {
                result.add(Candidate(formatted, CandidateType.ENGLISH_WORD, appendSpace = true))
                if (result.size >= 10) break
            }
        }

        if (result.size < 4 && key.length >= 2 && pool.englishFuzzy.isNotEmpty()) {
            val fuzzyMatches = mutableListOf<Pair<EnglishRow, Int>>()
            for (row in pool.englishFuzzy) {
                if (damerauLevenshteinAtMost1(key, row.key) == 1) {
                    fuzzyMatches.add(row to row.freq)
                }
            }
            fuzzyMatches.sortByDescending { it.second }
            for ((row, _) in fuzzyMatches) {
                val formatted = applyCapitalization(row.word, ctx.options.capitalizeMode)
                if (seen.add(formatted)) {
                    result.add(Candidate(formatted, CandidateType.ENGLISH_WORD, appendSpace = true))
                    if (result.size >= 8) break
                }
            }
        }

        // Always keep the exact raw typed word selectable.
        if (seen.add(ctx.rawInput)) {
            val insertPos = if (result.isEmpty()) 0 else minOf(2, result.size)
            result.add(insertPos, Candidate(ctx.rawInput, CandidateType.ENGLISH_WORD, appendSpace = true))
        }

        return result.take(ctx.options.limit)
    }

    private fun applyCapitalization(word: String, mode: CapitalizeMode): String {
        if (word.isEmpty()) return word
        return when (mode) {
            CapitalizeMode.NONE -> word
            CapitalizeMode.ALL_UPPER -> word.uppercase(Locale.ROOT)
            CapitalizeMode.FIRST_UPPER -> {
                if (word[0].isUpperCase()) word
                else word[0].uppercaseChar() + word.substring(1)
            }
        }
    }

    /**
     * Returns 0 if equal, 1 if within optimal string alignment distance 1
     * (single insert, delete, substitution, or adjacent transposition), else 2.
     */
    private fun damerauLevenshteinAtMost1(a: String, b: String): Int {
        if (a == b) return 0
        val la = a.length
        val lb = b.length
        val diff = la - lb
        if (diff > 1 || diff < -1) return 2

        return when (diff) {
            0 -> {
                var firstDiff = -1
                for (i in 0 until la) {
                    if (a[i] != b[i]) {
                        firstDiff = i
                        break
                    }
                }
                if (firstDiff < 0) return 0
                if (firstDiff + 1 < la &&
                    a[firstDiff] == b[firstDiff + 1] &&
                    a[firstDiff + 1] == b[firstDiff]
                ) {
                    for (j in firstDiff + 2 until la) {
                        if (a[j] != b[j]) return 2
                    }
                    return 1
                }
                for (j in firstDiff + 1 until la) {
                    if (a[j] != b[j]) return 2
                }
                1
            }
            1 -> isOneDeletionAway(longer = a, shorter = b)
            else -> isOneDeletionAway(longer = b, shorter = a)
        }
    }

    private fun isOneDeletionAway(longer: String, shorter: String): Int {
        var i = 0
        var j = 0
        var skipped = false
        while (i < longer.length && j < shorter.length) {
            if (longer[i] == shorter[j]) {
                i++
                j++
            } else {
                if (skipped) return 2
                skipped = true
                i++
            }
        }
        return 1
    }
}
