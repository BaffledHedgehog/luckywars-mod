"""Literal vanilla 26.3 rendering of tinted crystal sprites, New Drop and shop keys."""
from pathlib import Path
import argparse
import json
import os
import shutil
import subprocess
import time
import uuid

import chess_astra_client_fixture as capture
from client_desktop import launch_on_second_desktop

ROOT=Path(__file__).resolve().parents[1]
OUT=Path(os.environ["LOCALAPPDATA"])/"LuckyWars/verification/santofacts-client-2026-12-25"
SEED=OUT.parent/"snowball-cannon-client-2026-12-23"
EVIDENCE=ROOT/"build/verification/santofacts-2026-12-25"


def write(path,text):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(text,encoding="utf-8",newline="\n")


def prepare():
    if OUT.exists():raise RuntimeError("Preserve existing client fixture; inspect before reuse")
    OUT.mkdir(parents=True)
    shutil.copytree(SEED/"saves/ChessMesh",OUT/"saves/Santofacts")
    world=OUT/"saves/Santofacts"
    # This is a new private copy, never the seed or a user's authored world.
    datapacks=world/"datapacks"
    datapacks.resolve().relative_to(OUT.resolve())
    if datapacks.exists():shutil.rmtree(datapacks)
    pack=OUT/"resourcepacks/santofacts"
    shutil.copytree(ROOT/"resourcepack_template/updates/santofacts_2026_12_25",pack)
    tag="santofacts_"+uuid.uuid4().hex
    functions=datapacks/"santofacts/data/fixture/function"
    write(datapacks/"santofacts/pack.mcmeta",json.dumps({"pack":{"description":"Santofact native voxel preview","min_format":121,"max_format":121}}))
    write(datapacks/"santofacts/data/minecraft/tags/function/tick.json",json.dumps({"values":["fixture:tick"]}))
    write(functions/"tick.mcfunction",f"execute if entity @a[tag=!{tag}] run function fixture:setup\n")
    commands=["kill @e[type=minecraft:item_display]","kill @e[type=minecraft:text_display]",
        "fill -10 0 -4 10 0 12 minecraft:smooth_stone","fill -10 1 -3 10 7 -3 minecraft:gray_concrete",
        "time set noon","weather clear","gamemode spectator @a","effect give @a minecraft:night_vision infinite 0 true"]
    for row,color in enumerate([0x45dafa,0xf64da8]):
        for col,shape in enumerate(["rhombus","cube","sphere","rod"]):
            x=(col-1.5)*2.5;y=5.3-row*2.7
            data='{billboard:"center",brightness:{sky:15,block:15},item_display:"gui",transformation:{scale:[1.7f,1.7f,1.7f]},item:{id:"minecraft:amethyst_shard",count:1,components:{"minecraft:item_model":"lbc:santofact_'+shape+'","minecraft:custom_model_data":{colors:['+str(color)+']}}}}'
            commands.append(f"summon minecraft:item_display {x} {y} 0 "+data)
            label=json.dumps({"text":shape,"color":"white"})
            commands.append(f"summon minecraft:text_display {x} {y-.9} 0.1 "+'{billboard:"center",background:0,shadow:1b,text:'+label+'}')
    commands.append('summon minecraft:item_display 6 4 0 {billboard:"center",brightness:{sky:15,block:15},item_display:"gui",transformation:{scale:[2.5f,2.5f,2.5f]},item:{id:"minecraft:hopper",count:1,components:{"minecraft:item_model":"lbc:new_drop"}}}')
    for column,kind in enumerate(["kit","sound","cage","rare","pandora","halloween","santa"]):
        x=(column-3)*2.2
        commands.append(f'summon minecraft:item_display {x} 1.8 2 '+
            '{billboard:"center",brightness:{sky:15,block:15},item_display:"gui",transformation:{scale:[1.4f,1.4f,1.4f]},item:{id:"minecraft:tripwire_hook",count:1,components:{"minecraft:item_model":"lbc:case_key_'+kind+'"}}}')
        label=json.dumps({"text":kind,"color":"white"})
        commands.append(f'summon minecraft:text_display {x} 0.65 2.1 '+
            '{billboard:"center",background:0,shadow:1b,text:'+label+'}')
    commands.extend(['tp @a 1 2.8 13 180 -3',f'tag @a add {tag}','say SANTOFACTS_RENDER_READY'])
    write(functions/"setup.mcfunction","\n".join(commands)+"\n")
    write(OUT/"options.txt",'resourcePacks:["vanilla","file/santofacts"]\nmaxFps:20\nrenderDistance:3\nsimulationDistance:5\npauseOnLostFocus:false\nfullscreen:false\noverrideWidth:1280\noverrideHeight:720\nhideGui:true\ntutorialStep:none\nsoundCategory_master:0.0\nlang:en_us\n')
    shutil.copytree(world,OUT/"world-before-client")
    print("Prepared private vanilla scene; no JVM launched",flush=True)


def run(heap_mb=1024):
    args=json.loads((SEED/"java-args.json").read_text(encoding="utf-8"))
    args=[f"-Xmx{heap_mb}m" if s.startswith("-Xmx") else "-Xms64m" if s.startswith("-Xms") else s for s in args]
    assets=Path(os.environ["APPDATA"])/"FreesmLauncher/assets"
    # Only the captured native classpath/JVM settings are reused, no login data.
    assert not any("accessToken" in arg for arg in args)
    args += ["net.minecraft.client.main.Main","--username","SantofactFixture","--uuid","36dfc366a68e4b40a8dd8a4c938647ef",
        "--accessToken","0","--version","26.3","--gameDir",str(OUT),"--assetsDir",str(assets),"--assetIndex","34",
        "--width","1280","--height","720","--quickPlaySingleplayer","Santofacts"]
    java=ROOT.parent/"runtime/jdk-25/bin/java.exe"
    process=None
    capture.OUT=OUT
    try:
        with (OUT/"client-console.log").open("w",encoding="utf-8") as log:
            process=launch_on_second_desktop([str(java),*args],cwd=OUT,stdout=log,stderr=subprocess.STDOUT,
                stdin=subprocess.DEVNULL,creationflags=subprocess.BELOW_NORMAL_PRIORITY_CLASS)
            write(OUT/"client-pid.txt",str(process.pid))
            write(EVIDENCE/"client-desktop.json",json.dumps(process.desktop_placement,indent=2))
            deadline=time.monotonic()+240
            while time.monotonic()<deadline:
                text=(OUT/"client-console.log").read_text(encoding="utf-8",errors="replace")
                if "SANTOFACTS_RENDER_READY" in text:break
                if process.poll() is not None:raise RuntimeError("Client exited before render; inspect log")
                time.sleep(.5)
            else:raise TimeoutError("Client fixture did not finish setup")
            time.sleep(8)
            for index in range(2):
                capture.capture(process.desktop_placement["hwnd"])
                shutil.copyfile(OUT/"literal-minecraft-window.png",EVIDENCE/f"santofacts-render-{index}.png")
                time.sleep(1.3)
            capture.close_client();process.wait(timeout=45)
        assert process.returncode==0
        print("Native render captured; client exited normally",flush=True)
    finally:
        if process is not None and process.poll() is None:
            capture.close_client()
            try:process.wait(timeout=30)
            except subprocess.TimeoutExpired:process.terminate();process.wait(timeout=15)
        world=OUT/"saves/Santofacts";world.resolve().relative_to(OUT.resolve())
        if (OUT/"world-before-client").exists():
            if world.exists():shutil.rmtree(world)
            shutil.copytree(OUT/"world-before-client",world)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("mode",choices=["prepare","client"])
    parser.add_argument("--out",type=Path,default=OUT)
    parser.add_argument("--heap-mb",type=int,choices=range(384,1025),default=1024,metavar="384..1024")
    parser.add_argument("--evidence",type=Path,default=EVIDENCE)
    options=parser.parse_args()
    OUT=options.out.resolve();EVIDENCE=options.evidence.resolve();EVIDENCE.mkdir(parents=True,exist_ok=True)
    prepare() if options.mode=="prepare" else run(options.heap_mb)
