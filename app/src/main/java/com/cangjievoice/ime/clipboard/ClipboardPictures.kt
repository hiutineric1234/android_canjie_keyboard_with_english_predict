package com.cangjievoice.ime.clipboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import com.cangjievoice.ime.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

internal data class PictureItem(
    val id: String,
    val timestamp: Long,
    val isPinned: Boolean,
    val thumbnail: Bitmap,
    val mimeType: String,
    val uri: Uri,
)

/** Import and history edits run on separate dispatchers. Only local mutations share a lock. */
internal class ClipboardPictures(context: Context) {
    private val app = context.applicationContext
    private val root get() = File(app.noBackupFilesDir, "clipboard-pictures-v1")
    private val pinned get() = File(root, "pinned")
    private val recent get() = File(root, "recent")
    private val authority = app.packageName + ".clipboard.pictures"

    private fun rows(dir: File) = dir.listFiles().orEmpty()
        .filter { PictureRecord.mime(it.name) != null && it.isFile }
        .sortedByDescending { it.lastModified() }

    private fun locate(id: String): File {
        require(PictureRecord.mime(id) != null)
        return File(pinned, id).takeIf { it.isFile } ?: File(recent, id)
    }

    private fun publicUri(id: String) =
        Uri.Builder().scheme("content").authority(authority).appendPath(id).build()

    private fun codec(create: Boolean = false): PictureRecord {
        check(BuildConfig.BUILD_TYPE != "offline")
        return PictureRecord(AndroidClipboardStorage.key("com.cangjievoice.ime.pictures.v1", create))
    }

    fun items(): List<PictureItem> {
        if (BuildConfig.BUILD_TYPE == "offline") return emptyList()
        val files = rows(pinned).take(LIMIT) + rows(recent).take(LIMIT)
        if (files.isEmpty()) return emptyList()
        val cipher = try { codec() } catch (_: Exception) { return emptyList() }
        return files.mapNotNull { file ->
            try {
                val header = file.inputStream().use { cipher.read(it, file.name, file.length(), true) }
                val thumbnail = BitmapFactory.decodeByteArray(header, DIGEST, header.size - DIGEST)
                    ?: return@mapNotNull null
                PictureItem(file.name, file.lastModified(), file.parentFile == pinned,
                    thumbnail, requireNotNull(PictureRecord.mime(file.name)), publicUri(file.name))
            } catch (_: Exception) {
                // Skip an unavailable or damaged preview without deleting its original.
                null
            }
        }
    }

    fun capture(uri: Uri, valid: () -> Boolean) {
        check(BuildConfig.BUILD_TYPE != "offline")
        val data = PictureSourceReader.read(valid) {
            checkCurrent(uri)
            val resolver = app.contentResolver
            val type = resolver.getType(uri)
            require(type == null || type.startsWith("image/"))
            requireNotNull(resolver.openInputStream(uri))
        }
        try {
            check(valid())
            checkCurrent(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val extension = requireNotNull(PictureRecord.extension(bounds.outMimeType))
            val sample = PictureRecord.sampleSize(bounds.outWidth, bounds.outHeight)
            val digest = MessageDigest.getInstance("SHA-256").digest(data)
            val existing = rows(pinned) + rows(recent)
            val cipher = codec(create = existing.isEmpty())
            for (file in existing) {
                check(valid())
                val header = try {
                    file.inputStream().use { cipher.read(it, file.name, file.length(), true) }
                } catch (_: Exception) {
                    // Damage to one preview must not prevent importing unrelated images.
                    continue
                }
                if (header.size > DIGEST && header.copyOf(DIGEST).contentEquals(digest)) {
                    synchronized(mutations) {
                        val target = locate(file.name)
                        check(valid())
                        check(target.setLastModified(System.currentTimeMillis()))
                    }
                    return
                }
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val thumb = requireNotNull(BitmapFactory.decodeByteArray(data, 0, data.size, options))
            val preview = ByteArrayOutputStream()
            try {
                preview.write(digest)
                check(thumb.compress(Bitmap.CompressFormat.PNG, 100, preview))
            } finally {
                thumb.recycle()
            }
            checkCurrent(uri)
            check(recent.isDirectory || recent.mkdirs())
            val name = UUID.randomUUID().toString().replace("-", "") + "." + extension
            val tmp = File.createTempFile("capture", ".tmp", recent)
            try {
                FileOutputStream(tmp).use {
                    cipher.write(it, name, preview.toByteArray(), data)
                    it.fd.sync()
                }
                synchronized(mutations) {
                    check(valid())
                    check(tmp.renameTo(File(recent, name)))
                    rows(recent).drop(LIMIT).forEach { delete(it.name) }
                }
            } finally {
                tmp.delete()
            }
        } finally {
            data.fill(0)
        }
    }

    private fun checkCurrent(uri: Uri) {
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
        require(uri.authority?.substringAfterLast('@') != authority)
        val manager = requireNotNull(app.getSystemService(ClipboardManager::class.java))
        val clip = requireNotNull(manager.primaryClip)
        val desc = clip.description
        require(clip.itemCount == 1 && clip.getItemAt(0).uri == uri && desc.hasMimeType("image/*"))
        require(desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) != true)
        // Do not use a broad app permission to open a URI supplied by another app.
        require(app.checkUriPermission(uri, Process.myPid(), Process.myUid(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED)
    }

    fun togglePin(id: String) = synchronized(mutations) {
        val source = locate(id)
        val dest = if (source.parentFile == pinned) recent else pinned
        if (dest == pinned) check(rows(pinned).size < LIMIT)
        check(dest.isDirectory || dest.mkdirs())
        check(source.renameTo(File(dest, id)))
        rows(recent).drop(LIMIT).forEach { delete(it.name) }
    }

    fun delete(id: String) = synchronized(mutations) {
        val file = locate(id)
        if (file.exists()) check(file.delete())
        app.revokeUriPermission(publicUri(id), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun clearUnpinned() = synchronized(mutations) {
        rows(recent).forEach { delete(it.name) }
    }

    internal fun original(name: String): ByteArray {
        val file = locate(name)
        return file.inputStream().use { codec().read(it, name, file.length(), false) }
    }

    private companion object {
        const val DIGEST = 32
        const val LIMIT = 6
        val mutations = Any()
    }
}

/** Some content providers never return from open/read. Bound both waiting and outstanding reads. */
internal object PictureSourceReader {
    private val readers = ThreadPoolExecutor(0, 2, 20L, TimeUnit.SECONDS, SynchronousQueue())

    fun read(valid: () -> Boolean, timeoutMs: Long = 3000L, open: () -> InputStream): ByteArray {
        val active = AtomicReference<InputStream?>()
        val work = readers.submit(Callable {
            check(valid())
            open().use { input ->
                active.set(input)
                val buffer = ByteArray(16 * 1024)
                val result = ByteArrayOutputStream()
                while (true) {
                    check(valid() && !Thread.currentThread().isInterrupted)
                    val n = input.read(buffer)
                    if (n == -1) break
                    require(n > 0 && n <= PictureRecord.MAX_IMAGE - result.size())
                    result.write(buffer, 0, n)
                }
                result.toByteArray()
            }
        })
        return try {
            work.get(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            if (work.cancel(true)) active.get()?.close()
        }
    }
}
