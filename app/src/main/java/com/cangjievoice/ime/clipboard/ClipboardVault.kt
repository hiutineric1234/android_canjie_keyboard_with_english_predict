package com.cangjievoice.ime.clipboard

import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The entire encrypted snapshot and legacy removal must be committed in one edit. */
internal interface ClipboardStorage {
    fun encrypted(): ByteArray?
    fun legacy(): String?
    fun replace(encrypted: ByteArray): Boolean
}

/**
 * Read-modify-write on a single worker. Never treat an unreadable or unauthenticated
 * snapshot as empty. Old pinned items must survive temporary Keystore failures.
 */
internal class ClipboardVault(
    private val storage: ClipboardStorage,
    private val key: (create: Boolean) -> SecretKey,
) {
    fun update(change: (ClipboardHistoryStore) -> Unit = {}): List<ClipboardItem> {
        val encrypted = storage.encrypted()
        val previous = if (encrypted == null) storage.legacy() else null
        val original = if (encrypted == null) previous.orEmpty() else decrypt(encrypted)
        val store = decode(original)
        change(store)
        val updated = store.serialize()
        if (previous != null || updated != original) {
            require(store.getAll().size <= MAX_RECORDS)
            val sealed = encrypt(updated, create = encrypted == null)
            // Round-trip before retiring the only plaintext copy on an upgrade.
            if (previous != null) check(decrypt(sealed) == updated)
            check(storage.replace(sealed))
        }
        return store.getAll()
    }

    private fun decode(text: String): ClipboardHistoryStore {
        require(text.length <= MAX_BYTES && text.count { it == '\n' } < MAX_RECORDS)
        val store = ClipboardHistoryStore.deserialize(text)
        val ids = HashSet<Long>()
        for (item in store.getAll()) {
            require(item.id in 1 until Long.MAX_VALUE && ids.add(item.id))
            require(item.text.length <= ClipboardHistoryStore.MAX_ITEM_LENGTH)
        }
        // Legacy parsing is intentionally tolerant. Do not rewrite a partially parsed file.
        require(store.serialize() == text)
        return store
    }

    private fun encrypt(text: String, create: Boolean): ByteArray {
        require(text.length <= MAX_BYTES)
        val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
        try {
            require(bytes.size <= MAX_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key(create))
            // Let the Keystore provider generate a fresh random nonce for each write.
            val nonce = cipher.iv
            check(nonce.size == NONCE_BYTES)
            return nonce + cipher.doFinal(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun decrypt(record: ByteArray): String {
        require(record.size in NONCE_BYTES + TAG_BYTES..MAX_BYTES + NONCE_BYTES + TAG_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(TAG_BYTES * 8, record, 0, NONCE_BYTES))
        val bytes = cipher.doFinal(record, NONCE_BYTES, record.size - NONCE_BYTES)
        return try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } finally {
            bytes.fill(0)
        }
    }

    companion object {
        private const val MAX_BYTES = 1024 * 1024
        private const val MAX_RECORDS = 2048
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val MAX_BASE64_LENGTH = ((MAX_BYTES + NONCE_BYTES + TAG_BYTES + 2) / 3) * 4
    }
}
