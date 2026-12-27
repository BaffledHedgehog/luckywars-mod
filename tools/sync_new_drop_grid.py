"""Merge the current item textures, measured glyph padding and local reward animation."""
from pathlib import Path
import argparse
import json
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "resourcepack_template/updates/new_drop_grid_2026_12_27/assets"
FORMS = ("rhombus", "cube", "sphere", "rod")
FIXED = ("new_year_gift_cage", "new_year_request", "new_year_ledality",
         *(f"name_frame_{i:02}" for i in range(1, 35)))
STRETCH = """    // The middle is drawn once, behind both caps. Only move the two
    // right vertices. Native camera-facing name tags use 0.025 blocks/px.
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 184) {
        float dx = float(checkColor.b - FrameWidths[checkColor.g - 150]);
        // FontTexture puts the left UV at +0.01 and right at -0.01
        // texels in its 256px atlas. GUI batches can start at any vertex.
        if (fract(UV0.x * 256.0) > 0.5) {
#ifdef IS_GUI
            gl_Position.x += ProjMat[0][0] * dx;
#else
            gl_Position.x += ProjMat[0][0] * (0.025 * dx);
#endif
        }
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#endif
        return;
    }
"""
ANIMATION = """#ifdef IS_GUI
    // New Drop reward. A single dialog supplies 24 coincident glyphs.
    if (checkColor.r == 255 && checkColor.g == 230 && checkColor.b >= 192 && checkColor.b < 216) {
        int frame = int(mod(floor(GameTime * 12000.0), 24.0));
        vertexColor = vec4(1.0, 1.0, 1.0, checkColor.b - 192 == frame ? Color.a : 0.0);
        return;
    }
#endif
"""


def encoded(obj):
    return json.dumps(obj, ensure_ascii=True, indent=2) + "\n"


def install(pack):
    assets = pack / "assets"
    changes = {}
    padding = {}
    icons = [f"lbc:item/santofact_{key}.png" for key in FORMS]
    icons += [f"skywars2:item/{key}.png" for key in FIXED]
    for index, file in enumerate(icons):
        namespace, path = file.split(":")
        model = assets / namespace / "models" / path.replace(".png", ".json")
        assert json.loads(model.read_bytes())["textures"]["layer0"] == file[:-4], model
        with Image.open(assets / namespace / "textures" / path) as image:
            assert image.width == image.height, file
            right = image.convert("RGBA").getchannel("A").getbbox()[2]
            advance = int(right * 16 / image.height + .5) + 1
            padding[chr(0xe200 + index)] = 21 - advance

    gui = "skywars2/font/new_drop_gui.json"
    canvas = (assets / gui).read_text(encoding="utf-8")
    for key, file in zip(FORMS, icons):
        canvas = canvas.replace(f"skywars2:font/new_drop/{key}.png", file)
    providers = json.loads(canvas)["providers"]
    assert all(any(p.get("file") == file for p in providers) for file in icons[:4])
    changes[gui] = canvas
    catalog = "skywars2/font/seasonal_catalog.json"
    current = json.loads((assets / catalog).read_bytes())["providers"]
    # Preserve unrelated providers. Each glyph now reads its item sprite directly.
    others = [p for p in current if p.get("file") not in icons[4:] + ["skywars2:font/seasonal_catalog.png"]]
    cells = [dict(type="bitmap", file=file, height=16, ascent=13, chars=[chr(0xe000+i)])
             for i, file in enumerate(icons[4:])]
    changes[catalog] = encoded(dict(providers=cells+others))
    labels = [dict(p, height=14, ascent=12) for p in providers+others
              if p.get("file", "").startswith("skywars2:font/new_drop/mode_")
              or p.get("file") == "skywars2:font/seasonal_quality.png"]
    assert len(labels) == 5
    labels.append(dict(type="space", advances=padding))
    changes["skywars2/font/new_drop_labels.json"] = encoded(dict(providers=labels))

    shader = "minecraft/shaders/core/text.vsh"
    text = (assets / shader).read_text(encoding="utf-8")
    if "#include <minecraft:globals.glsl>" not in text:
        text = text.replace("#include <minecraft:projection.glsl>",
                            "#include <minecraft:projection.glsl>\n#ifdef IS_GUI\n#include <minecraft:globals.glsl>\n#endif")
    anchor = "    ivec3 checkColor = ivec3(round(Color.rgb * 255.0));\n"
    if ANIMATION not in text:
        assert text.count(anchor) == 1 and "New Drop reward." not in text
        text = text.replace(anchor, anchor+ANIMATION)
    if STRETCH not in text:
        assert (assets / "skywars2/shaders/include/frame_widths.glsl").is_file()
        assert "FrameWidths[" not in text
        text = text.replace("#include <minecraft:projection.glsl>",
                            "#include <minecraft:projection.glsl>\n#include <skywars2:frame_widths.glsl>")
        text = text.replace(anchor, anchor+STRETCH)
    changes[shader] = text

    for lang in ("ru_ru", "en_us"):
        path = f"minecraft/lang/{lang}.json"
        source = json.loads((ROOT / "src/main/resources/assets/skywars2/lang" / f"{lang}.json").read_bytes())
        additions = {k:v for k,v in source.items() if k.startswith("skywars2.name_frame.category.")}
        previous = (assets / path).read_text(encoding="utf-8")
        old = json.loads(previous)
        assert "".join(additions.values()) == old["skywars2.name_frame.category"]
        additions.update({k:v for k,v in source.items() if k.startswith("skywars2.upgrader.success.")})
        assert all(old.get(k, v) == v for k,v in additions.items())
        for key in ("skywars2.upgrader.success", "skywars2.upgrader.roulette_chance"):
            previous = previous.replace(json.dumps(key)+": "+json.dumps(old[key]),
                                        json.dumps(key)+": "+json.dumps(source[key]))
            old[key] = source[key]
            additions[key] = source[key]
        changes[path] = previous
        missing = {k:v for k,v in additions.items() if k not in old}
        if missing:
            changes[path] = previous.rstrip()[:-1].rstrip() + ",\n" + encoded(missing)[2:]
            assert json.loads(changes[path]) == old | additions
        output = OUT / path
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(encoded(additions), encoding="utf-8")
    for path, data in changes.items():
        dest = assets / path
        if not dest.exists() or dest.read_text(encoding="utf-8") != data:
            dest.write_text(data, encoding="utf-8")
        if not path.startswith("minecraft/lang/"):
            output = OUT / path
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_text(data, encoding="utf-8")
    print("Direct font references:",len(icons),"crystal padding:",list(padding.values())[:4])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, required=True)
    install(parser.parse_args().pack.resolve(strict=True))
