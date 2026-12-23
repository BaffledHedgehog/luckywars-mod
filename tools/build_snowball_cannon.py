"""Create and validate an original Snowball Cannon model for Java Edition.

Reference for the palette and proportions: Re-Logic, Terraria, item 1319.
https://terraria.wiki.gg/wiki/Snowball_Cannon
https://terraria.wiki.gg/images/Snowball_Cannon.png
The reference is optional for validation. No sprite pixels are used as artwork.
"""
from __future__ import annotations

import argparse
from collections import Counter
import hashlib
from itertools import product
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "resourcepack_template/updates/snowball_cannon_2026_12_23/assets/lbc"
EVIDENCE = ROOT / "build/verification/snowball-cannon-2026-12-23"
REFERENCE_SHA = "7a0ab29d753e678a2a1efca39c1e23c574718d99dd6464db79d3187f52941f88"
PALETTE = dict(zip("knbtsoadjif", (
    "102025", "16303f", "295869", "85bbcf", "577771", "83a59e",
    "dee7e4", "98a6af", "b7c1c8", "dae2e7", "f1f4f5")))
RGB = {letter: tuple(bytes.fromhex(value)) for letter, value in PALETTE.items()}
NAME = "lbc:item/snowball_cannon"
SIZE = 64


def geometry():
    # +Z is the barrel, +Y is up. Coordinates denote solid unit cells.
    cells = {}

    def block(part, width, bottom, top, start, end):
        for xyz in product(range(-width, width), range(bottom, top), range(start, end)):
            cells[xyz] = part

    # Skeleton butt, padded heel and hollow diagonal strut.
    block("heel", 2, 2, 10, -5, -3)
    block("rail", 1, 8, 10, -3, 3)
    block("rail", 1, 2, 4, -3, 0)
    for i in range(5):
        block("brace", 1, 2 + i, 4 + i, -1 + i, 1 + i)
    block("sight", 1, 10, 11, -2, 1)
    block("sight", 1, 11, 12, -1, 0)
    block("grip", 1, 3, 7, 3, 5)
    block("grip", 1, 2, 4, 4, 6)
    block("trigger", 1, 4, 6, 6, 7)
    block("body", 2, 6, 10, 2, 13)
    block("keel", 1, 5, 6, 7, 12)
    # Frosted reservoir has a narrowed base, raised glass and a snow cap.
    block("socket", 2, 10, 11, 4, 9)
    block("glass", 3, 11, 15, 3, 10)
    block("cap", 2, 15, 16, 4, 9)
    block("clasp", 3, 7, 9, 5, 8)
    # Three staggered barrel ribs, stepped muzzle and recessed bore.
    block("barrel", 2, 6, 10, 12, 19)
    for z in (12, 14, 16):
        block("rib", 3, 6, 10, z, z + 1)
        block("rib", 2, 5, 11, z, z + 1)
        block("fin", 1, 11, 13 if z < 16 else 12, z, z + 1)
    block("muzzle", 3, 6, 10, 19, 21)
    block("muzzle", 2, 5, 11, 19, 21)
    for xyz in product(range(-1, 1), range(7, 9), range(17, 21)):
        del cells[xyz]
    return cells


def pigment(part, x, y, z, face):
    # Side panels on the two cheeks share the same longitudinal detail.
    flank = face in ("east", "west")
    if face == "down":
        return "n" if part in ("glass", "sight", "fin") else "k"
    if part == "glass":
        if face == "up":
            return "i" if z < 9 and x <= 1 else "t"
        if flank:
            return ("nbtttbn", "ntbtibn", "tijifit", "niffftn")[y - 11][z - 3]
        return ("nbtn", "btit", "tijf", "nift")[y - 11][min(3, abs(2*x+1)//2)]
    if part == "cap":
        return "f" if face == "up" else "i"
    if part == "sight" or part == "fin":
        if face == "up":
            return "t"
        return "b" if flank and y > 10 else "n"
    if part == "clasp":
        return ("nbn", "tft")[y - 7][z - 5] if flank else "b"
    if part == "muzzle" and face == "south":
        if x in (-1, 0) and y in (6, 9) or y in (7, 8) and x in (-2, 1):
            return "n"
        return "a" if y >= 9 else "o" if y >= 7 else "s"
    if part in ("rib", "muzzle", "barrel"):
        if z >= 17 and abs(x + .5) <= 1.5 and 6 <= y <= 9 and face != "south":
            return "n" if z == 20 else "k"
        if part == "barrel":
            return "k" if y < 8 or z == 16 else "s" if flank else "o"
        if face == "up":
            return "a"
        if flank:
            return ("kssoaa" if part == "muzzle" else "ksojtd")[y - 5]
        return "n" if part == "rib" else "s"
    if part == "body" and flank:
        return ("kkssskkkss", "ssoooossoo", "oaaajjoato", "aonbbbnajo")[y - 6][z - 2]
    if part == "socket":
        return "b" if face == "up" else "n"
    if part == "trigger":
        return "d" if y == 5 else "k"
    if face == "up":
        return "a" if part in ("body", "heel", "rail") else "o"
    if part == "heel":
        return "k" if y == 2 or face == "north" else ("s" if z == -5 else "o")
    if part == "grip":
        return "s" if (y + z) % 2 else "k"
    if part == "brace":
        return "o" if flank and z == y - 3 else "s"
    return "s" if y < 8 else "o"


# axis normal, direction, Minecraft UV coordinate axes and signs.
DIRECTIONS = {
    "north": (2, -1, 0, -1, 1, -1), "south": (2, 1, 0, 1, 1, -1),
    "east": (0, 1, 2, -1, 1, -1), "west": (0, -1, 2, 1, 1, -1),
    "up": (1, 1, 0, 1, 2, 1), "down": (1, -1, 0, 1, 2, -1),
}


def surface(cells):
    # Merge adjacent coplanar faces regardless of material. Each output
    # rectangle has solid backing. Colors live in UVs, not extra geometry.
    for face, (axis, sign, u, du, v, dv) in DIRECTIONS.items():
        planes = {}
        for point, part in cells.items():
            neighbor = list(point)
            neighbor[axis] += sign
            if tuple(neighbor) not in cells:
                planes.setdefault(point[axis], {})[du * point[u], dv * point[v]] = pigment(part, *point, face)
        for depth, plane in sorted(planes.items()):
            while plane:
                i, j = min(plane, key=lambda uv: uv[::-1])
                w = h = 1
                while (i + w, j) in plane and w < 10:
                    w += 1
                while all((i + a, j + h) in plane for a in range(w)) and h < 10:
                    h += 1
                tile = tuple("".join(plane.pop((i+a, j+b)) for a in range(w)) for b in range(h))
                lo = [0, 0, 0]
                hi = [0, 0, 0]
                for index, start, length, step in [(axis, depth, 1, 1), (u, i, w, du), (v, j, h, dv)]:
                    origin = 8 if index == 0 else 0
                    lo[index] = origin + min(start*step, (start+length-1)*step)
                    hi[index] = lo[index] + length
                yield tuple(lo), tuple(hi), face, tile


def transform(rotation, translation, scale):
    return {"rotation": rotation, "translation": translation, "scale": [scale]*3}


def generate():
    cells = geometry()
    panels = list(surface(cells))
    atlas = Image.new("RGB", (SIZE, SIZE), RGB["k"])
    uv = {}
    x = y = height = 0
    for tile in sorted({p[3] for p in panels}, key=lambda t: (-len(t), -len(t[0]), t)):
        w, h = len(tile[0]), len(tile)
        if x + w > SIZE:
            y += height + 1
            x = height = 0
        assert y + h <= SIZE
        for b, row in enumerate(tile):
            for a, code in enumerate(row):
                atlas.putpixel((x+a, y+b), RGB[code])
        uv[tile] = [n * 16 / SIZE for n in (x, y, x+w, y+h)]
        x += w + 1
        height = max(height, h)
    solids = {}
    for lo, hi, face, tile in panels:
        faces = solids.setdefault((lo, hi), {})
        assert face not in faces
        faces[face] = {"uv": uv[tile], "texture": "#cannon"}
    # The laser minigun faces +Z. Keep its first-person yaw and pitch,
    # centering on our receiver and grip. Minecraft mirrors left-hand poses.
    first = transform([-167.25, -14.25, 180], [-.6, 1.5, -3.1], .64)
    third = transform([0, 180, 0], [0, 2.4, -2.5], .68)
    model = {
        "credit": "Original 3D snow cannon. Palette reference: Terraria (Re-Logic), Snowball Cannon #1319.",
        "texture_size": [SIZE, SIZE], "textures": {"cannon": NAME, "particle": NAME},
        "display": {
            "firstperson_righthand": first, "firstperson_lefthand": first,
            "thirdperson_righthand": third, "thirdperson_lefthand": third,
            "gui": transform([-72, 44, 90], [0, -.5, 0], .63),
            "fixed": transform([-90, -45, -90], [0, -.5, 0], .62),
            "ground": transform([0, 90, 0], [0, 3, 0], .44),
            "head": transform([0, 90, 0], [0, 12, 0], .65),
        },
        "elements": [{"from": lo, "to": hi, "faces": faces} for (lo, hi), faces in solids.items()],
    }
    definition = {"model": {"type": "minecraft:model", "model": NAME}}
    assert {color for _, color in atlas.getcolors()} == set(RGB.values())
    return model, definition, atlas, cells


def snow_icon():
    # Minecraft 26.3, actual inventory snow_block on the private HUD at
    # GUI scale 3. Quantize the measured top/left/right face lighting to 9 px.
    colors = ("ffffff", "f7fefe", "f0fdfd", "a5a5a5", "a0a5a5",
              "9ca4a4", "666666", "636666", "606565")
    icon = Image.new("RGBA", (9, 9))
    rows = ("...100...", ".0020200.", "311010207",
            "345000286", "343536788", "443437667",
            "345436786", ".4443676.", "...357...")
    for y, row in enumerate(rows):
        for x, symbol in enumerate(row):
            if symbol != ".":
                icon.putpixel((x, y), (*bytes.fromhex(colors[int(symbol)]), 255))
    return icon


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--reference", type=Path)
    args = parser.parse_args()
    model, definition, atlas, cells = generate()
    if args.reference:
        assert hashlib.sha256(args.reference.read_bytes()).hexdigest() == REFERENCE_SHA
        source = Image.open(args.reference).convert("RGBA")
        assert {pix[:3] for _, pix in source.getcolors() if pix[3]} == set(RGB.values())
    for directory, data in (("items", definition), ("models/item", model), ("textures/item", atlas)):
        is_image = data is atlas
        target = ASSETS / directory / ("snowball_cannon.png" if is_image else "snowball_cannon.json")
        if not is_image:
            payload = json.dumps(data, indent=2) + "\n"
        if not args.check:
            target.parent.mkdir(parents=True, exist_ok=True)
            if is_image:
                atlas.save(target)
            else:
                target.write_text(payload, encoding="utf-8", newline="\n")
        if is_image:
            check = Image.open(target)
            assert check.size == atlas.size and check.mode == atlas.mode and check.tobytes() == atlas.tobytes()
        else:
            assert target.read_text("utf-8") == payload
    icon = snow_icon()
    glyph = ASSETS / "textures/font/snow_block_ammo.png"
    if not args.check:
        glyph.parent.mkdir(parents=True, exist_ok=True)
        icon.save(glyph)
    baked = Image.open(glyph)
    assert baked.size == icon.size and baked.mode == icon.mode and baked.tobytes() == icon.tobytes()
    coverage = Counter()
    for element in model["elements"]:
        start, end = element["from"], element["to"]
        assert all(-16 <= a < b <= 32 for a, b in zip(start, end))
        for side in element["faces"]:
            axis, sign, *_ = DIRECTIONS[side]
            ranges = [range(a, b) for a, b in zip(start, end)]
            ranges[axis] = [start[axis] if sign < 0 else end[axis] - 1]
            for x, y, z in product(*ranges):
                coverage[((x-8, y, z), side)] += 1
    expect = Counter()
    for p in cells:
        for side, (axis, sign, *_) in DIRECTIONS.items():
            neighbor = list(p)
            neighbor[axis] += sign
            if tuple(neighbor) not in cells:
                expect[p, side] += 1
    assert coverage == expect
    # Ensure all protrusions, including the sights and stock, touch the body.
    reached = set()
    queue = [next(iter(cells))]
    while queue:
        p = queue.pop()
        if p in reached:
            continue
        reached.add(p)
        for axis, sign, *_ in DIRECTIONS.values():
            neighbor = list(p)
            neighbor[axis] += sign
            if tuple(neighbor) in cells:
                queue.append(tuple(neighbor))
    assert reached == set(cells)
    assert all((-1-x, y, z) in cells for x, y, z in cells)
    assert all((0, 7, z) not in cells for z in range(17, 21))
    receipt = {"id": "lbc:snowball_cannon", "texture": atlas.size, "palette": sorted(PALETTE.values()),
               "referenceSha256Verified": REFERENCE_SHA if args.reference else None,
               "reference": "https://terraria.wiki.gg/images/Snowball_Cannon.png",
               "connectedSolidCells": len(cells), "exteriorSurfaceArea": len(coverage),
               "quads": sum(len(e["faces"]) for e in model["elements"]),
               "displayContexts": list(model["display"]), "internalOrDuplicateFaces": 0}
    EVIDENCE.mkdir(exist_ok=True, parents=True)
    (EVIDENCE / "geometry.json").write_text(json.dumps(receipt, indent=2), encoding="utf-8")
    print(receipt)


if __name__ == "__main__":
    main()
