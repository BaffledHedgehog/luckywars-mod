"""Build the native dialog roulette from pixel geometry; no shaders or font edits."""
from pathlib import Path
import argparse
import json
import math
import shutil
import struct
import zlib

from build_santofact_assets import merge_language, protected, write

ROOT=Path(__file__).resolve().parents[1]
OVERLAY=ROOT/'resourcepack_template/updates/new_drop_roulette_2026_12_25'
SIZE=64
COLS=16
ROWS=23
RU={'skywars2.upgrader.spinning':'Рулетка крутится…',
    'skywars2.upgrader.roulette_chance':'Золотой сектор — успех: %s%%'}
EN={'skywars2.upgrader.spinning':'Spinning…',
    'skywars2.upgrader.roulette_chance':'Gold zone — success: %s%%'}


def png(path,width,height,pixels):
    def chunk(kind,data):
        return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
    raw=b''.join(b'\0'+pixels[y*width*4:(y+1)*width*4] for y in range(height))
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',width,height,8,6,0,0,0))
                     +chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b''))


def rgba(color):return bytes((*color,255))


def radius_angle(x,y):
    dx=x-31.5;dy=y-31.5
    return math.hypot(dx,dy),math.degrees(math.atan2(dx,-dy))%360


# Restrict the bly44 dithering to the transition on the outer rim.
OUTLINE = rgba((33,22,46))
DIAL = rgba((30,41,71))
TRACK = rgba((55,82,102))
RIM = rgba((67,148,176))
CYAN = rgba((94,193,199))
GLINT = rgba((165,235,252))
ENERGY = rgba((255,216,64))


def base(x,y):
    r,_=radius_angle(x,y)
    if r>30:return bytes(4)
    if r>=28:
        light=(31.5-x)*.6+(31.5-y)*.8
        if light>26:return GLINT
        if light>6 or (light>-1 and (x+y)&1):return CYAN
        return RIM
    if r>=26:return OUTLINE
    if r>=19:return TRACK
    if r>=17:return OUTLINE
    if r>5:return DIAL
    if r>3:return RIM
    return GLINT if x+y<62 else CYAN


def arc(degrees,x,y):
    r,a=radius_angle(x,y)
    # Preserve one covered raster column even for a sub-pixel gold sector.
    covered=a<degrees or degrees>0 and x==32 and y<32
    return ENERGY if 19<=r<26 and covered else bytes(4)


def pointer(degrees,x,y):
    angle=math.radians(degrees)
    dx=x-31.5;dy=y-31.5
    along=dx*math.sin(angle)-dy*math.cos(angle)
    across=abs(dx*math.cos(angle)+dy*math.sin(angle))
    if 5<=along<=22 and across<1:return rgba((255,244,218))
    if 22<=along<=31 and across<=(31-along)*.52:
        return rgba((255,244,218) if across<.85 else (238,97,102))
    return bytes(4)


def layer(name,uv,depth):
    # One flat quad, rather than hundreds of extruded generated-item pixel edges.
    return {'ambientocclusion':False,'gui_light':'front',
            'textures':{'layer':'skywars2:item/new_drop_roulette/'+name},
            # ItemDisplayWidget only reserves width/height; it still draws at 16px
            # from the top-left. The model supplies the 80px scale and center offset.
            'display':{'gui':{'scale':[4,4,1],'translation':[32,-32,0]}},
            'elements':[{'from':[-2,-2,depth],'to':[18,18,depth],'shade':False,
                         'faces':{'south':{'uv':uv,'texture':'#layer'}}}]}


def atlas(name,count,paint,depth):
    width=SIZE*COLS;height=SIZE*ROWS;pixels=bytearray(width*height*4)
    for frame in range(count):
        col=frame%COLS;row=frame//COLS
        for y in range(SIZE):
            offset=((row*SIZE+y)*width+col*SIZE)*4
            pixels[offset:offset+SIZE*4]=b''.join(paint(frame,x,y) for x in range(SIZE))
        # UV coordinates are fractions of the entire atlas, in Minecraft's 0..16 space.
        uv=[col*16/COLS,row*16/ROWS,(col+1)*16/COLS,(row+1)*16/ROWS]
        dest=OVERLAY/f'assets/skywars2/models/item/new_drop_roulette/{name}_{frame}.json'
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_text(json.dumps(layer(name,uv,depth),separators=(',',':'))+'\n',encoding='utf-8')
    png(OVERLAY/f'assets/skywars2/textures/item/new_drop_roulette/{name}.png',width,height,pixels)


def model(name):return {'type':'minecraft:model','model':'skywars2:item/new_drop_roulette/'+name}


def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--pack',type=Path);ap.add_argument('--server-languages',action='store_true')
    args=ap.parse_args()
    png(OVERLAY/'assets/skywars2/textures/item/new_drop_roulette/base.png',SIZE,SIZE,
        b''.join(base(x,y) for y in range(SIZE) for x in range(SIZE)))
    write(OVERLAY/'assets/skywars2/models/item/new_drop_roulette/base.json',layer('base',[0,0,16,16],8))
    atlas('arc',361,arc,8.01);atlas('pointer',360,pointer,8.02)
    def dispatch(name,index,count):
        return {'type':'minecraft:range_dispatch','property':'minecraft:custom_model_data','index':index,
                'fallback':model(name+'_0'),
                'entries':[{'threshold':i,'model':model(name+'_'+str(i))} for i in range(count)]}
    write(OVERLAY/'assets/skywars2/items/new_drop_roulette.json',{'oversized_in_gui':True,'model':{'type':'minecraft:composite',
        'models':[model('base'),dispatch('arc',0,361),dispatch('pointer',1,360)]}})
    for lang,values in (('ru_ru',RU),('en_us',EN)):
        write(OVERLAY/f'assets/minecraft/lang/{lang}.json',values)
        if args.server_languages:merge_language(ROOT/f'src/main/resources/assets/skywars2/lang/{lang}.json',values)
    if args.pack:
        pack=args.pack.resolve();assert (pack/'pack.mcmeta').is_file();before=protected(pack)
        for src in (OVERLAY/'assets/skywars2').rglob('*'):
            if not src.is_file():continue
            dest=pack/src.relative_to(OVERLAY)
            if dest.exists() and dest.read_bytes()!=src.read_bytes():
                raise RuntimeError('Preserving differing authored roulette asset: '+str(dest))
            dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dest)
        for lang,values in (('ru_ru',RU),('en_us',EN)):
            merge_language(pack/f'assets/minecraft/lang/{lang}.json',values)
        assert protected(pack)==before
        write(OVERLAY/'pack.mcmeta',{'pack':json.loads((pack/'pack.mcmeta').read_text(encoding='utf-8-sig'))['pack']})
        print('Manual pack merged; protected fonts/shaders unchanged:',len(before))
    print('Roulette: three PNG textures, flat native models, degree-based sector and pointer')


if __name__=='__main__':main()
