package com.cangjievoice.ime.prefs

import android.content.Context
import android.content.SharedPreferences
import com.cangjievoice.ime.emoji.EmojiHistory
import com.cangjievoice.ime.engine.InputMode
import com.cangjievoice.ime.voice.VoiceLanguage

enum class KeyboardHeight(
    val id: String,
    val label: String,
    val rowHeightDp: Float,
    val numberRowHeightDp: Float,
) {
    COMPACT("compact", "緊湊", 44f, 35f),
    NORMAL("normal", "標準", 49f, 38f),
    TALL("tall", "較高（推薦）", 54f, 41f),
    EXTRA_TALL("extra_tall", "超高", 60f, 44f);

    companion object {
        fun fromId(id: String?): KeyboardHeight =
            entries.firstOrNull { it.id == id } ?: TALL
    }
}

class KeyboardPrefs(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var guideDismissed: Boolean
        get() = prefs.getBoolean(KEY_GUIDE_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_GUIDE_DISMISSED, value).apply()

    var defaultChineseMode: InputMode
        get() {
            val mode = InputMode.fromId(prefs.getString(KEY_DEFAULT_ZH_MODE, InputMode.CANGJIE_3.id))
            return if (mode.isChinese) mode else InputMode.CANGJIE_3
        }
        set(value) {
            val zh = if (value.isChinese) value else InputMode.CANGJIE_3
            prefs.edit().putString(KEY_DEFAULT_ZH_MODE, zh.id).apply()
        }

    var lastActiveMode: InputMode
        get() = InputMode.fromId(prefs.getString(KEY_LAST_MODE, defaultChineseMode.id))
        set(value) = prefs.edit().putString(KEY_LAST_MODE, value.id).apply()

    var hongKongPredictions: Boolean
        get() = prefs.getBoolean(KEY_HK_PREDICTIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_HK_PREDICTIONS, value).apply()

    var cangjieCorrectionEnabled: Boolean
        get() = prefs.getBoolean(KEY_CANGJIE_CORRECTION, false)
        set(value) = prefs.edit().putBoolean(KEY_CANGJIE_CORRECTION, value).apply()

    var smartPunctuation: Boolean
        get() = prefs.getBoolean(KEY_SMART_PUNCTUATION, true)
        set(value) = prefs.edit().putBoolean(KEY_SMART_PUNCTUATION, value).apply()

    var adaptiveSuggestions: Boolean
        get() = prefs.getBoolean(KEY_ADAPTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_ADAPTIVE, value).apply()

    internal fun observeRanking(onChange: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                KEY_HK_PREDICTIONS, KEY_CANGJIE_CORRECTION, KEY_ADAPTIVE, KEY_INLINE_EN -> onChange()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var inlineEnglishEnabled: Boolean
        get() = prefs.getBoolean(KEY_INLINE_EN, true)
        set(value) = prefs.edit().putBoolean(KEY_INLINE_EN, value).apply()

    var enToZhHintsEnabled: Boolean
        get() = prefs.getBoolean(KEY_EN_TO_ZH, true)
        set(value) = prefs.edit().putBoolean(KEY_EN_TO_ZH, value).apply()

    var voiceLanguage: VoiceLanguage
        get() = VoiceLanguage.fromTag(prefs.getString(KEY_VOICE_LANG, VoiceLanguage.AUTO.tag))
        set(value) = prefs.edit().putString(KEY_VOICE_LANG, value.tag).apply()

    var defaultChineseVoice: VoiceLanguage
        get() {
            val v = VoiceLanguage.fromTag(prefs.getString(KEY_DEFAULT_ZH_VOICE, VoiceLanguage.CANTONESE_HK.tag))
            return if (v == VoiceLanguage.MANDARIN_TW) v else VoiceLanguage.CANTONESE_HK
        }
        set(value) {
            val zh = if (value == VoiceLanguage.MANDARIN_TW) value else VoiceLanguage.CANTONESE_HK
            prefs.edit().putString(KEY_DEFAULT_ZH_VOICE, zh.tag).apply()
        }

    var spokenPunctuationEnabled: Boolean
        get() = prefs.getBoolean(KEY_SPOKEN_PUNCTUATION, true)
        set(value) = prefs.edit().putBoolean(KEY_SPOKEN_PUNCTUATION, value).apply()

    var roundedFontEnabled: Boolean
        get() = prefs.getBoolean("keyboard_font_rounded", true)
        set(value) = prefs.edit().putBoolean("keyboard_font_rounded", value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC, value).apply()

    var autoCapitalize: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CAP, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CAP, value).apply()

    var keyPreviewEnabled: Boolean
        get() = prefs.getBoolean(KEY_KEY_PREVIEW, true)
        set(value) = prefs.edit().putBoolean(KEY_KEY_PREVIEW, value).apply()

    var numberRowEnabled: Boolean
        get() = prefs.getBoolean(KEY_NUMBER_ROW, true)
        set(value) = prefs.edit().putBoolean(KEY_NUMBER_ROW, value).apply()

    var keyboardStyle: KeyboardStyle
        get() = KeyboardStyle.fromId(prefs.getString(KEY_KEYBOARD_STYLE, null))
        set(value) = prefs.edit().putString(KEY_KEYBOARD_STYLE, value.id).apply()

    var keyboardTheme: KeyboardTheme
        get() = KeyboardTheme.fromId(prefs.getString(KEY_KEYBOARD_THEME, null))
        set(value) = prefs.edit().putString(KEY_KEYBOARD_THEME, value.id).apply()

    var keyboardHeight: KeyboardHeight
        get() = KeyboardHeight.fromId(prefs.getString(KEY_KEYBOARD_HEIGHT, KeyboardHeight.TALL.id))
        set(value) = prefs.edit().putString(KEY_KEYBOARD_HEIGHT, value.id).apply()

    // Explicit symbol pins only. Never collect symbols automatically from typing.
    internal var favouriteSymbols: String?
        get() = prefs.getString("favourite_symbols", null)
        set(value) = prefs.edit().putString("favourite_symbols", value).apply()

    var functionKey: FunctionKey
        get() = FunctionKey.fromId(prefs.getString(KEY_FUNCTION_KEY, null))
        set(value) = prefs.edit().putString(KEY_FUNCTION_KEY, value.id).apply()

    internal fun observeFunctionKey(onChange: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_FUNCTION_KEY) onChange()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var cursorSensitivity: CursorSensitivity
        get() {
            val stored = prefs.getString(KEY_CURSOR_SENSITIVITY, null)
            return CursorSensitivity.entries.firstOrNull { it.name == stored } ?: CursorSensitivity.NORMAL
        }
        set(value) = prefs.edit().putString(KEY_CURSOR_SENSITIVITY, value.name).apply()

    var simpleLayoutEnabled: Boolean
        get() = prefs.getBoolean(KEY_SIMPLE_LAYOUT, false)
        set(value) = prefs.edit().putBoolean(KEY_SIMPLE_LAYOUT, value).apply()

    private fun emojiHistory() = EmojiHistory(
        encoded = prefs.getString(KEY_EMOJI_HISTORY, null),
        legacyRecent = prefs.getString(KEY_RECENT_EMOJIS, null),
    )

    val recentEmojis: List<String> get() = emojiHistory().recent
    val frequentEmojis: List<String> get() = emojiHistory().frequent

    /** The IME calls this only after a successful picker commit in an eligible field. */
    fun recordEmoji(emoji: String) {
        val history = emojiHistory()
        if (!history.record(emoji)) return
        prefs.edit()
            .putString(KEY_EMOJI_HISTORY, history.encode())
            .remove(KEY_RECENT_EMOJIS)
            .apply()
    }

    fun clearEmojiHistory() {
        prefs.edit().remove(KEY_EMOJI_HISTORY).remove(KEY_RECENT_EMOJIS).apply()
    }

    var clipboardEnabled: Boolean
        get() = prefs.getBoolean(KEY_CLIPBOARD_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_CLIPBOARD_ENABLED, value).apply()

    var clipboardRetention: ClipboardRetention
        get() {
            val millis = prefs.getLong(KEY_CLIPBOARD_RETENTION_MS, ClipboardRetention.ONE_HOUR.millis)
            return ClipboardRetention.entries.firstOrNull { it.millis == millis } ?: ClipboardRetention.ONE_HOUR
        }
        set(value) {
            val old = clipboardRetention
            if (old == value) return
            val cutoff = clipboardCutoff(clipboardCutoffMs, System.currentTimeMillis(), old.millis, value.millis)
            prefs.edit().putLong(KEY_CLIPBOARD_CUTOFF_MS, cutoff)
                .putLong(KEY_CLIPBOARD_RETENTION_MS, value.millis).apply()
        }

    internal val clipboardCutoffMs get() = prefs.getLong(KEY_CLIPBOARD_CUTOFF_MS, 0L)

    internal fun clipboardWindowAt(now: Long) =
        clipboardWindow(now, clipboardRetention.millis, clipboardCutoffMs)

    internal fun observeClipboardSettings(onChange: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_CLIPBOARD_RETENTION_MS || key == KEY_CLIPBOARD_ENABLED) onChange()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var enabledModes: List<InputMode>
        get() = EnabledModesHelper.parse(prefs.getString(KEY_ENABLED_MODES, null))
        set(value) {
            val safe = EnabledModesHelper.parse(EnabledModesHelper.serialize(value))
            prefs.edit().putString(KEY_ENABLED_MODES, EnabledModesHelper.serialize(safe)).apply()
            if (lastActiveMode !in safe) {
                lastActiveMode = safe.first()
            }
            val enabledZh = safe.filter { it.isChinese }
            if (enabledZh.isNotEmpty() && defaultChineseMode !in enabledZh) {
                defaultChineseMode = enabledZh.first()
            }
        }

    var toolbarLayout: ToolbarLayout
        get() = ToolbarLayoutHelper.parse(
            prefs.getString(KEY_TOOLBAR_PINNED, null),
            prefs.getString(KEY_TOOLBAR_FOLDER, null),
        )
        set(value) {
            val safe = ToolbarLayoutHelper.parse(
                ToolbarLayoutHelper.serialize(value.pinned),
                ToolbarLayoutHelper.serialize(value.folder),
            )
            prefs.edit()
                .putString(KEY_TOOLBAR_PINNED, ToolbarLayoutHelper.serialize(safe.pinned))
                .putString(KEY_TOOLBAR_FOLDER, ToolbarLayoutHelper.serialize(safe.folder))
                .apply()
        }

    fun isModeEnabled(mode: InputMode): Boolean = mode in enabledModes

    fun setModeEnabled(mode: InputMode, enabled: Boolean): Boolean {
        val updated = EnabledModesHelper.toggle(enabledModes, mode, enabled) ?: return false
        enabledModes = updated
        return true
    }

    var simplifiedOutputEnabled: Boolean
        get() = prefs.getBoolean(KEY_SIMPLIFIED_OUTPUT, false)
        set(value) = prefs.edit().putBoolean(KEY_SIMPLIFIED_OUTPUT, value).apply()

    internal val legacyClipboard: String?
        get() = prefs.getString(KEY_CLIPBOARD_DATA, null)

    internal val encryptedClipboard: String?
        get() = prefs.getString(KEY_CLIPBOARD_ENCRYPTED, null)

    // Android 8+ identifies a clipboard event by timestamp, even across IME restarts.
    internal var removedClipboardTimestamp: Long
        get() = prefs.getLong(KEY_REMOVED_CLIPBOARD_TIMESTAMP, 0L)
        set(value) = prefs.edit().putLong(KEY_REMOVED_CLIPBOARD_TIMESTAMP, value).apply()

    /** Background worker only. Retire the plaintext value in the same disk transaction. */
    internal fun replaceClipboard(encrypted: String?, legacy: String?): Boolean = prefs.edit()
        .putString(KEY_CLIPBOARD_ENCRYPTED, encrypted)
        .putString(KEY_CLIPBOARD_DATA, legacy)
        .commit()

    companion object {
        private const val PREFS_NAME = "cangjie_voice_prefs"
        private const val KEY_DEFAULT_ZH_MODE = "default_zh_mode"
        private const val KEY_GUIDE_DISMISSED = "guide_dismissed"
        private const val KEY_LAST_MODE = "last_active_mode"
        private const val KEY_HK_PREDICTIONS = "hong_kong_predictions"
        private const val KEY_CANGJIE_CORRECTION = "cangjie_correction_enabled"
        private const val KEY_SMART_PUNCTUATION = "smart_punctuation"
        private const val KEY_ADAPTIVE = "adaptive_suggestions"
        private const val KEY_INLINE_EN = "inline_english_enabled"
        private const val KEY_EN_TO_ZH = "en_to_zh_hints_enabled"
        private const val KEY_VOICE_LANG = "voice_language"
        private const val KEY_SPOKEN_PUNCTUATION = "spoken_punctuation"
        private const val KEY_DEFAULT_ZH_VOICE = "default_zh_voice"
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_AUTO_CAP = "auto_capitalize"
        private const val KEY_KEY_PREVIEW = "key_preview_enabled"
        private const val KEY_NUMBER_ROW = "number_row_enabled"
        private const val KEY_KEYBOARD_STYLE = "keyboard_style"
        private const val KEY_KEYBOARD_THEME = "keyboard_theme"
        private const val KEY_KEYBOARD_HEIGHT = "keyboard_height"
        private const val KEY_FUNCTION_KEY = "function_key"
        private const val KEY_CURSOR_SENSITIVITY = "cursor_sensitivity"
        private const val KEY_SIMPLE_LAYOUT = "simple_layout_enabled"
        private const val KEY_RECENT_EMOJIS = "recent_emojis"
        private const val KEY_EMOJI_HISTORY = "emoji_history_v1"
        private const val KEY_CLIPBOARD_ENABLED = "clipboard_enabled"
        private const val KEY_CLIPBOARD_CUTOFF_MS = "clipboard_cutoff_ms"
        private const val KEY_CLIPBOARD_RETENTION_MS = "clipboard_retention_ms"
        private const val KEY_ENABLED_MODES = "enabled_modes"
        private const val KEY_TOOLBAR_PINNED = "toolbar_pinned_tools"
        private const val KEY_TOOLBAR_FOLDER = "toolbar_folder_tools"
        private const val KEY_SIMPLIFIED_OUTPUT = "simplified_output_enabled"
        private const val KEY_CLIPBOARD_DATA = "clipboard_data"
        private const val KEY_CLIPBOARD_ENCRYPTED = "clipboard_encrypted_v1"
        private const val KEY_REMOVED_CLIPBOARD_TIMESTAMP = "clipboard_removed_timestamp"
    }
}
