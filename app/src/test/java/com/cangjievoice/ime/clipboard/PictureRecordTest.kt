package com.cangjievoice.ime.clipboard

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class PictureRecordTest {
    private val codec = PictureRecord(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())
    private val name = "ac1e3c011e934cf797fbe93702899f69.png"
    private val preview = "small preview, private".encodeToByteArray()
    private val image = "full size image, private".encodeToByteArray()

    private fun seal() = ByteArrayOutputStream().also { codec.write(it, name, preview, image) }.toByteArray()

    @Test fun readsEncryptedOriginalAndThumbnailIndependently() {
        val record = seal()
        assertFalse(record.decodeToString().contains("private"))
        assertArrayEquals(preview, codec.read(record.inputStream(), name, record.size.toLong(), true))
        assertArrayEquals(image, codec.read(record.inputStream(), name, record.size.toLong(), false))
    }

    @Test fun invalidDataAndWrongPathNeverReleasePixels() {
        val record = seal()
        val size = record.size.toLong()
        assertThrows(GeneralSecurityException::class.java) {
            codec.read(record.inputStream(), name.replace(".png", ".gif"), size, false)
        }
        record[record.lastIndex] = (record.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) {
            codec.read(record.inputStream(), name, size, false)
        }
        record[0] = Byte.MAX_VALUE
        assertThrows(IllegalArgumentException::class.java) {
            codec.read(record.inputStream(), name, size, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            codec.read(record.inputStream(), name, Long.MAX_VALUE, false)
        }
    }

    @Test fun validatesDimensionsAndLimitsPreviewDecode() {
        assertEquals(1, PictureRecord.sampleSize(42, 160))
        assertEquals(32, PictureRecord.sampleSize(4000, 3000))
        for ((w, h) in listOf(0 to 8, 1 to -1, 5000 to 5000, Int.MAX_VALUE to Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { PictureRecord.sampleSize(w, h) }
        }
    }

    @Test fun stalledImageSourceTimesOutWithoutBlockingTheNextSource() {
        PipedInputStream().use { stalled ->
            PipedOutputStream(stalled).use {
                assertThrows(TimeoutException::class.java) {
                    PictureSourceReader.read({ true }, timeoutMs = 250) { stalled }
                }
            }
        }
        assertArrayEquals(image, PictureSourceReader.read({ true }) { image.inputStream() })
    }

    @Test fun invalidEditorCannotOpenAnImageSource() {
        val error = assertThrows(ExecutionException::class.java) {
            PictureSourceReader.read({ false }) { throw AssertionError("source unexpectedly opened") }
        }
        assertEquals(IllegalStateException::class.java, error.cause?.javaClass)
    }

    @Test fun acceptsOnlyOpaqueImageNames() {
        assertEquals("image/png", PictureRecord.mime(name))
        assertEquals("jpg", PictureRecord.extension("image/jpeg"))
        for (invalid in listOf("../$name", "/$name", "$name.bak", "test.png", "$name?x", "$name/")) {
            assertNull(PictureRecord.mime(invalid))
        }
        assertNull(PictureRecord.extension("text/plain"))
        assertNull(PictureRecord.extension("image/svg+xml"))
    }
}
