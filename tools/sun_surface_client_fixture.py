"""Private literal26.3 Sun/cloud scene. JVM modes require root coordination."""
from pathlib import Path
import importlib.util,json,os,sys,uuid,time,shutil,re
spec=importlib.util.spec_from_file_location('sun_native_helpers',Path(__file__).with_name('chess_astra_client_fixture.py'))
b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)
b.OUT=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/sun-surface-client-2026-12-22'
b.ADDON=b.ROOT/'resourcepack_template/updates/sun_surface_repair_2026_12_22'
MODE=os.environ.get('SUN_SURFACE_MODE','after')
def scene():
    tag='sun_surface_'+uuid.uuid4().hex
    dp=b.OUT/'saves/ChessMesh/datapacks/chess_fixture';fn=dp/'data/fixture/function';fn.mkdir(parents=True,exist_ok=True)
    (dp/'pack.mcmeta').write_text(json.dumps({'pack':{'description':'Private Sun cloud intersection and camera scene','min_format':121,'max_format':121}}))
    t=dp/'data/minecraft/tags/function';t.mkdir(parents=True,exist_ok=True);(t/'tick.json').write_text(json.dumps({'values':['fixture:tick']}))
    (fn/'tick.mcfunction').write_text('execute if entity @a[tag=!'+tag+'] run function fixture:setup\n')
    setup=['kill @e[type=minecraft:item_display]','time set noon','weather clear','fill -250 245 80 250 285 80 minecraft:stone','fill 20 150 -70 30 250 -70 minecraft:stone','gamerule minecraft:advance_time false','gamemode spectator @a',
       'summon minecraft:item_display 0 200 -100 {Tags:["sun_surface"],Glowing:1b,glow_color_override:16167953,view_range:0f,item_display:"none",item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"lbc:cunny_sun"}}}',
       'tp @a 0 200 -100 0 0','tag @a add '+tag,
       'schedule function fixture:terrain 6s','schedule function fixture:reveal 8s','schedule function fixture:pan 20s','schedule function fixture:near 32s','schedule function fixture:inside 44s']
    (fn/'setup.mcfunction').write_text('\n'.join(setup)+'\n')
    (fn/'terrain.mcfunction').write_text('fill -250 245 80 250 285 80 minecraft:stone\nfill 20 150 -70 30 250 -70 minecraft:stone\n')
    (fn/'reveal.mcfunction').write_text('tp @e[type=minecraft:item_display,tag=sun_surface,limit=1] 0 200 40\ndata merge entity @e[type=minecraft:item_display,tag=sun_surface,limit=1] {view_range:3.4028235e38f}\nsay sun_surface:clouds-front\n')
    (fn/'pan.mcfunction').write_text('say sun_surface:camera-pan\ntp @a 0 200 -100 14 0\n')
    (fn/'near.mcfunction').write_text('say sun_surface:clouds-near\ntp @a 30 245 -100 -10 10\n')
    (fn/'inside.mcfunction').write_text('say sun_surface:inside\ntp @a 0 200 40 0 0\n')
b.scene=scene

def prepare():
    b.prepare()
    private=b.OUT/'resourcepacks/chess_fixture'
    if MODE=='before':
        for p in (b.ADDON/'assets').rglob('*'):
            if not p.is_file():continue
            original=b.PACK/p.relative_to(b.ADDON);target=private/p.relative_to(b.ADDON)
            if target.exists():target.unlink()
            os.link(original,target)
    options=b.OUT/'options.txt';s=options.read_text().replace('fov:-0.55','fov:1.0').replace('renderDistance:4','renderDistance:20')
    s+='renderClouds:true\ncloudRange:16\nimprovedTransparency:false\n';options.write_text(s)
    # The fresh private world needs only immutable generation metadata from the
    # qualified existing private world. No user world/settings are accessed.
    seed=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/chess-astra-client-2026-12-22/saves/ChessMesh'
    world=b.OUT/'saves/ChessMesh'
    for n in ('level.dat','level.dat_old'):
        if not (world/n).exists() and (seed/n).exists():shutil.copyfile(seed/n,world/n)
    if not (world/'data/minecraft/world_gen_settings.dat').exists():
        shutil.copytree(seed/'data',world/'data',dirs_exist_ok=True)
    print('Private Sun scene prepared',MODE,flush=True)

def watch():
    # Wait for the owned integrated world, then let its first stable view settle.
    log=b.OUT/'logs/latest.log';deadline=time.time()+180
    while time.time()<deadline:
        text=log.read_text(errors='replace') if log.exists() else ''
        if re.search(r'\[Render thread/INFO\]: Loaded [0-9]+ advancements',text):break
        time.sleep(1)
    for label in ('clouds-front','camera-pan','clouds-near','inside'):
        until=time.time()+180
        while time.time()<until:
            text=log.read_text(errors='replace') if log.exists() else ''
            if 'sun_surface:'+label in text:break
            time.sleep(.5)
        else:raise RuntimeError('Native scene phase not reached: '+label)
        time.sleep(3)
        b.capture();shutil.copyfile(b.OUT/'literal-minecraft-window.png',b.OUT/(MODE+'-'+label+'.png'));print(MODE+'-'+label+'.png',flush=True)
    b.close_client()
b.watch=watch
if __name__=='__main__':
    mode=sys.argv[1]
    if mode=='prepare':prepare()
    elif mode=='capture':b.capture()
    else:
        os.environ['CHESS_AUTO_CAPTURE']='1';b.run(mode)
