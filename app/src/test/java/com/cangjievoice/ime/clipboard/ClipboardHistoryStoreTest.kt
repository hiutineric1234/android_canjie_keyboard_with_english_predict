package com.cangjievoice.ime.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryStoreTest {
    @Test fun onlyTheMatchingPendingImportMayResolveOrMaskItsPreview() {
        val pending = ClipboardItem(0L, "new copy", 20L)
        val chip = QuickPasteCandidate(pending, false)
        val saved = pending.copy(id = 4L)
        for (older in listOf(null, pending.copy(timestamp = 10L), pending.copy())) {
            assertEquals(chip, resolveQuickPaste(chip, older, null) { false })
            assertEquals(chip, resolveQuickPaste(chip, older, emptyList()) { false })
        }
        assertEquals(QuickPasteCandidate(saved, false), resolveQuickPaste(chip, pending, listOf(saved)) { false })
        val masked = QuickPasteCandidate(ClipboardItem(-1L, "", 20L), true)
        assertEquals(masked, resolveQuickPaste(chip, pending, null) { false })
        assertEquals(masked, resolveQuickPaste(masked, pending, listOf(saved)) { false })
        assertNull(resolveQuickPaste(chip, pending, null) { true })
        assertNull(resolveQuickPaste(chip, pending, emptyList()) { false })
    }

    @Test fun expiryUsesCopyTimeAndLeavesPinsAlone() {
        val hour = 3_600_000L
        val store = ClipboardHistoryStore()
        val pin = store.add("pin", 1L)!!
        store.togglePin(pin.id)
        val older = store.add("older", 10L)!!
        val newer = store.add("newer", 11L)!!
        store.expire(hour + 9L, hour)
        assertEquals(listOf(pin.id, newer.id, older.id), store.getAll().map { it.id })
        store.expire(hour + 10L, hour)
        assertEquals(listOf(pin.id, newer.id), store.getAll().map { it.id })
        val reopened = ClipboardHistoryStore.deserialize(store.serialize())
        reopened.expire(hour + 11L, hour)
        assertEquals(listOf(pin.copy(isPinned = true)), reopened.getAll())
        reopened.updateWithExpiry(hour + 11L, hour) { assertTrue(it.togglePin(pin.id)) }
        assertTrue(reopened.getAll().isEmpty())
    }

    @Test fun expiredItemsCannotBeRescuedByStaleTapsOrPendingImports() {
        val store = ClipboardHistoryStore()
        val older = store.add("older", 10L)!!
        store.updateWithExpiry(110L, 100L) {
            assertFalse(it.togglePin(older.id))
            it.add("pending", 10L)
        }
        assertTrue(store.getAll().isEmpty())
        assertFalse(clipboardExpired(0L, Long.MAX_VALUE, Long.MAX_VALUE))
    }

    @Test fun recopyRefreshesOnlyThatEntryAndLongerRetentionCannotReviveDeletedRows() {
        val store = ClipboardHistoryStore()
        val first = store.add("recopied", 10L)!!
        store.add("other", 20L)
        val recopied = store.add("recopied", 30L)!!
        assertEquals(first.id, recopied.id)
        store.expire(120L, 100L)
        assertEquals(listOf(recopied), store.getAll())
        store.expire(Long.MAX_VALUE, Long.MAX_VALUE)
        assertEquals(listOf(recopied), store.getAll())
        store.expire(130L, 100L)
        assertTrue(store.getAll().isEmpty())
    }

    @Test fun repeatedReadsCannotInventFreshCopyTimes() {
        assertEquals(10L, clipboardEventTime(10L, 99L, 100L, 50L))
        assertTrue(clipboardExpired(10L, 100L, 50L))
        assertNull(clipboardEventTime(101L, null, 100L, 50L))
        assertFalse(clipboardExpired(101L, 100L, 50L))
        assertNull(clipboardEventTime(0L, null, 100L, 50L))
        assertEquals(20L, clipboardEventTime(0L, 20L, 100L, 50L))
        assertEquals(20L, clipboardEventTime(0L, 20L, 200L, 50L))
        assertEquals(100L, clipboardEventTime(0L, null, 100L, Long.MAX_VALUE))
    }

    @Test fun hideCommonVerificationCodes() {
        for (s in listOf("1234", "123 456", "１２３４-５６７８", "驗證碼為 245618", "Your OTP is 7246")) assertTrue(ClipboardPolicy.looksLikeCode(s))
        for (s in listOf("123", "abc1234", "123456789")) assertFalse(ClipboardPolicy.looksLikeCode(s))
    }

    @Test fun quickPasteExpiresAndRejectsFutureTimestamps() {
        assertFalse(ClipboardPolicy.fresh(101, 100, false))
        assertTrue(ClipboardPolicy.fresh(100, 60099, true))
        assertFalse(ClipboardPolicy.fresh(100, 60100, true))
        assertTrue(ClipboardPolicy.fresh(100, 60100, false))
        assertFalse(ClipboardPolicy.fresh(100, 180100, false))
    }

    @Test fun deleteSuppressesOnlyTheCurrentCopyEvent() {
        val store = ClipboardHistoryStore()
        val older = store.add("older", 100L)!!
        val current = store.add("current", 200L)!!
        assertFalse(store.removeAndCheckCurrent(older.id, 200L))
        assertTrue(store.removeAndCheckCurrent(current.id, 200L))
        assertTrue(store.getAll().isEmpty())
        val newCopy = store.add("current", 300L)!!
        assertFalse(store.removeAndCheckCurrent(newCopy.id, 200L))
    }

    @Test fun clearRespectsPinsAndPendingImports() {
        val store = ClipboardHistoryStore()
        store.add("older", 100L)
        val current = store.add("pinned", 200L)!!
        store.togglePin(current.id)
        assertFalse(store.removeAndCheckCurrent(null, 200L))
        assertEquals(listOf(current.id), store.getAll().map { it.id })
        store.togglePin(current.id)
        assertTrue(store.removeAndCheckCurrent(null, 200L))
        assertTrue(store.getAll().isEmpty())
        assertTrue(store.removeAndCheckCurrent(null, 300L)) // import still queued
        assertFalse(store.removeAndCheckCurrent(null, null)) // masked or no system clip
    }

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
