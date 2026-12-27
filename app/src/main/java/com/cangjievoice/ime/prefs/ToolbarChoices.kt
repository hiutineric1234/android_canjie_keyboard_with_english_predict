package com.cangjievoice.ime.prefs

/** An unsaved selection. Hidden offline tools keep their place and count towards the limit. */
internal class ToolbarChoices(val original: ToolbarLayout, offline: Boolean) {
    val tools = (original.pinned + original.folder).filterNot { offline && it == ToolbarTool.HANDWRITING }
    private val selected = original.pinned.filterTo(linkedSetOf()) { it in tools }
    val limit = ToolbarTool.MAX_PINNED - (original.pinned.size - selected.size)
    val count get() = selected.size

    fun checked(tool: ToolbarTool) = tool in selected

    fun change(tool: ToolbarTool, checked: Boolean): Boolean {
        if (tool !in tools) return false
        if (checked) {
            if (count == limit && tool !in selected) return false
            selected.add(tool)
        } else {
            selected.remove(tool)
        }
        return true
    }

    fun layout(): ToolbarLayout {
        var layout = original
        for (tool in original.pinned) {
            if (tool in tools && tool !in selected) {
                layout = ToolbarLayoutHelper.moveToFolder(layout, tool, layout.folder.size)
            }
        }
        for (tool in selected) {
            if (tool !in original.pinned) {
                layout = ToolbarLayoutHelper.pinToToolbar(layout, tool, layout.pinned.size)
            }
        }
        return layout
    }
}
