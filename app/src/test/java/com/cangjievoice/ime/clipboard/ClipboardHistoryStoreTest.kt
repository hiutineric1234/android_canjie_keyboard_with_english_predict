package com.cangjievoice.ime.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryStoreTest {

    @Test
    fun dedup_pin_clear_and_roundtrip() {
        val store = ClipboardHistoryStore(maxUnpinned = 3)
        assertNull(store.add("   "))

        val a = store.add("hello\tworld\nline2", nowMs = 100L)!!
        val b = store.add("second", nowMs = 200L)!!
        store.add("third", nowMs = 300L)
        store.add("fourth", nowMs = 400L)

        // maxUnpinned = 3 -> 'a' trimmed
        assertEquals(listOf("fourth", "third", "second"), store.getAll().map { it.text })

        // Pin 'second' and re-add 'third' to move it to top
        assertTrue(store.togglePin(b.id))
        store.add("third", nowMs = 500L)
        val ordered = store.getAll()
        assertEquals("second", ordered.first().text)
        assertTrue(ordered.first().isPinned)
        assertEquals("third", ordered[1].text)

        // Serialize & deserialize preserves multiline + tab + pinned state
        val encoded = store.serialize()
        val restored = ClipboardHistoryStore.deserialize(encoded, maxUnpinned = 3)
        assertEquals(ordered, restored.getAll())

        // Clear unpinned keeps pinned items only
        val removed = restored.clearUnpinned()
        assertEquals(2, removed)
        assertEquals(listOf("second"), restored.getAll().map { it.text })
        assertTrue(restored.delete(b.id))
        assertFalse(restored.delete(a.id))
    }
}
