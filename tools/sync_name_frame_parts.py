"""Prepare flat name-frame PNGs and recompute font metrics after edits.

Run with --pack PATH on the edited pack, then reload resources. With no arguments
the target is the source overlay. Existing individual PNGs always take precedence.
"""
import argparse
import json
from pathlib import Path

from PIL import Image

UPDATES = Path(__file__).resolve().parents[1] / "resourcepack_template/updates"
SOURCE = UPDATES / "name_frames_2026_12_27"
OVERLAY = UPDATES / "name_frame_parts_2026_12_27"
FONT = Path("assets/skywars2/font/name_frames.json")
WIDTHS = Path("assets/skywars2/shaders/include/frame_widths.glsl")
TEXTURES = Path("assets/skywars2/textures/font")
PARTS = ("start", "middle", "end")
COUNT = 34


def part_name(number, part):
    rarity = ("common" if number <= 16 else "rare" if number <= 26
              else "epic" if number <= 31 else "legendary")
    return f"name_frames/{number:02}_{rarity}_{part}.png"


def start_texture(number):
    return "skywars2:font/" + part_name(number, "start")[:-4]


def frame_sprites():
    # Keep model IDs stable. The item atlas and the bitmap font read the same PNG.
    return [dict(type="minecraft:single", resource=start_texture(i),
                 sprite=f"skywars2:item/name_frame_{i:02}") for i in range(1, COUNT + 1)]


def sync_frame_sprites(pack):
    target = pack / "assets/minecraft/atlases/items.json"
    atlas = json.loads(target.read_bytes()) if target.exists() else {"sources": []}
    sources = atlas["sources"]
    for entry in frame_sprites():
        if entry in sources:
            continue
        if any(s.get("sprite") == entry["sprite"] for s in sources):
            raise ValueError(f"Conflicting item sprite in {target}: {entry['sprite']}")
        sources.append(entry)
    write_changed(target, (json.dumps(atlas, indent=2, ensure_ascii=True) + "\n").encode("utf-8"))


def write_changed(path, data):
    if path.exists() and path.read_bytes() == data:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def split_sheet(sheet):
    with Image.open(sheet) as image:
        if image.width % COUNT:
            raise ValueError(f"{sheet} does not contain {COUNT} equal cells")
        width = image.width // COUNT
        image = image.convert("RGBA")
        return [image.crop((i * width, 0, (i + 1) * width, image.height)) for i in range(COUNT)]


def remove_old_sheets(pack, sheets):
    # A renamed or shared sheet can still be used by a different font or model.
    candidates = {sheet for sheet in sheets if (pack / sheet).is_file()
                  and (pack / sheet).read_bytes() == (SOURCE / sheet).read_bytes()}
    if not candidates:
        return
    for path in (pack / "assets").rglob("*"):
        if path.suffix not in {".json", ".mcmeta"}:
            continue
        data = path.read_bytes()
        candidates = {sheet for sheet in candidates if sheet.stem.encode() not in data}
    for sheet in candidates:
        target = pack / sheet
        if target.resolve() == pack / sheet and target.read_bytes() == (SOURCE / sheet).read_bytes():
            target.unlink()


def sync(pack):
    pack = pack.resolve()
    if pack == SOURCE.resolve():
        raise ValueError("The original sheets are retained as the migration source")
    font = pack / FONT
    raw = (font if font.exists() else SOURCE / FONT).read_bytes()
    document = json.loads(raw)
    providers = document["providers"]
    sheets = [TEXTURES / f"name_frame_part_{i}.png" for i in range(3)]
    # Check every pair before writing anything. A partially migrated pack may
    # contain independently edited copies of the same piece under both names.
    legacy = {}
    owned = set()
    for part, stem in enumerate(PARTS):
        codes = "".join(chr(0xe000 + part * 0x100 + i) for i in range(COUNT))
        owned.add((f"skywars2:font/{sheets[part].name}", codes))
        for number, code in enumerate(codes, 1):
            name = part_name(number, stem)
            old_name = f"name_frames/{number:02}/{stem}.png"
            target = pack / TEXTURES / name
            previous = pack / TEXTURES / old_name
            owned.add(("skywars2:font/" + name, code))
            owned.add(("skywars2:font/" + old_name, code))
            if previous.is_file():
                legacy[name] = previous.read_bytes()
                if target.exists() and target.read_bytes() != legacy[name]:
                    raise ValueError(f"Different frame copies: {previous} and {target}. Resolve before syncing.")

    frames, spaces, middle_widths = [], {}, []
    finishes = [0] * 16
    for part, sheet in enumerate(sheets):
        source = pack / sheet if (pack / sheet).exists() else SOURCE / sheet
        tiles = None
        for i in range(COUNT):
            name = part_name(i + 1, PARTS[part])
            target = pack / TEXTURES / name
            if not target.exists():
                if name not in legacy and tiles is None:
                    tiles = split_sheet(source)
                target.parent.mkdir(parents=True, exist_ok=True)
                with target.open("xb") as stream:
                    if name in legacy:
                        stream.write(legacy[name])
                    else:
                        tiles[i].save(stream, format="PNG")
            with Image.open(target) as image:
                w, h = image.size
                bounds = image.convert("RGBA").getchannel("A").getbbox()
                if i < 16:
                    # The metal finish is only for the original single-colour
                    # outlines. Hand-drawn replacements retain their own pixels.
                    if tiles is None:
                        tiles = split_sheet(SOURCE / sheet)
                    if image.size == tiles[i].size and image.convert("RGBA").tobytes() == tiles[i].tobytes():
                        finishes[i] |= 1 << part
            # At 1:1 scale the bitmap provider advances one pixel past the last
            # nontransparent column. Trailing transparent columns do not count.
            spaces[chr(0xe300 + part * 0x100 + i)] = -((bounds[2] if bounds else 0) + 1)
            if part == 1:
                middle_widths.append(w)
            else:
                spaces[chr((0xe600 if part == 0 else 0xe700) + i)] = max(0, w - 16)
                if part == 0:
                    spaces[chr(0xec00 + i)] = -max(0, w - 16)
                narrow_shift = max(0, 16 - w) // 2
                spaces[chr((0xe800 if part == 0 else 0xe900) + i)] = narrow_shift
                spaces[chr((0xea00 if part == 0 else 0xeb00) + i)] = -narrow_shift
            frames.append(dict(type="bitmap", file="skywars2:font/" + name, height=h,
                               ascent=min(h, 14 + (h - 20) // 2),
                               chars=[chr(0xe000 + part * 0x100 + i)]))

    def managed(pr):
        chars = pr.get("chars", [])
        return (pr.get("type") in ("bitmap", "minecraft:bitmap") and len(chars) == 1
                and (pr.get("file"), chars[0]) in owned)

    keep = [pr for pr in providers if not managed(pr)]
    insert = next((i for i, pr in enumerate(providers) if managed(pr)), 0)
    keep[insert:insert] = frames
    spacing = next((pr for pr in keep if pr.get("type") in ("space", "minecraft:space")
                    and ("\uf000" in pr.get("advances", {}) or "\ue300" in pr.get("advances", {}))), None)
    if spacing is None:
        spacing = dict(type="space", advances={})
        keep.append(spacing)
    spacing["advances"].update(spaces)
    document["providers"] = keep
    newline = "\r\n" if b"\r\n" in raw else "\n"
    text = json.dumps(document, indent=2, ensure_ascii=True) + "\n"
    write_changed(font, text.replace("\n", newline).encode("utf-8"))
    values = ", ".join(map(str, middle_widths))
    include = f"const int FrameWidths[{COUNT}] = int[{COUNT}]({values});\n"
    include += "const int FrameFinishes[16] = int[16](" + ", ".join(map(str, finishes)) + ");\n"
    write_changed(pack / WIDTHS, include.encode("ascii"))
    sync_frame_sprites(pack)
    remove_old_sheets(pack, sheets)
    print(f"{len(frames)} frame parts, {len(spaces)} spacing values in {pack}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=OVERLAY)
    args = parser.parse_args()
    if args.pack != OVERLAY and not (args.pack / FONT).is_file():
        parser.error("--pack must point to an existing resource pack with name_frames.json")
    sync(args.pack)
