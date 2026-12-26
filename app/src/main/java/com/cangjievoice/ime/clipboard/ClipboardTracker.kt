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

private const val PENDING = 0L

/** A queued read, write or failed older import must not resolve another pending capture. */
internal fun resolveQuickPaste(
    current: QuickPasteCandidate?,
    pending: ClipboardItem?,
    snapshot: List<ClipboardItem>?,
    removed: (Long) -> Boolean,
): QuickPasteCandidate? {
    val capture = current?.takeUnless { it.isSensitive }?.item ?: return current
    if (removed(capture.timestamp)) return null
    if (capture.id == PENDING && capture !== pending) return current
    if (snapshot == null) {
        // Offer a direct system paste only for the failed capture, without retaining its text.
        return if (capture.id == PENDING) QuickPasteCandidate(ClipboardItem(-1L, "", capture.timestamp), true)
        else current
    }
    return snapshot.firstOrNull { it.timestamp == capture.timestamp && it.text == capture.text }
        ?.let { QuickPasteCandidate(it, false) }
}

class ClipboardTracker(
    context: Context,
    private val prefs: KeyboardPrefs,
    private val canCapture: () -> Boolean,
    private val onHistoryUpdated: () -> Unit = {},
) {
    private val app = context.applicationContext
    private val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    private val storage = AndroidClipboardStorage(prefs)
    private val main = Handler(Looper.getMainLooper())
    private var items: List<ClipboardItem> = emptyList()
    private var imageUri: Uri? = null
    private var imageTime: Long? = null
    @Volatile private var session = 0L
    private val active get() = listenerRegistered && prefs.clipboardEnabled
    @Volatile private var listenerRegistered = false
    private var current: QuickPasteCandidate? = null
    private var consumed: Pair<Long, Long>? = null
    private var observedTime: Long? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (active) {
            observedTime = System.currentTimeMillis()
            captureCurrentClip()
        }
    }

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
        observedTime = null
        current = null
    }

    fun currentImageUri(): Uri? = if (currentImageTimestamp() != null) imageUri else null
    fun currentImageTimestamp(): Long? = imageTime?.takeIf { active && !removed(it) && !expired(it) }

    fun captureCurrentClip() {
        // Keyguard can appear before Android delivers the matching finish-input callback.
        if (!active || !canCapture()) return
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
        val retention = prefs.clipboardWindowAt(now)
        fun timestamp(description: ClipDescription): Long? {
            val systemTime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) description.timestamp else 0L
            val time = clipboardEventTime(systemTime, observedTime, now, prefs.clipboardRetention.millis) ?: return null
            if (removed(time)) return null
            if (clipboardExpired(time, now, retention)) {
                // A later increase in retention must not revive the same system clip.
                if (systemTime > 0) prefs.removedClipboardTimestamp = systemTime
                return null
            }
            return time
        }
        fun masked(time: Long) = QuickPasteCandidate(ClipboardItem(-1L, "", time), true)

        // Check metadata before requesting any payload, then recheck the actual snapshot.
        val initialTime = timestamp(desc) ?: return null
        if (isSensitive(desc)) return masked(initialTime)
        val clip = cm.primaryClip ?: return null
        val time = timestamp(clip.description) ?: return null
        if (isSensitive(clip.description)) return masked(time)
        if (clip.itemCount != 1) return null
        val first = clip.getItemAt(0)
        if (clip.description.hasMimeType("image/*")) {
            imageUri = first.uri?.takeIf { it.scheme == "content" && !it.authority.isNullOrBlank() }
            if (imageUri != null) imageTime = time
            return null
        }
        val value = first.text ?: return null
        if (value.length > ClipboardHistoryStore.MAX_ITEM_LENGTH) return masked(time)
        val text = value.toString()
        if (text.isBlank()) return null
        if (ClipboardPolicy.looksLikeCode(text)) return masked(time)
        val existing = current?.item
        if (existing?.text == text && existing.timestamp == time) return current
        val saved = items.firstOrNull { it.text == text && it.timestamp == time }
        if (saved != null) return QuickPasteCandidate(saved, false)
        // Only publish a preview once the vault has accepted this capture.
        val pending = QuickPasteCandidate(ClipboardItem(PENDING, text, time), false)
        updateHistory(pending = pending.item) { store ->
            if (store.getAll().none { it.text == text && it.timestamp >= time }) store.add(text, time)
        }
        return pending
    }

    private fun removed(time: Long) = time > 0 && time == prefs.removedClipboardTimestamp

    private fun expired(time: Long, nowMs: Long = System.currentTimeMillis()) =
        clipboardExpired(time, nowMs, prefs.clipboardWindowAt(nowMs))

    private fun isSensitive(desc: ClipDescription): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
    }

    fun getItems(): List<ClipboardItem> {
        if (!active) return emptyList()
        val now = System.currentTimeMillis()
        val retention = prefs.clipboardWindowAt(now)
        return items.filterNot { it.expired(now, retention) }
    }

    /** Refresh an open panel, including when another worker already pruned the vault. */
    fun expireNow() {
        if (!active) return
        pruneSnapshot()
        updateHistory()
    }

    private fun pruneSnapshot() {
        items = getItems()
        if (current?.item?.let { expired(it.timestamp) } == true) current = null
        if (imageTime?.let { expired(it) } == true) {
            imageUri = null
            imageTime = null
        }
    }

    // The panel follows the system clipboard even after the quick shortcut expires.
    fun maskedTimestamp(): Long? {
        if (!listenerRegistered || !prefs.clipboardEnabled) return null
        return current?.takeIf { it.isSensitive && !expired(it.item.timestamp) }?.item?.timestamp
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
        if (item.id == PENDING || consumed == (item.id to item.timestamp) ||
            removed(item.timestamp) || expired(item.timestamp, nowMs)) return null
        return candidate.takeIf { ClipboardPolicy.fresh(item.timestamp, nowMs, it.isSensitive) }
    }

    fun markQuickPasteUsed(id: Long) {
        current?.item?.takeIf { it.id == id }?.let { consumed = it.id to it.timestamp }
    }

    fun togglePin(id: Long) = updateHistory { it.togglePin(id) }

    fun delete(id: Long) = remove(id)

    fun clearUnpinned() = remove(null)

    private fun remove(id: Long?) {
        if (!active) return
        val clip = current?.takeUnless { it.isSensitive }?.item
        val timestamp = clip?.timestamp
        if (clip != null && (if (id == null) !clip.isPinned else id == clip.id)) {
            // Reject taps immediately while the serialized deletion is in flight.
            markQuickPasteUsed(clip.id)
            onHistoryUpdated()
        }
        updateHistory { store ->
            // Resolve pin changes in worker order. A finish callback can arrive before
            // the next UI snapshot, so the worker also records the deletion.
            if (store.removeAndCheckCurrent(id, timestamp) && timestamp != null) {
                prefs.removedClipboardTimestamp = timestamp
            }
        }
    }

    private fun updateHistory(pending: ClipboardItem? = null, change: (ClipboardHistoryStore) -> Unit = {}) {
        if (!active) return
        val editor = session
        val captureTime = pending?.timestamp
        worker.execute {
            // Explicit removals survive an editor change. Automatic imports do not.
            fun allowed() = captureTime == null ||
                (editor == session && active && !removed(captureTime) && !expired(captureTime))
            val snapshot = try {
                val guarded = GuardedClipboardStorage(storage, ::allowed)
                updateStored(prefs, guarded, onChanged = { ClipboardExpiry.reschedule(app) }) { store ->
                    if (allowed()) change(store)
                }
            } catch (_: Exception) {
                // Missing key, damaged data or unavailable storage. Keep the previous snapshot intact.
                null
            }
            main.post {
                if (editor != session || !active) return@post
                if (snapshot != null) items = snapshot
                current = resolveQuickPaste(current, pending, snapshot, ::removed)
                // A queued UI callback may have crossed a deadline or a settings change.
                pruneSnapshot()
                onHistoryUpdated()
            }
        }
    }

    companion object {
        // Serialize writes across IME recreation; no Keystore or disk work runs on the UI thread.
        private val worker = Executors.newSingleThreadExecutor()

        /** Blocking background cleanup. It never starts a listener or reads the system clipboard. */
        fun expireStored(context: Context, nowMs: Long): Long = worker.submit<Long> {
            val prefs = KeyboardPrefs(context.applicationContext)
            val rows = updateStored(prefs, AndroidClipboardStorage(prefs), nowMs)
            rows.asSequence().filterNot { it.isPinned }.minOfOrNull { it.timestamp } ?: Long.MAX_VALUE
        }.get()

        private fun updateStored(
            prefs: KeyboardPrefs,
            storage: ClipboardStorage,
            nowMs: Long? = null,
            onChanged: () -> Unit = {},
            change: (ClipboardHistoryStore) -> Unit = {},
        ): List<ClipboardItem> {
            val vault = ClipboardVault(storage) { create -> AndroidClipboardStorage.key(create) }
            var before = emptyList<ClipboardItem>()
            var expiredTime = 0L
            val rows = vault.update { store ->
                before = store.getAll()
                val now = nowMs ?: System.currentTimeMillis()
                val retention = prefs.clipboardWindowAt(now)
                store.updateWithExpiry(now, retention, change)
                val latest = before.maxOfOrNull { it.timestamp }
                if (latest != null && clipboardExpired(latest, now, retention)) expiredTime = latest
            }
            if (rows != before) {
                // Remember only event metadata, never clipboard content, after a successful write.
                if (expiredTime > prefs.removedClipboardTimestamp && rows.none { it.timestamp == expiredTime }) {
                    prefs.removedClipboardTimestamp = expiredTime
                }
                onChanged()
            }
            return rows
        }
    }
}

/** API 24–25 lack copy timestamps. With a timer, only import a witnessed change. */
internal fun clipboardEventTime(
    systemTime: Long,
    observedTime: Long?,
    nowMs: Long,
    retentionMs: Long,
): Long? {
    val time = systemTime.takeIf { it > 0L } ?: observedTime ?: nowMs.takeIf { retentionMs == Long.MAX_VALUE }
    return time?.takeIf { it in 1..nowMs }
}

/** A slow Keystore call may outlive the editor. Recheck just before persisting ciphertext. */
internal class GuardedClipboardStorage(
    private val storage: ClipboardStorage,
    private val allowed: () -> Boolean,
) : ClipboardStorage by storage {
    override fun replace(encrypted: ByteArray) = allowed() && storage.replace(encrypted)
}

/** A null id means clear unpinned. An import can still be pending when clear is tapped. */
internal fun ClipboardHistoryStore.removeAndCheckCurrent(id: Long?, timestamp: Long?): Boolean {
    val matched = timestamp != null && if (id == null) {
        getAll().none { it.timestamp == timestamp && it.isPinned }
    } else {
        getAll().any { it.id == id && it.timestamp == timestamp }
    }
    if (id == null) clearUnpinned() else delete(id)
    return matched
}
