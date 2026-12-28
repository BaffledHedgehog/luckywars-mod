#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:globals.glsl>
uniform sampler2D ZoneDataSampler;
layout(location=0) out vec2 texCoord;
bool marked(int row){
    return all(equal(ivec3(round(texelFetch(ZoneDataSampler,ivec2(56,row),0).rgb*255.)),ivec3(71,66,82)));
}
void main(){
    ivec2 size=textureSize(ZoneDataSampler,0);
    vec2 uv=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2);
    texCoord=uv;
    gl_Position=vec4(2,2,0,1);
    if(size.x<57||size.y<192||(!marked(95)&&!marked(size.y-96)))return;
    int slot=int(floor(GameTime*24000.))&63;
    vec2 tile=vec2(slot&7,slot>>3);
    gl_Position=vec4((tile+uv)*.25-1.,0,1);
}
