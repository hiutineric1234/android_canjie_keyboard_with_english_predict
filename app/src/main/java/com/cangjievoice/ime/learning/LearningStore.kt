package com.cangjievoice.ime.learning

import android.content.Context
import android.system.Os
import com.cangjievoice.ime.clipboard.AndroidClipboardStorage
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Use a single serialized I/O queue for every instance, including resets from settings. */
internal class LearningStore(
    directory: () -> File,
    private val records: LearningRecords,
    private val replace: (File, File) -> Unit,
) {
    constructor(context: Context) : this(
        context.applicationContext.let { app -> { app.noBackupFilesDir } },
        LearningRecords { create -> AndroidClipboardStorage.key(ALIAS, create) },
        { from, to -> Os.rename(from.path, to.path) },
    )

    private val base by lazy { directory() }
    private val file get() = File(base, "learning-v1.bin")
    private val pending get() = File(base, "learning-v1.tmp")

    fun load(): Map<String, Int> {
        // Only a completed rename publishes a new snapshot. Ignore interrupted writes.
        deleteIfPresent(pending)
        val source = file
        if (!source.exists()) return emptyMap()
        val bytes = source.inputStream().use { stream ->
            val size = stream.channel.size()
            require(size in 1L..LearningRecords.MAX_RECORD.toLong())
            ByteArray(size.toInt()).also {
                DataInputStream(stream).readFully(it)
                check(stream.read() == -1)
            }
        }
        return records.open(bytes)
    }

    fun save(scores: Map<String, Int>) {
        val target = file
        val sealed = records.seal(scores, create = !target.exists())
        val temp = pending
        try {
            FileOutputStream(temp).use { output ->
                output.write(sealed)
                output.fd.sync()
            }
            // Same-directory rename is atomic. Failure leaves the previous snapshot in place.
            replace(temp, target)
        } finally {
            deleteIfPresent(temp)
        }
    }

    fun clear() {
        // Reset also works after key loss or a damaged snapshot.
        try {
            deleteIfPresent(file)
        } finally {
            deleteIfPresent(pending)
        }
    }

    private fun deleteIfPresent(target: File) {
        check(!target.exists() || target.delete())
    }

    private companion object {
        const val ALIAS = "com.cangjievoice.ime.learning.v1"
    }
}

/** Fixed width entries contain only a SHA-256 hex identifier and one positive count byte. */
internal class LearningRecords(private val key: (create: Boolean) -> SecretKey) {
    fun seal(scores: Map<String, Int>, create: Boolean): ByteArray {
        require(scores.size <= LearningScores.CAPACITY)
        val plain = ByteArray(scores.size * ENTRY_SIZE)
        try {
            var offset = 0
            for ((id, count) in scores) {
                LearningScores.validate(id, count)
                for (ch in id) plain[offset++] = ch.code.toByte()
                plain[offset++] = count.toByte()
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(create))
            cipher.updateAAD(FORMAT)
            check(cipher.iv.size == IV_LENGTH)
            return cipher.iv + cipher.doFinal(plain)
        } finally {
            plain.fill(0)
        }
    }

    fun open(record: ByteArray): Map<String, Int> {
        val size = record.size - IV_LENGTH - TAG_LENGTH
        require(record.size <= MAX_RECORD && size >= 0 && size % ENTRY_SIZE == 0)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(TAG_LENGTH * 8, record, 0, IV_LENGTH))
        cipher.updateAAD(FORMAT)
        val plain = cipher.doFinal(record, IV_LENGTH, record.size - IV_LENGTH)
        try {
            val scores = LinkedHashMap<String, Int>()
            for (offset in plain.indices step ENTRY_SIZE) {
                val id = String(plain, offset, LearningScores.ID_LENGTH, Charsets.US_ASCII)
                val count = plain[offset + LearningScores.ID_LENGTH].toInt()
                LearningScores.validate(id, count)
                require(scores.put(id, count) == null)
            }
            return scores
        } finally {
            plain.fill(0)
        }
    }

    companion object {
        private val FORMAT = "learning-v1".toByteArray(Charsets.US_ASCII)
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH = 16
        private const val ENTRY_SIZE = LearningScores.ID_LENGTH + 1
        const val MAX_RECORD = IV_LENGTH + TAG_LENGTH + ENTRY_SIZE * LearningScores.CAPACITY
    }
}
