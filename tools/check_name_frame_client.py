"""Apply the released-candidate TAB mixin in a real isolated client on virtual desktop2."""
from pathlib import Path
import argparse,ctypes,hashlib,json,os,subprocess,sys,time
from client_desktop import launch_on_second_desktop
import chess_astra_client_fixture as capture

ROOT=Path(__file__).resolve().parents[1]
WORK=ROOT/'build/verification/new-year-frames-ledality-2026-12-27'
OUT=Path(os.environ['LOCALAPPDATA'])/'LuckyWars/verification/name-frame-client-2026-12-27'
LAUNCH=Path(os.environ['APPDATA'])/'FreesmLauncher'


def artifact(lib):
    value=lib.get('downloads',{}).get('artifact',{}).get('path')
    if value:return LAUNCH/'libraries'/value
    group,name,version,*extra=lib['name'].split(':');suffix='-'+extra[0] if extra else ''
    return LAUNCH/'libraries'/group.replace('.','/')/name/version/(name+'-'+version+suffix+'.jar')


def main():
    global OUT
    ap=argparse.ArgumentParser();ap.add_argument('--attempt',type=int,choices=range(1,11),default=1);a=ap.parse_args()
    if a.attempt>1:OUT=OUT.with_name(OUT.name+'-'+str(a.attempt))
    if OUT.exists():raise RuntimeError('Preserve an existing client fixture; inspect before reuse')
    OUT.mkdir(parents=True);(OUT/'mods').mkdir();WORK.mkdir(parents=True,exist_ok=True)
    args=json.loads((OUT.parent/'snowball-cannon-client-2026-12-23/java-args.json').read_text(encoding='utf-8'))
    assert not any('accessToken' in arg or 'gameDir' in arg for arg in args)
    args=[('-Xmx768m' if x.startswith('-Xmx') else '-Xms64m' if x.startswith('-Xms') else x) for x in args]
    meta=json.loads((LAUNCH/'meta/net.fabricmc.fabric-loader/0.19.5.json').read_text(encoding='utf-8'))
    libraries=[artifact(lib) for lib in meta['libraries']]
    loader=LAUNCH/'libraries/net/fabricmc/fabric-loader/0.19.5/fabric-loader-0.19.5.jar';libraries.append(loader)
    assert all(p.is_file() for p in libraries),'Captured Fabric loader libraries required; no downloads'
    cp=args.index('-cp')+1;args[cp]+=os.pathsep+os.pathsep.join(map(str,libraries))
    for source in [ROOT/'media-client/build/libs/skywars2-media-client-0.1.5.jar',
                   LAUNCH/'instances/26.3(1)/minecraft/mods/fabric-api-0.161.0+26.3.jar']:
        os.link(source,OUT/'mods'/source.name)
    args += ['-Dmixin.debug.export=true','-Dmixin.debug.export.filter=net.minecraft.client.gui.components.PlayerTabOverlay',
             'net.fabricmc.loader.impl.launch.knot.KnotClient','--username','FrameFixture','--uuid','55b0effe72464cccb44820d4d11c55b3',
             '--accessToken','0','--version','26.3','--gameDir',str(OUT),'--assetsDir',str(LAUNCH/'assets'),'--assetIndex','34','--width','1280','--height','720']
    (OUT/'options.txt').write_text('maxFps:20\nrenderDistance:3\nsimulationDistance:3\npauseOnLostFocus:false\nfullscreen:false\noverrideWidth:1280\noverrideHeight:720\ntutorialStep:none\nsoundCategory_master:0.0\nlang:en_us\n',encoding='utf-8')
    process=None;capture.OUT=OUT;result={'startup':False,'mixinApplied':False,'normalExit':False,'desktop':2,
        'clientSha256':hashlib.sha256((ROOT/'media-client/build/libs/skywars2-media-client-0.1.5.jar').read_bytes()).hexdigest()}
    try:
        with (OUT/'client-console.log').open('w',encoding='utf-8') as log:
            process=launch_on_second_desktop([str(ROOT.parent/'runtime/jdk-25/bin/java.exe'),*args],cwd=OUT,
                    stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,creationflags=subprocess.BELOW_NORMAL_PRIORITY_CLASS)
            (OUT/'client-pid.txt').write_text(str(process.pid),encoding='utf-8')
            result['placement']=process.desktop_placement
            print('Owned client PID',process.pid,'verified on desktop2',flush=True)
            deadline=time.monotonic()+180;export=OUT/'.mixin.out/class/net/minecraft/client/gui/components/PlayerTabOverlay.class'
            while time.monotonic()<deadline:
                text=(OUT/'client-console.log').read_text(encoding='utf-8',errors='replace')
                if process.poll() is not None:raise RuntimeError('Owned client exited before startup; inspect isolated log')
                if export.is_file() and ('gui.png-atlas' in text or 'gui_atlas' in text):break
                time.sleep(.25)
            else:raise TimeoutError('No native TAB class/resource initialization')
            result['startup']=True
            code=subprocess.run([str(ROOT.parent/'runtime/jdk-25/bin/javap.exe'),'-J-Xmx64m','-p','-c',str(export)],capture_output=True,text=True,check=True).stdout
            calls=[line for line in code.splitlines() if 'invoke' in line and 'nameFrameRows' in line]
            if len(calls)!=3:raise AssertionError('Expected exactly3 applied native row injections: '+str(calls))
            if len([line for line in code.splitlines() if 'invoke' in line and 'fitTabRows' in line])!=1:raise AssertionError('Expected native adaptive column injection')
            (WORK/'client-tab-transformed.txt').write_text(code,encoding='utf-8');result['mixinApplied']=True
            time.sleep(2);capture.capture(process.desktop_placement['hwnd'])
            (WORK/'client-startup.png').write_bytes((OUT/'literal-minecraft-window.png').read_bytes())
            capture.close_client();process.wait(timeout=45);result['normalExit']=process.returncode==0
            assert result['normalExit']
    finally:
        if process is not None and process.poll() is None:
            capture.close_client()
            try:process.wait(timeout=30)
            except subprocess.TimeoutExpired:process.terminate();process.wait(timeout=15)
        if process is not None:result['normalExit']=process.returncode==0
        (WORK/'client-startup.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(result),flush=True)

if __name__=='__main__':main()
