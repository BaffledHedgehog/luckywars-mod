#ifndef LBC_TIKTOK_PIXELS
#define LBC_TIKTOK_PIXELS
// A 4x4 tile signature including all four corners; exact texelFetch avoids mip/filter ambiguity.
bool lbc_tiktok_tile(sampler2D atlas, vec2 uv, out vec2 local) {
    ivec2 size = textureSize(atlas, 0);
    ivec2 position = clamp(ivec2(floor(uv * vec2(size))), ivec2(0), size - 1);
    ivec4 tag = ivec4(round(texelFetch(atlas, position, 0) * 255.0));
    local = vec2(0.0);
    if (tag.r != 43 || tag.a != 211 || tag.g < 71 || tag.g > 74 || tag.b < 93 || tag.b > 96) return false;
    ivec2 origin = position - ivec2(tag.g - 71, tag.b - 93);
    if (any(lessThan(origin, ivec2(0))) || any(greaterThanEqual(origin + 3, size))) return false;
    if (any(notEqual(ivec4(round(texelFetch(atlas, origin, 0) * 255.0)), ivec4(43,71,93,211))) ||
        any(notEqual(ivec4(round(texelFetch(atlas, origin + ivec2(3,0), 0) * 255.0)), ivec4(43,74,93,211))) ||
        any(notEqual(ivec4(round(texelFetch(atlas, origin + ivec2(0,3), 0) * 255.0)), ivec4(43,71,96,211))) ||
        any(notEqual(ivec4(round(texelFetch(atlas, origin + ivec2(3,3), 0) * 255.0)), ivec4(43,74,96,211)))) return false;
    local = (uv * vec2(size) - vec2(origin)) * 0.25;
    return true;
}
#ifdef LBC_TIKTOK_FRAGMENT
#include <lbc:phone_palette.glsl>
vec3 lbc_tiktok_colour(uvec3 pixels, float localX) {
    int component = int(clamp(floor(localX * 3.0), 0.0, 2.0));
    return lbc_phone_rgb(pixels[component]) / 255.0;
}
#endif
#endif
