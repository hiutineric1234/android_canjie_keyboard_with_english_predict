package com.cangjievoice.ime.personal

import android.content.Context
import android.util.Base64
import com.cangjievoice.ime.clipboard.AndroidClipboardStorage
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Explicitly saved entries only. Run load and save on an I/O dispatcher. */
internal class PersonalStore(context: Context) {
    private val app = context.applicationContext
    private val records = PersonalRecords { create -> AndroidClipboardStorage.key(ALIAS, create) }

    fun load(): List<PersonalEntry> = synchronized(lock) {
        val prefs = settings(app)
        val version = prefs.getLong(REVISION, 0L)
        records.open(decode(prefs.getString(ENTRIES, null)), version)
    }

    fun save(entries: List<PersonalEntry>): Unit = synchronized(lock) {
        val prefs = settings(app)
        val previous = prefs.getString(ENTRIES, null)
        val version = prefs.getLong(REVISION, 0L)
        // Authenticate an existing snapshot before allowing a replacement. A missing
        // device key or unreadable history must never become an empty list on save.
        records.open(decode(previous), version)
        val next = Math.addExact(version, 1L)
        val sealed = records.seal(entries.toList(), next)
        val encoded = Base64.encodeToString(sealed, Base64.NO_WRAP)

        // SharedPreferences publishes edits in memory before commit returns. Only
        // advertise the new revision to the keyboard after the disk write succeeds.
        published.set(version)
        if (!prefs.edit().putString(ENTRIES, encoded).putLong(REVISION, next).commit()) {
            prefs.edit().putString(ENTRIES, previous).putLong(REVISION, version).commit()
            error("Failed to save personal entries")
        }
        published.set(next)
    }

    private fun decode(encoded: String?): ByteArray? {
        if (encoded == null) return null
        require(encoded.length <= PersonalRecords.MAX_ENCODED)
        return Base64.decode(encoded, Base64.NO_WRAP)
    }

    companion object {
        private const val ALIAS = "com.cangjievoice.ime.personal.v1"
        private const val ENTRIES = "entries_v1"
        private const val REVISION = "revision"
        private val lock = Any()
        private val published = AtomicLong(-1L)

        private fun settings(context: Context) =
            context.getSharedPreferences("personal_entries", Context.MODE_PRIVATE)

        fun revision(context: Context): Long {
            val cached = published.get()
            if (cached >= 0L) return cached
            val initial = settings(context).getLong(REVISION, 0L)
            // A concurrent save may have published a newer revision during the first read.
            published.compareAndSet(-1L, initial)
            return published.get()
        }
    }
}

/** The versioned preference holds a random nonce and one authenticated list. */
internal class PersonalRecords(private val key: (create: Boolean) -> SecretKey) {
    fun seal(entries: List<PersonalEntry>, revision: Long): ByteArray {
        require(revision > 0 && entries.size <= MAX_ENTRIES)
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { output ->
            output.writeInt(entries.size)
            for (entry in entries) {
                require(entry.isValid)
                output.writeUTF(entry.shortcut)
                output.writeUTF(entry.text)
            }
        }
        val bytes = buffer.toByteArray()
        try {
            require(bytes.size <= MAX_PLAIN)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(revision == 1L))
            cipher.updateAAD(ByteBuffer.allocate(8).putLong(revision).array())
            check(cipher.iv.size == IV_LENGTH)
            return cipher.iv + cipher.doFinal(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    fun open(record: ByteArray?, revision: Long): List<PersonalEntry> {
        if (record == null) {
            check(revision == 0L)
            return emptyList()
        }
        require(revision > 0 && record.size in IV_LENGTH + TAG_LENGTH + 4..MAX_RECORD)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(TAG_LENGTH * 8, record, 0, IV_LENGTH))
        cipher.updateAAD(ByteBuffer.allocate(8).putLong(revision).array())
        val bytes = cipher.doFinal(record, IV_LENGTH, record.size - IV_LENGTH)
        try {
            val input = DataInputStream(bytes.inputStream())
            val count = input.readInt()
            require(count in 0..MAX_ENTRIES)
            val entries = List(count) {
                PersonalEntry(input.readUTF(), input.readUTF()).also { require(it.isValid) }
            }
            check(input.read() == -1)
            return entries
        } finally {
            bytes.fill(0)
        }
    }

    companion object {
        const val MAX_ENTRIES = 100
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH = 16
        private const val MAX_PLAIN = 100 * (254 + 32) * 3 + 100 * 4 + 4
        private const val MAX_RECORD = MAX_PLAIN + IV_LENGTH + TAG_LENGTH
        const val MAX_ENCODED = ((MAX_RECORD + 2) / 3) * 4
    }
}
