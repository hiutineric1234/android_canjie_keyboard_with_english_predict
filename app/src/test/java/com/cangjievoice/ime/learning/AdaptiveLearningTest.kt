package com.cangjievoice.ime.learning

import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType
import com.cangjievoice.ime.engine.InputMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator

class AdaptiveLearningTest {
    @get:Rule val temp = TemporaryFolder()

    private val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val options = listOf("返工", "放假", "得閒").map { Candidate(it, CandidateType.NEXT_WORD) }

    @After fun releaseWorker() = worker.close()

    private fun newStore(
        readKey: LearningRecords = LearningRecords { key },
        beforeReplace: () -> Unit = {},
    ) = LearningStore({ temp.root }, readKey) { from, to ->
        beforeReplace()
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    // Each fresh lookup also waits for preceding records on the serialized queue.
    private suspend fun AdaptiveLearning.lookup(expected: Long = generation) =
        rank(options.map { it.copy() }, InputMode.CANGJIE_3, null, expected)

    @Test fun onlyActualSelectionsPersistAndChangeRankingAfterRestart() = runBlocking {
        val store = newStore()
        val learning = AdaptiveLearning(store, worker)
        val initial = learning.lookup()
        val choice = initial.rows.last()
        learning.record(initial, choice.copy())
        learning.record(initial, choice)
        val once = learning.lookup()
        assertEquals(options, once.rows)
        assertEquals(mapOf(initial.idFor(choice) to 1), store.load())
        learning.record(once, once.rows.last())
        assertEquals(choice, learning.lookup().rows.first())
        val restarted = AdaptiveLearning(newStore(), worker)
        assertEquals(choice, restarted.lookup().rows.first())
    }

    @Test fun pauseInvalidatesOldListsButRetainsExistingScores() = runBlocking {
        val store = newStore()
        val learning = AdaptiveLearning(store, worker)
        val old = learning.lookup()
        learning.record(old, old.rows.last())
        learning.lookup()
        learning.pause()
        assertNull(learning.lookup(checkNotNull(old.generation)).generation)
        val fresh = learning.lookup()
        learning.record(old, old.rows.last())
        assertEquals(options, learning.lookup().rows)
        assertEquals(1, store.load().values.single())
        learning.record(fresh, fresh.rows.last())
        assertEquals(options.last(), learning.lookup().rows.first())
    }

    @Test fun clearInvalidatesSelectionsEvenAfterTheNewSessionHasLoaded() = runBlocking {
        val store = newStore()
        val learning = AdaptiveLearning(store, worker)
        val old = learning.lookup()
        learning.record(old, old.rows.last())
        learning.lookup()
        val deletion = learning.clear()
        assertNotEquals(old.generation, learning.generation)
        assertTrue(deletion.await())
        learning.lookup()
        learning.record(old, old.rows.last())
        assertEquals(options, learning.lookup().rows)
        assertTrue(store.load().isEmpty())
    }

    @Test fun unavailableKeyGivesDictionaryOrderAndNoWritableIdsUntilRetry() = runBlocking {
        val store = newStore()
        val existing = mapOf("a".repeat(64) to 7)
        store.save(existing)
        var locked = true
        val learning = AdaptiveLearning(newStore(LearningRecords { check(!locked); key }), worker)
        val fallback = learning.lookup()
        assertEquals(options, fallback.rows)
        assertNull(fallback.generation)
        assertNull(fallback.idFor(fallback.rows.first()))
        learning.record(fallback, fallback.rows.first())
        locked = false
        assertEquals(learning.generation, learning.lookup().generation)
        assertEquals(existing, store.load())
    }

    @Test fun failedWriteRollsBackInMemoryFrequencyBeforeRetry() = runBlocking {
        var fail = false
        val store = newStore { if (fail) throw IOException() }
        val learning = AdaptiveLearning(store, worker)
        val initial = learning.lookup()
        learning.record(initial, initial.rows.last())
        val once = learning.lookup()
        fail = true
        learning.record(once, once.rows.last())
        val retry = learning.lookup()
        assertEquals(options, retry.rows)
        assertEquals(1, store.load().values.single())
        fail = false
        learning.record(retry, retry.rows.last())
        assertEquals(options.last(), learning.lookup().rows.first())
    }

    @Test fun failedDeletionIsReportedToSettings() = runBlocking {
        val store = LearningStore({ throw IOException() }, LearningRecords { key }) { _, _ -> }
        val learning = AdaptiveLearning(store, worker)
        assertFalse(learning.clear().await())
    }

    @Test fun pauseDuringReadCannotPublishOldOptions() = runBlocking {
        newStore().save(mapOf("a".repeat(64) to 1))
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val store = newStore(LearningRecords {
            reading.countDown()
            check(resume.await(10, TimeUnit.SECONDS))
            key
        })
        val learning = AdaptiveLearning(store, worker)
        val pending = async(start = CoroutineStart.UNDISPATCHED) { learning.lookup() }
        try {
            assertTrue(reading.await(10, TimeUnit.SECONDS))
            learning.pause()
        } finally {
            resume.countDown()
        }
        assertNull(pending.await().generation)
        assertEquals(learning.generation, learning.lookup().generation)
    }

    @Test fun resetDuringSaveRunsAfterReplacementAndLeavesNoScores() = runBlocking {
        val saving = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val store = newStore {
            saving.countDown()
            check(resume.await(10, TimeUnit.SECONDS))
        }
        val learning = AdaptiveLearning(store, worker)
        val batch = learning.lookup()
        learning.record(batch, batch.rows.last())
        val deletion = try {
            assertTrue(saving.await(10, TimeUnit.SECONDS))
            learning.clear()
        } finally {
            resume.countDown()
        }
        assertTrue(deletion.await())
        assertTrue(store.load().isEmpty())
        assertEquals(options, learning.lookup().rows)
    }
}
