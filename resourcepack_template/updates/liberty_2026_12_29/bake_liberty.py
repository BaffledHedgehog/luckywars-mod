"""Bake Metron3D's CC BY 4.0 Statue of Liberty scan into one 100-block item.
Run with the GLB and the path to the pack's gingerbread_gallery.png.
Requires numpy, scipy, fast-simplification 0.2 and Pillow.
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

def bake(pts,faces,photo,assets):
    pts = orient(pts)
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
    atlas = np.full((1024,1024,4),255,dtype=np.uint8)
    pixels = np.asarray(Image.open(photo).convert('RGB'))
    assert pixels.shape == (1254,1254,3)
    atlas[640:,:384,:3] = pixels[408:792,408:792]
    pos = np.rint((pts+[25,0,25])*[1310.7,655.35,1310.7]).astype('u2')
    normals = np.rint(smooth*127+128).astype('u1')
    elements = []
    # Each face is an independent triangle, with the last point repeated.
    # The tiny carriers are never seen. Each UV lands at an exact pixel centre.
    for i,face in enumerate(faces):
        x,y = i%128*8,i//128*6
        assert y+6<=640
        for k,(dx,dy) in enumerate(((0,0),(0,3),(4,3),(4,0))):
            j=min(k,2)
            v=pos[face[j]]
            u,t=x+dx,y+dy
            atlas[t,u,:3]=[35,59,211]
            atlas[t,u+1,:3]=[u&255,t&255,(u>>8)*4+(t>>8)]
            atlas[t,u+2,:3]=v>>8
            atlas[t,u+3,:3]=v&255
            atlas[t+1,u,:3]=normals[i,j]
        if i%6==0:
            elements.append({'from':[7.9999]*3,'to':[8.0001]*3,'shade':False,'faces':{}})
        uv=[(x+.5)/64,(y+.5)/64,(x+4.5)/64,(y+3.5)/64]
        elements[-1]['faces'][('up','east','south','west','down','north')[i%6]]={'texture':'#data','uv':uv,'tintindex':0}
    key='gingerbread_liberty'
    sprite='skywars2:item/'+key
    def output(folder,ext):
        p=assets/'skywars2'/folder/(key+ext)
        p.parent.mkdir(parents=True,exist_ok=True)
        return p
    def write(folder,obj):
        output(folder,'.json').write_text(json.dumps(obj,separators=(',',':'))+'\n','utf8')
    Image.fromarray(atlas).save(output('textures/item','.png'))
    write('models/item',dict(ambientocclusion=False,textures={'data':sprite,'particle':sprite},elements=elements))
    write('items',{'model':{'type':'minecraft:model','model':sprite,'tints':[{'type':'minecraft:constant','value':0xfa2d91}]}})
    print(len(elements),len(faces),pts.min(0),pts.max(0))

if __name__=='__main__':
    bake(*scan(Path(sys.argv[1])),Path(sys.argv[2]),Path(__file__).parent/'assets')
