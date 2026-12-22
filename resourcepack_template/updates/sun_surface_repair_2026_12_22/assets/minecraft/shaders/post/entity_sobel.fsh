#version 330
#extension GL_ARB_separate_shader_objects : require

#define WIDTH 2
#include <lbc:exoperso_bloom.glsl>
#include <lbc:cunny_sun_corona.glsl>

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

vec4 outlineSample(vec2 uv) {
    vec4 value = texture(InSampler, uv);
    return (lbc_exoperso_record(value)||lbc_sun_corona_record(value)) ? vec4(0.0) : value;
}
void main() {
    // Preserve the Sun inside flag through the native outline blit, which runs
    // after first-person hands/fire and immediately before end-of-frame effects.
    ivec2 sunSize=textureSize(InSampler,0), sunPixel=ivec2(gl_FragCoord.xy);
    if(sunPixel.x>=sunSize.x-2&&(sunPixel.y==0||sunPixel.y==sunSize.y-1)) {
        bool sunInside=false;
        for(int x=1;x<=2;x++)for(int y=0;y<2;y++) {
            ivec4 tag=ivec4(round(texelFetch(InSampler,ivec2(sunSize.x-x,y==0?0:sunSize.y-1),0)*255.0));
            sunInside=sunInside||all(equal(tag,ivec4(83,85,78,0)));
        }
        if(sunInside){fragColor=vec4(83.0/255.0,85.0/255.0,78.0/255.0,1.0);return;}
    }
    vec4 center = outlineSample(texCoord);
    if (center.a <= 0.0001) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 oneTexel = 1.0 / InSize;
    float edgeStrength = 0.0;



    for (int x = -WIDTH; x <= WIDTH; x++) {
        for (int y = -WIDTH; y <= WIDTH; y++) {
            if (x == 0 && y == 0) {
                continue;
            }

            float nearAlpha = outlineSample(texCoord + vec2(float(x), float(y)) * oneTexel).a;
            edgeStrength = max(edgeStrength, abs(center.a - nearAlpha));
        }
    }

    float edgeAlpha = step(0.001, edgeStrength);
    float fillAlpha = center.a * 0.3;
    float outAlpha = max(fillAlpha, edgeAlpha);

    fragColor = vec4(center.rgb, outAlpha);
}
