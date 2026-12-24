# Android Cangjie Voice Keyboard

A fast, Gboard-inspired Android IME (`com.cangjievoice.ime`) combining **Cangjie 3 / Cangjie 5 / Quick (速成)**, **inline English prediction + `英→中` Cangjie hints**, **Traditional ↔ Simplified Chinese**, **inline voice typing**, **Google ML Kit handwriting**, **clipboard history**, and **Bitwarden / inline autofill support**.

## Features
- **Input Modes**: Cangjie 3 (`倉頡三代`), Cangjie 5 (`倉頡五代`), Quick (`速成`), and dedicated English (`EN`).
  - Manage which modes are enabled in **Settings → 使用中的鍵盤** (`KeyboardModesActivity`).
  - **Spacebar gestures**: swipe left/right to cycle enabled modes; long-press to open Android's keyboard picker.
- **Inline English Prediction & `英→中` Hints**: Type English words right inside Cangjie/Quick mode with frequency-ranked suggestions and Traditional/Simplified Chinese equivalents showing Cangjie radical hints.
- **Traditional ↔ Simplified (`繁 / 簡`)**: 1-tap top-bar toggle backed by an offline CC-CEDICT `trad_simp` table (`3,496` mappings).
- **Inline Voice Typing**: Direct live dictation into the active text field (Cantonese `yue-Hant-HK`, Traditional Chinese `zh-TW`, English `en-US`) with a simple pulsing mic indicator — no popups, no overlay, no IME switching.
- **Google ML Kit Handwriting (`✎`)**: On the top bar by default, supporting offline Traditional/Simplified Chinese & English handwriting (downloads the ~20 MB model once on first use, zero API key required).
- **Emoji Keyboard (`😊`)**: Built-in categorized emoji picker (`🕒` Recent, `😀` Smileys, `👍` Gestures, `🍜` Food, `✈️` Travel, `✨` Symbols) right on the top bar with a fast backspace key.
- **Clipboard History & Inline Autofill**:
  - 2-column clipboard panel with pin/unpin, delete, and clear unpinned.
  - Android 11+ Inline Autofill chips (`Bitwarden`, Google Password Manager, OTP) directly in the top bar.
  - Sensitive copied values (`EXTRA_IS_SENSITIVE`) appear briefly as a masked **`🔑 ••••••••`** 1-tap paste pill in memory only (never saved to history).
- **Gboard-Style UX & Speed**:
  - Material You Light/Dark themes, edge-to-edge zero-dead-zone `<inset>` hitboxes, Row 2 `A`/`L` stagger hit absorption, configurable **鍵盤高度** (`緊湊` / `標準` / `較高` / `超高`).
  - Dedicated `1–0` top number row, long-press symbols on all `A–Z` keys (`Z` keeps `*` wildcard), and optional **簡約鍵盤版面** mode.
  - Zero-IPC in-layout key preview bubble, in-place Shift/Caps Lock updates, 4 MB SQLite RAM cache.

## Pluggable Recommendation Algorithm
Candidate ranking and merging live in a standalone, zero-Android-dependency Kotlin file so it is easy to iterate on or refine with an LLM:
- `app/src/main/java/com/cangjievoice/ime/engine/RecommendationStrategy.kt`

## Rebuild Dictionary Asset
```powershell
python scripts/build_ime_db.py
```
Generates `app/src/main/assets/ime_dict.db` (`cangjie3`, `cangjie5`, `quick`, `english`, `en_zh`, `trad_simp`, `db_meta`).

## Build, Test & Install
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\hiuti\AppData\Local\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
