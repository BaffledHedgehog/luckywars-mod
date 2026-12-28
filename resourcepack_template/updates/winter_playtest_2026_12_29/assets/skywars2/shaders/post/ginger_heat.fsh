#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:globals.glsl>
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uniform sampler2D InSampler;
// Centre-origin version of the nuclear heat wave. No world markers or depth buffer.
void main(){
    float t=GameTime*1200.0;
    vec2 p=texCoord-0.5;
    float r=length(p*vec2(ScreenSize.x/ScreenSize.y,1.0));
    vec2 turbulence=vec2(sin(p.y*31.0+t*13.1)+sin(p.x*17.0+p.y*23.0-t*9.7)*0.45,
                         sin(p.x*29.0-t*11.3)+sin(p.y*19.0-p.x*11.0+t*15.7)*0.4);
    vec2 shift=turbulence*0.0045+p/max(r,0.08)*sin(r*42.0-t*17.0)*0.019;
    vec4 c=texture(InSampler,clamp(texCoord+shift,0.5/ScreenSize,1.0-0.5/ScreenSize));
    vec3 hot=pow(max(c.rgb,vec3(0.0)),vec3(0.89))*vec3(1.28,0.96,0.65);
    fragColor=vec4(mix(c.rgb,hot,0.63),c.a);
}
