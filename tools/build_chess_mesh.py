"""Original STL surface -> native rotated planar triangle carriers, never voxels."""
from pathlib import Path
import json, hashlib, math, shutil
import numpy as np
import trimesh
from scipy.spatial.transform import Rotation
from PIL import Image

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'resourcepack_template/updates/chess_mesh_2026_12_22'
SOURCE=ROOT/'resourcepack_template/updates/chessroom_2026_12_22/source'
PACK=Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8')
HEIGHTS=dict(pawn=1.435546875,rook=1.611328125,knight=1.904296875,bishop=1.904296875,queen=2.197265625,king=2.5)
TINT=(253<<16)+(19<<8)+247
def write(p,x):
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text(json.dumps(x,separators=(',',':'))+'\n',encoding='utf8')
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def build():
    receipts={}
    for name,height in HEIGHTS.items():
        mesh=trimesh.load(SOURCE/(name.title()+'.STL'))
        original=mesh.bounds.copy(); center=original.mean(axis=0)
        mesh.apply_translation([-center[0],-original[0,1],-center[2]])
        mesh.apply_scale(32/78)
        if name=='knight':mesh.apply_transform(trimesh.transformations.rotation_matrix(math.pi,[0,1,0]))
        # Average original surface vertices; no occupancy volumes or cuboids.
        original_vertices=mesh.vertices.copy();original_faces=mesh.faces.copy();pitch=.65
        while True:
            _,inverse=np.unique(np.floor(original_vertices/pitch).astype('i4'),axis=0,return_inverse=True)
            counts=np.bincount(inverse)
            verts=np.column_stack([np.bincount(inverse,weights=original_vertices[:,a])/counts for a in range(3)])
            candidate=trimesh.Trimesh(vertices=verts,faces=inverse[original_faces],process=False)
            candidate.update_faces(candidate.nondegenerate_faces());candidate.update_faces(candidate.unique_faces());candidate.remove_unreferenced_vertices()
            if len(candidate.faces)<=1400:mesh=candidate;break
            pitch+=.05
        # Retain exact server animation heights and the source circular foot center.
        mesh.vertices[:,1]-=mesh.bounds[0,1]
        mesh.vertices[:,1]*=(height*16/1.25)/mesh.bounds[1,1]
        mesh.vertices[:,[0,2]]+=8
        vn=mesh.vertex_normals.copy()
        light=np.array([-.45,.85,-.35]);light/=np.linalg.norm(light)
        smooth=.37+.63*np.maximum(0,vn@light)
        triangles=[]
        for face in mesh.faces:
            v=mesh.vertices[face]; vals=smooth[face]
            # Longest edge guarantees that the altitude foot lies inside it.
            edges=[np.linalg.norm(v[(i+1)%3]-v[(i+2)%3]) for i in range(3)]
            i=int(np.argmax(edges)); a,b,c=v[(i+1)%3],v[(i+2)%3],v[i]
            sa,sb,sc=vals[(i+1)%3],vals[(i+2)%3],vals[i]
            t=np.dot(c-a,b-a)/np.dot(b-a,b-a); foot=a+t*(b-a); sf=sa+t*(sb-sa)
            normal=np.cross(b-a,c-a);normal/=np.linalg.norm(normal)
            e1=b-a;e2=c-foot;w=np.linalg.norm(e1);h=np.linalg.norm(e2)
            if min(w,h)<1e-5:continue
            e1/=w;e2/=h
            sign=-1 if a[0]+w>32 or a[1]+h>32 else 1
            mat=np.column_stack((e1*sign,e2*sign,normal))
            angles=Rotation.from_matrix(mat).as_euler('xyz',degrees=True)
            start=a.copy();endpos=a.copy();endpos[:2]+=sign*np.array([w,h])
            lo=np.minimum(start,endpos);hi=np.maximum(start,endpos)
            assert np.all(lo>=-16) and np.all(hi<=32),(name,lo,hi)
            triangles.append((lo,hi,a,angles,sign,[sa,sb,sc],t))
        side=math.ceil(math.sqrt(len(triangles)));size=side*16
        for color,code in [('white',41),('black',42)]:
            image=Image.new('RGBA',(size,size),(0,0,0,255)); pix=image.load();elements=[]
            for k,(lo,hi,origin,angles,sign,shade,t) in enumerate(triangles):
                x,y=k%side*16,k//side*16
                # UV endpoints are exact texel centers, safe from atlas bleeding.
                # Four samples carry smooth vertex light; two adjacent sentinels
                # and the explicit item tint scope this protocol to chess only.
                top_left=shade[2]-t*(shade[1]-shade[0])
                values=[top_left,shade[0],shade[1],top_left+shade[1]-shade[0]]
                for corner,(dx,dy) in enumerate([(2,2),(2,12),(9,12),(9,2)]):
                    pix[x+dx,y+dy]=(round(np.clip(values[corner],0,1)*255),[17,67,127,193][corner],code,255)
                    pix[x+dx+1,y+dy]=(93,27,211,255)
                    pix[x+dx+2,y+dy]=(19,241,71,255)
                    import struct
                    word=struct.pack('<f',float(t))
                    pix[x+dx+3,y+dy]=(*word[:3],255)
                    pix[x+dx+4,y+dy]=(word[3],109,181,255)
                uv=[(x+2.5)/size*16,(y+2.5)/size*16,(x+9.5)/size*16,(y+12.5)/size*16]
                if sign<0:uv=[uv[2],uv[3],uv[0],uv[1]]
                elements.append({'from':lo.tolist(),'to':hi.tolist(),'rotation':dict(origin=origin.tolist(),x=float(angles[0]),y=float(angles[1]),z=float(angles[2])),
                    'faces':{'south':{'uv':uv,'texture':'#mesh','tintindex':0}}})
            texture=f'skywars2:item/chess_mesh/{color}_{name}'
            p=OUT/f'assets/skywars2/textures/item/chess_mesh/{color}_{name}.png';p.parent.mkdir(parents=True,exist_ok=True);image.save(p)
            key=color+'_'+name
            write(OUT/f'assets/skywars2/models/item/chess/{key}.json',{'ambientocclusion':False,'textures':{'mesh':texture,'particle':texture},'display':{'fixed':{'translation':[0,8,0],'scale':[1,1,1]},'gui':{'rotation':[20,35,0],'translation':[0,-2,0],'scale':[.4,.4,.4]}},'elements':elements})
            write(OUT/f'assets/skywars2/items/chess/{key}.json',{'model':{'type':'minecraft:model','model':'skywars2:item/chess/'+key,'tints':[{'type':'minecraft:constant','value':TINT}]}})
        receipts[name]={'source_sha256':sha(SOURCE/(name.title()+'.STL')),'source_triangles':len(mesh.faces),'native_triangle_planes':len(triangles),'surface_cluster_pitch':pitch,'native_height':height,'bounds':mesh.bounds.tolist()}
        print(name,len(triangles),flush=True)
    write(OUT/'geometry.json',receipts)
    shutil.copyfile(SOURCE/'LICENSE-MIT.txt',OUT/'LICENSE-MIT.txt')

def shaders():
    names=['assets/minecraft/shaders/core/'+n for n in ['item.vsh','item.fsh','rendertype_outline.vsh','rendertype_outline.fsh']]
    write(OUT/'AUTHOR_BASE_SHA256.json',{n:sha(PACK/n) for n in names})
    for n in names:
        text=(PACK/n).read_text(encoding='utf8')
        if n.endswith('item.vsh'):
            text=text.replace('void main() {','#include <lbc:chess_mesh.glsl>\nvoid main() {',1)
            anchor='    if(lbc_sun_sprite(Sampler0,UV0)) {'
            text=text.replace(anchor,'''    vec4 chessData;float chessSkew;
    if(lbc_chess_vertex(Sampler0,UV0,Color,chessData,chessSkew)) {
        zoneMaterial=19;
        zoneRelativePosition=Position;
        vertexColor=vec4((chessData.b<41.5/255.0?vec3(.90,.86,.75):vec3(.19,.21,.25))*chessData.r,Color.a);
        meditationWarningQuadCoord=lbc_chess_corner(chessData.g,chessSkew);
        tmtTintSeed.z=0u;
        return;
    }
'''+anchor,1)
        elif n.endswith('item.fsh'):
            anchor='    if(zoneMaterial==18) {'
            text=text.replace(anchor,'''    if(zoneMaterial==19) {
        if(meditationWarningQuadCoord.x<-.00001 || meditationWarningQuadCoord.y<-.00001 || meditationWarningQuadCoord.x+meditationWarningQuadCoord.y>1.00001) discard;
        vec4 chess=vertexColor*ColorModulator;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z,chess.a);
        #else
        fragColor=calculateFinalColor(chess,true,false,false);
        #endif
        return;
    }
'''+anchor,1)
        elif n.endswith('rendertype_outline.vsh'):
            text=text.replace('void main() {','#include <lbc:chess_mesh.glsl>\nvoid main() {',1)
            # Outline Color is the selected player's glow color, not item tint.
            # Texture triple signature alone is enough on this pipeline.
            anchor='    if(lbc_sun_sprite(Sampler0,UV0)) {'
            text=text.replace(anchor,'''    vec4 chessData;float chessSkew;
    if(lbc_chess_vertex(Sampler0,UV0,vec4(253,19,247,255)/255.0,chessData,chessSkew)) {
        blackHoleKind=19;
        texCoord0=lbc_chess_corner(chessData.g,chessSkew);
        return;
    }
'''+anchor,1)
        else:
            text=text.replace('void main() {','void main() {\n    if(blackHoleKind==19) {\n        if(texCoord0.x<-.00001 || texCoord0.y<-.00001 || texCoord0.x+texCoord0.y>1.00001) discard;\n        fragColor=vertexColor;\n        return;\n    }',1)
        p=OUT/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
    p=OUT/'assets/lbc/shaders/include/chess_mesh.glsl';p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text('''// Exact reserved tint + three consecutive texel signature. No ordinary item classifier.
bool lbc_chess_vertex(sampler2D atlas,vec2 uv,vec4 tint,out vec4 data,out float skew) {
    if(any(notEqual(ivec3(round(tint.rgb*255.0)),ivec3(253,19,247)))) return false;
    ivec2 at=ivec2(uv*vec2(textureSize(atlas,0)));
    data=texelFetch(atlas,at,0);
    ivec4 d=ivec4(round(data*255.0));
    uvec4 bits=uvec4(round(texelFetch(atlas,at+ivec2(3,0),0)*255.0));
    bits.w=uint(round(texelFetch(atlas,at+ivec2(4,0),0).r*255.0));
    skew=uintBitsToFloat(bits.x | (bits.y<<8u) | (bits.z<<16u) | (bits.w<<24u));
    if(d.a!=255 || (d.b!=41 && d.b!=42) || (d.g!=17 && d.g!=67 && d.g!=127 && d.g!=193)) return false;
    return all(equal(ivec4(round(texelFetch(atlas,at+ivec2(1,0),0)*255.0)),ivec4(93,27,211,255))) &&
           all(equal(ivec4(round(texelFetch(atlas,at+ivec2(2,0),0)*255.0)),ivec4(19,241,71,255)));
}
vec2 lbc_chess_corner(float g,float skew) {
    int c=int(round(g*255.0));
    vec2 p=c==17?vec2(0,1):c==67?vec2(0,0):c==127?vec2(1,0):vec2(1,1);
    return vec2(p.x-skew*p.y,p.y);
}
''',encoding='utf8')

if __name__=='__main__':build();shaders()
