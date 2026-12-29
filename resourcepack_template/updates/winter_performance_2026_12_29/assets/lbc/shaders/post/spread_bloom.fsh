#version 330
#extension GL_ARB_separate_shader_objects : require
#include <lbc:bloom_blur.glsl>
#include <lbc:effect_packet_write.glsl>

layout(std140) uniform BlitConfig {
    vec4 ColorModulate;
    vec2 BlurDir;
};

uniform sampler2D DiffuseSampler;
uniform sampler2D BloomSampler;
uniform sampler2D OutlineSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 1) flat in ivec3 reticleGrid;
layout(location = 2) flat in ivec4 reticleReach;
layout(location = 0) out vec4 fragColor;

bool arm(int distance, int tip, int length) {
    return distance >= tip - length && distance < tip;
}

bool invertReticle(ivec2 pixel) {
    int scale = reticleGrid.z;
    if (scale <= 0) return false;
    ivec2 rel = pixel - reticleGrid.xy;
    bvec2 axial = bvec2(rel.x >= 0 && rel.x < scale, rel.y >= 0 && rel.y < scale);
    int centerWidth = max(2, scale);
    bool desired = all(greaterThanEqual(rel, ivec2(0))) && all(lessThan(rel, ivec2(centerWidth)));
    if (!desired && !axial.x && !axial.y) return false;
    // Keep the projected tips. Trim all four strokes by the same amount
    // when any tip is too close to the center to fit four GUI cells.
    // At scale 1 the extra pixel of the 2x2 dot occupies the positive sides.
    int extra = centerWidth - scale;
    ivec4 tip = reticleReach * scale - ivec4(0, extra, 0, extra);
    int length = clamp(min(min(tip.x, tip.y), min(tip.z, tip.w)), 0, 4 * scale);
    bool nativeStroke = false;
    if (axial.y) {
        nativeStroke = rel.x >= -4 * scale && rel.x < 5 * scale;
        desired = desired || arm(-1 - rel.x, tip.x, length)
                          || arm(rel.x - centerWidth, tip.y, length);
    }
    if (axial.x) {
        nativeStroke = nativeStroke || (rel.y >= -4 * scale && rel.y < 5 * scale);
        desired = desired || arm(-1 - rel.y, tip.z, length)
                          || arm(rel.y - centerWidth, tip.w, length);
    }

    // Minecraft draws the native INVERT sprite after this pass.
    // Invert the symmetric difference so the two masks compose exactly.
    return nativeStroke != desired;
}

void main() {
    vec4 scene = texture(DiffuseSampler, texCoord);
    vec3 halo = lbc_bloom_to_white(lbc_bloom_blur(BloomSampler, texCoord, BlurDir).rgb);
    // Match the source pixel sampled by the composite, even with a flipped Y.
    // The old intermediate was nearest-filtered RGBA8. Preserve its RGB
    // rounding before applying bloom and keep scene alpha untouched.
    if (reticleGrid.z > 0) {
        ivec2 size = textureSize(DiffuseSampler, 0);
        ivec2 pixel = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
        if (invertReticle(pixel)) scene.rgb = round((vec3(1.0) - scene.rgb) * 255.0) * (1.0 / 255.0);
    }
    vec4 combined = vec4(lbc_bloom_screen(scene.rgb * ColorModulate.rgb, halo), scene.a);
    fragColor = lbc_write_effect_packet(OutlineSampler, ivec2(gl_FragCoord.xy), textureSize(DiffuseSampler, 0), combined);
}
