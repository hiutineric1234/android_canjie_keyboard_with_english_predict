package com.cangjievoice.ime.ime

/** Immutable because the editor may reuse and mutate its EditorInfo on restart. */
internal data class AutofillField(
    val packageName: String?,
    val id: Int,
    val name: String?,
    val inputType: Int,
) {
    fun sameFieldAs(previous: AutofillField?): Boolean =
        !packageName.isNullOrBlank() && (id > 0 || !name.isNullOrBlank()) && this == previous
}
