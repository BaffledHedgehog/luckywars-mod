"""Build the native one-screen upgrader's pixel glyphs, preserving authored assets."""
from pathlib import Path
import argparse
import hashlib
import json
import shutil

from PIL import Image, ImageDraw
from build_santofact_assets import merge_language, protected, write
from build_new_drop_roulette import base, arc, pointer

ROOT = Path(__file__).resolve().parents[1]
OVERLAY = ROOT / 'resourcepack_template/updates/new_drop_gui_2026_12_26'
RU = {
    'skywars2.upgrader.inventory': '\u0412\u0430\u0448\u0438 \u0430\u0440\u0442\u0435\u0444\u0430\u043a\u0442\u044b',
    'skywars2.upgrader.upgrades': '\u0423\u043b\u0443\u0447\u0448\u0435\u043d\u0438\u0435',
    'skywars2.upgrader.inventory_page': '\u0410\u0440\u0442\u0435\u0444\u0430\u043a\u0442\u044b: %s\u2013%s \u0438\u0437 %s',
}
EN = {
    'skywars2.upgrader.inventory': 'Your artifacts',
    'skywars2.upgrader.upgrades': 'Upgrade',
    'skywars2.upgrader.inventory_page': 'Artifacts: %s\u2013%s of %s',
}


def build():
    providers = [{'type': 'space', 'advances': {
        **{chr(0xF000+i): i for i in range(513)},
        **{chr(0xF400+i): -i for i in range(513)},
    }}]

    def bitmap(name, image, char, height, ascent):
        path = OVERLAY / f'assets/skywars2/textures/font/new_drop/{name}.png'
        path.parent.mkdir(parents=True, exist_ok=True)
        image.save(path)
        providers.append({'type': 'bitmap', 'file': f'skywars2:font/new_drop/{name}.png',
                          'height': height, 'ascent': ascent, 'chars': [chr(char)]})

    for selected in (False, True):
        image = Image.new('RGBA', (22, 22))
        draw = ImageDraw.Draw(image)
        draw.rectangle((0, 0, 21, 21), fill=(14, 23, 31, 235),
                       outline=(75, 235, 113, 255) if selected else (65, 92, 111, 255), width=2)
        bitmap('selected' if selected else 'slot', image, 0xE111 if selected else 0xE110, 22, 16)
    advances = []
    for index, form in enumerate(('rhombus', 'cube', 'sphere', 'rod')):
        image = Image.open(ROOT / f'resourcepack_template/updates/santofacts_2026_12_25/assets/lbc/textures/item/santofact_{form}.png').convert('RGBA')
        advances.append(image.getchannel('A').getbbox()[2] + 1)
        bitmap(form, image, 0xE100+index, 16, 13)

    # Small, language-independent multiplier labels. They are icons, not buttons.
    pixels = {
        'x': ('00000','00000','10001','01010','00100','01010','10001'),
        '1': ('00100','01100','00100','00100','00100','00100','01110'),
        '2': ('01110','10001','00001','00010','00100','01000','11111'),
        '5': ('11111','10000','11110','00001','00001','10001','01110'),
        '0': ('01110','10001','10011','10101','11001','10001','01110'),
        'M': ('10001','11011','10101','10101','10001','10001','10001'),
        'A': ('01110','10001','10001','11111','10001','10001','10001'),
        'X': ('10001','10001','01010','00100','01010','10001','10001'),
    }
    for index, label in enumerate(('x2', 'x5', 'x10', 'MAX')):
        image = Image.new('RGBA', (40, 22)); draw = ImageDraw.Draw(image)
        for col, letter in enumerate(label):
            for y, row in enumerate(pixels[letter]):
                for x, bit in enumerate(row):
                    if bit == '1': draw.point((2+col*6+x, 7+y), fill=(235, 242, 245, 255))
        # Alpha1 fixes the measured advance; the native font shader discards it.
        draw.point((39,3),fill=(255,255,255,1))
        bitmap('mode_'+str(index), image, 0xE120+index, 22, 16)
    for index, right in enumerate((False, True)):
        image = Image.new('RGBA', (22, 22)); draw = ImageDraw.Draw(image)
        for y in range(5, 17):
            x = 14-abs(y-10) if right else 7+abs(y-10)
            draw.rectangle((x, y, x+1, y), fill=(85, 220, 234, 255))
        draw.point((21,4),fill=(255,255,255,1))
        bitmap('next' if right else 'previous', image, 0xE130+index, 22, 16)
    image = Image.new('RGBA',(1,22))
    image.putpixel((0,4),(255,255,255,1))
    bitmap('anchor',image,0xE140,22,16)

    # Font layers give the wheel its own column in the same native text widget.
    # The east-side pixel is a stationary decorative pin, fixing every advance
    # at 81px regardless of the moving pointer or the gold sector's shape.
    for name, count, start, paint in (('base', 1, 0xE400, lambda n,x,y: base(x,y)),
                                    ('arc', 361, 0xE500, arc), ('pointer', 360, 0xE700, pointer)):
        cols = 16 if count > 1 else 1
        rows = (count+cols-1)//cols
        atlas = Image.new('RGBA', (cols*64, rows*64))
        for frame in range(count):
            tile = Image.frombytes('RGBA', (64,64), b''.join(paint(frame,x,y) for y in range(64) for x in range(64)))
            tile.putpixel((63,31), (65,92,111,255))
            atlas.paste(tile, ((frame%cols)*64,(frame//cols)*64))
        path = OVERLAY / f'assets/skywars2/textures/font/new_drop/wheel_{name}.png'
        atlas.save(path)
        providers.append({'type':'bitmap','file':f'skywars2:font/new_drop/wheel_{name}.png',
                          'height':80,'ascent':16,
                          'chars':[''.join(chr(start+y*cols+x) if y*cols+x<count else '\0'
                                           for x in range(cols)) for y in range(rows)]})
    write(OVERLAY / 'assets/skywars2/font/new_drop_gui.json', {'providers':providers})
    for lang, values in (('ru_ru', RU), ('en_us', EN)):
        write(OVERLAY / f'assets/minecraft/lang/{lang}.json', values)
    print('Artifact advances:', advances, '; wheel81, slot23, label41')


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--pack', type=Path)
    ap.add_argument('--server-languages', action='store_true')
    args = ap.parse_args()
    previous={src.relative_to(OVERLAY).as_posix():src.read_bytes()
              for src in (OVERLAY/'assets/skywars2').rglob('*') if src.is_file()}
    build()
    if args.server_languages:
        for lang, values in (('ru_ru', RU), ('en_us', EN)):
            merge_language(ROOT / f'src/main/resources/assets/skywars2/lang/{lang}.json', values)
    if args.pack:
        pack = args.pack.resolve()
        assert (pack / 'pack.mcmeta').is_file()
        before = protected(pack)
        for src in (OVERLAY/'assets/skywars2').rglob('*'):
            if not src.is_file(): continue
            dest = pack/src.relative_to(OVERLAY)
            if dest.exists() and dest.read_bytes() != src.read_bytes() and dest.read_bytes()!=previous.get(src.relative_to(OVERLAY).as_posix()):
                raise RuntimeError('Preserving differing authored GUI asset: '+str(dest))
            dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dest)
        for lang, values in (('ru_ru', RU), ('en_us', EN)):
            merge_language(pack/f'assets/minecraft/lang/{lang}.json',values)
        after = protected(pack)
        owned={str(src.relative_to(OVERLAY)) for src in (OVERLAY/'assets/skywars2').rglob('*') if src.is_file()}
        assert all(after.get(name)==digest for name,digest in before.items() if name not in owned)
        write(OVERLAY/'pack.mcmeta',{'pack':json.loads((pack/'pack.mcmeta').read_text(encoding='utf-8-sig'))['pack']})
        print('Manual pack merged; preserved unrelated fonts/shaders:',sum(name not in owned for name in before))


if __name__ == '__main__': main()
