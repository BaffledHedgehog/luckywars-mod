"""Build the additive Father Frost staff data and 26.3 native spear overlay."""
from __future__ import annotations

import json
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
PACK = ROOT / 'resourcepack_template/updates/father_frost_staff_2026_12_23'
CLIENT = ROOT / '.gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-d6f9bb6878/26.3/minecraft-merged-d6f9bb6878-26.3.jar'


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    newline = '\r\n' if path.exists() and b'\r\n' in path.read_bytes() else '\n'
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline=newline)


def text(key, color='aqua'):
    return {'translate': key, 'color': color, 'italic': False}


def main():
    if not CLIENT.is_file():
        raise FileNotFoundError(f'26.3 merged client jar not found: {CLIENT}')
    with zipfile.ZipFile(CLIENT) as jar:
        version = json.loads(jar.read('version.json'))
        assert version['id'] == '26.3', version['id']
        item_json = json.loads(jar.read('assets/minecraft/items/netherite_spear.json'))
        for mode, suffix in [('gui', ''), ('ground', ''), ('fixed', ''), ('on_shelf', ''), ('fallback', '_in_hand')]:
            # Validate both vanilla models and their exact textures before adapting them.
            suffix = suffix or ('' if mode != 'fallback' else '_in_hand')
            jar.read(f'assets/minecraft/models/item/netherite_spear{suffix}.json')
            jar.read(f'assets/minecraft/textures/item/netherite_spear{suffix}.png')

        # Preserve vanilla's native display-context split and spear_in_hand geometry.
        item_json['model']['cases'][0]['model']['model'] = 'lbc:item/father_frost_staff'
        item_json['model']['fallback']['model'] = 'lbc:item/father_frost_staff_in_hand'
        write(PACK / 'assets/lbc/items/father_frost_staff.json', item_json)
        for suffix in ['', '_in_hand']:
            model = json.loads(jar.read(f'assets/minecraft/models/item/netherite_spear{suffix}.json'))
            model['textures']['layer0'] = f'lbc:item/father_frost_staff{suffix}'
            write(PACK / f'assets/lbc/models/item/father_frost_staff{suffix}.json', model)
            image = Image.open(jar.open(f'assets/minecraft/textures/item/netherite_spear{suffix}.png')).convert('RGBA')
            px = image.load()
            for y in range(image.height):
                for x in range(image.width):
                    r, g, b, a = px[x, y]
                    if a:
                        # Shift native netherite shading into glacial blue, retaining value/alpha.
                        lum = max(r, g, b)
                        px[x, y] = (max(0, int(lum * .48)), min(255, int(lum * .86 + 28)), min(255, int(lum * 1.12 + 45)), a)
            dest = PACK / f'assets/lbc/textures/item/father_frost_staff{suffix}.png'
            dest.parent.mkdir(parents=True, exist_ok=True)
            image.save(dest)

    ru = {'new_year.father_frost_staff': 'Посох Деда Мороза',
          'new_year.father_frost_staff.lore': 'Мгновенно замораживает противника на 1 секунду без накопления холода',
          'lbc.adv.event.new_year.father_frost_staff': 'А сейчас, холодно?',
          'lbc.adv.event.new_year.father_frost_staff.lore': 'Заморозьте игрока с помощью посоха деда мороза',
          'win_effect_north_pole': 'Северный Полюс'}
    en = {'new_year.father_frost_staff': "Father Frost's Staff",
          'new_year.father_frost_staff.lore': 'Instantly freezes an opponent for 1 second without building cold',
          'lbc.adv.event.new_year.father_frost_staff': 'Cold enough for you?',
          'lbc.adv.event.new_year.father_frost_staff.lore': 'Freeze a player with Father Frost’s staff',
          'win_effect_north_pole': 'North Pole'}
    for locale, values in [('ru_ru', ru), ('en_us', en)]:
        path = RES / f'assets/skywars2/lang/{locale}.json'
        data = load(path)
        data.update(values)
        write(path, data)
        write(PACK / f'assets/minecraft/lang/{locale}.json', values)

    item = {'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'skywars2:father_frost_staff', 'modifier': [
        {'type': 'minecraft:set_components', 'components': {'minecraft:item_model': 'lbc:father_frost_staff',
                                                              'minecraft:tooltip_style': 'lbc:tier_c',
                                                              'minecraft:enchantments': {'minecraft:lunge': 5}}},
        {'type': 'minecraft:set_name', 'name': text('new_year.father_frost_staff')},
        {'type': 'minecraft:set_custom_data', 'tag': '{father_frost_staff:1,sword:1,transformable:1}'},
        {'type': 'minecraft:set_lore', 'mode': 'replace_all', 'lore': [[text('type'), text('sword')], text('new_year.father_frost_staff.lore')]}]}]}]}
    write(RES / 'data/lbc/loot_table/new_year/father_frost_staff.json', item)
    for rel, weight in [('new_year/lucky_items', 10)]:
        path = RES / f'data/lbc/loot_table/{rel}.json'
        value = load(path)
        entries = value['pools'][0]['entries']
        ref = {'type': 'minecraft:loot_table', 'value': 'lbc:new_year/father_frost_staff', 'weight': weight}
        if not any(x.get('value') == ref['value'] for x in entries): entries.append(ref)
        write(path, value)

    reforge_path = RES / 'data/lbc/loot_table/transformables_sword.json'
    reforge = load(reforge_path)
    refs = reforge['pools'][0]['entries']
    if not any(x.get('value') == 'lbc:new_year/father_frost_staff' for x in refs):
        refs.append({'type': 'minecraft:loot_table', 'value': 'lbc:new_year/father_frost_staff', 'weight': 10, 'quality': 5})
    write(reforge_path, reforge)

    spear_tag = RES / 'data/minecraft/tags/item/spears.json'
    if spear_tag.exists():
        spears = load(spear_tag)
    else:
        spears = {'replace': False, 'values': []}
    if 'skywars2:father_frost_staff' not in spears['values']:
        spears['values'].append('skywars2:father_frost_staff')
    write(spear_tag, spears)

    advancement = {'display': {'icon': {'id': 'minecraft:netherite_spear', 'components': {'minecraft:item_model': 'lbc:father_frost_staff'}},
                               'title': text('lbc.adv.event.new_year.father_frost_staff', 'white'),
                               'description': text('lbc.adv.event.new_year.father_frost_staff.lore', 'green'),
                               'frame': 'task', 'show_toast': True, 'announce_to_chat': True, 'hidden': False},
                   'parent': 'lbc:true_advancements/event/new_year/snowball_cannon',
                   'criteria': {'requirement': {'trigger': 'minecraft:impossible'}}}
    write(RES / 'data/lbc/advancement/true_advancements/event/new_year/father_frost_staff.json', advancement)
    notifications = load(RES / 'skywars2/lbc_unlock_notifications.json')
    notifications['notifications']['lbc:true_advancements/event/new_year/father_frost_staff'] = {'subtitle': 'new_death_effect'}
    write(RES / 'skywars2/lbc_unlock_notifications.json', notifications)

    # Page 7400 uses a separate 0-based definition per cosmetic; 3 is the new slot.
    gui = load(RES / 'data/swrg/loot_table/gui/page/7400/1.json')
    gui['pools'][0]['entries'][0]['name'] = 'minecraft:ice'
    gui['pools'][0]['entries'][0]['modifier']['name'] = {'translate': 'win_effect_north_pole', 'color': 'gold', 'italic': False}
    write(RES / 'data/swrg/loot_table/gui/page/7400/3.json', gui)
    menu_path = RES / 'skywars2/cases_cosmetics_menu_source.json'
    menu = load(menu_path)
    rows = menu['pages']['7400']
    gate = 'lbc:true_advancements/event/new_year/father_frost_staff'
    if not any(x.get('slot') == 2 and x.get('owned') is True for x in rows):
        rows.append({'slot': 2, 'gate': gate, 'owned': True, 'table': 'swrg:gui/page/7400/3'})
    if not any(x.get('slot') == 2 and x.get('owned') is False for x in rows):
        rows.append({'slot': 2, 'gate': gate, 'owned': False,
                     'literal': 'minecraft:repeating_command_block[minecraft:item_model="lbc:locked"]'})
    write(menu_path, menu)


if __name__ == '__main__':
    main()
