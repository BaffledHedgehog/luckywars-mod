"""GPU and native-target-contract checks for the isolated Sun repair overlay."""
from pathlib import Path
import hashlib,json,re,struct,zipfile
import moderngl as gl
import numpy as np
ROOT=Path(__file__).resolve().parents[1]
PACK=Path("C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8")
ADDON=ROOT/"resourcepack_template/updates/cunny_sun_repair_2026_12_22"
JAR=zipfile.ZipFile(ROOT/".gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-d6f9bb6878/26.3/minecraft-merged-d6f9bb6878-26.3.jar")
def source(n,old=False):
    for base in ((PACK,) if old else (ADDON,PACK)):
        if (base/n).is_file():return (base/n).read_text()
    return JAR.read(n).decode()
def expand(s):
    return re.sub(r"#include\s+<([^>]+)>",lambda m:expand(source("assets/"+m[1].split(":")[0]+"/shaders/include/"+m[1].split(":")[1])),s).replace("gl_VertexIndex","gl_VertexID")
ctx=gl.create_standalone_context(require=330)
v=source("assets/minecraft/shaders/core/screenquad.vsh")
programs=[ctx.program(vertex_shader=expand(v),fragment_shader=expand(source("assets/minecraft/shaders/post/entity_sobel.fsh",old=x))) for x in (True,False)]
gate=ctx.program(vertex_shader=expand(v),fragment_shader=expand(source("assets/lbc/shaders/post/cunny_sun_gate.fsh")))
inside=ctx.program(vertex_shader=expand(source("assets/lbc/shaders/post/cunny_sun_inside.vsh")),fragment_shader=source("assets/lbc/shaders/post/cunny_sun_inside.fsh"))
def render(p,data,size=None):
    h,w,_=data.shape;size=size or (w,h)
    t=ctx.texture((w,h),4,data.tobytes());t.filter=(gl.NEAREST,gl.NEAREST);t.use(0)
    f=ctx.simple_framebuffer(size,components=4);f.use();f.clear(0,0,0,0)
    blocks=[]
    for n in p:
        q=p[n]
        if isinstance(q,gl.Uniform):
            if n.endswith("Sampler"):q.value=0
        elif isinstance(q,gl.UniformBlock):
            b=ctx.buffer(struct.pack("4f",*size,w,h)+bytes(max(0,q.size-16)));q.binding=0;b.bind_to_uniform_block(0);blocks.append(b)
    vao=ctx.vertex_array(p,[]);vao.render(gl.TRIANGLES,vertices=3)
    out=np.frombuffer(f.read(components=4),dtype="u1").reshape(size[1],size[0],4).copy()
    for r in [vao,f,t,*blocks]:r.release()
    return out
ordinary=np.zeros((48,64,4),dtype="u1");ordinary[10:30,12:38]=(50,100,150,255)
assert np.array_equal(render(programs[0],ordinary),render(programs[1],ordinary)),"old Sobel output changed"
for row in (0,-1):
    data=ordinary.copy();data[row,-2:]=(83,85,78,0)
    outline=render(programs[1],data)
    assert tuple(outline[0,-1])==(83,85,78,255)
    assert tuple(outline[-1,-1])==(83,85,78,255)
    # Native outline alpha blending overwrites the marker after hands/fire.
    scene=np.full_like(outline,(99,120,140,255));mask=outline[:,:,3]==255;scene[mask]=outline[mask]
    flag=render(gate,scene,(1,1));assert flag[0,0,0]==255
    white=render(inside,flag,(64,48));assert np.all(white==255),"inside is not full white"
flag=render(gate,ordinary,(1,1));assert flag[0,0,0]==0
assert not render(inside,flag,(64,48)).any(),"outside incorrectly whitened"
n="assets/minecraft/post_effect/end_of_frame.json";before=json.loads(source(n,True));after=json.loads(source(n))
assert after["passes"][1:16]==before["passes"][:15]
assert after["passes"][17:]==before["passes"][16:]
assert {k:v for k,v in after["targets"].items() if k!="cunny_sun_gate"}==before["targets"]
assert all(inp["target"]!="minecraft:entity_outline" for p in after["passes"] for inp in p.get("inputs",[]))
assert all(inp["target"]=="minecraft:main" or inp["target"] in after["targets"] for p in after["passes"] for inp in p.get("inputs",[]))
base=json.loads((ADDON/"AUTHOR_BASE_SHA256.json").read_text())
assert all(h is None or hashlib.sha256((PACK/n).read_bytes()).hexdigest()==h for n,h in base.items())
model=json.loads(source("assets/lbc/models/item/cunny_sun.json"))
e=model["elements"][0]
assert e["from"]==[7.999,7.999,8] and e["to"]==[8.001,8.001,8]
assert (e["to"][0]-e["from"][0])*(e["to"][1]-e["from"][1])>0
assert e["faces"]["south"]["uv"]==[0,0,16,16]
assert model["textures"]["particle"]=="#sun"
print("PASS: nonzero-area native carrier; full marker UV; unchanged ordinary Sobel; both outline edge rows relayed; legal private target; inside full white; outside untouched; old Bloom/time passes retained. This is GPU proof, not a Minecraft capture.")
