#ifndef LBC_CUNNY_SUN_CORONA
#define LBC_CUNNY_SUN_CORONA
#include <lbc:exoperso_bloom.glsl>
bool lbc_sun_corona_record(vec4 value){return (lbc_exoperso_bytes(value)>>28u)==11u;}
vec4 lbc_sun_corona_pack(vec4 color,float depth){
    uint opacity=uint(round(clamp(color.a,0.0,1.0)*255.0));
    uint hue=uint(round(clamp((color.g-0.43)/0.52,0.0,1.0)*15.0));
    uint bits=0xB0000000u|(lbc_exoperso_depth(depth)<<12u)|(opacity<<4u)|hue;
    return vec4(uvec4(bits,bits>>8u,bits>>16u,bits>>24u)&uvec4(255u))/255.0;
}
vec4 lbc_sun_corona_color(vec4 record){
    uint bits=lbc_exoperso_bytes(record);
    float opacity=float((bits>>4u)&255u)/255.0,hue=float(bits&15u)/15.0;
    return vec4(mix(vec3(1.0,0.43,0.015),vec3(1.0,0.95,0.52),hue),opacity);
}
bool lbc_sun_corona_visible(vec4 record,float sceneDepth){return lbc_exoperso_visible(record,sceneDepth);}
#endif
