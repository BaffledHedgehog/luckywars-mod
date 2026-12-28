"""Build the native item sprites, layered display mesh and outline camera markers."""
from pathlib import Path
import json
from PIL import Image
ROOT=Path(__file__).resolve().parents[1]/"resourcepack_template/updates/gingerbread_2026_12_28/assets"
BREAD=[
"................",
".....000000.....",
"...0078987600...",
"..078998567650..",
"..089864345870..",
".07865323445750.",
".08643344553860.",
".07533456544750.",
".06442334433850.",
".05473323333740.",
".03587433227530.",
"..034676256430..",
"..023356643210..",
"...0011221100...",
".....000000.....",
"................"]
TILE=[
"4432356675333444",
"5323478896434555",
"6733589754345656",
"7853466432244488",
"5644343344323576",
"4333234465432444",
"2344356577743322",
"3345664336853233",
"4358833223553444",
"4579833444334554",
"3468634556445543",
"2336534568644332",
"3334433469975333",
"4454323346876544",
"5555332234556655",
"4443344345333444"]
ARROW=[
"................",
"................",
"..00.....00.....",
".0980...0980....",
".08980..08980...",
".058980.058980..",
".04589800458980.",
".034589803458980",
".034587503458750",
".03587500358750.",
".058750.058750..",
".08750..08750...",
".0650...0650....",
"..00.....00.....",
"................",
"................"]
def data(relative,value):
    f=ROOT/relative
    f.parent.mkdir(parents=True,exist_ok=True)
    f.write_text(json.dumps(value,indent=2)+"\n","utf8")
def sprite(name,rows):
    palette="291424 401d26 622b27 853928 a54f2b cd7738 e7a45c cb9781 f2cfad fff8ea".split()
    image=Image.new("RGBA",(16,16))
    assert all(len(row)==16 for row in rows)
    image.putdata([(0,0,0,0) if c=="." else (*bytes.fromhex(palette[int(c)]),255) for row in rows for c in row])
    f=ROOT/("lbc/textures/item/"+name+".png")
    f.parent.mkdir(parents=True,exist_ok=True)
    image.save(f)
def build():
    for name,rows in [("gingerbread",BREAD),("gingerbread_skip",ARROW),("gingerbread_tile",TILE)]:
        sprite(name,rows)
        if rows is TILE:continue
        data("lbc/items/"+name+".json",{"model":{"type":"minecraft:model","model":"lbc:item/"+name}})
        data("lbc/models/item/"+name+".json",{"parent":"minecraft:item/generated","textures":{"layer0":"lbc:item/"+name}})
    parts=[]
    for y,h,r in [(1,1,5),(2,2,7),(4,4,8),(8,2,7),(10,2,6),(12,1,4),(13,1,2)]:
        # Three non-overlapping strips form each rounded cross section.
        bevel=max(1,r//3)
        for x1,z1,x2,z2 in [(-r+bevel,-r,r-bevel,r),(-r,-r+bevel,-r+bevel,r-bevel),(r-bevel,-r+bevel,r,r-bevel)]:
            parts.append({"from":[8+x1,y,8+z1],"to":[8+x2,y+h,8+z2],
                          "faces":{side:{"texture":"#cake"} for side in ("up","down","north","south","west","east")}})
    data("lbc/models/item/gingerbread_mob.json",{"textures":{"cake":"lbc:item/gingerbread_tile"},"elements":parts})
    data("lbc/items/gingerbread_mob.json",{"model":{"type":"minecraft:model","model":"lbc:item/gingerbread_mob"}})
    # Match the existing outline transport. Camera basis and projection occupy 57 pixels.
    elements=[]
    for tag in range(57):
        u=(tag+0.5)/4
        x,y,z=8+16*(6<=tag<12),16*(12<=tag<18),8+16*(18<=tag<24)
        elements.append({"from":[x-1/1024,y,z-1/1024],"to":[x+1/1024,y,z+1/1024],
                         "faces":{"up":{"uv":[u,8,u,8],"texture":"#0","tintindex":0}}})
    data("lbc/models/item/gingerbread_signal.json",{"textures":{"0":{"sprite":"lbc:item/zone_border","force_translucent":True}},"elements":elements})
    data("lbc/items/gingerbread_signal.json",{"model":{"type":"minecraft:model","model":"lbc:item/gingerbread_signal",
                                                       "tints":[{"type":"minecraft:constant","value":16645887}]}})
if __name__=="__main__":
    build()
