#version 330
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
