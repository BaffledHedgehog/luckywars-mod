"""Private literal vanilla26.3 client scene. prepare is JVM-free; run modes require coordination."""
from pathlib import Path
import json,os,zipfile,subprocess,sys,time,ctypes,shutil
ROOT=Path(__file__).resolve().parents[1]
OUT=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/chess-astra-client-2026-12-22'
LAUNCH=Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher')
ADDON=ROOT/'resourcepack_template/updates/chess_astra_2026_12_22'
PACK=LAUNCH/'instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8'
def lower():
    k=ctypes.WinDLL('kernel32');n=ctypes.WinDLL('ntdll');h=ctypes.c_void_p;u=ctypes.c_ulong
    k.GetCurrentProcess.restype=h;k.SetPriorityClass.argtypes=[h,u];n.NtSetInformationProcess.argtypes=[h,ctypes.c_int,h,u]
    proc=k.GetCurrentProcess();io=u(1)
    assert k.SetPriorityClass(proc,0x40) and n.NtSetInformationProcess(proc,33,ctypes.byref(io),4)==0
def allowed(lib):
    if 'rules' not in lib:return True
    result=False
    for r in lib['rules']:
        info=r.get('os',{})
        if info.get('name','windows')!='windows':continue
        if info.get('arch','x86_64') not in ('x86_64','amd64'):continue
        if r.get('features'):continue
        result=r['action']=='allow'
    return result
def artifact(lib):
    d=lib.get('downloads',{}).get('artifact',{})
    if 'path' in d:return LAUNCH/'libraries'/d['path']
    parts=lib['name'].split(':');group,name,version=parts[:3];classifier='-'+parts[3] if len(parts)>3 else ''
    return LAUNCH/'libraries'/group.replace('.','/')/name/version/(name+'-'+version+classifier+'.jar')
def prepare():
    OUT.mkdir(parents=True,exist_ok=True);natives=OUT/'natives';natives.mkdir(exist_ok=True)
    metas=[json.loads((LAUNCH/'meta'/group/(version+'.json')).read_text()) for group,version in [('net.minecraft','26.3'),('org.lwjgl3','3.4.3')]]
    paths=[]
    for m in metas:
        for lib in m['libraries']:
            if not allowed(lib):continue
            p=artifact(lib)
            assert p.exists(),p
            paths.append(p)
            with zipfile.ZipFile(p) as z:
                for name in z.namelist():
                    if name.lower().endswith('.dll'):(natives/Path(name).name).write_bytes(z.read(name))
    paths.append(artifact(metas[0]['mainJar']))
    paths=list(dict.fromkeys(paths))
    args=['-Xms256m','-Xmx1536m','-XX:StackShadowPages=32','-XX:+UnlockDiagnosticVMOptions','-XX:-UseBASE64Intrinsics','--enable-native-access=ALL-UNNAMED','-Djava.library.path='+str(natives),'-cp',os.pathsep.join(map(str,paths))]
    (OUT/'java-args.json').write_text(json.dumps(args))
    (OUT/'eula.txt').write_text('eula=true\n')
    (OUT/'server.properties').write_text('level-name=ChessMesh\nlevel-type=minecraft:flat\ngenerator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":3}],"biome":"minecraft:plains","structures":{}}\nonline-mode=false\nserver-ip=127.0.0.1\nserver-port=25679\nview-distance=3\nsimulation-distance=3\nspawn-protection=0\nmax-players=1\n')
    # Hardlinks preserve exact author files without duplicating a giant resource pack.
    # Overlay replacements unlink first, so author inodes are never written.
    private=OUT/'resourcepacks/chess_fixture'
    for source in PACK.rglob('*'):
        rel=source.relative_to(PACK)
        if '.git' in rel.parts or not source.is_file():continue
        target=private/rel;target.parent.mkdir(parents=True,exist_ok=True)
        if target.exists() and target.samefile(source):continue
        if target.exists():target.unlink()
        os.link(source,target)
    for source in (ADDON/'assets').rglob('*'):
        if not source.is_file():continue
        target=private/source.relative_to(ADDON);target.parent.mkdir(parents=True,exist_ok=True)
        if target.exists():target.unlink()
        shutil.copyfile(source,target)
    (OUT/'options.txt').write_text('resourcePacks:["vanilla","file/chess_fixture"]\nmaxFps:20\nrenderDistance:4\nsimulationDistance:5\npauseOnLostFocus:false\nfullscreen:false\noverrideWidth:1280\noverrideHeight:720\nhideGui:true\ntutorialStep:none\nfov:-0.55\nsoundCategory_master:0.0\n')
    scene()
    seed=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/chess-lowpoly-client-2026-12-22/saves/ChessMesh'
    world=OUT/'saves/ChessMesh'
    if not (world/'level.dat').exists() and (seed/'level.dat').exists():
        shutil.copyfile(seed/'level.dat',world/'level.dat')
    if not (world/'data/minecraft/world_gen_settings.dat').exists() and (seed/'data').exists():
        shutil.copytree(seed/'data',world/'data',dirs_exist_ok=True)
        scheduled=world/'data/minecraft/scheduled_events.dat'
        if scheduled.exists():scheduled.unlink()
    print('Prepared JVM-free fixture',OUT)
def display(x,z,piece,color,selected=False):
    glow=',Glowing:1b,glow_color_override:16766720' if selected else ''
    return f'summon minecraft:item_display {x} 1 {z} '+ '{Rotation:['+('180' if color=='white' else '0')+'.0f,0f],brightness:{sky:15,block:15},item_display:"fixed",transformation:{translation:[0f,0f,0f],scale:[1.25f,1.25f,1.25f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]},item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"skywars2:chess/'+color+'_'+piece+'"}}'+glow+'}'
def arrow(x,z):
    return f'summon minecraft:item_display {x} 3.304296875 {z} '+'{billboard:"center",brightness:{sky:15,block:15},item_display:"none",item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"skywars2:chess/selection_arrow"}}}'
def scene():
    import uuid
    tag = "astra_" + uuid.uuid4().hex
    dp=OUT/'saves/ChessMesh/datapacks/chess_fixture';fn=dp/'data/fixture/function';fn.mkdir(parents=True,exist_ok=True)
    (dp/'pack.mcmeta').write_text(json.dumps({'pack':{'description':'Designer low-poly literal client scene','min_format':121,'max_format':121}}))
    tags=dp/'data/minecraft/tags/function';tags.mkdir(parents=True,exist_ok=True);(tags/'tick.json').write_text(json.dumps({'values':['fixture:tick']}))
    (fn/'tick.mcfunction').write_text('execute if entity @a[tag=!'+tag+'] run function fixture:setup\n')
    commands=['kill @e[type=minecraft:item_display]','fill -10 0 -4 10 0 9 minecraft:smooth_stone','time set noon','weather clear','gamemode spectator @a','effect give @a minecraft:night_vision infinite 0 true']
    for color,z in [('white',3),('black',0)]:
        for i,piece in enumerate(['pawn','rook','knight','bishop','queen','king']):commands.append(display((i-2.5)*2,z,piece,color,color=='white' and piece=='bishop'))
    commands+=['fill 0 0 2 1 0 3 minecraft:yellow_concrete',arrow(1,3),'tp @a 2.4 3 11.6 165 17','tag @a add '+tag+'','schedule function fixture:board 40s','schedule function fixture:detail 24s']
    (fn/'setup.mcfunction').write_text('\n'.join(commands)+'\n')
    (fn/'detail.mcfunction').write_text('tp @a -2.4 3 -8.6 -15 17\n')
    commands=['kill @e[type=minecraft:item_display]','fill -10 0 -3 9 0 16 minecraft:smooth_stone']
    for row in range(8):
        for col in range(8):
            x=-8+col*2;z=-1+row*2;block='minecraft:light_gray_concrete' if (row+col)%2==0 else 'minecraft:gray_concrete'
            commands.append(f'fill {x} 0 {z} {x+1} 0 {z+1} {block}')
    order=['rook','knight','bishop','queen','king','bishop','knight','rook']
    for color,back,pawns in [('white',0,2),('black',14,12)]:
        for i,piece in enumerate(order):commands.append(display(-7+i*2,back,piece,color,color=='white' and i==1))
        for i in range(8):commands.append(display(-7+i*2,pawns,'pawn',color))
    commands+=['fill -6 0 -1 -5 0 0 minecraft:yellow_concrete',arrow(-5,0),'tp @a 4 14.5 -8.4 15 43']
    (fn/'board.mcfunction').write_text('\n'.join(commands)+'\n')
def run(mode):
    lower();java=LAUNCH/'java/java-runtime-epsilon/bin/java.exe';args=json.loads((OUT/'java-args.json').read_text())
    if mode=='server':args+=['net.minecraft.server.Main','--universe',str(OUT/'saves'),'--world','ChessMesh','--nogui']
    else:args+=['net.minecraft.client.main.Main','--username','MeshFixture','--uuid','36dfc366a68e4b40a8dd8a4c938647ef','--accessToken','0','--version','26.3','--gameDir',str(OUT),'--assetsDir',str(LAUNCH/'assets'),'--assetIndex','34','--width','1280','--height','720','--quickPlaySingleplayer','ChessMesh']
    log=open(OUT/(mode+'-console.log'),'w',encoding='utf8')
    launch=subprocess.Popen
    if mode=='client':
        from client_desktop import launch_on_second_desktop
        launch=launch_on_second_desktop
    process=launch([str(java),*args],cwd=OUT,stdin=subprocess.PIPE,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.IDLE_PRIORITY_CLASS)
    if mode=='client':
        (OUT/'client-desktop.json').write_text(json.dumps(process.desktop_placement,indent=2),encoding='utf-8')
    k=ctypes.WinDLL('kernel32');n=ctypes.WinDLL('ntdll');h=ctypes.c_void_p;u=ctypes.c_ulong;n.NtSetInformationProcess.argtypes=[h,ctypes.c_int,h,u];io=u(1);assert n.NtSetInformationProcess(h(int(process._handle)),33,ctypes.byref(io),4)==0
    (OUT/(mode+'-pid.txt')).write_text(str(process.pid))
    print('Owned',mode,'PID',process.pid,flush=True)
    if mode=='server':
        deadline=time.time()+180
        while time.time()<deadline and process.poll() is None:
            time.sleep(2)
            text=(OUT/'server-console.log').read_text(errors='replace')
            if 'Done (' in text:
                process.stdin.write(b'stop\n');process.stdin.flush();break
        try:process.wait(timeout=45)
        except subprocess.TimeoutExpired:process.terminate();process.wait(timeout=30)
    else:
        if os.environ.get('CHESS_AUTO_CAPTURE')=='1':
            import threading
            threading.Thread(target=watch,daemon=True).start()
        process.wait()
    print('Exit',process.returncode,flush=True)
def capture(target_hwnd=None):
    user=ctypes.WinDLL('user32');ptr=ctypes.c_void_p
    user.SetThreadDpiAwarenessContext.argtypes=[ptr];user.SetThreadDpiAwarenessContext.restype=ptr
    # PrintWindow produces physical pixels; a DPI-virtualized rectangle crops them.
    previous=user.SetThreadDpiAwarenessContext(ptr(-4));assert previous
    try:
        return _capture(target_hwnd)
    finally:
        assert user.SetThreadDpiAwarenessContext(previous)


def _capture(target_hwnd=None):
    from PIL import Image
    u=ctypes.WinDLL('user32');g=ctypes.WinDLL('gdi32');ptr=ctypes.c_void_p
    u.GetWindowDC.restype=ptr;g.CreateCompatibleDC.restype=ptr;g.CreateCompatibleBitmap.restype=ptr;g.SelectObject.restype=ptr
    for func in [u.GetWindowDC,g.CreateCompatibleDC,g.CreateCompatibleBitmap,g.SelectObject,g.GetDIBits,g.DeleteObject,g.DeleteDC,u.PrintWindow,u.ReleaseDC]:func.argtypes=None
    found=[]
    cb=ctypes.WINFUNCTYPE(ctypes.c_bool,ptr,ptr)
    @cb
    def enum(hwnd,arg):
        title=ctypes.create_unicode_buffer(512);u.GetWindowTextW(ptr(hwnd),title,512)
        pid=ctypes.c_ulong();u.GetWindowThreadProcessId(ptr(hwnd),ctypes.byref(pid))
        target=int((OUT/'client-pid.txt').read_text())
        if pid.value==target:
            bounds=(ctypes.c_long*4)();u.GetWindowRect(ptr(hwnd),bounds)
            # SDL may expose tiny auxiliary windows before the real game view.
            if bounds[2]-bounds[0]>=800 and bounds[3]-bounds[1]>=200:
                found.append((hwnd,title.value))
        return True
    if target_hwnd is not None:
        # A verified desktop-placement handle identifies the real SDL game view
        # even when another desktop cloaks it or exposes auxiliary windows first.
        pid=ctypes.c_ulong();u.GetWindowThreadProcessId(ptr(target_hwnd),ctypes.byref(pid))
        assert pid.value==int((OUT/'client-pid.txt').read_text()),'Capture handle is not owned by this fixture'
        bounds=(ctypes.c_long*4)();u.GetWindowRect(ptr(target_hwnd),bounds)
        if bounds[2]-bounds[0]>=800 and bounds[3]-bounds[1]>=200:
            found.append((target_hwnd,'Owned Minecraft view'))
        else:
            u.EnumWindows(enum,0)
    else:
        u.EnumWindows(enum,0)
    assert found,'No owned client window'
    def area(entry):
        rect=(ctypes.c_long*4)();u.GetWindowRect(ptr(entry[0]),rect)
        return (rect[2]-rect[0])*(rect[3]-rect[1])
    hwnd=ptr(max(found,key=area)[0]);rect=(ctypes.c_long*4)();u.GetWindowRect(hwnd,rect);w,h=rect[2]-rect[0],rect[3]-rect[1]
    dc=ptr(u.GetWindowDC(hwnd));memory=ptr(g.CreateCompatibleDC(dc));bitmap=ptr(g.CreateCompatibleBitmap(dc,w,h));previous=ptr(g.SelectObject(memory,bitmap));assert u.PrintWindow(hwnd,memory,2)
    info=bytearray(40);import struct;struct.pack_into('IiiHHIIiiII',info,0,40,w,-h,1,32,0,0,0,0,0,0)
    buffer=ctypes.create_string_buffer(w*h*4);assert g.GetDIBits(memory,bitmap,0,h,buffer,(ctypes.c_char*40).from_buffer(info),0)
    image=Image.frombuffer('RGB',(w,h),buffer.raw,'raw','BGRX',0,1);p=OUT/'literal-minecraft-window.png';image.save(p)
    g.SelectObject(memory,previous);g.DeleteObject(bitmap);g.DeleteDC(memory);u.ReleaseDC(hwnd,dc);print(p)
def close_client():
    user=ctypes.WinDLL('user32');pid=int((OUT/'client-pid.txt').read_text());cb=ctypes.WINFUNCTYPE(ctypes.c_bool,ctypes.c_void_p,ctypes.c_void_p)
    @cb
    def enum(hwnd,arg):
        found=ctypes.c_ulong();user.GetWindowThreadProcessId(ctypes.c_void_p(hwnd),ctypes.byref(found))
        if found.value==pid:user.PostMessageW(ctypes.c_void_p(hwnd),0x10,0,0)
        return True
    user.EnumWindows(enum,0)
def watch():
    deadline=time.time()+180
    while time.time()<deadline:
        if 'logged in with entity id' in (OUT/'client-console.log').read_text(errors='replace'):break
        time.sleep(.5)
    else:raise RuntimeError('No literal client join within180s')
    start=time.time()
    for delay,name in [(18,'literal-astra-white.png'),(34,'literal-astra-black.png'),(56,'literal-astra-full.png')]:
        while time.time()<start+delay:time.sleep(.25)
        capture();shutil.copyfile(OUT/'literal-minecraft-window.png',OUT/name);print(name,flush=True)
    close_client()
if __name__=='__main__':
    mode=sys.argv[1]
    if mode=='prepare':lower();prepare()
    elif mode=='capture':capture()
    else:run(mode)
