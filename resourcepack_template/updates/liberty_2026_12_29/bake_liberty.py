"""Bake Metron3D's CC BY 4.0 Statue of Liberty scan into one 100-block item.
Run with the GLB and the path to the pack's gingerbread_gallery.png.
Requires numpy, fast-simplification 0.2 and Pillow.
"""
import json, struct, sys, hashlib
from pathlib import Path
import fast_simplification
import numpy as np
from PIL import Image

def scan(path):
    data = path.read_bytes()
    assert hashlib.md5(data).hexdigest() == '111e13bc48e88142f6566f54ee8963ef'
    end = 20 + struct.unpack_from('<I', data, 12)[0]
    meta = json.loads(data[20:end])
    def array(i):
        acc = meta['accessors'][i]
        buf = meta['bufferViews'][acc['bufferView']]
        cols = {'VEC3':3,'SCALAR':1}[acc['type']]
        typ = {5126:'<f4',5125:'<u4'}[acc['componentType']]
        start = end+8+buf.get('byteOffset',0)+acc.get('byteOffset',0)
        return np.frombuffer(data, typ, acc['count']*cols, start).reshape(-1,3)
    vertices, triangles, count = [], [], 0
    for m in meta['meshes']:
        p = m['primitives'][0]
        v = array(p['attributes']['POSITION'])
        vertices.append(v)
        triangles.append(array(p['indices'])+count)
        count += len(v)
    pts,inv = np.unique(np.concatenate(vertices),axis=0,return_inverse=True)
    faces = inv.reshape(-1)[np.concatenate(triangles)].astype(np.int32)
    pts = pts[:,[0,2,1]].astype(float)
    pts[:,2] *= -1
    pts,faces = fast_simplification.simplify(pts,faces,target_count=12480,agg=7)
    pts[:,1] -= pts[:,1].min()
    pts *= 100/pts[:,1].max()
    foot = pts[pts[:,1] < 4]
    pts[:,[0,2]] -= ((foot.min(0)+foot.max(0))/2)[[0,2]]
    return pts,faces


def orient(pts):
    # The scanned plinth is slightly tilted. Rotate it upright before scaling.
    up = np.array([.011,-.080,1.])
    up /= np.linalg.norm(up)
    forward = np.cross([1,0,0],up)
    forward /= np.linalg.norm(forward)
    pts = pts @ np.array([np.cross(up,forward),up,forward]).T
    pts[:,1] -= pts[:,1].min()
    pts *= 100/pts[:,1].max()
    foot = pts[pts[:,1]<4]
    pts[:,[0,2]] -= ((foot.min(0)+foot.max(0))/2)[[0,2]]
    return pts

def carriers(faces, smooth, directions):
    # A carrier quad is emitted as triangles ABC and CDA. Share the vertices
    # on AC only across a smooth edge. Creases need independent normals.
    edges = {}
    candidates = []
    for i, face in enumerate(faces):
        for j in range(3):
            a, c = face[j], face[j-1]
            edges[c, a] = i, j
            if (a, c) in edges:
                other, k = edges[a, c]
                score = np.dot(directions[i], directions[other])
                if score > .93 and min(np.dot(smooth[i,j], smooth[other,k-1]),
                                       np.dot(smooth[i,j-1], smooth[other,k])) > .98:
                    candidates.append((score, i, j, other, k))
    used = set()
    for _, i, j, other, k in sorted(candidates, reverse=True):
        if i not in used and other not in used:
            used.update((i, other))
            yield ((i, j), (i, (j+1)%3), (i, j-1), (other, (k+1)%3))
    for i in range(len(faces)):
        if i not in used:
            yield ((i, 0), (i, 1), (i, 2), (i, 2))


def bake(pts,faces,photo,assets):
    # Keep the original plinth centre and scale while simplifying the final
    # upright mesh. Re-anchor the two extrema for the 100-block shader range.
    pts,faces = fast_simplification.simplify(orient(pts), faces, target_count=3200, agg=7)
    pts[:,1] -= pts[:,1].min()
    pts[:,1] *= 100/pts[:,1].max()
    assert np.abs(pts[:,[0,2]]).max()<25
    a,b,c = pts[faces].transpose(1,0,2)
    norm = np.cross(b-a,c-a)
    unit = lambda n: n / np.maximum(1e-10,np.linalg.norm(n,axis=-1,keepdims=True))
    vn = np.zeros_like(pts)
    for i in range(3):
        np.add.at(vn,faces[:,i],unit(norm))
    vn = unit(vn)
    smooth = unit(vn[faces]*.84+unit(norm)[:,None,:]*.16)
    align = (vn[faces]*unit(norm)[:,None,:]).sum(2)
    smooth[align<.45] = np.broadcast_to(unit(norm)[:,None,:],smooth.shape)[align<.45]
    # The bottom left stores a lossless patch of the pack's photo texture.
    atlas = np.full((512,512,3),255,dtype=np.uint8)
    pixels = np.asarray(Image.open(photo).convert('RGB'))
    assert pixels.shape == (1254,1254,3)
    atlas[128:,:384] = pixels[408:792,408:792]
    pos = np.rint((pts+[25,0,25])*[1310.7,655.35,1310.7]).astype('u2')
    normals = np.rint(smooth*127+128).astype('u1')
    elements = []
    # 8x4 cells above and to the right of the photograph, with a 16px
    # gutter. Keep the existing item shader's virtual photo centre (192,832).
    slots = [(x,y) for y in range(0,512,4) for x in range(0,512,8)
             if y < 112 or x >= 400]
    quads = list(carriers(faces, smooth, unit(norm)))
    assert len(quads) <= len(slots), 'Liberty carriers overflow atlas'
    assert sum(1 + (q[2] != q[3]) for q in quads) == len(faces)
    for i,quad in enumerate(quads):
        x,y = slots[i]
        for (tri,j),(dx,dy) in zip(quad,((0,0),(0,2),(4,2),(4,0))):
            v=pos[faces[tri,j]]
            u,t=x+dx,y+dy
            atlas[t,u]=[35,59,211]
            atlas[t,u+1]=[u&255,t&255,(u>>8)*4+((t+512)>>8)]
            atlas[t,u+2]=v>>8
            atlas[t,u+3]=v&255
            atlas[t+1,u]=normals[tri,j]
        if i%6==0:
            elements.append({'from':[7.9999]*3,'to':[8.0001]*3,'shade':False,'faces':{}})
        uv=[(x+.5)/32,(y+.5)/32,(x+4.5)/32,(y+2.5)/32]
        elements[-1]['faces'][('up','east','south','west','down','north')[i%6]]={'texture':'#data','uv':uv,'tintindex':0}
    key='gingerbread_liberty'
    sprite='skywars2:item/'+key
    def output(folder,ext):
        p=assets/'skywars2'/folder/(key+ext)
        p.parent.mkdir(parents=True,exist_ok=True)
        return p
    def write(folder,obj):
        output(folder,'.json').write_text(json.dumps(obj,separators=(',',':'))+'\n','utf8')
    Image.fromarray(atlas).save(output('textures/item','.png'), optimize=True)
    write('models/item',dict(ambientocclusion=False,textures={'data':sprite,'particle':sprite},elements=elements))
    write('items',{'model':{'type':'minecraft:model','model':sprite,'tints':[{'type':'minecraft:constant','value':0xfa2d91}]}})
    print(len(elements),len(quads),len(faces),pts.min(0),pts.max(0))

if __name__=='__main__':
    bake(*scan(Path(sys.argv[1])),Path(sys.argv[2]),Path(__file__).parent/'assets')
