"""Author the second New Year drop and its ordinary (SWRG) kit; preserve existing keys."""
from __future__ import annotations
import copy
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
OVERLAY = ROOT / 'resourcepack_template/updates/snowball_cannon_2026_12_23'
GATE = 'lbc:true_advancements/event/new_year/snowball_cannon'


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, value):
    ending = '\r\n' if path.exists() and b'\r\n' in path.read_bytes() else '\n'
    path.parent.mkdir(parents=True, exist_ok=True)
    font = path.name == 'default.json' and path.parent.name == 'font'
    payload = json.dumps(value, ensure_ascii=font, indent=4 if font else 2)
    if font:
        payload = re.sub(r'\\u([0-9a-fA-F]{4})', lambda match: '\\u' + match[1].upper(), payload)
    path.write_text(payload + '\n', encoding='utf-8', newline=ending)


def text(key, color='white'):
    return {'translate': key, 'color': color, 'italic': False}


def ref(table, weight=1):
    return {'type': 'minecraft:loot_table', 'value': table, 'weight': weight}


def item(carrier, count=1, components=None):
    entry = {'type': 'minecraft:item', 'name': carrier,
             'modifier': [{'type': 'minecraft:set_count', 'count': count}]}
    if components:
        components = copy.deepcopy(components)
        name, lore = components.pop('minecraft:custom_name', None), components.pop('minecraft:lore', None)
        entry['modifier'].append({'type': 'minecraft:set_components', 'components': components})
        if name:
            entry['modifier'].append({'type': 'minecraft:set_name', 'name': name})
        if lore:
            entry['modifier'].append({'type': 'minecraft:set_lore', 'mode': 'replace_all', 'lore': lore})
    return entry


def table(path, pools):
    write(RES / f'data/{path}.json', {'pools': [{'rolls': 1, 'entries': entries} for entries in pools]})


def main():
    ru = {
        'new_year.snowball_cannon': 'Снегопушка',
        'new_year.snowball_cannon.lore.1': 'Очень быстро стреляет замораживающими снежками',
        'new_year.snowball_cannon.lore.ammo': 'Необходимы блоки снега для стрельбы',
        'new_year.snowball_cannon.cold_damage': 'Урон холодом',
        'new_year.snowball_cannon.in_burst': ' (в очереди)',
        'new_year.snowball_cannon.lore.2': 'Снежки наносят 2 урона холодом и добавляют 1 холод',
        'new_year.snowball_cannon.lore.3': 'Расходует 1 блок снега за очередь',
        'new_year.snowball_cannon.lore.4': 'Вторая снегопушка удваивает выстрелы',
        'new_year.snowball_cannon.lore.5': 'Задержка между очередями: 0.25 с',
        'lbc.adv.event.new_year.snowball_cannon': 'Ледовое Побоище',
        'lbc.adv.event.new_year.snowball_cannon.lore': 'Заморозьте игрока с помощью Снегопушки',
        'new_year.snowman_kit': 'Снеговик',
        'new_year.snowman_kit.lore.1': '8 яиц призыва союзных снеговиков',
        'new_year.snowman_kit.lore.2': '64 снежка',
        'new_year.christmas_snowman_egg': 'Яйцо призыва союзного снеговика',
        'new_year.christmas_snowman_egg.lore': 'Снеговик атакует ближайшего вражеского игрока или злого моба',
        'new_year.christmas_snowman': 'Снеговик',
    }
    en = {
        'new_year.snowball_cannon': 'Snowball Cannon',
        'new_year.snowball_cannon.lore.1': 'Rapidly fires freezing snowballs',
        'new_year.snowball_cannon.lore.ammo': 'Requires snow blocks to fire',
        'new_year.snowball_cannon.cold_damage': 'Freezing damage',
        'new_year.snowball_cannon.in_burst': ' (within a burst)',
        'new_year.snowball_cannon.lore.2': 'Snowballs deal 2 freezing damage and add 1 cold',
        'new_year.snowball_cannon.lore.3': 'Consumes 1 snow block per burst',
        'new_year.snowball_cannon.lore.4': 'A second cannon doubles the shots',
        'new_year.snowball_cannon.lore.5': 'Burst delay: 0.25 s',
        'lbc.adv.event.new_year.snowball_cannon': 'Battle on the Ice',
        'lbc.adv.event.new_year.snowball_cannon.lore': 'Freeze a player with the Snowball Cannon',
        'new_year.snowman_kit': 'Snowman',
        'new_year.snowman_kit.lore.1': '8 allied snow golem spawn eggs',
        'new_year.snowman_kit.lore.2': '64 snowballs',
        'new_year.christmas_snowman_egg': 'Allied snow golem spawn egg',
        'new_year.christmas_snowman_egg.lore': 'The golem attacks the nearest enemy player or hostile mob',
        'new_year.christmas_snowman': 'Snowman',
    }
    for locale, values in [('ru_ru', ru), ('en_us', en)]:
        path = RES / f'assets/skywars2/lang/{locale}.json'
        original = load(path)
        for key, value in values.items():
            if key in original and original[key] != value:
                # This item description rewrite was explicitly requested by the author.
                old_description = 'Стреляет очередью снежков' if locale == 'ru_ru' else 'Fires bursts of snowballs'
                if key != 'new_year.snowball_cannon.lore.1' or original[key] != old_description:
                    raise ValueError(f'Existing translation must not be repurposed: {key}')
        write(path, {**original, **values})
        write(OVERLAY / f'assets/minecraft/lang/{locale}.json', values)

    pine = load(RES / 'data/lbc/loot_table/item_defs/lbc/razorpine__f3061d7a21bb.json')
    pine_lore = next(fn['lore'] for fn in pine['pools'][0]['entries'][0]['modifier'] if fn['type'] == 'minecraft:set_lore')
    def stat(number, key):
        return [{'text': str(number) + ' ', 'italic': False, 'color': 'aqua', 'type': 'text'}, text(key, 'aqua')]
    cannon = item('skywars2:snowball_cannon', components={
        'minecraft:item_model': 'lbc:snowball_cannon', 'minecraft:tooltip_style': 'lbc:tier_c',
        'minecraft:custom_name': text('new_year.snowball_cannon', 'aqua'),
        'minecraft:lore': [copy.deepcopy(pine_lore[0]), text('new_year.snowball_cannon.lore.1'),
            text('new_year.snowball_cannon.lore.ammo'),
            stat(2, 'new_year.snowball_cannon.cold_damage'),
            stat(20, 'shoot_speed') + [text('new_year.snowball_cannon.in_burst', 'aqua')],
            stat(8, 'shoot_all_use')]})
    cannon['modifier'].append({'type': 'minecraft:set_custom_data',
                              'tag': '{snowball_cannon:1,shooter:1,craftusable:1,transformable:1}'})
    table('lbc/loot_table/new_year/snowball_cannon', [[cannon]])
    table('lbc/loot_table/new_year/snowball_cannon_with_snow',
          [[ref('lbc:new_year/snowball_cannon')]] + [[item('minecraft:snow_block', 64)] for _ in range(3)])
    egg = item('skywars2:christmas_snowman_egg', components={
        'minecraft:item_model': 'minecraft:snow_golem_spawn_egg',
        'minecraft:custom_name': text('new_year.christmas_snowman_egg'),
        'minecraft:lore': [text('new_year.christmas_snowman_egg.lore', 'gray')]})
    egg['modifier'].append({'type': 'minecraft:set_custom_data', 'tag': '{christmas_snowman:1}'})
    table('lbc/loot_table/new_year/christmas_snowman_egg', [[egg]])
    eggs = ref('lbc:new_year/christmas_snowman_egg')
    eggs['modifier'] = [{'type': 'minecraft:set_count', 'count': 8}]
    table('swrg/loot_table/game/kit/christmas_snowman', [[eggs], [item('minecraft:snowball', 64)]])
    table('swrg/loot_table/gui/page/3000/24', [[item('minecraft:snow_golem_spawn_egg', components={
        'minecraft:custom_name': text('new_year.snowman_kit'),
        'minecraft:lore': [text('new_year.snowman_kit.lore.1', 'gray'), text('new_year.snowman_kit.lore.2', 'gray')]})]])
    write(RES / 'data/lbc/advancement/true_advancements/event/new_year/snowball_cannon.json', {
        'display': {'icon': {'id': 'minecraft:carrot_on_a_stick', 'components': {'minecraft:item_model': 'lbc:snowball_cannon'}},
                    'title': text('lbc.adv.event.new_year.snowball_cannon'),
                    'description': text('lbc.adv.event.new_year.snowball_cannon.lore', 'green'),
                    'frame': 'task', 'show_toast': True, 'announce_to_chat': True, 'hidden': False},
        'parent': 'lbc:true_advancements/event/new_year/santa_contract',
        'criteria': {'requirement': {'trigger': 'minecraft:impossible'}}})

    for relative, weight in [('new_year/lucky_items', 10), ('transformables_shooter', 1), ('transformables_shooter_all', 1)]:
        path = RES / f'data/lbc/loot_table/{relative}.json'
        value = load(path)
        entries = value['pools'][0]['entries']
        if not any(x.get('value') == 'lbc:new_year/snowball_cannon_with_snow' for x in entries):
            entries.append(ref('lbc:new_year/snowball_cannon_with_snow', weight))
        write(path, value)
    path = RES / 'data/lbc/loot_table/lucky_items.json'
    value = load(path)
    entries = next(x for x in value['pools'][0]['entries'][0]['children'] if x.get('type') == 'minecraft:group')['children']
    if not any(x.get('value') == 'lbc:new_year/snowball_cannon_with_snow' for x in entries):
        entries.append(ref('lbc:new_year/snowball_cannon_with_snow', 10))
    write(path, value)

    # The ordinary kit menu shares the native achievement gate/lock presentation.
    path = RES / 'skywars2/gui_design.json'
    design = load(path)
    page = next(x for x in design['pages'] if x['namespace'] == 'swrg' and x['pageId'] == '3000')
    modifier = 'swrg:locked/new_year_snowball_cannon'
    slot = next((x for x in page['slots'] if x['slot'] == 24), None)
    if slot is None:
        slot = {'slot': 24}
        page['slots'].append(slot)
    # Legacy has an otherwise empty selector placeholder here; it is not a kit.
    assert slot.get('nativeAddition') == 'new_year_snowman' or all(
        'sourceLootTable' not in source for source in slot.get('sources', []))
    slot.update({'slot': 24, 'nativeAddition': 'new_year_snowman',
            'sources': [{'sourceLootTable': 'swrg:gui/page/3000/24'}, {'itemModifier': 'swrg:select'}],
            'lockedVariants': [{'item': 'minecraft:repeating_command_block',
                'components': {'minecraft:item_model': 'lbc:locked'},
                'conditions': {'tags': [], 'advancements': {GATE: False}}, 'modifiers': [modifier]}],
            'unlockConditions': {'tags': [], 'advancements': {GATE: True}}})
    if not any(x['modifierId'] == modifier for x in design['sharedModifiers']):
        entry = copy.deepcopy(next(x for x in design['sharedModifiers'] if x['modifierId'] == 'swrg:locked/halloween_food'))
        entry['modifierId'] = modifier
        entry['sourceComponentBindings']['lore'][1]['terms'][0]['literalComponent']['translate'] = 'lbc.adv.event.new_year.snowball_cannon'
        design['sharedModifiers'].append(entry)
    write(path, design)
    path = RES / 'skywars2/lbc_unlock_notifications.json'
    value = load(path)
    value['notifications'][GATE] = {'subtitle': 'new_kit'}
    write(path, value)
    write(OVERLAY / 'assets/minecraft/font/default.json', {'providers': [{
        'type': 'bitmap', 'file': 'lbc:font/snow_block_ammo.png', 'ascent': 8, 'height': 9, 'chars': ['\ue178']}]})


if __name__ == '__main__':
    main()
