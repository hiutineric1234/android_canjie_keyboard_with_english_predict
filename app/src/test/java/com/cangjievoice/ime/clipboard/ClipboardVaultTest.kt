package com.cangjievoice.ime.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class ClipboardVaultTest {
    private class MemoryStorage(var old: String? = null) : ClipboardStorage {
        var sealed: ByteArray? = null
        var failWrite = false
        var writes = 0
        override fun encrypted() = sealed
        override fun legacy() = old
        override fun replace(encrypted: ByteArray): Boolean {
            if (failWrite) return false
            writes++
            sealed = encrypted
            old = null
            return true
        }
    }

    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun failedCommitRestoresPublishedPreferenceKeysAndCanRetry() {
        for ((oldEncrypted, oldLegacy) in listOf("old" to null, null to "legacy", null to null)) {
            val writes = mutableListOf<Pair<String?, String?>>()
            fun write(encrypted: String?, legacy: String?): Boolean {
                // Like SharedPreferences, the new values are visible before disk success is known.
                writes += encrypted to legacy
                return writes.size != 1
            }
            assertFalse(commitClipboardSnapshot("new", oldEncrypted, oldLegacy, ::write))
            assertEquals(listOf("new" to null, oldEncrypted to oldLegacy), writes)
            assertTrue(commitClipboardSnapshot("new", oldEncrypted, oldLegacy, ::write))
            assertEquals(3, writes.size)
            assertEquals("new" to null, writes.last())
        }
    }

    @Test fun exceptionalMigrationAlsoRestoresTheLegacyValue() {
        val writes = mutableListOf<Pair<String?, String?>>()
        assertThrows(IllegalStateException::class.java) {
            commitClipboardSnapshot("new", null, "legacy") { encrypted, old ->
                writes += encrypted to old
                if (writes.size == 1) error("storage unavailable")
                true
            }
        }
        assertEquals(listOf("new" to null, null to "legacy"), writes)
    }

    @Test fun expiryPreservesPinsAndOnlyCommitsWhenNecessary() {
        val storage = MemoryStorage()
        val key = key()
        val vault = ClipboardVault(storage) { key }
        val original = vault.update {
            it.togglePin(it.add("saved", 5L)!!.id)
            it.add("temporary", 10L)
        }
        assertEquals(original, vault.update { it.expire(109L, 100L) })
        assertEquals(1, storage.writes)
        storage.failWrite = true
        assertThrows(IllegalStateException::class.java) { vault.update { it.expire(110L, 100L) } }
        assertEquals(original, vault.update())
        storage.failWrite = false
        val expected = original.filter { it.isPinned }
        assertEquals(expected, vault.update { it.expire(110L, 100L) })
        assertEquals(expected, ClipboardVault(storage) { key }.update { it.expire(111L, 100L) })
        assertEquals(2, storage.writes)
        assertNull(storage.old)
    }

    @Test fun editorClosingDuringEncryptionCancelsThePendingCapture() {
        val storage = MemoryStorage()
        var active = true
        val guarded = GuardedClipboardStorage(storage) { active }
        val vault = ClipboardVault(guarded) {
            active = false
            key()
        }
        assertThrows(IllegalStateException::class.java) {
            vault.update { it.add("in flight", 100L) }
        }
        assertEquals(0, storage.writes)
        assertNull(storage.sealed)
    }

    @Test fun migratesPinsAndSpecialCharactersWithoutRewritingOnReads() {
        val original = ClipboardHistoryStore()
        val first = original.add("香港\nline 2\t\\folder 🍵", 12)!!
        original.togglePin(first.id)
        original.add("example clipboard text", 20)
        val prefs = MemoryStorage(original.serialize())
        val key = key()
        val vault = ClipboardVault(prefs) { key }
        assertEquals(original.getAll(), vault.update())
        assertNull(prefs.old)
        assertFalse(prefs.sealed!!.decodeToString().contains("example clipboard text"))
        assertEquals(original.getAll(), ClipboardVault(prefs) { key }.update())
        assertEquals(1, prefs.writes)
        val firstNonce = prefs.sealed!!.copyOf(12)
        assertEquals(listOf(first.copy(isPinned = true)), vault.update { it.clearUnpinned() })
        assertFalse(firstNonce.contentEquals(prefs.sealed!!.copyOf(12)))
    }

    @Test fun newHistoryNeedsNoKeyUntilFirstRealClip() {
        val prefs = MemoryStorage()
        val key = key()
        assertTrue(ClipboardVault(prefs) { error("unnecessary Keystore access") }.update().isEmpty())
        val created = ClipboardVault(prefs) { create -> check(create); key }
        created.update { it.add("first entry", 1) }
        val reopened = ClipboardVault(prefs) { create -> check(!create); key }
        assertEquals("first entry", reopened.update().single().text)
    }

    @Test fun failedMigrationKeepsOriginalOnDisk() {
        val source = "9\t1\t1\tSaved item"
        val prefs = MemoryStorage(source)
        val key = key()
        val vault = ClipboardVault(prefs) { key }
        prefs.failWrite = true
        assertThrows(IllegalStateException::class.java) { vault.update() }
        assertEquals(source, prefs.old)
        assertNull(prefs.sealed)
        prefs.failWrite = false
        assertTrue(vault.update().single().isPinned)
    }

    @Test fun missingKeyOrDamagedCiphertextCannotOverwriteExistingData() {
        val prefs = MemoryStorage()
        val key = key()
        val vault = ClipboardVault(prefs) { key }
        vault.update { it.add("original", 1) }
        val locked = ClipboardVault(prefs) { create -> check(!create); error("key unavailable") }
        assertThrows(IllegalStateException::class.java) { locked.update { it.add("replacement") } }
        val ciphertext = prefs.sealed!!
        ciphertext[0] = (ciphertext[0].toInt() xor 1).toByte()
        prefs.old = "8\t20\t0\tstale legacy record"
        assertThrows(GeneralSecurityException::class.java) { vault.update { it.add("replacement") } }
        assertEquals(1, prefs.writes)
    }

    @Test fun rejectsCorruptOrOversizedSnapshotsWithoutPartialMigration() {
        val k = key()
        for (source in listOf(
            "1\t1\t1\tGood\ninvalid line", "1\t1\t0\t" + "x".repeat(2001),
            "1\t1\t1\tA\n1\t1\t1\tB", "x".repeat(1024 * 1024 + 1),
        )) {
            val prefs = MemoryStorage(source)
            assertThrows(IllegalArgumentException::class.java) { ClipboardVault(prefs) { k }.update() }
            assertEquals(source, prefs.old)
            assertEquals(0, prefs.writes)
        }
        val history = ClipboardHistoryStore()
        assertNull(history.add("x".repeat(1999) + "🍵"))
        assertTrue(history.getAll().isEmpty())
    }
}
