"""Render exact native-suite dialog exports with an owned vanilla desktop2 client."""
from pathlib import Path
import argparse
import json
import os
import shutil
import subprocess
import time

import santofact_client_fixture as seed
import chess_astra_client_fixture as capture
from check_santofacts_native import low_priority
from client_desktop import launch_on_second_desktop

ROOT=Path(__file__).resolve().parents[1]
OUT=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/new-drop-gui-client-2026-12-26'
EVIDENCE=ROOT/'build/verification/new-drop-gui-2026-12-26'
SCENES=('idle','selected','ready','last','spinning','spinning-mid')


def prepare():
    seed.OUT=OUT;seed.EVIDENCE=EVIDENCE
    if OUT.exists():
        from check_santofacts_native import digest_tree
        assert json.loads((EVIDENCE/'client-world-restored.json').read_text())['restored']
        assert digest_tree(OUT/'saves/Santofacts')==digest_tree(OUT/'world-before-client')
    else:seed.prepare()
    overlay=ROOT/'resourcepack_template/updates/new_drop_gui_2026_12_26'
    shutil.copytree(overlay/'assets/skywars2',OUT/'resourcepacks/santofacts/assets/skywars2',dirs_exist_ok=True)
    from build_santofact_assets import merge_language
    from build_new_drop_gui import RU,EN
    from build_new_drop_roulette import RU as ROULETTE_RU,EN as ROULETTE_EN
    for lang,values in (('ru_ru',RU),('en_us',EN)):
        merge_language(OUT/f'resourcepacks/santofacts/assets/minecraft/lang/{lang}.json',values)
    for lang,values in (('ru_ru',ROULETTE_RU),('en_us',ROULETTE_EN)):
        merge_language(OUT/f'resourcepacks/santofacts/assets/minecraft/lang/{lang}.json',values)
    for world in (OUT/'saves/Santofacts',OUT/'world-before-client'):
        functions=world/'datapacks/santofacts/data/fixture/function'
        seed.write(functions/'setup.mcfunction','\n'.join([
            'kill @e[type=minecraft:item_display]','kill @e[type=minecraft:text_display]',
            'gamemode spectator @a','time set noon','tp @a 0 3 8 180 0',
            'scoreboard objectives add gui_clock dummy','scoreboard players set #clock gui_clock -100',
            'tag @a add gui_ready','say NEW_DROP_GUI_READY'])+'\n')
        seed.write(functions/'tick.mcfunction','execute if entity @a[tag=!gui_ready] run function fixture:setup\n'
                   'scoreboard players add #clock gui_clock 1\nfunction fixture:frames\n')
        commands=[]
        for index,name in enumerate(SCENES):
            scene=json.loads((EVIDENCE/f'gui-{name}.json').read_text(encoding='utf-8'))
            commands.append(f'execute if score #clock gui_clock matches {index*160} run dialog show @a '+json.dumps(scene,separators=(',',':'),ensure_ascii=True))
            commands.append(f'execute if score #clock gui_clock matches {index*160+40} run say NEW_DROP_GUI_CAPTURE_{name}')
        seed.write(functions/'frames.mcfunction','\n'.join(commands)+'\n')
    options=OUT/'options.txt'
    text=options.read_text(encoding='utf-8').replace('lang:en_us','lang:ru_ru')
    # 480x270 GUI space, matching 1920x1080 at scale4 on the user's screenshot.
    text=text.replace('overrideWidth:1280','overrideWidth:1440').replace('overrideHeight:720','overrideHeight:810')
    text='\n'.join(line for line in text.splitlines() if not line.startswith('guiScale:'))+'\n'
    seed.write(options,text+'guiScale:3\n')
    print('Prepared exact native dialog exports; no JVM launched',flush=True)


def run(heap_mb=896):
    from check_santofacts_native import digest_tree
    args=json.loads((seed.SEED/'java-args.json').read_text(encoding='utf-8'))
    args=[f'-Xmx{heap_mb}m' if s.startswith('-Xmx') else '-Xms64m' if s.startswith('-Xms') else s for s in args]
    assert not any('accessToken' in arg for arg in args)
    args+=['net.minecraft.client.main.Main','--username','NewDropFixture','--uuid','36dfc366a68e4b40a8dd8a4c938647ef',
        '--accessToken','0','--version','26.3','--gameDir',str(OUT),'--assetsDir',str(Path(os.environ['APPDATA'])/'FreesmLauncher/assets'),
        '--assetIndex','34','--width','1440','--height','810','--quickPlaySingleplayer','Santofacts']
    world=OUT/'saves/Santofacts';snapshot=OUT/'world-before-client';before=digest_tree(snapshot)
    process=None;capture.OUT=OUT
    try:
        with (OUT/'client-console.log').open('w',encoding='utf-8') as log:
            process=launch_on_second_desktop([str(ROOT.parent/'runtime/jdk-25/bin/java.exe'),*args],cwd=OUT,
                stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,creationflags=subprocess.BELOW_NORMAL_PRIORITY_CLASS)
            seed.write(OUT/'client-pid.txt',str(process.pid))
            seed.write(EVIDENCE/'client-desktop.json',json.dumps(process.desktop_placement,indent=2))
            for name in SCENES:
                deadline=time.monotonic()+240
                while time.monotonic()<deadline:
                    text=(OUT/'client-console.log').read_text(encoding='utf-8',errors='replace')
                    if f'NEW_DROP_GUI_CAPTURE_{name}' in text:break
                    if process.poll() is not None:raise RuntimeError('Client exited before capture')
                    time.sleep(.2)
                else:raise TimeoutError('No native GUI frame; inspect client-console.log')
                capture.capture(process.desktop_placement['hwnd'])
                shutil.copyfile(OUT/'literal-minecraft-window.png',EVIDENCE/f'gui-{name}.png')
                print('Captured:',name,flush=True)
            capture.close_client();process.wait(timeout=45);assert process.returncode==0
        text=(OUT/'client-console.log').read_text(encoding='utf-8',errors='replace')
        errors=[line for line in text.splitlines() if ('new_drop' in line.lower() or 'bitmap' in line.lower())
                and any(word in line.lower() for word in ('error','failed','unable','missing'))]
        assert not errors,errors
        seed.write(EVIDENCE/'client-results.json',json.dumps({'exitCode':0,'resourceErrors':errors,
            'scenes':list(SCENES),'source':'Exact server-native codec exports; selection click/authentication tested by native suite.',
            'limits':'No operating-system input injected; hover contents and hit targets verified natively, not by pointer movement.'},indent=2))
    finally:
        if process is not None and process.poll() is None:
            capture.close_client()
            try:process.wait(timeout=30)
            except subprocess.TimeoutExpired:process.terminate();process.wait(timeout=15)
        world.resolve().relative_to(OUT.resolve())
        if world.exists():shutil.rmtree(world)
        shutil.copytree(snapshot,world);assert digest_tree(world)==before
        seed.write(EVIDENCE/'client-world-restored.json',json.dumps({'restored':True,'files':len(before)}))


if __name__=='__main__':
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('mode',choices=['prepare','client'])
    ap.add_argument('--heap-mb',type=int,default=896)
    args=ap.parse_args();low_priority();EVIDENCE.mkdir(parents=True,exist_ok=True)
    prepare() if args.mode=='prepare' else run(args.heap_mb)
