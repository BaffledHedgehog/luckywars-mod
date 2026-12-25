"""Author native crystals and editable 16x16 generated item icon templates.

No raster resampling, shader replacement, font editing or external asset downloads.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import zipfile
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1]
OVERLAY = ROOT / "resourcepack_template/updates/santofacts_2026_12_25"
FACES = ("north", "south", "east", "west", "up", "down")


def cube(start, end, texture="crystal", tint=True, rotation=None):
    faces = {face: {"texture": "#" + texture, "uv": [0, 0, 16, 16]} for face in FACES}
    if tint:
        for value in faces.values():
            value["tintindex"] = 0
    result = {"from": start, "to": end, "faces": faces}
    if rotation:
        result["rotation"] = rotation
    return result


def model(elements, textures, rotation=(30, 225, 0)):
    return {"ambientocclusion": False, "gui_light": "side", "textures": textures, "elements": elements,
            "display": {"gui": {"rotation": list(rotation), "translation": [0, 0, 0], "scale": [.8, .8, .8]},
                        "ground": {"translation": [0, 2, 0], "scale": [.3, .3, .3]},
                        "fixed": {"scale": [.6, .6, .6]}}}


def sphere():
    # Emit only exposed voxel faces; internal coincident faces make stripes in
    # native item rendering when the stepped layers overlap.
    cells = {(x, y, z) for x in range(2, 14, 2) for y in range(2, 14, 2) for z in range(2, 14, 2)
             if (x + 1 - 8)**2 + (y + 1 - 8)**2 + (z + 1 - 8)**2 <= 36}
    offsets = {"north": (0, 0, -2), "south": (0, 0, 2), "east": (2, 0, 0),
               "west": (-2, 0, 0), "up": (0, 2, 0), "down": (0, -2, 0)}
    parts = []
    for x, y, z in sorted(cells):
        part = cube([x, y, z], [x + 2, y + 2, z + 2])
        part["faces"] = {face: value for face, value in part["faces"].items()
                         if tuple(a + b for a, b in zip((x, y, z), offsets[face])) not in cells}
        if part["faces"]:
            parts.append(part)
    return parts


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=True) + "\n", encoding="utf-8")


def pixel_texture(path, rows, palette):
    """Code-native pixel templates, with exact dimensions and lossless RGBA output."""
    assert len(rows) == 16 and all(len(row) == 16 for row in rows)
    raw = b"".join(b"\0" + b"".join(bytes(palette[pixel]) for pixel in row) for row in rows)
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB",16,16,8,6,0,0,0))
                     + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def generated_icon(name, rows, palette):
    write(OVERLAY / f"assets/lbc/models/item/{name}.json", {
        "parent": "minecraft:item/generated", "textures": {"layer0": f"lbc:item/{name}"}})
    write(OVERLAY / f"assets/lbc/items/{name}.json", {
        "model": {"type": "minecraft:model", "model": f"lbc:item/{name}"}})
    pixel_texture(OVERLAY / f"assets/lbc/textures/item/{name}.png", rows, palette)


RU = {
    "skywars2.kit.christmas_donkey.name": "Рождественский осёл",
    "skywars2.kit.christmas_donkey.lore": "1 яйцо призыва рождественского осла",
    "skywars2.upgrader.rolling": "Апгрейд: %s",
    "skywars2.santofact.name": "Новогодний артефакт",
    "skywars2.santofact.collection": "Сантофакты",
    "skywars2.santofact.quality": "Качество: %s / 1000",
    "skywars2.santofact.effect": "%s: %s",
    "skywars2.santofact.received": "Получен Сантофакт! Качество: %s",
    "skywars2.santofact.stat.mana": "Начальная мана",
    "skywars2.santofact.stat.maximum_mana": "Максимальная мана",
    "skywars2.santofact.stat.mana_regeneration": "Регенерация маны",
    "skywars2.santofact.previous": "Предыдущая страница",
    "skywars2.santofact.next": "Следующая страница",
    "skywars2.santofact.shared_slots": "Следующий слот: %s из %s. Общий лимит улучшений",
    "skywars2.santofact.saved_build": "Сантофакт, качество %s",
    "skywars2.upgrader.name": "Новый дроп!",
    "skywars2.upgrader.help": "Вы можете улучшить предмет слева, но есть шанс его потерять! Справа можно выбрать, насколько вы его улучшите (от этого зависит шанс успеха!)",
    "skywars2.upgrader.empty": "Нет доступных предметов! Открывайте ящик санты",
    "skywars2.upgrader.choose_input": "Выбрать предмет",
    "skywars2.upgrader.selected_input": "Сантофакт · Q %s",
    "skywars2.upgrader.choose_output": "Выбрать улучшение",
    "skywars2.upgrader.selected_output": "Q %s · шанс %s%%",
    "skywars2.upgrader.overview": "К апгрейду",
    "skywars2.upgrader.hidden_stats": "Характеристики, форма и цвет результата неизвестны до успеха.",
    "skywars2.upgrader.input_option": "%s. Сантофакт · Q %s",
    "skywars2.upgrader.select_input": "Выбрать этот предмет для улучшения",
    "skywars2.upgrader.maximum": "МАКС",
    "skywars2.upgrader.multiplier": "x%s",
    "skywars2.upgrader.target": "%s · Q %s · шанс %s%%",
    "skywars2.upgrader.reserved": "Ещё %s вид дропа зарезервирован",
    "skywars2.upgrader.back": "Закрыть",
    "skywars2.upgrader.confirm": "Апгрейд!",
    "skywars2.upgrader.consumed": "Вклад расходуется при любом исходе. Повторный клик не повторит попытку.",
    "skywars2.upgrader.lost": "Неудача. Вклад пропал.",
    "skywars2.upgrader.success": "Успех! Новый Сантофакт добавлен в коллекцию.",
    "skywars2.upgrader.again": "Ещё попытка",
    "skywars2.upgrader.pack": "Сантофакты и Новый дроп",
}
EN = {
    "skywars2.kit.christmas_donkey.name": "Christmas Donkey",
    "skywars2.kit.christmas_donkey.lore": "1 Christmas donkey spawn egg",
    "skywars2.upgrader.rolling": "Upgrading: %s",
    "skywars2.santofact.name": "New Year Artifact",
    "skywars2.santofact.collection": "Santofacts",
    "skywars2.santofact.quality": "Quality: %s / 1000",
    "skywars2.santofact.effect": "%s: %s",
    "skywars2.santofact.received": "Santofact received! Quality: %s",
    "skywars2.santofact.stat.mana": "Starting mana",
    "skywars2.santofact.stat.maximum_mana": "Maximum mana",
    "skywars2.santofact.stat.mana_regeneration": "Mana regeneration",
    "skywars2.santofact.previous": "Previous page",
    "skywars2.santofact.next": "Next page",
    "skywars2.santofact.shared_slots": "Next slot: %s of %s. Shared character upgrade limit",
    "skywars2.santofact.saved_build": "Santofact, quality %s",
    "skywars2.upgrader.name": "New Drop!",
    "skywars2.upgrader.help": "You can upgrade the item on the left, but you risk losing it! Choose how much to upgrade it on the right (this determines the success chance!)",
    "skywars2.upgrader.empty": "No available items! Open Santa's Crate",
    "skywars2.upgrader.choose_input": "Choose an item",
    "skywars2.upgrader.selected_input": "Santofact · Q %s",
    "skywars2.upgrader.choose_output": "Choose an upgrade",
    "skywars2.upgrader.selected_output": "Q %s · chance %s%%",
    "skywars2.upgrader.overview": "Upgrade overview",
    "skywars2.upgrader.hidden_stats": "Output stats, shape and color remain unknown until success.",
    "skywars2.upgrader.input_option": "%s. Santofact · Q %s",
    "skywars2.upgrader.select_input": "Choose this input item",
    "skywars2.upgrader.maximum": "MAX",
    "skywars2.upgrader.multiplier": "x%s",
    "skywars2.upgrader.target": "%s · Q %s · chance %s%%",
    "skywars2.upgrader.reserved": "%s more drop types reserved",
    "skywars2.upgrader.back": "Close",
    "skywars2.upgrader.confirm": "Upgrade!",
    "skywars2.upgrader.consumed": "The input is consumed on either outcome. Repeated clicks cannot repeat this attempt.",
    "skywars2.upgrader.lost": "Failed. The input was destroyed.",
    "skywars2.upgrader.success": "Success! Your new Santofact is in the collection.",
    "skywars2.upgrader.again": "Another attempt",
    "skywars2.upgrader.pack": "Santofacts and New Drop",
}


def merge_language(path, additions):
    """Append missing flat keys without reserializing the authored translations."""
    if not path.exists():
        write(path, additions)
        return
    raw = path.read_bytes()
    bom = b"\xef\xbb\xbf" if raw.startswith(b"\xef\xbb\xbf") else b""
    text = raw.decode("utf-8-sig")
    existing = json.loads(text)
    changed = False
    for key, value in additions.items():
        if key in existing and existing[key] != value:
            if key not in {"skywars2.upgrader.help", "skywars2.upgrader.back"}:
                raise RuntimeError("Existing translation differs; preserving it: " + key)
            import re
            text, count = re.subn(r'("' + re.escape(key) + r'"\s*:\s*)"(?:\\.|[^"\\])*"',
                                  lambda match: match.group(1) + json.dumps(value, ensure_ascii=True), text)
            assert count == 1
            existing[key] = value
            changed = True
    missing = {key: value for key, value in additions.items() if key not in existing}
    if not missing:
        if changed:
            path.write_bytes(bom + text.encode("utf-8"))
        return
    newline = "\r\n" if "\r\n" in text else "\n"
    stripped = text.rstrip()
    assert stripped.endswith("}")
    prefix = stripped[:-1].rstrip() + ("," if existing else "")
    lines = ["  " + json.dumps(key) + ": " + json.dumps(value, ensure_ascii=True) for key, value in missing.items()]
    result = prefix + newline + ("," + newline).join(lines) + newline + "}" + newline
    assert json.loads(result) == existing | additions
    path.write_bytes(bom + result.encode("utf-8"))


def protected(pack):
    return {str(p.relative_to(pack)): hashlib.sha256(p.read_bytes()).hexdigest()
            for p in (pack / "assets").rglob("*") if p.is_file()
            and ("shaders" in p.parts or "font" in p.parts)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pack", type=Path, help="Add only generated model/translation files to this local authored pack")
    parser.add_argument("--server-languages", action="store_true")
    parser.add_argument("--update-owned-models", action="store_true", help="Replace only this feature's five known new model/item IDs")
    parser.add_argument("--zip", type=Path)
    args = parser.parse_args()
    crystal = {"crystal": "minecraft:block/white_concrete", "particle": "minecraft:block/white_concrete"}
    forms = {
        "cube": model([cube([3, 3, 3], [13, 13, 13])], crystal),
        "rhombus": model([cube([4, 4, 5], [12, 12, 11], rotation={
            "origin": [8, 8, 8], "axis": "z", "angle": 45, "rescale": True})], crystal, (12, 18, 0)),
        "sphere": model(sphere(), crystal),
        "rod": model([cube([6, 1, 6], [10, 15, 10], rotation={
            "origin": [8, 8, 8], "axis": "z", "angle": 22.5, "rescale": False})], crystal),
    }
    for name, value in forms.items():
        write(OVERLAY / f"assets/lbc/models/item/santofact_{name}.json", value)
        write(OVERLAY / f"assets/lbc/items/santofact_{name}.json", {"model": {
            "type": "minecraft:model", "model": f"lbc:item/santofact_{name}",
            "tints": [{"type": "minecraft:custom_model_data", "index": 0, "default": 16777215}]}})
    generated_icon("new_drop", [
        "................", "....###..###....", "....#BB..#BB....", "....#BB..#BB....",
        "....#BB..#BB....", "...############.", "...#GGGGGGGGGG#.", "....#gggggggg#..",
        "....#ggppppgg#..", "....#ggppppgg#..", "....#gggggggg#..", "....#gGgggGgg#..",
        "....#gGgggGgg#..", "....##########..", ".....##....##...", "................"],
        {".": (0,0,0,0), "#": (22,30,30,255), "B": (77,108,172,255),
         "G": (75,151,113,255), "g": (51,113,83,255), "p": (185,93,226,255)})
    key_rows = ["................", "....#####.......", "...#kkkkk#......", "..#kk...kk#.....",
                "..#kk...kk#.....", "..#kk...kk#.....", "...#kkkkk#......", "....##kk#.......",
                ".....#kk#.......", ".....#kk###.....", ".....#kkkk#.....", ".....#kk###.....",
                ".....#kk#.......", ".....####.......", "................", "................"]
    key_colors = {"kit": (244,206,75,255), "sound": (71,213,220,255), "cage": (214,226,235,255),
                  "rare": (166,110,239,255), "pandora": (235,112,198,255),
                  "halloween": (242,140,51,255), "santa": (232,76,77,255)}
    for kind, color in key_colors.items():
        generated_icon("case_key_" + kind, key_rows, {".": (0,0,0,0), "#": (33,28,40,255), "k": color})
    for lang, values in (("ru_ru", RU), ("en_us", EN)):
        write(OVERLAY / f"assets/minecraft/lang/{lang}.json", values)
        if args.server_languages:
            merge_language(ROOT / f"src/main/resources/assets/skywars2/lang/{lang}.json", values)
    if args.pack:
        pack = args.pack.resolve()
        assert (pack / "pack.mcmeta").is_file()
        before = protected(pack)
        for src in (OVERLAY / "assets/lbc").rglob("*"):
            if not src.is_file() or src.suffix not in {".json", ".png"}:
                continue
            dest = pack / src.relative_to(OVERLAY)
            own_name = src.stem in {"new_drop", "santofact_cube", "santofact_rhombus", "santofact_sphere", "santofact_rod"} or src.stem.startswith("case_key_")
            if src.suffix == ".png" and dest.exists() and dest.read_bytes() != src.read_bytes():
                print("Preserved edited texture:", dest.name)
                continue
            if dest.exists() and dest.read_bytes() != src.read_bytes() and not (args.update_owned_models and own_name):
                raise RuntimeError("Existing model differs; preserving it: " + str(dest))
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(src, dest)
        for lang, values in (("ru_ru", RU), ("en_us", EN)):
            merge_language(pack / f"assets/minecraft/lang/{lang}.json", values)
        assert protected(pack) == before
        metadata = json.loads((pack / "pack.mcmeta").read_text(encoding="utf-8-sig"))["pack"]
        metadata["description"] = {"translate": "skywars2.upgrader.pack", "fallback": "Santofacts / New Drop"}
        write(OVERLAY / "pack.mcmeta", {"pack": metadata})
        print("Additive local pack merge PASS; protected shaders/fonts:", len(before))
    if args.zip:
        assert (OVERLAY / "pack.mcmeta").is_file(), "Use --pack to inherit the actual supported pack format"
        args.zip.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(args.zip, "w", zipfile.ZIP_DEFLATED) as z:
            for src in sorted(OVERLAY.rglob("*")):
                if src.is_file(): z.write(src, src.relative_to(OVERLAY).as_posix())
    print("Authored four tintable crystals, generated 16x16 New Drop and seven editable key textures")


if __name__ == "__main__":
    main()
