#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>
#include <lbc:zone_damage.glsl>

uniform sampler2D SceneSampler;
layout(location = 0) in vec2 texCoord;
layout(location = 9) flat in vec4 zoneInfo;
layout(location = 0) out vec4 fragColor;

uniform sampler2D CakeHistorySampler;
void main() {
    if(zoneInfo.x<0.0 && zoneInfo.w>.5){
        vec2 uv=fract(texCoord*2.0);
        int panel=(texCoord.x>=.5?1:0)+(texCoord.y<.5?2:0);
        if(panel==0){fragColor=texture(SceneSampler,uv);return;}
        int slot=(int(floor(GameTime*24000.))-panel*20)&63;
        vec2 tile=vec2(slot&7,slot>>3);
        vec2 inset=4./vec2(textureSize(CakeHistorySampler,0));
        vec4 old=texture(CakeHistorySampler,(tile+clamp(uv,inset,1.-inset))/8.);
        fragColor=old.a>.5?old:texture(SceneSampler,uv);
        return;
    }
    vec4 scene = texture(SceneSampler, texCoord);
    fragColor = scene;
    // Existing nexus particles send a control marker through these four
    // corner pixels; the later end_of_frame chain must receive it unchanged.
    ivec2 pixel = ivec2(texCoord * ScreenSize);
    if (all(lessThan(pixel, ivec2(4))) &&
        all(lessThanEqual(abs(ivec3(round(scene.rgb * 255.0)) - ivec3(72, 82, 25)), ivec3(1)))) return;
    if (zoneInfo.x != 0.0) {
        fragColor.rgb = lbc_zone_damage(scene.rgb, texCoord, zoneInfo.y);
    }
}
