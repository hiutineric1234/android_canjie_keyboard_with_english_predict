package com.cangjievoice.ime.clipboard

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.cangjievoice.ime.prefs.KeyboardPrefs
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** SharedPreferences publishes the edit in memory even when the write to disk fails. */
internal fun commitClipboardSnapshot(
    encrypted: String,
    previousEncrypted: String?,
    previousLegacy: String?,
    write: (String?, String?) -> Boolean,
): Boolean {
    var saved = false
    try {
        saved = write(encrypted, null)
        return saved
    } finally {
        // Restore both keys before the next serialized read can mistake a failed write for success.
        if (!saved) write(previousEncrypted, previousLegacy)
    }
}

internal class AndroidClipboardStorage(private val prefs: KeyboardPrefs) : ClipboardStorage {
    override fun encrypted(): ByteArray? {
        val value = prefs.encryptedClipboard ?: return null
        require(value.length <= ClipboardVault.MAX_BASE64_LENGTH)
        return Base64.decode(value, Base64.NO_WRAP)
    }

    override fun legacy(): String? = prefs.legacyClipboard

    override fun replace(encrypted: ByteArray): Boolean =
        commitClipboardSnapshot(
            Base64.encodeToString(encrypted, Base64.NO_WRAP),
            prefs.encryptedClipboard, prefs.legacyClipboard, prefs::replaceClipboard,
        )

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "com.cangjievoice.ime.clipboard.v1"

        fun key(create: Boolean): SecretKey = key(ALIAS, create)

        @Synchronized
        fun key(alias: String, create: Boolean): SecretKey {
            val keys = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            val existing = keys.getKey(alias, null)
            if (existing != null) return existing as SecretKey
            check(create && !keys.containsAlias(alias))
            val spec = KeyGenParameterSpec.Builder(
                alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
                init(spec)
                generateKey()
            }
        }
    }
}
