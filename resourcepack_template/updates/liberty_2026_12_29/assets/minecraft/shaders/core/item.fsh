#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <lbc:cunny_sun_art.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
vec4 lbcSunFragmentCoord;
#define gl_FragCoord lbcSunFragmentCoord
#include <minecraft:oit.glsl>
#undef gl_FragCoord
#include <lbc:bloom_rules.glsl>
#include <lbc:zone_window.glsl>
#include <lbc:meditation_warning.glsl>
#include <lbc:tmt_atlas.glsl>
#define LBC_ATLAS_GLITCH_FRAGMENT
#include <lbc:atlas_glitch.glsl>

uniform sampler2D Sampler0;

#ifdef GLINT
uniform sampler2D GlintSampler;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif
layout(location = 2) in vec4 vertexColor;
#ifndef OIT_ALPHA_ONLY
layout(location = 3) in vec4 lightMapColor;
layout(location = 4) in vec4 overlayColor;
#endif
layout(location = 5) in vec2 texCoord0;
#ifdef GLINT
layout(location = 6) in vec2 texCoordGlint;
#endif
layout(location = 9) flat in int zoneMaterial;
layout(location = 10) in vec3 zoneRelativePosition;
layout(location = 11) in float meditationWarningFade;
layout(location = 12) in float meditationWarningProgress;
layout(location = 13) in vec2 meditationWarningQuadCoord;

layout(location = 14) flat in uvec3 tmtTintSeed;
layout(location = 15) in vec4 tmtVertexLight;
layout(location = 7) flat in uvec4 tmtSourceCells;
layout(location = 8) flat in float atlasGlitchCode;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

#ifndef OIT_ALPHA_ONLY
vec4 calculateFinalColor(vec4 color, bool bypassLighting, bool bypassFog, bool preserveEmission) {
    if (!bypassLighting) {
        color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
        color *= vec4(lightMapColor.rgb, 1.0);

    }

    #ifdef GLINT
    vec4 glintColor = GlintAlpha * texture(GlintSampler, texCoordGlint);// Glint color modulator?
    // Matches BlendFuntion.GLINT
    // Alpha254 is a deliberate emissive material, including saber blades.
    // Foil still shades the hilt; its animated color must not erase the glow key.
    if (!preserveEmission) color.rgb += glintColor.rgb * glintColor.rgb;
    #endif

    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
    #else
    vec4 fogColor = FogColor;
    #endif

    if (bypassFog) {
        return color;
    }
    return apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
}
#endif

#define LBC_TIKTOK_FRAGMENT
#include <lbc:phone_hd_pixels.glsl>
void main() {
    lbcSunFragmentCoord=gl_FragCoord;
    gl_FragDepth=gl_FragCoord.z;
    if(zoneMaterial==22){
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z,1.);
        #else
        vec3 p=zoneRelativePosition;
        vec3 n=normalize(vertexColor.xyz);
        vec3 w=n*n; w*=w; w/=dot(w,vec3(1));
        // Mirrored projections avoid a hard join in the sugar crust. The
        // small secondary grain prevents repeating the same broad highlights.
        vec2 span=vec2(372.)/vec2(textureSize(Sampler0,0));
        vec3 q=p+vec3(.23*p.y+.11*p.z,.16*p.z-.13*p.x,.19*p.x-.21*p.y);
        vec3 tile=abs(fract(q*.061+vec3(.11,.24,.63))*2.-1.)-.5;
        vec3 crust=texture(Sampler0,texCoord0+span*tile.zy).rgb*w.x
                  +texture(Sampler0,texCoord0+span*tile.xz).rgb*w.y
                  +texture(Sampler0,texCoord0+span*tile.xy).rgb*w.z;
        vec2 fine=abs(fract((p.xy+p.zy*vec2(.71,-.24))*.43)*2.-1.)-.5;
        float grain=texture(Sampler0,texCoord0+span*fine).r;
        vec3 biscuit=mix(vec3(.32,.107,.041),vec3(.96,.57,.235),crust.r)*(.84+.29*grain);
        float sugar=smoothstep(.28,.79,crust.b+.14*grain+.32*n.y);
        // Keep the facial relief clear and let the icing collect on ledges.
        sugar*=mix(.48,.92,smoothstep(3.,7.,length(p.xy-vec2(0.,76.))));
        vec3 glaze=mix(biscuit,vec3(1.,.945,.84)*(.77+.3*crust.r),sugar);
        float diffuse=max(0.,dot(n,normalize(vec3(-.56,.84,.59))));
        float sparkle=pow(max(0.,dot(n,normalize(vec3(-.28,.80,.83)))),24.);
        vec3 baked=glaze*(.46+.62*diffuse+.11*n.y)+sparkle*(.12+.19*sugar);
        float flame=smoothstep(95.6,97.,p.y);
        baked=mix(baked,vec3(1.,.51,.07)+vec3(.25,.36,.25)*(grain+diffuse)*.56,flame);
        fragColor=calculateFinalColor(vec4(baked,1.),true,true,false);
        #endif
        return;
    }
    if(zoneMaterial==21){
        vec3 p=normalize(zoneRelativePosition);
        vec3 weight=pow(abs(p),vec3(5)); weight/=dot(weight,vec3(1));
        // The central pastry fills 62 percent of the photograph. Sample
        // inside its glaze on every axis and blend the projections.
        vec2 radius=350.0/vec2(textureSize(Sampler0,0));
        vec3 albedo=texture(Sampler0,texCoord0+radius*vec2(p.z,-p.y)).rgb*weight.x
                   +texture(Sampler0,texCoord0+radius*p.xz).rgb*weight.y
                   +texture(Sampler0,texCoord0+radius*vec2(p.x,-p.y)).rgb*weight.z;
        float spin=GameTime*1200.*.65;
        vec3 n=normalize(p/vec3(1.,.76+.22*p.y,.96));
        n.xz=mat2(cos(spin),sin(spin),-sin(spin),cos(spin))*n.xz;
        vec3 light=normalize(vec3(-.45,1.,.55));
        float highlight=pow(max(0.,dot(n,normalize(vec3(-.28,.8,.86)))),30.);
        vec4 cake=vec4(albedo*(.62+.53*max(0.,dot(n,light)))+.13*highlight,1);
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z,cake.a);
        #else
        fragColor=calculateFinalColor(cake,true,false,false);
        #endif
        return;
    }
    if(zoneMaterial==20) {
        if(!gl_FrontFacing)discard;
        vec4 ice=texture(Sampler0,texCoord0);
        if(zoneRelativePosition.z>0.0) {
            // Discard the covered square, leaving only genuinely exposed ledges.
            // A narrow feather absorbs quantized yaw and display interpolation.
            float edge=max(abs(zoneRelativePosition.x),abs(zoneRelativePosition.y))-zoneRelativePosition.z;
            ice.a*=smoothstep(-0.012,0.018+0.02*zoneRelativePosition.z,edge);
        }
        ice.a*=ColorModulator.a;
        if(ice.a<0.001)discard;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z,ice.a);
        #else
        fragColor=calculateFinalColor(ice,true,false,false);
        #endif
        return;
    }
    if(zoneMaterial==18) {
        vec3 ray=normalize(vec3(meditationWarningQuadCoord,-1.0));
        // Keep a distant sun as a subpixel luminous point, independent of far clip.
        float r=max(100.0,length(zoneRelativePosition)*2.0/(ScreenSize.y*abs(ProjMat[1][1])));
        float hit;
        vec4 sun=lbc_sun_art(zoneRelativePosition,ray,GameTime*1200.0,r,transpose(mat3(ModelViewMat)),hit);
        // Corona is composited from the outline record after clouds; no halo depth writes.
        if(sun.a<0.99)discard;
        vec4 clip=ProjMat*vec4(ray*max(0.05,hit),1.0);
        float depth=clip.z/clip.w;
        #ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        depth=depth*0.5+0.5;
        #endif
        gl_FragDepth=clamp(depth,0.0,1.0);
        lbcSunFragmentCoord.z=gl_FragDepth;
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragDepth,sun.a);
        #else
        fragColor=calculateFinalColor(sun,true,true,true);
        #endif
        return;
    }

    if (tmtTintSeed.z != 0u) {
        vec3 rgb = lbc_tiktok_colour(uvec3(tmtTintSeed.x, tmtTintSeed.y >> 8u, tmtTintSeed.y & 255u), meditationWarningFade);
        vec4 phone = vec4(rgb, ColorModulator.a);
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z, phone.a);
        #else
        fragColor = calculateFinalColor(phone, true, true, true);
        #endif
        return;
    }
    if (zoneMaterial == 2 || zoneMaterial == 3) {
        // Same 8x8 / 52-pixel circle and palette as the original radar particle.
        vec2 pixel = floor(clamp(meditationWarningQuadCoord, 0.0, 0.99999) * 8.0) - 3.5;
        if (dot(pixel,pixel) > 16.0) discard;
        vec4 radar = vec4((zoneMaterial == 2 ? vec3(20,209,255) : vec3(255,170,0)) / 255.0, ColorModulator.a);
        #ifdef OIT_ALPHA_ONLY
        executeAlphaOnlyPhase(gl_FragCoord.z,radar.a);
        #else
        fragColor = calculateFinalColor(radar,true,true,false);
        #endif
        return;
    }
    vec4 rawColor = texture(Sampler0, texCoord0);
    // Dedicated sprite AND reserved component tint: no broad texture/color classifier.
    bool isTmt = lbc_tmt_carrier(rawColor, tmtTintSeed.x);
    if (isTmt) rawColor = lbc_tmt_collage(Sampler0, meditationWarningQuadCoord, tmtTintSeed.y, tmtSourceCells);
    // The native item material has to stay opaque/cutout. The reserved face tint
    // permits an exact atlas texel lookup independently of color filtering and mipmaps.
    uvec3 faceTint = uvec3(tmtTintSeed.x, tmtTintSeed.y >> 8u, tmtTintSeed.y & 255u);
    bool bloomFace = !isTmt && all(equal(faceTint, LBC_BLOOM_TINT));
    int alphaMarker = isTmt || bloomFace ? 255 : int(round(rawColor.a * 255.0));
    if (bloomFace) {
        ivec2 atlasSize = textureSize(Sampler0, 0);
        ivec2 texel = clamp(ivec2(texCoord0 * vec2(atlasSize)), ivec2(0), atlasSize - 1);
        vec4 material = texelFetch(Sampler0, texel, 0);
        if (material.a == 1.0 && lbc_bloom_rule(material.rgb) >= 0) {
            rawColor = material;
            alphaMarker = 254;
        }
    }
    float meditationBase = isTmt ? -1.0 : lbc_meditation_warning_base_alpha(rawColor);
    bool isMeditationWarning = meditationBase >= 0.0;
    bool isZoneBorder = zoneMaterial != 0;
    #ifndef OIT_ALPHA_ONLY
    // Decode service sprites before shifting. Their markers drive the zone,
    // meditation, radar and procedural-item effects and must stay intact.
    if (atlasGlitchCode > 0.0 && !isTmt && !isMeditationWarning && !isZoneBorder &&
        alphaMarker != 254 && alphaMarker != 130) {
        rawColor.rgb = lbc_atlas_glitch_rgb(Sampler0, texCoord0, atlasGlitchCode, rawColor.rgb);
    }
    #endif
    bool bypassLighting = isMeditationWarning || isZoneBorder || alphaMarker == 254 || alphaMarker == 130;
    bool bypassFog = bypassLighting;
    // Only the requested 1x1, 10%-opaque blue fallback is drawn here.
    // All energy detail belongs to the post effect.
    vec4 color = isMeditationWarning
        ? vec4(lbc_meditation_warning_color(rawColor, meditationWarningProgress), meditationBase * clamp(meditationWarningFade, 0.0, 1.0) * ColorModulator.a)
        : (isZoneBorder ? vec4(0.20, 0.52, 0.96, 26.0 / 255.0) : rawColor);
    if (!isTmt && lbc_meditation_warning_is_ring(rawColor)) {
        // Double-sided model: draw only the facing quad, also on no-cull layers.
        if (!gl_FrontFacing) discard;
        color.a *= lbc_meditation_warning_ring_coverage(meditationWarningQuadCoord);
    }
    if (isZoneBorder) {
        color.a *= lbc_zone_window(zoneRelativePosition);
        if (color.a <= 0.0) discard;
    }
    #ifdef ALPHA_CUTOUT
    if (color.a < ((isMeditationWarning || isTmt) ? 0.00001 : (isZoneBorder ? 0.005 : ALPHA_CUTOUT))) {
        discard;
    }
    #endif

    if (isMeditationWarning) {
        if (color.a <= 0.00001) discard;
    } else if (isZoneBorder) {
        color.a *= ColorModulator.a;
    } else if (alphaMarker == 254) {
        color = vec4(rawColor.rgb, 1.0);
    } else if (alphaMarker == 130) {
        color = vec4(rawColor.rgb, 0.5);
    } else if (isTmt || bloomFace) {
        color *= tmtVertexLight * ColorModulator;
    } else {
        color *= vertexColor * ColorModulator;
    }

    #ifdef GLINT
    if (!isTmt) color.a = max(color.a, GlintAlpha);
    #endif

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color, bypassLighting, bypassFog, alphaMarker == 254);
    #ifndef OIT
    // The cutout pass can preserve the alpha byte without translucent blending.
    fragColor = lbc_bloom_unmarked(fragColor);
    if (alphaMarker == 254 && lbc_bloom_rule(rawColor.rgb) >= 0) fragColor.a = 254.0 / 255.0;
    #endif
    #endif
}
