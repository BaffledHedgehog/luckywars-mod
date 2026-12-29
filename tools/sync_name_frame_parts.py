"""Prepare flat name-frame PNGs and recompute font metrics after edits.

Run with --pack PATH on the edited pack, then reload resources. With no arguments
the target is the source overlay. Existing individual PNGs always take precedence.
"""
import argparse
import hashlib
import io
import json
import math
from pathlib import Path

from PIL import Image
from departed_frame_art import sprite as departed_sprite
from legendary_frame_art import lucky_block_face, sprite as legendary_sprite
from prisoner_frame_art import sprite as prisoner_sprite
from stool_frame_art import sprite as stool_sprite

UPDATES = Path(__file__).resolve().parents[1] / "resourcepack_template/updates"
SOURCE = UPDATES / "name_frames_2026_12_27"
OVERLAY = UPDATES / "name_frame_parts_2026_12_27"
FONT = Path("assets/skywars2/font/name_frames.json")
WIDTHS = Path("assets/skywars2/shaders/include/frame_widths.glsl")
FRAGMENT = Path("assets/minecraft/shaders/core/text.fsh")
OLD_FRAGMENT_SHA256 = "7c3dbf7afb0efadba502956abb7f95e2af7ea8f2d17758391d5b3c8e6e329d6e"
TEXTURES = Path("assets/skywars2/textures/font")
PARTS = ("start", "middle", "end")
LEGACY_COUNT = 34  # Frozen number of cells in the original migration sheets.
COUNT = 35
EPIC_ART = {27: departed_sprite, 28: stool_sprite, 30: prisoner_sprite}
OLD_PRISONER_CAPS = {
    "start": {"99b3af327011a3425f3c5167ecfdfafe69800dcdbc8098c92a25900a75747f2b"},
    "end": {"10db118167b6b0411f4f106ee07957df6f979f8f832091671cdd49cb24dc120b",
            "1a6d7ab6eaf924d5c5eaf266ff219ad92a8c364d3fa11473ec5c7896b2beae62",
            "b2952979cb7941b41516641b005881f3cae85e2a9172f16c843726ed63d5d4b2",
            "266a828aca08f2d79ae6c9cda97845580211098ab0ce4e5067a49297256f084b"},
}
OLD_COIN_SHA256 = "c24f7b4de0d0d5c1fc58e297c472ff0a848013d943cec25f99381abbcdcc63f0"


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


def sync_frame_models(pack, artwork):
    """Fit the entire shared start sprite inside the square inventory slot."""
    for i in range(1, COUNT + 1):
        name = f"name_frame_{i:02}"
        path = pack / f"assets/skywars2/models/item/{name}.json"
        texture = artwork / TEXTURES / part_name(i, "start")
        if not texture.is_file():
            texture = OVERLAY / TEXTURES / part_name(i, "start")
        with Image.open(texture) as image:
            width, height = image.size
        # generated always spans a square. The GUI transform is centred, so
        # shrinking just the short axis leaves equal transparent margins.
        side = max(width, height)
        scale = [width / side, height / side, 1]
        sprite = f"skywars2:item/{name}"
        raw = path.read_bytes() if path.exists() else b""
        model = json.loads(raw) if raw else {
            "parent": "minecraft:item/generated", "textures": {"layer0": sprite}}
        if model.get("parent") != "minecraft:item/generated" or model.get("textures", {}).get("layer0") != sprite:
            continue  # Preserve replacement models that own their geometry.
        gui = model.setdefault("display", {}).setdefault("gui", {})
        if gui.get("scale") == scale:
            continue
        gui["scale"] = scale
        newline = "\r\n" if b"\r\n" in raw else "\n"
        text = json.dumps(model, indent=2, ensure_ascii=True) + "\n"
        write_changed(path, text.replace("\n", newline).encode("utf-8"))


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
        if image.width % LEGACY_COUNT:
            raise ValueError(f"{sheet} does not contain {LEGACY_COUNT} equal cells")
        width = image.width // LEGACY_COUNT
        image = image.convert("RGBA")
        return [image.crop((i * width, 0, (i + 1) * width, image.height)) for i in range(LEGACY_COUNT)]


# Source dye -> lit metal, shaded metal, specular reflection. Each colour has
# its own hue shift. A uniform white wash makes the dyes look alike in the GUI.
METAL_PALETTES = {
    0xF9FFFE: (0xE9F5FF, 0xA7BBD7, 0xFFFFFF),  # white
    0xF9801D: (0xFF9422, 0xD64108, 0xFFF297),  # orange
    0xC74EBD: (0xF352DF, 0xA2169D, 0xFFCDF5),  # magenta
    0x3AB3DA: (0x47DFFF, 0x1879D7, 0xDBFFFF),  # light blue
    0xFED83D: (0xFFE629, 0xE79308, 0xFFFFBD),  # yellow
    0x80C71F: (0xA3F827, 0x4C9A08, 0xEDFFA0),  # lime
    0xF38BAA: (0xFF8DAE, 0xDC396D, 0xFFE8DA),  # pink
    0x474F52: (0x8995A2, 0x3B4152, 0xDEE9F7),  # gray
    0x9D9D97: (0xC4CAD1, 0x778195, 0xFCFCF7),  # light gray
    0x169C9C: (0x1FE0CB, 0x077C91, 0xA8FFF3),  # cyan
    0x8932B8: (0xB858FF, 0x6415B1, 0xF1C7FF),  # purple
    0x3C44AA: (0x507DFF, 0x2528AB, 0xB5D9FF),  # blue
    0x835432: (0xBA7540, 0x6B3426, 0xFFCE8D),  # brown
    0x5E7C16: (0x43CC45, 0x097139, 0xACFF92),  # green
    0xB02E26: (0xFF4135, 0xAF0A28, 0xFFB991),  # red
    0x1D1D21: (0x292F3D, 0x080911, 0x8FA0B9),  # black
}


def previous_palette(base):
    """Reconstruct released PNGs for byte-exact migration checks only."""
    light = tuple(round(v * .70 + 255 * .30) for v in base)
    if min(base) > 230:  # Leave a visible highlight even on the white frame.
        light = tuple(round(v * .84) for v in base)
    shadow = tuple(round(v * .60) for v in base)
    highlight = tuple(round(v * .24 + 255 * .76) for v in base)
    return light, shadow, highlight


def metal_cap(original, right, *, legacy=False, previous=False, faceted=False):
    # The inventory atlas and the dialog font both read these pixels directly.
    # Preserve the nearly transparent advance marker as well as the silhouette.
    cap = original.copy()
    base = cap.getpixel((10 if right else 5, 4))[:3]
    if legacy or previous:
        light, shadow, highlight = previous_palette(base)
    else:
        colors = METAL_PALETTES[int.from_bytes(bytes(base), "big")]
        light, shadow, highlight = (tuple(color.to_bytes(3, "big")) for color in colors)
    for y in range(4, 17):
        for x in range(cap.width):
            if original.getpixel((x, y))[3] != 255:
                continue
            edge = 10 - x if right else x - 5
            if not legacy and edge in (2, 3):
                # The last two exposed pixels meet the middle on both rails.
                tone = shadow if right else light
            elif edge == 0 and not (legacy or previous or faceted):
                tone = highlight if y <= 6 else light if y < 10 else shadow
            elif edge == 0:
                tone = highlight if y in (5, 6, 13) else light if y < 9 else shadow
            elif edge == 3:
                # This is the join with the stretched middle in a name tag.
                tone = shadow if right else light
            elif y == 4:
                tone = highlight if edge in (1, 2, 6, 7) else light
            else:
                tone = highlight if edge in (5, 6) else light if edge in (4, 7) else shadow
            if not legacy and y == 4:
                cap.putpixel((x, y), (0, 0, 0, 0))
                cap.putpixel((x, 5), (*tone, 255))
            else:
                cap.putpixel((x, y), (*tone, 255))
    return cap


def metal_middle(index, left, right, *, faceted=False):
    """Keep the original joins and draw one continuous gleam per rail."""
    strip = Image.new("RGBA", (24, 20))
    # Stagger the gleam, its width and the order of the facets for the 16 dyes.
    center = 9 + (index * 3) % 4
    shine = 2 + (index // 4) % 2
    reverse = index >= 8
    for y in (5, 16):
        light, dark = left.getpixel((8, y)), right.getpixel((7, y))
        glint = left.getpixel((6, 5))
        mid = tuple((a + b) // 2 for a, b in zip(light, dark))
        # A slight slant gives the lower reflection a different profile.
        offset = 1 if y == 16 else 0
        if not faceted:
            # One slanted highlight and a midtone leading into the shadow.
            # Keep both ends solid even on the shortest names.
            peak = 8 + (index * 3) % 4 + (index // 8) * 2
            peak += -offset if reverse else offset
            for x in range(strip.width):
                tone = light if x < peak else glint if x < peak + shine else mid if x < 17 else dark
                strip.putpixel((x, y), tone)
            continue
        # Reconstruct the old reflection only to recognise unedited stock.
        for x in range(strip.width):
            u = 23 - x if reverse else x
            d = u - center - offset
            if x < 7:
                tone = light
            elif x >= 17:
                tone = dark
            elif d < -1:
                tone = mid
            elif d < 0:
                tone = light
            elif d < shine:
                tone = glint
            elif d < shine + 2:
                tone = dark
            else:
                tone = mid
            strip.putpixel((x, y), tone)
    return strip


def png_bytes(image):
    stream = io.BytesIO()
    image.save(stream, format="PNG")
    return stream.getvalue()


def sync_reel(pack):
    """Keep the live reel in sync with item PNGs, preserving manual atlas edits."""
    from lucky_reel_items import candidates
    target = pack / TEXTURES / part_name(35, "middle")
    cache = pack / TEXTURES / "name_35_donotuse"
    manifest = cache / "sources.json"
    previous = json.loads(manifest.read_bytes()) if manifest.exists() else {}
    source = OVERLAY / TEXTURES / part_name(35, "middle")
    if target.exists() and pack != OVERLAY:
        current = hashlib.sha256(target.read_bytes()).hexdigest()
        if current != previous.get("sha256") and target.read_bytes() != source.read_bytes():
            return  # Authored sheets are never replaced during pack sync.
    if pack == OVERLAY:
        return
    paths = candidates(pack / "assets")
    if not paths:
        return
    # 15 x 15 leaves a margin in the 256px font atlas. Store every eligible
    # source in the cache, even when only a sample fits the glyph.
    icons = {}
    for path in paths:
        data = path.read_bytes()
        with Image.open(io.BytesIO(data)) as icon:
            if icon.size != (16, 16):
                continue
        name = path.relative_to(pack / "assets").as_posix().replace("/", "__")
        dest = cache / name
        if dest.exists() and hashlib.sha256(dest.read_bytes()).hexdigest() != previous.get("files", {}).get(name):
            if dest.read_bytes() != data:
                raise ValueError(f"Preserve edited reel copy: {dest}")
        write_changed(dest, data)
        icons[name] = hashlib.sha256(data).hexdigest()
    if not icons:
        return
    for name, old in previous.get("files", {}).items():
        if name in icons or Path(name).name != name or not name.endswith(".png"):
            continue
        path = cache / name
        if path.is_file() and path.resolve().parent == cache.resolve() and hashlib.sha256(path.read_bytes()).hexdigest() == old:
            path.unlink()
    # Stable sampling prevents unrelated items moving between reloads.
    names = list(icons)[:225]
    columns = math.ceil(math.sqrt(len(names)))
    sheet = Image.new("RGBA", (columns * 16, columns * 16))
    for i, name in enumerate(names):
        with Image.open(cache / name) as icon:
            sheet.paste(icon.convert("RGBA"), (16 * (i % columns), 16 * (i // columns)))
    data = png_bytes(sheet)
    write_changed(target, data)
    metadata = dict(sha256=hashlib.sha256(data).hexdigest(), files=icons, slots=names)
    write_changed(manifest, (json.dumps(metadata, indent=2, ensure_ascii=True) + "\n").encode())


def sync_lucky_block(pack):
    """Migrate only the stock coin or a previously generated block face."""
    target = pack / TEXTURES / part_name(35, "end")
    template = OVERLAY / TEXTURES / part_name(35, "end")
    if pack == OVERLAY:
        return True
    previous = pack / TEXTURES / "name_35_donotuse/block.sha256"
    known = {OLD_COIN_SHA256, hashlib.sha256(template.read_bytes()).hexdigest()}
    if previous.is_file():
        known.add(previous.read_text(encoding="ascii").strip())
    if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest() not in known:
        return False
    texture = pack / "assets/minecraft/textures/block/lucky_block.png"
    data = png_bytes(lucky_block_face(texture)) if texture.exists() else template.read_bytes()
    write_changed(target, data)
    write_changed(previous, (hashlib.sha256(data).hexdigest() + "\n").encode("ascii"))
    return True


def placeholder_variant(stock):
    alternate = stock.copy()
    for y, inner in ((3, 4), (17, 16)):
        alternate.putpixel((0, y), stock.getpixel((0, inner)))
    return alternate


def epic_variants(number):
    pair = ("middle", "middle_alt")
    return pair + ("middle_c", "middle_d") if number == 28 else pair


FLAG_PARTS = ("middle_left", "middle", "middle_alt", "middle_right", "middle_exit")


def flag_middle(pack):
    """Keep the original two unequal transitions in order. Only the side strips repeat."""
    root = pack / TEXTURES
    files = [root / part_name(29, part) for part in FLAG_PARTS]
    if not any(files[i].exists() for i in (0, 3, 4)):
        return (0, 0, 0)  # Older custom packs still use two interchangeable tiles.
    tiles = []
    for path in files:
        with Image.open(path) as image:
            tiles.append(image.convert("RGBA"))
    left, first, second, right, tail = tiles
    width = sum(t.width for t in tiles)
    if len({t.height for t in tiles}) != 1 or left.width != right.width:
        raise ValueError("Frame 29 needs matching heights and equal left/right repeat widths")
    if width > 256 or left.height > 256:
        raise ValueError("Frame 29 must fit the 256px font atlas")
    sheet = Image.new("RGBA", (width, left.height))
    x = 0
    for tile in tiles:
        sheet.paste(tile, (x, 0))
        x += tile.width
    write_changed(root / "name_frame_tiles/29_epic.png", png_bytes(sheet))
    return left.width, first.width + second.width, tail.width


def epic_middle(pack, number, stock):
    """Keep each tile editable. The font samples one horizontal atlas strip."""
    folder = pack / TEXTURES
    a = folder / part_name(number, "middle")
    with Image.open(a) as image:
        primary = image.convert("RGBA")
    art = EPIC_ART.get(number)
    original = art and a.read_bytes() == png_bytes(art("middle"))
    variants = epic_variants(number)
    w, h = primary.size
    if w * len(variants) > 256 or h > 256:
        raise ValueError(f"{a}: all tiles must fit the 256px font atlas")
    sheet = Image.new("RGBA", (len(variants) * w, h))
    sheet.paste(primary, (0, 0))
    for index, part in enumerate(variants[1:], 1):
        path = folder / part_name(number, part)
        if original and (not path.exists() or path.read_bytes() == png_bytes(placeholder_variant(stock))):
            write_changed(path, png_bytes(art(part)))
        elif not path.exists():
            alternate = placeholder_variant(primary) if primary == stock else primary
            write_changed(path, png_bytes(alternate))
        with Image.open(path) as image:
            tile = image.convert("RGBA")
        if tile.size != primary.size:
            # Keep resized work in progress intact on disk.
            print(f"{path.name}: expected {w}x{h}, using the primary tile until sizes match")
            tile = primary
        sheet.paste(tile, (index * w, 0))
    name = f"name_frame_tiles/{number}_epic.png"
    write_changed(folder / name, png_bytes(sheet))
    return name


def tab_light(pack, frames, widths, count):
    """Pixel data for the ASCII pass, which cannot bind the frame font atlas."""
    def sprite(index):
        provider = frames[COUNT + index]
        source = pack / "assets/skywars2/textures" / provider["file"].split(":")[1]
        with Image.open(source) as image:
            return image.convert("RGBA")

    def table(name, values):
        rows = [", ".join(f"0x{v:08x}u" for v in values[i:i+8]) for i in range(0, len(values), 8)]
        return f"const uint {name}[{len(values)}] = uint[{len(values)}](\n    " + ",\n    ".join(rows) + ");\n"

    def packed(indices, bits):
        step = 32 // bits
        return [sum(int(v) << (j * bits) for j, v in enumerate(indices[i:i+step]))
                for i in range(0, len(indices), step)]

    layouts, palette, cells = [], [], []
    for i in range(16, 31):
        provider = frames[COUNT + i]
        h = provider["height"]
        image = sprite(i)
        scale = max(1, image.height // h) if i == 30 else 1
        image = image.resize((widths[i]*scale, h*scale), Image.Resampling.NEAREST)
        # One pixel above and below the 8px ASCII cell, including descenders.
        top = (provider["ascent"] - 8) * scale
        colors, indices = {}, []
        for y in range(top, top + 10*scale):
            for x in range(image.width):
                rgba = image.getpixel((x, y)) if 0 <= y < image.height else (0, 0, 0, 0)
                indices.append(colors.setdefault(rgba, len(colors)))
        # Per-frame indexing keeps even the 4x resolution of frame 31 exact
        # without putting thousands of individual constants into every GUI shader.
        bits = max(1, (len(colors) - 1).bit_length())
        layouts.append(f"ivec4({len(palette)}, {len(cells)}, {bits}, {32 // bits})")
        palette.extend(int.from_bytes(bytes(c), "little") for c in colors)
        cells.extend(packed(indices, bits))
    reel = sprite(34)
    masks = []
    for n in range(count):
        x, y = n % (reel.width // 16) * 16, n // (reel.width // 16) * 16
        # The reel and nickname use separate atlases. Do not guess the colour
        # under an icon. Mark occupied tiles including its bilinear fringe.
        tile = reel.crop((x, y, x + 16, y + 16)).getchannel("A")
        masks.append(sum(1 << (j*4+i) for j in range(4) for i in range(4)
                         if tile.crop((4*i-1, 4*j-1, 4*i+5, 4*j+5)).getbbox()))
    source = "// Generated by sync_name_frame_parts.py from the active pack.\n"
    source += "const ivec4 TabLayout[15] = ivec4[15](\n    " + ",\n    ".join(layouts) + ");\n"
    source += table("TabPalette", palette) + table("TabCells", cells)
    source += table("TabOccupied", packed(masks or [0], 16))
    write_changed(pack / WIDTHS.with_name("tab_light.glsl"), source.encode("ascii"))


def epic_spacing(pack, widths, flag=(0, 0, 0)):
    # NameFrames.epicSpace uses the same offsets. Width changes only require
    # a pack sync, even for name tags whose suffix is a separate team field.
    advances = {}
    for index, columns in enumerate(widths[26:31]):
        period = columns // len(epic_variants(27 + index))
        fixed = 0
        if index == 2 and flag[0]:
            period, transition, tail = flag
            fixed = transition + tail
        for span in range(256):
            extra = max(0, fixed - span) + (-max(0, span - fixed)) % period
            right = (extra + 1) // 2
            for phase, shift in enumerate((extra, -right, right)):
                advances[chr(0xe800 + (index * 3 + phase) * 256 + span)] = shift
    font = dict(providers=[dict(type="space", advances=advances)])
    write_changed(pack / FONT.with_name("epic_spacing.json"),
                  (json.dumps(font, ensure_ascii=True, indent=2) + "\n").encode("ascii"))


def common_part(stock_parts, i, part, *, previous=False, faceted=False):
    if part == 1:
        left = metal_cap(stock_parts[0][i], False, previous=previous, faceted=faceted)
        right = metal_cap(stock_parts[2][i], True, previous=previous, faceted=faceted)
        return metal_middle(i, left, right, faceted=previous or faceted)
    return metal_cap(stock_parts[part][i], part == 2, previous=previous, faceted=faceted)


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


def sync(pack, *, server_metrics=False):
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
        owned.add((f"skywars2:font/{sheets[part].name}", codes[:LEGACY_COUNT]))
        for number, code in enumerate(codes, 1):
            name = part_name(number, stem)
            old_name = f"name_frames/{number:02}/{stem}.png"
            target = pack / TEXTURES / name
            previous = pack / TEXTURES / old_name
            owned.add(("skywars2:font/" + name, code))
            if part == 1 and 27 <= number <= 31:
                owned.add((f"skywars2:font/name_frame_tiles/{number}_epic.png", code))
            owned.add(("skywars2:font/" + old_name, code))
            if previous.is_file():
                legacy[name] = previous.read_bytes()
                if target.exists() and target.read_bytes() != legacy[name]:
                    raise ValueError(f"Different frame copies: {previous} and {target}. Resolve before syncing.")

    # Only migrate the unmodified stock shader that used to recolour the caps.
    fragment = pack / FRAGMENT
    if fragment.exists() and hashlib.sha256(fragment.read_text(encoding="utf-8").encode()).hexdigest() == OLD_FRAGMENT_SHA256:
        write_changed(fragment, (UPDATES / "new_drop_grid_2026_12_27" / FRAGMENT).read_bytes())
    frames, spaces, middle_widths = [], {}, []
    cap_widths = {"start": [], "end": []}
    middle_centers = {}
    frame_ink = []
    frame31_scale = 1
    flag = (0, 0, 0)
    finishes = [0] * 16
    animated = [0] * (COUNT - 31)
    reel_count = 0
    sync_reel(pack)
    cube_enabled = sync_lucky_block(pack)
    stock_parts = [split_sheet(SOURCE / sheet) for sheet in sheets]
    for part, sheet in enumerate(sheets):
        source = pack / sheet if (pack / sheet).exists() else SOURCE / sheet
        originals = stock_parts[part]
        tiles = None
        for i in range(COUNT):
            name = part_name(i + 1, PARTS[part])
            target = pack / TEXTURES / name
            if not target.exists():
                if name not in legacy and i < LEGACY_COUNT and tiles is None:
                    tiles = split_sheet(source)
                target.parent.mkdir(parents=True, exist_ok=True)
                with target.open("xb") as stream:
                    if name in legacy:
                        stream.write(legacy[name])
                    elif i >= LEGACY_COUNT:
                        stream.write(png_bytes(legendary_sprite(i + 1, part)))
                    else:
                        tiles[i].save(stream, format="PNG")
            if i < 16:
                previous = [png_bytes(originals[i]), png_bytes(common_part(stock_parts, i, part, previous=True)),
                            png_bytes(common_part(stock_parts, i, part, faceted=True))]
                if part != 1:
                    previous.append(png_bytes(metal_cap(originals[i], part == 2, legacy=True)))
                stock = common_part(stock_parts, i, part)
                if name not in legacy and target.read_bytes() in previous:
                    write_changed(target, png_bytes(stock))
            elif (i == 29 and part != 1 and name not in legacy
                  and hashlib.sha256(target.read_bytes()).hexdigest() in OLD_PRISONER_CAPS[PARTS[part]]):
                write_changed(target, png_bytes(prisoner_sprite(PARTS[part])))
            elif i + 1 in EPIC_ART and name not in legacy and target.read_bytes() == png_bytes(originals[i]):
                write_changed(target, png_bytes(EPIC_ART[i + 1](PARTS[part])))
            elif i >= 31:
                stock = legendary_sprite(i + 1, part)
                if i < LEGACY_COUNT and name not in legacy and target.read_bytes() == png_bytes(originals[i]):
                    write_changed(target, png_bytes(stock))
            if part == 1 and 26 <= i < 31:
                if i == 28:
                    flag = flag_middle(pack)
                name = "name_frame_tiles/29_epic.png" if i == 28 and flag[0] else epic_middle(pack, i + 1, originals[i])
                target = pack / TEXTURES / name
            with Image.open(target) as image:
                w, h = image.size
                alpha = image.convert("RGBA").getchannel("A")
                bounds = alpha.getbbox()
                visible = alpha.point(lambda a: 255 if a >= 26 else 0).getbbox()
                if part == 1 and 16 <= i < 31:
                    # Ignore low-alpha advance markers that the text shader discards.
                    if visible:
                        middle_centers[i] = ((visible[1] + visible[3] + 1) // 2, h)
                if i == 30:
                    # Card has a 16x20 start, two 16x20 motifs and a square end.
                    # Keep high-resolution texels in the atlas. Bitmap advances
                    # and the repeat period are measured in logical font pixels.
                    logical = ((16, 20), (32, 20), (16, 16))[part]
                    scale = w // logical[0]
                    if scale > 1 and (w, h) == (logical[0] * scale, logical[1] * scale):
                        w, h = logical
                        if bounds:
                            bounds = (*bounds[:2], int(bounds[2] / scale + 0.5), bounds[3])
                        if part == 1:
                            frame31_scale = scale
                            if visible:
                                center = (visible[1] + visible[3] + scale) // (2 * scale)
                                middle_centers[i] = (center, h)
                if i < 16:
                    # Only clip stock caps. Baked metallic strips use normal stretching,
                    # never the old one-pixel gradient shader (bit 2).
                    if image.size == stock.size and image.convert("RGBA").tobytes() == stock.tobytes():
                        finishes[i] |= 1 << part
                elif i == 34 and part == 1 and w == h and w % 16 == 0 and w <= 240:
                    # Square glyphs keep a 20px on-screen width at any reel resolution.
                    alpha = image.convert("RGBA").getchannel("A")
                    reel_count = sum(alpha.crop((x, y, x+16, y+16)).getbbox() is not None
                                     for y in range(0, h, 16) for x in range(0, w, 16))
                    if math.ceil(math.sqrt(reel_count)) != w // 16:
                        raise ValueError(f"{target}: missing reel icons")
                    animated[i - 31] |= 1 << part
                    if bounds:
                        bounds = (*bounds[:2], int(bounds[2] * 20 / h + 0.5), bounds[3])
                    w, h = 20, 20
                elif i == 34 and part == 2:
                    if cube_enabled and image.size == (16, 20):
                        animated[i - 31] |= 1 << part
                elif i >= 31 and image.size == stock.size and image.convert("RGBA").tobytes() == stock.tobytes():
                    animated[i - 31] |= 1 << part
                # Animated fragments can appear anywhere in the glyph quad.
                if visible and (i < 31 or i == 32):
                    frame_ink.append((visible[1] * h / image.height, visible[3] * h / image.height))
                else:
                    frame_ink.append((0, h))
            # At 1:1 scale the bitmap provider advances one pixel past the last
            # nontransparent column. Trailing transparent columns do not count.
            spaces[chr(0xe300 + part * 0x100 + i)] = -((bounds[2] if bounds else 0) + 1)
            if part == 1:
                middle_widths.append(w)
            else:
                cap_widths[PARTS[part]].append(w)
                spaces[chr((0xe600 if part == 0 else 0xe700) + i)] = max(0, w - 16)
                if part == 0:
                    spaces[chr(0xec00 + i)] = -max(0, w - 16)
                narrow_shift = max(0, 16 - w) // 2
                spaces[chr((0xe800 if part == 0 else 0xe900) + i)] = narrow_shift
                spaces[chr((0xea00 if part == 0 else 0xeb00) + i)] = -narrow_shift
            frames.append(dict(type="bitmap", file="skywars2:font/" + name, height=h,
                               ascent=min(h, 14 + (h - 20) // 2),
                               chars=[chr(0xe000 + part * 0x100 + i)]))

    # GlyphBitmap.getTop() is 7 - ascent. Centre the middle on the 8px
    # nickname including shadow and preserve the relative offsets of both caps.
    for i, (center, height) in middle_centers.items():
        for part in range(3):
            provider = frames[part * COUNT + i]
            h = provider["height"]
            provider["ascent"] = min(h, 3 + center + (h - height) // 2)

    # The prefix starts the middle at x=7 and the left cap at x=1.
    for i, width in enumerate(middle_widths):
        if i < 16 and finishes[i] == 7:
            # One pixel under each cap, without changing the nickname's advance.
            spaces[chr(0xe800 + i)] = -2
            spaces[chr(0xea00 + i)] = 2
            spaces[chr(0xeb00 + i)] = 1
            spaces[chr(0xe900 + i)] = -1
            continue
        flush = 16 <= i < 31 or i == 34
        if not flush and width != 2:
            continue
        # Both gradients and repeated tiles join the caps edge to edge.
        overlap = 0 if flush else 1
        left_shift = spaces[chr(0xe800 + i)]
        padding = cap_widths["start"][i] + left_shift - 6 - overlap
        spaces[chr(0xe600 + i)] = padding
        spaces[chr(0xec00 + i)] = -padding
        spaces[chr(0xeb00 + i)] = 9 - overlap
        spaces[chr(0xe900 + i)] = overlap - 9
        spaces[chr(0xe700 + i)] = max(0, cap_widths["end"][i] - (6 if flush else 8))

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
    include += "const int FrameFinishes[16] = int[16](" + ", ".join(str(bits & 5) for bits in finishes) + ");\n"
    include += f"const int AnimatedParts[{len(animated)}] = int[{len(animated)}](" + ", ".join(map(str, animated)) + ");\n"
    include += f"const int ReelCount = {reel_count};\n"
    include += "const ivec3 FlagWidths = ivec3(%d, %d, %d);\n" % flag
    include += f"const int Frame31Scale = {frame31_scale};\n"
    if server_metrics:
        # Tab rows are 9px apart. Store the union of visible pixels for each
        # frame in server resources, including full animated quads and the
        # nickname's shadow. A custom client pack cannot report these to a server.
        extents = []
        for i in range(COUNT):
            parts = [part * COUNT + i for part in range(3)]
            y = [7 - frames[k]["ascent"] for k in parts]
            top = min(0, math.floor(min(a + frame_ink[k][0] for a, k in zip(y, parts))))
            # The single tip of Gem's top ornament may share a pixel with the previous row.
            if i + 1 == 22:
                top = min(0, top + 1)
            bottom = max(8, math.ceil(max(a + frame_ink[k][1] for a, k in zip(y, parts))))
            extents.append([top, bottom])
        target = UPDATES.parents[1] / "src/main/resources/skywars2/name_frame_bounds.json"
        write_changed(target, ("[\n  " + ",\n  ".join(map(str, extents)) + "\n]\n").encode("ascii"))
    write_changed(pack / WIDTHS, include.encode("ascii"))
    tab_light(pack, frames, middle_widths, reel_count)
    epic_spacing(pack, middle_widths, flag)
    sync_frame_models(SOURCE if pack == OVERLAY.resolve() else pack, pack)
    if pack != OVERLAY.resolve():  # The source overlay already owns items.json.
        sync_frame_sprites(pack)
    remove_old_sheets(pack, sheets)
    print(f"{len(frames)} frame parts, {len(spaces)} spacing values in {pack}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, default=OVERLAY)
    parser.add_argument("--server-metrics", action="store_true", help="Export visible TAB row bounds for the server build")
    args = parser.parse_args()
    if args.pack != OVERLAY and not (args.pack / FONT).is_file():
        parser.error("--pack must point to an existing resource pack with name_frames.json")
    sync(args.pack, server_metrics=args.server_metrics)
