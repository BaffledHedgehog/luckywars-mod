#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:globals.glsl>
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uniform sampler2D InSampler;
void main(){
    ivec2 size=textureSize(InSampler,0);
    ivec2 tile=ivec2(texCoord*vec2(size))/16;
    fragColor=texelFetch(InSampler,min(tile*16+8,size-1),0);
}
