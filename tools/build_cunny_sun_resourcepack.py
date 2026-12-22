"""Build the isolated Sun overlay against the author's current, read-only pack."""
from pathlib import Path
import hashlib, json
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
PACK = Path('C:/Users/yarik_temp/AppData/Roaming/FreesmLauncher/instances/26.3/minecraft/resourcepacks/all_in_one_1.21.8')
ADDON = ROOT / 'resourcepack_template/updates/cunny_sun_2026_12_22'
BASE = {}
def put(name, data):
    p = ADDON / name
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(data, encoding='utf-8', newline='\n')
def original(name):
    data = (PACK/name).read_bytes()
    BASE[name] = hashlib.sha256(data).hexdigest()
    return data.decode('utf-8')
def change(name, needle, replacement):
    data = original(name)
    assert data.count(needle) == 1, (name, needle)
    put(name, data.replace(needle, replacement))

put('assets/lbc/items/cunny_sun.json', json.dumps({'model':{'type':'minecraft:model','model':'lbc:item/cunny_sun'}}, indent=2))
put('assets/lbc/models/item/cunny_sun.json', json.dumps({
 'ambientocclusion':False, 'textures':{'sun':'lbc:item/cunny_sun_marker'},
 'elements':[{'from':[8,8,8],'to':[8,8,8], 'faces':{'south':{'uv':[0,0,16,16],'texture':'#sun'}}}]
},indent=2))
image = Image.new('RGBA',(16,16))
image.putdata([(197,64+x,96+y,128) for y in range(16) for x in range(16)])
p=ADDON/'assets/lbc/textures/item/cunny_sun_marker.png';p.parent.mkdir(parents=True,exist_ok=True);image.save(p)

put('assets/lbc/shaders/include/cunny_sun_data.glsl', '''#ifndef LBC_CUNNY_SUN_DATA
#define LBC_CUNNY_SUN_DATA
// Coordinate-coded sprite: handles atlas boundaries, including exact UV=1 corners.
bool lbc_sun_sprite(sampler2D atlas,vec2 uv) {
    ivec2 size=textureSize(atlas,0), edge=ivec2(floor(uv*vec2(size)));
    for(int i=0;i<4;i++) {
        ivec2 p=edge-ivec2(i&1,i>>1);
        if(any(lessThan(p,ivec2(0)))||any(greaterThanEqual(p,size)))continue;
        ivec4 c=ivec4(round(texelFetch(atlas,p,0)*255.0));
        if(c.r!=197||c.a!=128||c.g<64||c.g>79||c.b<96||c.b>111)continue;
        ivec2 o=p-ivec2(c.g-64,c.b-96);
        if(any(lessThan(o,ivec2(0)))||any(greaterThanEqual(o+15,size)))continue;
        if(all(equal(ivec4(round(texelFetch(atlas,o,0)*255.0)),ivec4(197,64,96,128)))&&
           all(equal(ivec4(round(texelFetch(atlas,o+ivec2(15,0),0)*255.0)),ivec4(197,79,96,128)))&&
           all(equal(ivec4(round(texelFetch(atlas,o+ivec2(0,15),0)*255.0)),ivec4(197,64,111,128)))&&
           all(equal(ivec4(round(texelFetch(atlas,o+15,0)*255.0)),ivec4(197,79,111,128))))return true;
    }
    return false;
}
vec2 lbc_sun_corner() {
    int c=gl_VertexIndex&3;
    // CCW in clip space: native translucent item/OIT pipelines cull backfaces.
    return vec2((c==1||c==2)?1:0,(c==2||c==3)?1:0);
}
#endif
''')
# The corner function is vertex-only; fragment stages need only the artwork below.
put('assets/lbc/shaders/include/cunny_sun_art.glsl', '''#ifndef LBC_CUNNY_SUN_ART
#define LBC_CUNNY_SUN_ART
float lbc_sun_hash(float p){return fract(sin(p*127.1+311.7)*43758.5453);}
float lbc_sun_turbulence(vec3 p,float t){
    float v=0.0,a=0.55;
    for(int i=0;i<4;i++){
        v+=a*sin(p.x+sin(p.y+t))*sin(p.y+sin(p.z-t*0.7))*sin(p.z+sin(p.x+t*0.4));
        p=p*2.03+vec3(3.1,1.7,2.4);a*=0.5;
    }
    return v;
}
// Analytic sphere with an angular particle field. Each ray begins on the
// surface limb, travels outward, and decelerates exponentially; its tail shrinks.
vec4 lbc_sun_art(vec3 center,vec3 ray,float time,float radius,out float hit){
    if(length(center)<100.0){hit=0.0;return vec4(1);}
    float along=dot(center,ray);
    if(along<=0.0)discard;
    vec3 closest=ray*along-center;
    float b=length(cross(ray,center))/radius;
    if(b>1.8)discard;
    hit=along;
    if(b<=1.0){
        hit=along-radius*sqrt(max(0.0,1.0-b*b));
        vec3 n=normalize(ray*hit-center);
        float noise=lbc_sun_turbulence(n*15.0,time*3.0);
        float edge=pow(b,8.0);
        vec3 hot=mix(vec3(1.0,0.93,0.58),vec3(1.0),smoothstep(-0.45,0.35,noise));
        hot=mix(hot,vec3(1.0,0.66,0.08),edge*0.52);
        return vec4(hot,1.0);
    }
    vec3 axis=normalize(center);
    vec3 right=normalize(cross(axis,abs(axis.y)<0.98?vec3(0,1,0):vec3(1,0,0)));
    vec3 up=cross(right,axis);
    float angle=atan(dot(closest,up),dot(closest,right));
    float cell=(angle/6.283185307+0.5)*384.0;
    float id=floor(cell), seed=lbc_sun_hash(id);
    float age=fract(time*(1.3+seed*0.8)+seed*31.0);
    float travel=0.62*(1.0-exp(-age*5.0));
    float tail=0.17*exp(-age*4.0)+0.006;
    float radial=exp(-pow((b-1.0-travel)/tail,2.0)*3.0);
    float width=exp(-pow((fract(cell)-0.25-seed*0.5)/0.12,2.0));
    float streak=radial*width*(1.0-age);
    float glow=0.60*exp(-(b-1.0)*17.0)+0.14*exp(-(b-1.0)*5.0);
    float alpha=clamp(glow+streak,0.0,0.95);
    if(alpha<0.003)discard;
    return vec4(mix(vec3(1.0,0.43,0.015),vec3(1.0,0.95,0.52),clamp(streak*2.0,0.0,1.0)),alpha);
}
#endif
''')

name='assets/minecraft/shaders/core/item.vsh'
data=original(name).replace('#include <lbc:phone_hd_pixels.glsl>','#include <lbc:phone_hd_pixels.glsl>\n#include <lbc:cunny_sun_data.glsl>')
# Early return after ordinary outputs initialized, before existing marker branches.
needle='    // Reserved constant tint in lbc:zone_border.'
branch='''    if(lbc_sun_sprite(Sampler0,UV0)) {
        zoneMaterial=18;
        zoneRelativePosition=(ModelViewMat*vec4(Position,1.0)).xyz;
        vec2 clip=lbc_sun_corner()*2.0-1.0;
        vec4 unprojected=inverse(ProjMat)*vec4(clip,1.0,1.0);
        meditationWarningQuadCoord=unprojected.xy/(-unprojected.z);
        gl_Position=vec4(clip,0.0,1.0);
        return;
    }
'''
assert data.count(needle)==1;put(name,data.replace(needle,branch+needle))
name='assets/minecraft/shaders/core/item.fsh'
data=original(name).replace('#include <minecraft:globals.glsl>','#include <minecraft:globals.glsl>\n#include <minecraft:projection.glsl>\n#include <lbc:cunny_sun_art.glsl>')
# Native OIT helpers otherwise use the fullscreen quad's depth instead of the
# analytic surface. Scope this lexical alias to those helpers only.
data=data.replace('#include <minecraft:oit.glsl>', 'vec4 lbcSunFragmentCoord;\n#define gl_FragCoord lbcSunFragmentCoord\n#include <minecraft:oit.glsl>\n#undef gl_FragCoord')
branch='''
    if(zoneMaterial==18) {
        vec3 ray=normalize(vec3(meditationWarningQuadCoord,-1.0));
        // Keep a distant sun as a subpixel luminous point, independent of far clip.
        float r=max(100.0,length(zoneRelativePosition)*2.0/(ScreenSize.y*abs(ProjMat[1][1])));
        float hit;
        vec4 sun=lbc_sun_art(zoneRelativePosition,ray,GameTime*1200.0,r,hit);
        vec4 clip=ProjMat*vec4(ray*max(0.05,hit),1.0);
        float depth=clip.z/clip.w;
        #ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        depth=depth*0.5+0.5;
        #endif
        gl_FragDepth=clamp(depth,0.0,1.0);
        lbcSunFragmentCoord.z=gl_FragDepth;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragDepth,sun.a);
        #else
        fragColor=calculateFinalColor(sun,true,true,true);
        #endif
        return;
    }
'''
assert data.count('void main() {')==1;put(name,data.replace('void main() {','void main() {\n    lbcSunFragmentCoord=gl_FragCoord;\n    gl_FragDepth=gl_FragCoord.z;'+branch))

name='assets/minecraft/shaders/core/rendertype_outline.vsh'
data=original(name).replace('#include <lbc:zone_data.glsl>','#include <lbc:zone_data.glsl>\n#include <lbc:cunny_sun_data.glsl>')
needle='    int blackHoleSlot ='
branch='''    if(lbc_sun_sprite(Sampler0,UV0)) {
        vec3 center=(ModelViewMat*vec4(Position,1.0)).xyz;
        blackHoleKind=18;
        vec2 pixel=vec2(ScreenSize.x-2.0,0.0)+lbc_sun_corner()*vec2(2.0,1.0);
        gl_Position=length(center)<100.0?vec4(pixel/ScreenSize*2.0-1.0,0,1):vec4(2,2,2,1);
        return;
    }
'''
assert data.count(needle)==1;put(name,data.replace(needle,branch+needle))
name='assets/minecraft/shaders/core/rendertype_outline.fsh'
data=original(name).replace('void main() {','''void main() {
    if(blackHoleKind==18){fragColor=vec4(83.0,85.0,78.0,0.0)/255.0;return;}
    // Both vertical corners are reserved for the viewport-independent inside flag.
    if(gl_FragCoord.x>=ScreenSize.x-2.0 && (gl_FragCoord.y<1.0 || gl_FragCoord.y>=ScreenSize.y-1.0))discard;
''')
put(name,data)
put('assets/lbc/shaders/post/cunny_sun_inside.vsh','''#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D SunOutlineSampler;
void main(){
    ivec2 s=textureSize(SunOutlineSampler,0);
    bool inside=false;
    for(int x=1;x<=2;x++)for(int y=0;y<2;y++){
        ivec4 tag=ivec4(round(texelFetch(SunOutlineSampler,ivec2(s.x-x,y==0?0:s.y-1),0)*255.0));
        inside=inside||all(equal(tag,ivec4(83,85,78,0)));
    }
    vec2 uv=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2);
    gl_Position=inside?vec4(uv*2.0-1.0,0,1):vec4(2,2,0,1);
}
''')
put('assets/lbc/shaders/post/cunny_sun_inside.fsh','''#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) out vec4 fragColor;
void main(){fragColor=vec4(1);}
''')
name='assets/minecraft/post_effect/end_of_frame.json'
data=json.loads(original(name));idx=next(i for i,p in enumerate(data['passes']) if p.get('fragment_shader')=='lbc:post/time_capture')
data['passes'].insert(idx,{'vertex_shader':'lbc:post/cunny_sun_inside','fragment_shader':'lbc:post/cunny_sun_inside','inputs':[{'sampler_name':'SunOutline','target':'minecraft:entity_outline'}],'output':'minecraft:main'})
put(name,json.dumps(data,indent=2)+'\n')
put('AUTHOR_BASE_SHA256.json',json.dumps(BASE,indent=2)+'\n')
print('Created',ADDON)
