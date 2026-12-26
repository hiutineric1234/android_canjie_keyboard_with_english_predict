package com.cangjievoice.ime.clipboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Process
import com.cangjievoice.ime.BuildConfig
import com.cangjievoice.ime.prefs.KeyboardPrefs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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

private fun rows(dir: File) = dir.listFiles().orEmpty()
    .filter { PictureRecord.mime(it.name) != null && it.isFile }
    .sortedByDescending { it.lastModified() }

private fun removePicture(file: File, revoke: (String) -> Unit) {
    if (file.exists()) check(file.delete())
    revoke(file.name)
}

/** All picture writers run in this process. A process death can leave an unfinished file behind. */
internal object PictureStaging {
    private val generatedName = Regex("""capture[0-9]{1,20}\.tmp""")
    private val active = mutableSetOf<File>()

    @Synchronized fun create(recent: File): File =
        File.createTempFile("capture", ".tmp", recent).also { active.add(it) }

    @Synchronized fun release(file: File) {
        if (active.remove(file)) file.delete()
    }

    @Synchronized fun removeAbandoned(recent: File) {
        // Only direct, regular staging files in our private directory. An ongoing write may
        // already have an old copy timestamp, so age alone is never a safe deletion test.
        for (file in recent.listFiles().orEmpty()) {
            if (!generatedName.matches(file.name) || file in active || !file.isFile) continue
            try {
                if (file.canonicalFile == File(recent.canonicalFile, file.name)) file.delete()
            } catch (_: IOException) {
                // Skip unverifiable paths. Regular history expiry must still run.
            }
        }
    }
}

/** Each file holds both the encrypted original and preview. Never touch a capture in progress. */
internal fun expireRecentPictures(
    recent: File, nowMs: Long, retentionMs: Long, revoke: (String) -> Unit,
): Long {
    var oldest = Long.MAX_VALUE
    for (file in rows(recent)) {
        val copiedAt = file.lastModified()
        if (clipboardExpired(copiedAt, nowMs, retentionMs)) removePicture(file, revoke)
        else oldest = minOf(oldest, copiedAt)
    }
    return oldest
}

/** Import and history edits run on separate dispatchers. Only local mutations share a lock. */
internal class ClipboardPictures(context: Context) {
    private val app = context.applicationContext
    private val prefs = KeyboardPrefs(app)
    private val root get() = File(app.noBackupFilesDir, "clipboard-pictures-v1")
    private val pinned get() = File(root, "pinned")
    private val recent get() = File(root, "recent")
    private val authority = app.packageName + ".clipboard.pictures"

    fun expireStored(nowMs: Long): Long = synchronized(mutations) {
        PictureStaging.removeAbandoned(recent)
        expireRecentPictures(recent, nowMs, prefs.clipboardWindowAt(nowMs), ::revoke)
    }

    private fun expired(copiedAt: Long): Boolean {
        val now = System.currentTimeMillis()
        return clipboardExpired(copiedAt, now, prefs.clipboardWindowAt(now))
    }

    private fun available(file: File) =
        file.isFile && (file.parentFile == pinned || !expired(file.lastModified()))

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
        val files = synchronized(mutations) {
            expireStored(System.currentTimeMillis())
            rows(pinned).take(LIMIT) + rows(recent).take(LIMIT)
        }
        if (files.isEmpty()) return emptyList()
        val cipher = try { codec() } catch (_: Exception) { return emptyList() }
        return files.mapNotNull { file ->
            try {
                val header = file.inputStream().use { cipher.read(it, file.name, file.length(), true) }
                val thumbnail = BitmapFactory.decodeByteArray(header, DIGEST, header.size - DIGEST)
                    ?: return@mapNotNull null
                if (!available(file)) return@mapNotNull null
                PictureItem(file.name, file.lastModified(), file.parentFile == pinned,
                    thumbnail, requireNotNull(PictureRecord.mime(file.name)), publicUri(file.name))
            } catch (_: Exception) {
                // Skip an unavailable or damaged preview without deleting its original.
                null
            }
        }
    }

    fun capture(uri: Uri, copiedAt: Long, valid: () -> Boolean) {
        check(BuildConfig.BUILD_TYPE != "offline")
        check(!expired(copiedAt))
        val data = PictureSourceReader.read(valid) {
            checkCurrent(uri, copiedAt)
            val resolver = app.contentResolver
            val type = resolver.getType(uri)
            require(type == null || type.startsWith("image/"))
            requireNotNull(resolver.openInputStream(uri))
        }
        try {
            check(valid())
            checkCurrent(uri, copiedAt)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val extension = requireNotNull(PictureRecord.extension(bounds.outMimeType))
            val sample = PictureRecord.sampleSize(bounds.outWidth, bounds.outHeight)
            val digest = MessageDigest.getInstance("SHA-256").digest(data)
            val existing = synchronized(mutations) {
                expireStored(System.currentTimeMillis())
                rows(pinned) + rows(recent)
            }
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
                        check(valid() && !expired(copiedAt))
                        // A concurrent cleanup may have removed this duplicate during decryption.
                        if (available(target)) {
                            check(target.setLastModified(copiedAt))
                            return
                        }
                    }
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
            checkCurrent(uri, copiedAt)
            check(recent.isDirectory || recent.mkdirs())
            val name = UUID.randomUUID().toString().replace("-", "") + "." + extension
            val tmp = PictureStaging.create(recent)
            try {
                FileOutputStream(tmp).use {
                    cipher.write(it, name, preview.toByteArray(), data)
                    it.fd.sync()
                }
                synchronized(mutations) {
                    check(valid() && !expired(copiedAt))
                    check(tmp.setLastModified(copiedAt))
                    check(tmp.renameTo(File(recent, name)))
                    rows(recent).drop(LIMIT).forEach { delete(it.name) }
                }
            } finally {
                PictureStaging.release(tmp)
            }
        } finally {
            data.fill(0)
        }
    }

    private fun checkCurrent(uri: Uri, copiedAt: Long) {
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
        require(uri.authority?.substringAfterLast('@') != authority)
        val manager = requireNotNull(app.getSystemService(ClipboardManager::class.java))
        val clip = requireNotNull(manager.primaryClip)
        val desc = clip.description
        // Providers may reuse a URI for a newer copy while the old import is pending.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && desc.timestamp > 0) {
            require(desc.timestamp == copiedAt)
        }
        require(clip.itemCount == 1 && clip.getItemAt(0).uri == uri && desc.hasMimeType("image/*"))
        require(desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) != true)
        // Do not use a broad app permission to open a URI supplied by another app.
        require(app.checkUriPermission(uri, Process.myPid(), Process.myUid(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED)
    }

    fun togglePin(id: String) = synchronized(mutations) {
        val source = locate(id)
        // Pinning cannot rescue an expired entry. Unpinning restores the original deadline.
        if (expired(source.lastModified())) return@synchronized removePicture(source, ::revoke)
        val dest = if (source.parentFile == pinned) recent else pinned
        if (dest == pinned) check(rows(pinned).size < LIMIT)
        check(dest.isDirectory || dest.mkdirs())
        check(source.renameTo(File(dest, id)))
        rows(recent).drop(LIMIT).forEach { delete(it.name) }
    }

    private fun revoke(id: String) {
        app.revokeUriPermission(publicUri(id), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun delete(id: String) = synchronized(mutations) { removePicture(locate(id), ::revoke) }

    fun clearUnpinned() = synchronized(mutations) {
        PictureStaging.removeAbandoned(recent)
        rows(recent).forEach { removePicture(it, ::revoke) }
    }

    internal fun original(name: String): ByteArray {
        // A content URI can outlive its UI entry if Android delays background cleanup.
        val file = synchronized(mutations) { locate(name).also { check(available(it)) } }
        val bytes = file.inputStream().use { codec().read(it, name, file.length(), false) }
        if (!synchronized(mutations) { available(locate(name)) }) {
            bytes.fill(0)
            throw java.io.FileNotFoundException()
        }
        return bytes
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
