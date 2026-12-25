package com.cangjievoice.ime.personal

private const val MAX_TEXT = 254
private const val MIN_PREFIX = 2

private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'
private fun Char.isShortcutChar() = isAsciiLetter() || this in '0'..'9' || this in "._+-"
private fun Char.isLocalChar() = isShortcutChar() || this == '\''

// Practical unquoted addresses. Local parts support periods, tags and apostrophes.
private fun String.isEmailAddress(): Boolean {
    if (length !in 6..MAX_TEXT) return false
    val at = indexOf('@')
    if (at !in 1..64 || first() == '.' || this[at - 1] == '.' || contains("..")) return false
    for (i in 0 until at) if (!this[i].isLocalChar()) return false
    val labels = substring(at + 1).split('.')
    if (labels.size < 2) return false
    for (label in labels) {
        if (label.length !in 1..63 || label.first() == '-' || label.last() == '-') return false
        if (label.any { !it.isAsciiLetter() && it !in '0'..'9' && it != '-' }) return false
    }
    val suffix = labels.last()
    return suffix.length >= 2 && (suffix.all { it.isAsciiLetter() } || suffix.startsWith("xn--", true))
}

internal data class PersonalEntry(val shortcut: String, val text: String) {
    val isEmail: Boolean = text.isEmailAddress()
    val isValidText: Boolean = text.length in 1..MAX_TEXT && text.isNotBlank() &&
        text.none { it.isISOControl() || it == '\u2028' || it == '\u2029' }
    val isValid: Boolean = isValidText &&
        (if (shortcut.isEmpty()) isEmail
        else shortcut.length in MIN_PREFIX..32 && shortcut.all { it.isShortcutChar() })

    override fun toString() = "PersonalEntry(redacted)"
}

internal data class PersonalMatch(val prefix: String, val suggestions: List<PersonalEntry>) {
    override fun toString() = "PersonalMatch(count=${suggestions.size})"
}

internal object PersonalMatcher {
    private const val LIMIT = 5

    /** Only consume the terminal token. Never try successively shorter suffixes of a URL or word. */
    private fun prefixOf(before: String): String? {
        var start = before.length
        while (start > 0) {
            val ch = before[start - 1]
            if (!ch.isLocalChar() && ch != '@') break
            start--
            if (before.length - start > MAX_TEXT) return null
        }
        if (before.length - start < MIN_PREFIX) return null
        if (start > 0) {
            val previous = before[start - 1]
            val boundary = previous.isWhitespace() || previous in "\"([{,;" ||
                previous in '\u3400'..'\u9fff' || previous in '\uf900'..'\ufaff' ||
                previous in '\u3000'..'\u303f' || previous in "，。！：；？（「『“‘"
            if (!boundary) return null
        }
        return before.substring(start)
    }

    fun match(entries: List<PersonalEntry>, before: String, emailsOnly: Boolean): PersonalMatch? {
        if (entries.isEmpty()) return null
        val prefix = prefixOf(before) ?: return null
        val chosen = ArrayList<PersonalEntry>(LIMIT)
        // Exact shortcut, then partial shortcut, then address prefix. Preserve saved order
        // within each group and let the best matching alias represent a repeated value.
        for (rank in 0..2) {
            for (entry in entries) {
                if (!entry.isValid || (emailsOnly && !entry.isEmail)) continue
                if (entry.text.equals(prefix, ignoreCase = entry.isEmail)) continue
                val priority = when {
                    entry.shortcut.equals(prefix, ignoreCase = true) -> 0
                    entry.shortcut.startsWith(prefix, ignoreCase = true) -> 1
                    entry.isEmail && entry.text.startsWith(prefix, ignoreCase = true) -> 2
                    else -> continue
                }
                if (priority != rank || chosen.any { it.text.equals(entry.text, ignoreCase = entry.isEmail) }) continue
                chosen.add(entry)
                if (chosen.size == LIMIT) return PersonalMatch(prefix, chosen)
            }
        }
        return if (chosen.isEmpty()) null else PersonalMatch(prefix, chosen)
    }
}
