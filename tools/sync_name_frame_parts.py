"""Split the original name frames once and recompute font metrics after PNG edits.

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
    old_files = {f"skywars2:font/{sheet.name}" for sheet in sheets}
    frames, spaces, middle_widths = [], {}, []
    for part, sheet in enumerate(sheets):
        source = pack / sheet if (pack / sheet).exists() else SOURCE / sheet
        tiles = split_sheet(source)
        for i, tile in enumerate(tiles):
            name = f"name_frames/{i + 1:02}/{PARTS[part]}.png"
            target = pack / TEXTURES / name
            if not target.exists():
                target.parent.mkdir(parents=True, exist_ok=True)
                with target.open("xb") as stream:
                    tile.save(stream, format="PNG")
            with Image.open(target) as image:
                w, h = image.size
                bounds = image.convert("RGBA").getchannel("A").getbbox()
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

    owned = old_files | {frame["file"] for frame in frames}
    keep = [pr for pr in providers if pr.get("file") not in owned]
    insert = next((i for i, pr in enumerate(providers) if pr.get("file") in owned), 0)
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
    write_changed(pack / WIDTHS, include.encode("ascii"))
    remove_old_sheets(pack, sheets)
    print(f"{len(frames)} frame parts, {len(spaces)} spacing values in {pack}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=OVERLAY)
    args = parser.parse_args()
    if args.pack != OVERLAY and not (args.pack / FONT).is_file():
        parser.error("--pack must point to an existing resource pack with name_frames.json")
    sync(args.pack)
