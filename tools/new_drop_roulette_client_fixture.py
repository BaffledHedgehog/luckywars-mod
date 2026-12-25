"""Render the roulette in a literal vanilla dialog, on the owned second desktop."""
from pathlib import Path
import argparse
import contextlib
import io
from PIL import Image
import hashlib
import json
import math
import os
import shutil
import subprocess
import time

import santofact_client_fixture as seed
import chess_astra_client_fixture as capture
from client_desktop import launch_on_second_desktop

ROOT=Path(__file__).resolve().parents[1]
OUT=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/new-drop-roulette-client-2026-12-25'
EVIDENCE=ROOT/'build/verification/new-drop-roulette-2026-12-25'


def tree(path):
    return {f.relative_to(path).as_posix():hashlib.sha256(f.read_bytes()).hexdigest()
            for f in path.rglob('*') if f.is_file()}


def dialog(angle,finished=False):
    result={'type':'minecraft:notice','title':{'translate':'skywars2.upgrader.name'},'pause':False,
        'body':[{'type':'minecraft:item','item':{'id':'minecraft:clock','components':{
            'minecraft:item_model':'skywars2:new_drop_roulette','minecraft:custom_model_data':{'floats':[144,angle]}}},
            'width':80,'height':80,'show_decorations':False,'show_tooltip':False},
            {'type':'minecraft:plain_message','contents':{'translate':'skywars2.upgrader.roulette_chance','with':['40'],'color':'gold'}},
            {'type':'minecraft:plain_message','contents':{'translate':'skywars2.upgrader.success' if finished else 'skywars2.upgrader.spinning','color':'aqua'}}],
        'action':{'label':{'translate':'skywars2.upgrader.back'}}}
    return json.dumps(result,separators=(',',':'),ensure_ascii=True)


def prepare():
    seed.OUT=OUT;seed.EVIDENCE=EVIDENCE;seed.prepare()
    overlay=ROOT/'resourcepack_template/updates/new_drop_roulette_2026_12_25'
    shutil.copytree(overlay/'assets/skywars2',OUT/'resourcepacks/santofacts/assets/skywars2')
    from build_santofact_assets import merge_language
    from build_new_drop_roulette import RU,EN
    for lang,values in (('ru_ru',RU),('en_us',EN)):
        merge_language(OUT/f'resourcepacks/santofacts/assets/minecraft/lang/{lang}.json',values)
    for world in (OUT/'saves/Santofacts',OUT/'world-before-client'):
        functions=world/'datapacks/santofacts/data/fixture/function'
        seed.write(functions/'setup.mcfunction','\n'.join([
            'kill @e[type=minecraft:item_display]','kill @e[type=minecraft:text_display]',
            'gamemode spectator @a','time set noon','tp @a 0 3 8 180 0',
            'scoreboard objectives add roulette dummy','scoreboard players set #clock roulette -100',
            'tag @a add roulette_ready','say ROULETTE_RENDER_READY'])+'\n')
        seed.write(functions/'tick.mcfunction','execute if entity @a[tag=!roulette_ready] run function fixture:setup\n'
                   'scoreboard players add #clock roulette 1\nfunction fixture:frames\n')
        commands=[]
        for phase in range(121):
            t=min(1,phase/91);angle=math.floor((1080+90)*(1-(1-t)**3)+.5)%360
            finished=phase>=100
            if phase<100 or phase==100:
                commands.append(f'execute if score #clock roulette matches {phase} run dialog show @a '+dialog(angle,finished))
            if phase in (20,60,90,120):
                commands.append(f'execute if score #clock roulette matches {phase} run say ROULETTE_CAPTURE_{phase}')
        seed.write(functions/'frames.mcfunction','\n'.join(commands)+'\n')
    print('Prepared independent native dialog scene; no JVM launched',flush=True)


def run():
    args=json.loads((seed.SEED/'java-args.json').read_text(encoding='utf-8'))
    args=['-Xmx1024m' if s.startswith('-Xmx') else '-Xms64m' if s.startswith('-Xms') else s for s in args]
    assert not any('accessToken' in arg for arg in args)
    args+=['net.minecraft.client.main.Main','--username','RouletteFixture','--uuid','36dfc366a68e4b40a8dd8a4c938647ef',
        '--accessToken','0','--version','26.3','--gameDir',str(OUT),'--assetsDir',str(Path(os.environ['APPDATA'])/'FreesmLauncher/assets'),
        '--assetIndex','34','--width','1280','--height','720','--quickPlaySingleplayer','Santofacts']
    process=None;capture.OUT=OUT;world=OUT/'saves/Santofacts';snapshot=OUT/'world-before-client';before=tree(snapshot)
    frames=[];times=[]
    try:
        with (OUT/'client-console.log').open('w',encoding='utf-8') as log:
            process=launch_on_second_desktop([str(ROOT.parent/'runtime/jdk-25/bin/java.exe'),*args],cwd=OUT,
                stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,creationflags=subprocess.BELOW_NORMAL_PRIORITY_CLASS)
            seed.write(OUT/'client-pid.txt',str(process.pid))
            seed.write(EVIDENCE/'client-desktop.json',json.dumps(process.desktop_placement,indent=2))
            for phase in (20,60,90,120):
                deadline=time.monotonic()+240
                while time.monotonic()<deadline:
                    text=(OUT/'client-console.log').read_text(encoding='utf-8',errors='replace')
                    if f'ROULETTE_CAPTURE_{phase}' in text:break
                    if process.poll() is not None:raise RuntimeError('Client exited before capture')
                    if frames and len(frames)<80 and (not times or time.monotonic()-times[-1]>=.1):
                        with contextlib.redirect_stdout(io.StringIO()):capture.capture(process.desktop_placement['hwnd'])
                        frames.append(Image.open(OUT/'literal-minecraft-window.png').convert('RGB'));times.append(time.monotonic())
                    time.sleep(.025)
                else:raise TimeoutError('No native roulette frame; inspect client-console.log')
                capture.capture(process.desktop_placement['hwnd'])
                shutil.copyfile(OUT/'literal-minecraft-window.png',EVIDENCE/f'roulette-{phase}.png')
                frames.append(Image.open(OUT/'literal-minecraft-window.png').convert('RGB'));times.append(time.monotonic())
            capture.close_client();process.wait(timeout=45);assert process.returncode==0
        durations=[max(20,round((b-a)*1000)) for a,b in zip(times,times[1:])]+[1200]
        frames[0].save(EVIDENCE/'roulette-native.gif',save_all=True,append_images=frames[1:],duration=durations,loop=0)
        print('Native roulette dialogs captured; client exited normally; frames:',len(frames),flush=True)
    finally:
        if process is not None and process.poll() is None:
            capture.close_client()
            try:process.wait(timeout=30)
            except subprocess.TimeoutExpired:process.terminate();process.wait(timeout=15)
        world.resolve().relative_to(OUT.resolve())
        if world.exists():shutil.rmtree(world)
        shutil.copytree(snapshot,world);assert tree(world)==before
        seed.write(EVIDENCE/'client-world-restored.json',json.dumps({'restored':True,'files':len(before)}))


if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('mode',choices=['prepare','client'])
    options=ap.parse_args();EVIDENCE.mkdir(parents=True,exist_ok=True)
    prepare() if options.mode=='prepare' else run()
