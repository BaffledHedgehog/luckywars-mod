"""Original flat seasonal icons and additive translations; preserve authored pack art."""
from pathlib import Path
import argparse
import hashlib
import json
from PIL import Image, ImageDraw
from build_santofact_assets import write, protected, merge_language

ROOT=Path(__file__).resolve().parents[1]
OVERLAY=ROOT/'resourcepack_template/updates/new_year_rewards_2026_12_27'
RU={
    'skywars2.new_year.gift_cage.name':'\u041d\u043e\u0432\u043e\u0433\u043e\u0434\u043d\u0438\u0439 \u043f\u043e\u0434\u0430\u0440\u043e\u043a',
    'skywars2.new_year.request.name':'\u041d\u043e\u0432\u043e\u0433\u043e\u0434\u043d\u0438\u0439 \u0434\u0440\u043e\u043f-\u0440\u0435\u043a\u0432\u0435\u0441\u0442',
    'skywars2.new_year.copy_count':'\u041a\u043e\u043b\u0438\u0447\u0435\u0441\u0442\u0432\u043e: %s',
    'skywars2.new_year.from_santa':'\u0412\u044b\u043f\u0430\u0434\u0430\u0435\u0442 \u0438\u0437 \u042f\u0449\u0438\u043a\u0430 \u0421\u0430\u043d\u0442\u044b',
    'skywars2.new_year.received':'\u041f\u043e\u043b\u0443\u0447\u0435\u043d\u043e: %s',
}
EN={
    'skywars2.new_year.gift_cage.name':'New Year Present',
    'skywars2.new_year.request.name':'New Year Drop Request',
    'skywars2.new_year.copy_count':'Copies: %s',
    'skywars2.new_year.from_santa':"Found in Santa's Crate",
    'skywars2.new_year.received':'Received: %s',
}


def build():
    gift=Image.new('RGBA',(16,16));d=ImageDraw.Draw(gift)
    d.rectangle((2,6,13,14),fill=(160,35,51,255),outline=(73,29,39,255))
    d.rectangle((1,5,14,7),fill=(228,64,76,255),outline=(91,36,45,255))
    d.rectangle((6,5,9,14),fill=(77,170,97,255));d.line((7,6,7,13),fill=(135,224,132,255))
    d.rectangle((3,2,6,4),outline=(231,192,60,255));d.rectangle((9,2,12,4),outline=(231,192,60,255))
    d.line((6,4,9,4),fill=(255,231,123,255));d.line((3,8,3,12),fill=(240,94,105,255))
    # Alpha-one anchors stabilize the 17px advance without adding a visible pixel.
    gift.putpixel((15,0),(255,255,255,1))
    request=Image.new('RGBA',(16,16));d=ImageDraw.Draw(request)
    d.rectangle((1,4,14,13),fill=(229,220,184,255),outline=(113,84,66,255))
    d.line((2,5,7,10,13,5),fill=(179,152,112,255));d.rectangle((6,9,9,12),fill=(207,45,55,255))
    request.putpixel((15,0),(255,255,255,1))
    atlas=Image.new('RGBA',(32,16));atlas.paste(gift,(0,0));atlas.paste(request,(16,0))
    target=OVERLAY/'assets/skywars2/textures/font/new_year_drop_icons.png';target.parent.mkdir(parents=True,exist_ok=True);atlas.save(target)
    texture=OVERLAY/'assets/skywars2/textures/item/new_year_gift_cage.png';texture.parent.mkdir(parents=True,exist_ok=True);gift.save(texture)
    pixels={
        '0':('01110','10001','10011','10101','11001','10001','01110'),
        '1':('00100','01100','00100','00100','00100','00100','01110'),
        '5':('11111','10000','11110','00001','00001','10001','01110'),
        'Q':('01110','10001','10001','10001','10101','10010','01101'),
    }
    labels=Image.new('RGBA',(80,22));d=ImageDraw.Draw(labels)
    for i,text in enumerate(['Q500','Q10000']):
        for col,letter in enumerate(text):
            for y,row in enumerate(pixels[letter]):
                for x,bit in enumerate(row):
                    if bit=='1':d.point((i*40+2+col*6+x,7+y),fill=(255,218,101,255))
        d.point((i*40+39,3),fill=(255,255,255,1))
    labels.save(OVERLAY/'assets/skywars2/textures/font/new_year_target_labels.png')
    write(OVERLAY/'assets/skywars2/font/new_year_drop_icons.json',{'providers':[
        {'type':'bitmap','file':'skywars2:font/new_year_drop_icons.png','height':16,'ascent':13,'chars':['\uE000\uE001']},
        {'type':'bitmap','file':'skywars2:font/new_year_target_labels.png','height':22,'ascent':16,'chars':['\uE010\uE011']},
    ]})
    write(OVERLAY/'assets/skywars2/models/item/new_year_gift_cage.json',{'parent':'minecraft:item/generated','textures':{'layer0':'skywars2:item/new_year_gift_cage'}})
    write(OVERLAY/'assets/skywars2/items/new_year_gift_cage.json',{'model':{'type':'minecraft:model','model':'skywars2:item/new_year_gift_cage'}})
    for lang,values in [('ru_ru',RU),('en_us',EN)]:write(OVERLAY/f'assets/minecraft/lang/{lang}.json',values)


def main():
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--pack',type=Path,required=True);ap.add_argument('--report',type=Path,required=True);args=ap.parse_args()
    from check_santofacts_native import low_priority
    low_priority();build();pack=args.pack;before=protected(pack)
    pngs={p.relative_to(pack).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in (pack/'assets').rglob('*.png')}
    for src in (OVERLAY/'assets/skywars2').rglob('*'):
        if not src.is_file():continue
        target=pack/src.relative_to(OVERLAY)
        if target.exists() and target.read_bytes()!=src.read_bytes():raise RuntimeError('Preserve authored seasonal visual: '+str(target))
        target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(src.read_bytes())
    for lang,values in [('ru_ru',RU),('en_us',EN)]:
        merge_language(pack/f'assets/minecraft/lang/{lang}.json',values)
        merge_language(ROOT/f'src/main/resources/assets/skywars2/lang/{lang}.json',values)
    after=protected(pack);assert all(after.get(p)==v for p,v in before.items())
    assert all(hashlib.sha256((pack/p).read_bytes()).hexdigest()==v for p,v in pngs.items())
    report={'preservedFontsAndShaders':len(before),'preservedExistingPngs':len(pngs),'newIconAdvance':17,'targetLabelAdvance':41,'translations':list(RU)}
    write(args.report,report);print(json.dumps(report))


if __name__=='__main__':main()
