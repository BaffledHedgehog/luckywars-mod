"""Merge the current item textures, measured glyph padding and local reward animation."""
from pathlib import Path
import argparse
import hashlib
import io
import json
from PIL import Image
from sync_name_frame_parts import COUNT, start_texture

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "resourcepack_template/updates/new_drop_grid_2026_12_27/assets"
FORMS = ("rhombus", "cube", "sphere", "rod")
REQUEST = "skywars2:font/new_drop/lucky_block.png"
LEDALITY = "skywars2:font/new_drop/ice_crystal_small.png"
DISCONNECT = "skywars2:item/new_year_disconnect.png"
IGOR = "skywars2:item/new_year_suffix_30.png"
GINGERBREAD = "lbc:item/gingerbread.png"
# Larger originals remain on item quads. Bitmap glyph textures have a 256px atlas limit.
EXTRA = ("minecraft:block/dirt.png", "minecraft:item/brown_dye.png", "lbc:item/poop_ball.png",
         "skywars2:font/new_drop/suffix_31.png", "skywars2:font/new_drop/suffix_32.png",
         "skywars2:item/new_year_suffix_33.png")
FIXED = ("skywars2:item/new_year_gift_cage.png", REQUEST, LEDALITY)
REEL_OVERLAP = """            // Carry the last half-slot under the spinning block, without
            // changing the font advances or the position of the nickname.
            if (index == 3 && (AnimatedParts[3] & 4) != 0 && fract(UV0.x * 256.0) > 0.5) {
#ifdef IS_GUI
                gl_Position.x += ProjMat[0][0] * 8.0;
#else
                gl_Position.x += ProjMat[0][0] * (0.025 * 8.0);
#endif
            }
"""
LEGEND = """    // Legendary ornaments use the same local coordinates at every GUI scale.
    if (checkColor.r == 255 && checkColor.g == 252 && checkColor.b >= 224 && checkColor.b < 232) {
        int side = checkColor.b - 224;
        if ((AnimatedParts[side / 2] & ((side & 1) == 0 ? 1 : 4)) != 0) {
            frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), float(4 + side));
        }
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#endif
        return;
    }
    if (checkColor.r == 254 && checkColor.g >= 181 && checkColor.g < 185) {
        int index = checkColor.g - 181;
        if ((AnimatedParts[index] & 2) != 0) {
            int tag = index == 3 ? 4 + ReelCount : index + 1;
            frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), float(tag*256 + checkColor.b));
        }
    }
"""
FRAME_ICONS = tuple(start_texture(i) + ".png" for i in range(1, COUNT + 1))
ROD = "skywars2:font/new_drop/end_rod.png"
BOWL = "minecraft:item/bowl.png"
REEL_LEGEND = LEGEND.replace("            int tag =", REEL_OVERLAP + "            int tag =")


def merge_gradient(text, *, vertex):
    """Upgrade only the unedited two-stop block, keeping unrelated shader changes."""
    if vertex:
        block, anchor = GRADIENT_VERTEX, STRETCH
        marker = "    // A two-column middle stores"
        previous = "1cce82705ce324c4ced130a89a8889b9c538359345dc0c1e9bfb427d53beaf07"
    else:
        block, anchor = GRADIENT_FRAGMENT, "    if (frameSurface.z > 3.5) texColor = animatedFrame"
        marker = "    if (frameSurface.z < -0.5)"
        previous = "83aed18ae42fc12390a065265f14e3d80e049e945ac979c2d3e913d96e5977e8"
    if block in text:
        return text
    if text.count(anchor) != 1:
        raise ValueError("Missing or ambiguous name frame shader anchor")
    end = text.index(anchor)
    start = text.find(marker)
    if start < 0:
        start = end
    elif hashlib.sha256(text[start:end].encode()).hexdigest() not in (
            previous, "620e203efe593f3eef06275ed7f422937588b2da5e2a858600d16ac0dc6eb914"):
        raise ValueError("Preserve customized name frame gradient shader. Merge manually.")
    return text[:start] + block + text[end:]


EPIC_VERTEX = """    // Epic frames 27..31 use complete repeats. Round the quad up to the
    // same complete tile count as the pack's epic spacing advances.
    if (checkColor.r == 254 && checkColor.g >= 176 && checkColor.g <= 180) {
        int columns = FrameWidths[checkColor.g - 150];
        bool fourTiles = checkColor.g == 177;
        int period = max(1, columns / (fourTiles ? 4 : 2));
        int extra = (period - checkColor.b % period) % period;
        bool flags = checkColor.g == 178 && FlagWidths.x > 0;
        if (flags) {
            int fixedWidth = FlagWidths.y + FlagWidths.z;
            int stepWidth = max(1, FlagWidths.x);
            int repeats = (max(0, checkColor.b - fixedWidth) + stepWidth - 1) / stepWidth;
            extra = fixedWidth + repeats * stepWidth - checkColor.b;
        }
        float u = UV0.x * 256.0;
        float side = step(0.5, fract(u));
        float dx = side * float(extra);
#ifdef IS_GUI
        gl_Position.x += ProjMat[0][0] * dx;
#else
        gl_Position.x += ProjMat[0][0] * (0.025 * dx);
#endif
        // The extra phase gives different name widths different stable patterns.
        float x = side * float(checkColor.b + extra) + float((checkColor.b & 31) * period);
        // Move into atlas texels only after positioning the glyph in font pixels.
        if (checkColor.g == 180) {
            columns *= Frame31Scale;
            period *= Frame31Scale;
            x *= float(Frame31Scale);
        }
        // Store the variant flag above the period byte, still in (-0.5, 0).
        int tag = period + (fourTiles ? 256 : 0);
        frameSurface = vec3(x, floor(u) - side * float(columns - 1), -float(tag) / 1024.0);
        // Negative atlas origins identify the ordered strip without reserving another glyph.
        if (flags) {
            float span = float(checkColor.b + extra);
            frameSurface = vec3(side * span, -1.0 - frameSurface.y, -span / 1024.0);
        }
    }
"""
EPIC_FRAGMENT = """    if (frameSurface.z < 0.0 && frameSurface.z > -0.5) {
        int tag = int(round(-frameSurface.z * 1024.0));
        int pixel = int(floor(frameSurface.x));
        int x;
        if (frameSurface.y < 0.0) {
            int width = max(1, FlagWidths.x);
            int transition = FlagWidths.y;
            int tail = tag - FlagWidths.z;
            int left = ((tail - transition) / width + 1) / 2 * width;
            int local = pixel - left;
            // Repeat stripes on the left and stars on the right, with each join drawn once.
            int column = pixel < left ? pixel % width
                : local < transition ? width + local
                : pixel < tail ? width + transition + (local - transition) % width
                : 2 * width + transition + pixel - tail;
            x = int(round(-1.0 - frameSurface.y)) + column;
        } else {
            int period = tag & 255;
            uint phase = uint((pixel / period) & 31);
            uint variant = (0x69b4d2c9u >> phase) & 1u;
            if (tag >= 256) variant |= ((0xbae69894u >> phase) & 1u) << 1u;
            x = int(round(frameSurface.y)) + int(variant) * period + pixel % period;
        }
        int y = int(texCoord0.y * float(textureSize(Sampler0, 0).y));
        texColor = texelFetch(Sampler0, ivec2(x, y), 0);
    }
"""


def merge_epic_repeat(source, vertex):
    snippet = EPIC_VERTEX if vertex else EPIC_FRAGMENT
    anchor = GRADIENT_VERTEX if vertex else GRADIENT_FRAGMENT
    if snippet in source:
        return source
    if source.count(anchor) != 1:
        raise ValueError("Check custom name frame shading before installing epic repeats")
    marker = "    // Epic frames 27..31" if vertex else "    if (frameSurface.z < 0.0 && frameSurface.z > -0.5)"
    previous = (
        "e3a4c49aba6c2361ff5954f6d46452b0c251565cfdb95e84efbe90d5c0847f46",
        "8c485a46e40b88b6edfa026784e7fd8e24cadaa56909e69ff0fc30ec34ebb52b",
        "a41cb23de8095f7e58d5eede9190d1b71a48759804579427e0e5750808ceda0e",
    ) if vertex else (
        "4cf447448f701a2ad32d872c6078c9485a4adc0292b27f9b41ec67924328bce9",
        "bc57d2004bec5252b205ad04f59b58ade8c3194ba010adb816f1a2c1464a1d43",
    )
    end = source.index(anchor)
    start = source.find(marker)
    if start < 0:
        start = end
    elif hashlib.sha256(source[start:end].encode()).hexdigest() not in previous:
        raise ValueError("Preserve customized epic frame shader. Merge manually.")
    return source[:start] + snippet + source[end:]


GRADIENT_VERTEX = """    // Each rare middle is a row of colour stops. Other frames opt in with two columns.
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 185 && frameSurface.z == 0.0) {
        int index = checkColor.g - 150;
        int columns = FrameWidths[index];
        bool rare = index >= 16 && index < 26;
        if (rare || columns == 2) {
            float u = UV0.x * 256.0;
            float side = step(0.5, fract(u));
            float width = float(checkColor.b);
            float inset = rare ? 0.5 : 1.0;
            float t = (side * width - inset) / max(1.0, width - 2.0 * inset);
            frameSurface = vec3(t, floor(u) - side * float(columns - 1), -float(columns));
        }
    }
"""
GRADIENT_FRAGMENT = """    if (frameSurface.z < -0.5) {
        int columns = int(round(-frameSurface.z));
        float u = clamp(frameSurface.x, 0.0, 1.0);
        if (columns > 1) {
            // Read only adjacent stops on this row. Blend premultiplied colours
            // so transparent artwork never bleeds black into the visible rail.
            float position = u * float(columns - 1);
            int segment = min(int(floor(position)), columns - 2);
            int row = int(texCoord0.y * float(textureSize(Sampler0, 0).y));
            ivec2 left = ivec2(int(round(frameSurface.y)) + segment, row);
            vec4 a = texelFetch(Sampler0, left, 0);
            vec4 b = texelFetch(Sampler0, left + ivec2(1, 0), 0);
            float t = smoothstep(0.0, 1.0, position - float(segment));
            float alpha = mix(a.a, b.a, t);
            texColor = vec4(mix(a.rgb * a.a, b.rgb * b.a, t) / max(alpha, 0.00001), alpha);
        }
    }
"""
STRETCH = """    // The middle is drawn once, behind both caps. Only move the two
    // right vertices. Native camera-facing name tags use 0.025 blocks/px.
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 185) {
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
        if (checkColor.g == 179) vertexColor.rgb *= 0.70; // Prisoner chain highlights behind the name.
        return;
    }
"""
FINISH = """    // The local coordinates interpolate across a stretched glyph,
    // independently of the size and position of its tile on the font atlas.
    bool cap = checkColor.r == 255 && checkColor.g == 252 && checkColor.b >= 192 && checkColor.b < 224;
    if (cap) {
        int index = (checkColor.b - 192) & 15;
        bool right = checkColor.b >= 208;
        if ((FrameFinishes[index] & (right ? 4 : 1)) != 0) {
            frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), right ? 3.0 : 1.0);
        }
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#endif
        return;
    }
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 166) {
        if ((FrameFinishes[checkColor.g - 150] & 2) != 0) {
            frameSurface = vec3(step(0.5, fract(UV0.x * 256.0)), float(checkColor.b), 2.0);
        }
    }
"""
SLOT_VERTEX = """#ifdef IS_GUI
    // New Drop slot. The five positive fractions below 0.5 are unused by name frames.
    if (checkColor.r == 255 && checkColor.g == 230 && checkColor.b >= 216 && checkColor.b <= 220) {
        frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), float(checkColor.b - 215) / 16.0);
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
        return;
    }
#endif
"""
SLOT_FRAGMENT = """    // New Drop slot. Walk the square perimeter clockwise, one turn every 40 ticks.
    if (frameSurface.z > 0.0 && frameSurface.z < 0.5) {
        int tier = int(round(16.0 * frameSurface.z)) - 1;
        const vec3 edges[4] = vec3[4](vec3(58, 191, 201), vec3(223, 148, 45),
                                      vec3(198, 83, 200), vec3(212, 65, 65));
        vec2 p = (floor(frameSurface.xy * 22.0) + 0.5) / 11.0 - 1.0;
        float radius = max(abs(p.x), abs(p.y));
        vec3 edge;
        if (tier == 4) {
            vec2 d = p / max(radius, 0.01);
            float side = abs(d.x) > abs(d.y) ? (d.x > 0.0 ? 1.0 + d.y : 5.0 - d.y)
                                             : (d.y > 0.0 ? 3.0 - d.x : 7.0 + d.x);
            float hue = side * 0.125 - GameTime * 600.0;
            vec3 wave = abs(fract(hue + vec3(0.0, 0.666667, 0.333333)) * 6.0 - 3.0);
            edge = 0.26 + 0.68 * clamp(wave - 1.0, 0.0, 1.0);
        } else {
            edge = edges[tier] / 255.0;
        }
        vec3 fill = mix(vec3(0.055, 0.09, 0.12), tier == 4 ? vec3(0.45, 0.35, 0.68) : edge, 0.19);
        texColor.rgb = radius > 9.0 / 11.0 ? edge : fill;
    }
"""


def merge_slot_shader(source, vertex):
    snippet = SLOT_VERTEX if vertex else SLOT_FRAGMENT
    anchor = ANIMATION if vertex else GRADIENT_FRAGMENT
    if snippet in source:
        return source
    if not vertex and "New Drop slot." in source:
        start = source.index("    // New Drop slot.")
        end = source.index("    if (frameSurface.z < 0.0 && frameSurface.z > -0.5)", start)
        if hashlib.sha256(source[start:end].encode()).hexdigest() == "3f7fb4d7f917daf802b99dc531f5a8848e8147086ecb98da7353ce03a8a08165":
            return source[:start] + snippet + source[end:]
    if "New Drop slot." in source or source.count(anchor) != 1:
        raise ValueError("Check customized slot shading before merging")
    return source.replace(anchor, snippet + anchor)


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


def rod_icon(assets):
    # Use the native 128px inventory render. Only upgrade the original placeholder.
    path = Path("skywars2/textures/font/new_drop/end_rod.png")
    target = assets / path
    if not target.exists() or hashlib.sha256(target.read_bytes()).hexdigest() == (
            "99c9aadb1c8694e8afb3b9c5933bf1b1e7519c46fb1575839ed80737f321d3c9"):
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes((OUT / path).read_bytes())


def sync_crystals(assets):
    """Compile the midtone layer from the author's item sprites for both Minecraft renderers."""
    gui = "skywars2/font/new_drop_gui.json"
    canvas = (assets / gui).read_text(encoding="utf-8")
    changes = {}
    sprites = {}
    for index, key in enumerate(FORMS):
        name = f"santofact_{key}"
        base = f"lbc:item/{name}"
        bright = base + "_bright"
        source = f"lbc/textures/item/{name}.png"
        sprites[source] = (assets / source).read_bytes()
        with Image.open(io.BytesIO(sprites[source])) as image:
            sprite = image.convert("RGBA")

        # Scale the midtones to use the available 8-bit range. Values already
        # near white stay on layer 0 so Q501 never dims the original glints.
        layer = Image.new("RGBA", sprite.size)
        layer.putdata([(round(r*255/210), round(g*255/210), round(b*255/210), a)
                       if max(r, g, b) <= 210 else (0, 0, 0, 0)
                       for r, g, b, a in sprite.getdata()])
        if layer.getchannel("A").getbbox()[2] != sprite.getchannel("A").getbbox()[2]:
            raise ValueError(f"{name} needs separate advance padding for the upper layer")
        stream = io.BytesIO()
        layer.save(stream, format="PNG")
        sprites[f"lbc/textures/item/{name}_bright.png"] = stream.getvalue()
        changes[f"lbc/models/item/{name}_bright.json"] = encoded(dict(
            parent="minecraft:item/generated", textures=dict(layer0=base, layer1=bright)))

        item = f"lbc/items/{name}.json"
        definition = json.loads((assets / item).read_bytes())
        normal = definition["model"].get("on_false", definition["model"])
        if normal.get("model") != base or len(normal["tints"]) != 1:
            raise ValueError(f"Check custom {item} before merging")
        overlay = dict(normal, model=bright, tints=normal["tints"] + [dict(normal["tints"][0], index=1)])
        definition["model"] = dict(type="minecraft:condition", property="minecraft:custom_model_data",
                                   index=0, on_true=overlay, on_false=normal)
        changes[item] = encoded(definition)

        canvas = canvas.replace(f"skywars2:font/new_drop/{key}.png", base + ".png")
        providers = json.loads(canvas)["providers"]
        original = next(p for p in providers if p.get("file") == base + ".png")
        glyph = dict(original, file=bright + ".png", chars=[chr(0xe104 + index)])
        if glyph not in providers:
            if any(glyph["chars"][0] in row for p in providers for row in p.get("chars", [])):
                raise ValueError(f"Occupied glyph for {name}")
            close = canvas.rindex("\n  ]")
            canvas = canvas[:close] + ",\n    " + encoded(glyph).rstrip().replace("\n", "\n    ") + canvas[close:]
    changes[gui] = canvas
    for path, data in sprites.items():
        # Include the matching base art in this overlay. The older flat-crystal
        # template has different pixel positions from the author's redrawn set.
        for root in (assets, OUT):
            target = root / path
            target.parent.mkdir(parents=True, exist_ok=True)
            if not target.exists() or target.read_bytes() != data:
                target.write_bytes(data)
    publish(assets, changes)


def sync_fonts(pack):
    assets = pack / "assets"
    sync_crystals(assets)
    rod_icon(assets)
    changes = {}
    padding = {}
    icons = [f"lbc:item/santofact_{key}.png" for key in FORMS]
    icons.extend(FIXED)
    # Keep signed NewYearDrops.catalog indices stable when appending frames.
    icons.extend(FRAME_ICONS[:34])
    icons += [ROD, BOWL, FRAME_ICONS[34], DISCONNECT, IGOR, GINGERBREAD, *EXTRA, *FRAME_ICONS[35:]]
    heights = {}
    for index, file in enumerate(icons):
        namespace, path = file.split(":")
        texture = assets / namespace / "textures" / path
        model = assets / namespace / "models" / path.replace(".png", ".json")
        if file in EXTRA[:2] and not texture.exists():
            padding[chr(0xe200 + index)] = 4  # Vanilla 16px sprites reach the last column.
            continue
        if file not in (ROD, BOWL, REQUEST, LEDALITY, GINGERBREAD, *EXTRA[:2], *EXTRA[3:5]) and file not in FRAME_ICONS:
            assert json.loads(model.read_bytes())["textures"]["layer0"] == file[:-4], model
        if file == BOWL and not texture.exists():
            # Minecraft 26.3 bowl.png is 16x16 with its last opaque column at x=13.
            # A local replacement, if present, is measured like every other icon.
            padding[chr(0xe200 + index)] = 21 - 15
            continue
        with Image.open(texture) as image:
            height = 16
            if file in FRAME_ICONS:
                # A start piece can be wider than it is tall. Fit it into the
                # same cell without resampling the authored file or changing aspect.
                height = max(1, min(16, 16 * image.height // image.width))
                heights[file] = height
            else:
                assert image.width == image.height, file
            bounds = image.convert("RGBA").getchannel("A").getbbox()
            advance = int((bounds[2] if bounds else 0) * height / image.height + .5) + 1
            padding[chr(0xe200 + index)] = 21 - advance

    gui = "skywars2/font/new_drop_gui.json"
    canvas = (assets / gui).read_text(encoding="utf-8")
    providers = json.loads(canvas)["providers"]
    assert all(any(p.get("file") == file for p in providers) for file in icons[:4])
    changes[gui] = canvas
    catalog = "skywars2/font/seasonal_catalog.json"
    current = json.loads((assets / catalog).read_bytes())["providers"]
    cells = [dict(type="bitmap", file=file, height=heights.get(file, 16),
                  ascent=5 + heights.get(file, 16) // 2, chars=[chr(0xe000+i)])
             for i, file in enumerate(icons[4:])]
    # Preserve other glyphs even if they reuse the same item texture.
    owned = {(c["file"], tuple(c["chars"])) for c in cells}
    owned.add(("skywars2:item/new_year_request.png", ("\ue001",)))
    owned.add(("skywars2:item/new_year_ledality.png", ("\ue002",)))
    owned.update((f"skywars2:item/name_frame_{i:02}.png", (chr(0xe002+i),))
                 for i in range(1, COUNT + 1))
    others = [p for p in current if p.get("file") != "skywars2:font/seasonal_catalog.png"
              and (p.get("file"), tuple(p.get("chars", []))) not in owned]
    changes[catalog] = encoded(dict(providers=cells+others))
    labels = [dict(p, height=14, ascent=12) for p in providers+others
              if p.get("file", "").startswith("skywars2:font/new_drop/mode_")
              or p.get("file") == "skywars2:font/seasonal_quality.png"]
    assert len(labels) == 5
    # Copy counters use the vanilla 5px digit ink. At heights 8/5 the
    # corresponding advances are 6/4 including Minecraft's extra pixel.
    for base, height, ascent in ((0xe300, 8, 4), (0xe310, 5, 0), (0xe320, 5, 5)):
        rows = ["\0" * 16] * 16
        rows[3] = "".join(chr(base + digit) for digit in range(10)) + "\0" * 6
        labels.append(dict(type="bitmap", file="minecraft:font/ascii.png",
                           height=height, ascent=ascent, chars=rows))
    labels.append(dict(type="space", advances=padding))
    changes["skywars2/font/new_drop_labels.json"] = encoded(dict(providers=labels))
    publish(assets, changes)
    print("New Drop glyphs:", len(icons), "crystal padding:", list(padding.values())[:4])


def merge_tab_contrast(source, vertex):
    """Replace only recognised TAB passes, leaving all other GUI branches intact."""
    if vertex:
        suffix, marker = "vsh", "    // TabContrast supplies"
        previous = "    // Only the explicit shadow pass"
        end = "    if (all(equal(checkColor, ivec3(254, 186, 1))))"
        digest = "7c113e22a0a066943545a22a5bdb23d4662b7e12f477f0040f83fbf7b251874e"
    else:
        suffix, marker = "fsh", "    // The original glyph alpha"
        previous, end = "    // The main glyph is still drawn", "    // New Drop slot."
        digest = "3a15066013b9bc1ce105ec983f1b80d9f462de7d083cef51f64adae15f531b30"
    template = (OUT / ("minecraft/shaders/core/text." + suffix)).read_text("utf-8")
    start = template.rindex("#ifdef IS_GUI", 0, template.index(marker))
    block = template[start:template.index(end, start)]
    if block not in source:
        if source.count(end) != 1:
            raise ValueError("Missing or ambiguous TAB shader anchor")
        if previous in source or marker in source:
            start = source.rindex("#ifdef IS_GUI", 0, source.index(previous if previous in source else marker))
            old = source[start:source.index(end, start)]
            known = {digest, "2e3ffa5d00c8504dc41c9ce0c943a8f31e894926a769097d27e6497eab448c67" if vertex
                     else "e3a7b31a8b5f5d53e68b3a5173e7f62c9d04d40b52316007384df8765c77e288"}
            if not vertex:
                # The previous directional pass still used the luminance-only atlas.
                known.add("dfbf4a82b0277e1bf4a420952d8bea49fbecf1079f39491c6ebd7b4724a9980e")
            if hashlib.sha256(old.encode()).hexdigest() not in known:
                raise ValueError("Merge custom TAB outline manually")
            source = source.replace(old, block)
        elif "frameSurface.z == 0.5" in source or "tabFrame" in source:
            raise ValueError("Unknown TAB contour shader")
        else:
            source = source.replace(end, block + end)
    if not vertex and "skywars2:tab_contrast.glsl" not in source:
        anchor = "#include <skywars2:legendary_frames.glsl>"
        source = source.replace(anchor, anchor + "\n#ifdef IS_GUI\n#include <skywars2:tab_light.glsl>\n"
                                "#include <skywars2:tab_contrast.glsl>\n#endif")
    # Existing fast paths gain a full-bright sign marker. Older fragment
    # shaders import the complete world block, including its marker, below.
    sign_start = ("    #ifndef IS_GRAYSCALE\n    // Cached sign lines" if vertex
                  else "        // Only cached sign lines write")
    sign_anchor = ("    vertexColor = Color * sample_lightmap(Sampler2, UV2);" if vertex
                   else "        vec4 ordinary = texColor * vertexColor * ColorModulator;")
    sign = template[template.index(sign_start):template.index(sign_anchor)]
    if sign not in source and (vertex or sign_anchor in source):
        if source.count(sign_anchor) != 1 or sign_start in source:
            raise ValueError("Merge custom cached sign shader manually")
        source = source.replace(sign_anchor, sign + sign_anchor)
    # World-space nametags have a different render pass from the TAB overlay.
    anchor = "    ivec3 checkColor = ivec3(round(Color.rgb * 255.0));" if vertex else "#ifdef IS_GUI\n" + marker
    boundary = template.index(anchor)
    world = template[template.rindex("#if !defined(IS_GUI) && !defined(IS_GRAYSCALE)", 0, boundary):boundary]
    guard = "#if !defined(IS_GUI) && !defined(IS_GRAYSCALE)"
    for line in (["layout(location = 4) out vec3 frameSurface;", "    frameSurface = vec3(0.0);"]
                 if vertex else ["layout(location = 4) in vec3 frameSurface;"]):
        begin = template.index(line + "\n" + guard)
        updated = template[begin:template.index("#endif", begin) + len("#endif")]
        if updated not in source:
            if source.count(line) != 1 or line + "\n" + guard in source:
                raise ValueError("Merge custom nameplate varyings manually")
            source = source.replace(line, updated)
    if world not in source and source.count(anchor) == 1:
        # Only migrate the known derivative-based plate classifier.
        prior = source[source.rfind(guard, 0, source.index(anchor)):source.index(anchor)]
        signature = ("8b3c64a4e3bff502f8578e39b314c21de0aa00dbaae2cd4fe759c99bd9a302ae" if vertex
                     else "b126dd8b8f73a9bc187da615d538204a1e3ea8060b6fedb15f68eec6bcf34cc0")
        if hashlib.sha256(prior.encode()).hexdigest() == signature:
            source = source.replace(prior, world)
    if world not in source:
        # A previous pack may already have the exact nameplate code but not
        # the ordinary glyph fast path appended after it.
        original = world[:world.index("#ifndef IS_GUI")]
        if source.count(original + anchor) == 1:
            source = source.replace(original + anchor, world + anchor)
        elif source.count(anchor) != 1 or "Nameplates and below_name" in source or "BakedSheetGlyph.buildEffect" in source:
            raise ValueError("Merge custom nameplate shader manually")
        else:
            source = source.replace(anchor, world + anchor)
    return source


def install(pack):
    sync_fonts(pack)
    assets = pack / "assets"
    changes = {}
    shader = "minecraft/shaders/core/text.vsh"
    text = (assets / shader).read_text(encoding="utf-8")
    previous_stretch = STRETCH.replace('        if (checkColor.g == 179) vertexColor.rgb *= 0.70; // Prisoner chain highlights behind the name.\n', "")
    text = text.replace(previous_stretch, STRETCH)
    for block in (LEGEND, GRADIENT_VERTEX, STRETCH):
        previous = block.replace("g < 185", "g < 184").replace("b < 232", "b < 230")
        previous = previous.replace("            int tag = index == 3 ? 4 + ReelCount : index + 1;\n", "")
        previous = previous.replace("float(tag*256 + checkColor.b)", "float((index+1)*256 + checkColor.b)")
        if block == STRETCH:
            text = text.replace(previous_stretch.replace("g < 185", "g < 184"), block)
        text = text.replace(previous, block)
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
    fragment = "minecraft/shaders/core/text.fsh"
    if FINISH not in text:
        assert "frameSurface" not in text and text.count(STRETCH)==1
        text = text.replace("void main() {", "layout(location = 4) out vec3 frameSurface;\n\nvoid main() {\n    frameSurface = vec3(0.0);")
        text = text.replace(STRETCH, FINISH+STRETCH)
    template = (OUT / shader).read_text(encoding="utf-8")
    current_legend = template[template.index(LEGEND.splitlines()[0]):template.index(FINISH)]
    text = text.replace(current_legend, LEGEND).replace(REEL_LEGEND, LEGEND)
    if LEGEND not in text:
        assert text.count(FINISH)==1 and "AnimatedParts[" not in text
        text = text.replace(FINISH, LEGEND+FINISH)
    text = text.replace(LEGEND, current_legend)
    text = merge_gradient(text, vertex=True)
    include = "skywars2/shaders/include/legendary_frames.glsl"
    changes[include] = (OUT / include).read_text(encoding="utf-8")
    if (assets / fragment).exists():
        frag = (assets / fragment).read_text(encoding="utf-8")
        if "skywars2:legendary_frames.glsl" not in frag:
            anchor = "    if (frameSurface.z > 0.5) texColor = metalFrame(texColor);"
            if frag.count(anchor)!=1:
                raise ValueError("Existing custom text.fsh needs a manual merge before installing frame shading")
            frag = frag.replace("uniform sampler2D Sampler0;", "#include <minecraft:globals.glsl>\n#include <skywars2:legendary_frames.glsl>\n\nuniform sampler2D Sampler0;")
            frag = frag.replace(anchor, "    if (frameSurface.z > 3.5) texColor = animatedFrame(texColor, frameSurface, GameTime * 24000.0);\n    else if (frameSurface.z > 0.5) texColor = metalFrame(texColor);")
    else:
        frag = (OUT / fragment).read_text(encoding="utf-8")
    frag = merge_gradient(frag, vertex=False)
    old_call = "animatedFrame(texColor, frameSurface, GameTime * 24000.0)"
    new_call = "animatedFrame(texColor, frameSurface, GameTime * 24000.0, Sampler0, texCoord0)"
    frag = frag.replace(old_call, new_call)
    if frag.count(new_call) != 1:
        raise ValueError("Check custom animated frame shader before installing the slot reel")
    # The reel uses AnimatedParts to keep custom replacement caps independent.
    metrics = "#include <skywars2:frame_widths.glsl>"
    legends = "#include <skywars2:legendary_frames.glsl>"
    if metrics not in frag or frag.index(metrics) > frag.index(legends):
        frag = frag.replace(metrics+"\n", "").replace(legends, metrics+"\n"+legends)
    tab_data = assets / "skywars2/shaders/include/tab_light.glsl"
    if not tab_data.is_file() or "TabLayout[" not in tab_data.read_text("utf-8"):
        raise ValueError("Run sync_name_frame_parts.py first to sample the active TAB artwork")
    contour = "skywars2/shaders/include/tab_contrast.glsl"
    changes[contour] = (OUT / contour).read_text(encoding="utf-8")
    ink = "skywars2/font/frame_ink.json"
    changes[ink] = (OUT / ink).read_text(encoding="utf-8")
    changes[fragment] = merge_tab_contrast(merge_epic_repeat(merge_slot_shader(frag, False), False), False)
    changes[shader] = merge_tab_contrast(merge_epic_repeat(merge_slot_shader(text, True), True), True)

    for lang in ("ru_ru", "en_us"):
        path = f"minecraft/lang/{lang}.json"
        source = json.loads((ROOT / "src/main/resources/assets/skywars2/lang" / f"{lang}.json").read_bytes())
        additions = {k:v for k,v in source.items() if k.startswith("skywars2.name_frame.category.")}
        previous = (assets / path).read_text(encoding="utf-8")
        old = json.loads(previous)
        if lang == "ru_ru":
            # Migrate only the three published defaults, leaving custom pack text intact.
            legacy = {"skywars2.upgrader.type.request": "Дроп-реквест - Новогодний",
                      "skywars2.case.new_year_drop_request": "Новогодний Drop Request",
                      "skywars2.new_year.request.name": "Новогодний дроп-реквест"}
            for key, value in legacy.items():
                if old.get(key) == value:
                    previous = previous.replace(json.dumps(key)+": "+json.dumps(value),
                                                json.dumps(key)+": "+json.dumps(source[key]))
            old = json.loads(previous)
        assert "".join(additions.values()) == old["skywars2.name_frame.category"]
        additions.update({k:v for k,v in source.items() if k.startswith("skywars2.upgrader.success.")})
        assert all(old.get(k, v) == v for k,v in additions.items())
        for key in ("skywars2.upgrader.success", "skywars2.upgrader.roulette_chance"):
            previous = previous.replace(json.dumps(key)+": "+json.dumps(old[key]),
                                        json.dumps(key)+": "+json.dumps(source[key]))
            old[key] = source[key]
            additions[key] = source[key]
        additions.update({k:v for k,v in source.items()
                          if k.startswith(("skywars2.upgrader.type.", "skywars2.upgrader.frame_color."))})
        assert all(old.get(k, v) == v for k,v in additions.items())
        changes[path] = previous
        missing = {k:v for k,v in additions.items() if k not in old}
        if missing:
            changes[path] = previous.rstrip()[:-1].rstrip() + ",\n" + encoded(missing)[2:]
            assert json.loads(changes[path]) == old | additions
        output = OUT / path
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(encoded(additions), encoding="utf-8")
    publish(assets, changes)


def publish(assets, changes):
    for path, data in changes.items():
        dest = assets / path
        dest.parent.mkdir(parents=True, exist_ok=True)
        if not dest.exists() or dest.read_text(encoding="utf-8") != data:
            dest.write_text(data, encoding="utf-8")
        if not path.startswith("minecraft/lang/"):
            output = OUT / path
            output.parent.mkdir(parents=True, exist_ok=True)
            if not output.exists() or output.read_text(encoding="utf-8") != data:
                output.write_text(data, encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, required=True)
    install(parser.parse_args().pack.resolve(strict=True))
