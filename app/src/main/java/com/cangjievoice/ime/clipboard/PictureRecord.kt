package com.cangjievoice.ime.clipboard

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One private file per image. The small, independently authenticated preview can
 * be loaded without decrypting the full-size originals into the keyboard process. */
internal class PictureRecord(private val key: SecretKey) {
    fun write(output: OutputStream, name: String, preview: ByteArray, original: ByteArray) {
        require(preview.size in 1..MAX_PREVIEW && original.size in 1..MAX_IMAGE)
        val header = encrypt(preview, "preview:$name")
        with(DataOutputStream(output)) {
            writeInt(header.size)
            write(header)
            write(encrypt(original, "original:$name"))
        }
    }

    fun read(input: InputStream, name: String, length: Long, preview: Boolean): ByteArray {
        require(length in 1L..(4L + MAX_PREVIEW + MAX_IMAGE + 2 * OVERHEAD))
        val stream = DataInputStream(input)
        val header = stream.readInt()
        val body = length.toInt() - header - 4
        require(header in (OVERHEAD + 1)..(MAX_PREVIEW + OVERHEAD))
        require(body in (OVERHEAD + 1)..(MAX_IMAGE + OVERHEAD))
        val first = ByteArray(header)
        stream.readFully(first)
        if (preview) return decrypt(first, "preview:$name")
        val bytes = ByteArray(body)
        stream.readFully(bytes)
        return decrypt(bytes, "original:$name")
    }

    private fun encrypt(bytes: ByteArray, label: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(label.encodeToByteArray())
        check(cipher.iv.size == IV_LENGTH)
        return cipher.iv + cipher.doFinal(bytes)
    }

    private fun decrypt(bytes: ByteArray, label: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        cipher.updateAAD(label.encodeToByteArray())
        return cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH)
    }

    companion object {
        const val MAX_IMAGE = 8 * 1024 * 1024
        private const val MAX_PREVIEW = 256 * 1024
        private const val IV_LENGTH = 12
        private const val OVERHEAD = IV_LENGTH + 16
        private val fileName = Regex("[0-9a-f]{32}\\.(png|jpg|webp|gif)")
        private val types = mapOf("png" to "image/png", "jpg" to "image/jpeg", "webp" to "image/webp", "gif" to "image/gif")

        fun extension(type: String?): String? = types.entries.firstOrNull { it.value == type }?.key
        fun mime(name: String): String? = if (fileName.matches(name)) types[name.substringAfterLast('.')] else null

        fun sampleSize(width: Int, height: Int): Int {
            require(width in 1..12_000 && height in 1..12_000 && width.toLong() * height <= 24_000_000)
            var sample = 1
            while (maxOf(width, height) > 160 * sample) sample *= 2
            return sample
        }
    }
}
