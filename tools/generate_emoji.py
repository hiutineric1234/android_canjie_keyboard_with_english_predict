#!/usr/bin/env python3
"""Rebuild the offline Android emoji catalogue with Python 3.10+ (no dependencies)."""

from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from pathlib import Path
import re
from urllib.request import urlopen
import xml.etree.ElementTree as ET


OUTPUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/emoji"
TEST = "https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt"
CLDR = "https://raw.githubusercontent.com/unicode-org/cldr/release-49/common/"
LICENSE = "https://www.unicode.org/license.txt"

# Pin both data and translations. Review these checksums and the expected counts
# against the official files on each upgrade, before regenerating the catalogue.
SOURCES = {
    TEST: "8f3735cda1f92a779d78af67cf86066bb1f07143dc22f2ac29394d9bc57ab21a",
    CLDR + "annotations/en.xml": "14d0e9bb5003c085250df4ac7bd7ba1e26d92e74174d7a3a2f42dc16e07fb155",
    CLDR + "annotations/zh_Hant.xml": "af3512dfbb82e71d2d4dc2ca2fa42c62d689cc5457639fabca84b4f555e7cda7",
    CLDR + "annotations/zh.xml": "820de5034133077d2baa31464de0c91e748ae3c659880c2918bf6a55e560a282",
    CLDR + "annotationsDerived/en.xml": "a4a6c1a4c341d94179cb116623c5f44c47400a5bc55da483423ef7430ecf622e",
    CLDR + "annotationsDerived/zh_Hant.xml": "b8864433bc633715239a8bd93834f322b10fb97561746148ebe74ce548b0d3e5",
    CLDR + "annotationsDerived/zh.xml": "4fff4592df54051e4b8ebe49f17e3b6bd9c951303f99abeb989446b80ef64a1f",
}
GROUPS = {
    "Smileys & Emotion": "SMILEYS",
    "People & Body": "PEOPLE",
    "Animals & Nature": "ANIMALS",
    "Food & Drink": "FOOD",
    "Travel & Places": "TRAVEL",
    "Activities": "ACTIVITIES",
    "Objects": "OBJECTS",
    "Symbols": "SYMBOLS",
    "Flags": "FLAGS",
}

# Only lookup keys drop variation selectors. The emitted emoji retain every
# code point, including VS16, joiners and the invisible subdivision flag tags.
TONE = re.compile("[🏻-🏿]")
MIXED = {
    "🫱‍🫲": "🤝",
    "🧑‍🐰‍🧑": "👯", "👨‍🐰‍👨": "👯‍♂", "👩‍🐰‍👩": "👯‍♀",
    "🧑‍\U0001faef‍🧑": "🤼", "👨‍\U0001faef‍👨": "🤼‍♂", "👩‍\U0001faef‍👩": "🤼‍♀",
    "👩‍🤝‍👩": "👭", "👩‍🤝‍👨": "👫", "👨‍🤝‍👨": "👬",
    "🧑‍❤‍💋‍🧑": "💏", "🧑‍❤‍🧑": "💑",
}
FLAG_ALIASES = {
    "🇭🇰": "Hong Kong hongkong",
    "🇲🇴": "Macau",
    "🇬🇧": "UK Britain",
    "🇺🇸": "USA America",
}


def fetch(url):
    with urlopen(url, timeout=30) as response:
        data = response.read()
    if url in SOURCES and sha256(data).hexdigest() != SOURCES[url]:
        raise ValueError(f"Source file changed, please review {url}")
    return data.decode("utf-8")


def annotations(files, lang):
    names, keywords = {}, {}
    for directory in ("annotations", "annotationsDerived"):
        xml = files[f"{CLDR}{directory}/{lang}.xml"]
        for entry in ET.fromstring(xml).iter("annotation"):
            key = entry.attrib["cp"]
            if entry.get("type") == "tts":
                names[key] = entry.text
            else:
                keywords[key] = entry.text.replace("|", " ")
    return names, keywords


def catalogue(emoji_test):
    rows, variants = {}, {}
    qualified = []
    for line in emoji_test.splitlines():
        if line.startswith("# group: "):
            group = line.removeprefix("# group: ")
        if "; fully-qualified " not in line:
            continue
        emoji = "".join(chr(int(code, 16)) for code in line.split(";")[0].split())
        qualified.append(emoji)
        key = emoji.replace("\ufe0f", "")
        if TONE.search(key):
            stripped = TONE.sub("", key)
            variants.setdefault(MIXED.get(stripped, stripped), []).append(emoji)
        else:
            rows[key] = (GROUPS[group], emoji)

    # Unicode 18 emoji-test.txt counts 3,963 fully-qualified forms and nine
    # standalone components. Components are not independent picker entries.
    count = Counter(len(variants.get(key, [])) for key in rows)
    listed = [e for group, e in rows.values()] + [v for key in rows for v in variants.get(key, [])]
    if (len(qualified) != 3963 or len(set(qualified)) != 3963 or
            count != {0: 1591, 5: 313, 25: 19} or Counter(listed) != Counter(qualified)):
        raise ValueError(f"Unexpected catalogue or missing tone variants: {count}")
    return rows, variants


def render(files):
    rows, variants = catalogue(files[TEST])
    en, en_words = annotations(files, "en")
    hant, hant_words = annotations(files, "zh_Hant")
    hans, hans_words = annotations(files, "zh")
    for key, (group, emoji) in rows.items():
        words = [en_words[key], hant_words[key], hans[key], hans_words[key]]
        if re.fullmatch("[🇦-🇿]{2}", emoji):
            words.append("".join(chr(ord("A") + ord(c) - ord("🇦")) for c in emoji))
            words.append(FLAG_ALIASES.get(emoji, ""))
        keywords = " ".join(dict.fromkeys(" ".join(words).split()))
        fields = [group, emoji, en[key], hant[key], keywords]
        if key in variants:
            fields.append(" ".join(variants[key]))
        if any(not field or "\t" in field or "\n" in field for field in fields):
            raise ValueError(f"Invalid field for {key!r}")
        yield "\t".join(fields) + "\n"


def main():
    urls = [*SOURCES, LICENSE]
    with ThreadPoolExecutor(max_workers=6) as pool:
        files = dict(zip(urls, pool.map(fetch, urls)))
    catalogue_text = "".join(render(files))
    if not files[LICENSE].startswith("UNICODE LICENSE V3"):
        raise ValueError("Review the current Unicode licence before redistributing")
    metadata = (
        "Unicode Emoji 18.0 and Unicode CLDR 49\n"
        "Offline catalogue generated with tools/generate_emoji.py.\n"
        "Emoji sequences and order follow emoji-test.txt. Skin tones are grouped by base.\n"
        "Names and keywords use CLDR en, zh_Hant and zh, plus flag codes and aliases.\n"
        "The picker uses the system font first. See NOTO.txt and OFL.txt for the bundled fallback font.\n\n"
        f"Data licence and copyright notice in LICENSE.txt from {LICENSE}\n\n"
        + "\n".join(SOURCES) + "\n"
    )
    OUTPUT.mkdir(exist_ok=True, parents=True)
    for name, data in (("catalog.tsv", catalogue_text), ("LICENSE.txt", files[LICENSE]), ("sources.txt", metadata)):
        (OUTPUT / name).write_text(data, encoding="utf-8", newline="\n")
    print("Verified 1,923 base emoji and 2,040 tone variants. All 3,963 forms are available offline.")


if __name__ == "__main__":
    main()
