package com.cangjievoice.ime.ime

import android.content.Context
import android.os.Build
import android.view.inputmethod.InputConnection
import com.cangjievoice.ime.engine.Candidate
import com.cangjievoice.ime.engine.CandidateType
import com.cangjievoice.ime.personal.PersonalEntry
import com.cangjievoice.ime.personal.PersonalMatch
import com.cangjievoice.ime.personal.PersonalMatcher
import com.cangjievoice.ime.personal.PersonalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A session shares one snapshot. Its first eligible lookup starts the Keystore work. */
internal fun CoroutineScope.lazyPersonalEntries(
    revision: Long,
    currentRevision: () -> Long,
    load: () -> List<PersonalEntry>,
): Deferred<List<PersonalEntry>> = async(Dispatchers.IO, start = CoroutineStart.LAZY) {
    try {
        if (revision != currentRevision()) return@async emptyList()
        val saved = load()
        ensureActive()
        if (revision == currentRevision()) saved else emptyList()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        // A locked or unavailable key must not disrupt normal typing.
        emptyList()
    }
}

/** One editor session at a time. Only a keyboard edit can trigger a lookup, never focus alone. */
internal class PersonalCompletions(
    context: Context,
    private val scope: CoroutineScope,
    private val changed: () -> Unit,
) {
    private val app = context.applicationContext
    private val store = PersonalStore(app)
    private var revision = 0L
    private var emailsOnly = false
    private var entries: Deferred<List<PersonalEntry>>? = null
    private var lookup: Job? = null
    private var pending = false
    private var cursor = -1
    private var match: PersonalMatch? = null
    var candidates: List<Candidate> = emptyList()
        private set

    fun start(editor: EditorPolicy) {
        stop()
        if (!editor.allowPersonal) return
        emailsOnly = editor.email
        revision = try {
            PersonalStore.revision(app)
        } catch (_: RuntimeException) {
            return
        }
        if (revision == 0L) return
        entries = scope.lazyPersonalEntries(revision, { PersonalStore.revision(app) }, store::load)
    }

    fun stop() {
        entries?.cancel()
        entries = null
        revision = 0L
        cancel()
    }

    fun cancel() {
        lookup?.cancel()
        lookup = null
        pending = false
        cursor = -1
        match = null
        if (candidates.isNotEmpty()) {
            candidates = emptyList()
            changed()
        }
    }

    fun typed() {
        pending = entries != null
    }

    fun selection(connection: InputConnection?, start: Int, end: Int) {
        val source = entries ?: return
        if (!pending && cursor == end && start == end) return
        val requested = pending
        cancel()
        if (!requested || connection == null || start != end || end < 2) return
        cursor = end
        val onlyEmail = emailsOnly
        fun current() = source === entries && cursor == end && revision == PersonalStore.revision(app)
        lookup = scope.launch {
            val saved = source.await()
            if (saved.isEmpty() || !current()) return@launch
            val result = withContext(Dispatchers.IO) {
                ensureActive()
                val before = readPrefixContext(connection, end) ?: return@withContext null
                PersonalMatcher.match(saved, before, onlyEmail)
            } ?: return@launch
            if (!current()) return@launch
            match = result
            candidates = result.suggestions.map {
                Candidate(it.text, CandidateType.PERSONAL, hint = if (it.isEmail) "電郵" else "捷徑")
            }
            changed()
        }
    }

    /** Revalidate the live editor immediately before replacing the exact range, including dots and @. */
    fun accept(connection: InputConnection?, candidate: Candidate): Boolean {
        val shown = match ?: return false
        if (connection == null || candidates.none { it === candidate } ||
            revision != PersonalStore.revision(app)) return false
        val end = cursor
        val before = readPrefixContext(connection, end) ?: return false
        if (shown !== match || cursor != end || revision != PersonalStore.revision(app)) return false
        if (PersonalMatcher.match(shown.suggestions, before, emailsOnly)?.prefix != shown.prefix) return false
        val start = end - shown.prefix.length
        if (start < 0) return false
        return if (Build.VERSION.SDK_INT >= 34) {
            connection.replaceText(start, end, candidate.text, 1, null)
        } else {
            connection.beginBatchEdit()
            try {
                connection.finishComposingText() && connection.setSelection(start, end) &&
                    connection.commitText(candidate.text, 1)
            } finally {
                connection.endBatchEdit()
            }
        }
    }

    private fun readPrefixContext(connection: InputConnection, end: Int): String? =
        try {
            readContext(connection, end)
        } catch (_: RuntimeException) {
            // A disconnected editor or malformed surrounding text must not cause an edit.
            null
        }

    private fun readContext(connection: InputConnection, end: Int): String? {
        // One boundary character beyond a maximum length address, and one after the caret.
        val limit = 255
        if (Build.VERSION.SDK_INT >= 31) {
            val snapshot = connection.getSurroundingText(limit, 1, 0)
            if (snapshot != null) {
                val index = snapshot.selectionEnd
                val text = snapshot.text
                if (snapshot.selectionStart != index || index !in 0..text.length ||
                    (snapshot.offset >= 0 && snapshot.offset + index != end) ||
                    index < minOf(end, limit) || continuesToken(text.getOrNull(index))) return null
                return text.subSequence((index - limit).coerceAtLeast(0), index).toString()
            }
        }
        if (!connection.getSelectedText(0).isNullOrEmpty()) return null
        val before = connection.getTextBeforeCursor(limit, 0)?.toString() ?: return null
        val after = connection.getTextAfterCursor(1, 0) ?: return null
        if (before.length != minOf(end, limit) || continuesToken(after.firstOrNull())) return null
        return before
    }

    private fun continuesToken(ch: Char?) = ch != null &&
        (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch in "@._+-\\'/")
}
