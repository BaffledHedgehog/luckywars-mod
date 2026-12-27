"""Original three-part pixel frames, additive seasonal icons and exact native nickname metrics."""
from pathlib import Path
import argparse, hashlib, io, json, zipfile
from PIL import Image, ImageDraw
from build_santofact_assets import write, protected, merge_language

ROOT=Path(__file__).resolve().parents[1]
OVERLAY=ROOT/'resourcepack_template/updates/name_frames_2026_12_27'
COLORS=[0xf9fffe,0xf9801d,0xc74ebd,0x3ab3da,0xfed83d,0x80c71f,0xf38baa,0x474f52,
        0x9d9d97,0x169c9c,0x8932b8,0x3c44aa,0x835432,0x5e7c16,0xb02e26,0x1d1d21]
RU_NAMES=['Белая','Оранжевая','Пурпурная','Голубая','Жёлтая','Лаймовая','Розовая','Серая',
          'Светло-серая','Бирюзовая','Фиолетовая','Синяя','Коричневая','Зелёная','Красная','Чёрная',
          'Иней','Снежинка','Сосульки','Льдинки','Ёлочная','Подарочная','Леденцовая','Звёздная','Северная','Метель',
          'Полярная ночь','Северное сияние','Хрустальная','Праздничная гирлянда','Зимний венок',
          'Корона Севера','Сокровище Санты','Ледяное пламя']
EN_NAMES=['White','Orange','Magenta','Light Blue','Yellow','Lime','Pink','Gray','Light Gray','Cyan','Purple','Blue','Brown','Green','Red','Black',
          'Rime','Snowflake','Icicles','Ice Chips','Fir','Gift Ribbon','Candy Cane','Starlight','Northern','Blizzard',
          'Polar Night','Northern Lights','Crystal','Festive Garland','Winter Wreath','Northern Crown',"Santa's Treasure",'Icy Flame']


def rgba(color):return ((color>>16)&255,(color>>8)&255,color&255,255)
def quality(index):return 10 if index<16 else 100 if index<26 else 200 if index<31 else 500
def ink(index):return COLORS[index] if index<16 else [0xb9edff,0xd7faff,0x8ddcec,0x60b5e8,0x58ab65,0xe76474,0xffd6d6,0xffe890,0x84a8ff,0xe5faff,0x7d80eb,0x68e4c9,0xc4e9ff,0xfec76a,0x3cce91,0x7dd5ff,0xffd249,0x5bdfff][index-16]


def parts(index):
    c=rgba(ink(index));hi=rgba(0xf3fcff if index!=0 else 0xc3e6ee)
    left=Image.new('RGBA',(16,20));d=ImageDraw.Draw(left)
    d.line((5,4,15,4),fill=c);d.line((5,16,15,16),fill=c);d.line((5,4,5,16),fill=c)
    if index>=16:
        d.polygon([(2,10),(5,7),(8,10),(5,13)],fill=c);d.point((5,10),fill=hi)
        theme=(index-16)%10
        if theme in (0,1,2,3,8,9):
            d.line((0,10,9,10),fill=c);d.line((4,6,4,14),fill=c)
            d.point((1,7),fill=hi);d.point((1,13),fill=hi)
        elif theme in (4,8):
            d.polygon([(4,3),(0,9),(3,9),(0,13),(8,13),(5,9),(8,9)],fill=c)
        elif theme in (5,6):
            d.rectangle((0,7,8,14),fill=c);d.line((4,7,4,14),fill=hi);d.line((0,10,8,10),fill=hi)
        elif theme==7:
            d.line((4,2,4,18),fill=c);d.line((0,10,8,10),fill=c);d.point((4,10),fill=hi)
        if index>=26:
            d.line((7,3,15,3),fill=hi);d.line((7,17,15,17),fill=hi)
            d.point((2,4),fill=c);d.point((2,16),fill=c)
        if index>=31:
            d.polygon([(0,3),(3,5),(5,1),(7,5),(10,3),(8,8),(2,8)],fill=c)
            d.point((5,3),fill=hi);d.point((1,17),fill=hi);d.point((9,18),fill=c)
    right=left.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    # Native bitmap advances depend on the last nonzero alpha texel.
    left.putpixel((15,0),(255,255,255,1));right.putpixel((15,0),(255,255,255,1))
    middle=Image.new('RGBA',(1,20));middle.putpixel((0,4),c);middle.putpixel((0,16),c)
    if index>=26:middle.putpixel((0,3),hi);middle.putpixel((0,17),hi)
    return left,middle,right


def build(pack):
    root=OVERLAY/'assets/skywars2';frames=[parts(i) for i in range(34)]
    providers=[]
    for part,(width,base) in enumerate([(16,0xe000),(1,0xe100),(16,0xe200)]):
        atlas=Image.new('RGBA',(width*34,20))
        for i,parts_ in enumerate(frames):atlas.paste(parts_[part],(width*i,0))
        path=root/f'textures/font/name_frame_part_{part}.png';path.parent.mkdir(parents=True,exist_ok=True);atlas.save(path)
        providers.append({'type':'bitmap','file':f'skywars2:font/name_frame_part_{part}.png','height':20,'ascent':14,'chars':[''.join(chr(base+i) for i in range(34))]})
    spaces={chr(0xf000+i):i for i in range(513)};spaces.update({chr(0xf400+i):-i for i in range(513)})
    providers.append({'type':'space','advances':spaces});write(root/'font/name_frames.json',{'providers':providers})
    # Existing gift icon stays at its stable item/model identity.
    old=ROOT/'resourcepack_template/updates/new_year_rewards_2026_12_27/assets/skywars2/textures/font/new_year_drop_icons.png'
    old_icons=Image.open(old).convert('RGBA');icons=[old_icons.crop((0,0,16,16)),old_icons.crop((16,0,32,16))]
    ice=Image.new('RGBA',(16,16));d=ImageDraw.Draw(ice)
    for x,y in [(8,8),(3,4),(12,4),(4,12),(12,12)]:
        d.polygon([(x,y-3),(x+2,y),(x,y+3),(x-2,y)],fill=(102,207,255,255),outline=(212,251,255,255))
    icons.append(ice)
    for i in range(34):
        tile=Image.new('RGBA',(16,16));d=ImageDraw.Draw(tile);c=rgba(ink(i))
        d.rectangle((2,3,13,12),outline=c);d.line((5,9,7,5,9,9),fill=(255,255,255,255));d.point((7,8),fill=(255,255,255,255))
        if i>=16:
            d.polygon([(0,7),(3,4),(5,7),(3,10)],fill=c);d.polygon([(11,7),(13,4),(15,7),(13,10)],fill=c)
        if i>=26:d.line((4,1,11,1),fill=c);d.line((4,14,11,14),fill=c)
        if i>=31:d.polygon([(5,3),(4,0),(7,2),(9,0),(11,3)],fill=(255,223,105,255))
        icons.append(tile)
    atlas=Image.new('RGBA',(16*len(icons),16))
    for i,icon in enumerate(icons):icon.putpixel((15,0),(255,255,255,1));atlas.paste(icon,(16*i,0))
    atlas.save(root/'textures/font/seasonal_catalog.png')
    glyphs={'0':['01110','10001','10011','10101','11001','10001','01110'],'1':['00100','01100','00100','00100','00100','00100','01110'],
            '2':['01110','10001','00001','00010','00100','01000','11111'],'5':['11111','10000','11110','00001','00001','10001','01110'],
            'Q':['01110','10001','10001','10001','10101','10010','01101']}
    labels=Image.new('RGBA',(40*5,22));d=ImageDraw.Draw(labels)
    for i,text in enumerate(['Q10','Q100','Q200','Q500','Q10000']):
        for col,char in enumerate(text):
            for y,row in enumerate(glyphs[char]):
                for x,v in enumerate(row):
                    if v=='1':d.point((i*40+2+col*6+x,7+y),fill=(255,218,101,255))
        d.point((i*40+39,3),fill=(255,255,255,1))
    labels.save(root/'textures/font/seasonal_quality.png')
    write(root/'font/seasonal_catalog.json',{'providers':[
        {'type':'bitmap','file':'skywars2:font/seasonal_catalog.png','height':16,'ascent':13,'chars':[''.join(chr(0xe000+i) for i in range(len(icons)))]},
        {'type':'bitmap','file':'skywars2:font/seasonal_quality.png','height':22,'ascent':16,'chars':[''.join(chr(0xe100+i) for i in range(5))]}]})
    for i,model in [(1,'new_year_request'),(2,'new_year_ledality')]+[(i+3,f'name_frame_{i+1:02d}') for i in range(34)]:
        texture=root/f'textures/item/{model}.png';texture.parent.mkdir(parents=True,exist_ok=True);icons[i].save(texture)
        write(root/f'models/item/{model}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'skywars2:item/{model}'}})
        write(root/f'items/{model}.json',{'model':{'type':'minecraft:model','model':f'skywars2:item/{model}'}})
    ru={'skywars2.new_year.ledality.name':'Ледалити','skywars2.new_year.quality':'Качество: %s','skywars2.name_frame.category':'Именная Рамка',
        'skywars2.name_frame.remove':'Убрать рамку','skywars2.upgrader.result_pages':'Результаты улучшения'}
    en={'skywars2.new_year.ledality.name':'Ledality','skywars2.new_year.quality':'Quality: %s','skywars2.name_frame.category':'Name Frame',
        'skywars2.name_frame.remove':'Remove frame','skywars2.upgrader.result_pages':'Upgrade results'}
    for i,(r,e) in enumerate(zip(RU_NAMES,EN_NAMES),1):ru[f'skywars2.name_frame.{i:02d}.name']=r;en[f'skywars2.name_frame.{i:02d}.name']=e
    for locale,values in [('ru_ru',ru),('en_us',en)]:
        write(OVERLAY/f'assets/minecraft/lang/{locale}.json',values)
        merge_language(pack/f'assets/minecraft/lang/{locale}.json',values)
        merge_language(ROOT/f'src/main/resources/assets/skywars2/lang/{locale}.json',values)
    native=Path('C:/Users/daeris/.gradle/caches/fabric-loom/26.3/minecraft-client.jar')
    with zipfile.ZipFile(native) as jar:
        provider=next(p for p in json.loads(jar.read('assets/minecraft/font/include/default.json'))['providers'] if p.get('file')=='minecraft:font/ascii.png')
        raw=jar.read('assets/minecraft/textures/font/ascii.png')
    override=pack/'assets/minecraft/textures/font/ascii.png'
    if override.exists():raw=override.read_bytes()
    image=Image.open(io.BytesIO(raw)).convert('RGBA');cw=image.width//len(provider['chars'][0]);ch=image.height//len(provider['chars'])
    widths={}
    for y,row in enumerate(provider['chars']):
        for x,char in enumerate(row):
            bounds=image.crop((x*cw,y*ch,(x+1)*cw,(y+1)*ch)).getchannel('A').getbbox()
            widths[char]=int((bounds[2] if bounds else 0)*provider.get('height',8)/ch+.5)+1
    widths[' ']=4
    write(ROOT/'src/main/resources/skywars2/name_frame_metrics.json',{'widths':widths,'leftAdvance':17,'middleAdvance':2,'rightAdvance':17,'padding':9})


def main():
    ap=argparse.ArgumentParser();ap.add_argument('--pack',type=Path,required=True);ap.add_argument('--report',type=Path,required=True);a=ap.parse_args()
    protected_before=protected(a.pack);pngs={p.relative_to(a.pack).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in a.pack.rglob('*.png')}
    build(a.pack)
    for p in (OVERLAY/'assets').rglob('*'):
        if not p.is_file() or '/lang/' in p.as_posix():continue
        target=a.pack/p.relative_to(OVERLAY)
        if target.exists() and target.read_bytes()!=p.read_bytes():raise RuntimeError('Preserve authored addition: '+str(target))
        target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(p.read_bytes())
    after=protected(a.pack);assert all(after.get(p)==v for p,v in protected_before.items())
    assert all(hashlib.sha256((a.pack/p).read_bytes()).hexdigest()==v for p,v in pngs.items())
    write(a.report,{'preservedFontsAndShaders':len(protected_before),'preservedExistingPngs':len(pngs),'frames':34,'qualityCounts':{'10':16,'100':10,'200':5,'500':3},'nativeMetrics':True})
    print('34original frames and37seasonal icons added; all previous font/shader/PNG bytes preserved')

if __name__=='__main__':main()
