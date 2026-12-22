"""Convert the attributed Staunton STL sources to vanilla cuboids and render them.

Run from the repository root with Python, numpy, scipy, trimesh and Pillow.
Only writes the chessroom addon. No game/client/world is started.
"""
from pathlib import Path
import json
import math
import hashlib
import numpy as np
import trimesh
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'resourcepack_template/updates/chessroom_2026_12_22'
NAMES = ['pawn', 'rook', 'knight', 'bishop', 'queen', 'king']
PITCH = 0.75
FACES = {
    'west': ([0, 4, 7, 3], [-1, 0, 0]),
    'east': ([1, 2, 6, 5], [1, 0, 0]),
    'down': ([0, 1, 5, 4], [0, -1, 0]),
    'up': ([3, 7, 6, 2], [0, 1, 0]),
    'north': ([0, 3, 2, 1], [0, 0, -1]),
    'south': ([4, 5, 6, 7], [0, 0, 1]),
}


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')) + '\n', encoding='utf8')


def greedy_boxes(cells):
    """Partition occupied voxels into nonoverlapping solid axis-aligned boxes."""
    remaining = cells.copy()
    boxes = []
    while remaining.any():
        x, y, z = np.argwhere(remaining)[0]
        xe = x + 1
        while xe < cells.shape[0] and remaining[xe, y, z]:
            xe += 1
        ze = z + 1
        while ze < cells.shape[2] and remaining[x:xe, y, ze].all():
            ze += 1
        ye = y + 1
        while ye < cells.shape[1] and remaining[x:xe, ye, z:ze].all():
            ye += 1
        remaining[x:xe, y:ye, z:ze] = False
        boxes.append(((x, y, z), (xe, ye, ze)))
    return boxes


def build():
    models, receipts = {}, {}
    for name in NAMES:
        source = OUT / 'source' / (name.title() + '.STL')
        mesh = trimesh.load(source)
        original_bounds = mesh.bounds.copy()
        # AABB center coincides with the circular foot center in these sources.
        center = (original_bounds[0] + original_bounds[1]) / 2
        mesh.apply_translation([-center[0], -original_bounds[0, 1], -center[2]])
        mesh.apply_scale(32 / 78)
        if name == 'knight':
            # Source muzzle points -Z; model forward is +Z, into white's board.
            mesh.apply_transform(trimesh.transformations.rotation_matrix(math.pi, [0, 1, 0]))
        vox = mesh.voxelized(pitch=PITCH).fill()
        cells = vox.matrix
        lo = vox.transform[:3, 3] - PITCH / 2
        elements = []
        for start, end in greedy_boxes(cells):
            a, b = lo + np.array(start) * PITCH, lo + np.array(end) * PITCH
            # Clip only the half voxel beyond the original base and king top.
            a[1], b[1] = max(0, a[1]), min(32, b[1])
            a[[0, 2]] += 8
            b[[0, 2]] += 8
            faces = {}
            for face, (_, normal) in FACES.items():
                axis = next(i for i, n in enumerate(normal) if n)
                plane = start[axis] - 1 if normal[axis] < 0 else end[axis]
                slices = [slice(start[i], end[i]) for i in range(3)]
                slices[axis] = plane
                if 0 <= plane < cells.shape[axis] and cells[tuple(slices)].all():
                    continue
                faces[face] = {'uv': [0, 0, 16, 16], 'texture': '#ceramic'}
            if faces and b[1] > a[1]:
                elements.append({'from': a.tolist(), 'to': b.tolist(), 'faces': faces})
        for color in ['white', 'black']:
            key = color + '_' + name
            model = {
                'ambientocclusion': True,
                'textures': {'ceramic': 'skywars2:item/chess/' + color + '_ceramic',
                             'particle': 'skywars2:item/chess/' + color + '_ceramic'},
                'display': {
                    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 8, 0], 'scale': [1, 1, 1]},
                    'gui': {'rotation': [20, 35, 0], 'translation': [0, -2, 0], 'scale': [.4, .4, .4]},
                    'ground': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [.25, .25, .25]},
                }, 'elements': elements}
            write_json(OUT / 'assets/skywars2/models/item/chess' / (key + '.json'), model)
            write_json(OUT / 'assets/skywars2/items/chess' / (key + '.json'),
                       {'model': {'type': 'minecraft:model', 'model': 'skywars2:item/chess/' + key}})
            models[key] = model
        receipts[name] = {'source_sha256': hashlib.sha256(source.read_bytes()).hexdigest(),
                          'source_bounds': original_bounds.tolist(), 'source_watertight': mesh.is_watertight,
                          'occupied_voxels': int(cells.sum()), 'cuboids': len(elements),
                          'faces': sum(len(e['faces']) for e in elements),
                          'bounds': [np.min([e['from'] for e in elements], axis=0).tolist(),
                                     np.max([e['to'] for e in elements], axis=0).tolist()]}
        print(name, receipts[name], flush=True)
    texdir = OUT / 'assets/skywars2/textures/item/chess'
    texdir.mkdir(parents=True, exist_ok=True)
    for color, rgb in [('white', (230, 225, 210)), ('black', (65, 72, 85))]:
        # Neutral matte ceramic: no fake emissive/specular or unsupported PBR.
        Image.new('RGB', (16, 16), rgb).save(texdir / (color + '_ceramic.png'))
    write_json(OUT / 'verification.json', {'pitch_model_units': PITCH, 'source_scale': 32/78,
                                         'external_display_scale': 1.25, 'pieces': receipts})
    return models


def box_vertices(a, b):
    x, y, z = a
    X, Y, Z = b
    return np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],
                     [x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]])


def validate():
    models = {}
    for path in (OUT / 'assets/skywars2/models/item/chess').glob('*.json'):
        model = json.loads(path.read_text(encoding='utf8'))
        elements = model['elements']
        assert len(elements) <= 150
        assert sum(len(e['faces']) for e in elements) <= 600
        assert model['display']['fixed']['translation'] == [0, 8, 0]
        for element in elements:
            assert all(-16 <= v <= 32 for v in element['from'] + element['to'])
            assert all(a < b for a, b in zip(element['from'], element['to']))
            assert 'rotation' not in element
        for axis in [0, 2]:
            assert abs(min(e['from'][axis] for e in elements)
                       + max(e['to'][axis] for e in elements) - 16) < 1e-8
        assert min(e['from'][1] for e in elements) == 0
        for texture in model['textures'].values():
            ns, identifier = texture.split(':')
            assert (OUT / 'assets' / ns / 'textures' / (identifier + '.png')).is_file()
        definition = json.loads((OUT / 'assets/skywars2/items/chess' / path.name).read_text())
        assert definition['model']['model'] == 'skywars2:item/chess/' + path.stem
        models[path.stem] = model
    assert len(models) == 12
    multiplicity = {'pawn':16, 'rook':4, 'knight':4, 'bishop':4, 'queen':2, 'king':2}
    cuboids = sum(len(models['white_' + k]['elements']) * n for k,n in multiplicity.items())
    quads = sum(sum(len(e['faces']) for e in models['white_' + k]['elements']) * n
                for k,n in multiplicity.items())
    write_json(OUT / 'validation.json', {'passed': True, 'models': len(models),
               'whole_army_cuboids': cuboids, 'whole_army_baked_quads': quads,
               'whole_army_triangles': quads*2,
               'checks': ['bounds', 'center_XZ_8_8', 'base_Y_0', 'fixed_transform',
                          'model_references', 'textures', '150_elements_600_quads_budget'],
               'gpu_frame_timing_measured': False})
    return models


def render(models, sheet=False):
    """Orthographic z-buffer rendering of the actual exported JSON cuboids."""
    W, H = (1600, 1000) if sheet else (1600, 1300)
    image = np.zeros((H, W, 3), dtype=np.uint8)
    image[:] = (77, 82, 91) if sheet else (30, 35, 44)
    depth = np.full((H, W), -np.inf)
    right = np.array([.78, 0, -.626])
    forward = np.array([.626, 0, .78])
    up = np.array([-forward[0]*.63, .777, -forward[2]*.63])
    eye = np.cross(right, up)
    scale = 68 if sheet else 59
    def project(vertices):
        return np.stack((W/2 + vertices @ right * scale,
                         H*(.52 if sheet else .49) - vertices @ up * scale,
                         vertices @ eye), axis=1)
    def triangle(v, rgb):
        x0 = max(0, math.floor(v[:,0].min())); x1 = min(W-1, math.ceil(v[:,0].max()))
        y0 = max(0, math.floor(v[:,1].min())); y1 = min(H-1, math.ceil(v[:,1].max()))
        if x1 < x0 or y1 < y0: return
        xx, yy = np.meshgrid(np.arange(x0,x1+1)+.5, np.arange(y0,y1+1)+.5)
        a,b,c = v
        den = (b[1]-c[1])*(a[0]-c[0]) + (c[0]-b[0])*(a[1]-c[1])
        if abs(den)<1e-10: return
        u=((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/den
        w=((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/den
        t=1-u-w
        dd=u*a[2]+w*b[2]+t*c[2]
        dest=depth[y0:y1+1,x0:x1+1]
        mask=(u>=-1e-7)&(w>=-1e-7)&(t>=-1e-7)&(dd>dest)
        dest[mask]=dd[mask]
        image[y0:y1+1,x0:x1+1][mask]=rgb
    light = np.array([-.3, .88, -.4]); light /= np.linalg.norm(light)
    def box(a,b,rgb, face_names=FACES, rotate=False, offset=None):
        vertices=box_vertices(a,b)
        if rotate: vertices[:,[0,2]] *= -1
        if offset is not None: vertices += offset
        projected=project(vertices)
        for face in face_names:
            indices, normal=FACES[face]
            normal=np.array(normal, dtype=float)
            if rotate: normal[[0,2]] *= -1
            if normal @ eye <= 0: continue
            strength=.58+.42*max(0,normal@light)
            shade=np.clip(np.array(rgb)*strength,0,255).astype(np.uint8)
            q=projected[indices]
            triangle(q[[0,1,2]],shade); triangle(q[[0,2,3]],shade)
    if not sheet:
        box([-8.4,-.28,-8.4],[8.4,-.04,8.4],(87,58,37))
        for x in range(8):
            for z in range(8):
                box([x*2-8,-.04,z*2-8], [x*2-6,0,z*2-6],
                    (202,185,151) if (x+z)%2 else (86,101,99))
    placements=[]
    if sheet:
        for row,color in enumerate(['white','black']):
            for col,name in enumerate(NAMES):
                # Align the six pieces along the image horizontal basis.
                position=right*((col-2.5)*3.2)+forward*((row-.5)*5)
                placements.append((color+'_'+name,position,False))
    else:
        back=['rook','knight','bishop','queen','king','bishop','knight','rook']
        for color,rank,pawns in [('white',0,1),('black',7,6)]:
            for file,name in enumerate(back):
                placements.append((color+'_'+name,np.array([file*2-7,0,rank*2-7]),color=='black'))
                placements.append((color+'_pawn',np.array([file*2-7,0,pawns*2-7]),color=='black'))
    for key,position,rotate in placements:
        rgb=(230,225,210) if key.startswith('white') else (65,72,85)
        for element in models[key]['elements']:
            a=(np.array(element['from'])-np.array([8,0,8]))/16*1.25
            b=(np.array(element['to'])-np.array([8,0,8]))/16*1.25
            box(a,b,rgb,element['faces'],rotate,position)
    result=Image.fromarray(image)
    draw=ImageDraw.Draw(result)
    draw.text((35,25),'STAUNTON / Minecraft cuboid export / actual model geometry',fill=(235,235,230))
    draw.text((35,47),'Software orthographic preview; vanilla flat shading; not an in-game screenshot',fill=(170,180,190))
    if sheet:
        for col,name in enumerate(NAMES):
            p=right*((col-2.5)*3.2)+forward*(-2.5)
            xy=project(np.array([p]))[0]
            draw.text((int(xy[0])-20,int(xy[1])+20),name,fill=(240,240,235))
    path=OUT / ('preview_pieces.png' if sheet else 'preview_board.png')
    result.save(path)
    print(path,flush=True)


if __name__ == '__main__':
    build()
    models=validate()
    render(models)
    render(models, sheet=True)
