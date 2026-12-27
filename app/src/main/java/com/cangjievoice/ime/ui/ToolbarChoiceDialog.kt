package com.cangjievoice.ime.ui

import android.app.Dialog
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.scale
import androidx.core.view.ViewCompat
import androidx.fragment.app.DialogFragment
import com.cangjievoice.ime.R
import com.cangjievoice.ime.offlineBuild
import com.cangjievoice.ime.prefs.KeyboardPrefs
import com.cangjievoice.ime.prefs.ToolbarChoices
import com.cangjievoice.ime.prefs.ToolbarLayoutHelper
import com.cangjievoice.ime.prefs.ToolbarTool
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.roundToInt

internal fun AppCompatActivity.showToolbarChoices(prefs: KeyboardPrefs) {
    val manager = supportFragmentManager
    if (manager.isStateSaved || manager.findFragmentByTag("toolbarChoices") != null) return
    val layout = prefs.toolbarLayout
    ToolbarChoiceDialog().apply {
        arguments = Bundle().apply {
            putString("pinned", ToolbarLayoutHelper.serialize(layout.pinned))
            putString("folder", ToolbarLayoutHelper.serialize(layout.folder))
        }
    }.show(manager, "toolbarChoices")
}

/** The checkmarks are a draft. Only 套用 saves the arrangement. */
internal class ToolbarChoiceDialog : DialogFragment() {
    private var draft: ToolbarChoices? = null

    override fun onSaveInstanceState(outState: Bundle) {
        draft?.let { outState.putString("chosen", ToolbarLayoutHelper.serialize(it.layout().pinned)) }
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val prefs = KeyboardPrefs(context)
        val dialog = MaterialAlertDialogBuilder(context)
        if (prefs.simpleLayoutEnabled) {
            return dialog.setTitle(R.string.toolbar_choices_title)
                .setMessage(R.string.toolbar_choices_simple)
                .setPositiveButton(android.R.string.ok, null).create()
        }

        val original = ToolbarLayoutHelper.parse(
            requireArguments().getString("pinned"), requireArguments().getString("folder"),
        )
        val choices = ToolbarChoices(original, offlineBuild)
        draft = choices
        savedInstanceState?.getString("chosen")?.let { ids ->
            choices.tools.forEach { choices.change(it, false) }
            ToolbarLayoutHelper.parse(ids, null).pinned.forEach { choices.change(it, true) }
        }
        val tools = choices.tools
        val labels = tools.map { tool ->
            val paste = tool == ToolbarTool.CLIPBOARD && (offlineBuild || !prefs.clipboardEnabled)
            val label = if (paste) getString(R.string.toolbar_choices_paste) else tool.label
            SpannableStringBuilder().scale(1.125f) { append(label) }
        }.toTypedArray()
        val checked = BooleanArray(tools.size) { choices.checked(tools[it]) }

        fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
        val count = TextView(context).apply {
            textSize = 16f
            setTextColor(context.getColor(R.color.text_secondary))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        fun updateCount() {
            val note = getString(R.string.toolbar_choices_count, choices.count, choices.limit)
            count.text = if (choices.limit == ToolbarTool.MAX_PINNED) note
                else note + "\n" + getString(R.string.toolbar_choices_reserved)
        }
        updateCount()
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(8))
            addView(TextView(context).apply {
                textSize = 21f
                setTextColor(context.getColor(R.color.text_primary))
                setText(R.string.toolbar_choices_title)
                ViewCompat.setAccessibilityHeading(this, true)
            })
            addView(count)
        }

        return dialog.setCustomTitle(header)
            .setMultiChoiceItems(labels, checked) { popup, index, enabled ->
                if (!choices.change(tools[index], enabled)) {
                    checked[index] = false
                    (popup as AlertDialog).listView.setItemChecked(index, false)
                    Toast.makeText(context, R.string.toolbar_choices_full, Toast.LENGTH_SHORT).show()
                }
                updateCount()
            }
            .setNegativeButton(R.string.toolbar_choices_cancel, null)
            .setPositiveButton(R.string.toolbar_choices_apply) { _, _ ->
                if (prefs.simpleLayoutEnabled || original != prefs.toolbarLayout) {
                    Toast.makeText(context, R.string.toolbar_choices_changed, Toast.LENGTH_SHORT).show()
                } else {
                    prefs.toolbarLayout = choices.layout()
                    Toast.makeText(context, R.string.toolbar_choices_saved, Toast.LENGTH_SHORT).show()
                }
            }.create()
    }
}
