package com.cangjievoice.ime.clipboard

import com.cangjievoice.ime.prefs.ClipboardRetention
import com.cangjievoice.ime.prefs.clipboardCutoff
import com.cangjievoice.ime.prefs.clipboardWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardExpiryTest {
    @Test fun noAlarmForEmptyOrPermanentHistory() {
        assertNull(clipboardDelay(Long.MAX_VALUE, 123L, 100L))
        assertNull(clipboardDelay(100L, 123L, ClipboardRetention.NEVER.millis))
    }

    @Test fun changingTheTimerCannotResurrectExpiredClipsBeforeCleanupRuns() {
        val hour = ClipboardRetention.ONE_HOUR.millis
        val now = 4 * hour
        val cutoff = clipboardCutoff(0L, now, hour, Long.MAX_VALUE)
        val later = now + 100L
        val window = clipboardWindow(later, Long.MAX_VALUE, cutoff)
        assertEquals(true, clipboardExpired(now - hour, later, window))
        assertEquals(false, clipboardExpired(now - hour + 1L, later, window))
        assertEquals(false, ClipboardItem(1L, "pinned", now - hour, true).expired(later, window))
        assertEquals(cutoff, clipboardCutoff(cutoff, later, Long.MAX_VALUE, 6 * hour))
        assertEquals(later - hour / 4, clipboardCutoff(cutoff, later, 6 * hour, hour / 4))
    }

    @Test fun deadlineFollowsOriginalCopyTimeAndCurrentSetting() {
        val copied = 1200L
        val now = copied + 900_000L
        assertEquals(2_700_000L, clipboardDelay(copied, now, ClipboardRetention.ONE_HOUR.millis))
        assertEquals(900_000L, clipboardDelay(copied, now, ClipboardRetention.THIRTY_MINUTES.millis))
        assertEquals(1L, clipboardDelay(copied, now, ClipboardRetention.FIFTEEN_MINUTES.millis))
        assertEquals(1L, clipboardDelay(copied, now + 1, ClipboardRetention.FIFTEEN_MINUTES.millis))
        assertEquals(900_000L, clipboardDelay(copied, copied - 1, ClipboardRetention.FIFTEEN_MINUTES.millis))
    }
}
