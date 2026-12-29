"""Compile fixed sign lines as Minecraft glyphs, preserving the existing negative advances."""
import argparse
from collections import defaultdict
from io import BytesIO
import json
from pathlib import Path
import zipfile

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
KEY = "skywars2.cunny.sign."
REF = {"type": "reference", "id": "skywars2:sign_rows"}
PAD = "\uf82f" * 2


def build():
    lines = [text for face in json.loads((ROOT / "src/main/resources/data/lbc/cunny/pasta.json").read_bytes())
             for text in face]
    assert len(lines) == 400
    alphabet = set("".join(lines)) - {" ", PAD[0]}
    glyphs = {}
    merged = next((ROOT / ".gradle/loom-cache/minecraftMaven").rglob("*26.3.jar"))
    with zipfile.ZipFile(merged) as jar:
        for provider in json.loads(jar.read("assets/minecraft/font/include/default.json"))["providers"]:
            rows = provider["chars"]
            source = jar.read("assets/minecraft/textures/" + provider["file"].split(":")[1])
            with Image.open(BytesIO(source)) as image:
                pixels = image.convert("RGBA")
            h, w = pixels.height // len(rows), pixels.width // len(rows[0])
            for y, row in enumerate(rows):
                for x, ch in enumerate(row):
                    if ch not in alphabet or ch in glyphs:
                        continue
                    assert (h, w, provider["ascent"]) in ((8, 8, 7), (12, 9, 10)), ch
                    tile = pixels.crop((x*w, y*h, (x+1)*w, (y+1)*h))
                    glyphs[ch] = tile.crop((0, 0, tile.getbbox()[2], h))
    assert set(glyphs) == alphabet
    buckets = defaultdict(list)
    codes = {}
    lang = {}
    old_quads = 0
    for index, raw in enumerate(lines):
        text = raw[2:-2]
        assert raw == PAD + text + PAD and text == text.strip()
        old_quads += len(text.replace(" ", ""))
        if raw not in codes:
            code = chr(0xe600 + len(codes))
            codes[raw] = code
            pen = 0
            placements = []
            for ch in text:
                if ch == " ":
                    pen += 4
                else:
                    placements.append((pen, glyphs[ch]))
                    pen += glyphs[ch].width + 1
            assert pen + 2 - 64 <= 90
            # Restrict overdraw to at most seven extra transparent columns.
            width = (pen + 8) // 8 * 8
            height = max(g.height for _, g in placements)
            buckets[width, height].append((code, pen, placements))
        lang[KEY + str(index)] = PAD + codes[raw] + PAD

    providers, files = [], {}
    for (width, height), cells in sorted(buckets.items()):
        atlas = Image.new("RGBA", (width, (height + 2) * len(cells)))
        ascent = 10 if height == 12 else 7
        for i, (code, pen, placements) in enumerate(cells):
            ink = set()
            for x, glyph in placements:
                y = ascent-7 if glyph.height == 8 else 0
                ink.update((x+1+u, y+1+v) for u in range(glyph.width) for v in range(glyph.height)
                           if glyph.getpixel((u, v))[3] >= 26)
            # The native glow is eight integer offsets behind the white letter mask.
            border = {(x+dx, y+dy) for x, y in ink for dx in (-1, 0, 1) for dy in (-1, 0, 1)} - ink
            offset = i * (height + 2)
            for x, y in border:
                atlas.putpixel((x, offset+y), (102, 102, 102, 255))
            for x, y in ink:
                atlas.putpixel((x, offset+y), (255, 255, 255, 255))
            row = atlas.crop((0, offset, width, offset+height+2))
            assert row.getbbox()[2] + 1 == pen + 2
            for x, glyph in placements:
                y = ascent-7 if glyph.height == 8 else 0
                for u in range(glyph.width):
                    for v in range(glyph.height):
                        assert (row.getpixel((x+1+u, y+1+v))[0] == 255) == (glyph.getpixel((u, v))[3] >= 26)
        data = BytesIO()
        atlas.save(data, format="PNG", optimize=True)
        name = f"font/sign_rows/{width}x{height}.png"
        files["assets/skywars2/textures/" + name] = data.getvalue()
        providers.append(dict(type="bitmap", file="skywars2:" + name, ascent=ascent+1, height=height+2,
                              chars=[c for c, _, _ in cells]))
    print(len(lines), "lines,", len(codes), "unique,", old_quads * 9, "->", len(lines), "outlined quads")
    files["assets/skywars2/font/sign_rows.json"] = (json.dumps(dict(providers=providers), indent=2) + "\n").encode()
    return lang, files


def sync(pack, lang, files):
    default = pack / "assets/minecraft/font/default.json"
    english = pack / "assets/minecraft/lang/en_us.json"
    raw = default.read_bytes() if default.exists() else b'{"providers": []}\n'
    providers = json.loads(raw)["providers"]
    if REF not in providers:
        used = json.dumps(providers, ensure_ascii=False)
        if any(s[2] in used for s in lang.values()):
            raise ValueError("Sign glyph range occupied")
        start = raw.index(b"[", raw.index(b'"providers"')) + 1
        eol = b"\r\n" if b"\r\n" in raw else b"\n"
        raw = (raw[:start] + eol + b"        " + json.dumps(REF).encode() + b"," + raw[start:]
               if providers else (json.dumps({"providers": [REF]}, indent=2) + "\n").encode())
        assert json.loads(raw)["providers"] == [REF, *providers]
    data = english.read_bytes() if english.exists() else b"{}"
    old = json.loads(data)
    if not lang.items() <= old.items():
        if old.keys() & lang.keys():
            raise ValueError("Unexpected sign translations, check the source rows before replacing")
        eol = b"\r\n" if b"\r\n" in data else b"\n"
        data = ((data.rstrip()[:-1].rstrip() + b",") if old else b"{") + json.dumps(lang, indent=2)[1:].encode().replace(b"\n", eol) + eol
        assert json.loads(data) == old | lang
    for file, payload in [(pack / key, value) for key, value in files.items()] + [(default, raw), (english, data)]:
        file.parent.mkdir(parents=True, exist_ok=True)
        if not file.exists() or file.read_bytes() != payload:
            file.write_bytes(payload)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, required=True)
    args = parser.parse_args()
    sync(args.pack, *build())
