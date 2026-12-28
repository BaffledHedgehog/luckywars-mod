#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:globals.glsl>
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uniform sampler2D PryanikSampler;
void main(){
    vec2 uv=(vec2(texCoord.x,1.0-texCoord.y)-.5)*ScreenSize/min(ScreenSize.x,ScreenSize.y)+.5;
    fragColor=vec4(1.0);
    if(all(greaterThanEqual(uv,vec2(0))) && all(lessThanEqual(uv,vec2(1)))){
        vec4 photo=texture(PryanikSampler,uv);
        fragColor.rgb=mix(vec3(1.0),photo.rgb,photo.a);
    }
}
