"""Validate displayed bounds, outward faces, and exact solid unions of the exported models."""
from build_chess_astra import OUT, PACK, ROOT, TOP, FACES, PALETTES, save, sha
from pathlib import Path
import json
import numpy as np
from PIL import Image
from scipy.spatial.transform import Rotation
import trimesh
import moderngl as gl
from chessroom_models import box_vertices, FACES as QUAD

RESULT = ROOT/'build/verification/chess-astra-2026-12-22'
ASSETS = OUT/'assets/skywars2'


def read(path):
    return json.loads(path.read_text(encoding='utf8'))


class Coverage:
    """For a closed shell, both culling directions cover the same set of pixels."""
    def __init__(self):
        self.ctx=gl.create_standalone_context(require=330)
        self.ctx.enable_only(gl.CULL_FACE)
        self.frame=self.ctx.simple_framebuffer((256,256),components=1)
        self.frame.use()
        self.prog=self.ctx.program(
            vertex_shader='#version 330\nin vec3 p; void main(){gl_Position=vec4(p,1);}',
            fragment_shader='#version 330\nout float v; void main(){v=1;}')

    def check(self, key, meshes):
        shell=trimesh.util.concatenate(meshes)
        centered=shell.vertices-shell.bounds.mean(axis=0)
        vertices=centered/np.max(np.linalg.norm(centered,axis=1))*.94
        vb=self.ctx.buffer(reserve=vertices.size*4)
        ib=self.ctx.buffer(shell.faces.astype('u4').tobytes())
        vao=self.ctx.simple_vertex_array(self.prog,vb,'p',index_buffer=ib)
        samples=0
        for pitch in (-55,-15,0,20,45,75):
            for yaw in range(0,360,30):
                rot=Rotation.from_euler('yx',[yaw,pitch],degrees=True)
                vb.write(rot.apply(vertices).astype('f4').tobytes())
                buffers=[]
                for cull in ('front','back'):
                    self.ctx.cull_face=cull
                    self.frame.clear()
                    vao.render(gl.TRIANGLES)
                    buffers.append(np.frombuffer(self.frame.read(components=1),dtype='u1'))
                mismatch=np.count_nonzero(buffers[0]!=buffers[1])
                pixels=np.count_nonzero(buffers[0])
                assert pixels>100 and mismatch==0,(key,pitch,yaw,mismatch,pixels)
                samples+=pixels
        for r in (vao,ib,vb):
            r.release()
        return dict(views=72,pixels=int(samples),front_back_coverage_mismatches=0)


def geometry(key,coverage):
    item = read(ASSETS/f'items/chess/{key}.json')
    assert item == {'model':{'type':'minecraft:model','model':'skywars2:item/chess/'+key}}
    model = read(ASSETS/f'models/item/chess/{key}.json')
    tex = 'skywars2:item/chess_astra/'+key
    assert model['textures'] == {'paint':tex,'particle':tex}
    path = ASSETS/f'textures/item/chess_astra/{key}.png'
    assert Image.open(path).convert('RGBA').getchannel('A').getextrema()==(255,255)
    if key!='selection_arrow':
        assert model['display']=={**model['display'],'fixed':{'translation':[0,8,0]}}
    meshes=[]
    for box in model['elements']:
        a,b = np.array(box['from']),np.array(box['to'])
        assert np.all(a<b) and np.min(a)>=-16 and np.max(b)<=32
        vertices = box_vertices(a,b).astype(float)
        if 'rotation' in box:
            rot = box['rotation']
            pivot = np.array(rot['origin'])
            matrix = Rotation.from_euler('xyz',[rot.get(k,0) for k in 'xyz'],degrees=True)
            vertices = pivot + matrix.apply(vertices-pivot)
        assert set(box['faces'])==set(FACES)
        tris=[]
        for face,props in box['faces'].items():
            u,v,U,V = props['uv']
            assert 0<=u<U<=16 and 0<=v<V<=16 and props['texture']=='#paint'
            i,j,k,m = QUAD[face][0]
            tris.extend([(i,j,k),(i,k,m)])
        mesh = trimesh.Trimesh(vertices, tris, process=False)
        assert mesh.is_volume and mesh.euler_number==2
        meshes.append(mesh)
    union = trimesh.boolean.union(meshes,engine='manifold')
    assert union.is_volume and union.euler_number==2 and union.body_count==1, (key,union)
    lo,hi = union.bounds
    if key!='selection_arrow':
        name = key.split('_')[1]
        assert abs(lo[1])<1e-6 and abs(hi[1]-TOP[name])<1e-6,(key,lo,hi)
        assert np.max(np.abs(union.vertices[:,[0,2]]-8))*1.25/16 < 1,(key,lo,hi)
    return dict(coverage=coverage.check(key,meshes),boxes=len(meshes),native_quads=len(meshes)*6,
                world_height=(hi[1]-lo[1])*(1 if key=='selection_arrow' else 1.25)/16,
                bounds=[lo.tolist(),hi.tolist()],union_volume=union.volume,
                watertight=union.is_watertight,consistent_winding=union.is_winding_consistent)


def palette_audit():
    palette = read(OUT/'PALETTES.json')
    assert palette==json.loads(json.dumps(PALETTES))
    results={}
    for side,ramps in palette.items():
        assert all(1<=len(colors)<=6 for colors in ramps.values())
        allowed = {color for colors in ramps.values() for color in colors}
        assert len(allowed)==sum(map(len,ramps.values()))
        pieces={}
        for name in TOP:
            path=ASSETS/f'textures/item/chess_astra/{side}_{name}.png'
            with Image.open(path) as image:
                assert image.mode=='RGB'
                histogram={'#%02x%02x%02x'%rgb:n for n,rgb in image.getcolors(65536)}
                assert set(histogram)<=allowed,(path,set(histogram)-allowed)
                assert sum(histogram.values())==128*128
                pieces[name]=dict(sha256=sha(path),pixels_by_rgb=histogram)
        used = set().union(*(set(row['pixels_by_rgb']) for row in pieces.values()))
        assert used==allowed,(side,allowed-used)
        results[side]=dict(ramps=ramps,pieces=pieces,total_colors=len(used))
    save(RESULT/'palette.json',results)


def verify():
    palette_audit()
    receipt={}
    coverage=Coverage()
    for path in sorted((ASSETS/'models/item/chess').glob('*.json')):
        receipt[path.stem] = geometry(path.stem,coverage)
        print(path.stem,receipt[path.stem]['native_quads'],receipt[path.stem]['world_height'])
    counts = dict(pawn=8,knight=2,bishop=2,rook=2,king=1,queen=1)
    total = sum(receipt[c+'_'+n]['native_quads']*k for n,k in counts.items() for c in ('black','white'))
    assert total<=1500 and len(receipt)==13
    print('Army quads',total)
    base = read(OUT/'AUTHOR_BASE_SHA256.json')
    for key,value in base.items():
        p=Path(key.replace(chr(92),'/'))
        assert sha(PACK/p)==value or ((OUT/p).is_file() and sha(PACK/p)==sha(OUT/p)),key
    assets={str(p.relative_to(OUT)):sha(p) for p in (OUT/'assets').rglob('*') if p.is_file()}
    assert len(assets)==39
    approved=read(OUT/'ASSET_SHA256.json')
    assert {k.replace(chr(92),'/'):v for k,v in approved.items()}=={
        k.replace(chr(92),'/'):v for k,v in assets.items()}
    save(RESULT/'geometry.json',dict(gpu=coverage.ctx.info["GL_RENDERER"],models=receipt,army_native_quads=total,army_triangles=total*2,assets=assets))


if __name__=='__main__':
    verify()
