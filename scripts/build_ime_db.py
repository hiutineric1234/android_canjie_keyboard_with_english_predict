"""
Build the compact offline SQLite dictionary asset for CangjieVoiceKeyboard:
  app/src/main/assets/ime_dict.db

Reuses local open-source raw tables if present at:
  C:/Users/hiuti/.gemini/antigravity/scratch/cangjie_with_eng_predict/floating-bar/data/raw/
Otherwise downloads them into scripts/raw/.

Tables:
  - db_meta(key, value)
  - predictions(prefix, choices)
  - cangjie3(code, ch, score, is_primary, ord)
  - cangjie5(code, ch, score, is_primary, ord)
  - quick(code, ch, score, ord)                [derived from cangjie3: first+last]
  - english(key, word, freq)                   [frequency-ranked English words + contractions]
  - en_zh(term, trad, cj3_radicals, cj5_radicals, score)
"""

import gzip
import math
import os
import re
import sqlite3
import time
import urllib.request

from build_predictions import build_predictions

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
PROJECT_DIR = os.path.dirname(SCRIPT_DIR)
RAW_DIR = os.path.join(SCRIPT_DIR, "raw")
LOCAL_REUSE_DIR = os.path.join(
    os.path.dirname(PROJECT_DIR),
    "cangjie_with_eng_predict",
    "floating-bar",
    "data",
    "raw",
)
OUTPUT_DB = os.path.join(PROJECT_DIR, "app", "src", "main", "assets", "ime_dict.db")

RAW_SOURCES = {
    "cj3_fcitx.txt": "https://raw.githubusercontent.com/fcitx/fcitx-table-extra/master/tables/cangjie3.txt",
    "cj5_fcitx.txt": "https://raw.githubusercontent.com/fcitx/fcitx-table-extra/master/tables/cangjie5.txt",
    "essay.txt": "https://raw.githubusercontent.com/rime/rime-essay/master/essay.txt",
    "cedict_ts.u8.gz": "https://www.mdbg.net/chinese/export/cedict/cedict_1_0_ts_utf-8_mdbg.txt.gz",
}

ENGLISH_FREQ_URLS = [
    ("en_50k", "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/en/en_50k.txt"),
    ("google_10k", "https://raw.githubusercontent.com/first20hours/google-10000-english/master/google-10000-english-usa-no-swears.txt"),
]

CANGJIE_KEY_MAP = {
    "a": "日", "b": "月", "c": "金", "d": "木", "e": "水", "f": "火", "g": "土",
    "h": "竹", "i": "戈", "j": "十", "k": "大", "l": "中", "m": "一", "n": "弓",
    "o": "人", "p": "心", "q": "手", "r": "口", "s": "尸", "t": "廿", "u": "山",
    "v": "女", "w": "田", "x": "難", "y": "卜", "z": "重",
}

CURATED_ENGLISH_WORDS = [
    # Contractions & mobile typing essentials (key, display_word, freq)
    ("dont", "don't", 950000),
    ("cant", "can't", 920000),
    ("wont", "won't", 860000),
    ("im", "I'm", 980000),
    ("i", "I", 1200000),
    ("youre", "you're", 870000),
    ("its", "it's", 890000),
    ("its", "its", 820000),
    ("thats", "that's", 880000),
    ("were", "we're", 780000),
    ("were", "were", 840000),
    ("didnt", "didn't", 860000),
    ("doesnt", "doesn't", 850000),
    ("isnt", "isn't", 830000),
    ("arent", "aren't", 790000),
    ("wasnt", "wasn't", 760000),
    ("werent", "weren't", 720000),
    ("havent", "haven't", 750000),
    ("hasnt", "hasn't", 730000),
    ("hadnt", "hadn't", 700000),
    ("couldnt", "couldn't", 740000),
    ("wouldnt", "wouldn't", 750000),
    ("shouldnt", "shouldn't", 720000),
    ("ive", "I've", 810000),
    ("ill", "I'll", 830000),
    ("id", "I'd", 790000),
    ("youll", "you'll", 740000),
    ("youve", "you've", 730000),
    ("theyll", "they'll", 690000),
    ("theyre", "they're", 770000),
    ("hes", "he's", 780000),
    ("shes", "she's", 770000),
    ("whats", "what's", 790000),
    ("wheres", "where's", 710000),
    ("heres", "here's", 720000),
    ("theres", "there's", 730000),
    ("lets", "let's", 760000),
    ("ok", "OK", 700000),
    ("ok", "ok", 750000),
    ("okay", "okay", 720000),
    ("wifi", "Wi-Fi", 420000),
    ("android", "Android", 400000),
    ("cangjie", "Cangjie", 350000),
    ("cantonese", "Cantonese", 360000),
    ("mandarin", "Mandarin", 330000),
    ("hongkong", "Hong Kong", 320000),
    ("taiwan", "Taiwan", 320000),
    ("hello", "hello", 900000),
    ("help", "help", 880000),
    ("thanks", "thanks", 890000),
    ("thank", "thank", 850000),
    ("please", "please", 870000),
    ("sorry", "sorry", 860000),
    ("tomorrow", "tomorrow", 810000),
    ("today", "today", 850000),
    ("yesterday", "yesterday", 740000),
    ("meeting", "meeting", 780000),
    ("apple", "apple", 760000),
    ("computer", "computer", 750000),
    ("keyboard", "keyboard", 700000),
    ("phone", "phone", 840000),
    ("message", "message", 770000),
    ("email", "email", 740000),
    ("google", "Google", 680000),
    ("youtube", "YouTube", 620000),
    ("whatsapp", "WhatsApp", 580000),
    ("instagram", "Instagram", 520000),
    ("the", "the", 2000000),
    ("happy", "happy", 820000),
    ("morning", "morning", 780000),
    ("night", "night", 800000),
    ("water", "water", 790000),
    ("coffee", "coffee", 740000),
]

CURATED_EN_ZH = [
    ("hello", "你好"),
    ("hi", "你好"),
    ("hey", "嗨"),
    ("thanks", "多謝"),
    ("thanks", "謝謝"),
    ("thank you", "多謝你"),
    ("thank you", "謝謝你"),
    ("thank", "謝謝"),
    ("sorry", "對不起"),
    ("sorry", "不好意思"),
    ("excuse me", "不好意思"),
    ("please", "請"),
    ("ok", "好"),
    ("okay", "好的"),
    ("yes", "是"),
    ("yes", "好"),
    ("no", "不"),
    ("no", "沒有"),
    ("good", "好"),
    ("bad", "不好"),
    ("bad", "壞"),
    ("morning", "早上"),
    ("good morning", "早晨"),
    ("good morning", "早安"),
    ("good night", "晚安"),
    ("night", "晚上"),
    ("afternoon", "下午"),
    ("bye", "拜拜"),
    ("goodbye", "再見"),
    ("happy", "開心"),
    ("happy", "快樂"),
    ("sad", "傷心"),
    ("sad", "難過"),
    ("angry", "生氣"),
    ("tired", "累"),
    ("hungry", "餓"),
    ("busy", "忙"),
    ("love", "愛"),
    ("like", "喜歡"),
    ("want", "想要"),
    ("need", "需要"),
    ("know", "知道"),
    ("think", "想"),
    ("understand", "明白"),
    ("help", "幫忙"),
    ("help", "幫助"),
    ("eat", "吃"),
    ("drink", "喝"),
    ("sleep", "睡覺"),
    ("go", "去"),
    ("come", "來"),
    ("see", "看"),
    ("look", "看"),
    ("listen", "聽"),
    ("say", "說"),
    ("speak", "說"),
    ("talk", "聊"),
    ("write", "寫"),
    ("read", "讀"),
    ("buy", "買"),
    ("sell", "賣"),
    ("play", "玩"),
    ("work", "工作"),
    ("study", "學習"),
    ("learn", "學習"),
    ("wait", "等"),
    ("find", "找"),
    ("give", "給"),
    ("take", "拿"),
    ("make", "做"),
    ("do", "做"),
    ("open", "打開"),
    ("close", "關閉"),
    ("start", "開始"),
    ("stop", "停止"),
    ("finish", "完成"),
    ("send", "發送"),
    ("call", "打電話"),
    ("meet", "見面"),
    ("meeting", "會議"),
    ("water", "水"),
    ("tea", "茶"),
    ("coffee", "咖啡"),
    ("milk", "牛奶"),
    ("food", "食物"),
    ("rice", "飯"),
    ("noodle", "麵"),
    ("bread", "麵包"),
    ("apple", "蘋果"),
    ("banana", "香蕉"),
    ("orange", "橙"),
    ("chicken", "雞"),
    ("beef", "牛肉"),
    ("pork", "豬肉"),
    ("fish", "魚"),
    ("egg", "蛋"),
    ("computer", "電腦"),
    ("phone", "手機"),
    ("phone", "電話"),
    ("keyboard", "鍵盤"),
    ("mouse", "滑鼠"),
    ("screen", "螢幕"),
    ("internet", "網絡"),
    ("wifi", "無線網絡"),
    ("email", "電郵"),
    ("message", "訊息"),
    ("file", "檔案"),
    ("folder", "資料夾"),
    ("app", "應用程式"),
    ("program", "程式"),
    ("code", "程式碼"),
    ("password", "密碼"),
    ("search", "搜尋"),
    ("download", "下載"),
    ("upload", "上傳"),
    ("save", "儲存"),
    ("delete", "刪除"),
    ("copy", "複製"),
    ("paste", "貼上"),
    ("translate", "翻譯"),
    ("voice", "語音"),
    ("word", "字"),
    ("words", "詞語"),
    ("sentence", "句子"),
    ("language", "語言"),
    ("english", "英文"),
    ("chinese", "中文"),
    ("cangjie", "倉頡"),
    ("cantonese", "廣東話"),
    ("mandarin", "普通話"),
    ("hong kong", "香港"),
    ("taiwan", "台灣"),
    ("china", "中國"),
    ("japan", "日本"),
    ("time", "時間"),
    ("today", "今天"),
    ("tomorrow", "明天"),
    ("yesterday", "昨天"),
    ("now", "現在"),
    ("later", "稍後"),
    ("day", "天"),
    ("week", "星期"),
    ("month", "月"),
    ("year", "年"),
    ("hour", "小時"),
    ("minute", "分鐘"),
    ("home", "家"),
    ("house", "房子"),
    ("room", "房間"),
    ("school", "學校"),
    ("office", "辦公室"),
    ("company", "公司"),
    ("shop", "商店"),
    ("restaurant", "餐廳"),
    ("hospital", "醫院"),
    ("station", "車站"),
    ("airport", "機場"),
    ("car", "車"),
    ("bus", "巴士"),
    ("train", "火車"),
    ("subway", "地鐵"),
    ("money", "錢"),
    ("price", "價錢"),
    ("free", "免費"),
    ("cheap", "便宜"),
    ("expensive", "貴"),
    ("person", "人"),
    ("people", "人們"),
    ("friend", "朋友"),
    ("family", "家人"),
    ("father", "爸爸"),
    ("mother", "媽媽"),
    ("teacher", "老師"),
    ("student", "學生"),
    ("doctor", "醫生"),
    ("boss", "老闆"),
    ("weather", "天氣"),
    ("rain", "下雨"),
    ("sun", "太陽"),
    ("hot", "熱"),
    ("cold", "冷"),
    ("big", "大"),
    ("small", "小"),
    ("new", "新"),
    ("old", "舊"),
    ("fast", "快"),
    ("slow", "慢"),
    ("easy", "容易"),
    ("hard", "困難"),
    ("important", "重要"),
    ("problem", "問題"),
    ("question", "問題"),
    ("answer", "答案"),
    ("idea", "想法"),
    ("project", "項目"),
    ("report", "報告"),
    ("book", "書"),
    ("music", "音樂"),
    ("movie", "電影"),
    ("game", "遊戲"),
    ("photo", "照片"),
    ("video", "影片"),
    ("news", "新聞"),
    ("health", "健康"),
    ("beautiful", "漂亮"),
    ("cute", "可愛"),
    ("funny", "有趣"),
    ("delicious", "好吃"),
    ("where", "哪裡"),
    ("when", "什麼時候"),
    ("what", "什麼"),
    ("who", "誰"),
    ("why", "為什麼"),
    ("how", "怎麼"),
    ("because", "因為"),
    ("but", "但是"),
    ("and", "和"),
    ("or", "或者"),
    ("very", "非常"),
    ("really", "真的"),
    ("maybe", "可能"),
    ("always", "總是"),
    ("never", "從不"),
    ("again", "再次"),
    ("already", "已經"),
    ("still", "仍然"),
    ("here", "這裡"),
    ("there", "那裡"),
    ("can", "可以"),
    ("could", "可以"),
    ("will", "會"),
    ("would", "會"),
    ("should", "應該"),
    ("must", "必須"),
    ("may", "可能"),
    ("might", "可能"),
    ("have", "有"),
    ("has", "有"),
    ("had", "有"),
    ("dont", "不要"),
    ("cant", "不能"),
    ("wont", "不會"),
    ("didnt", "沒有"),
    ("doesnt", "沒有"),
    ("isnt", "不是"),
    ("arent", "不是"),
    ("going", "去"),
    ("went", "去了"),
    ("done", "完成"),
    ("run", "跑"),
    ("running", "跑步"),
    ("get", "得到"),
    ("got", "拿到"),
    ("use", "使用"),
    ("try", "嘗試"),
    ("ask", "問"),
    ("tell", "告訴"),
    ("keep", "保持"),
    ("leave", "離開"),
    ("feel", "覺得"),
]

SKIP_PREFIXES = (
    "surname ", "variant of ", "old variant of ", "archaic variant of ",
    "japanese variant of ", "erhua variant of ", "see ", "also written ",
    "also pr. ", "abbr. for ", "abbr. to ", "used in ", "cl:",
    "classifier for ", "radical ", "kangxi radical ", "one of the ",
)

PENALTY_MARKERS = (
    "(archaic)", "(literary)", "(old)", "(dialect)", "(slang)", "(vulgar)",
    "(derog.)", "(jocular)", "(euphem.)", "(historical)", "(botany)",
    "(zoology)", "(chemistry)", "(medicine)", "(idiom)", "(proverb)", "(fig.)",
)

CJK_RE = re.compile(r"^[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]+$")
CJK_CHAR_RE = re.compile(r"[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]")
PAREN_RE = re.compile(r"\([^)]*\)")
BRACKET_RE = re.compile(r"\[[^\]]*\]")
WS_RE = re.compile(r"\s+")
EN_WORD_RE = re.compile(r"^[a-z']{1,24}$")
KEY_ONLY_RE = re.compile(r"[^a-z]")


def download_file(url, dest):
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    print(f"Downloading {os.path.basename(dest)} from {url} ...")
    req = urllib.request.Request(url, headers={"User-Agent": "CangjieVoiceKeyboard/1.0"})
    with urllib.request.urlopen(req, timeout=30) as resp, open(dest, "wb") as out:
        out.write(resp.read())
    print(f"  Saved {dest} ({os.path.getsize(dest):,} bytes)")


def resolve_raw_file(filename):
    local_path = os.path.join(LOCAL_REUSE_DIR, filename)
    if os.path.exists(local_path) and os.path.getsize(local_path) > 1024:
        print(f"Reusing local {filename}: {local_path}")
        return local_path
    dest = os.path.join(RAW_DIR, filename)
    if not os.path.exists(dest) or os.path.getsize(dest) <= 1024:
        download_file(RAW_SOURCES[filename], dest)
    return dest


def code_to_radicals(code):
    return "".join(CANGJIE_KEY_MAP.get(c, c) for c in code)


def load_essay_frequencies(path):
    freqs = {}
    with open(path, "r", encoding="utf-8") as f:
        for line in f:
            parts = line.rstrip("\r\n").split("\t")
            if len(parts) < 2:
                continue
            word = parts[0]
            try:
                freq = int(parts[1])
            except ValueError:
                continue
            if freq > freqs.get(word, -1):
                freqs[word] = freq
    return freqs


def parse_fcitx_cangjie(path, freqs):
    rows = []
    primary_map = {}
    seen_pair = set()
    in_data = False
    order = 0

    with open(path, "r", encoding="utf-8") as f:
        for raw_line in f:
            line = raw_line.strip()
            if not line:
                continue
            if line == "[数据]":
                in_data = True
                continue
            if not in_data or line.startswith("&"):
                continue
            parts = line.split(None, 1)
            if len(parts) != 2:
                continue
            code, ch = parts[0].lower(), parts[1].strip()
            if not code or len(ch) != 1 or not code.isalpha():
                continue
            pair = (code, ch)
            if pair in seen_pair:
                continue
            seen_pair.add(pair)

            is_primary = 0 if ch in primary_map else 1
            if is_primary:
                primary_map[ch] = code

            base_freq = freqs.get(ch, 0)
            cp = ord(ch)
            is_bmp_cjk = 0x4E00 <= cp <= 0x9FFF
            score = base_freq + (500 if is_bmp_cjk else 0) + (50 if is_primary else 0)
            order += 1
            rows.append((code, ch, score, is_primary, order))

    return rows, primary_map


def derive_quick_rows(cj3_rows):
    best = {}
    for code, ch, score, _is_primary, ord_idx in cj3_rows:
        qcode = code if len(code) <= 1 else (code[0] + code[-1])
        key = (qcode, ch)
        prev = best.get(key)
        if prev is None:
            best[key] = (score, ord_idx)
        else:
            best[key] = (max(prev[0], score), min(prev[1], ord_idx))
    return [(qcode, ch, score, ord_idx) for (qcode, ch), (score, ord_idx) in best.items()]


def word_to_radicals(word, primary_map, fallback_map=None):
    parts = []
    for ch in word:
        if CJK_CHAR_RE.match(ch):
            c = primary_map.get(ch)
            if not c and fallback_map:
                c = fallback_map.get(ch)
            parts.append(code_to_radicals(c) if c else "?")
    return " ".join(parts)


def clean_gloss_to_terms(raw_gloss):
    low_raw = raw_gloss.strip().lower()
    if not low_raw:
        return [], 0.0
    for p in SKIP_PREFIXES:
        if low_raw.startswith(p):
            return [], 0.0
    penalty = 0.0
    for m in PENALTY_MARKERS:
        if m in low_raw:
            penalty -= 2.5

    cleaned = BRACKET_RE.sub(" ", PAREN_RE.sub(" ", raw_gloss))
    terms = []
    for piece in re.split(r"[;,]", cleaned):
        t = WS_RE.sub(" ", piece).strip(" .!?:;'\"/-")
        if not t:
            continue
        t_low = t.lower()
        if not re.match(r"^[a-z][a-z '\-]{0,28}$", t_low):
            continue
        words = t_low.split()
        if len(words) > 2:
            continue
        if t_low in ("a", "an", "the", "to", "of", "in", "on", "at", "for", "by"):
            continue
        terms.append(t_low)
        if t_low.startswith("to ") and len(words) == 2 and len(words[1]) >= 2:
            terms.append(words[1])
        elif t_low.startswith(("a ", "an ", "the ")) and len(words) == 2 and len(words[1]) >= 2:
            terms.append(words[1])
    return terms, penalty


def parse_cedict(path, freqs, cj3_primary, cj5_primary, max_rows=35000):
    best = {}
    gloss_words = {}
    cedict_re = re.compile(r"^(\S+)\s+(\S+)\s+\[([^\]]+)\]\s+/(.+)/$")

    with gzip.open(path, "rt", encoding="utf-8") as f:
        for line in f:
            if not line or line.startswith("#"):
                continue
            m = cedict_re.match(line.strip())
            if not m:
                continue
            trad = m.group(1)
            if not (1 <= len(trad) <= 4) or not CJK_RE.match(trad):
                continue

            word_freq = freqs.get(trad, 0)
            if word_freq == 0 and len(trad) == 1:
                word_freq = 1
            elif word_freq == 0 and len(trad) > 1:
                word_freq = max(0, min(freqs.get(c, 0) for c in trad) // 200)

            freq_score = math.log10(word_freq + 10.0) * 2.2
            len_bonus = 1.6 if len(trad) <= 2 else (0.7 if len(trad) == 3 else 0.0)

            glosses = m.group(4).split("/")
            for idx, raw_gloss in enumerate(glosses):
                terms, penalty = clean_gloss_to_terms(raw_gloss)
                if not terms:
                    continue
                pos_bonus = max(0.0, 1.5 - idx * 0.35)
                for term in terms:
                    # Collect single words as offline English fallback vocabulary
                    if " " not in term and EN_WORD_RE.match(term):
                        gloss_words[term] = gloss_words.get(term, 0) + max(1, int(word_freq // 1000) + 1)

                    wc = len(term.split())
                    concise_bonus = 2.0 if wc == 1 else 0.8
                    score = freq_score + len_bonus + pos_bonus + concise_bonus + penalty
                    if score < 6.0:
                        continue
                    key = (term, trad)
                    if score > best.get(key, -999.0):
                        best[key] = score

    # Sort non-curated rows and trim to max_rows for compact APK size
    curated_keys = {(t.lower(), trad) for t, trad in CURATED_EN_ZH}
    non_curated = [
        (term, trad, score)
        for (term, trad), score in best.items()
        if (term, trad) not in curated_keys
    ]
    non_curated.sort(key=lambda x: x[2], reverse=True)
    non_curated = non_curated[:max_rows]

    combined = {}
    for term, trad, score in non_curated:
        combined[(term, trad)] = score
    for rank_idx, (term, trad) in enumerate(CURATED_EN_ZH):
        combined[(term.lower(), trad)] = 50.0 - rank_idx * 0.001

    rows = []
    for (term, trad), score in combined.items():
        cj3_rad = word_to_radicals(trad, cj3_primary, cj5_primary)
        cj5_rad = word_to_radicals(trad, cj5_primary, cj3_primary)
        rows.append((term, trad, cj3_rad, cj5_rad, round(score, 3)))

    return rows, gloss_words


def load_english_dictionary(gloss_words):
    en_dest = os.path.join(RAW_DIR, "en_freq.txt")
    best = {}  # (key, word) -> freq

    loaded_source = None
    if os.path.exists(en_dest) and os.path.getsize(en_dest) > 10000:
        loaded_source = "cached"
    else:
        for tag, url in ENGLISH_FREQ_URLS:
            try:
                download_file(url, en_dest)
                loaded_source = tag
                break
            except Exception as exc:
                print(f"  Could not download {tag}: {exc}")

    if os.path.exists(en_dest) and os.path.getsize(en_dest) > 1000:
        print(f"Parsing English frequency list ({loaded_source})...")
        with open(en_dest, "r", encoding="utf-8", errors="ignore") as f:
            count = 0
            for line_idx, raw in enumerate(f):
                line = raw.strip()
                if not line:
                    continue
                parts = line.split()
                word = parts[0].lower()
                if not EN_WORD_RE.match(word):
                    continue
                # Skip leading/trailing apostrophe artifacts
                if word.startswith("'") or word.endswith("'"):
                    continue
                # Keep single-letter words only for 'i' and 'a'
                if len(word) == 1 and word not in ("i", "a"):
                    continue
                key = KEY_ONLY_RE.sub("", word)
                if not key:
                    continue
                if len(parts) >= 2 and parts[1].isdigit():
                    freq = int(parts[1])
                else:
                    freq = max(1, 500000 - line_idx * 40)
                pair = (key, word)
                if freq > best.get(pair, -1):
                    best[pair] = freq
                count += 1
                if count >= 30000:
                    break
        print(f"  Loaded {len(best):,} English words from frequency list.")
    else:
        print("Using offline CC-CEDICT gloss words fallback for English dictionary...")
        for word, freq in sorted(gloss_words.items(), key=lambda x: x[1], reverse=True)[:15000]:
            key = KEY_ONLY_RE.sub("", word)
            if key and (len(key) > 1 or key in ("i", "a")):
                best[(key, word)] = max(best.get((key, word), 0), freq)

    # Inject curated English words & contractions with high priority
    for key, word, freq in CURATED_ENGLISH_WORDS:
        pair = (key.lower(), word)
        if freq > best.get(pair, -1):
            best[pair] = freq

    return [(key, word, freq) for (key, word), freq in best.items()]


def extract_trad_simp_rows(path):
    """Build single-char Traditional -> Simplified mapping from CC-CEDICT."""
    single_counts = {}
    multi_counts = {}
    cedict_re = re.compile(r"^(\S+)\s+(\S+)\s+\[")

    with gzip.open(path, "rt", encoding="utf-8") as f:
        for line in f:
            if not line or line.startswith("#"):
                continue
            m = cedict_re.match(line.strip())
            if not m:
                continue
            t, s = m.group(1), m.group(2)
            if t == s or len(t) != len(s):
                continue
            if len(t) == 1:
                if CJK_CHAR_RE.match(t) and CJK_CHAR_RE.match(s):
                    d = single_counts.setdefault(t, {})
                    d[s] = d.get(s, 0) + 1
            else:
                for tc, sc in zip(t, s):
                    if tc != sc and CJK_CHAR_RE.match(tc) and CJK_CHAR_RE.match(sc):
                        d = multi_counts.setdefault(tc, {})
                        d[sc] = d.get(sc, 0) + 1

    mapping = {}
    for tc, counts in single_counts.items():
        mapping[tc] = max(counts.items(), key=lambda kv: kv[1])[0]
    for tc, counts in multi_counts.items():
        if tc not in mapping:
            mapping[tc] = max(counts.items(), key=lambda kv: kv[1])[0]

    # High-frequency everyday Traditional -> Simplified overrides
    overrides = {
        "麼": "么",
        "為": "为",
        "於": "于",
        "與": "与",
        "裏": "里",
        "裡": "里",
        "臺": "台",
        "發": "发",
        "後": "后",
        "麵": "面",
        "體": "体",
        "繁": "繁",
        "簡": "简",
    }
    for k, v in overrides.items():
        if k != v:
            mapping[k] = v

    return sorted(mapping.items())


def build():
    t0 = time.time()
    cj3_path = resolve_raw_file("cj3_fcitx.txt")
    cj5_path = resolve_raw_file("cj5_fcitx.txt")
    essay_path = resolve_raw_file("essay.txt")
    cedict_path = resolve_raw_file("cedict_ts.u8.gz")

    print("Loading Traditional Chinese frequencies...")
    freqs = load_essay_frequencies(essay_path)
    print(f"  Loaded {len(freqs):,} frequency entries.")

    print("Parsing Cangjie 3 & Cangjie 5 tables...")
    cj3_rows, cj3_primary = parse_fcitx_cangjie(cj3_path, freqs)
    cj5_rows, cj5_primary = parse_fcitx_cangjie(cj5_path, freqs)
    quick_rows = derive_quick_rows(cj3_rows)
    print(f"  CJ3: {len(cj3_rows):,} | CJ5: {len(cj5_rows):,} | Quick: {len(quick_rows):,}")

    print("Parsing CC-CEDICT (en_zh, compact top 35,000 + curated)...")
    en_zh_rows, gloss_words = parse_cedict(cedict_path, freqs, cj3_primary, cj5_primary, max_rows=35000)
    print(f"  en_zh: {len(en_zh_rows):,} rows")

    print("Extracting Traditional -> Simplified char table from CC-CEDICT...")
    trad_simp_rows = extract_trad_simp_rows(cedict_path)
    print(f"  trad_simp: {len(trad_simp_rows):,} rows")

    en_rows = load_english_dictionary(gloss_words)
    print(f"  english: {len(en_rows):,} rows")

    os.makedirs(os.path.dirname(OUTPUT_DB), exist_ok=True)
    tmp_db = OUTPUT_DB + ".tmp"
    if os.path.exists(tmp_db):
        os.remove(tmp_db)

    conn = sqlite3.connect(tmp_db)
    cur = conn.cursor()
    cur.execute("PRAGMA journal_mode = OFF;")
    cur.execute("PRAGMA synchronous = OFF;")
    cur.execute("PRAGMA page_size = 4096;")

    cur.executescript(
        """
        CREATE TABLE db_meta (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        );

        CREATE TABLE cangjie3 (
            code TEXT NOT NULL,
            ch TEXT NOT NULL,
            score INTEGER NOT NULL,
            is_primary INTEGER NOT NULL,
            ord INTEGER NOT NULL
        );

        CREATE TABLE cangjie5 (
            code TEXT NOT NULL,
            ch TEXT NOT NULL,
            score INTEGER NOT NULL,
            is_primary INTEGER NOT NULL,
            ord INTEGER NOT NULL
        );

        CREATE TABLE quick (
            code TEXT NOT NULL,
            ch TEXT NOT NULL,
            score INTEGER NOT NULL,
            ord INTEGER NOT NULL
        );

        CREATE TABLE english (
            key TEXT NOT NULL,
            word TEXT NOT NULL,
            freq INTEGER NOT NULL
        );

        CREATE TABLE en_zh (
            term TEXT NOT NULL,
            trad TEXT NOT NULL,
            cj3_radicals TEXT NOT NULL,
            cj5_radicals TEXT NOT NULL,
            score REAL NOT NULL
        );

        CREATE TABLE trad_simp (
            trad TEXT PRIMARY KEY,
            simp TEXT NOT NULL
        );
        """
    )

    cur.executemany(
        "INSERT INTO cangjie3 (code, ch, score, is_primary, ord) VALUES (?, ?, ?, ?, ?)",
        cj3_rows,
    )
    cur.executemany(
        "INSERT INTO cangjie5 (code, ch, score, is_primary, ord) VALUES (?, ?, ?, ?, ?)",
        cj5_rows,
    )
    cur.executemany(
        "INSERT INTO quick (code, ch, score, ord) VALUES (?, ?, ?, ?)",
        quick_rows,
    )
    cur.executemany(
        "INSERT INTO english (key, word, freq) VALUES (?, ?, ?)",
        en_rows,
    )
    cur.executemany(
        "INSERT INTO en_zh (term, trad, cj3_radicals, cj5_radicals, score) VALUES (?, ?, ?, ?, ?)",
        en_zh_rows,
    )
    cur.executemany(
        "INSERT INTO trad_simp (trad, simp) VALUES (?, ?)",
        trad_simp_rows,
    )

    print("Creating indexes...")
    cur.executescript(
        """
        CREATE INDEX idx_cj3_code ON cangjie3(code, score DESC, ord ASC);
        CREATE INDEX idx_cj3_ch ON cangjie3(ch, is_primary DESC, ord ASC);
        CREATE INDEX idx_cj5_code ON cangjie5(code, score DESC, ord ASC);
        CREATE INDEX idx_cj5_ch ON cangjie5(ch, is_primary DESC, ord ASC);
        CREATE INDEX idx_quick_code ON quick(code, score DESC, ord ASC);
        CREATE INDEX idx_english_key ON english(key, freq DESC);
        CREATE INDEX idx_english_len_first ON english(length(key), substr(key, 1, 1), freq DESC);
        CREATE INDEX idx_en_zh_term ON en_zh(term, score DESC);
        """
    )

    build_predictions(conn)
    conn.commit()
    cur.execute("VACUUM;")
    conn.close()

    if os.path.exists(OUTPUT_DB):
        os.remove(OUTPUT_DB)
    os.replace(tmp_db, OUTPUT_DB)

    size_mb = os.path.getsize(OUTPUT_DB) / (1024 * 1024)
    print(f"Done in {time.time() - t0:.2f}s! Built {OUTPUT_DB} ({size_mb:.2f} MB)")


if __name__ == "__main__":
    build()
