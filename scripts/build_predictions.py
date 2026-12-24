"""Build the offline prediction index from pinned CC BY 4.0 data. See prediction_sources.txt."""
from collections import Counter, defaultdict
import hashlib
from pathlib import Path
import re
import sqlite3
from urllib.request import urlopen
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parent / "app/src/main/assets"
RIME = "408663cda1ca1a48eeadef4ad41a1ecac1886ca1"
HK = "39aeadf920e0b5ca93d0ad7792c59e740e7bdd65"
HAN = re.compile(r"[\u3400-\u4dbf\u4e00-\u9fff]+")
VERSION = 5


def source(name, url, digest):
    path = HERE / "raw" / name
    path.parent.mkdir(exist_ok=True)
    if not path.exists():
        with urlopen(url, timeout=60) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError(f"Unexpected download for {name}")
        path.write_bytes(data)
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f"Unexpected cached file {path}")
    return path


def spoken_counts():
    """Count whole next words after one or more whole words within the same utterance."""
    archive = source("hkcancor.zip", f"https://codeload.github.com/fcbond/hkcancor/zip/{HK}",
                     "e1c00d2130d5cc6bc14911c067e6a7bc3efde60af9e80a7121ac3072cb0870c5")
    counts = Counter()
    with ZipFile(archive) as z:
        for name in sorted(z.namelist()):
            if "/data/utf8/" not in name or name.endswith("/"):
                continue
            for sentence in re.findall(r"<sent_tag>(.*?)</sent_tag>", z.read(name).decode("utf8"), re.S):
                history = []
                for token in sentence.split():
                    parts = token.split("/")
                    word = parts[0]
                    if len(parts) < 3 or not HAN.fullmatch(word) or parts[1] in ("nr", "ns", "nz"):
                        history.clear()
                        continue
                    prefix = ""
                    for prev in reversed(history):
                        prefix = prev + prefix
                        if len(prefix) > 4:
                            break
                        if len(word) <= 4:
                            counts[prefix, word] += 1
                    history.append(word)
    return counts


def build_predictions(conn):
    mapping = str.maketrans({a: b for a, b in conn.execute("SELECT trad,simp FROM trad_simp")
                             if len(a) == len(b) == 1})
    scores = defaultdict(dict)

    def add(prefix, word, score):
        choices = scores[prefix]
        choices[word] = max(score, choices.get(word, 0))

    def split(phrase, score):
        if 2 <= len(phrase) <= 5 and HAN.fullmatch(phrase):
            for i in range(1, len(phrase)):
                add(phrase[:i], phrase[i:], score)

    for phrase, score in conn.execute("SELECT trad,MAX(score) FROM en_zh GROUP BY trad"):
        split(phrase, score)

    essay = source("essay-cantonese.txt",
                   f"https://raw.githubusercontent.com/rime/rime-cantonese/{RIME}/essay-cantonese.txt",
                   "d08836175f598219f43c2f2f9e12e12711212dbefe08d57b2eddb7a9d9f22a5d")
    for line in essay.read_text(encoding="utf8").splitlines():
        phrase, count = line.split("\t")
        if int(count) >= 2:
            split(phrase, int(count))

    # Recurring transitions supplement dictionary completions. Avoid once-off utterances.
    spoken = spoken_counts()
    for (prefix, word), count in spoken.items():
        if count >= 3:
            add(prefix, word, count * (120 if len(prefix) == 1 else 400))

    seen = set()
    for line in (HERE / "common_predictions.txt").read_text(encoding="utf8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        prefix, *words = line.split()
        if prefix in seen or not 1 <= len(prefix) <= 4 or not words:
            raise ValueError(line)
        seen.add(prefix)
        for rank, word in enumerate(words):
            add(prefix, word, 1_000_000_000 - rank)

    # Group variants for Simplified input, but keep conflicting Traditional senses apart.
    originals = scores
    scores = defaultdict(dict)
    variants = defaultdict(list)
    for prefix, choices in originals.items():
        key = prefix.translate(mapping)
        variants[key].append(prefix)
        for word, score in choices.items():
            add(key, word, score)
    for forms in variants.values():
        if len(forms) > 1:
            for form in forms:
                scores["@" + form] = originals[form]

    # English shares the index but uses a separate namespace and word boundaries.
    vocabulary = {w.lower() for w, in conn.execute("SELECT word FROM english")}
    for line in (HERE / "english_counts.tsv").read_text(encoding="utf8").splitlines():
        prefix, choices = line.split("\t")
        for pair in choices.split():
            word, count = pair.split(":")
            if word in vocabulary and (len(word) > 1 or word in ("i", "a")):
                add("en:" + prefix, word, int(count))
    seen.clear()
    for line in (HERE / "english_chat.txt").read_text(encoding="utf8").splitlines():
        if not line or line.startswith("#"):
            continue
        prefix, choices = line.split("|")
        if prefix in seen or not 1 <= len(prefix.split()) <= 3:
            raise ValueError(line)
        seen.add(prefix)
        for rank, word in enumerate(choices.split()):
            add("en:" + prefix, word, 1_000_000 - rank)

    def rows():
        for prefix, choices in sorted(scores.items()):
            ranked = sorted(choices, key=lambda word: (-choices[word], len(word), word))
            yield prefix, " ".join(ranked[:16])

    conn.execute("DROP TABLE IF EXISTS predictions")
    conn.execute("CREATE TABLE predictions(prefix TEXT PRIMARY KEY, choices TEXT NOT NULL) WITHOUT ROWID")
    conn.executemany("INSERT INTO predictions VALUES (?,?)", rows())
    conn.execute("INSERT OR REPLACE INTO db_meta VALUES ('version', ?)", (str(VERSION),))
    print(f"{len(scores):,} contexts, {sum(min(16,len(c)) for c in scores.values()):,} continuations, "
          f"{sum(n >= 3 for n in spoken.values()):,} repeated spoken transitions")


if __name__ == "__main__":
    with sqlite3.connect(ASSETS / "ime_dict.db") as db:
        db.execute("BEGIN")
        build_predictions(db)
