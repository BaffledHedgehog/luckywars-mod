#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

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

// The middle uses two shades. The two end pieces share those shades and one
// narrow specular band. Evaluate it in glyph pixels to keep hard, quiet edges.
vec4 metalFrame(vec4 texel) {
    vec3 light = mix(texel.rgb, vec3(1.0), 0.30);
    vec3 dark = texel.rgb * 0.60;
    if (frameSurface.z > 1.5 && frameSurface.z < 2.5) {
        float width = frameSurface.y;
        float inset = min(3.0, width * 0.25);
        float t = smoothstep(inset, width - inset, frameSurface.x * width);
        return vec4(mix(light, dark, t), texel.a);
    }
    bool right = frameSurface.z > 2.5;
    float x = floor(frameSurface.x * 16.0);
    float y = floor(frameSurface.y * 20.0);
    float edge = right ? 10.0 - x : x - 5.0;
    // Leave the gradient visible even for short names.
    if (edge > 3.0) return vec4(0.0);
    vec3 shine = mix(texel.rgb, vec3(1.0), 0.72);
    vec3 tone = right ? dark : light;
    if (edge < 0.5) {
        tone = y < 9.0 ? light : dark;
        if (y == 5.0 || y == 6.0 || y == 13.0) tone = shine;
    } else if (edge < 2.5) {
        tone = y < 10.0 ? (edge < 1.5 ? shine : light) : dark;
    }
    return vec4(tone, texel.a);
}

void main() {
    #ifdef IS_GRAYSCALE
    vec4 texColor = texture(Sampler0, texCoord0).rrrr;
    #else
    vec4 texColor = texture(Sampler0, texCoord0);
    #endif

    if (frameSurface.z > 0.5) texColor = metalFrame(texColor);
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
