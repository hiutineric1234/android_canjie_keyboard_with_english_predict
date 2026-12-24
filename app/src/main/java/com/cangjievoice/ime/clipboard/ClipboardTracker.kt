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
    private val context: Context,
    private val prefs: KeyboardPrefs,
    private val onHistoryUpdated: () -> Unit = {},
) {
    private val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    private var store: ClipboardHistoryStore = ClipboardHistoryStore.deserialize(prefs.clipboardSerialized)
    private var lastConsumedQuickPasteId: Long = -1L
    private var listenerRegistered = false

    // Temporary in-memory-only holder for sensitive clips (e.g. Bitwarden password/TOTP copy).
    // NEVER saved into ClipboardHistoryStore or SharedPreferences.
    private var transientSensitiveClip: ClipboardItem? = null
    private var nextSensitiveId: Long = -100L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClip()
    }

    fun start() {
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
        transientSensitiveClip = null
    }

    fun captureCurrentClip() {
        if (!prefs.clipboardEnabled) return
        val cm = manager ?: return
        val clip = try {
            cm.primaryClip
        } catch (_: Exception) {
            null
        } ?: return

        if (clip.itemCount <= 0) return
        val text = try {
            clip.getItemAt(0).coerceToText(context)?.toString()
        } catch (_: Exception) {
            null
        } ?: return

        if (text.isBlank()) return

        val desc = clip.description
        if (desc != null && isSensitive(desc)) {
            if (transientSensitiveClip?.text != text) {
                transientSensitiveClip = ClipboardItem(
                    id = nextSensitiveId--,
                    text = text.take(ClipboardHistoryStore.MAX_ITEM_LENGTH),
                    timestamp = System.currentTimeMillis(),
                    isPinned = false,
                )
                onHistoryUpdated()
            }
            return
        }

        val existingLatest = store.latestItem()
        if (existingLatest != null && existingLatest.text == text.take(ClipboardHistoryStore.MAX_ITEM_LENGTH)) {
            return
        }

        store.add(text, System.currentTimeMillis())
        persist()
        onHistoryUpdated()
    }

    private fun isSensitive(desc: ClipDescription): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
    }

    fun getItems(): List<ClipboardItem> = store.getAll()

    /**
     * Returns either a fresh sensitive clip (60s TTL, masked, memory-only) or a fresh normal clip
     * (3m TTL) for Gboard's 1-tap quick-paste pill in the idle top strip, preferring whichever is newer.
     */
    fun getQuickPasteCandidate(nowMs: Long = System.currentTimeMillis()): QuickPasteCandidate? {
        if (!prefs.clipboardEnabled) return null

        val sensitive = transientSensitiveClip?.takeIf {
            it.id != lastConsumedQuickPasteId && (nowMs - it.timestamp) <= SENSITIVE_PASTE_TTL_MS
        }
        val normal = store.latestItem()?.takeIf {
            it.id != lastConsumedQuickPasteId && (nowMs - it.timestamp) <= QUICK_PASTE_TTL_MS
        }

        return when {
            sensitive != null && normal != null -> {
                if (sensitive.timestamp >= normal.timestamp) {
                    QuickPasteCandidate(sensitive, isSensitive = true)
                } else {
                    QuickPasteCandidate(normal, isSensitive = false)
                }
            }
            sensitive != null -> QuickPasteCandidate(sensitive, isSensitive = true)
            normal != null -> QuickPasteCandidate(normal, isSensitive = false)
            else -> null
        }
    }

    fun markQuickPasteUsed(id: Long) {
        lastConsumedQuickPasteId = id
        if (transientSensitiveClip?.id == id) {
            transientSensitiveClip = null
        }
    }

    fun togglePin(id: Long) {
        if (store.togglePin(id)) {
            persist()
            onHistoryUpdated()
        }
    }

    fun delete(id: Long) {
        if (store.delete(id)) {
            if (lastConsumedQuickPasteId == id) lastConsumedQuickPasteId = -1L
            persist()
            onHistoryUpdated()
        }
    }

    fun clearUnpinned() {
        if (store.clearUnpinned() > 0) {
            persist()
            onHistoryUpdated()
        }
    }

    private fun persist() {
        prefs.clipboardSerialized = store.serialize()
    }

    companion object {
        private const val QUICK_PASTE_TTL_MS = 3 * 60 * 1000L
        private const val SENSITIVE_PASTE_TTL_MS = 60 * 1000L
    }
}
