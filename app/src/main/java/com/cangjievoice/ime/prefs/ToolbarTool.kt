package com.cangjievoice.ime.prefs

enum class ToolbarTool(
    val id: String,
    val label: String,
    val description: String,
) {
    TRAD_SIMP("trad_simp", "繁簡切換", "繁體 / 簡體"),
    HANDWRITING("handwriting", "手寫查碼", "手寫與查碼"),
    NUMPAD("numpad", "數字計算", "數字與計算機"),
    EMOJI("emoji", "表情符號", "常用表情"),
    CLIPBOARD("clipboard", "剪貼簿", "剪貼簿歷史"),
    SETTINGS("settings", "鍵盤設定", "前往設定頁");

    companion object {
        const val MAX_PINNED = 5

        fun fromId(id: String): ToolbarTool? = entries.firstOrNull { it.id == id }
    }
}

data class ToolbarLayout(
    val pinned: List<ToolbarTool>,
    val folder: List<ToolbarTool>,
) {
    fun folderItems(simpleLayout: Boolean): List<ToolbarTool> =
        if (simpleLayout) pinned + folder else folder
}

object ToolbarLayoutHelper {
    // Round to the nearer edge so the right half of the last tile allows appending.
    fun folderInsertionIndex(row: Int, columnPosition: Float, count: Int): Int {
        val edge = (columnPosition + 0.5f).toInt().coerceIn(0, 3)
        return (row * 3 + edge).coerceIn(0, count)
    }

    fun defaultLayout(): ToolbarLayout = ToolbarLayout(
        pinned = emptyList(),
        folder = ToolbarTool.entries.toList(),
    )

    fun parse(pinnedRaw: String?, folderRaw: String?): ToolbarLayout {
        if (pinnedRaw == null && folderRaw == null) {
            return defaultLayout()
        }
        val seen = LinkedHashSet<ToolbarTool>()
        val pinned = mutableListOf<ToolbarTool>()
        val folder = mutableListOf<ToolbarTool>()

        fun parseIds(raw: String?): List<ToolbarTool> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(',')
                .mapNotNull { ToolbarTool.fromId(it.trim()) }
        }

        for (tool in parseIds(pinnedRaw)) {
            if (seen.add(tool)) {
                if (pinned.size < ToolbarTool.MAX_PINNED) {
                    pinned.add(tool)
                } else {
                    folder.add(tool)
                }
            }
        }
        for (tool in parseIds(folderRaw)) {
            if (seen.add(tool)) {
                folder.add(tool)
            }
        }
        for (tool in ToolbarTool.entries) {
            if (seen.add(tool)) {
                folder.add(tool)
            }
        }
        return ToolbarLayout(pinned = pinned, folder = folder)
    }

    fun serialize(tools: List<ToolbarTool>): String = tools.joinToString(",") { it.id }

    fun pinToToolbar(layout: ToolbarLayout, tool: ToolbarTool, targetIndex: Int): ToolbarLayout {
        val newPinned = layout.pinned.filterNot { it == tool }.toMutableList()
        val newFolder = layout.folder.filterNot { it == tool }.toMutableList()
        val clamped = targetIndex.coerceIn(0, newPinned.size)
        newPinned.add(clamped, tool)
        if (newPinned.size > ToolbarTool.MAX_PINNED) {
            val overflowIdx = newPinned.indexOfLast { it != tool }
            if (overflowIdx >= 0) {
                val evicted = newPinned.removeAt(overflowIdx)
                newFolder.add(0, evicted)
            }
        }
        return ToolbarLayout(pinned = newPinned, folder = newFolder)
    }

    fun moveToFolder(layout: ToolbarLayout, tool: ToolbarTool, targetIndex: Int): ToolbarLayout {
        val newPinned = layout.pinned.filterNot { it == tool }
        val newFolder = layout.folder.filterNot { it == tool }.toMutableList()
        val clamped = targetIndex.coerceIn(0, newFolder.size)
        newFolder.add(clamped, tool)
        return ToolbarLayout(pinned = newPinned, folder = newFolder)
    }

    fun reorderToolbar(layout: ToolbarLayout, tool: ToolbarTool, targetIndex: Int): ToolbarLayout {
        val newPinned = layout.pinned.filterNot { it == tool }.toMutableList()
        val clamped = targetIndex.coerceIn(0, newPinned.size)
        newPinned.add(clamped, tool)
        return ToolbarLayout(pinned = newPinned, folder = layout.folder.filterNot { it == tool })
    }

    fun reorderFolder(layout: ToolbarLayout, tool: ToolbarTool, targetIndex: Int): ToolbarLayout {
        val newFolder = layout.folder.filterNot { it == tool }.toMutableList()
        val clamped = targetIndex.coerceIn(0, newFolder.size)
        newFolder.add(clamped, tool)
        return ToolbarLayout(pinned = layout.pinned.filterNot { it == tool }, folder = newFolder)
    }
}
