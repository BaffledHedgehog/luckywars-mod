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

bool invertReticle(ivec2 pixel) {
    // Four one-pixel ticks at the projected boundaries. A native arm extends
    // four GUI cells past the central one. Split close ticks around that arm
    // instead of trying to cancel a guessed copy of the vanilla crosshair.
    bool vertical = any(equal(ivec2(pixel.x), reticleReach.xy));
    bool horizontal = any(equal(ivec2(pixel.y), reticleReach.zw));
    if (!vertical && !horizontal) return false;
    ivec2 dist = abs(pixel * 2 + 1 - reticleGrid.xy);
    int gap = reticleGrid.z;
    int halfLength = gap + 3;
    int protectedRadius = (gap - 1) * 5 + 1;
    if (max(dist.x, dist.y) < 2 * protectedRadius && min(dist.x, dist.y) < 2 * gap) return false;
    // When the spread is tight, meet at the corners without crossing the tips.
    return (vertical && dist.y < 2 * halfLength && pixel.y >= reticleReach.z && pixel.y <= reticleReach.w)
        || (horizontal && dist.x < 2 * halfLength && pixel.x >= reticleReach.x && pixel.x <= reticleReach.y);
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
