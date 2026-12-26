package com.cangjievoice.ime.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class LearningStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val codec = LearningRecords { key }
    private val examples = linkedMapOf("b".repeat(64) to 3, "a".repeat(64) to 12)

    private fun newStore(records: LearningRecords = codec) = LearningStore({ temp.root }, records) { from, to ->
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    @Test fun roundTripPreservesEvictionOrderAndEncryptsEvenFullSnapshots() {
        val full = (0 until 512).associate { it.toString(16).padStart(64, '0') to 32 }
        for (scores in listOf(emptyMap<String, Int>(), examples, full)) {
            val first = codec.seal(scores, true)
            val second = codec.seal(scores, false)
            assertFalse(first.copyOf(12).contentEquals(second.copyOf(12)))
            val decoded = codec.open(first)
            assertEquals(scores.entries.toList(), decoded.entries.toList())
            if (scores.isNotEmpty()) assertFalse(first.decodeToString().contains(scores.keys.first()))
        }
        assertEquals(LearningRecords.MAX_RECORD, codec.seal(full, true).size)
    }

    @Test fun rejectsDamagedOversizeAndMalformedRecords() {
        val bytes = codec.seal(examples, true)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { codec.open(bytes) }
        for (size in listOf(0, 12, bytes.size - 1, LearningRecords.MAX_RECORD + 1)) {
            assertThrows(IllegalArgumentException::class.java) { codec.open(ByteArray(size)) }
        }
        assertThrows(IllegalArgumentException::class.java) { codec.seal(mapOf("text" to 1), true) }
        assertThrows(IllegalArgumentException::class.java) { codec.seal(mapOf("0".repeat(64) to 33), true) }
    }

    @Test fun onlyAnInitialWriteMayCreateAKey() {
        val calls = mutableListOf<Boolean>()
        val store = newStore(LearningRecords { create -> calls += create; key })
        assertTrue(store.load().isEmpty())
        assertTrue(calls.isEmpty())
        store.save(examples)
        assertEquals(examples, store.load())
        store.save(examples)
        assertEquals(listOf(true, false, false), calls)
    }

    @Test fun failedReplacementRetainsThePreviousSnapshotAndRemovesStaging() {
        val store = newStore()
        store.save(examples)
        val failing = LearningStore({ temp.root }, codec) { _, _ -> throw IOException() }
        assertThrows(IOException::class.java) { failing.save(emptyMap()) }
        assertEquals(1, temp.root.listFiles()!!.size)
        assertEquals(examples, store.load())
    }

    @Test fun resetRemovesBothFilesWithoutNeedingTheKey() {
        val store = newStore()
        store.save(examples)
        val unavailable = newStore(LearningRecords { error("locked") })
        assertThrows(IllegalStateException::class.java) { unavailable.load() }
        assertThrows(IllegalStateException::class.java) { unavailable.save(emptyMap()) }
        assertEquals(examples, store.load())
        val abandoned = temp.root.resolve("learning-v1.tmp")
        abandoned.writeBytes(byteArrayOf(1))
        assertEquals(examples, store.load())
        assertFalse(abandoned.exists())
        abandoned.writeBytes(byteArrayOf(2))
        unavailable.clear()
        assertTrue(temp.root.listFiles()!!.isEmpty())
        assertTrue(unavailable.load().isEmpty())
    }
}
