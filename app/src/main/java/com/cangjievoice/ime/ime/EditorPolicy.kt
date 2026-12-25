package com.cangjievoice.ime.ime

import android.text.InputType

/** Keep code conversion independent of contextual suggestions and editor text reads. */
internal class EditorPolicy(type: Int, options: Int, val deviceLocked: Boolean = false) {
    val privacy = when (val kind = InputPrivacy.classify(type, options)) {
        InputPrivacy.NORMAL -> if (deviceLocked) InputPrivacy.PRIVATE else kind
        else -> kind
    }
    private val inputClass = type and InputType.TYPE_MASK_CLASS
    private val variation = type and InputType.TYPE_MASK_VARIATION
    val numeric = inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE
    val address = inputClass == InputType.TYPE_CLASS_TEXT && when (variation) {
        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_URI -> true
        else -> false
    }
    val prose = privacy == InputPrivacy.NORMAL &&
        inputClass == InputType.TYPE_CLASS_TEXT && !address &&
        variation != InputType.TYPE_TEXT_VARIATION_FILTER &&
        type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    val email = address && variation != InputType.TYPE_TEXT_VARIATION_URI
    val allowPersonal = prose || (email && privacy == InputPrivacy.NORMAL &&
        type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0)

    fun directTyping(chinese: Boolean): Boolean =
        privacy == InputPrivacy.PASSWORD || (!chinese && !prose)
}
