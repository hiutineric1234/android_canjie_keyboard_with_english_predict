package com.cangjievoice.ime.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class PictureImportsTest {
    private class Queue : Executor {
        private val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun drain() { while (tasks.isNotEmpty()) tasks.removeFirst().run() }
    }

    private val edits = Queue()
    private val imports = Queue()
    private var removed = -1L
    private fun session() = PictureImports<String>(edits, imports, { removed }, { removed = it })

    @Test fun clearInvalidatesInFlightReadAndSuppressesTheSameCopyAcrossReopen() {
        val captures = session()
        lateinit var canPublish: () -> Boolean
        captures.enqueue("photo", 100L) { canPublish = it }
        edits.drain()
        imports.drain()
        assertTrue(canPublish())
        captures.clear()
        assertFalse(canPublish())
        assertEquals(100L, removed)
        assertFalse(session().enqueue("photo", 100L) { error("Cleared image was imported again") })
    }

    @Test fun clearCancelsQueuedReadButNewCopyOfSameUriRunsAfterRemoval() {
        val captures = session()
        val actions = mutableListOf<String>()
        captures.enqueue("photo", 100L) { actions += "old" }
        edits.drain()
        captures.clear()
        edits.execute { actions += "clear" }
        assertTrue(captures.enqueue("photo", 101L) { actions += "new" })
        imports.drain()
        assertTrue(actions.isEmpty())
        edits.drain()
        imports.drain()
        assertEquals(listOf("clear", "new"), actions)
    }

    @Test fun leavingEditorCancelsOldReaderWithoutDismissingTheImage() {
        val captures = session()
        val completed = mutableListOf<String>()
        captures.enqueue("photo", 100L) { completed += "old editor" }
        edits.drain()
        captures.reset()
        assertTrue(captures.enqueue("photo", 100L) { completed += "new editor" })
        assertFalse(captures.enqueue("photo", 100L) { completed += "duplicate" })
        edits.drain()
        imports.drain()
        assertEquals(listOf("new editor"), completed)
        assertEquals(-1L, removed)
    }
}
