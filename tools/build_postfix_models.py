"""Build menu icon quads from the same bitmap cells and Unihex glyphs as player suffixes."""
import argparse
import io
import json
import re
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "resourcepack_template/updates/postfix_icons_2026_12_29/assets"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=True, indent=2) + "\n", encoding="utf-8")


def quad(left, top, right, bottom, layer, uv, tinted):
    face = {"uv": [round(x, 7) for x in uv], "texture": "#" + layer}
    if tinted:
        face["tintindex"] = 0
    return {"from": [round(left, 6), round(16-bottom, 6), 8],
            "to": [round(right, 6), round(16-top, 6), 8], "shade": False,
            "faces": {"south": face}}


def compile_icons(pack, jar, unifont):
    source = (ROOT / "src/main/java/me/skywars2/game/gui/LbcCosmetics.java").read_text("utf-8")
    suffixes = json.loads("[" + re.search(r'String\[\] SUFFIX=\{([^}]+)};', source)[1] + "]")[1:]
    assert len(suffixes) == 29
    with zipfile.ZipFile(unifont) as font:
        rows = font.read(next(p for p in font.namelist() if p.endswith(".hex"))).decode().splitlines()
    needed = set("".join(suffixes))
    hexes = {chr(int(c, 16)): bits for c, bits in (s.split(":") for s in rows) if chr(int(c, 16)) in needed}
    bitmaps, sprites = {}, {}
    with zipfile.ZipFile(jar) as vanilla:
        fonts = [json.loads((pack / "assets/minecraft/font/default.json").read_bytes()),
                 json.loads(vanilla.read("assets/minecraft/font/include/default.json"))]
        for font in fonts:
            for entry in font["providers"]:
                if entry["type"] != "bitmap" or not needed.intersection("".join(entry["chars"])):
                    continue
                resource = entry["file"].removesuffix(".png")
                path = "assets/" + entry["file"].replace(":", "/textures/")
                raw = (pack/path).read_bytes() if (pack/path).exists() else vanilla.read(path)
                img = Image.open(io.BytesIO(raw)).convert("RGBA")
                layer = Path(path).stem
                sprites[layer] = {"type": "minecraft:single", "resource": resource,
                                  "sprite": "skywars2:item/postfix/" + layer}
                grid = entry["chars"]
                width, height = img.width // len(grid[0]), img.height // len(grid)
                for y, row in enumerate(grid):
                    for x, char in enumerate(row):
                        if char not in needed and char != "█":
                            continue
                        x0, y0 = x*width, y*height
                        a, b, c, d = img.crop((x0, y0, x0+width, y0+height)).getbbox()
                        uv = [(x0+a)*16/img.width, (y0+b)*16/img.height,
                              (x0+c)*16/img.width, (y0+d)*16/img.height]
                        bitmaps.setdefault(char, (layer, uv, c-a, d-b))

    def pieces(text):
        cursor = 0
        for char in text:
            if char in bitmaps:
                layer, uv, w, h = bitmaps[char]
                # Vanilla ASCII is 8px tall. Unihex uses twice its pixel density.
                unit = 2 if layer == "ascii" else 1
                yield cursor, 0, cursor + w*unit, h*unit, layer, uv
                cursor += (w+1)*unit
            else:
                # Unihex glyphs have no PNG; draw their exact horizontal runs with
                # the solid white block cell from the already loaded ASCII sheet.
                mask = hexes[char]
                digits = len(mask) // 16
                layer, uv, _, _ = bitmaps["█"]
                for y in range(16):
                    bits = format(int(mask[y*digits:(y+1)*digits], 16), f"0{digits*4}b")
                    for run in re.finditer("1+", bits):
                        yield cursor+run.start(), y, cursor+run.end(), y+1, layer, uv
                cursor += digits*4+2

    for i, text in enumerate(suffixes, 1):
        parts = list(pieces(text))
        left, top = min(p[0] for p in parts), min(p[1] for p in parts)
        w, h = max(p[2] for p in parts)-left, max(p[3] for p in parts)-top
        scale = (14 if i <= 16 else 16)/max(w, h)
        dx, dy = 8-(left+w/2)*scale, 8-(top+h/2)*scale
        elements = [quad(dx+x*scale, dy+y*scale, dx+r*scale, dy+b*scale, layer, uv, i <= 16)
                    for x, y, r, b, layer, uv in parts]
        textures = {p[4]: sprites[p[4]]["sprite"] for p in parts}
        textures["particle"] = textures[parts[0][4]]
        model = {"type": "minecraft:model", "model": f"skywars2:item/postfix/{i}"}
        if i <= 16:
            model["tints"] = [{"type": "minecraft:constant", "value": 0x55FFFF}]
        write(OUTPUT / f"skywars2/items/postfix/{i}.json", {"model": model})
        write(OUTPUT / f"skywars2/models/item/postfix/{i}.json",
              {"gui_light": "front", "textures": textures, "elements": elements})
    write(OUTPUT / "minecraft/atlases/items.json", {"sources": list(sprites.values())})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ("pack", "jar", "unifont"):
        parser.add_argument("--"+option, type=Path, required=True)
    compile_icons(**vars(parser.parse_args()))
