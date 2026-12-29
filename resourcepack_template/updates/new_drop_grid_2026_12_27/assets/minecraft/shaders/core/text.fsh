#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

#include <minecraft:globals.glsl>
#include <skywars2:frame_widths.glsl>
#include <skywars2:legendary_frames.glsl>
#ifdef IS_GUI
#include <skywars2:tab_light.glsl>
#include <skywars2:tab_contrast.glsl>
#endif

uniform sampler2D Sampler0;

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in vec3 frameSurface;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec4 calculateFinalColor(vec4 color) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    #if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)

    #ifdef OIT_ACCUMULATE
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
    #else
    vec4 fogColor = FogColor;
    #endif

    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
    #endif

    return color;
}

// Only the stretched middle needs dynamic shading. The stock metal caps
// already contain their final colours for item models and dialog icons.
vec4 metalFrame(vec4 texel) {
    if (frameSurface.z > 1.5 && frameSurface.z < 2.5) {
        vec3 light = all(greaterThan(texel.rgb, vec3(230.0 / 255.0)))
            ? texel.rgb * 0.84 : mix(texel.rgb, vec3(1.0), 0.30);
        vec3 dark = texel.rgb * 0.60;
        float width = frameSurface.y;
        float inset = min(3.0, width * 0.25);
        float t = smoothstep(inset, width - inset, frameSurface.x * width);
        return vec4(mix(light, dark, t), texel.a);
    }
    bool right = frameSurface.z > 2.5;
    float x = floor(frameSurface.x * 16.0);
    float edge = right ? 10.0 - x : x - 5.0;
    // Leave the gradient visible even for short names.
    return edge > 3.0 ? vec4(0.0) : texel;
}

void main() {
    #ifdef IS_GRAYSCALE
    vec4 texColor = texture(Sampler0, texCoord0).rrrr;
    #else
    vec4 texColor = texture(Sampler0, texCoord0);
    #endif

#if !defined(IS_GUI) && !defined(IS_GRAYSCALE)
    if (vertexColor.b < 0.0) {
        // BakedSheetGlyph.buildEffect rotates the 5x8 WHITE sprite: its U
        // axis spans the plate's height. Recover the actual height in world
        // units from the UV basis, independent of resolution, FOV and range.
        vec2 dx = dFdx(vertexColor.rg), dy = dFdy(vertexColor.rg);
        vec2 du = dFdx(texCoord0) * 256.0;
        vec2 dv = dFdy(texCoord0) * 256.0;
        float area = abs(dx.x * dy.y - dy.x * dx.y);
        float extent = length(dFdx(frameSurface) * dy.y - dFdy(frameSurface) * dx.y);
        vec2 sprite = vec2(4.98, 7.98);
        bool plate = area > 0.0 && abs(extent - 0.25 * area) < 0.0015 * area
            && length(du - dx * sprite) < 0.06 * length(dx)
            && length(dv - dy * sprite) < 0.06 * length(dy);
        if (plate) discard;
        // Restore ordinary black text, its effects and unrelated backgrounds.
        vec4 result = vec4(0.0, 0.0, 0.0, texColor.a * vertexColor.a) * ColorModulator;
        if (result.a < 0.1) discard;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z, result.a);
        #else
        fragColor = calculateFinalColor(result);
        #endif
        return;
    }
#endif

#ifndef IS_GUI
    // Normal world glyphs, including sign outlines, use vanilla shading.
    // Nametags with special background geometry were handled above.
    if (frameSurface.z == 0.0) {
        // Only cached sign lines write a distance into this otherwise zero lane.
        if (frameSurface.x >= 16.0 && texColor.r < 0.75) discard;
        vec4 ordinary = texColor * vertexColor * ColorModulator;
        if (ordinary.a < 0.1) discard;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z, ordinary.a);
        #else
        fragColor = calculateFinalColor(ordinary);
        #endif
        return;
    }
#endif

#ifdef IS_GUI
    // The original glyph alpha is the entire mask. No neighbouring taps,
    // extra padding, coloured outline or changes to the font advance.
    if (frameSurface.z == 0.5) {
        if (texColor.a < 0.1) discard;
        vec3 ink = tabInk(ivec4(round(vertexColor * 255.0)), frameSurface.xy, GameTime * 24000.0);
        vec4 result = vec4(ink, texColor.a) * ColorModulator;
        if (result.a < 0.1) discard;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z, result.a);
        #else
        fragColor = calculateFinalColor(result);
        #endif
        return;
    }
#endif
    // New Drop slot. Walk the square perimeter clockwise, one turn every 40 ticks.
    if (frameSurface.z > 0.0 && frameSurface.z < 0.5) {
        int tier = int(round(16.0 * frameSurface.z)) - 1;
        const vec3 edges[4] = vec3[4](vec3(58, 191, 201), vec3(223, 148, 45),
                                      vec3(198, 83, 200), vec3(212, 65, 65));
        vec2 p = (floor(frameSurface.xy * 22.0) + 0.5) / 11.0 - 1.0;
        float radius = max(abs(p.x), abs(p.y));
        vec3 edge;
        if (tier == 4) {
            vec2 d = p / max(radius, 0.01);
            float side = abs(d.x) > abs(d.y) ? (d.x > 0.0 ? 1.0 + d.y : 5.0 - d.y)
                                             : (d.y > 0.0 ? 3.0 - d.x : 7.0 + d.x);
            float hue = side * 0.125 - GameTime * 600.0;
            vec3 wave = abs(fract(hue + vec3(0.0, 0.666667, 0.333333)) * 6.0 - 3.0);
            edge = 0.26 + 0.68 * clamp(wave - 1.0, 0.0, 1.0);
        } else {
            edge = edges[tier] / 255.0;
        }
        vec3 fill = mix(vec3(0.055, 0.09, 0.12), tier == 4 ? vec3(0.45, 0.35, 0.68) : edge, 0.19);
        texColor.rgb = radius > 9.0 / 11.0 ? edge : fill;
    }
    if (frameSurface.z < 0.0 && frameSurface.z > -0.5) {
        int tag = int(round(-frameSurface.z * 1024.0));
        int pixel = int(floor(frameSurface.x));
        int x;
        if (frameSurface.y < 0.0) {
            int width = max(1, FlagWidths.x);
            int transition = FlagWidths.y;
            int tail = tag - FlagWidths.z;
            int left = ((tail - transition) / width + 1) / 2 * width;
            int local = pixel - left;
            // Repeat stripes on the left and stars on the right, with each join drawn once.
            int column = pixel < left ? pixel % width
                : local < transition ? width + local
                : pixel < tail ? width + transition + (local - transition) % width
                : 2 * width + transition + pixel - tail;
            x = int(round(-1.0 - frameSurface.y)) + column;
        } else {
            int period = tag & 255;
            uint phase = uint((pixel / period) & 31);
            uint variant = (0x69b4d2c9u >> phase) & 1u;
            if (tag >= 256) variant |= ((0xbae69894u >> phase) & 1u) << 1u;
            x = int(round(frameSurface.y)) + int(variant) * period + pixel % period;
        }
        int y = int(texCoord0.y * float(textureSize(Sampler0, 0).y));
        texColor = texelFetch(Sampler0, ivec2(x, y), 0);
    }
    if (frameSurface.z < -0.5) {
        int columns = int(round(-frameSurface.z));
        float u = clamp(frameSurface.x, 0.0, 1.0);
        if (columns > 1) {
            // Read only adjacent stops on this row. Blend premultiplied colours
            // so transparent artwork never bleeds black into the visible rail.
            float position = u * float(columns - 1);
            int segment = min(int(floor(position)), columns - 2);
            int row = int(texCoord0.y * float(textureSize(Sampler0, 0).y));
            ivec2 left = ivec2(int(round(frameSurface.y)) + segment, row);
            vec4 a = texelFetch(Sampler0, left, 0);
            vec4 b = texelFetch(Sampler0, left + ivec2(1, 0), 0);
            float t = smoothstep(0.0, 1.0, position - float(segment));
            float alpha = mix(a.a, b.a, t);
            texColor = vec4(mix(a.rgb * a.a, b.rgb * b.a, t) / max(alpha, 0.00001), alpha);
        }
    }
    if (frameSurface.z > 3.5) texColor = animatedFrame(texColor, frameSurface, GameTime * 24000.0, Sampler0, texCoord0);
    else if (frameSurface.z > 0.5) texColor = metalFrame(texColor);
    vec4 color = texColor * vertexColor * ColorModulator;

    if (color.a < 0.1) {
        discard;
    }

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}
