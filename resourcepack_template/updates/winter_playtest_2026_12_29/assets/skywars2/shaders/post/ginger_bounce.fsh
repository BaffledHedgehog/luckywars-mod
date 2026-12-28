#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:globals.glsl>
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uniform sampler2D InSampler;
uniform sampler2D CakeSampler;
mat2 turn(float a){float s=sin(a), c=cos(a); return mat2(c,s,-s,c);}
void main(){
    fragColor=texture(InSampler,texCoord);
    float t=GameTime*1200.0;
    vec2 aspect=vec2(ScreenSize.x/ScreenSize.y,1);
    float radius=1.0/12.0;
    vec2 span=max(aspect-2.*radius,vec2(.01));
    vec2 velocity=vec2(.8,.6);
    vec2 center=radius+abs(mod(t*velocity+vec2(.13,.21),2.*span)-span);
    vec2 xy=(texCoord*aspect-center)/radius;
    if(dot(xy,xy)>1.)return;
    // Intersect an orthographic ray with the rotating glazed ellipsoid.
    mat2 pitch=turn(.46*sin(t*3.1)), spin=turn(t*3.7);
    vec3 o=vec3(xy,0),d=vec3(0,0,1);
    o.yz=pitch*o.yz;d.yz=pitch*d.yz;
    vec3 axes=vec3(1,.83,1);
    o/=axes;d/=axes;
    float b=dot(o,d),a=dot(d,d),det=b*b-a*(dot(o,o)-1.);
    if(det<=0.)return;
    vec3 p=o+d*((sqrt(det)-b)/a);
    vec3 n=normalize(p/axes);
    n.yz=transpose(pitch)*n.yz;
    p.xz=spin*p.xz;
    vec3 w=pow(abs(p),vec3(5)); w/=dot(w,vec3(1));
    vec3 c=texture(CakeSampler,.5+.424*vec2(p.z,-p.y)).rgb*w.x
          +texture(CakeSampler,.5+.424*p.xz).rgb*w.y
          +texture(CakeSampler,.5+.424*vec2(p.x,-p.y)).rgb*w.z;
    vec3 l=normalize(vec3(-.5,.75,.7));
    float spec=pow(max(0.,dot(n,normalize(l+vec3(0,0,1)))),36.);
    fragColor.rgb=mix(fragColor.rgb,c*(.59+.60*max(0.,dot(n,l)))+.13*spec,
                      smoothstep(0.,16./ScreenSize.y,det));
}
