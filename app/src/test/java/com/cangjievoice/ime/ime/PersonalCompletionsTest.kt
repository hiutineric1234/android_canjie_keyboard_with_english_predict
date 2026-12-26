package com.cangjievoice.ime.ime

import com.cangjievoice.ime.personal.PersonalEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalCompletionsTest {
    private val sample = listOf(PersonalEntry("em", "user@example.org"))

    @Test fun focusAloneNeverLoadsSavedEntriesAndFirstLookupSharesTheSnapshot() = runBlocking {
        var loads = 0
        val source = lazyPersonalEntries(1L, { 1L }) {
            loads++
            sample
        }
        assertFalse(source.isActive)
        assertEquals(0, loads)
        assertEquals(sample, source.await())
        assertEquals(sample, source.await())
        assertEquals(1, loads)
    }

    @Test fun leavingAnUnusedEditorCancelsWithoutLoading() = runBlocking {
        val source = lazyPersonalEntries(1L, { 1L }) { throw AssertionError("unexpected load") }
        source.cancel()
        source.join()
        assertTrue(source.isCancelled)
    }

    @Test fun changedRevisionsCannotLoadOrPublishOldSuggestions() = runBlocking {
        val stale = lazyPersonalEntries(1L, { 2L }) { throw AssertionError("stale snapshot read") }
        assertTrue(stale.await().isEmpty())
        var revision = 1L
        val changed = lazyPersonalEntries(revision, { revision }) {
            revision++
            sample
        }
        assertTrue(changed.await().isEmpty())
    }

    @Test fun keyUnavailableLeavesNoSuggestions() = runBlocking {
        val source = lazyPersonalEntries(1L, { 1L }) { error("key unavailable") }
        assertTrue(source.await().isEmpty())
    }
}
