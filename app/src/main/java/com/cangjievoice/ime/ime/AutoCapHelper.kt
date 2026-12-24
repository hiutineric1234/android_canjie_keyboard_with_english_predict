package com.cangjievoice.ime.ime

internal object AutoCapHelper {
    fun shouldAutoCapitalize(
        textBeforeCursor: String,
        autoCapEnabled: Boolean,
        isEmailOrUri: Boolean = false,
    ): Boolean {
        if (!autoCapEnabled || isEmailOrUri) return false
        if (textBeforeCursor.isEmpty()) return true
        if (textBeforeCursor.endsWith('\n')) return true
        if (textBeforeCursor.endsWith(' ')) {
            val trimmedEnd = textBeforeCursor.trimEnd(' ')
            return trimmedEnd.isEmpty() || trimmedEnd.last() in ".!?"
        }
        return false
    }
}
