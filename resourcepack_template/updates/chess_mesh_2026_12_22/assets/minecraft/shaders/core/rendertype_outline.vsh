#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#include <lbc:zone_data.glsl>
#include <lbc:cunny_sun_data.glsl>
#include <lbc:black_hole_data.glsl>
#include <lbc:nuclear_data.glsl>
#include <lbc:signed_glow_data.glsl>
#include <lbc:weapon_spread_data.glsl>
#include <lbc:smoke_data.glsl>
#include <lbc:hakurei_sphere_data.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
uniform sampler2D Sampler0;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;
layout(location = 2) flat out int zoneDataIndex;
layout(location = 3) out float zoneDataValue;
layout(location = 4) flat out int blackHoleKind;

#include <lbc:chess_mesh.glsl>
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    texCoord0 = UV0;
    zoneDataIndex = -1;
    zoneDataValue = 0.0;
    blackHoleKind = -1;
    vec4 chessData;float chessSkew;
    if(lbc_chess_vertex(Sampler0,UV0,vec4(253,19,247,255)/255.0,chessData,chessSkew)) {
        blackHoleKind=19;
        texCoord0=lbc_chess_corner(chessData.g,chessSkew);
        return;
    }
    if(lbc_sun_sprite(Sampler0,UV0)) {
        vec3 center=(ModelViewMat*vec4(Position,1.0)).xyz;
        blackHoleKind=18;
        vec2 pixel=vec2(ScreenSize.x-2.0,0.0)+lbc_sun_corner()*vec2(2.0,1.0);
        gl_Position=length(center)<100.0?vec4(pixel/ScreenSize*2.0-1.0,0,1):vec4(2,2,2,1);
        return;
    }
    int blackHoleSlot = lbc_bh_slot(Color.rgb);
    int nuclearSlot = lbc_nuclear_slot(Color.rgb);
    int signedGlowSlot=lbc_signed_glow_slot(Color.rgb);
    bool weaponSpread=lbc_weapon_spread_marker(Color.rgb);
    int smokeSlot=lbc_smoke_slot(Color.rgb);
    ivec3 glow = ivec3(round(Color.rgb * 255.0));
    int hakureiSlot = lbc_hakurei_slot(glow);
    bool hakureiSphere = hakureiSlot >= 0 && lbc_hakurei_sprite(Sampler0, UV0);
    if (hakureiSphere && !lbc_hakurei_rows_fit(ivec2(ScreenSize))) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    if (hakureiSphere || smokeSlot >= 0 || weaponSpread || signedGlowSlot >= 0 || blackHoleSlot >= 0 || nuclearSlot >= 0 || all(equal(ivec3(round(Color.rgb * 255.0)), LBC_ZONE_GLOW))) {
        int tag = lbc_zone_tag(UV0, textureSize(Sampler0, 0));
        if (tag < LBC_ZONE_DATA_PIXELS) {
            zoneDataIndex = tag;
            if (blackHoleSlot >= 0) {
                blackHoleKind = fract(UV0.y * float(textureSize(Sampler0, 0).y)) > 0.5 ? 1 : 0;
            }
            if (nuclearSlot >= 0) blackHoleKind = lbc_nuclear_fade_carrier(Color.rgb) ? 3 : 2;
            if(signedGlowSlot>=0) blackHoleKind=4;
            if(weaponSpread) blackHoleKind=5;
            if(smokeSlot>=0) blackHoleKind=6;
            if (hakureiSphere) blackHoleKind = glow.g == 161 ? 7 : 8;
            int field = tag / 2;
            if (field < 12) {
                // CPU-transformed reference points already include scale,
                // translation, rotation and display interpolation.
                zoneDataValue = Position[field % 3];
            } else if (weaponSpread && tag != 56) {
                // Display reference lengths carry angle/mode; camera vectors must
                // come from the continuously updated CLIENT view, not server pitch.
                if(field==12) zoneDataValue=abs(ProjMat[0][0]);
                else if(field==13) zoneDataValue=abs(ProjMat[1][1]);
                else if(field<23) {
                    mat4 invView=inverse(ModelViewMat);
                    vec3 axis=normalize((invView*vec4(field<17 ? vec3(0,0,-1) :
                        field<20 ? vec3(1,0,0) : vec3(0,1,0),0)).xyz);
                    zoneDataValue=axis[(field-14)%3];
                }
            } else if (tag != 56) {
                mat4 inverseViewProjection = inverse(ProjMat * ModelViewMat);
                int component = field - 12;
                zoneDataValue = inverseViewProjection[component / 4][component % 4];
            }
            // One exact framebuffer pixel per helper. The post shader accepts
            // either edge row, covering the OpenGL/Vulkan viewport convention.
            int corner = gl_VertexIndex % 4;
            vec2 edge = vec2((corner == 0 || corner == 3) ? 0.0 : 1.0,
                             corner < 2 ? 0.0 : 1.0);
            float row = blackHoleSlot >= 0 ? float(LBC_BH_FIRST_ROW + blackHoleSlot) : 0.0;
            if (nuclearSlot >= 0) row = float((blackHoleKind == 3 ? LBC_NUCLEAR_FADE_FIRST_ROW : LBC_NUCLEAR_FIRST_ROW) + nuclearSlot);
            if(signedGlowSlot>=0) row=float(LBC_SIGNED_GLOW_FIRST_ROW+signedGlowSlot);
            if(weaponSpread) row=float(LBC_WEAPON_SPREAD_ROW);
            if(smokeSlot>=0) row=float(LBC_SMOKE_FIRST_ROW+smokeSlot);
            if (hakureiSphere) row = float(LBC_HAKUREI_FIRST_ROW + hakureiSlot);
            vec2 pixel = vec2(float(tag), row) + edge;
            gl_Position = vec4(pixel / ScreenSize * 2.0 - 1.0, 0.0, 1.0);
        } else {
            // The analytic cylinder is drawn by the post shader, not this mask.
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        }
    }
}
