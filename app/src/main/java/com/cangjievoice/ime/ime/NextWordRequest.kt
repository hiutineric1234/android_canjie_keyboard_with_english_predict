package com.cangjievoice.ime.ime

import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.engine.PREDICTION_CONTEXT
import com.cangjievoice.ime.engine.isPredictionHan

/** The last word in ordinary text, or a bounded sequence of consecutive Chinese picks in a prompt. */
internal class NextWordRequest private constructor(val seed: String, private val commitEnd: Int?) {
    val dictionaryOnly get() = commitEnd != null

    /** A prompt must never request surrounding text, even to revalidate a cursor move. */
    fun context(limit: Int, read: () -> CharSequence?): String? {
        if (dictionaryOnly) return seed
        val before = try {
            read()?.toString() ?: seed
        } catch (_: RuntimeException) {
            seed
        }
        return before.takeIf { it.endsWith(seed.takeLast(limit)) }
    }

    fun acceptsSelection(start: Int, end: Int): Boolean =
        start == end && (commitEnd == null || end == commitEnd)

    companion object {
        fun afterCommit(
            seed: String, mode: InputMode, policy: EditorPolicy, insertionStart: Int,
            previousPick: NextWordRequest? = null,
        ): NextWordRequest? {
            if (seed.isEmpty()) return null
            if (policy.prose) return NextWordRequest(seed, null)
            if (!mode.isChinese || !policy.promptDictionary || !seed.all(::isPredictionHan) ||
                insertionStart !in 0..(Int.MAX_VALUE - seed.length)) return null
            // Keep 我 → 哋 → 一齊 useful without ever retrieving the prompt or retaining a sentence.
            val prefix = previousPick?.takeIf { it.commitEnd == insertionStart }?.seed.orEmpty()
            return NextWordRequest((prefix + seed).takeLast(PREDICTION_CONTEXT), insertionStart + seed.length)
        }
    }
}
