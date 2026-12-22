#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D SceneSampler;
layout(location=0) out vec4 fragColor;
void main(){
    ivec2 s=textureSize(SceneSampler,0);
    bool inside=false;
    for(int x=1;x<=2;x++)for(int y=0;y<2;y++){
        ivec4 tag=ivec4(round(texelFetch(SceneSampler,ivec2(s.x-x,y==0?0:s.y-1),0)*255.0));
        inside=inside||all(equal(tag,ivec4(83,85,78,255)));
    }
    fragColor=vec4(inside?1.0:0.0,0,0,1);
}
