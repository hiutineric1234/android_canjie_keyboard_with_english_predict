package com.cangjievoice.ime.prefs

enum class FunctionKey(
    val id: String,
    val label: String,
    val tool: ToolbarTool? = null,
) {
    ALL("all", "全部工具"),
    EMOJI(ToolbarTool.EMOJI),
    CLIPBOARD(ToolbarTool.CLIPBOARD),
    HANDWRITING(ToolbarTool.HANDWRITING),
    VOICE("voice", "語音輸入"),
    NUMPAD(ToolbarTool.NUMPAD),
    TRAD_SIMP(ToolbarTool.TRAD_SIMP),
    SETTINGS(ToolbarTool.SETTINGS),
    LANGUAGE("language", "中/英切換"),
    CURRENCY(ToolbarTool.CURRENCY),
    PHRASES(ToolbarTool.PHRASES),
    SYMBOLS(ToolbarTool.SYMBOLS),
    DATE_TIME(ToolbarTool.DATE_TIME);

    constructor(tool: ToolbarTool) : this(tool.id, tool.label, tool)

    private val restricted: Boolean get() = this == VOICE || this == HANDWRITING

    companion object {
        fun fromId(id: String?): FunctionKey = entries.firstOrNull { it.id == id } ?: ALL

        fun options(offline: Boolean): List<FunctionKey> =
            if (offline) entries.filterNot { it.restricted } else entries

        // Use a temporary fallback without changing the user's saved shortcut.
        fun effective(selected: FunctionKey, offline: Boolean, privateField: Boolean): FunctionKey =
            if ((offline || privateField) && selected.restricted) ALL else selected
    }
}
