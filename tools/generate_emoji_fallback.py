#!/usr/bin/env python3
"""Build the picker-only preview map from the bundled EmojiCompat font (Python 3.10+)."""

from hashlib import sha256
from pathlib import Path
from struct import unpack_from

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets/emoji"
FONT = ASSETS / "NotoColorEmoji-emojicompat.ttf"
FONT_SHA256 = "c7e2931d6bd9e0a78e3f7e50d6a9dad2217f4bb4b83b4ef2c0d34aeb88bbecf0"


def emoji_mappings(data):
    """Read the Emji metadata in a known font. The font itself is distributed unchanged."""
    # The OpenType table directory and meta header use big-endian offsets.
    tables = dict()
    table_count, = unpack_from(">H", data, 4)
    for i in range(table_count):
        tag, _, offset, _ = unpack_from(">4sIII", data, 12 + 16 * i)
        tables[tag] = offset
    meta = tables[b"meta"]
    map_count, = unpack_from(">I", data, meta + 12)
    for i in range(map_count):
        tag, start, _ = unpack_from(">4sII", data, meta + 16 + 12 * i)
        if tag in (b"Emji", b"emji"):
            break
    else:
        raise ValueError("No EmojiCompat metadata in font")

    # EmojiCompat's little-endian FlatBuffer maps a codepoint sequence to a
    # single private-use glyph. This also handles ZWJ sequences on old Android.
    def integer(pos):
        return unpack_from("<I", data, pos)[0]

    def indirect(pos):
        return pos + integer(pos)

    def field(obj, slot):
        vtable = obj - unpack_from("<i", data, obj)[0]
        offset, = unpack_from("<H", data, vtable + 4 + 2 * slot)
        if offset == 0:
            raise ValueError("Missing EmojiCompat field")
        return obj + offset

    metadata = indirect(meta + start)
    entries = indirect(field(metadata, 1))
    result = {}
    for i in range(integer(entries)):
        item = indirect(entries + 4 + 4 * i)
        points = indirect(field(item, 6))
        codes = unpack_from(f"<{integer(points)}I", data, points + 4)
        result["".join(map(chr, codes))] = integer(field(item, 0))
    return result


def main():
    data = FONT.read_bytes()
    if sha256(data).hexdigest() != FONT_SHA256:
        raise ValueError("Verify the Noto font source and version before updating the preview map")
    mappings = emoji_mappings(data)
    records = []
    for row in (ASSETS / "catalog.tsv").read_text(encoding="utf-8").splitlines():
        fields = row.split("\t")
        forms = [fields[1]] + (fields[5].split() if len(fields) == 6 else [])
        for form in forms:
            glyph = mappings.get(form) or mappings[form.replace("\ufe0f", "")]
            if not 0xF0000 <= glyph <= 0xFFFFD:
                raise ValueError(f"Invalid private glyph for {form}")
            records.append(f"{form}\t{glyph:X}\n")
    (ASSETS / "fallback.tsv").write_text("".join(records), encoding="utf-8", newline="\n")
    print(f"Mapped {len(records)} picker previews from {FONT.name}")


if __name__ == "__main__":
    main()
