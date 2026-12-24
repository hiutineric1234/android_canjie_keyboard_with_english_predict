package com.cangjievoice.ime.clipboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.cangjievoice.ime.prefs.KeyboardPrefs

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
    private val store by lazy { ClipboardHistoryStore.deserialize(prefs.clipboardSerialized) }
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
        current = null
    }

    fun captureCurrentClip() {
        if (!listenerRegistered || !prefs.clipboardEnabled) return
        val previous = current
        current = try {
            readCandidate()
        } catch (_: Exception) {
            // Clipboard access may be revoked while the IME is losing focus.
            null
        }
        if (previous != current) onHistoryUpdated()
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
        val value = clip.getItemAt(0).text ?: return null
        if (value.length > ClipboardHistoryStore.MAX_ITEM_LENGTH) return masked(clip.description)
        val text = value.toString()
        if (text.isBlank()) return null
        if (ClipboardPolicy.looksLikeCode(text)) return masked(clip.description)
        val time = timestamp(clip.description)
        if (time > now || time == removedTimestamp) return null
        val existing = store.latestItem()
        if (existing?.text == text && existing.timestamp == time) return QuickPasteCandidate(existing, false)
        val item = store.add(text, time) ?: return null
        persist()
        return QuickPasteCandidate(item, false)
    }

    private fun isSensitive(desc: ClipDescription): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
    }

    fun getItems(): List<ClipboardItem> =
        if (listenerRegistered && prefs.clipboardEnabled) store.getAll() else emptyList()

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
        if (consumed == (item.id to item.timestamp)) return null
        return candidate.takeIf { ClipboardPolicy.fresh(item.timestamp, nowMs, it.isSensitive) }
    }

    fun markQuickPasteUsed(id: Long) {
        current?.item?.takeIf { it.id == id }?.let { consumed = it.id to it.timestamp }
    }

    fun togglePin(id: Long) {
        if (store.togglePin(id)) {
            persist()
            onHistoryUpdated()
        }
    }

    fun delete(id: Long) {
        if (store.delete(id)) {
            if (current?.item?.id == id) forgetCurrent()
            persist()
            onHistoryUpdated()
        }
    }

    fun clearUnpinned() {
        if (store.clearUnpinned() > 0) {
            val item = current?.takeUnless { it.isSensitive }?.item
            if (item != null && store.getAll().none { it.id == item.id }) forgetCurrent()
            persist()
            onHistoryUpdated()
        }
    }

    private fun forgetCurrent() {
        // Android 8+ identifies the same system clip across editor switches.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) removedTimestamp = current?.item?.timestamp
        current = null
    }

    private fun persist() {
        prefs.clipboardSerialized = store.serialize()
    }
}
