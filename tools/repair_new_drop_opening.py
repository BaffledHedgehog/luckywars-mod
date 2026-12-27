"""Restore the full user recording with a single edge trim and no internal silence removal."""
from pathlib import Path
import argparse,hashlib,json
from build_new_drop_audio import run_audio,metrics
from build_santofact_assets import write,protected

ROOT=Path(__file__).resolve().parents[1]
OVERLAY=ROOT/'resourcepack_template/updates/new_drop_open_full_2026_12_27'

def main():
    ap=argparse.ArgumentParser();ap.add_argument('--source',type=Path,required=True);ap.add_argument('--pack',type=Path,required=True);ap.add_argument('--report',type=Path,required=True);a=ap.parse_args()
    original=hashlib.sha256(a.source.read_bytes()).hexdigest();guard=protected(a.pack)
    target=OVERLAY/'assets/skywars2/sounds/ui/new_drop/open_full.ogg';target.parent.mkdir(parents=True,exist_ok=True)
    # Keep quiet consonants before1.14s and the full trailing word beyond4.97s.
    # Both transient lobes of the final mouse click are after5.65s. The middle
    # pause3.5..4.0s remains at exactly the same distance from every spoken sample.
    filtering='atrim=start=0.45:end=5.5,asetpts=PTS-STARTPTS,highpass=f=40,lowpass=f=14000,afftdn=nr=6:nf=-60:tn=0,afade=t=in:d=0.005,afade=t=out:st=5.04:d=0.01,volume=10dB,alimiter=limit=0.8:level=0:latency=1'
    run_audio(['-i',str(a.source),'-map_metadata','-1','-af',filtering,'-ar','48000','-ac','2','-c:a','libvorbis','-q:a','5',str(target)])
    assert hashlib.sha256(a.source.read_bytes()).hexdigest()==original
    event={'sounds':[{'name':'skywars2:ui/new_drop/open_full','stream':False,'preload':True}]}
    write(OVERLAY/'assets/skywars2/sounds.json',{'ui.new_drop.open':event})
    sound_path=a.pack/'assets/skywars2/sounds.json';events=json.loads(sound_path.read_text(encoding='utf-8-sig'));old=dict(events)
    events['ui.new_drop.open']=event;write(sound_path,events)
    live=a.pack/target.relative_to(OVERLAY);live.parent.mkdir(parents=True,exist_ok=True);live.write_bytes(target.read_bytes())
    assert all(events[key]==value for key,value in old.items() if key!='ui.new_drop.open')
    after=protected(a.pack)
    assert all(after.get(key)==value for key,value in guard.items())
    result=metrics(target);assert abs(result['seconds']-5.05)<.02
    write(a.report,{'sourceSha256':original,'singleContinuousSourceInterval':[.45,5.5],'internalPausePreserved':True,'terminalMouseClickRemoved':True,'filter':filtering,'otherSoundEventsPreserved':len(old)-1,**result})
    print(json.dumps({'openingSeconds':result['seconds'],'channels':result['channels'],'internalSilencesRemoved':0,'unrelatedSoundEventsPreserved':len(old)-1}))

if __name__=='__main__':main()
