package com.cangjievoice.ime.emoji

/** One entry per distinct picker choice, ordered oldest to newest. No timestamps or search terms. */
internal class EmojiHistory(encoded: String? = null, legacyRecent: String? = null) {
    private val counts = linkedMapOf<String, Int>()

    init {
        if (encoded == null) {
            // Earlier releases saved only a newest-first list. Each entry proves one selection.
            legacyRecent.orEmpty().split('\u001F').distinct().take(DISPLAY_LIMIT).asReversed()
                .forEach { record(it) }
        } else {
            for (entry in encoded.splitToSequence(' ')) {
                val count = entry.substringBefore(':').toIntOrNull() ?: continue
                val emoji = entry.substringAfter(':', "")
                if (count > 0 && validToken(emoji)) put(emoji, count)
            }
        }
    }

    val recent: List<String> get() = counts.keys.toList().asReversed().take(DISPLAY_LIMIT)

    // Kotlin's stable sort keeps equally frequent choices in most-recent-first order.
    val frequent: List<String>
        get() = counts.entries.toList().asReversed()
            .filter { it.value > 1 }
            .sortedByDescending { it.value }
            .take(DISPLAY_LIMIT)
            .map { it.key }

    fun record(emoji: String): Boolean {
        if (!validToken(emoji)) return false
        put(emoji, (counts[emoji] ?: 0) + 1)
        return true
    }

    private fun put(emoji: String, count: Int) {
        counts.remove(emoji)
        counts[emoji] = count.coerceAtMost(MAX_COUNT)
        if (counts.size > HISTORY_LIMIT) counts.remove(counts.keys.first())
    }

    fun encode(): String = counts.entries.joinToString(" ") { it.value.toString() + ":" + it.key }

    // Choices come from the catalog. Reject accidental ordinary text and malformed preference fields.
    private fun validToken(value: String): Boolean {
        if (value.length !in 1..32) return false
        if (value.first() in "#*0123456789") return value.length == 3 && value.endsWith("\uFE0F\u20E3")
        return value.none { it <= '\u009F' || it.isWhitespace() || (it.isLetterOrDigit() && it != 'ℹ') }
    }

    private companion object {
        const val DISPLAY_LIMIT = 28
        const val HISTORY_LIMIT = 64
        const val MAX_COUNT = 999
    }
}
