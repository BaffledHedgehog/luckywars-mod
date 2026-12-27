"""Add the transparent unknown-ping sprite used by packet-only TAB spacer rows."""
from pathlib import Path
import hashlib
import io
import json
from PIL import Image

ROOT=Path(__file__).resolve().parents[1]
PACK=Path('C:/Users/daeris/AppData/Roaming/FreesmLauncher/instances/26.3(1)/minecraft/resourcepacks/all_in_one_1.21.8')
ADDON=ROOT/'resourcepack_template/updates/tab_spacers_2026_12_27'
REL=Path('assets/minecraft/textures/gui/sprites/icon/ping_unknown.png')


def main():
    out=io.BytesIO();Image.new('RGBA',(10,8),(0,0,0,0)).save(out,format='PNG');data=out.getvalue()
    for root in (ADDON,PACK):
        target=root/REL
        if target.exists() and target.read_bytes()!=data:
            raise RuntimeError('Preserve an authored ping texture: '+str(target))
    for root in (ADDON,PACK):
        target=root/REL;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
    report=dict(texture=REL.as_posix(),sha256=hashlib.sha256(data).hexdigest(),width=10,height=8,
        transparent=True,realPlayerPing='Existing custom TAB score still shows unknown ping as a dash')
    (ADDON/'ASSET_CHECKS.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(report))


if __name__=='__main__':main()
