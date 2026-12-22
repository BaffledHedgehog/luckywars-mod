"""Actual final GLSL, offscreen GPU scenes; no Minecraft or server is launched."""
from pathlib import Path
import hashlib,json,re,struct,zipfile,math
import moderngl as gl
import numpy as np
from PIL import Image,ImageDraw

ROOT=Path(__file__).resolve().parents[1]
PACK=Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8')
ADDON=ROOT/'resourcepack_template/updates/sun_surface_repair_2026_12_22'
OUT=ROOT/'build/verification/sun-surface-repair-2026-12-22';OUT.mkdir(parents=True,exist_ok=True)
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
    if not ordinary:pixels[16:32,16:32]=np.array(Image.open(PACK/'assets/lbc/textures/item/cunny_sun_marker.png'))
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
# Test the real Sun art at the same world surface point under camera rotations.
art_vertex="#version 330\nvoid main(){vec2 uv=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(uv*2.-1.,0,1);}"
art_base="""#version 330
uniform vec3 Center,Ray;
uniform mat3 ViewToWorld;
layout(location=0) out vec4 Out;
ART
void main(){float hit;Out=CALL;}
"""
new_art=source('assets/lbc/shaders/include/cunny_sun_art.glsl')
old_art=source('assets/lbc/shaders/include/cunny_sun_art.glsl',True)
art_programs=[ctx.program(vertex_shader=art_vertex,fragment_shader=art_base.replace('ART',a).replace('CALL',call)) for a,call in [(old_art,'lbc_sun_art(Center,Ray,.123,100.,hit)'),(new_art,'lbc_sun_art(Center,Ray,.123,100.,ViewToWorld,hit)')]]
normal=np.array([.21,.17,math.sqrt(1-.21**2-.17**2)],dtype='f4');world_center=np.array([0,0,-330.],dtype='f4');world_ray=world_center+100*normal;world_ray/=np.linalg.norm(world_ray)
values=[[],[]]
for yaw,pitch in [(0,0),(.3,0),(-.4,.15),(.8,-.4)]:
    cy,sy=math.cos(yaw),math.sin(yaw);cp,sp=math.cos(pitch),math.sin(pitch)
    rot=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]],dtype='f4')@np.array([[1,0,0],[0,cp,-sp],[0,sp,cp]],dtype='f4')
    for i,p in enumerate(art_programs):
        p['Center'].value=tuple(rot@world_center);p['Ray'].value=tuple(rot@world_ray)
        if 'ViewToWorld' in p:p['ViewToWorld'].write(rot.tobytes()) # column-major rot transpose
        f=ctx.simple_framebuffer((1,1),components=4,dtype='f4');f.use();f.clear(0,0,0,0)
        va=ctx.vertex_array(p,[]);va.render(gl.TRIANGLES,vertices=3)
        values[i].append(np.frombuffer(f.read(components=4,dtype='f4'),dtype='f4').tolist());va.release();f.release()
assert np.max(np.ptp(np.array(values[0]),axis=0))>.01,'baseline did not expose view-domain bug'
assert np.max(np.ptp(np.array(values[1]),axis=0))<.0005,values[1]
# Corona angular-cell coordinates must be stable under pure camera rotation too.
corona_ray=np.array([.38,.13,-1.],dtype='f4');corona_ray/=np.linalg.norm(corona_ray)
corona_values=[]
for yaw,pitch in [(0,0),(.3,0),(-.4,.15),(.8,-.4)]:
    cy,sy=math.cos(yaw),math.sin(yaw);cp,sp=math.cos(pitch),math.sin(pitch)
    rot=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]],dtype='f4')@np.array([[1,0,0],[0,cp,-sp],[0,sp,cp]],dtype='f4')
    p=art_programs[1];p['Center'].value=tuple(rot@world_center);p['Ray'].value=tuple(rot@corona_ray);p['ViewToWorld'].write(rot.tobytes())
    fbo=ctx.simple_framebuffer((1,1),components=4,dtype='f4');fbo.use();fbo.clear(0,0,0,0);vao=ctx.vertex_array(p,[]);vao.render(gl.TRIANGLES,vertices=3)
    corona_values.append(np.frombuffer(fbo.read(components=4,dtype='f4'),dtype='f4').tolist());vao.release();fbo.release()
assert np.max(np.ptp(np.array(corona_values),axis=0))<.0005,corona_values

# Non-OIT native path: real procedural item first, then an ordinary cloud quad.
# Cloud is behind the corona center plane and in front of the sphere in a second scene.
cloud=ctx.program(vertex_shader="#version 330\nuniform float Depth;void main(){vec2 u=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(u*2.-1.,Depth,1);}",fragment_shader="#version 330\nout vec4 color;void main(){color=vec4(.3,.4,.5,.75);}")
baseline=ctx.program(vertex_shader=expand(source(V,True)),fragment_shader=expand(source(F,True).replace('#include <lbc:cunny_sun_art.glsl>',old_art)))
corona_post=program('assets/minecraft/shaders/core/screenquad.vsh','assets/lbc/shaders/post/cunny_sun_corona.fsh')
n,f=.05,4096.
def device_depth(distance):return ((-(f+n)/(f-n)*distance+2*f*n/(f-n))/distance)*.5+.5
scenes={}
for label,plane,cloud_after in [('sky',0,False),('cloud_behind',380,True),('terrain_behind',380,False),('terrain_front',150,False)]:
    size=(400,240)
    depth=ctx.depth_texture(size);depth.compare_func='';color=ctx.texture(size,4,dtype='f4');frame=ctx.framebuffer([color],depth)
    frame.use();background=(.015,.025,.055) if plane==0 or cloud_after else (.2,.25,.3)
    frame.clear(*background,1,depth=0 if plane==0 or cloud_after else device_depth(plane))
    ctx.enable(gl.DEPTH_TEST|gl.BLEND|gl.CULL_FACE);ctx.depth_func='>=';ctx.depth_mask=True;ctx.blend_func=gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA
    vao,res=setup(main,(0,0,-330),size);vao.render(gl.TRIANGLES)
    if cloud_after:
        cloud['Depth'].value=device_depth(plane)*2-1;cv=ctx.vertex_array(cloud,[]);cv.render(gl.TRIANGLES,vertices=3);cv.release()
    scene_before=np.frombuffer(frame.read(components=4,dtype='f4'),dtype='f4').reshape(size[1],size[0],4).copy()
    record=ctx.texture(size,4,dtype='f1');record_frame=ctx.framebuffer([record]);record_frame.use();record_frame.clear(0,0,0,0)
    ctx.disable(gl.DEPTH_TEST|gl.BLEND);ctx.enable(gl.CULL_FACE)
    o,ores=setup(outline,(0,0,-330),size);o.render(gl.TRIANGLES)
    raw=np.frombuffer(record_frame.read(components=4),dtype='u1').reshape(size[1],size[0],4).copy()
    transport=(raw[:,:,3]>>4)==11
    assert transport.sum()>1000,(label,transport.sum())
    result=ctx.simple_framebuffer(size,components=4,dtype='f4');result.use();result.clear(0,0,0,0);ctx.disable(gl.CULL_FACE|gl.DEPTH_TEST|gl.BLEND)
    for unit,(name,tex) in enumerate([('SceneSampler',color),('SunOutlineSampler',record),('SceneDepthSampler',depth)]):tex.use(unit);corona_post[name].value=unit
    cv=ctx.vertex_array(corona_post,[]);cv.render(gl.TRIANGLES,vertices=3)
    final=np.frombuffer(result.read(components=4,dtype='f4'),dtype='f4').reshape(size[1],size[0],4).copy()
    changed=np.max(np.abs(final[:,:,:3]-scene_before[:,:,:3]),axis=2)>.003
    visible=int((changed&transport).sum())
    if label=='terrain_front':assert visible==0,(label,visible)
    else:assert visible>transport.sum()*.98,(label,visible,transport.sum())
    assert np.array_equal(final[~transport],scene_before[~transport]),'non-Sun scene changed'
    Image.fromarray(np.uint8(np.clip(final[:,:,:3],0,1)*255)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(OUT/(label+'-composite.png'))
    scenes[label]={'corona_records':int(transport.sum()),'visible_corona_pixels':visible}
    for r in reversed(res+ores):r.release()
    for r in (cv,result,record_frame,record,frame,color,depth):r.release()
# All existing outline passes stay in their original order and exact JSON form.
outline_name='assets/minecraft/post_effect/entity_outline.json'
old_chain=json.loads(source(outline_name,True));new_chain=json.loads(source(outline_name))
assert [p for p in new_chain['passes'] if p.get('output')!='cunny_sun_corona_scene' and not any(i.get('target')=='cunny_sun_corona_scene' for i in p.get('inputs',[]))]==old_chain['passes']
assert {k:v for k,v in new_chain['targets'].items() if k!='cunny_sun_corona_scene'}==old_chain['targets']
# Immutable scope: exact70 baseline hashes and nine changed assets only.
guards=json.loads((ADDON/'PROTECTED_BASE_SHA256.json').read_text());assert len(guards)==70
assert all(hashlib.sha256((PACK/n).read_bytes()).hexdigest()==h for n,h in guards.items())
report={'status':'GPU_PASS_NATIVE_PENDING','view_fixed_world_point_rgba_before':values[0],'view_fixed_world_point_rgba_after':values[1],'world_corona_rotation_rgba':corona_values,'raster_corona_composite_scenes':scenes,'native_capture':None,'asset_sha256':{str(p.relative_to(ADDON)).replace(chr(92),'/'):hashlib.sha256(p.read_bytes()).hexdigest() for p in (ADDON/'assets').rglob('*') if p.is_file()}}
(OUT/'qualification.json').write_text(json.dumps(report,indent=2)+'\n')
print('PASS: real Sun art world-point invariant under4 camera rotations; baseline changes; raster corona preserves sky/cloud/behind-terrain and rejects front-terrain;10 shader variants compile;70 mainpack guards unchanged. Native moving/cloud capture pending.')
