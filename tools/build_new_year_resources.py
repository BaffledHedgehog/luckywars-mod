"""Build the additive New Year overlay and authored event JSON (never the live pack)."""
from __future__ import annotations
import copy
import json
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
PACK = ROOT / 'resourcepack_template/updates/new_year_2026_12_22'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    # Keep authored LF files stable; the legacy UI/language sources use CRLF.
    newline = '\n'
    if path.exists() and b'\r\n' in path.read_bytes():
        newline = '\r\n'
    if path.name in {'transformables_staff_all.json', 'lbc_unlock_notifications.json'}:
        newline = '\n'
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline=newline)


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def table(name, value):
    write(RES / f'data/lbc/loot_table/{name}.json', value)


def pool(entries):
    return {'pools': [{'rolls': 1, 'entries': entries}]}


def ref(name, weight=1):
    return {'type': 'minecraft:loot_table', 'value': 'lbc:' + name, 'weight': weight}


def text(key, color):
    return {'translate': key, 'color': color, 'italic': False}


def item(carrier, model, key, flags, lore=(), color='white', tier=None):
    components = {'minecraft:item_model': 'lbc:' + model}
    if tier:
        components['minecraft:tooltip_style'] = 'lbc:tier_' + tier
    modifiers = [
        {'type': 'minecraft:set_components', 'components': components},
        {'type': 'minecraft:set_name', 'name': text(key, color)},
        {'type': 'minecraft:set_custom_data', 'tag': flags},
    ]
    if lore:
        modifiers.append({'type': 'minecraft:set_lore', 'mode': 'replace_all', 'lore': list(lore)})
    return pool([{'type': 'minecraft:item', 'name': carrier, 'modifier': modifiers}])


def main():
    translations = {
        'santa_contract': 'Контракт с Сантой',
        'santa_contract.lore.1': 'Призывает санту-бомбардировщика на позиции взгляда',
        'santa_contract.lore.2': 'Расходуется',
        'christmas_donkey': 'Яйцо призыва рождественского осла',
        'christmas_donkey.lore': 'Осёл умеет 2 секунды летать при прыжке',
        'lbcskill.36': 'Рождественский осёл',
        'lbcskill.36.lore.1': 'Яйцо призыва рождественского осла',
        'lbcskill.36.lore.2': 'Осёл умеет 2 секунды летать при прыжке',
        'lbc.adv.event.new_year': 'Новый год!                   ',
        'lbc.adv.event.new_year.lore': 'Подарите им как можно больше боли',
        'lbc.adv.event.new_year.santa_contract': 'Не дымоход!                             ',
        'lbc.adv.event.new_year.santa_contract.lore': 'Вызовите санту бомбардировщика на противника через Контракт с Сантой',
        'lbc.new_year.memcoin': 'обычный мемкойн',
        'lbc.new_year.memcoin_silver': 'серебрянный мемкойн',
        'lbc.new_year.memcoin_epic': 'эпический мемкойн',
        'lbc.new_year.memcoin_gold': 'золотой мемкойн',
        'case_new_year': 'Новогодний кейс Пандоры',
        'case_new_year.lore': 'Праздничные награды Пандоры',
        'key_new_year': 'Новогодний ключ Пандоры',
    }
    english = {
        'santa_contract': 'Contract with Santa', 'santa_contract.lore.1': 'Summons a Santa bomber at the position you are looking at',
        'santa_contract.lore.2': 'Consumed on use', 'christmas_donkey': 'Christmas donkey spawn egg',
        'christmas_donkey.lore': 'The donkey can fly for 2 seconds when jumping',
        'lbcskill.36': 'Christmas donkey', 'lbcskill.36.lore.1': 'Christmas donkey spawn egg',
        'lbcskill.36.lore.2': 'The donkey can fly for 2 seconds when jumping',
        'lbc.adv.event.new_year': 'Happy New Year!                   ',
        'lbc.adv.event.new_year.lore': 'Give them as much pain as possible',
        'lbc.adv.event.new_year.santa_contract': 'Not a chimney!                             ',
        'lbc.adv.event.new_year.santa_contract.lore': 'Call Santa the bomber on an opponent using a Contract with Santa',
        'lbc.new_year.memcoin': 'ordinary memcoin', 'lbc.new_year.memcoin_silver': 'silver memcoin',
        'lbc.new_year.memcoin_epic': 'epic memcoin', 'lbc.new_year.memcoin_gold': 'gold memcoin',
        'case_new_year': 'New Year Pandora case', 'case_new_year.lore': 'Festive Pandora rewards',
        'key_new_year': 'New Year Pandora key',
    }
    for locale, values in [('ru_ru', translations), ('en_us', english)]:
        path = RES / f'assets/skywars2/lang/{locale}.json'
        data = load(path) if path.exists() else {}
        data.update(values)
        write(path, data)
        write(PACK / f'assets/minecraft/lang/{locale}.json', values)

    table('new_year/santa_contract', item('skywars2:santa_contract', 'santa_contract', 'santa_contract',
          '{santa_contract:1,transformable:1,spellitem:1}',
          [[text('type', 'aqua'),text('spell', 'aqua')],text('santa_contract.lore.1', 'aqua'), text('santa_contract.lore.2', 'aqua')], 'aqua', tier='s'))
    table('new_year/lucky_items', pool([ref('new_year/santa_contract', 10)]))
    table('new_year/transformables_spells', pool([ref('new_year/santa_contract', 10)]))
    for name, value, color in [('memcoin', 1, 'white'), ('memcoin_silver', 10, 'gray'),
                               ('memcoin_epic', 100, 'light_purple'), ('memcoin_gold', 1000, 'gold')]:
        table('new_year/' + name, item('minecraft:gold_nugget', name, 'lbc.new_year.' + name,
              '{new_year_memcoin:' + str(value) + '}', color=color))
    table('kit/christmas_donkey', item('skywars2:christmas_donkey_egg', 'christmas_donkey', 'christmas_donkey',
          '{christmas_donkey:1}', [text('christmas_donkey.lore', 'gray')]))
    lucky_path = RES / 'data/lbc/loot_table/lucky_items.json'
    lucky = load(lucky_path)
    branches = lucky['pools'][0]['entries'][0]['children']
    branch = next((x for x in branches if x.get('value') == 'lbc:new_year/lucky_items'), None)
    if branch is None:
        halloween = next(x for x in branches if x.get('value') == 'lbc:halloween/lucky_items')
        branch = json.loads(json.dumps(halloween).replace('halloween', 'new_year'))
        branches.insert(branches.index(halloween), branch)
    # Only the bonus roll changes. The ordinary pool and tree gifts have their own odds.
    chance = next(x for x in branch['condition']['terms'] if x['type'].split(':')[-1] == 'random_chance')
    chance['chance'] = 0.1
    group = next(x for x in branches if x.get('type') == 'minecraft:group')['children']
    if not any(x.get('value') == 'lbc:new_year/santa_contract' for x in group):
        group.append(ref('new_year/santa_contract', 10))
    write(lucky_path, lucky)
    staff_path = RES / 'data/lbc/loot_table/transformables_staff_all.json'
    staff = load(staff_path)
    staff['pools'][0]['entries'] = [x for x in staff['pools'][0]['entries'] if x.get('value') != 'lbc:new_year/transformables_staff']
    write(staff_path, staff)
    spells_path = RES / 'data/lbc/loot_table/transformables_spells.json'
    spells = load(spells_path)
    if not any(x.get('value') == 'lbc:new_year/transformables_spells' for x in spells['pools'][0]['entries']):
        spells['pools'][0]['entries'].append(ref('new_year/transformables_spells', 1))
    write(spells_path, spells)

    for suffix, parent, icon, key, desc_color in [('', 'lbc:true_advancements/event/root', {'id': 'minecraft:spruce_sapling'}, 'new_year', 'red'),
          ('/santa_contract', 'lbc:true_advancements/event/new_year', {'id': 'minecraft:paper', 'components': {'item_model': 'lbc:santa_contract'}}, 'new_year.santa_contract', 'green')]:
        write(RES / f'data/lbc/advancement/true_advancements/event/new_year{suffix}.json', {
            'display': {'icon': icon, 'title': text('lbc.adv.event.' + key, 'white'),
                        'description': text('lbc.adv.event.' + key + '.lore', desc_color),
                        'frame': 'task', 'show_toast': True, 'announce_to_chat': True, 'hidden': False},
            'parent': parent, 'criteria': {'requirement': {'trigger': 'minecraft:impossible'}}})
    loadouts_path = RES / 'skywars2/lbc_loadouts.json'
    loadouts = load(loadouts_path)
    gate = 'lbc:true_advancements/event/new_year/santa_contract'
    if not any(x['id'] == 37 for x in loadouts['skills']):
        loadouts['skills'].append({'id': 37, 'page': 10100, 'slot': 9, 'gate': gate, 'table': 'lbc:kit/christmas_donkey',
                                  'lockedKey': 'lbc.adv.event.new_year.santa_contract.lore'})
    write(loadouts_path, loadouts)
    from build_new_year_gift_pools import main as build_new_year_gift_pools
    build_new_year_gift_pools()
    path = RES / 'skywars2/lbc_unlock_notifications.json'
    data = load(path)
    data['notifications'][gate] = {'subtitle': 'new_skill'}
    write(path, data)
    gui = load(RES / 'data/lbc/loot_table/gui/page/10100/5.json')
    entry = gui['pools'][0]['entries'][0]
    entry['name'] = 'skywars2:christmas_donkey_egg'
    modifiers = entry['modifier']
    modifiers.insert(0, {'type': 'minecraft:set_components', 'components': {'minecraft:item_model': 'lbc:christmas_donkey'}})
    next(x for x in modifiers if x['type'] == 'minecraft:set_name')['name'] = text('lbcskill.36', 'white')
    lore = next(x for x in modifiers if x['type'] == 'minecraft:set_lore')['lore']
    stats = copy.deepcopy(lore[-2:])
    stats = json.loads(json.dumps(stats).replace('[32]', '[36]'))
    next(x for x in modifiers if x['type'] == 'minecraft:set_lore')['lore'] = [text('lbcskill.36.lore.1', 'gray'), text('lbcskill.36.lore.2', 'gray')] + stats
    table('gui/page/10100/9', gui)
    for page, slot in [(5000, 4), (6000, 12), (6000, 13), (6000, 14)]:
        path = RES / f'data/swrg/loot_table/gui/page/{page}/{slot}_halloween.json'
        data = json.loads(json.dumps(load(path)).replace('halloween', 'new_year'))
        entry = data['pools'][0]['entries'][0]
        if page == 5000:
            entry['name'] = 'minecraft:chest'
            # The Halloween tint is a frame marker for the New Drop reward shader.
            for modifier in entry['modifier']:
                if modifier['type'] == 'minecraft:set_components':
                    modifier['components'].pop('minecraft:item_model', None)
                for line in modifier.get('lore', []):
                    if line.get('translate') == 'case_new_year.lore':
                        line['color'] = 'white'
        else:
            for modifier in entry['modifier']:
                if modifier['type'] == 'minecraft:set_components':
                    modifier['components']['item_model'] = 'minecraft:trial_key'
        write(path.with_name(f'{slot}_new_year.json'), data)

    # Original 16x16 pixel placeholders: sealed parchment, festive egg, four coin tiers.
    for name in ['santa_contract', 'christmas_donkey', 'memcoin', 'memcoin_silver', 'memcoin_epic', 'memcoin_gold']:
        image = Image.new('RGBA', (16, 16))
        draw = ImageDraw.Draw(image)
        if name == 'santa_contract':
            draw.rectangle((3, 1, 12, 14), fill='#98683d')
            draw.rectangle((4, 2, 11, 13), fill='#f4dfaa')
            for y in (4, 6, 8): draw.line((5, y, 10, y), fill='#9a7954')
            draw.rectangle((8, 10, 11, 12), fill='#b72f37')
            draw.point((9, 10), fill='#ff7e77')
        elif name == 'christmas_donkey':
            draw.polygon([(6, 2), (9, 2), (12, 7), (12, 12), (10, 14), (5, 14), (3, 12), (3, 7)], fill='#594b42')
            draw.polygon([(6, 3), (9, 3), (11, 7), (11, 12), (9, 13), (5, 13), (4, 11), (4, 7)], fill='#b7a792')
            draw.rectangle((5, 7, 7, 9), fill='#756759')
            draw.rectangle((9, 11, 11, 12), fill='#756759')
            draw.polygon([(4, 6), (6, 1), (10, 1), (12, 6)], fill='#be2935')
            draw.rectangle((3, 6, 12, 7), fill='#f6eeee')
            draw.rectangle((10, 0, 12, 2), fill='#f6eeee')
        else:
            colors = {'memcoin': ('#4a3329', '#b57a47', '#edb06e'), 'memcoin_silver': ('#384654', '#9cabb6', '#e4eff4'),
                      'memcoin_epic': ('#4c2868', '#aa66d4', '#e2b1ff'), 'memcoin_gold': ('#805219', '#e6ab29', '#fff08a')}
            dark, mid, light = colors[name]
            draw.polygon([(5, 1), (10, 1), (14, 5), (14, 10), (10, 14), (5, 14), (1, 10), (1, 5)], fill=dark)
            draw.polygon([(5, 2), (10, 2), (13, 5), (13, 10), (10, 13), (5, 13), (2, 10), (2, 5)], fill=mid)
            draw.line([(3, 6), (5, 3), (9, 3)], fill=light, width=1)
            draw.line([(5, 10), (5, 6), (7, 8), (9, 6), (9, 10)], fill=dark, width=1)
        path = PACK / f'assets/lbc/textures/item/{name}.png'
        path.parent.mkdir(parents=True, exist_ok=True)
        image.save(path)
        write(PACK / f'assets/lbc/models/item/{name}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'lbc:item/{name}'}})
        write(PACK / f'assets/lbc/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': f'lbc:item/{name}'}})
    write(PACK / 'assets/minecraft/sounds.json', {
        'lbcsounds.new_year_start': {'sounds': [{'name': 'minecraft:lbcsounds/new_year_start', 'stream': True}]},
        'lbcsounds.santa_contract': {'sounds': [{'name': 'minecraft:lbcsounds/santa_contract', 'stream': False}]},
    })


if __name__ == '__main__':
    main()
