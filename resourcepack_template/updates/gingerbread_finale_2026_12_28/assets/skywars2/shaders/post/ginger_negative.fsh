#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:globals.glsl>
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uniform sampler2D InSampler;
void main(){
    vec4 c=texture(InSampler,texCoord);
    fragColor=vec4(vec3(1.0)-c.rgb,c.a);
}
