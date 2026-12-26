package com.cangjievoice.ime.ime

internal enum class HandwritingKey { COMMA, PERIOD, SPACE, BACKSPACE, ENTER }

internal enum class HandwritingAction {
    CLEAR_INK, DELETE_LOOKUP, DELETE, IGNORE, CHOOSE, CHOOSE_AND_PUNCTUATE, INSERT
}

internal fun handwritingAction(
    key: HandwritingKey,
    lookupOnly: Boolean,
    hasInk: Boolean,
    hasCandidate: Boolean,
): HandwritingAction {
    if (key == HandwritingKey.BACKSPACE) {
        return when {
            hasInk -> HandwritingAction.CLEAR_INK
            lookupOnly -> HandwritingAction.DELETE_LOOKUP
            else -> HandwritingAction.DELETE
        }
    }

    val punctuation = key == HandwritingKey.COMMA || key == HandwritingKey.PERIOD
    return when {
        lookupOnly && (punctuation || !hasInk) -> HandwritingAction.IGNORE
        !hasInk -> HandwritingAction.INSERT
        // Enter must not submit the editor while the strokes are still being recognized.
        !hasCandidate -> HandwritingAction.IGNORE
        punctuation -> HandwritingAction.CHOOSE_AND_PUNCTUATE
        else -> HandwritingAction.CHOOSE
    }
}
