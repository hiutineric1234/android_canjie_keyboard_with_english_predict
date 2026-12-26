package com.cangjievoice.ime.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class HandwritingActionsTest {
    private val punctuation = listOf(HandwritingKey.COMMA, HandwritingKey.PERIOD)
    private val accept = listOf(HandwritingKey.SPACE, HandwritingKey.ENTER)
    private val flags = listOf(false, true)

    @Test
    fun backspaceClearsStrokesBeforeDeletingAnything() {
        for (lookup in flags) for (candidate in flags) {
            assertEquals(
                HandwritingAction.CLEAR_INK,
                handwritingAction(HandwritingKey.BACKSPACE, lookup, hasInk = true, hasCandidate = candidate),
            )
        }
    }

    @Test
    fun backspaceWithoutStrokesOnlyEditsTheActiveTarget() {
        for (candidate in flags) {
            assertEquals(
                HandwritingAction.DELETE_LOOKUP,
                handwritingAction(HandwritingKey.BACKSPACE, true, false, candidate),
            )
            assertEquals(
                HandwritingAction.DELETE,
                handwritingAction(HandwritingKey.BACKSPACE, false, false, candidate),
            )
        }
    }

    @Test
    fun pendingInkBlocksSubmissionAndInsertionInBothModes() {
        for (lookup in flags) for (key in accept + punctuation) {
            assertEquals(
                key.name,
                HandwritingAction.IGNORE,
                handwritingAction(key, lookup, hasInk = true, hasCandidate = false),
            )
        }
    }

    @Test
    fun emptyCanvasIgnoresStaleCandidatesAndKeepsLookupOutOfTheEditor() {
        for (candidate in flags) for (key in accept + punctuation) {
            assertEquals(key.name, HandwritingAction.INSERT, handwritingAction(key, false, false, candidate))
            assertEquals(key.name, HandwritingAction.IGNORE, handwritingAction(key, true, false, candidate))
        }
    }

    @Test
    fun spaceAndEnterChooseRecognizedInkInEitherMode() {
        for (lookup in flags) for (key in accept) {
            assertEquals(key.name, HandwritingAction.CHOOSE, handwritingAction(key, lookup, true, true))
        }
    }

    @Test
    fun punctuationOnlyAcceptsAndPunctuatesInNormalMode() {
        for (key in punctuation) {
            assertEquals(key.name, HandwritingAction.IGNORE, handwritingAction(key, true, true, true))
            assertEquals(key.name, HandwritingAction.CHOOSE_AND_PUNCTUATE, handwritingAction(key, false, true, true))
        }
    }
}
