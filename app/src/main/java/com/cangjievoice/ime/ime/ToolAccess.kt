package com.cangjievoice.ime.ime

import com.cangjievoice.ime.prefs.FunctionKey
import com.cangjievoice.ime.prefs.ToolbarTool

/** The same rules apply to pinned tools, the folder and the Chinese layout shortcut.
 * Re-evaluate on dispatch, since a view can outlive an editor or preference change. */
internal data class ToolAccess(
    val active: Boolean,
    val locked: Boolean,
    val privacy: InputPrivacy,
    val offline: Boolean,
) {
    val available get() = active && !locked && privacy != InputPrivacy.PASSWORD
    val media get() = available && !offline && privacy == InputPrivacy.NORMAL
    fun history(enabled: Boolean) = media && enabled

    fun allows(tool: ToolbarTool) = available && (tool != ToolbarTool.HANDWRITING || media)

    fun allows(key: FunctionKey): Boolean = when (key) {
        FunctionKey.VOICE -> media
        else -> key.tool?.let(::allows) ?: available
    }

    fun shortcut(saved: FunctionKey) =
        if (!available) FunctionKey.ALL else FunctionKey.effective(saved, offline, privacy != InputPrivacy.NORMAL)

    fun shortcuts() = FunctionKey.entries.filter(::allows)
}
