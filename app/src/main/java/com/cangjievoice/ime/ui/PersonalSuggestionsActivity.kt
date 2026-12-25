package com.cangjievoice.ime.ui

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.cangjievoice.ime.R
import com.cangjievoice.ime.databinding.ActivityPersonalSuggestionsBinding
import com.cangjievoice.ime.databinding.ItemPersonalSuggestionBinding
import com.cangjievoice.ime.personal.PersonalEntry
import com.cangjievoice.ime.personal.PersonalRecords.Companion.MAX_ENTRIES
import com.cangjievoice.ime.personal.PersonalStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PersonalSuggestionsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityPersonalSuggestionsBinding
    private val scope = MainScope()
    private val store by lazy { PersonalStore(applicationContext) }
    private var entries = emptyList<PersonalEntry>()
    private var editing = -1
    private var saving = false
    private var prompt: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        binding = ActivityPersonalSuggestionsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leaveDraft { finish() }
        })
        with(binding) {
            listOf(personalTitle, editorTitle, listTitle).forEach { ViewCompat.setAccessibilityHeading(it, true) }
            btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
            retry.setOnClickListener { loadEntries() }
            valueInput.doAfterTextChanged { valueField.error = null }
            shortcutInput.doAfterTextChanged {
                shortcutField.error = null
                valueField.error = null
            }
            save.setOnClickListener { saveEntry() }
            cancel.setOnClickListener { showEditor(-1) }
            delete.setOnClickListener {
                confirm(R.string.personal_confirm_delete, R.string.personal_delete) {
                    persist(entries.toMutableList().apply { removeAt(editing) }, R.string.personal_deleted)
                }
            }
        }
        loadEntries()
    }

    override fun onDestroy() {
        prompt?.dismiss()
        scope.cancel()
        super.onDestroy()
    }

    private fun loadEntries() = with(binding) {
        retry.isVisible = false
        status.setText(R.string.personal_loading)
        scope.launch {
            val stored = try {
                withContext(Dispatchers.IO) { store.load() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep editing unavailable when we cannot read the existing list.
                status.setText(R.string.personal_load_failed)
                retry.isVisible = true
                return@launch
            }
            status.isVisible = false
            editor.isVisible = true
            savedCard.isVisible = true
            showEntries(stored)
        }
    }

    private fun showEntries(stored: List<PersonalEntry>) = with(binding) {
        entries = stored
        listTitle.text = getString(R.string.personal_list_title, stored.size, MAX_ENTRIES)
        listHint.setText(if (stored.isEmpty()) R.string.personal_empty else R.string.personal_manage)
        savedList.removeAllViews()
        stored.forEachIndexed { index, entry ->
            val row = ItemPersonalSuggestionBinding.inflate(layoutInflater, savedList, false)
            row.label.text = if (entry.shortcut.isEmpty()) getString(R.string.personal_email_label)
                else getString(R.string.personal_shortcut_label, entry.shortcut)
            row.entryText.text = entry.text
            row.root.setOnClickListener {
                if (index != editing) leaveDraft { showEditor(index) }
            }
            savedList.addView(row.root)
        }
    }

    private fun showEditor(index: Int) = with(binding) {
        editing = index
        val entry = entries.getOrNull(index)
        editorTitle.setText(if (entry == null) R.string.personal_new else R.string.personal_edit)
        cancel.isVisible = entry != null
        delete.isVisible = entry != null
        valueInput.setText(entry?.text)
        shortcutInput.setText(entry?.shortcut)
        valueInput.clearFocus()
        shortcutInput.clearFocus()
        WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.ime())
        personalScroll.scrollTo(0, 0)
    }

    private fun draft() = PersonalEntry(
        binding.shortcutInput.text.toString().trim(),
        binding.valueInput.text.toString().trim(),
    )

    private fun leaveDraft(action: () -> Unit) {
        if (saving) return
        val original = entries.getOrNull(editing) ?: PersonalEntry("", "")
        if (draft() == original) action()
        else confirm(R.string.personal_confirm_discard, R.string.personal_discard, action)
    }

    private fun confirm(title: Int, positive: Int, action: () -> Unit) {
        prompt = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setNegativeButton(R.string.personal_cancel, null)
            .setPositiveButton(positive) { _, _ -> action() }
            .create().apply {
                setOnDismissListener { prompt = null }
                window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                show()
            }
    }

    private fun saveEntry() = with(binding) {
        val entry = draft()
        val error = when {
            entry.text.isBlank() -> R.string.personal_blank
            !entry.isValidText -> R.string.personal_invalid_text
            entry.shortcut.isEmpty() && !entry.isEmail -> R.string.personal_invalid_email
            !entry.isValid -> R.string.personal_invalid_shortcut
            entries.withIndex().any { (index, saved) ->
                index != editing && saved.shortcut.equals(entry.shortcut, ignoreCase = true) &&
                    saved.text.equals(entry.text, ignoreCase = entry.isEmail)
            } -> R.string.personal_duplicate
            editing < 0 && entries.size >= MAX_ENTRIES -> R.string.personal_full
            else -> null
        }
        if (error != null) {
            val field = if (error == R.string.personal_invalid_shortcut) shortcutField else valueField
            field.error = getString(error)
            field.editText?.requestFocus()
            return@with
        }
        val next = entries.toMutableList()
        if (editing < 0) next.add(0, entry) else next[editing] = entry
        persist(next, R.string.personal_saved)
    }

    private fun setEditorBusy(active: Boolean) = with(binding) {
        saving = active
        listOf(valueField, shortcutField, save, cancel, delete).forEach { it.isEnabled = !active }
    }

    private fun persist(next: List<PersonalEntry>, success: Int) {
        if (saving) return
        setEditorBusy(true)
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.save(next) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(this@PersonalSuggestionsActivity, R.string.personal_save_failed, Toast.LENGTH_LONG).show()
                return@launch
            } finally {
                setEditorBusy(false)
            }
            showEntries(next)
            showEditor(-1)
            Toast.makeText(this@PersonalSuggestionsActivity, success, Toast.LENGTH_SHORT).show()
        }
    }
}
