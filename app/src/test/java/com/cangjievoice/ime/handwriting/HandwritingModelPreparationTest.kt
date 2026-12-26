package com.cangjievoice.ime.handwriting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingModelPreparationTest {
    private val preparation = HandwritingModelPreparation()
    private val events = mutableListOf<String>()

    private fun open(panel: String) = preparation.begin(
        status = { events.add("$panel status") },
        ready = { events.add("$panel ready") },
        error = { events.add("$panel error") },
    )

    @Test
    fun reopeningDuringCheckOrDownloadUsesOneClientAndTheLatestPanel() {
        assertTrue(open("first"))
        assertFalse(open("second"))
        assertTrue(preparation.startDownload())
        assertFalse(open("third"))
        preparation.finish { events.add("create") }
        preparation.finish { events.add("duplicate") }
        assertEquals(
            listOf("second status", "second status", "third status", "create", "third ready"),
            events,
        )
    }

    @Test
    fun closingDuringCheckPreventsDownloadAndFutureRequests() {
        assertTrue(open("first"))
        preparation.close()
        assertFalse(preparation.startDownload())
        assertFalse(open("second"))
        preparation.fail("late failure")
        assertTrue(events.isEmpty())
    }

    @Test
    fun closingDuringDownloadPreventsLateClientCreationAndUiUpdates() {
        assertTrue(open("first"))
        assertTrue(preparation.startDownload())
        preparation.close()
        preparation.close()
        preparation.finish { events.add("create") }
        preparation.fail("late failure")
        assertEquals(listOf("first status"), events)
    }

    @Test
    fun errorsAllowRetryAndNeverSignalReady() {
        assertTrue(open("first"))
        preparation.fail("network")
        assertTrue(open("second"))
        preparation.finish { error("client unavailable") }
        assertTrue(open("third"))
        preparation.finish { events.add("create") }
        assertEquals(listOf("first error", "second error", "create", "third ready"), events)
    }
}
