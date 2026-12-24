package com.cangjievoice.ime.engine

import java.util.Locale

class ImeEngine(
    private val dataSource: DictionaryDataSource,
    private val strategy: RecommendationStrategy = BasicRecommendationStrategy(),
) {

    @Volatile
    private var tradSimpConverter: TradSimpConverter? = null

    private val cj3LookupCache = HashMap<Char, String>()
    private val cj5LookupCache = HashMap<Char, String>()

    fun lookupCharCode(ch: Char, useCj5: Boolean = false): String? {
        val cache = if (useCj5) cj5LookupCache else cj3LookupCache
        synchronized(cache) {
            cache[ch]?.let { return it.ifEmpty { null } }
        }
        val primary = if (useCj5) "cangjie5" else "cangjie3"
        val fallback = if (useCj5) "cangjie3" else "cangjie5"
        val code = dataSource.lookupCangjieCode(primary, ch.toString())
            ?: dataSource.lookupCangjieCode(fallback, ch.toString())
            ?: ""
        synchronized(cache) {
            cache[ch] = code
        }
        return code.ifEmpty { null }
    }

    fun reverseLookupRadicals(text: String, useCj5: Boolean = false): String {
        val parts = ArrayList<String>(text.length)
        for (ch in text) {
            if (isCjkChar(ch)) {
                val code = lookupCharCode(ch, useCj5)
                if (!code.isNullOrEmpty()) {
                    parts.add(CangjieRadicals.codeToRadicals(code))
                }
            }
        }
        return parts.joinToString(" ")
    }

    fun reverseLookupFormatted(text: String, useCj5: Boolean = false): String {
        val cjkChars = text.filter { isCjkChar(it) }
        if (cjkChars.isEmpty()) return ""
        if (cjkChars.length == 1) {
            val ch = cjkChars[0]
            val code = lookupCharCode(ch, useCj5) ?: return "$ch：查無倉頡碼"
            val rad = CangjieRadicals.codeToRadicals(code)
            val upper = code.uppercase(Locale.ROOT)
            val quickPart = if (code.length >= 2) {
                val q = "${code.first()}${code.last()}"
                " · 速成 ${CangjieRadicals.codeToRadicals(q)}"
            } else {
                ""
            }
            return "$ch：$rad ($upper)$quickPart"
        }
        val items = cjkChars.map { ch ->
            val code = lookupCharCode(ch, useCj5)
            if (code.isNullOrEmpty()) {
                "$ch(?)"
            } else {
                "${CangjieRadicals.codeToRadicals(code)}(${code.uppercase(Locale.ROOT)})"
            }
        }
        return "$cjkChars：${items.joinToString(" ")}"
    }

    private fun isCjkChar(ch: Char): Boolean {
        val cp = ch.code
        return cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF || cp in 0xF900..0xFAFF
    }

    fun toSimplified(text: String): String {
        val conv = tradSimpConverter ?: synchronized(this) {
            tradSimpConverter ?: TradSimpConverter(dataSource.loadTradToSimpMap()).also {
                tradSimpConverter = it
            }
        }
        return conv.toSimplified(text)
    }

    // Build once on the lookup worker. No user text is stored in this index.
    private val predictor by lazy { ChinesePredictor(dataSource.loadChinesePhrases(), ::toSimplified) }

    fun predictNext(context: String, simplified: Boolean = false): List<Candidate> =
        predictor.predict(context, simplified)

    fun query(
        rawInput: String,
        mode: InputMode,
        options: QueryOptions = QueryOptions(),
        beforeCursorText: String = "",
    ): List<Candidate> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return emptyList()

        val lowered = trimmed.lowercase(Locale.ROOT)
        val hasWildcard = mode.isChinese && '*' in lowered
        val alpha = lowered.filter { it in 'a'..'z' }
        if (!hasWildcard && alpha.isEmpty()) return emptyList()

        val pool = when (mode) {
            InputMode.CANGJIE_3 -> fetchCangjiePool(lowered, alpha, hasWildcard, "cangjie3", options)
            InputMode.CANGJIE_5 -> fetchCangjiePool(lowered, alpha, hasWildcard, "cangjie5", options)
            InputMode.QUICK -> fetchQuickPool(lowered, alpha, hasWildcard, options)
            InputMode.ENGLISH -> fetchEnglishPool(alpha)
        }

        val ctx = RecommendationContext(
            rawInput = trimmed,
            normalizedAlpha = alpha,
            mode = mode,
            beforeCursorText = beforeCursorText,
            options = options,
        )
        val ranked = strategy.rank(ctx, pool)
        if (!options.outputSimplified) return ranked

        val out = ArrayList<Candidate>(ranked.size)
        val seen = HashSet<String>(ranked.size)
        for (c in ranked) {
            val mapped = if (c.type != CandidateType.ENGLISH_WORD) {
                c.copy(text = toSimplified(c.text))
            } else {
                c
            }
            if (seen.add("${mapped.type.ordinal}:${mapped.text}")) {
                out.add(mapped)
            }
        }
        return out
    }

    private fun fetchCangjiePool(
        lowered: String,
        alpha: String,
        hasWildcard: Boolean,
        table: String,
        options: QueryOptions,
    ): RawLookupPool {
        if (hasWildcard) {
            val pattern = lowered.filter { it in 'a'..'z' || it == '*' }.replace('*', '%')
            val exact = if (pattern.isNotEmpty() && pattern != "%") {
                dataSource.queryCangjieWildcard(table, pattern, options.limit)
            } else {
                emptyList()
            }
            return RawLookupPool(cangjieExact = exact)
        }

        val cjExact = if (alpha.length <= 5) {
            dataSource.queryCangjieExact(table, alpha, options.limit)
        } else {
            emptyList()
        }
        val cjPrefix = if (alpha.length <= 4) {
            dataSource.queryCangjiePrefix(table, alpha, 24)
        } else {
            emptyList()
        }

        val inlinePool = if (options.inlineEnglishEnabled && alpha.length >= 2) {
            fetchInlineEnglishPool(alpha, options.enToZhEnabled)
        } else {
            RawLookupPool()
        }

        return inlinePool.copy(
            cangjieExact = cjExact,
            cangjiePrefix = cjPrefix,
        )
    }

    private fun fetchQuickPool(
        lowered: String,
        alpha: String,
        hasWildcard: Boolean,
        options: QueryOptions,
    ): RawLookupPool {
        if (hasWildcard) {
            val pattern = lowered.filter { it in 'a'..'z' || it == '*' }.replace('*', '%')
            val exact = if (pattern.isNotEmpty() && pattern != "%") {
                dataSource.queryCangjieWildcard("quick", pattern, 60)
            } else {
                emptyList()
            }
            return RawLookupPool(cangjieExact = exact)
        }

        val quickExact = if (alpha.length <= 2) {
            dataSource.queryCangjieExact("quick", alpha, 60)
        } else {
            emptyList()
        }

        val inlinePool = if (options.inlineEnglishEnabled && alpha.length >= 2) {
            fetchInlineEnglishPool(alpha, options.enToZhEnabled)
        } else {
            RawLookupPool()
        }

        return inlinePool.copy(cangjieExact = quickExact)
    }

    private fun fetchInlineEnglishPool(alpha: String, enToZhEnabled: Boolean): RawLookupPool {
        val enExact = dataSource.queryEnglishExact(alpha, 3)
        val enPrefix = if (enExact.size < 4) dataSource.queryEnglishPrefix(alpha, 8) else emptyList()
        val zhExact = if (enToZhEnabled) dataSource.queryEnZhExact(alpha, 4) else emptyList()
        val zhPrefix = if (enToZhEnabled && zhExact.size < 3 && alpha.length >= 3) {
            dataSource.queryEnZhPrefix(alpha, 6)
        } else {
            emptyList()
        }
        return RawLookupPool(
            englishExact = enExact,
            englishPrefix = enPrefix,
            enToZhExact = zhExact,
            enToZhPrefix = zhPrefix,
        )
    }

    private fun fetchEnglishPool(alpha: String): RawLookupPool {
        val enExact = dataSource.queryEnglishExact(alpha, 4)
        val enPrefix = dataSource.queryEnglishPrefix(alpha, 20)

        val needFuzzy = (enExact.size + enPrefix.size) < 6 && alpha.length >= 2
        val fuzzyPool = if (needFuzzy) {
            val firstChars = linkedSetOf(alpha[0].toString())
            if (alpha[1] != alpha[0]) {
                firstChars.add(alpha[1].toString())
            }
            val minLen = (alpha.length - 1).coerceAtLeast(2)
            val maxLen = alpha.length + 1
            val rows = ArrayList<EnglishRow>()
            for (fc in firstChars) {
                rows.addAll(dataSource.queryEnglishFuzzyCandidates(fc, minLen, maxLen, 250))
            }
            rows
        } else {
            emptyList()
        }

        return RawLookupPool(
            englishExact = enExact,
            englishPrefix = enPrefix,
            englishFuzzy = fuzzyPool,
        )
    }
}
