package com.cangjievoice.ime.clipboard

data class ClipboardItem(
    val id: Long,
    val text: String,
    val timestamp: Long,
    val isPinned: Boolean = false,
)

/**
 * Pure-Kotlin clipboard history manager (no Android dependencies so it is directly unit-testable).
 * Keeps pinned items indefinitely and trims unpinned items to [maxUnpinned].
 */
class ClipboardHistoryStore(
    private val maxUnpinned: Int = 20,
    initialItems: List<ClipboardItem> = emptyList(),
) {
    private val items = mutableListOf<ClipboardItem>()
    private var nextId = 1L

    init {
        items.addAll(initialItems)
        nextId = (items.maxOfOrNull { it.id } ?: 0L) + 1L
        sortAndTrim()
    }

    fun getAll(): List<ClipboardItem> = items.toList()

    /**
     * Inserts [rawText] into the history.
     * Deduplicates by exact text, moving the item to the top while preserving pinned state.
     * Returns the inserted/updated item, or null if blank.
     */
    fun add(rawText: String, nowMs: Long = System.currentTimeMillis()): ClipboardItem? {
        if (rawText.isBlank()) return null
        val clipped = if (rawText.length > MAX_ITEM_LENGTH) rawText.substring(0, MAX_ITEM_LENGTH) else rawText
        val existingIdx = items.indexOfFirst { it.text == clipped }
        val item = if (existingIdx >= 0) {
            val prev = items.removeAt(existingIdx)
            prev.copy(timestamp = nowMs)
        } else {
            ClipboardItem(id = nextId++, text = clipped, timestamp = nowMs, isPinned = false)
        }
        items.add(0, item)
        sortAndTrim()
        return item
    }

    fun togglePin(id: Long): Boolean {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val item = items[idx]
        items[idx] = item.copy(isPinned = !item.isPinned)
        sortAndTrim()
        return true
    }

    fun delete(id: Long): Boolean {
        return items.removeAll { it.id == id }
    }

    fun clearUnpinned(): Int {
        val before = items.size
        items.removeAll { !it.isPinned }
        return before - items.size
    }

    fun latestItem(): ClipboardItem? = items.maxByOrNull { it.timestamp }

    private fun sortAndTrim() {
        items.sortWith(compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestamp })
        var unpinnedCount = 0
        val iter = items.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (!entry.isPinned) {
                unpinnedCount++
                if (unpinnedCount > maxUnpinned) {
                    iter.remove()
                }
            }
        }
    }

    /**
     * Lossless line-delimited serialization with escaping so we avoid Android org.json stubs in JVM unit tests.
     * Format per record: `<id>\t<timestamp>\t<0|1>\t<escapedText>`
     */
    fun serialize(): String {
        val sb = StringBuilder()
        for (item in items) {
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(item.id).append('\t')
                .append(item.timestamp).append('\t')
                .append(if (item.isPinned) '1' else '0').append('\t')
                .append(escape(item.text))
        }
        return sb.toString()
    }

    companion object {
        const val MAX_ITEM_LENGTH = 2000

        fun deserialize(encoded: String?, maxUnpinned: Int = 20): ClipboardHistoryStore {
            if (encoded.isNullOrEmpty()) return ClipboardHistoryStore(maxUnpinned)
            val parsed = mutableListOf<ClipboardItem>()
            for (line in encoded.split('\n')) {
                if (line.isEmpty()) continue
                val parts = line.split('\t', limit = 4)
                if (parts.size < 4) continue
                val id = parts[0].toLongOrNull() ?: continue
                val ts = parts[1].toLongOrNull() ?: continue
                val pinned = parts[2] == "1"
                val text = unescape(parts[3])
                if (text.isNotBlank()) {
                    parsed.add(ClipboardItem(id = id, text = text, timestamp = ts, isPinned = pinned))
                }
            }
            return ClipboardHistoryStore(maxUnpinned = maxUnpinned, initialItems = parsed)
        }

        private fun escape(s: String): String = buildString(s.length) {
            for (ch in s) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }

        private fun unescape(s: String): String = buildString(s.length) {
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) {
                        '\\' -> append('\\')
                        'n' -> append('\n')
                        'r' -> append('\r')
                        't' -> append('\t')
                        else -> append(s[i + 1])
                    }
                    i += 2
                } else {
                    append(ch)
                    i++
                }
            }
        }
    }
}
