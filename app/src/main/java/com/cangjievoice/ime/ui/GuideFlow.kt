package com.cangjievoice.ime.ui

internal enum class GuidePage { SETUP, TYPING, TOOLBAR, SPACEBAR, TOOLS }

/** Keep the initial page order stable when Android returns from its keyboard picker. */
internal class GuideFlow(
    val includeSetup: Boolean,
    val toolbarOnly: Boolean,
    restorePage: String? = null,
) {
    private val pages = if (toolbarOnly) listOf(GuidePage.TOOLBAR)
        else GuidePage.entries.filter { includeSetup || it != GuidePage.SETUP }
    private var index = pages.indexOfFirst { it.name == restorePage }.coerceAtLeast(0)
    val page get() = pages[index]
    val number get() = index + 1
    val total get() = pages.size
    val first get() = index == 0
    val last get() = index == pages.lastIndex

    fun next() {
        if (!last) index++
    }

    fun back() {
        if (!first) index--
    }
}
