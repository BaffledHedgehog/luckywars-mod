"""Private vanilla 26.3 wall visibility check. Uses a new disposable fixture.
'prepare' builds MC functions only. 'client' needs an exclusive JVM slot.
Snapshots are static copies of the Java wall geometry, not a match simulation.
"""
from pathlib import Path
import math
import os
import re
import sys
import time
import shutil
import uuid
from PIL import Image
import chess_astra_client_fixture as client
from build_chess_astra import sha, save, ROOT, OUT as ADDON

OUT = client.OUT.with_name('chess-astra-clock-bright-client-2026-12-22')
client.OUT = OUT
RESULT = ROOT/'build/verification/chess-astra-clock-2026-12-22'
CHESS = ROOT/'src/main/java/me/skywars2/game/world/chess'
FACE = CHESS/'ChessClockFace.java'
SOURCE = FACE.read_text(encoding='utf8')
DIGITS = re.findall(r'"([01]{15})"',SOURCE)
assert len(DIGITS)==10
for pattern in ('2+col:18-col','9-row','0:21','col=-1;col<=17','row=-1;row<=5'):
    assert pattern in SOURCE.replace(' ',''),pattern

# side of panel, wall time, player foot Y, distance from wall surface, pitch
VIEWS = [
    ('black',600,1,12.5,0),
    ('white',599,1,12.5,0),
    ('black',600,1,19.5,15),
    ('white',600,5,16,0),
    ('black',599,5,16,0),
]
EXTRA = ('board','white-lineup','black-lineup')
SECONDS = 6


def pixels(side,seconds):
    digits = [seconds//600,seconds//60%10,seconds%60//10,seconds%10]
    # The bitmap is constructed left-to-right as seen from the room.
    for row in range(-1,6):
        for col in range(-1,18):
            filled = col==8 and row in (1,3)
            for x,digit in zip((0,4,10,14),digits):
                if x<=col<x+3 and 0<=row<5:
                    filled = DIGITS[digit][row*3+col-x]=='1'
            white = side=='white'
            x,y,z = (2+col if white else 18-col),9-row,(0 if white else 21)
            yield (x,y,z),('white' if white!=filled else 'black'),col,row


def panel(side,seconds):
    cells = list(pixels(side,seconds))
    assert len({pos for pos,*_ in cells})==19*7
    return [f'setblock {x} {y} {z} minecraft:{color}_concrete'
            for (x,y,z),color,_,_ in cells]


def scene():
    fn = OUT/'saves/ChessMesh/datapacks/chess_fixture/data/fixture/function'
    fn.mkdir(parents=True,exist_ok=True)
    pack = fn.parents[2]
    # A vanilla Overworld fixture lacks the mod dimension's ambient_light=1.
    # Illuminate empty air uniformly to compare panel and piece readability.
    room=ROOT/'src/main/resources/data/skywars2/dimension_type/chessroom.json'
    save(pack/'pack.mcmeta',{'pack':{'description':'Clock wall camera','min_format':121,'max_format':121}})
    save(pack/'data/minecraft/tags/function/tick.json',{'values':['fixture:tick']})
    tag = 'wall_'+uuid.uuid4().hex
    (fn/'tick.mcfunction').write_text(f'execute if entity @a[tag=!{tag}] run function fixture:setup\n')
    commands = [
        'gamemode spectator @a','time set noon','weather clear',
        'kill @e[type=minecraft:item_display]',
        'fill 0 0 0 21 14 21 minecraft:gray_terracotta hollow',
        'fill 0 15 0 21 15 21 minecraft:glowstone',
        'fill 1 1 1 20 14 20 minecraft:light[level=15] replace minecraft:air',
        'fill 1 0 1 20 0 20 minecraft:light_gray_terracotta',
    ]
    for row in range(8):
        for col in range(8):
            x,z = 3+col*2,3+row*2
            color = 'black' if (row+col)%2==0 else 'white'
            commands.append(f'fill {x} 0 {z} {x+1} 0 {z+1} minecraft:{color}_terracotta')
    order = ['rook','knight','bishop','queen','king','bishop','knight','rook']
    army = ['kill @e[type=minecraft:item_display]']
    for side,back,pawns in [('white',4,6),('black',18,16)]:
        for i,piece in enumerate(order):
            army.append(client.display(4+i*2,back,piece,side))
            army.append(client.display(4+i*2,pawns,'pawn',side))
    commands += army
    commands += ['tag @a add '+tag,'function fixture:view0']
    (fn/'setup.mcfunction').write_text('\n'.join(commands)+'\n')
    for index,(side,seconds,y,dist,pitch) in enumerate(VIEWS):
        yaw,z = (180,1+dist) if side=='white' else (0,21-dist)
        commands = army.copy() if index==0 else []
        commands += panel('white',seconds if side=='white' else 600)
        commands += panel('black',seconds if side=='black' else 600)
        commands += [f'tp @a 11.0 {y} {z:.2f} {yaw} {pitch}',
                     f'schedule function fixture:view{index+1} {SECONDS}s']
        (fn/f'view{index}.mcfunction').write_text('\n'.join(commands)+'\n')
    for i,name in enumerate(EXTRA,start=len(VIEWS)):
        commands = panel('white',600)+panel('black',600)
        if name=='board':
            commands += ['tp @a 11.0 12.6 1.7 0 52']
        else:
            side = name.split('-')[0]
            z,cam,yaw = (7,12.55,180) if side=='white' else (15,9.45,0)
            commands.append('kill @e[type=minecraft:item_display]')
            for j,piece in enumerate(('pawn','rook','knight','bishop','queen','king')):
                x = 6+2*j if side=='white' else 16-2*j
                commands.append(client.display(x,z,piece,side))
            commands += [f'tp @a 11.0 1.9 {cam} {yaw} 13']
        commands.append(f'schedule function fixture:view{(i+1)%(len(VIEWS)+len(EXTRA))} {SECONDS}s')
        (fn/f'view{i}.mcfunction').write_text('\n'.join(commands)+'\n')
    options = OUT/'options.txt'
    options.write_text(options.read_text().replace('fov:-0.55','fov:0.0'))
    save(RESULT/'layout.json',dict(source=sha(FACE),digits=DIGITS,views=VIEWS,
        room_type=sha(room),lighting='level 15 light in empty space, vanilla Overworld',commands={p.name:sha(p) for p in fn.glob('*.mcfunction')},cells_per_wall=133))


def check(image,view):
    # Read the center of each projected block in the native 1280x720 client.
    side,seconds,y,depth,pitch = view
    width,height = image.size
    cx,cy = (width-1280)//2+644,height-360
    # PrintWindow includes the right/bottom frame on some desktop themes.
    if width==1280 and height==720:
        cx,cy = 640,360
    # Spectator flight multiplies vanilla FOV by 1.1 at rest.
    scale = 360/math.tan(math.radians(70*1.1/2))
    p = math.radians(pitch)
    levels = {'white':[],'black':[]}
    for _,color,col,row in pixels(side,seconds):
        dx = col-8.5 if side=='white' else col-7.5
        dy = 9.5-row-y-1.62
        distance = depth*math.cos(p)-dy*math.sin(p)
        sx = round(cx+scale*dx/distance)
        sy = round(cy-scale*(dy*math.cos(p)+depth*math.sin(p))/distance)
        if cy-360<=sy<cy+360 and cx-640<=sx<cx+640:
            levels[color].append(sum(image.getpixel((sx,sy))[:3])//3)
    dark,light = max(levels['black']),min(levels['white'])
    tolerance = 0 if pitch==0 else 16
    low = sorted(levels['black'])[-1-tolerance]
    high = sorted(levels['white'])[tolerance]
    mid = (low+high)//2
    misses = sum(v>=mid for v in levels['black'])+sum(v<mid for v in levels['white'])
    return dict(count=sum(map(len,levels.values())),brightest_black=dark,darkest_white=light,
                contrast=light-dark,trimmed=high-low,mismatches=misses)


def watch():
    found = {}
    try:
        deadline = time.time()+135
        while time.time()<deadline:
            if 'logged in with entity id' in (OUT/'client-console.log').read_text(errors='replace'):
                break
            time.sleep(.5)
        else:
            raise TimeoutError('Client did not join')
        start=time.time()
        time.sleep(8)
        deadline = time.time()+90
        while time.time()<deadline and len(found)<len(VIEWS)+len(EXTRA):
            elapsed = time.time()-start
            current = int(elapsed//SECONDS) % (len(VIEWS)+len(EXTRA))
            client.capture()
            path = OUT/'literal-minecraft-window.png'
            shutil.copyfile(path,OUT/f'observation-{elapsed:06.2f}.png')
            with Image.open(path) as image:
                if (current>=len(VIEWS) and current not in found and
                    2.0<elapsed%SECONDS<5.4 and path.stat().st_size>100000):
                    label=EXTRA[current-len(VIEWS)]
                    dst=RESULT/f'literal-astra-{label}.png'
                    shutil.copyfile(path,dst)
                    found[current]=dict(name=dst.name,sha256=sha(dst),elapsed=elapsed)
                    print(found[current],flush=True)
                for index,view in enumerate(VIEWS):
                    if index in found:
                        continue
                    sample = check(image,view)
                    if sample['trimmed']<25:
                        continue
                    if view[-1]!=0 and sample['mismatches']>32:
                        continue
                    side,secs,y,dist,pitch = view
                    dst = RESULT/f'{side}-{secs//60:02d}-{secs%60:02d}-pitch{pitch}.png'
                    shutil.copyfile(path,dst)
                    found[index] = dict(view=view,name=dst.name,sha256=sha(dst),**sample)
                    print(found[index],flush=True)
            time.sleep(1.75)
    finally:
        save(RESULT/'captures.json',found)
        client.close_client()


if __name__=='__main__':
    client.lower()
    client.scene = scene
    client.watch = watch
    if sys.argv[1]=='prepare':
        client.prepare()
    elif sys.argv[1]=='client':
        for src in (ADDON/'assets').rglob('*'):
            if src.is_file():
                assert sha(src)==sha(OUT/'resourcepacks/chess_fixture'/src.relative_to(ADDON))
        os.environ['CHESS_AUTO_CAPTURE']='1'
        client.run('client')
    elif sys.argv[1]=='capture':
        client.capture()
    else:
        raise ValueError('prepare/client/capture expected')

