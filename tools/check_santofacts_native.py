"""Run Santofact native scenarios in an isolated, bounded local fixture server."""
from pathlib import Path
import argparse
import ctypes
import hashlib
import json
import os
import shutil
import subprocess
import sys
import threading

ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / "build/verification/santofacts-2026-12-25"
SERVER = WORK / "server"


def low_priority():
    kernel=ctypes.WinDLL("kernel32")
    native=ctypes.WinDLL("ntdll")
    handle=ctypes.c_void_p
    kernel.GetCurrentProcess.restype=handle
    kernel.SetPriorityClass.argtypes=[handle,ctypes.c_ulong]
    native.NtSetInformationProcess.argtypes=[handle,ctypes.c_int,handle,ctypes.c_ulong]
    process=kernel.GetCurrentProcess();io=ctypes.c_ulong(1)
    assert kernel.SetPriorityClass(process,0x4000)
    assert native.NtSetInformationProcess(process,33,ctypes.byref(io),4)==0


def digest_tree(directory):
    return {f.relative_to(directory).as_posix():hashlib.sha256(f.read_bytes()).hexdigest()
            for f in directory.rglob("*") if f.is_file()}


def main():
    global WORK, SERVER
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--artifacts",type=Path,required=True)
    parser.add_argument("--suite",nargs="*",default=["santofacts-native","mana-levelups","build-manager","cases-native"])
    parser.add_argument("--lobby-suite",nargs="*",default=[],
                        help="Run lobby-only scenarios such as bulk-cases before starting the match")
    parser.add_argument("--production-smoke",action="store_true")
    parser.add_argument("--production-only",action="store_true")
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--heap-mb",type=int,choices=range(384,1025),default=1024,metavar="384..1024")
    parser.add_argument("--lives",type=int,choices=range(1,101),metavar="1..100",
                        help="Fixture-only lives; cosmetic death/respawn scenarios require at least three")
    args=parser.parse_args();low_priority()
    WORK=args.work.resolve();SERVER=WORK/"server"
    WORK.relative_to((ROOT/"build/verification").resolve());WORK.mkdir(parents=True,exist_ok=True)
    SERVER.resolve().relative_to((ROOT/"build/verification").resolve())
    import smoke_game_cycle as cycle
    cycle.SERVER=SERVER;cycle.OUT=WORK
    if (SERVER/"server.properties").exists():cycle.require_stopped(SERVER)
    SERVER.mkdir(parents=True,exist_ok=True)
    source=ROOT.parent
    for name in ("libraries","versions"):
        for path in (source/name).rglob("*"):
            destination=SERVER/name/path.relative_to(source/name)
            if path.is_file() and not destination.exists():
                destination.parent.mkdir(parents=True,exist_ok=True);os.link(path,destination)
    for name in ("fabric-server-launch.jar","eula.txt"):
        shutil.copyfile(source/name,SERVER/name)
    (SERVER/"mods").mkdir(exist_ok=True)
    for path in (source/"mods").glob("*.jar"):
        if path.name!="skywars2.jar" and not (SERVER/"mods"/path.name).exists():
            os.link(path,SERVER/"mods"/path.name)
    config=SERVER/"config/luckywars";config.mkdir(parents=True,exist_ok=True)
    settings=json.loads((source/"config/luckywars/game.json").read_text(encoding="utf-8"))
    settings.update(gameMode=1,mapId="1",stageOneSeconds=3600,stageTwoSeconds=3600,stageOneEvent=0,
        stageTwoEvent=0,countdownSeconds=1,lbcSkills=False,lbcKits=False,noBorders=True,
        eventHalloween=False,eventNovember=False,eventNewYear=True)
    if args.lives is not None:settings["lives"]=args.lives
    (config/"game.json").write_text(json.dumps(settings),encoding="utf-8")
    (SERVER/"config/polymer").mkdir(exist_ok=True)
    (SERVER/"config/polymer/auto-host.json").write_text(json.dumps({"enabled":False,"required":False}),encoding="utf-8")
    (SERVER/"server.properties").write_text('server-ip=127.0.0.1\nserver-port=25579\nonline-mode=false\n'
        'enable-rcon=false\nallow-flight=true\nview-distance=3\nsimulation-distance=3\n'
        'pause-when-empty-seconds=-1\nlevel-type=minecraft:flat\n'
        'generator-settings={"layers":[{"block":"minecraft:air","height":1}],"biome":"minecraft:the_void"}\n',encoding="utf-8")
    world=SERVER/"world";backup=WORK/"world-before-checks"
    existed=world.exists();before=digest_tree(world) if existed else {}
    if backup.exists():raise RuntimeError("Preserve existing fixture snapshot; resolve before rerun")
    if existed:shutil.copytree(world,backup)

    class NativeServer(cycle.Server):
        def __init__(self,name):
            self.lines=[];self.condition=threading.Condition();self.log=(WORK/(name+".log")).open("w",encoding="utf-8")
            self.process=subprocess.Popen([str(cycle.JAVA),"-Xms64m",f"-Xmx{args.heap_mb}m","-jar","fabric-server-launch.jar","nogui"],
                cwd=SERVER,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,
                encoding="utf-8",errors="replace",bufsize=1,creationflags=subprocess.CREATE_NO_WINDOW)
            threading.Thread(target=self.read,daemon=True).start()
        def check(self,name):
            cursor=self.send("sw check "+name)
            self.expect("[check] PASS "+name,cursor,timeout=180)

    result={"passed":[],"normalShutdown":False,"worldRestored":False}
    active=None
    try:
        if not args.production_only:
            shutil.copyfile(args.artifacts/"test.jar",SERVER/"mods/skywars2.jar")
            active=NativeServer("native")
            active.expect("LOADING -> LOBBY",timeout=300);active.expect("Selected map ready:",timeout=300)
            active.check("bots");active.send("op TestAlpha","op TestBeta");active.check("loot-test-catalog")
            for suite in args.lobby_suite:
                active.check(suite);result["passed"].append(suite)
            cursor=active.send("sw start");active.expect("COUNTDOWN -> PLAYING",cursor,timeout=120)
            for suite in args.suite:
                active.check(suite);result["passed"].append(suite)
            active.stop();result["normalShutdown"]=active.process.returncode==0;active=None
            cycle.require_stopped(SERVER)
        if args.production_smoke or args.production_only:
            for carpet in (SERVER/"mods").glob("*carpet*.jar"):carpet.unlink()
            shutil.copyfile(args.artifacts/"prod.jar",SERVER/"mods/skywars2.jar")
            active=NativeServer("production")
            active.expect("LOADING -> LOBBY",timeout=300);active.expect("Selected map ready:",timeout=300)
            cursor=active.send("skywars check santofacts-native")
            active.expect("Incorrect argument for command",cursor,timeout=20)
            active.stop();result["productionNoCarpet"]=active.process.returncode==0
            result["normalShutdown"]=active.process.returncode==0;active=None
    finally:
        if active is not None:
            active.stop();result["normalShutdown"]=active.process.returncode==0
        cycle.require_stopped(SERVER)
        # This subtree is exclusively generated by this tool. Restore every byte
        # of an earlier fixture world; an initially absent world stays absent.
        target=world.resolve();target.relative_to(SERVER.resolve())
        if target.name!="world":raise RuntimeError("Unexpected restoration target")
        if world.exists():shutil.rmtree(world)
        if existed:shutil.move(str(backup),str(world))
        result["worldRestored"]=digest_tree(world)==before and world.exists()==existed
        (WORK/"native-results.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
    print(json.dumps(result),flush=True)
    assert result["worldRestored"] and result["normalShutdown"]


if __name__=="__main__":main()
