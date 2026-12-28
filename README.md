# Android Cangjie Voice Keyboard

A fast, Gboard-inspired Android IME (`com.cangjievoice.ime`) combining **Cangjie 3 / Cangjie 5 / Quick (速成)**, **inline English prediction + `英→中` Cangjie hints**, **Traditional ↔ Simplified Chinese** and **Bitwarden / inline autofill support**. Standard and Online also include **inline voice typing**, **Google ML Kit handwriting** and **encrypted text and picture clipboard history**.

Open **開始使用** to enable and select the keyboard. In **試打區**, try `onf` in Cangjie or `of` in Quick, select `你` and tap `好`.

## Getting started (使用指南)

On the first app launch, including after updating from an older version without a guide, follow the walkthrough or tap **略過**. If this keyboard is already active, the guide starts with typing. Tap **指南** at the top of Settings to replay it.

To learn how to move tools, tap the nine squares in the top left of the keyboard and select **工具列教學**. You can also open **版面與按鍵 → 看示範與練習** in Settings. Tap **看示範** to watch. In the practice area, hold **匯率換算** until it lifts, drag it to **工具列** and release. Practice leaves the actual keyboard unchanged.

To set your real toolbar without dragging, tap **勾選工具**, choose up to five tools and tap **套用**. Uncheck a tool to move it back to the toolbox. If **簡約版面** is on, turn it off to display the toolbar.

## Sharing the full-feature Online keyboard

The **release** build installs as **倉頡語音鍵盤 Online** (`com.cangjievoice.ime.online`). It includes voice typing, handwriting and encrypted clipboard history. It has a separate app ID, settings and data from the local versions. It can be installed alongside them. Select the keyboard marked **Online** after installation.

1. In Android Studio, choose **Build → Generate Signed Bundle / APK → APK**. Select your private release keystore and the **release** variant. Alternatively, `gradlew.bat assembleRelease` creates an unsigned APK that you can sign outside the project with Android's `apksigner`.
2. Verify the signed APK with `apksigner verify --verbose --print-certs`. Confirm the certificate fingerprint matches your release key. Keep a secure backup of your keystore, its alias and its password. Share only the signed APK.
3. For updates, keep the same application ID and signing key. Increase `versionCode` before issuing a new version. See the [Android signing guide](https://developer.android.com/studio/publish/app-signing).

## Privacy and Bitwarden

- Run `gradlew.bat assembleStandard` for all features or `gradlew.bat assembleOffline` for the offline option. Both have debugging disabled and use the development signing key for local updates. The offline build removes internet, network-state and microphone permissions. It disables voice, handwriting, clipboard history and emoji history updates, while retaining dictionary predictions and Android inline Autofill. It shares the standard app ID. For distribution use the separately signed Online build above.
- In Android password and PIN fields, keys commit directly. The keyboard skips predictions, key previews, voice, handwriting and cursor reads. It requests secure display for its own window in password and private fields, throughout the offline build, and while showing clipboard history, quick paste, personal suggestions or Autofill. Private fields also skip voice, handwriting, English correction and surrounding text prediction. Local Cangjie conversion remains available in non-password fields. The receiving app controls its own screen and field classification.
- Android 11+ can display [Bitwarden Autofill](https://bitwarden.com/help/auto-fill-android/) in all builds. Prefer Autofill. The keyboard discards old suggestion views when changing editors. A restart can retain them only for a matching app, identifiable field, input type and privacy level. The paste shortcut in password fields asks the destination editor to paste and depends on that editor supporting Paste.
- Voice typing uses Android’s speech provider, which may process audio over the network. Handwriting downloads a recognition model on first use. While strokes are waiting for recognition, Enter cannot submit the editor. In 查碼 mode the handwriting keys only affect the lookup. Backspace during a voice preview cancels dictation and removes that preview.
- While Android’s lock screen is showing, the keyboard suppresses clipboard tools, saved suggestions, inline Autofill, voice and handwriting. Turning the screen off ends the current keyboard session.

### Smart input (智能輸入)

These three controls are available in every build.

- **廣東話與中英混合聯想** is on by default. Try **我聽日 → 返工**, **幫我 → check → 下**, or **我想 → book → 位**. A selection from the Chinese 聯想 strip inserts only the suggestion, including any spaces inside an expression like “follow up”. Turn off English suggestions under **語言與輸入** to keep the Cantonese phrases without English suggestions. Turn off the Hong Kong switch for the original dictionary order.
- **智能標點** is on by default. On the alphabet keyboard the six punctuation pairs **，。！？；：** and **,.!?;:** follow the nearest Chinese or Latin text on the current line. The keyboard checks up to 48 preceding UTF-16 units when you press the key. Numbers and recognized addresses use ASCII punctuation. Long-press comma or period to pick a literal symbol. The symbols page, calculator and voice punctuation have separate rules.
- **按選字習慣排序** is off by default. Turn it on to promote frequently tapped candidates after two selections. Ranking preserves the first Chinese conversion used by Space, the original English spelling and the order of equally scored choices. It only learns from successful taps on eligible dictionary suggestions. Personal shortcuts, handwriting, automatic commits and Space do not add counts.

Learning keeps up to 512 opaque option identifiers and counts in a separate encrypted app-private file excluded from backup. It never saves typed sentences, keystrokes, surrounding text or contact entries. Next-word counts use the original dictionary choices to distinguish suggestion groups. Turning learning off pauses both ranking and updates. Use **清除選字記錄** to erase the counts. This keeps personal suggestions and clipboard history intact. If the encrypted data is unavailable, the keyboard falls back to dictionary order.

Contextual smart input skips passwords, private fields, fields that disable suggestions, numeric fields, and dedicated name, postal address, email and URL inputs. Field identification depends on the receiving app.

**Gemini 聯想字**. In the Android Gemini prompt, try 速成 `HI` (竹戈) or 倉頡 `HQI` (竹手戈), then select **我 → 哋 → 一齊**. When Gemini or its Google app host marks a normal multiline **完成** field with `NO_SUGGESTIONS`, the keyboard can still offer Chinese continuations from the bundled dictionary. It uses at most four Chinese characters from the current sequence of candidate choices in memory. This lookup never reads the prompt, uses saved suggestions, updates learning or sends text over the network. Moving the caret, starting a new code, dismissing the strip or leaving the field clears the sequence. The exception stays off in private, password and locked fields.

### Personal suggestions (個人建議)

In any build, open **個人建議** below the typing test. Enter an email address and tap **儲存**. Type two or more starting characters (for example **al** for **alex@example.com**) and tap the full address to replace just the typed prefix, with no added space. Matching ignores case. In Cangjie and Quick, the first Chinese candidate keeps its position and Space retains its usual behavior. English email fields have a dedicated **@** key.

To save a phrase, add an English shortcut such as **omw** for **On my way**. Shortcuts can also point to email addresses. The keyboard offers up to five matching entries. Dedicated email fields only show addresses. Tap an entry in settings to edit or delete it. The limit is 100 entries.

Only entries that you explicitly save are used. They are encrypted locally using a separate Android Keystore key. The app does not import contacts or save typed addresses automatically. Personal suggestions stay off in password, private, URL, numeric and no-suggestion fields. Suggestions can be visible to others looking at the screen in ordinary fields, so keep passwords and verification codes in your password manager.

### Emoji picker

Open **工具箱 → 表情符號**. Choose from nine categories, including animals, objects and flags. A dot on an emoji means you can long-press it for skin tones, including two-person combinations. The picker covers 1,923 base emoji and 2,040 skin-tone variants from [Unicode Emoji 18](https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt). It uses the phone’s emoji font when available. For missing designs the picker uses a bundled [Noto Color Emoji](https://github.com/googlefonts/noto-emoji/tree/3f09871afd5de7289104b2feb6192f5c196af32a/2D/fonts) preview. Tapping always inserts the original Unicode sequence. The receiving app needs its own support for newer emoji.

- Tap **搜尋表情符號** and type a word such as **cat** or **hong kong**. The language button switches to your Chinese layout (倉3, 倉5 or 速成). Select a character to search for **心**, **香港**, **飲茶** or **唔該**. Search uses the bundled dictionary and emoji catalogue. Search words stay in memory while the panel is open and are never inserted into the chat.
- The clock shows recent picks and the star shows repeat favourites. Standard and Online store counts for the last 64 distinct choices on the device. Open either tab and tap the bin to clear both lists. Private fields and Offline hide these tabs and skip history updates.
- Emoji sequences and names come from Unicode and CLDR 49. The [sources](app/src/main/assets/emoji/sources.txt) and [licence](app/src/main/assets/emoji/LICENSE.txt) ship with the app. To regenerate the data, run `python tools/generate_emoji.py` using Python 3.10+ with internet access. The installed picker needs no network connection. After updating the catalogue or font, run `python tools/generate_emoji_fallback.py` to verify coverage and regenerate the preview table. The [font notice](app/src/main/assets/emoji/NOTO.txt) and [SIL Open Font License](app/src/main/assets/emoji/OFL.txt) are included in every APK.

### Spoken punctuation (Standard and Online)

Under **語音、手寫與剪貼簿 → 口述標點符號**, Chinese dictation converts spoken commands in the live preview and final text by default. For example, say **你好逗號香港句號** to enter **你好，香港。** It accepts Traditional and Simplified spellings, including 句號、逗號、問號、感嘆號、頓號、冒號、分號、省略號、破折號、換行 and 另起一段. Turn the switch off to dictate the command names literally.

The conversion works locally on the text returned by Android’s speech provider. It does not record additional audio or scan anything already typed. Your speech provider may process audio online. English dictation and ordinary keyboard input are unchanged.

### Clipboard history (Standard and Online)

**語音、手寫與剪貼簿 → 剪貼簿記錄與快速貼上** is on by default. While the keyboard is active in an ordinary field, it can save the current clipboard item even if the panel is closed. Turning the setting off stops new captures. The timer continues to apply to existing entries. History and quick previews stay hidden in password fields, fields with no input type and fields that request no personalized learning.

- **Automatic cleanup**. In the same card, **未釘選記錄的保留時間** defaults to **1 hour**. Choose 15 minutes, 30 minutes, 1 hour, 6 hours, 24 hours or Never. The timer starts at the original copy time for text and pictures, including entries from earlier versions. Shortening it removes entries already past that age. Pinned items stay until deleted or unpinned. Expired items cannot be pasted from history even if Android defers background deletion. This leaves Android’s system clipboard and the original images alone. On Android 7, timed history only imports copies the active keyboard observes because the system lacks copy timestamps.
- **Local storage**. Text, pictures and thumbnails are encrypted on the device with AES-GCM and Android Keystore keys. On upgrade, the first successful history load verifies the encrypted copy of older plaintext entries before removing the old preference. Encryption covers the keyboard’s stored history. Android’s clipboard and copies in receiving apps are separate.
- **Masked paste**. Clips marked sensitive, standalone 4–8 digit codes, recognized verification messages and text over 2,000 UTF-16 code units skip history. The keyboard shows `**********` and asks the destination app to paste. The quick shortcut lasts up to 60 seconds. The masked panel entry remains available while the same clip is on Android’s clipboard and its timer has not expired. Apps can omit sensitive flags, so an unmarked password may be saved.
- **Manage history**. Pin, unpin or delete individual items in the two-column panel. Tap **清除未釘選** to remove all unpinned text and pictures. History keeps up to 20 unpinned text clips, six unpinned pictures and six pinned pictures. On Android 8+ the timestamp of a deleted current text clip prevents the keyboard from immediately saving it again after a restart. Deleting an item here leaves the system clipboard unchanged.
- **Paste a picture**. Copy one readable PNG, JPEG, WebP or GIF at a time (up to 8 MiB, 24 megapixels and 12,000 pixels per side). On recent Android versions, the picture shortcut opens **剪貼簿** without showing a preview on the typing bar. You can also open it from the tools menu. Tap the thumbnail to insert it into a compatible editor on Android 7.1+. If direct insertion is unsupported, tap the clipboard icon below the picture to copy it back to Android’s clipboard and try the app’s Paste command.

## Toolbox (工具箱)

Open the nine-dot menu above the keyboard. Hold and drag a tool to pin it to the toolbar or change its order. In **全部工具**, hold a tile to make it the Chinese layout’s shortcut. Hold the shortcut and choose **全部工具** to reset it. The four new tools also work without a network connection.

- **匯率換算 ($)** opens with 1 USD in HKD. Tap either currency to search or change it. Tap the arrows to reverse the pair. **插入** includes the currency symbol or code and **只插數字** inserts only the converted number.
- **常用短語** offers 16 Cantonese replies. In an ordinary text field, **我的短語** opens saved text shortcuts from **個人建議**. Email addresses are excluded. The keyboard requests screenshot protection while showing personal phrases.
- **常用符號** has 56 symbols. Hold a symbol in an ordinary text field to pin or unpin it. Up to 12 pins appear first. You can insert several symbols without leaving the panel.
- **日期時間** provides 10 date and time formats. Each tap uses the device’s current time and time zone, even if the panel was already open.

### Currency search and calculations

Tap the search box and enter a currency code, country or currency name, such as `TRY`, `India` or `lira`. Switch to 倉3, 倉5 or 速成 for Chinese names such as `港元`. Tap a result to keep your calculation and change the currency. The picker supports 30 currencies including the euro.

USD, HKD, CNY, JPY, EUR, GBP, AUD, CAD, SGD, KRW, THB, NZD, TRY, CHF, MYR, PHP, CZK, DKK, HUF, PLN, RON, SEK, ISK, NOK, BRL, IDR, ILS, INR, MXN and ZAR.

Use **+ − × ÷** to calculate in the source currency. For example, `100 + 25 × 2` converts 150. The converted total updates as you type. Tap **=** to show the source total and continue calculating, or start a new amount with a digit. Hold **0** to enter two zeros. Incomplete expressions and errors disable both insert buttons. The converter discards searches and amounts when closed and never reads the amount from the editor or clipboard.

### Exchange rates

The [European Central Bank publishes daily reference rates](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html) for information. Bank and card prices may differ. Check the date displayed above the pad. The packaged rates are dated **24 December 2026**. Cross rates use the euro as the common base and round once for the destination currency.

In Standard and Online, tap **更新** from an ordinary text field to request the [public ECB daily rate file](https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml) over HTTPS. The request is identical for every conversion and includes no search, amount, chosen pair or editor contents. As with any direct connection the server receives the client IP address. There are no automatic requests. The keyboard caches a complete validated rate table and keeps the previous table if refresh fails. When upgrading from a 16-currency version, the bundled table replaces the incomplete snapshot until you refresh. Offline builds use local rates without a refresh button.

## Features
- **Keyboard appearance**. Under **鍵盤外觀**, choose 跟隨系統 (default), 淺色 or 深色. Under **按鍵風格**, preview Classic (經典), Jade (翡翠圓角), Sakura (櫻花描邊) or Amber (琥珀極簡). The settings screen follows the system theme.
  - **鍵盤字體** defaults to [Huninn (粉圓)](app/src/main/res/font/huninn.ttf). Select 系統字體 to use the system font. The sample text and key previews update immediately. All builds include Huninn and its [SIL Open Font License 1.1](app/src/main/assets/huninn_ofl.txt).
- **Input Modes**: Cangjie 3 (`倉頡三代`), Cangjie 5 (`倉頡五代`), Quick (`速成`), and dedicated English (`EN`).
  - Choose modes and see their switching order in **語言與輸入 → 使用中的鍵盤**.
  - **智能輸入 → 倉頡容錯** is off by default. Enable it to see up to four suggestions for a single wrong letter in a 3–5 key Cangjie 3 or 5 code. For example, type `ONR` and tap **你** with the hint **≈人弓火** (`ONF`). Exact matches stay first. Space and punctuation keep their usual behaviour. Only a tap accepts a correction. Wildcards, Quick, English and private fields skip this feature. Matching uses the local dictionary and stores no typo history.
  - **Spacebar gestures**. Tap for a space or to confirm a candidate. Swipe left or right immediately to cycle input modes. Hold still for 0.35 seconds until **游標移動** appears, then drag horizontally to move the cursor. Keep sliding past the edge of the key or reverse direction. Release to stop. Holding and releasing without dragging opens Android’s keyboard picker.
  - **Cursor sensitivity**. Choose slow, normal (default), or fast in **空白鍵游標靈敏度**. The first movement keeps the unfinished text visible and dismisses suggestions. The keyboard sends left/right arrow events to the editor, so cursor movement follows the app’s support for arrow keys. No extra permissions are required.
- The lower-left key on Chinese layouts opens **全部工具**. Hold it and choose a shortcut, or hold a tool in the grid to assign it. Restore the original **中/英切換** or reset to **全部工具** at any time in **版面與按鍵 → 自訂功能鍵**. Assignments are separate from toolbar pins. English Shift and spacebar gestures stay the same.
  - The grid follows the same privacy rules as the toolbar. When voice or handwriting is unavailable, the saved shortcut temporarily opens the available tools. If clipboard history is unavailable, the clipboard action is labeled **直接貼上** and asks the app to paste.
- **Offline Chinese next-word suggestions (聯想)**. In Cangjie 3, Cangjie 5 or Quick, select `你` and tap `好`, then `嗎`. Tap × to dismiss, keep typing a new code, or press space to insert a space. The base dictionary uses up to four preceding characters. With mixed suggestions enabled the strip can inspect up to 16 UTF-16 units to recognize an English phrase following Chinese. Swipe horizontally for up to 12 choices. It prefers longer matches and combines conversational phrases, spoken Cantonese transitions and dictionary completions. It respects Simplified output. Surrounding text predictions stay off in passwords and fields that disable suggestions. See **Gemini 聯想字** above for the limited dictionary mode. No typing history is saved by the predictor.
- **English spelling and next words**. In English mode, tap a ✓ suggestion to replace a typo such as `simlar` with `similar`. Space preserves the spelling you typed. After a space or word selection, tap a follow-up word such as `good → morning`. Up to three preceding words within 48 characters inform ranking. Context is temporary and never added to the dictionary. Follow-up predictions skip private, no-suggestions, email and URL fields.
- **Inline English Prediction & `英→中` Hints**: Type English words right inside Cangjie/Quick mode with frequency-ranked suggestions and Traditional/Simplified Chinese equivalents showing Cangjie radical hints.
- **Traditional ↔ Simplified (`繁 / 簡`)**: 1-tap top-bar toggle backed by an offline CC-CEDICT `trad_simp` table (`3,496` mappings).
- **Inline Voice Typing**: Direct live dictation into the active text field (Cantonese `yue-Hant-HK`, Traditional Chinese `zh-TW`, English `en-US`) with a simple pulsing mic indicator — no popups, no overlay, no IME switching.
- **Google ML Kit Handwriting (`✎`)**: Available from the tools menu and pinnable on the top bar, supporting offline Traditional/Simplified Chinese & English handwriting (downloads the ~20 MB model once on first use, zero API key required).
- **Emoji Keyboard (`😊`)**: Built-in categorized emoji picker (`🕒` Recent, `😀` Smileys, `👍` Gestures, `🍜` Food, `✈️` Travel, `✨` Symbols) right on the top bar with a fast backspace key.
- **Inline Autofill**. Android 11+ can show Autofill chips (`Bitwarden`, Google Password Manager, OTP) directly in the top bar.
- **Gboard-Style UX & Speed**:
  - Material You Light/Dark themes, edge-to-edge zero-dead-zone `<inset>` hitboxes, Row 2 `A`/`L` stagger hit absorption, configurable **鍵盤高度** (`緊湊` / `標準` / `較高` / `超高`).
  - Optional `1–0` top number row, long-press symbols on all `A–Z` keys (`Z` keeps `*` wildcard), and optional **簡約版面** mode.
  - Zero-IPC in-layout key preview bubble, in-place Shift/Caps Lock updates, 4 MB SQLite RAM cache.

## Pluggable Recommendation Algorithm
The baseline dictionary order comes from [RecommendationStrategy](app/src/main/java/com/cangjievoice/ime/engine/RecommendationStrategy.kt). The [Hong Kong phrase list](app/src/main/java/com/cangjievoice/ime/engine/HongKongPredictions.kt) adds 276 triggers with 1,123 ordered continuations. [AdaptiveRanking](app/src/main/java/com/cangjievoice/ime/learning/AdaptiveRanking.kt) runs separately, after dictionary selection and before personal shortcuts are displayed.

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
.\gradlew.bat testDebugUnitTest testStandardUnitTest testOfflineUnitTest assembleStandard assembleOffline
adb install -r app\build\outputs\apk\standard\app-standard.apk
```
