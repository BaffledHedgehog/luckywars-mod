#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <lbc:atlas_glitch.glsl>
#include <lbc:zone_data.glsl>
#include <lbc:hakurei_sphere_data.glsl>
#include <lbc:zone_window.glsl>
#include <lbc:black_hole_data.glsl>
#include <lbc:nuclear_data.glsl>
#include <lbc:tmt_atlas.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
#ifdef GLINT_SPECIAL
layout(location = 5) in vec2 UV3;
#endif
layout(location = 6) in vec3 Normal;

uniform sampler2D Sampler0;
#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif
layout(location = 2) out vec4 vertexColor;
#ifndef OIT_ALPHA_ONLY
layout(location = 3) out vec4 lightMapColor;
layout(location = 4) out vec4 overlayColor;
#endif
layout(location = 5) out vec2 texCoord0;
#ifdef GLINT
layout(location = 6) out vec2 texCoordGlint;
#endif
layout(location = 9) flat out int zoneMaterial;
layout(location = 10) out vec3 zoneRelativePosition;
layout(location = 11) out float meditationWarningFade;
layout(location = 12) out float meditationWarningProgress;
layout(location = 13) out vec2 meditationWarningQuadCoord;

layout(location = 14) flat out uvec3 tmtTintSeed;
layout(location = 15) out vec4 tmtVertexLight;
layout(location = 7) flat out uvec4 tmtSourceCells;
layout(location = 8) flat out float atlasGlitchCode;

#include <lbc:phone_hd_pixels.glsl>
#include <lbc:cunny_sun_data.glsl>
#include <lbc:chess_mesh.glsl>
void main() {
    // Private shader-off warning: clip only the reserved marker.
    if (all(equal(ivec3(round(Color.rgb * 255.0)), ivec3(254, 1, 251))) && all(equal(ivec4(round(textureLod(Sampler0, UV0, 0.0) * 255.0)), ivec4(0, 0, 1, 255)))) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    #ifndef OIT_ALPHA_ONLY
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    #endif
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);
    meditationWarningProgress = Color.g; // independent red-beam countdown
    meditationWarningFade = Color.r; // raw grayscale tint, BEFORE directional light
    #ifndef OIT_ALPHA_ONLY
    lightMapColor = sample_lightmap(Sampler2, UV2);
    // Large integer camera seeds must be flat: perspective interpolation can
    // otherwise round different pixels of the same item to different seeds.
    atlasGlitchCode = lbc_atlas_glitch_code(Sampler2);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    #else
    atlasGlitchCode = 0.0;
    #endif

    // Persistent component tint, decoded BEFORE lighting; never a time/camera seed.
    uvec3 tmtTint = uvec3(round(Color.rgb * 255.0));
    tmtTintSeed = uvec3(tmtTint.r, (tmtTint.g << 8u) | tmtTint.b, 0u);
    vec2 phoneLocal;
    if (all(lessThanEqual(tmtTint, uvec3(247u))) && lbc_tiktok_tile(Sampler0, UV0, phoneLocal)) {
        tmtTintSeed.z = 1u;
        meditationWarningFade = phoneLocal.x;
    }
    tmtSourceCells = uvec4(LBC_TMT_EMPTY);
    if (tmtTint.r == 250u) {
        ivec2 tmtAtlasSize = textureSize(Sampler0, 0);
        ivec2 tmtMarkerTexel = clamp(ivec2(UV0 * vec2(tmtAtlasSize)), ivec2(0), tmtAtlasSize - 1);
        if (lbc_tmt_carrier(texelFetch(Sampler0, tmtMarkerTexel, 0), tmtTint.r)) {
            tmtSourceCells = lbc_tmt_sources(Sampler0, tmtTintSeed.y);
        }
    }
    tmtVertexLight = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, vec4(1.0));
    texCoord0 = UV0;
    // Native item quads retain four sequential vertex indices, even with sorted OIT indices.
    // This local coordinate is independent of atlas placement and sprite resolution.
    int warningCorner = gl_VertexIndex & 3;
    meditationWarningQuadCoord = vec2(
        (warningCorner == 2 || warningCorner == 3) ? 1.0 : 0.0,
        (warningCorner == 1 || warningCorner == 2) ? 1.0 : 0.0);
    #ifdef GLINT
    #ifdef GLINT_SPECIAL
    texCoordGlint = (TextureMat * vec4(UV3, 0.0, 1.0)).xy;
    #else
    texCoordGlint = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
    #endif
    #endif

    vec4 chessData;float chessSkew;
    if(lbc_chess_vertex(Sampler0,UV0,Color,chessData,chessSkew)) {
        zoneMaterial=19;
        zoneRelativePosition=Position;
        vertexColor=vec4((chessData.b<41.5/255.0?vec3(.90,.86,.75):vec3(.19,.21,.25))*chessData.r,Color.a);
        meditationWarningQuadCoord=lbc_chess_corner(chessData.g,chessSkew);
        tmtTintSeed.z=0u;
        return;
    }
    if(lbc_sun_sprite(Sampler0,UV0)) {
        zoneMaterial=18;
        zoneRelativePosition=(ModelViewMat*vec4(Position,1.0)).xyz;
        vec2 clip=lbc_sun_corner()*2.0-1.0;
        vec4 unprojected=inverse(ProjMat)*vec4(clip,1.0,1.0);
        meditationWarningQuadCoord=unprojected.xy/(-unprojected.z);
        gl_Position=vec4(clip,0.0,1.0);
        return;
    }
    // Reserved constant tint in lbc:zone_border. Read raw Color, before light.
    zoneMaterial = all(equal(ivec3(round(Color.rgb * 255.0)), LBC_ZONE_TINT)) ? 1 : 0;
    zoneRelativePosition = Position;
    ivec3 itemTint = ivec3(round(Color.rgb * 255.0));
    if (all(equal(itemTint, LBC_HAKUREI_TINT)) && lbc_hakurei_sprite(Sampler0, UV0)) {
        // Sphere references travel only through the outline buffer, including during OIT.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    }
    if (all(equal(itemTint, LBC_BH_SMALL_TINT)) || all(equal(itemTint, LBC_BH_DISK_TINT)) ||
        all(equal(itemTint, LBC_NUCLEAR_TINT))) {
        // Post effects have no rasterized surface: all geometry is an invisible
        // outline data carrier. In particular, it must never enter OIT depth.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    }
    if (zoneMaterial == 1) {
        if (lbc_zone_tag(UV0, textureSize(Sampler0, 0)) != LBC_ZONE_WALL_TAG) {
            // Data quads are rendered only into the invisible outline channel.
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        } else {
            // Rasterize only the nearby vertical band, even without post FX.
            vec3 bandPosition = Position;
            float halfHeight = lbc_zone_half_height(length(Position.xz));
            bandPosition.y = clamp(Position.y, -halfHeight, halfHeight);
            zoneRelativePosition = bandPosition;
            gl_Position = ProjMat * ModelViewMat * vec4(bandPosition, 1.0);
        }
    }
    // Private radar quad: reserved tint AND exact four-corner sprite signature.
    // This uses the existing integer channel and adds no varying locations.
    ivec2 radarSize = textureSize(Sampler0, 0);
    ivec4 radarTag = ivec4(round(texelFetch(Sampler0, clamp(ivec2(UV0 * vec2(radarSize)), ivec2(0), radarSize - 1), 0) * 255.0));
    bool radarSprite = all(equal(radarTag, ivec4(17,19,23,253)));
    if (radarSprite && (all(equal(itemTint, ivec3(27,229,199))) || all(equal(itemTint, ivec3(27,229,200))))) {
        zoneMaterial = itemTint.b == 199 ? 2 : 3;
        // Minecraft26.3 reverse-Z: nearest clip depth, preserving perspective size.
        gl_Position.z = gl_Position.w;
    }

}
