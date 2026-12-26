package com.cangjievoice.ime.clipboard

import com.cangjievoice.ime.prefs.ClipboardRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PictureExpiryTest {
    @get:Rule val root = TemporaryFolder()
    private val recent by lazy { root.newFolder("recent") }
    private val pinned by lazy { root.newFolder("pinned") }
    private val revoked = mutableListOf<String>()
    private val copiedAt = 1_700_000_000_000L
    private val hour = ClipboardRetention.ONE_HOUR.millis

    private fun record(dir: File, id: Char, timestamp: Long) =
        File(dir, id.toString().repeat(32) + ".png").apply {
            writeBytes(byteArrayOf(1))
            assertTrue(setLastModified(timestamp))
        }

    private fun expire(now: Long, retention: Long = hour) =
        expireRecentPictures(recent, now, retention) { revoked.add(it) }

    @Test fun expiryRemovesTheRecordAndRevokesItsGrantAtTheCopyDeadline() {
        val first = record(recent, 'a', copiedAt)
        val second = record(recent, 'b', copiedAt + 60_000)
        val third = record(recent, 'c', copiedAt + 120_000)
        assertEquals(copiedAt, expire(copiedAt + hour - 1))
        assertTrue(revoked.isEmpty())
        assertEquals(second.lastModified(), expire(copiedAt + hour))
        assertFalse(first.exists())
        assertTrue(second.exists())
        assertTrue(third.exists())
        assertEquals(listOf(first.name), revoked)
        assertEquals(Long.MAX_VALUE, expire(copiedAt + hour + 120_000))
        assertFalse(second.exists())
        assertFalse(third.exists())
        assertEquals(3, revoked.distinct().size)
    }

    @Test fun pinProtectsTheOriginalAndUnpinningDoesNotRestartTheTimer() {
        val saved = record(pinned, 'd', copiedAt)
        val pending = File(recent, "capture123.tmp").apply {
            writeBytes(byteArrayOf(1))
            assertTrue(setLastModified(copiedAt))
        }
        assertEquals(Long.MAX_VALUE, expire(copiedAt + hour))
        assertTrue(saved.exists())
        assertTrue(revoked.isEmpty())
        val moved = File(recent, saved.name)
        assertTrue(saved.renameTo(moved))
        assertEquals(Long.MAX_VALUE, expire(copiedAt + hour))
        assertFalse(moved.exists())
        assertEquals(listOf(saved.name), revoked)
        assertTrue(pending.exists())
    }

    @Test fun changingTheTimerUsesTheOriginalCopyTime() {
        val image = record(recent, 'e', copiedAt)
        val now = copiedAt + 2 * hour
        assertEquals(copiedAt, expire(now, ClipboardRetention.NEVER.millis))
        assertEquals(copiedAt, expire(now, ClipboardRetention.SIX_HOURS.millis))
        assertTrue(image.exists())
        assertEquals(Long.MAX_VALUE, expire(now))
        assertFalse(image.exists())
        assertEquals(listOf(image.name), revoked)
    }
}
