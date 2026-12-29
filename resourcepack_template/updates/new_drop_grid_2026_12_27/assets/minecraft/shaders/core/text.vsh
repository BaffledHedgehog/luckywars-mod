#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <skywars2:frame_widths.glsl>
#include <minecraft:globals.glsl>
#include <skywars2:igor.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 3) in ivec2 UV2;
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;

bool isColorNear(ivec3 color, ivec3 target, int tolerance) {
    ivec3 delta = abs(color - target);
    return all(lessThanEqual(delta, ivec3(tolerance)));
}

bool isIconShadowColor(ivec3 color) {
    // Reserved icon markers after vanilla's integer RGB / 4 shadow tint.
    // Use the same table for the icon and shadow, including legacy aliases.
    return isColorNear(color, ivec3(19, 23, 9), 1) ||
           isColorNear(color, ivec3(21, 25, 10), 1) ||
           isColorNear(color, ivec3(25, 0, 0), 1);
}

layout(location = 4) out vec3 frameSurface;
#if !defined(IS_GUI) && !defined(IS_GRAYSCALE)
layout(location = 5) noperspective out vec2 plateOrigin;
#endif

void main() {
    frameSurface = vec3(0.0);
#if !defined(IS_GUI) && !defined(IS_GRAYSCALE)
    plateOrigin = vec2(0.0);
#endif
    // Private shader-off warning: clip only the reserved marker.
    if (all(equal(ivec4(round(Color * 255.0)), ivec4(254, 1, 251, 181)))) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    #ifndef IS_GRAYSCALE
    // Cached sign lines carry their own white ink and grey one-pixel edge.
    // Reproduce the glowing sign lightmap entry without the eight outline draws.
    if (all(equal(ivec3(round(Color.rgb * 255.0)), ivec3(253, 254, 252)))) {
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, ivec2(240));
        texCoord0 = UV0;
        // A spyglass keeps the outline at any distance. World shaders see
        // the projection and camera distance, not the player's scoping flag.
        frameSurface.x = abs(ProjMat[1][1]) > 8.0 ? 0.0 : sphericalVertexDistance;
        return;
    }
    #endif
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;

#if !defined(IS_GUI) && !defined(IS_GRAYSCALE)
    // Nameplates and below_name are world text. Only black quads can be
    // backgrounds. Reuse the otherwise idle colour channels for UV corners.
    if (all(equal(Color.rgb, vec3(0.0)))) {
        frameSurface = (ModelViewMat * vec4(Position, 1.0)).xyz;
        vec2 corner = step(vec2(0.5), fract(UV0 * 256.0));
        vertexColor.rgb = vec3(corner, -1.0);
        // Every corner of the rotated white sprite must identify the same
        // integer atlas origin. Subtract before rasterization, even at high zoom.
        plateOrigin = round(UV0 * 256.0) - corner * vec2(5.0, 8.0);
        return;
    }
#endif
#ifndef IS_GUI
    // Vanilla glowing white signs draw each glyph in white and up to eight
    // grey outline passes. No neutral colour can encode a frame or HUD icon.
    if (Color.r == Color.g && Color.g == Color.b) return;
#endif
    ivec3 checkColor = ivec3(round(Color.rgb * 255.0));
#ifdef IS_GUI
    // TabContrast supplies one marker per ASCII glyph in the shadow pass.
    // Undo only the shadow translation. The original UV and quad stay intact.
    int tabFrame = int(round(Color.a * 255.0)) - 160;
    int tabSpan = ((checkColor.r & 3) << 5) | (checkColor.g >> 3);
    int tabPen = ((checkColor.g & 7) << 4) | (checkColor.b >> 4);
    if ((checkColor.r & 252) == 232 && tabFrame >= 1 && tabFrame <= 35 &&
        tabSpan <= 116 && tabPen + 4 < tabSpan) {
        if (tabFrame < 17) {
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
            return;
        }
        vec2 corner = step(vec2(0.5), fract(UV0 * 256.0));
        gl_Position.xy += (ProjMat * ModelViewMat * vec4(-1.0, -1.0, 0.0, 0.0)).xy;
        frameSurface = vec3(corner * 8.0, 0.5);
        return;
    }
    // Only the 16 reserved near-team fallback colours emitted by TabContrast.
    if (Color.a == 1.0 && (checkColor.r == 2 || checkColor.r == 87 ||
                           checkColor.r == 168 || checkColor.r == 253)) {
        int rgb = (checkColor.r << 16) | (checkColor.g << 8) | checkColor.b;
        if (rgb == 0x020102 || rgb == 0x0201a8 || rgb == 0x02ab02 || rgb == 0x02aba8 ||
            rgb == 0xa80102 || rgb == 0xa801a8 || rgb == 0xfdab02 || rgb == 0xa8aba8 ||
            rgb == 0x575457 || rgb == 0x5754fd || rgb == 0x57fe57 || rgb == 0x57fefd ||
            rgb == 0xfd5457 || rgb == 0xfd54fd || rgb == 0xfdfe57 || rgb == 0xfdfefd) {
            gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
            return;
        }
    }
#endif
    if (all(equal(checkColor, ivec3(254, 186, 1)))) {
        // One 240px glyph contains every pose. Atlas placement and batch
        // vertex order are independent of the two opposite font UV insets.
        vec2 corner = step(vec2(0.5), fract(UV0 * 256.0));
        vec2 origin = round(UV0 * 256.0) - corner * 240.0;
        texCoord0 = (origin + igorOffset(GameTime) + 0.01 + corner * 79.98) / 256.0;
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor *= sample_lightmap(Sampler2, UV2);
#endif
        return;
    }
    // Legendary ornaments use the same local coordinates at every GUI scale.
    if (checkColor.r == 255 && checkColor.g == 252 && checkColor.b >= 224 && checkColor.b < 232) {
        int side = checkColor.b - 224;
        if ((AnimatedParts[side / 2] & ((side & 1) == 0 ? 1 : 4)) != 0) {
            frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), float(4 + side));
        }
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#endif
        return;
    }
    if (checkColor.r == 254 && checkColor.g >= 181 && checkColor.g < 185) {
        int index = checkColor.g - 181;
        if ((AnimatedParts[index] & 2) != 0) {
            // Vortex uses one continuous wind field across the full glyph run.
            // Account for the 1px font advance on the mirrored end.
            if (index == 0 && AnimatedParts[0] == 7) {
                float extent = fract(UV0.x * 256.0) > 0.5 ? 23.0 : -22.0;
#ifdef IS_GUI
                gl_Position.x += ProjMat[0][0] * extent;
#else
                gl_Position.x += ProjMat[0][0] * (0.025 * extent);
#endif
            }
            // Carry the last half-slot under the spinning block, without
            // changing the font advances or the position of the nickname.
            if (index == 3 && (AnimatedParts[3] & 4) != 0 && fract(UV0.x * 256.0) > 0.5) {
#ifdef IS_GUI
                gl_Position.x += ProjMat[0][0] * 8.0;
#else
                gl_Position.x += ProjMat[0][0] * (0.025 * 8.0);
#endif
            }
            int tag = index == 3 ? 4 + ReelCount : index + 1;
            frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), float(tag*256 + checkColor.b));
        }
    }
    // The local coordinates interpolate across a stretched glyph,
    // independently of the size and position of its tile on the font atlas.
    bool cap = checkColor.r == 255 && checkColor.g == 252 && checkColor.b >= 192 && checkColor.b < 224;
    if (cap) {
        int index = (checkColor.b - 192) & 15;
        bool right = checkColor.b >= 208;
        if ((FrameFinishes[index] & (right ? 4 : 1)) != 0) {
            frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), right ? 3.0 : 1.0);
        }
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#endif
        return;
    }
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 166) {
        if ((FrameFinishes[checkColor.g - 150] & 2) != 0) {
            frameSurface = vec3(step(0.5, fract(UV0.x * 256.0)), float(checkColor.b), 2.0);
        }
    }
    // Epic frames 27..31 use complete repeats. Round the quad up to the
    // same complete tile count as the pack's epic spacing advances.
    if (checkColor.r == 254 && checkColor.g >= 176 && checkColor.g <= 180) {
        int columns = FrameWidths[checkColor.g - 150];
        bool fourTiles = checkColor.g == 177;
        int period = max(1, columns / (fourTiles ? 4 : 2));
        int extra = (period - checkColor.b % period) % period;
        bool flags = checkColor.g == 178 && FlagWidths.x > 0;
        if (flags) {
            int fixedWidth = FlagWidths.y + FlagWidths.z;
            int stepWidth = max(1, FlagWidths.x);
            int repeats = (max(0, checkColor.b - fixedWidth) + stepWidth - 1) / stepWidth;
            extra = fixedWidth + repeats * stepWidth - checkColor.b;
        }
        float u = UV0.x * 256.0;
        float side = step(0.5, fract(u));
        float dx = side * float(extra);
#ifdef IS_GUI
        gl_Position.x += ProjMat[0][0] * dx;
#else
        gl_Position.x += ProjMat[0][0] * (0.025 * dx);
#endif
        // The extra phase gives different name widths different stable patterns.
        float x = side * float(checkColor.b + extra) + float((checkColor.b & 31) * period);
        // Move into atlas texels only after positioning the glyph in font pixels.
        if (checkColor.g == 180) {
            columns *= Frame31Scale;
            period *= Frame31Scale;
            x *= float(Frame31Scale);
        }
        // Store the variant flag above the period byte, still in (-0.5, 0).
        int tag = period + (fourTiles ? 256 : 0);
        frameSurface = vec3(x, floor(u) - side * float(columns - 1), -float(tag) / 1024.0);
        // Negative atlas origins identify the ordered strip without reserving another glyph.
        if (flags) {
            float span = float(checkColor.b + extra);
            frameSurface = vec3(side * span, -1.0 - frameSurface.y, -span / 1024.0);
        }
    }
    // Each rare middle is a row of colour stops. Other frames opt in with two columns.
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 185 && frameSurface.z == 0.0) {
        int index = checkColor.g - 150;
        int columns = FrameWidths[index];
        bool rare = index >= 16 && index < 26;
        if (rare || columns == 2) {
            float u = UV0.x * 256.0;
            float side = step(0.5, fract(u));
            float width = float(checkColor.b);
            float inset = rare ? 0.5 : 1.0;
            float t = (side * width - inset) / max(1.0, width - 2.0 * inset);
            frameSurface = vec3(t, floor(u) - side * float(columns - 1), -float(columns));
        }
    }
    // The middle is drawn once, behind both caps. Only move the two
    // right vertices. Native camera-facing name tags use 0.025 blocks/px.
    if (checkColor.r == 254 && checkColor.g >= 150 && checkColor.g < 185) {
        float dx = float(checkColor.b - FrameWidths[checkColor.g - 150]);
        // FontTexture puts the left UV at +0.01 and right at -0.01
        // texels in its 256px atlas. GUI batches can start at any vertex.
        if (fract(UV0.x * 256.0) > 0.5) {
#ifdef IS_GUI
            gl_Position.x += ProjMat[0][0] * dx;
#else
            gl_Position.x += ProjMat[0][0] * (0.025 * dx);
#endif
        }
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
#endif
        if (checkColor.g == 179) vertexColor.rgb *= 0.70; // Prisoner chain highlights behind the name.
        return;
    }
#ifdef IS_GUI
    // New Drop slot. The five positive fractions below 0.5 are unused by name frames.
    if (checkColor.r == 255 && checkColor.g == 230 && checkColor.b >= 216 && checkColor.b <= 220) {
        frameSurface = vec3(step(vec2(0.5), fract(UV0 * 256.0)), float(checkColor.b - 215) / 16.0);
        vertexColor = vec4(1.0, 1.0, 1.0, Color.a);
        return;
    }
#endif
#ifdef IS_GUI
    // New Drop reward. A single dialog supplies 24 coincident glyphs.
    if (checkColor.r == 255 && checkColor.g == 230 && checkColor.b >= 192 && checkColor.b < 216) {
        int frame = int(mod(floor(GameTime * 12000.0), 24.0));
        vertexColor = vec4(1.0, 1.0, 1.0, checkColor.b - 192 == frame ? Color.a : 0.0);
        return;
    }
#endif
    // The server assigns the same exact marker to every actionbar icon.
    // Do not infer foreground markers from a range of dark text colors.
    if (isColorNear(checkColor, ivec3(78, 92, 36), 1) || isColorNear(checkColor, ivec3(170, 2, 2), 1)) {
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
        vertexColor = sample_lightmap(Sampler2, UV2);
#else
        vertexColor = vec4(1.0);
#endif
    } else if (isIconShadowColor(checkColor) || isColorNear(checkColor, ivec3(74, 3, 15), 1)) {
        vertexColor = vec4(0.0);
    }
}
