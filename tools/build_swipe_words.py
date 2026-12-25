#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Writes the swipe-typing word lists from the checked-in dictionaries' editable wordlists."""
from pathlib import Path
import gzip
import re

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "ui-demo/app/src/main/assets/swipe"
LINE = re.compile(r"^ word=([^,]+),f=(\d+)(.*)$")
LIMIT = 30000

OUT.mkdir(parents=True, exist_ok=True)
for source in sorted((ROOT / "data/dictionaries").glob("*_wordlist.combined.gz")):
    language = source.name.split("_")[0]
    words = []
    for line in gzip.decompress(source.read_bytes()).decode("utf-8").splitlines():
        match = LINE.match(line)
        if not match:
            continue
        word, frequency, rest = match[1], int(match[2]), match[3]
        if (frequency == 0 or len(word) > 24 or "not_a_word=true" in rest
                or "possibly_offensive=true" in rest
                or not all(c.isalpha() or c in "'\u2019" for c in word)):
            continue
        words.append((-frequency, len(words), word))
    (OUT / f"{language}.txt").write_text(
        "".join(w + "\n" for _, _, w in sorted(words)[:LIMIT]), encoding="utf-8")
    print(language, min(len(words), LIMIT))
