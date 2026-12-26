package com.cangjievoice.ime.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.cangjievoice.ime.R
import com.cangjievoice.ime.prefs.KeyboardPrefs
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** The UI sees a snapshot for this editor only. External reads never block history operations. */
internal class PictureClipboardController(
    context: Context,
    private val enabled: () -> Boolean,
    private val changed: () -> Unit,
) {
    private val app = context.applicationContext
    private val store by lazy { ClipboardPictures(app) }
    private val keyboardPrefs by lazy { KeyboardPrefs(app) }
    private val prefs by lazy { app.getSharedPreferences("clip_picture_state", Context.MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var current: Pair<Uri, Long>? = null
    @Volatile private var generation = 0L
    private var opened = false
    private var captureFailed = false
    private var snapshot: List<PictureItem> = emptyList()
    val items: List<PictureItem>
        get() {
            if (snapshot.isEmpty()) return snapshot
            val now = System.currentTimeMillis()
            val retention = keyboardPrefs.clipboardWindowAt(now)
            return snapshot.filterNot { !it.isPinned && clipboardExpired(it.timestamp, now, retention) }
        }

    fun reset() {
        generation++
        current = null
        opened = false
        captureFailed = false
        snapshot = emptyList()
    }

    fun observe(uri: Uri?, timestamp: Long?) {
        if (!enabled()) return
        // ClipboardTracker supplies a witnessed copy time on Android versions without timestamps.
        if (uri == null || timestamp == null || uri.authority == app.packageName + ".clipboard.pictures") {
            current = null
            captureFailed = false
            return
        }
        val clip = uri to timestamp
        if (current == clip) return
        current = clip
        captureFailed = false
        val session = generation
        fun valid() = session == generation && current === clip
        imports.execute {
            if (!valid()) return@execute
            val success = try {
                if (prefs.getLong("last_import", -1L) != timestamp) {
                    val now = System.currentTimeMillis()
                    val retention = keyboardPrefs.clipboardWindowAt(now)
                    if (timestamp in 1..now && !clipboardExpired(timestamp, now, retention)) {
                        store.capture(uri, timestamp, ::valid)
                        ClipboardExpiry.reschedule(app)
                    }
                    prefs.edit().putLong("last_import", timestamp).apply()
                }
                true
            } catch (_: Exception) {
                false
            }
            handler.post {
                if (valid() && enabled()) {
                    captureFailed = !success
                    if (opened) load()
                }
            }
        }
    }

    fun open() {
        opened = true
        load()
    }

    fun expireNow() {
        if (!opened || !enabled()) return
        val visible = items
        if (visible.size != snapshot.size) {
            snapshot = visible
            changed()
        }
        load()
    }

    fun pin(item: PictureItem) = load { store.togglePin(item.id) }
    fun delete(item: PictureItem) = load { store.delete(item.id) }
    fun clearUnpinned() = load { store.clearUnpinned() }

    private fun load(change: (() -> Unit)? = null) {
        if (!enabled()) return
        val session = generation
        worker.execute {
            val result = try {
                if (change != null) {
                    change()
                    ClipboardExpiry.reschedule(app)
                }
                store.items()
            } catch (_: Exception) {
                null
            }
            handler.post {
                if (session != generation || !enabled()) return@post
                if (result != null) {
                    snapshot = result
                    changed()
                } else message(R.string.clip_image_update_failed)
                if (captureFailed) {
                    captureFailed = false
                    message(R.string.clip_image_failed)
                }
            }
        }
    }

    fun copy(item: PictureItem) {
        if (!enabled() || item !in items) return
        try {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData("Image", arrayOf(item.mimeType), ClipData.Item(item.uri)))
            if (Build.VERSION.SDK_INT < 33) message(R.string.clip_image_copied)
        } catch (_: Exception) {
            message(R.string.clip_image_failed)
        }
    }

    fun canPaste(item: PictureItem, editor: EditorInfo?): Boolean {
        if (Build.VERSION.SDK_INT < 25 || editor == null || !enabled() || item !in items) return false
        return try {
            EditorInfoCompat.getContentMimeTypes(editor).any { ClipDescription.compareMimeTypes(item.mimeType, it) }
        } catch (_: Exception) {
            false
        }
    }

    fun paste(item: PictureItem, editor: EditorInfo?, connection: InputConnection?): Boolean {
        if (!enabled() || item !in items || editor == null || connection == null) return false
        // Only the receiving editor may request temporary access to this specific picture.
        val accepted = try {
            canPaste(item, editor) && InputConnectionCompat.commitContent(
                connection, editor,
                InputContentInfoCompat(item.uri, ClipDescription("Image", arrayOf(item.mimeType)), null),
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null
            )
        } catch (_: Exception) {
            false
        }
        if (!accepted) message(R.string.clip_image_unsupported)
        return accepted
    }

    private fun message(res: Int) = Toast.makeText(app, res, Toast.LENGTH_SHORT).show()

    private companion object {
        val worker = Executors.newSingleThreadExecutor()
        // Only the latest clipboard event can still be valid when a slow import finishes.
        val imports = ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(1),
            ThreadPoolExecutor.DiscardOldestPolicy(),
        )
    }
}
