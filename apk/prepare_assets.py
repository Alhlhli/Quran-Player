"""Generate native Android assets from the same verified edition as the web reader."""
import json
import shutil
from pathlib import Path
from fontTools.ttLib import TTFont

root = Path(__file__).resolve().parents[1]
out = root / "apk/app/src/main/assets/reader"
out.mkdir(exist_ok=True, parents=True)


def source(name):
    raw = (root / name).read_text(encoding="utf-8")
    return json.loads(raw.split(" = ", 1)[1].strip().rstrip(";"))


def save(name, value):
    (out / name).write_text(json.dumps(value, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


hafs = source("qcf4-data.js")
words = source("hafs-words.js")
taj = source("qcf-data.js")
forms = json.loads((root / "apk/hafs-text.json").read_text(encoding="utf-8"))
save("index.json", {str(n): {"p": taj[str(n)]["p"], "counts": list(map(len, words[n]))} for n in range(1, 115)})
for n in range(1, 115):
    assert list(map(len, forms[n])) == list(map(len, words[n]))
    save("search" + str(n) + ".json", [" ".join(w[1] for w in verse) for verse in forms[n]])
for name in ("AmiriQuran-Regular.ttf", "me_quran.ttf", "Amiri-OFL.txt"):
    shutil.copyfile(root / "fonts" / name, out / name)
maps = {}
for file in sorted((root / "fonts/qcf4").glob("*.woff2")):
    name = file.stem.removesuffix("_W")
    dest = out / (name + ".font")
    cached = dest.exists() and dest.stat().st_mtime >= file.stat().st_mtime
    with TTFont(dest if cached else file, recalcTimestamp=False) as font:
        maps[name] = set(font.getBestCmap())
        if not cached:
            tool = shutil.which("woff2_decompress")
            if tool:
                import subprocess
                subprocess.run([tool, str(file)], check=True)
                file.with_suffix(".ttf").replace(dest)
            else:
                font.flavor = None
                font.save(dest)


def segment(n, first, last, entry, colored):
    lines = []
    if first == 1:
        if not colored or not entry.get("bannerPage"):
            lines.append([[n, 0, 0, hafs["surahs"][str(n)]["title"], ""]])
        if n not in (1, 9):
            lines.append([[n, -1, 0, "\uf8dd", ""]])
    row = []
    for a in range(first, last + 1):
        pos = 0
        marks = list(entry.get("extra", {}).get(str(a), []))
        joined = entry.get("joined", {}).get(str(a))
        verse = words[n][a - 1]
        for ch in entry["g"][a - 1]:
            if ch == "\n" and row:
                lines.append(row)
                row = []
            if ch.isspace():
                continue
            if marks and marks[0] == pos:
                marks.pop(0)
                index = pos if joined == pos else 0
                text = "۞" if pos == 0 else ""
            else:
                pos += 1
                index = pos if pos <= len(verse) else 0
                text = verse[pos-1] if index else "۝" + str(a).translate(str.maketrans("0123456789", "٠١٢٣٤٥٦٧٨٩"))
            row.append([n, a, index, ch, text] + (forms[n][a-1][index-1] if index and not colored else []))
        assert not marks and pos == len(verse)+1, (n, a)
    if row:
        lines.append(row)
    return lines


for colored in (False, True):
    pages = [[] for _ in range(605)]
    for n in range(1, 115):
        ref = taj[str(n)]
        entry = ref if colored else hafs["surahs"][str(n)]
        if colored and entry.get("bannerPage"):
            pages[entry["bannerPage"]].append([[n, 0, 0, hafs["surahs"][str(n)]["title"], ""]])
        for first, last, page in ref["p"]:
            pages[page].extend(segment(n, first, last, entry, colored))
    for p in range(1, 605):
        rows = pages[p]
        assert len(rows) == (8 if p <= 2 else 15), (colored, p, len(rows))
        if not colored:
            for row in rows:
                for _, verse, _, glyph, *_ in row:
                    font = {0: "QCF4_QBSML", -1: "QCF4_Hafs_01"}.get(verse, hafs["fonts"][p])
                    assert all(ord(c) in maps[font] for c in glyph), (font, p, glyph)
        save(("color" if colored else "page") + str(p) + ".json", [hafs["fonts"][p], rows])
print("Verified both 604-page layouts and embedded QCF4 glyphs.")
