package com.cangjievoice.ime.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.cangjievoice.ime.prefs.KeyboardPrefs
import java.util.concurrent.Executors

data class QuickPasteCandidate(
    val item: ClipboardItem,
    val isSensitive: Boolean,
)

class ClipboardTracker(
    context: Context,
    private val prefs: KeyboardPrefs,
    private val onHistoryUpdated: () -> Unit = {},
) {
    private val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    private val vault = ClipboardVault(AndroidClipboardStorage(prefs)) { create -> AndroidClipboardStorage.key(create) }
    private val main = Handler(Looper.getMainLooper())
    private var items: List<ClipboardItem> = emptyList()
    private var imageUri: Uri? = null
    private var imageTime: Long? = null
    private var session = 0L
    private val active get() = listenerRegistered && prefs.clipboardEnabled
    private var listenerRegistered = false
    private var current: QuickPasteCandidate? = null
    private var removedTimestamp: Long? = null
    private var consumed: Pair<Long, Long>? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureCurrentClip() }

    fun start() {
        if (!prefs.clipboardEnabled) return
        if (!listenerRegistered) {
            try {
                manager?.addPrimaryClipChangedListener(clipListener)
                listenerRegistered = true
                updateHistory()
            } catch (_: Exception) {
            }
        }
        captureCurrentClip()
    }

    fun stop() {
        if (listenerRegistered) {
            try {
                manager?.removePrimaryClipChangedListener(clipListener)
            } catch (_: Exception) {
            }
            listenerRegistered = false
        }
        session++
        items = emptyList()
        imageUri = null
        imageTime = null
        current = null
    }

    fun currentImageUri(): Uri? = if (active) imageUri else null
    fun currentImageTimestamp(): Long? = if (active) imageTime else null

    fun captureCurrentClip() {
        if (!active) return
        val previous = current
        val previousImage = imageUri
        val previousTime = imageTime
        imageUri = null
        imageTime = null
        current = try {
            readCandidate()
        } catch (_: Exception) {
            // Clipboard access may be revoked while the IME is losing focus.
            null
        }
        if (previous != current || previousImage != imageUri || previousTime != imageTime) onHistoryUpdated()
    }

    private fun readCandidate(): QuickPasteCandidate? {
        val cm = manager ?: return null
        val desc = cm.primaryClipDescription ?: return null
        val now = System.currentTimeMillis()
        fun timestamp(description: ClipDescription): Long =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && description.timestamp > 0L)
                description.timestamp else now
        fun masked(description: ClipDescription) =
            QuickPasteCandidate(ClipboardItem(-1L, "", timestamp(description)), true)

        // Check metadata before requesting any payload, then recheck the actual snapshot.
        if (isSensitive(desc)) return masked(desc)
        val clip = cm.primaryClip ?: return null
        if (isSensitive(clip.description)) return masked(clip.description)
        if (clip.itemCount != 1) return null
        val first = clip.getItemAt(0)
        if (clip.description.hasMimeType("image/*")) {
            imageUri = first.uri?.takeIf { it.scheme == "content" && !it.authority.isNullOrBlank() }
            if (imageUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                imageTime = clip.description.timestamp.takeIf { it > 0 }
            }
            return null
        }
        val value = first.text ?: return null
        if (value.length > ClipboardHistoryStore.MAX_ITEM_LENGTH) return masked(clip.description)
        val text = value.toString()
        if (text.isBlank()) return null
        if (ClipboardPolicy.looksLikeCode(text)) return masked(clip.description)
        val time = timestamp(clip.description)
        if (time > now || time == removedTimestamp) return null
        val existing = current?.item
        if (existing?.text == text && existing.timestamp == time) return current
        val saved = items.firstOrNull { it.text == text && it.timestamp == time }
        if (saved != null) return QuickPasteCandidate(saved, false)
        // Only publish a preview once the vault has accepted this capture.
        val pending = QuickPasteCandidate(ClipboardItem(PENDING, text, time), false)
        updateHistory { store ->
            val latest = store.latestItem()
            if (latest?.text != text || latest.timestamp != time) store.add(text, time)
        }
        return pending
    }

    private fun isSensitive(desc: ClipDescription): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
    }

    fun getItems(): List<ClipboardItem> =
        if (active) items else emptyList()

    // The panel follows the system clipboard even after the quick shortcut expires.
    fun maskedTimestamp(): Long? {
        if (!listenerRegistered || !prefs.clipboardEnabled) return null
        return current?.takeIf { it.isSensitive }?.item?.timestamp
    }

    fun canPasteMasked(expected: Long): Boolean {
        if (maskedTimestamp() != expected) return false
        val description = try {
            manager?.primaryClipDescription
        } catch (_: Exception) {
            null
        } ?: return false
        // Older Android versions only report changes through the clipboard listener.
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            description.timestamp <= 0 || description.timestamp == expected
    }

    fun getQuickPasteCandidate(nowMs: Long = System.currentTimeMillis()): QuickPasteCandidate? {
        if (!listenerRegistered || !prefs.clipboardEnabled) return null
        val candidate = current ?: return null
        val item = candidate.item
        if (item.id == PENDING || consumed == (item.id to item.timestamp)) return null
        return candidate.takeIf { ClipboardPolicy.fresh(item.timestamp, nowMs, it.isSensitive) }
    }

    fun markQuickPasteUsed(id: Long) {
        current?.item?.takeIf { it.id == id }?.let { consumed = it.id to it.timestamp }
    }

    fun togglePin(id: Long) = updateHistory { it.togglePin(id) }

    fun delete(id: Long) = updateHistory { it.delete(id) }

    fun clearUnpinned() = updateHistory { it.clearUnpinned() }

    private fun updateHistory(change: (ClipboardHistoryStore) -> Unit = {}) {
        if (!active) return
        val editor = session
        worker.execute {
            val snapshot = try {
                vault.update(change)
            } catch (_: Exception) {
                // Missing key, damaged data or unavailable storage. Keep the previous snapshot intact.
                null
            }
            main.post {
                if (editor != session || !active) return@post
                val capture = current?.takeUnless { it.isSensitive }?.item
                if (snapshot != null) {
                    items = snapshot
                    if (capture != null) {
                        val row = items.firstOrNull { it.timestamp == capture.timestamp && it.text == capture.text }
                        if (row != null) current = QuickPasteCandidate(row, false)
                        else if (capture.id != PENDING) forgetCurrent()
                    }
                } else if (capture?.id == PENDING) {
                    // Offer a direct system paste, without caching unprotected text.
                    current = QuickPasteCandidate(ClipboardItem(-1L, "", capture.timestamp), true)
                }
                onHistoryUpdated()
            }
        }
    }

    private fun forgetCurrent() {
        // Android 8+ identifies the same system clip across editor switches.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) removedTimestamp = current?.item?.timestamp
        current = null
    }

    private companion object {
        const val PENDING = 0L

        // Serialize writes across IME recreation; no Keystore or disk work runs on the UI thread.
        val worker = Executors.newSingleThreadExecutor()
    }
}
