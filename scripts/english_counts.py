"""Refresh ranked English continuations from the CC0-only Tatoeba export.

Save https://downloads.tatoeba.org/exports/per_language/eng/eng_sentences_CC0.tsv.bz2
in scripts/raw before running. The generated counts are checked in for offline builds.
"""
import bz2
from collections import Counter, defaultdict
from pathlib import Path
import re

HERE = Path(__file__).resolve().parent
counts = defaultdict(Counter)
# Exclude recurring example names and avoid crossing punctuation.
skip = set("tom mary john boston alice jackson dan boston tom's mary's berlin australia".split())
with bz2.open(HERE / "raw/eng_sentences_CC0.tsv.bz2", "rt", encoding="utf8") as stream:
    for line in stream:
        sentence = line.split("\t")[2].lower().replace("’", "'")
        for chunk in re.split("[^a-z' ]+", sentence):
            words = chunk.split()
            for i, word in enumerate(words):
                if word in skip or not re.fullmatch("[a-z]+(?:'[a-z]+)?", word):
                    continue
                for size in range(1, min(i, 3) + 1):
                    previous = words[i-size:i]
                    if skip.intersection(previous):
                        break
                    counts[" ".join(previous)][word] += 1

with (HERE / "english_counts.tsv").open("w", encoding="utf8", newline="\n") as out:
    for prefix, counter in sorted(counts.items()):
        ranked = [f"{w}:{n}" for w, n in counter.most_common(20) if n >= 3]
        if ranked:
            print(prefix, " ".join(ranked), sep="\t", file=out)
