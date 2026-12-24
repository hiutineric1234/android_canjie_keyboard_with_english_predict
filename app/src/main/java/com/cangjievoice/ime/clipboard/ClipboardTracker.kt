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
    private var lastConsumedQuickPasteId: Long = -1L
    private var listenerRegistered = false

    // Metadata only. The receiving editor handles the actual paste.
    // NEVER saved into ClipboardHistoryStore or SharedPreferences.
    private var transientSensitiveClip: ClipboardItem? = null
    private var nextSensitiveId: Long = -100L
    private var lastConsumedSensitiveTimestamp: Long = -1L
    private var lastCapturedSensitiveTimestamp: Long = -1L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        val hadSensitiveClip = transientSensitiveClip != null
        transientSensitiveClip = null
        captureCurrentClip()
        if (hadSensitiveClip && transientSensitiveClip == null) onHistoryUpdated()
    }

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
        val now = System.currentTimeMillis()
        val clipTime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && clip.description.timestamp > 0L) {
            clip.description.timestamp
        } else {
            now
        }
        if (isSensitive(clip.description)) {
            if (clipTime != lastConsumedSensitiveTimestamp &&
                clipTime != lastCapturedSensitiveTimestamp &&
                (now - clipTime) <= SENSITIVE_PASTE_TTL_MS
            ) {
                transientSensitiveClip = ClipboardItem(
                    id = nextSensitiveId--,
                    text = "",
                    timestamp = clipTime,
                    isPinned = false,
                )
                lastCapturedSensitiveTimestamp = clipTime
                onHistoryUpdated()
            }
            return
        }
        transientSensitiveClip = null
        val text = try {
            clip.getItemAt(0).text?.toString()
        } catch (_: Exception) {
            null
        } ?: return

        if (text.isBlank()) return

        val clipped = text.take(ClipboardHistoryStore.MAX_ITEM_LENGTH)
        val existingLatest = store.latestItem()
        if (existingLatest != null && existingLatest.text == clipped) {
            if (clipTime > existingLatest.timestamp) {
                store.add(text, clipTime)
                lastConsumedQuickPasteId = -1L
                persist()
                onHistoryUpdated()
            }
            return
        }

        store.add(text, clipTime)
        lastConsumedQuickPasteId = -1L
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

    fun getItems(): List<ClipboardItem> =
        if (prefs.clipboardEnabled) store.getAll() else emptyList()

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
            lastConsumedSensitiveTimestamp = transientSensitiveClip!!.timestamp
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
