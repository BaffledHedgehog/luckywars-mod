"""Original vanilla item models. Coordinates in sixteenths, origin at the foot.
Each component is a closed box. Slight overlap at the joints avoids Z fighting.
Run with Python and Pillow. Never writes the installed resource pack.
"""
from pathlib import Path
import hashlib
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'resourcepack_template/updates/chess_astra_2026_12_22'
PACK = Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8')
TOP = dict(pawn=18.375, rook=20.625, knight=24.375, bishop=24.375, queen=28.125, king=32)
FACES = ('north','south','east','west','up','down')


def save(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, separators=(',', ':')) + '\n', encoding='utf8')


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def design(piece):
    boxes = []
    def block(tag, width, lo, hi, depth=None, x=0, z=0, tilt=None):
        d = depth or width
        box = {'from':[8+x-width/2,lo,8+z-d/2], 'to':[8+x+width/2,hi,8+z+d/2]}
        if tilt:
            axis, angle, y, pivot_z = tilt
            box['rotation'] = {'origin':[8,y,8+pivot_z],axis:angle}
        boxes.append((tag,box))

    top = TOP[piece]
    base = 13 if piece == 'pawn' else 16
    block('plinth', base, 0, 3.125)
    block('step', base-3, 3, 5)
    if piece == 'pawn':
        block('stem', 5, 4.875, 10)
        block('collar', 9, 9.5, 11.5)
        block('pearl', 7, 11.375, top)
    elif piece == 'rook':
        block('tower', 10, 4.875, 14)
        block('battlement', 14, 13.875, 17)
        for x in (-5,5):
            for z in (-5,5):
                block('stone', 4, 16.875, top, 4, x, z)
    elif piece == 'bishop':
        block('stem', 6, 4.875, 13.5)
        block('collar', 11, 12, 14.5)
        block('mitre', 8, 14, 22, 7, tilt=('z',45,18,0))
        block('finial', 3, 22, top)
    elif piece == 'knight':
        back = ('x', -16, 5, 0)
        head = ('x', 18, 18, 0)
        block('neck', 8, 4.25, 18, 7, z=.75, tilt=back)
        block('mane', 5, 5, 19.5, 3, z=-3.5, tilt=back)
        block('horse', 8.5, 14, 21, 10, z=-.5, tilt=head)
        block('muzzle', 7, 14.375, 20.25, 6, z=6, tilt=head)
        for x in (-2.75,2.75):
            block('ear', 2, 20, top, 2.5, x, -1.75)
    elif piece == 'queen':
        block('stem', 6, 4.875, 17)
        block('collar', 11, 15, 17.5)
        block('crown', 10, 17.375, 22)
        for sign in (-1,1):
            block('spike', 3, 20.75, 26, 3, x=sign*3.5, tilt=('z',-sign*20,21,0))
            block('spike', 3, 20.75, 26, 3, z=sign*3.5, tilt=('x',sign*20,21,0))
        block('jewel', 4, 21.875, top)
    elif piece == 'king':
        block('stem', 7, 4.875, 18)
        block('collar', 12, 16.25, 19)
        block('mantle', 10, 18.875, 23)
        block('cross', 3, 22.875, top, 3)
        block('arm', 9, 25.875, 28.875, 3.25)
    else:
        raise ValueError(piece)
    return boxes


def ramp(hexes):
    shades = tuple('#'+value for value in hexes.split())
    assert len(shades)==len(set(shades))==6
    return shades


# Shared material ramps. All six pieces on a side draw from this same table,
# including highlights, the eye, outlines and otherwise unused atlas padding.
GOLD = ramp('874224 b95f29 da8734 f5b742 ffdf71 fff6b0')
PALETTES = {
    'white': {
        'ivory': ramp('a77d68 c79f7e e5c595 f8dfb2 fff2ce fffff1'),
        'gold': GOLD,
        'jade': ramp('135766 128085 1fb7ac 41e4d1 a0ffe3 f4ffff'),
        'walnut': ramp('120f20 352443 5a3854 7c4c57 976065 b47c6d'),
    },
    'black': {
        'obsidian': ramp('0e0e1e 252439 36364f 4a4b69 666c90 979ec2'),
        'gold': GOLD,
        'ruby': ramp('841539 b92046 ed354d ff6161 ffaf7e fff5ce'),
    },
}


def tile(team, tag, face, w, h):
    """Paint one texel per model unit. Edges, bevels and inlays are pixel art."""
    pal = PALETTES[team]
    body = pal['ivory' if team=='white' else 'obsidian']
    gold = pal['gold']
    gem = pal['jade' if team=='white' else 'ruby']
    # The black knight uses the same obsidian as the body, one step darker.
    ink = pal['walnut'] if team=='white' else (body[0],)+body[:5]
    metal = tag in ('collar','spike','cross','arm','finial')
    colors = gold if metal else gem if tag == 'jewel' else ink if tag == 'mane' else body
    up, down = face == 'up', face == 'down'
    image = Image.new('RGB',(w,h),colors[3])
    draw = ImageDraw.Draw(image)
    def line(x,y,r,b,c):
        draw.line((x,y,r,b),fill=c)
    def point(x,y,c):
        draw.point((x,y),fill=c)
    def band(y,c):
        line(0,y,w-1,y,c)
    def stone(c):
        if min(w,h) >= 5:
            band(h-2,c[2])
            line(w-2,2,w-2,h-2,c[2])
            line(1,1,1,min(h-2,3),c[4])
            line(2,1,min(w//2,4),1,c[4])
        band(h-1,c[1])
        line(w-1,0,w-1,h-2,c[2])
        line(0,0,0,h-2,c[4])
        band(0,c[4])
        point(0,0,c[5])
        point(w-1,h-1,c[0])
    def diamond(x,y):
        for i in range(-2,3):
            r = 2-abs(i)
            line(x-r,y+i,x+r,y+i,gold[0] if i>=0 else gold[4])
        line(x-1,y,x+1,y,gem[2])
        point(x,y+1,gem[0])
        point(x,y-1,gem[4])
        point(x,y,gem[3])
    stone(colors)
    if down:
        band(0,colors[1])
    elif up:
        if tag in ('step','plinth','collar','battlement','crown'):
            draw.rectangle((1,1,w-2,h-2),outline=colors[2])
            draw.rectangle((2,2,w-3,h-3),fill=colors[0])
        if tag == 'battlement':
            draw.rectangle((4,4,w-5,h-5),fill=body[0],outline=body[1])
        if tag == 'pearl':
            line(1,2,2,1,body[5])
            point(3,1,body[5])
            point(1,3,body[4])
        if tag == 'jewel':
            point(1,1,gem[5])
        if tag == 'arm':
            band(0,gold[3])
    elif tag == 'plinth':
        band(2,body[0])
        for x in (0,1,w-2,w-1):
            point(x,1,body[2])
        for x in (2,w-3):
            point(x,0,gold[4])
            point(x,1,gold[2])
            point(x,2,gold[0])
    elif tag == 'step':
        band(1,body[2])
        point(0,1,body[3])
    elif tag in ('stem','tower','neck'):
        band(0,body[1])
        line(1,1,w-2,1,body[2])
        if h >= 8:
            line(1,3,1,h-3,body[4])
            for i in (0,1):
                line(i,h-1-i,w-1-i,h-1-i,body[1+i])
        if tag == 'tower':
            mid = w//2
            draw.rectangle((mid-1,2,mid,5),fill=ink[0])
            line(mid-2,2,mid-2,5,body[1])
            line(mid-2,6,mid+1,6,body[4])
        if tag == 'neck':
            band(4,gold[0])
            band(3,gold[3])
            if face == 'south':
                diamond(w//2,4)
    elif tag == 'collar':
        band(h-1,gold[1])
        if w>9:
            x = w//2
            line(x-1,1,x+1,1,gem[1])
            point(x,1,gem[4])
    elif tag == 'pearl':
        line(1,1,2,1,body[5])
        point(1,2,body[5])
        point(0,h-2,body[2])
        point(w-1,0,body[3])
    elif tag == 'mitre' and face in ('north','south'):
        x = w//2
        line(x-1,0,x-1,4,body[1])
        line(x,0,x,4,ink[0])
        line(x+1,0,x+1,4,body[5])
        point(x,5,body[2])
    elif tag in ('crown','mantle'):
        band(0,gold[4])
        band(1,gold[2])
        band(2,gold[0])
        diamond(w//2,2)
    elif tag == 'battlement':
        band(h-1,gold[1])
        band(h-2,gold[3])
    elif tag == 'arm' and face in ('south','north'):
        diamond(w//2,h//2)
    elif tag == 'jewel':
        line(1,1,1,3,gem[4])
        point(1,1,gem[5])
        band(h-1,gold[3])
    elif tag == 'mane':
        for y in range(1,h-1,3):
            line(0,y,w-1,y+1,ink[1])
    elif tag == 'horse':
        if face in ('east','west'):
            draw.rectangle((2,2,3,3),fill=ink[0])
            point(2,2,gold[5])
            point(3,3,gem[2])
            line(5,0,5,h-1,gold[0])
            line(6,0,6,h-1,gold[3])
            point(5,4,gold[5])
            line(8,0,9,1,ink[1])
        elif face=='north':
            draw.rectangle((2,0,w-3,h-1),fill=ink[2])
        elif face=='south':
            line(2,0,w-3,0,gold[3])
            point(w//2,1,gem[3])
    elif tag == 'muzzle':
        if face=='south':
            for x in (1,w-2):
                line(x,2,x,3,ink[0])
            band(h-1,body[0])
        elif face in ('west','east'):
            line(3,0,3,h-1,gold[3])
            line(4,0,4,h-1,gold[0])
            line(0,4,2,4,body[0])
    elif tag == 'ear' and face=='south':
        line(0,1,0,h-1,ink[3])
    if face == 'west' and tag in ('horse','muzzle'):
        image = image.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    return image


def export(key, boxes):
    team = key.split('_')[0]
    atlas = Image.new('RGB',(128,128),PALETTES[team]['walnut' if team=='white' else 'obsidian'][0])
    texture = 'skywars2:item/chess_astra/' + key
    elements = []
    u,v,row = 1,1,0
    tiles = {}
    for tag,box in boxes:
        dx,dy,dz = [round(b-a) for a,b in zip(box['from'],box['to'])]
        faces = {}
        for face in FACES:
            w,h = ((dx,dz) if face in ('up','down') else
                   (dz,dy) if face in ('west','east') else (dx,dy))
            t = tile(team,tag,face,w,h)
            code = (w,h,t.tobytes())
            if code not in tiles:
                if u+w>=128:
                    u,v,row = 1,v+row+2,0
                assert v+h<128
                # One-pixel gutters continue the edge colors into the padding.
                for i in (-1,1,0):
                    for j in (-1,1,0):
                        atlas.paste(t,(u+i,v+j))
                tiles[code] = [u/8,v/8,(u+w)/8,(v+h)/8]
                u += w+2
                row = max(row,h)
            faces[face] = {'texture':'#paint','uv':tiles[code]}
        elements.append({**box,'faces':faces})
    display = {'fixed':{'translation':[0,8,0]},'gui':{'rotation':[20,35,0],
               'translation':[0,-2,0],'scale':[.4,.4,.4]}}
    emit(key,texture,atlas,elements,display)


def emit(key,texture,image,elements,display):
    assets = OUT/'assets/skywars2'
    path = assets/f'textures/item/chess_astra/{key}.png'
    path.parent.mkdir(parents=True,exist_ok=True)
    image.save(path)
    save(assets/f'models/item/chess/{key}.json',{'ambientocclusion':False,
        'textures':{'paint':texture,'particle':texture},'elements':elements,'display':display})
    save(assets/f'items/chess/{key}.json',{'model':{'type':'minecraft:model',
         'model':'skywars2:item/chess/'+key}})


def arrow():
    elements = []
    for side in (-1,1):
        x = 8+side*1.78
        elements.append({'from':[x-2.6,7.56,7.875],'to':[x+2.6,8.44,8.125],
            'rotation':{'origin':[x,8,8],'z':side*42},
            'faces':{f:{'texture':'#paint','uv':[0,0,16,16]} for f in FACES}})
    emit('selection_arrow','skywars2:item/chess_astra/selection_arrow',
         Image.new('RGB',(16,16),'#ffdf23'),elements,{})


def guards():
    repair = OUT.parent/'cunny_sun_repair_2026_12_22'
    files = set()
    for path in (repair/'assets').rglob('*'):
        if path.is_file():
            rel = path.relative_to(repair)
            assert sha(path)==sha(PACK/rel),rel
            files.add(rel)
    for folder in ('assets/minecraft/shaders/core','assets/lbc/shaders/include'):
        files.update(p.relative_to(PACK) for p in (PACK/folder).rglob('*') if p.is_file())
    assets = {p.relative_to(OUT) for p in (OUT/'assets').rglob('*') if p.is_file()}
    assert len(assets)==39
    new = {p for p in assets if not (PACK/p).is_file()}
    files |= assets-new
    # Guard the original merge inputs even when re-generating after installation.
    if not (OUT/'AUTHOR_BASE_SHA256.json').exists():
        save(OUT/'AUTHOR_BASE_SHA256.json',{str(p):sha(PACK/p) for p in sorted(files)})
        save(OUT/'NEW_ASSETS.json',[str(p) for p in sorted(new)])


if __name__ == '__main__':
    for name in TOP:
        for color in ('white','black'):
            export(color+'_'+name,design(name))
    arrow()
    save(OUT/'PALETTES.json',PALETTES)
    guards()
