"""Author tintable flat crystals and editable 16x16 generated item icon templates.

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
    "skywars2.upgrader.random_bonuses": "Артефакт получит случайные бонусы!",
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
    "skywars2.upgrader.quantity": "Количество",
    "skywars2.upgrader.leave_one": "MAX−1",
    "skywars2.upgrader.bulk": "Сантофакты по качеству…",
    "skywars2.upgrader.selected": "Сантофакты до Q%s · %s шт.",
    "skywars2.upgrader.threshold": "Качество до",
    "skywars2.upgrader.protected": "Выберите предел качества от 0 до 1000 включительно. Сантофакты в экипировке и сохранённых билдах останутся у вас.",
    "skywars2.upgrader.no_match": "Укажите качество от 0 до 1000, при котором есть свободные Сантофакты.",
    "skywars2.upgrader.select": "Выбрать",
    "skywars2.upgrader.average": "Средний шанс успеха: %s%%",
    "skywars2.upgrader.results": "Успехов: %s · Неудач: %s",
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
    "skywars2.upgrader.random_bonuses": "The artifact will receive random bonuses!",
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
    "skywars2.upgrader.quantity": "Quantity",
    "skywars2.upgrader.leave_one": "MAX−1",
    "skywars2.upgrader.bulk": "Select Santofacts by quality…",
    "skywars2.upgrader.selected": "Santofacts up to Q%s · %s selected",
    "skywars2.upgrader.threshold": "Maximum quality",
    "skywars2.upgrader.protected": "Choose a maximum quality from 0 to 1000, inclusive. Equipped Santofacts and those in saved builds will be kept.",
    "skywars2.upgrader.no_match": "Enter a quality from 0 to 1000 that includes at least one free Santofact.",
    "skywars2.upgrader.select": "Select",
    "skywars2.upgrader.average": "Average success chance: %s%%",
    "skywars2.upgrader.results": "Wins: %s · Losses: %s",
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
    parser.add_argument("--update-owned-models", action="store_true", help="Replace only this feature's generated model/item JSON")
    parser.add_argument("--crystals-only", action="store_true", help="Generate/merge only the four flat Santofact sprites and their models")
    parser.add_argument("--zip", type=Path)
    args = parser.parse_args()
    forms = {
        "rhombus": [
            "................", ".......##.......", "......#hh#......", ".....#hllm#.....",
            "....#hllmmm#....", "...#hllmmmms#...", "..#hllmmmmsss#..", ".#hllmmmmsssss#.",
            ".#hllmmmssssss#.", "..#lmmmssssss#..", "...#mmssssss#...", "....#ssssss#....",
            ".....#ssss#.....", "......#ss#......", ".......##.......", "................"],
        "cube": [
            "................", "................", "..############..", "..#hhhhhhllll#..",
            "..#hllllllllm#..", "..#hlllllllmm#..", "..#hllllllmmm#..", "..#llllllmmmm#..",
            "..#lllllmmmmm#..", "..#llllmmmmms#..", "..#lllmmmmmss#..", "..#llmmmmmsss#..",
            "..#lsssssssss#..", "..############..", "................", "................"],
        "sphere": [
            "................", "......####......", "....##hlll##....", "...#hhllllmm#...",
            "..#hhllllmmmm#..", "..#hllllmmmmm#..", ".#hllllmmmmsss#.", ".#llllmmmmssss#.",
            ".#lllmmmmsssss#.", ".#llmmmmssssss#.", "..#mmmmssssss#..", "..#mmmsssssss#..",
            "...#ssssssss#...", "....##ssss##....", "......####......", "................"],
        "rod": [
            "................", "................", "..........###...", ".........#hlm#..",
            "........#hllms#.", ".......#hllms#..", "......#hllms#...", ".....#hllms#....",
            "....#hllms#.....", "...#hllms#......", "..#hllms#.......", ".#hllms#........",
            "..#lms#.........", "...###..........", "................", "................"],
    }
    palette={".":(0,0,0,0),"#":(80,80,80,255),"s":(125,125,125,255),
             "m":(185,185,185,255),"l":(225,225,225,255),"h":(255,255,255,255)}
    for name,rows in forms.items():
        generated_icon("santofact_"+name,rows,palette)
        write(OVERLAY / f"assets/lbc/items/santofact_{name}.json", {"model": {
            "type": "minecraft:model", "model": f"lbc:item/santofact_{name}",
            "tints": [{"type": "minecraft:custom_model_data", "index": 0, "default": 16777215}]}})
    if not args.crystals_only:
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
        # cosmetics.png / lbc:cosmetics belongs to the hub tab, independently of
        # cosmetics_x<n> shop keys. Never retire or redirect the tab as a key alias.
        key_colors = {"classic": (244,206,75,255), "kits": (71,213,220,255), "skills": (214,226,235,255),
                      "cosmetics": (166,110,239,255), "north": (232,76,77,255)}
        for kind, color in key_colors.items():
            for count in (1,5,10):
                name = f"{kind}_x{count}"
                texture = OVERLAY / f"assets/minecraft/textures/item/{name}.png"
                if not texture.exists():
                    pixel_texture(texture, key_rows, {".": (0,0,0,0), "#": (33,28,40,255), "k": color})
                write(OVERLAY / f"assets/lbc/models/item/{name}.json", {
                    "parent": "minecraft:item/generated", "textures": {"layer0": f"minecraft:item/{name}"}})
                write(OVERLAY / f"assets/lbc/items/{name}.json", {
                    "model": {"type": "minecraft:model", "model": f"lbc:item/{name}"}})
        # Stable aliases for old menu items, without the misleading placeholder PNGs.
        aliases = {"kit": "classic_x1", "sound": "kits_x1", "cage": "skills_x1",
                   "rare": "cosmetics_x1", "santa": "north_x1",
                   "pandora": "unknown_key_x1", "halloween": "halloween_key_x1"}
        for kind, original in aliases.items():
            name = "case_key_" + kind
            write(OVERLAY / f"assets/lbc/models/item/{name}.json", {
                "parent": "minecraft:item/generated", "textures": {"layer0": f"minecraft:item/{original}"}})
            write(OVERLAY / f"assets/lbc/items/{name}.json", {
                "model": {"type": "minecraft:model", "model": f"lbc:item/{name}"}})
        for lang, values in (("ru_ru", RU), ("en_us", EN)):
            write(OVERLAY / f"assets/minecraft/lang/{lang}.json", values)
            if args.server_languages:
                merge_language(ROOT / f"src/main/resources/assets/skywars2/lang/{lang}.json", values)
    if args.pack:
        pack = args.pack.resolve()
        assert (pack / "pack.mcmeta").is_file()
        before = protected(pack)
        for src in (OVERLAY / "assets").rglob("*"):
            if not src.is_file() or src.suffix not in {".json", ".png"}:
                continue
            if src.relative_to(OVERLAY).parts[:3] == ("assets", "minecraft", "lang"):
                continue  # Language members are merged separately below.
            if args.crystals_only and src.stem not in {"santofact_"+name for name in forms}:
                continue
            dest = pack / src.relative_to(OVERLAY)
            own_name = src.stem in {"new_drop", "santofact_cube", "santofact_rhombus", "santofact_sphere", "santofact_rod"} or src.stem.startswith(("case_key_", "classic_x", "kits_x", "skills_x", "cosmetics_x", "north_x"))
            if src.suffix == ".png" and dest.exists() and dest.read_bytes() != src.read_bytes():
                print("Preserved edited texture:", dest.name)
                continue
            if dest.exists() and dest.read_bytes() != src.read_bytes() and not (args.update_owned_models and own_name):
                raise RuntimeError("Existing model differs; preserving it: " + str(dest))
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(src, dest)
        for lang, values in (() if args.crystals_only else (("ru_ru", RU), ("en_us", EN))):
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
    print("Authored four tintable flat 16x16 crystals; New Drop and key templates remain editable")


if __name__ == "__main__":
    main()
