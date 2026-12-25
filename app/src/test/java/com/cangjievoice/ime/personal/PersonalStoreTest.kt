package com.cangjievoice.ime.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class PersonalStoreTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val records = PersonalRecords { key }
    private val examples = listOf(
        PersonalEntry("", "example+work@example.org"),
        PersonalEntry("ml", "新界，香港 📮"),
        PersonalEntry("ml", "second suggestion"),
    )

    @Test fun firstReadDoesNotCreateAKeyAndOnlyInitialSaveMayGenerateOne() {
        val create = mutableListOf<Boolean>()
        val codec = PersonalRecords { allowCreate -> create += allowCreate; key }
        assertTrue(codec.open(null, 0).isEmpty())
        assertTrue(create.isEmpty())
        val first = codec.seal(examples, 1)
        assertEquals(examples, codec.open(first, 1))
        val empty = codec.seal(emptyList(), 2)
        assertTrue(codec.open(empty, 2).isEmpty())
        assertEquals(listOf(true, false, false, false), create)
    }

    @Test fun preservesOrderCaseAndUnicodeWithoutPlaintext() {
        val first = records.seal(examples, 1)
        val second = records.seal(examples, 2)
        assertFalse(first.decodeToString().contains("example+work@example.org"))
        assertFalse(first.copyOf(12).contentEquals(second.copyOf(12)))
        assertEquals(examples, records.open(first, 1))
        assertEquals(examples, records.open(second, 2))
    }

    @Test fun rejectsInvalidEntriesAndOversizedRecords() {
        for (entry in listOf(
            PersonalEntry("", "no address"),
            PersonalEntry("x", "short"),
            PersonalEntry("fo", "x".repeat(255)),
            PersonalEntry("ml", "a\nb"),
        )) {
            assertThrows(IllegalArgumentException::class.java) { records.seal(listOf(entry), 1) }
        }
        val full = List(100) { PersonalEntry("k".repeat(32), "字".repeat(254)) }
        assertEquals(full, records.open(records.seal(full, 1), 1))
        assertThrows(IllegalArgumentException::class.java) { records.seal(full + examples.first(), 1) }
        assertThrows(IllegalArgumentException::class.java) { records.open(ByteArray(1024 * 1024), 1) }
    }

    @Test fun malformedSnapshotsAndMissingKeysDoNotSilentlyEraseEntries() {
        val original = records.seal(examples, 1)
        assertThrows(IllegalStateException::class.java) { records.open(null, 1) }
        assertThrows(IllegalArgumentException::class.java) { records.open(original.copyOf(8), 1) }
        assertThrows(GeneralSecurityException::class.java) { records.open(original, 2) }
        val locked = PersonalRecords { create -> assertFalse(create); error("key unavailable") }
        assertThrows(IllegalStateException::class.java) { locked.open(original, 1) }
        original[original.lastIndex] = (original.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { records.open(original, 1) }
    }
}
