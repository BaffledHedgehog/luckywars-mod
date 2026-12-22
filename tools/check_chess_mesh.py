"""Draw exported native planes through final merged item+outline GLSL on real GPU."""
from pathlib import Path
import json,re,zipfile,struct,hashlib,math
import numpy as np
import moderngl as gl
from scipy.spatial.transform import Rotation
from PIL import Image,ImageDraw
ROOT=Path(__file__).resolve().parents[1]
ADDON=ROOT/'resourcepack_template/updates/chess_mesh_2026_12_22'
PACK=Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8')
OUT=ROOT/'build/verification/chess-mesh-2026-12-22';OUT.mkdir(parents=True,exist_ok=True)
JAR=zipfile.ZipFile(next((ROOT/'.gradle/loom-cache').rglob('*d6f9bb6878-26.3.jar')))
def source(n,old=False):
    for p in ([PACK] if old else [ADDON,PACK]):
        if (p/n).is_file():return (p/n).read_text(encoding='utf8')
    return JAR.read(n).decode()
def expand(t):return re.sub(r'#include\s+<([^>]+)>',lambda m:expand(source('assets/'+m[1].split(':')[0]+'/shaders/include/'+m[1].split(':')[1])),t).replace('gl_VertexIndex','gl_VertexID')
ctx=gl.create_standalone_context(require=330);ctx.front_face='ccw';ctx.cull_face='back'
V='assets/minecraft/shaders/core/item.vsh';F=V.replace('.vsh','.fsh')
def program(v=V,f=F,defines='',old=False):return ctx.program(vertex_shader=expand(source(v,old).replace('#version 330','#version 330\n'+defines,1)),fragment_shader=expand(source(f,old).replace('#version 330','#version 330\n'+defines,1)))
variants=['','#define ALPHA_CUTOUT 0.1','#define GLINT','#define GLINT\n#define GLINT_SPECIAL']
for depth in ('','#define RENDERPEARL_DEPTH_IS_ZERO_TO_ONE\n'):
    for phase in ('OIT_DEPTH_BOUNDS','OIT_TRANSMITTANCE','OIT_ACCUMULATE'):
        variants.append(depth+'#define OIT\n#define OIT_COEFF_COUNT 4\n#define OIT_COEFF_ATTACHMENT_COUNT 1\n#define OIT_WAVELET_RANK 1\n#define '+phase+ ('\n#define OIT_ALPHA_ONLY' if phase!='OIT_ACCUMULATE' else ''))
for d in variants:program(defines=d).release()
outline=program('assets/minecraft/shaders/core/rendertype_outline.vsh','assets/minecraft/shaders/core/rendertype_outline.fsh');outline.release()
DTYPE=np.dtype([('pos','f4',3),('color','f4',4),('uv','f4',2),('over','i4',2),('light','i4',2),('normal','f4',3)])
def geometry(key,offset=(0,0,0),yaw=0):
    model=json.loads((ADDON/f'assets/skywars2/models/item/chess/{key}.json').read_text());data=np.zeros(len(model['elements'])*4,dtype=DTYPE)
    yawmat=Rotation.from_euler('y',yaw,degrees=True).as_matrix()
    for k,e in enumerate(model['elements']):
        lo=np.array(e['from']);hi=np.array(e['to']);origin=np.array(e['rotation']['origin']);rot=Rotation.from_euler('xyz',[e['rotation'][a] for a in 'xyz'],degrees=True).as_matrix()
        p=np.array([[lo[0],hi[1],hi[2]],[lo[0],lo[1],hi[2]],[hi[0],lo[1],hi[2]],[hi[0],hi[1],hi[2]]])
        p=(p-origin)@rot.T+origin
        p=(p-[8,0,8])*1.25/16@yawmat.T+offset
        data['pos'][k*4:k*4+4]=p
        u,v,U,V=e['faces']['south']['uv'];data['uv'][k*4:k*4+4]=np.array([[u,v],[u,V],[U,V],[U,v]])/16
    data['color']=np.array([253,19,247,255])/255.;data['light']=(240,240);data['normal']=(0,1,0)
    inds=(np.arange(len(model['elements']))[:,None]*4+np.array([0,1,2,2,3,0])).astype('u4').ravel()
    return data,inds
def uniforms(prog,w,h,view,flip=False):
    proj=np.zeros((4,4),dtype='f4');proj[0,0]=1.7*h/w;proj[1,1]=1.7*(-1 if flip else 1);n,f=.05,4096.;proj[2,2]=(f+n)/(f-n);proj[2,3]=2*f*n/(f-n);proj[3,2]=-1
    res=[]
    for name in prog:
        b=prog[name]
        if not isinstance(b,gl.UniformBlock):continue
        data=bytearray(b.size);b.binding=len(res)
        if name=='DynamicTransforms':data[:64]=view.T.astype('f4').tobytes();data[64:128]=np.eye(4,dtype='f4').tobytes();struct.pack_into('4f',data,128,1,1,1,1)
        elif name=='Projection':data[:64]=proj.T.tobytes()
        elif name=='Globals':struct.pack_into('2f',data,32,w,h)
        elif name=='Fog':struct.pack_into('6f',data,16,1000,2000,1000,2000,2000,2000)
        elif name=='Lighting':struct.pack_into('3f',data,0,0,1,0);struct.pack_into('3f',data,16,0,1,0)
        ub=ctx.buffer(data);ub.bind_to_uniform_block(b.binding);res.append(ub)
    for unit,pixels in [(1,np.full((1,1,4),255,dtype='u1')),(2,np.full((16,16,4),255,dtype='u1'))]:
        tex=ctx.texture((pixels.shape[1],pixels.shape[0]),4,pixels.tobytes());tex.use(unit);res.append(tex)
        if f'Sampler{unit}' in prog:prog[f'Sampler{unit}'].value=unit
    return res
def draw(prog,key,offset,yaw):
    data,inds=geometry(key,offset,yaw);vb=ctx.buffer(data.tobytes());ib=ctx.buffer(inds.tobytes())
    vao=ctx.vertex_array(prog,[(vb,'3f 4f 2f 2i 2i 3f','Position','Color','UV0','UV1','UV2','Normal')],ib,skip_errors=True)
    pixels=Image.open(ADDON/f'assets/skywars2/textures/item/chess_mesh/{key}.png').convert('RGBA');tex=ctx.texture(pixels.size,4,pixels.tobytes());tex.filter=(gl.NEAREST,gl.NEAREST);tex.use(0)
    if 'Sampler0' in prog:prog['Sampler0'].value=0
    vao.render(gl.TRIANGLES)
    for r in (vao,ib,vb,tex):r.release()
def render(prog,flip=False):
    w,h=1800,850;f=ctx.simple_framebuffer((w,h),components=4,dtype='f4');f.use();f.clear(.045,.065,.09,0,depth=0)
    ctx.enable(gl.DEPTH_TEST|gl.CULL_FACE);ctx.disable(gl.BLEND);ctx.depth_func='>'
    # Camera looks down at both complete armies; yaw remains white180/black0.
    view=np.eye(4,dtype='f4');view[:3,:3]=Rotation.from_euler('x',20,degrees=True).as_matrix();view[:3,3]=(0,-.8,-10)
    res=uniforms(prog,w,h,view,flip)
    names=['pawn','rook','knight','bishop','queen','king']
    for color,z in [('white',0),('black',3.3)]:
        for i,name in enumerate(names):draw(prog,color+'_'+name,((i-2.5)*1.8,0,z),180 if color=='white' else 0)
    pixels=np.frombuffer(f.read(components=4,dtype='f4'),dtype='f4').reshape(h,w,4).copy()
    for r in reversed(res):r.release()
    f.release();return pixels
main=program();pixels=render(main)
assert np.isfinite(pixels).all() and (pixels[:,:,3]>.9).sum()>10000
Image.fromarray(np.uint8(np.clip(pixels[:,:,:3][::-1],0,1)*255)).save(OUT/'final-shader-both-sides.png')
flipped=render(main,True);assert np.isfinite(flipped).all()
# Shader regression: final old/new ordinary sprite output must be byte equivalent.
ordinary=[]
for prog in [program(old=True),main]:
    f=ctx.simple_framebuffer((128,128),components=4,dtype='f4');f.use();f.clear(0,0,0,0)
    ctx.disable(gl.DEPTH_TEST|gl.CULL_FACE|gl.BLEND);res=uniforms(prog,128,128,np.eye(4,dtype='f4'))
    data=np.zeros(4,dtype=DTYPE);data['pos']=[[-.7,-.7,-2],[-.7,.7,-2],[.7,.7,-2],[.7,-.7,-2]];data['color']=1;data['uv']=[[0,0],[0,1],[1,1],[1,0]];data['normal']=(0,1,0)
    tex=ctx.texture((16,16),4,np.full((16,16,4),(70,90,120,255),dtype='u1').tobytes());tex.use(0)
    vb=ctx.buffer(data.tobytes());ib=ctx.buffer(np.array([0,1,2,2,3,0],dtype='u4').tobytes());vao=ctx.vertex_array(prog,[(vb,'3f 4f 2f 2i 2i 3f','Position','Color','UV0','UV1','UV2','Normal')],ib,skip_errors=True);vao.render(gl.TRIANGLES);ordinary.append(f.read(components=4,dtype='f4'))
    for r in [vao,ib,vb,tex,*res,f]:r.release()
assert ordinary[0]==ordinary[1],'unrelated ordinary rendering changed'
outline=program('assets/minecraft/shaders/core/rendertype_outline.vsh','assets/minecraft/shaders/core/rendertype_outline.fsh')
outline_frame=ctx.simple_framebuffer((320,180),components=4,dtype='f4');outline_frame.use();outline_frame.clear(0,0,0,0)
ctx.disable(gl.DEPTH_TEST|gl.BLEND);ctx.enable(gl.CULL_FACE)
outline_res=uniforms(outline,320,180,np.eye(4,dtype='f4'))
draw(outline,'white_knight',(0,-.8,-4),180)
outline_pixels=np.frombuffer(outline_frame.read(components=4,dtype='f4'),dtype='f4').reshape(180,320,4)
assert np.isfinite(outline_pixels).all() and (outline_pixels[:,:,3]>.9).sum()>100
for r in [outline,*outline_res,outline_frame]:r.release()
oit_draws=[]
for flipped in (False,True):
    outputs={};resources=[]
    for phase in ('OIT_DEPTH_BOUNDS','OIT_TRANSMITTANCE','OIT_ACCUMULATE'):
        defines='#define OIT\n#define OIT_COEFF_COUNT 4\n#define OIT_COEFF_ATTACHMENT_COUNT 1\n#define OIT_WAVELET_RANK 1\n#define '+phase
        if phase!='OIT_ACCUMULATE':defines+='\n#define OIT_ALPHA_ONLY'
        prog=program(defines=defines);tex=ctx.texture((320,180),4,dtype='f4');frame=ctx.framebuffer([tex]);frame.use();frame.clear(0,0,0,0)
        ctx.disable(gl.DEPTH_TEST|gl.BLEND);ctx.enable(gl.CULL_FACE)
        if flipped:ctx.front_face='cw'
        else:ctx.front_face='ccw'
        res=uniforms(prog,320,180,np.eye(4,dtype='f4'),flipped)
        for sampler,key,unit in [('DepthBoundsSampler','OIT_DEPTH_BOUNDS',6),('Coeff0','OIT_TRANSMITTANCE',7)]:
            if sampler in prog:outputs[key].use(unit);prog[sampler].value=unit
        draw(prog,'white_pawn',(-.8,-.7,-4),180);draw(prog,'black_pawn',(.8,-.7,-4),0)
        values=np.frombuffer(frame.read(components=4,dtype='f4'),dtype='f4')
        assert np.isfinite(values).all() and np.max(np.abs(values))>0,(phase,flipped)
        outputs[phase]=tex;resources.extend([prog,tex,frame,*res]);oit_draws.append(dict(phase=phase,y_flipped=flipped))
    for resource in reversed(resources):resource.release()
ctx.front_face='ccw'
receipt={'gpu':ctx.info['GL_RENDERER'],'variants_compiled':len(variants),'ordinary_byte_equivalent':True,'both_projection_y_signs':True,'outline_actual_gpu_draw':True,'oit_native_draws':oit_draws,'minecraft_client_capture':False,'assets':{str(p.relative_to(ADDON)):hashlib.sha256(p.read_bytes()).hexdigest() for p in ADDON.rglob('*') if p.is_file()}}
(OUT/'gpu-validation.json').write_text(json.dumps(receipt,indent=2))
print(json.dumps({k:v for k,v in receipt.items() if k!='assets'},indent=2))
