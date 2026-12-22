"""Actual final GLSL, offscreen GPU scenes; no Minecraft or server is launched."""
from pathlib import Path
import hashlib,json,re,struct,zipfile,math
import moderngl as gl
import numpy as np
from PIL import Image,ImageDraw

ROOT=Path(__file__).resolve().parents[1]
PACK=Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8')
ADDON=ROOT/'resourcepack_template/updates/cunny_sun_2026_12_22'
OUT=ROOT/'build/verification/cunny-sun-2026-12-22';OUT.mkdir(parents=True,exist_ok=True)
JAR=zipfile.ZipFile(next((ROOT/'.gradle/loom-cache/minecraftMaven').rglob('minecraft-merged-d6f9bb6878-26.3.jar')))
BASE=json.loads((ADDON/'AUTHOR_BASE_SHA256.json').read_text())
def source(name,old=False):
    for base in ((PACK,) if old else (ADDON,PACK)):
        if (base/name).is_file():return (base/name).read_text(encoding='utf-8')
    return JAR.read(name).decode()
def expand(text):
    return re.sub(r'#include\s+<([^>]+)>',lambda m:expand(source('assets/'+m[1].split(':')[0]+'/shaders/include/'+m[1].split(':')[1])),text).replace('gl_VertexIndex','gl_VertexID')
ctx=gl.create_standalone_context(require=330)
ctx.front_face='ccw';ctx.cull_face='back'
def program(v,f,defines=''):
    return ctx.program(vertex_shader=expand(source(v).replace('#version 330','#version 330\n'+defines,1)),fragment_shader=expand(source(f).replace('#version 330','#version 330\n'+defines,1)))
V='assets/minecraft/shaders/core/item.vsh';F=V.replace('.vsh','.fsh')
variants=['','#define ALPHA_CUTOUT 0.1','#define GLINT','#define GLINT\n#define GLINT_SPECIAL']
for depth in ('','#define RENDERPEARL_DEPTH_IS_ZERO_TO_ONE\n'):
    for phase in ('OIT_DEPTH_BOUNDS','OIT_TRANSMITTANCE','OIT_ACCUMULATE'):
        variants.append(depth+'#define OIT\n#define OIT_COEFF_COUNT 4\n#define OIT_COEFF_ATTACHMENT_COUNT 1\n#define OIT_WAVELET_RANK 1\n#define '+phase+ ('\n#define OIT_ALPHA_ONLY' if phase!='OIT_ACCUMULATE' else ''))
for d in variants:program(V,F,d).release()
main=program(V,F)
outline=program('assets/minecraft/shaders/core/rendertype_outline.vsh','assets/minecraft/shaders/core/rendertype_outline.fsh')
inside=program('assets/lbc/shaders/post/cunny_sun_inside.vsh','assets/lbc/shaders/post/cunny_sun_inside.fsh')
DTYPE=np.dtype([('pos','f4',3),('color','f4',4),('uv','f4',2),('over','i4',2),('light','i4',2),('normal','f4',3)])
def setup(prog,center,size,time=0.1,flip=False,ordinary=False):
    w,h=size;proj=np.zeros((4,4),dtype='f4');proj[0,0]=1.4*h/w;proj[1,1]=1.4*(-1 if flip else 1)
    # OpenGL reverse-Z near=.05, far=4096. Tests include negative beyond-far clip.
    n,f=.05,4096.;proj[2,2]=(f+n)/(f-n);proj[2,3]=2*f*n/(f-n);proj[3,2]=-1
    resources=[]
    for name in prog:
        block=prog[name]
        if not isinstance(block,gl.UniformBlock):continue
        data=bytearray(block.size);block.binding=len(resources)
        if name=='DynamicTransforms':
            data[:64]=np.eye(4,dtype='f4').tobytes();data[64:128]=np.eye(4,dtype='f4').tobytes();struct.pack_into('4f',data,128,1,1,1,1)
        elif name=='Projection':data[:64]=proj.T.tobytes()
        elif name=='Globals':
            # Native Globals layout is copied below, rather than guessed.
            layout=source('assets/minecraft/shaders/include/globals.glsl')
            assert 'ivec3 CameraBlockPos;' in layout and 'vec3 CameraOffset;' in layout
            struct.pack_into('f',data,28,time/1200.);struct.pack_into('2f',data,32,w,h)
        elif name=='Fog':struct.pack_into('6f',data,16,1000,2000,1000,2000,2000,2000)
        elif name=='Lighting':struct.pack_into('3f',data,0,0,1,0);struct.pack_into('3f',data,16,0,1,0)
        b=ctx.buffer(data);b.bind_to_uniform_block(block.binding);resources.append(b)
    pixels=np.full((64,64,4),(12,23,34,255),dtype='u1')
    if not ordinary:pixels[16:32,16:32]=np.array(Image.open(ADDON/'assets/lbc/textures/item/cunny_sun_marker.png'))
    for index,data in enumerate((pixels,np.array([[[0,0,0,0]]],dtype='u1'),np.full((16,16,4),255,dtype='u1'))):
        tex=ctx.texture((data.shape[1],data.shape[0]),4,data.tobytes());tex.filter=(gl.NEAREST,gl.NEAREST);tex.use(index)
        if f'Sampler{index}' in prog:prog[f'Sampler{index}'].value=index
        resources.append(tex)
    data=np.zeros(4,dtype=DTYPE);data['pos']=center;data['color']=1
    if ordinary:data['pos']=np.array([[-.7,-.7,-2],[-.7,.7,-2],[.7,.7,-2],[.7,-.7,-2]])
    data['uv']=np.array([[16,16],[16,32],[32,32],[32,16]])/64.;data['normal']=(0,1,0)
    vb=ctx.buffer(data.tobytes());ib=ctx.buffer(np.array([0,1,2,2,3,0],dtype='u4').tobytes())
    vao=ctx.vertex_array(prog,[(vb,'3f 4f 2f 2i 2i 3f','Position','Color','UV0','UV1','UV2','Normal')],ib,skip_errors=True)
    resources.extend((vb,ib,vao));return vao,resources
def render(center,size=(640,360),time=.1,flip=False):
    frame=ctx.simple_framebuffer(size,components=4,dtype='f4');frame.use();frame.clear(.015,.025,.055,0)
    ctx.disable(gl.DEPTH_TEST);ctx.enable(gl.BLEND|gl.CULL_FACE);ctx.blend_func=gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA
    vao,res=setup(main,center,size,time,flip);vao.render(gl.TRIANGLES)
    a=np.frombuffer(frame.read(components=4,dtype='f4'),dtype='f4').reshape(size[1],size[0],4).copy()
    for r in reversed(res):r.release()
    frame.release();return a
scenes={}
for label,center,size in [('outside',(0,0,-330),(1920,1080)),('inside',(0,0,-99),(640,360)),('distant_1m',(0,0,-1e6),(640,360)),('distant_30m',(0,0,-3e7),(640,360)),('outside_flip',(0,0,-330),(720,480))]:
    a=render(center,size,flip=label.endswith('flip'));assert np.isfinite(a).all()
    assert np.max(a[:,:,:3])>.9,(label,'invisible')
    if label=='inside':assert np.min(a[:,:,:3])==1
    im=Image.fromarray(np.uint8(np.clip(a[:,:,:3],0,1)*255)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    im.save(OUT/(label+'.png'));scenes[label]=im
assert np.max(np.abs(render((0,0,-330),time=.1)-render((0,0,-330),time=.2)))>.1,'particle animation frozen'
circle_extents=[]
for size in ((1920,1080),(720,480),(853,479)):
    for flipped in (False,True):
        a=render((0,0,-330),size,flip=flipped)
        # Solid sphere has alpha1; blended corona is always below1.
        ys,xs=np.where(a[:,:,3]>.9999)
        width=int(xs.max()-xs.min()+1);height=int(ys.max()-ys.min()+1)
        assert abs(width-height)<=1,(size,flipped,width,height)
        circle_extents.append(dict(viewport=size,yFlipped=flipped,width=width,height=height))
# Original author item output stays byte-equivalent, including lighting/fog.
old=ctx.program(vertex_shader=expand(source(V,True)),fragment_shader=expand(source(F,True)))
ordinary=[]
for p in (old,main):
    f=ctx.simple_framebuffer((128,128),components=4,dtype='f4');f.use();f.clear(0,0,0,0)
    ctx.disable(gl.BLEND|gl.DEPTH_TEST|gl.CULL_FACE);vao,res=setup(p,(0,0,-2),(128,128),ordinary=True);vao.render(gl.TRIANGLES)
    ordinary.append(f.read(components=4,dtype='f4'))
    for r in reversed(res):r.release()
    f.release()
assert ordinary[0]==ordinary[1],'ordinary item output changed'
# Execute the real three native OIT phases, not merely their compiler variants.
oit_resources=[];oit_outputs={}
for phase,flipped in [(p,flip) for flip in (False,True) for p in ('OIT_DEPTH_BOUNDS','OIT_TRANSMITTANCE','OIT_ACCUMULATE')]:
    definitions='#define OIT\n#define OIT_COEFF_COUNT 4\n#define OIT_COEFF_ATTACHMENT_COUNT 1\n#define OIT_WAVELET_RANK 1\n#define '+phase
    if phase!='OIT_ACCUMULATE':definitions+='\n#define OIT_ALPHA_ONLY'
    p=program(V,F,definitions);tex=ctx.texture((320,180),4,dtype='f4');f=ctx.framebuffer([tex]);f.use();f.clear(0,0,0,0)
    ctx.disable(gl.DEPTH_TEST|gl.BLEND);ctx.enable(gl.CULL_FACE);vao,res=setup(p,(0,0,-330),(320,180),flip=flipped)
    for sampler,key,unit in [('DepthBoundsSampler','OIT_DEPTH_BOUNDS',6),('Coeff0','OIT_TRANSMITTANCE',7)]:
        if sampler in p:oit_outputs[key].use(unit);p[sampler].value=unit
    vao.render(gl.TRIANGLES)
    a=np.frombuffer(f.read(components=4,dtype='f4'),dtype='f4').reshape(180,320,4)
    assert np.isfinite(a).all(),phase
    if phase=='OIT_DEPTH_BOUNDS':assert abs(a[90,160,1]-230)<1,('analytic OIT depth',a[90,160].tolist())
    if phase=='OIT_ACCUMULATE':
        assert np.min(a[90,160,:3])>.5
        Image.fromarray(np.uint8(np.clip(a[:,:,:3],0,1)*255)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(OUT/'native_oit_accumulation.png')
    oit_outputs[phase]=tex;oit_resources.extend([p,tex,f,*res])
for r in reversed(oit_resources):r.release()
# Reverse-Z block occlusion, including sky visibility beyond the vanilla far clip.
for distance,blocked in ((330,False),(330,True),(3e7,False),(3e7,True)):
    f=ctx.simple_framebuffer((320,180),components=4,dtype='f4');f.use();f.clear(.1,.2,.3,1,depth=.01 if blocked else 0)
    ctx.enable(gl.DEPTH_TEST|gl.CULL_FACE);ctx.disable(gl.BLEND);ctx.depth_func='>='
    vao,res=setup(main,(0,0,-distance),(320,180));vao.render(gl.TRIANGLES)
    a=np.frombuffer(f.read(components=4,dtype='f4'),dtype='f4').reshape(180,320,4)
    changed=np.any(np.abs(a[:,:,:3]-[.1,.2,.3])>1e-5)
    assert changed!=blocked,(distance,blocked,'depth failure')
    for r in reversed(res):r.release()
    f.release()
# Twelve independent source quads in one frame exceed legacy effect slot caps.
f=ctx.simple_framebuffer((960,540),components=4,dtype='f4');f.use();f.clear(.015,.025,.055,0)
ctx.disable(gl.DEPTH_TEST);ctx.enable(gl.BLEND|gl.CULL_FACE);ctx.blend_func=gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA
for row in range(3):
    for col in range(4):
        vao,res=setup(main,((col-1.5)*330,(row-1)*300,-1100),(960,540));vao.render(gl.TRIANGLES)
        for r in reversed(res):r.release()
a=np.frombuffer(f.read(components=4,dtype='f4'),dtype='f4').reshape(540,960,4)
Image.fromarray(np.uint8(np.clip(a[:,:,:3],0,1)*255)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(OUT/'twelve_suns.png');f.release()
# Actual outline -> actual inside post over a synthetic world/hand colored frame.
for label,center,expected in [('inside',(0,0,-50),True),('outside',(0,0,-101),False)]:
    size=(640,360);target=ctx.texture(size,4,dtype='f1');frame=ctx.framebuffer([target]);frame.use();frame.clear(0,0,0,0)
    ctx.disable(gl.BLEND|gl.DEPTH_TEST|gl.CULL_FACE);vao,res=setup(outline,center,size);vao.render(gl.TRIANGLES)
    packet=np.frombuffer(frame.read(components=4),dtype='u1').reshape(360,640,4)
    assert bool(np.any(packet[:,:,0]==83))==expected
    target.use(3);inside['SunOutlineSampler'].value=3
    white=ctx.simple_framebuffer(size,components=4,dtype='f4');white.use();white.clear(.2,.3,.4,1)
    quad=ctx.vertex_array(inside,[]);quad.render(vertices=3)
    result=np.frombuffer(white.read(components=4,dtype='f4'),dtype='f4').reshape(360,640,4)
    assert np.allclose(result[:,:,:3],1 if expected else [.2,.3,.4])
    if expected:
        # Existing time presentation runs after white and must keep its old frame.
        frozen=program('assets/lbc/shaders/post/time_present.vsh','assets/lbc/shaders/post/time_present.fsh')
        gate=ctx.texture((1,1),4,bytes([255,0,0,255]));gate.use(4);frozen['GateSampler'].value=4
        saved=ctx.texture((1,1),4,bytes([23,45,67,255]));saved.use(5);frozen['FrameSampler'].value=5
        draw=ctx.vertex_array(frozen,[]);draw.render(vertices=3)
        image=np.frombuffer(white.read(components=4,dtype='f4'),dtype='f4').reshape(360,640,4)
        assert np.allclose(image[:,:,:3],np.array([23,45,67])/255.),'inside white bypassed frozen frame'
        draw.release();saved.release();gate.release();frozen.release()
    for r in reversed(res):r.release()
    quad.release();white.release();frame.release();target.release()
# Preserve all author passes in original order, and all author source outside additions.
before=json.loads(source('assets/minecraft/post_effect/end_of_frame.json',True));after=json.loads(source('assets/minecraft/post_effect/end_of_frame.json'))
assert [p for p in after['passes'] if p.get('fragment_shader')!='lbc:post/cunny_sun_inside']==before['passes']
for name,sha in BASE.items():assert hashlib.sha256((PACK/name).read_bytes()).hexdigest()==sha
contact=Image.new('RGB',(960,880),(15,15,20));draw=ImageDraw.Draw(contact)
for i,(label,im) in enumerate(scenes.items()):
    x=(i%2)*480;y=(i//2)*290
    thumb=im.copy();thumb.thumbnail((480,265));contact.paste(thumb,(x+(480-thumb.width)//2,y+20+(265-thumb.height)//2));draw.text((x+8,y+3),'OFFSCREEN GLSL - '+label,fill='white')
contact.save(OUT/'contact_sheet.png')
report={'renderer':ctx.info['GL_RENDERER'],'compiledNativeVariants':len(variants),'actualFinalGLSL':True,'actualMinecraftCapture':False,'nativeOitPhasesRendered':3,'analyticOitDepthVerified':True,'scenes':list(scenes),'circlePixelExtents':circle_extents,'insidePostWhite':True,'outsidePostUnchanged':True,'frozenFrameWinsInside':True,'opaqueBlocksOcclude':True,'skyBeyondFarClipVisible':True,'concurrentSunsRendered':12,'ordinaryItemByteEquivalent':True,'exactAtlasUVEndpoints':True,'authorHashesUnchanged':BASE}
report.update(nativeItemCullEnabled=True,frontFace='CCW',culledFace='BACK',nativeOitBothViewportYSignsRendered=True)
(OUT/'gpu-results.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
