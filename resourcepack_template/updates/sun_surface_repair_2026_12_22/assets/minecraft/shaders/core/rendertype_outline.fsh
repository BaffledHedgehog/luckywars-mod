#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <lbc:cunny_sun_art.glsl>
#include <lbc:cunny_sun_corona.glsl>
#include <lbc:zone_data.glsl>
#include <lbc:black_hole_data.glsl>
#include <lbc:nuclear_data.glsl>
#include <lbc:signed_glow_data.glsl>
#include <lbc:weapon_spread_data.glsl>
#include <lbc:smoke_data.glsl>
#include <lbc:hakurei_sphere_data.glsl>
#include <lbc:exoperso_bloom.glsl>

uniform sampler2D Sampler0;
layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) flat in int zoneDataIndex;
layout(location = 3) in float zoneDataValue;
layout(location = 4) flat in int blackHoleKind;
layout(location = 0) out vec4 fragColor;

void main() {
    if(blackHoleKind==19) {
        if(texCoord0.x<-.00001 || texCoord0.y<-.00001 || texCoord0.x+texCoord0.y>1.00001) discard;
        fragColor=vertexColor;
        return;
    }
    if(blackHoleKind==18){
        vec3 center=vertexColor.rgb;
        bool corner=gl_FragCoord.x>=ScreenSize.x-2.0&&(gl_FragCoord.y<1.0||gl_FragCoord.y>=ScreenSize.y-1.0);
        if(length(center)<100.0){
            if(!corner)discard;
            fragColor=vec4(83.0,85.0,78.0,0.0)/255.0;return;
        }
        // Existing transport rows and inside flags must survive every Sun draw.
        if(corner||(gl_FragCoord.y<1.0&&gl_FragCoord.x<57.0)||
           lbc_hakurei_reserved(gl_FragCoord.xy,ScreenSize)||
           lbc_smoke_reserved_pixel(gl_FragCoord.xy,ScreenSize)||
           lbc_weapon_spread_reserved(gl_FragCoord.xy,ScreenSize)||
           lbc_signed_glow_reserved(gl_FragCoord.xy,ScreenSize)||
           lbc_bh_reserved_pixel(gl_FragCoord.xy,ScreenSize)||
           lbc_nuclear_reserved_pixel(gl_FragCoord.xy,ScreenSize))discard;
        vec3 ray=normalize(vec3(texCoord0,-1.0));
        float radius=max(100.0,length(center)*2.0/(ScreenSize.y*abs(ProjMat[1][1])));
        if(length(cross(ray,center))<=radius)discard;
        float hit;
        vec4 sun=lbc_sun_art(center,ray,GameTime*1200.0,radius,transpose(mat3(ModelViewMat)),hit);
        vec4 clip=ProjMat*vec4(ray*max(0.05,hit),1.0);
        float depth=clip.z/clip.w;
        #ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        depth=depth*0.5+0.5;
        #endif
        fragColor=lbc_sun_corona_pack(sun,clamp(depth,0.0,1.0));return;
    }
    // Both vertical corners are reserved for the viewport-independent inside flag.
    if(gl_FragCoord.x>=ScreenSize.x-2.0 && (gl_FragCoord.y<1.0 || gl_FragCoord.y>=ScreenSize.y-1.0))discard;

    if (zoneDataIndex >= 0) {
        if (zoneDataIndex == 56) {
            vec3 header = blackHoleKind >= 0 ? vec3(66, 72, 100 + blackHoleKind) : vec3(90, 66, 83);
            if (blackHoleKind == 2) header = vec3(78, 85, 75);
            if (blackHoleKind == 3) header = vec3(78, 85, 76);
            if (blackHoleKind == 4) header = vec3(71,76,87);
            if (blackHoleKind == 5) header = vec3(83,80,82);
            if (blackHoleKind == 6) header = vec3(83,77,75);
            if (blackHoleKind == 7) header = vec3(72, 83, 1);
            if (blackHoleKind == 8) header = vec3(72, 83, 2);
            fragColor = vec4(header / 255.0, 0.0);
        } else {
            uint bits = floatBitsToUint(zoneDataValue);
            uint shift = (zoneDataIndex % 2 == 0) ? 0u : 16u;
            vec3 bytes = vec3(float((bits >> shift) & 255u),
                              float((bits >> (shift + 8u)) & 255u),
                              (zoneDataIndex % 2 == 0) ? 201.0 : 202.0);
            fragColor = vec4(bytes / 255.0, 0.0);
        }
        return;
    }
    // Protect invisible data against other glowing entities in this tiny strip.
    if (lbc_hakurei_reserved(gl_FragCoord.xy, ScreenSize) ||
        lbc_smoke_reserved_pixel(gl_FragCoord.xy,ScreenSize) ||
        lbc_weapon_spread_reserved(gl_FragCoord.xy,ScreenSize) ||
        lbc_signed_glow_reserved(gl_FragCoord.xy,ScreenSize) ||
        lbc_bh_reserved_pixel(gl_FragCoord.xy, ScreenSize) ||
        lbc_nuclear_reserved_pixel(gl_FragCoord.xy, ScreenSize)) {
        discard;
    }
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a == 0.0) discard;
    if (lbc_exoperso_outline_color(vertexColor.rgb)) {
        // Only our native rune displays own this reserved outline color.
        if (int(round(color.a * 255.0)) != 254) discard;
        fragColor = lbc_exoperso_pack(color.rgb, gl_FragCoord.z);
        return;
    }
    fragColor = vec4(ColorModulator.rgb * vertexColor.rgb, ColorModulator.a);
}
