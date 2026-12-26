package com.cangjievoice.ime.learning

import android.content.Context
import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.InputMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** One queue for the IME and settings, including across recreated activities/services.
 * Storage jobs only receive opaque option IDs. No editor or input connection is retained. */
internal class AdaptiveLearning(
    private val store: LearningStore,
    private val worker: CoroutineDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher(),
) {
    private val version = AtomicLong()
    val generation get() = version.get()
    private val writes = CoroutineScope(SupervisorJob() + worker)
    private var scores: LearningScores? = null // worker only

    suspend fun rank(
        rows: List<Candidate>, mode: InputMode, composing: String?, expected: Long,
    ): RankedSuggestions {
        if (rows.size < 2 || expected != generation) return RankedSuggestions(rows)
        return withContext(worker) {
            if (expected != generation) return@withContext RankedSuggestions(rows)
            try {
                val active = scores ?: LearningScores(store.load()).also { scores = it }
                if (expected == generation) AdaptiveRanking.rank(rows, mode, composing, active, expected)
                else RankedSuggestions(rows)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // No IDs means no write can overwrite an unreadable store.
                RankedSuggestions(rows)
            }
        }
    }

    fun record(batch: RankedSuggestions, candidate: Candidate) {
        val expected = batch.generation ?: return
        val id = batch.idFor(candidate) ?: return
        writes.launch {
            if (generation != expected) return@launch
            val active = scores ?: return@launch
            try {
                active.record(id)
                store.save(active.snapshot())
            } catch (_: Exception) {
                scores = null
            }
        }
    }

    fun pause() {
        version.incrementAndGet()
        writes.launch { scores = null }
    }

    // Invalidate already displayed options synchronously. A running save is ordered before deletion.
    fun clear(): Deferred<Boolean> {
        version.incrementAndGet()
        return writes.async {
            scores = null
            try {
                store.clear()
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    companion object {
        @Volatile private var instance: AdaptiveLearning? = null
        fun get(context: Context): AdaptiveLearning = instance ?: synchronized(this) {
            instance ?: AdaptiveLearning(LearningStore(context.applicationContext)).also { instance = it }
        }
    }
}
