#version 330
#extension GL_ARB_separate_shader_objects : require
#include <lbc:cunny_sun_corona.glsl>
uniform sampler2D SceneSampler;
uniform sampler2D SunOutlineSampler;
uniform sampler2D SceneDepthSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
void main(){
    ivec2 pixel=ivec2(gl_FragCoord.xy);
    vec4 scene=texelFetch(SceneSampler,pixel,0);
    vec4 record=texelFetch(SunOutlineSampler,pixel,0);
    if(!lbc_sun_corona_record(record)||!lbc_sun_corona_visible(record,texelFetch(SceneDepthSampler,pixel,0).r)){fragColor=scene;return;}
    vec4 sun=lbc_sun_corona_color(record);
    fragColor=vec4(mix(scene.rgb,sun.rgb,sun.a),scene.a);
}
