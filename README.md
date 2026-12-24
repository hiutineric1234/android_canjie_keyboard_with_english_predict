# Android Cangjie Voice Keyboard

A fast, Gboard-inspired Android IME (`com.cangjievoice.ime`) combining **Cangjie 3 / Cangjie 5 / Quick (速成)**, **inline English prediction + `英→中` Cangjie hints**, **Traditional ↔ Simplified Chinese**, **inline voice typing**, **Google ML Kit handwriting**, **clipboard history**, and **Bitwarden / inline autofill support**.

## Privacy and Bitwarden

- Run `gradlew.bat assembleOffline` for a local, non-debuggable APK signed with the development key. The offline build removes internet, network-state and microphone permissions. It disables voice, handwriting, clipboard history and emoji history updates, while retaining dictionary predictions and Android inline Autofill. It shares the standard app ID. Use a private release signing key before distributing.
- In Android password and PIN fields, keys commit directly. The keyboard skips predictions, key previews, voice, handwriting and cursor reads. It requests secure display for its own window in password fields and throughout the offline build. The receiving app controls its own screen and field classification.
- Android 11+ can display [Bitwarden Autofill](https://bitwarden.com/help/auto-fill-android/) in both builds. Prefer Autofill. The paste shortcut in password fields asks the destination editor to paste and depends on that editor supporting Paste.
- Clipboard history is on by default in the standard build. You can turn it off in Settings. Sensitive clips, standalone 4–8 digit codes, common verification messages and oversized clips use a masked system paste action and skip history. Ordinary clips are saved locally without encryption while history is enabled and the keyboard is active in ordinary fields. Disabling history does not erase previous entries. Apps may omit sensitive flags. System voice recognition may use a network service.

## Features
- **Keyboard appearance**. In 鍵盤設定 → 鍵盤外觀, choose 跟隨系統 (default), 淺色 or 深色. Under 按鍵風格, preview and choose Classic (經典), Jade (翡翠圓角), Sakura (櫻花描邊) or Amber (琥珀極簡). Both choices apply the next time the keyboard opens. The settings screen continues to use the system theme.
- **Input Modes**: Cangjie 3 (`倉頡三代`), Cangjie 5 (`倉頡五代`), Quick (`速成`), and dedicated English (`EN`).
  - Manage which modes are enabled in **Settings → 使用中的鍵盤** (`KeyboardModesActivity`).
  - **Spacebar gestures**: swipe left/right to cycle enabled modes; long-press to open Android's keyboard picker.
- **Offline Chinese next-word suggestions (聯想)**. In Cangjie 3, Cangjie 5 or Quick, select `你` and tap `好`, then `嗎`. Tap × to dismiss, keep typing a new code, or press space to insert a space. The strip looks at up to four preceding characters. Swipe horizontally for up to 12 choices. It prefers longer matches and combines conversational phrases, spoken Cantonese transitions and dictionary completions. It respects Simplified output and skips passwords and fields that disable suggestions. No typing history is saved by the predictor.
- **English spelling and next words**. In English mode, tap a ✓ suggestion to replace a typo such as `simlar` with `similar`. Space preserves the spelling you typed. After a space or word selection, tap a follow-up word such as `good → morning`. Up to three preceding words within 48 characters inform ranking. Context is temporary and never added to the dictionary. Follow-up predictions skip private, no-suggestions, email and URL fields.
- **Inline English Prediction & `英→中` Hints**: Type English words right inside Cangjie/Quick mode with frequency-ranked suggestions and Traditional/Simplified Chinese equivalents showing Cangjie radical hints.
- **Traditional ↔ Simplified (`繁 / 簡`)**: 1-tap top-bar toggle backed by an offline CC-CEDICT `trad_simp` table (`3,496` mappings).
- **Inline Voice Typing**: Direct live dictation into the active text field (Cantonese `yue-Hant-HK`, Traditional Chinese `zh-TW`, English `en-US`) with a simple pulsing mic indicator — no popups, no overlay, no IME switching.
- **Google ML Kit Handwriting (`✎`)**: On the top bar by default, supporting offline Traditional/Simplified Chinese & English handwriting (downloads the ~20 MB model once on first use, zero API key required).
- **Emoji Keyboard (`😊`)**: Built-in categorized emoji picker (`🕒` Recent, `😀` Smileys, `👍` Gestures, `🍜` Food, `✈️` Travel, `✨` Symbols) right on the top bar with a fast backspace key.
- **Clipboard History & Inline Autofill**:
  - 2-column clipboard panel with pin/unpin, delete, and clear unpinned.
  - Android 11+ Inline Autofill chips (`Bitwarden`, Google Password Manager, OTP) directly in the top bar.
  - With history enabled, marked passwords and recognized codes appear as ten asterisks. The quick shortcut lasts up to 60 seconds. You can paste again from the clipboard panel while the same clip remains on Android’s clipboard. Replacing or clearing it removes the masked entry. The keyboard keeps only temporary metadata and asks the destination app to paste.
- **Gboard-Style UX & Speed**:
  - Material You Light/Dark themes, edge-to-edge zero-dead-zone `<inset>` hitboxes, Row 2 `A`/`L` stagger hit absorption, configurable **鍵盤高度** (`緊湊` / `標準` / `較高` / `超高`).
  - Dedicated `1–0` top number row, long-press symbols on all `A–Z` keys (`Z` keeps `*` wildcard), and optional **簡約鍵盤版面** mode.
  - Zero-IPC in-layout key preview bubble, in-place Shift/Caps Lock updates, 4 MB SQLite RAM cache.

## Pluggable Recommendation Algorithm
Candidate ranking and merging live in a standalone, zero-Android-dependency Kotlin file so it is easy to iterate on or refine with an LLM:
- `app/src/main/java/com/cangjievoice/ime/engine/RecommendationStrategy.kt`

## Offline predictions

Try 我 → 想 → 問 → 下 → 你 or 食 → 咗 → 飯 → 未. No Google service or API key is used for prediction. Standard voice input still depends on the Android speech provider. If the provider rejects language switching or advanced recognition options, the keyboard retries once using the selected language.

The Chinese portion of the bundled index contains 111,468 lookup keys with 213,832 stored continuations, including separate Traditional readings when normalization merges different words (such as 髮 and 發). Only the highest-ranked choices for each prefix are kept. These counts represent context and continuation pairs, not unique dictionary words. The index combines:

- [Rime Cantonese frequency data](https://github.com/rime/rime-cantonese/blob/main/README-en.md) by CanCLID and [Hong Kong Cantonese Corpus](https://github.com/fcbond/hkcancor) transcripts by Luke Kang Kwong and contributors. Both are CC BY 4.0. [Attribution and modifications](app/src/main/assets/prediction_sources.txt) are also packaged in the APK.
- The existing English-to-Chinese dictionary and [ordered conversational suggestions](scripts/common_predictions.txt).

English adds 13,177 lookup keys and 26,586 stored continuations from [Tatoeba’s CC0 English export](https://tatoeba.org/en/downloads) and [chat phrases](scripts/english_chat.txt). The checked-in [counts](scripts/english_counts.tsv) are generated by [english_counts.py](scripts/english_counts.py). Only recurring transitions are used from the corpus.

To refresh only this index, run `python scripts/build_predictions.py`. It downloads checksum-pinned inputs into `scripts/raw/` on the first run. Keep the database version in the script and AndroidSqliteDataSource in sync and increment both for subsequent asset releases so existing installations refresh their copies.

## Rebuild Dictionary Asset
```powershell
python scripts/build_ime_db.py
```
Generates `app/src/main/assets/ime_dict.db` (`cangjie3`, `cangjie5`, `quick`, `english`, `en_zh`, `trad_simp`, `predictions`, `db_meta`).

## Build, Test & Install
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\hiuti\AppData\Local\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
