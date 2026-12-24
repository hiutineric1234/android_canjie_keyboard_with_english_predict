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
    val englishContext: List<String> = emptyList(),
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
 *   - Combine exact words, context, typo corrections and frequency-ranked completions.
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
        fun add(word: String, correction: Boolean = false) {
            val formatted = applyCapitalization(englishCase(word), ctx.options.capitalizeMode)
            if (seen.add(formatted.lowercase(Locale.ROOT))) {
                result.add(Candidate(formatted, CandidateType.ENGLISH_WORD,
                    hint = if (correction) "✓" else "", appendSpace = true))
            }
        }

        pool.englishExact.filter { it.freq >= 5000 }.forEach { add(it.word) }
        if (result.isNotEmpty()) pool.englishFuzzy.firstOrNull()?.let { add(it.word, true) }
        val matches = pool.englishContext.filter { it.replace("'", "").startsWith(key, ignoreCase = true) }
        matches.take(1).forEach { add(it) }
        val best = pool.englishPrefix.firstOrNull { it.key != key }
        val firstFix = pool.englishFuzzy.firstOrNull()
        // Strong completions such as hel → hello stay ahead of speculative short edits.
        if (key.length <= 3 && best != null && best.freq >= 100_000) {
            pool.englishPrefix.filter { it.key != key && it.freq >= 100_000 }.take(3).forEach { add(it.word) }
        } else if (best != null && (firstFix == null || best.freq >= firstFix.freq / 4)) {
            add(best.word)
        }
        pool.englishFuzzy.take(2).forEach { add(it.word, true) }
        pool.englishExact.forEach { add(it.word) }
        matches.drop(1).take(3).forEach { add(it) }
        pool.englishPrefix.take(8).forEach { add(it.word) }
        pool.englishFuzzy.drop(2).forEach { add(it.word, true) }
        if (result.none { it.text == ctx.rawInput }) {
            result.add(minOf(2, result.size), Candidate(ctx.rawInput, CandidateType.ENGLISH_WORD, appendSpace = true))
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
}
