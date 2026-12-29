#ifndef LBC_PHONE_PALETTE
#define LBC_PHONE_PALETTE
// The original 256 colours are 64 map colours with four integer shades.
// Dynamic indexing of the old uvec3[256] caused large per-fragment scratch
// allocations on Intel, even for ordinary players with no phone.
vec3 lbc_phone_rgb(uint pixel) {
    uint packedRgb;
    switch ((pixel >> 2u) & 63u) {
        case 1u: packedRgb = 0x7fb238u; break;
        case 2u: packedRgb = 0xf7e9a3u; break;
        case 3u: packedRgb = 0xc7c7c7u; break;
        case 4u: packedRgb = 0xff0000u; break;
        case 5u: packedRgb = 0xa0a0ffu; break;
        case 6u: packedRgb = 0xa7a7a7u; break;
        case 7u: packedRgb = 0x007c00u; break;
        case 8u: packedRgb = 0xffffffu; break;
        case 9u: packedRgb = 0xa4a8b8u; break;
        case 10u: packedRgb = 0x976d4du; break;
        case 11u: packedRgb = 0x707070u; break;
        case 12u: packedRgb = 0x4040ffu; break;
        case 13u: packedRgb = 0x8f7748u; break;
        case 14u: packedRgb = 0xfffcf5u; break;
        case 15u: packedRgb = 0xd87f33u; break;
        case 16u: packedRgb = 0xb24cd8u; break;
        case 17u: packedRgb = 0x6699d8u; break;
        case 18u: packedRgb = 0xe5e533u; break;
        case 19u: packedRgb = 0x7fcc19u; break;
        case 20u: packedRgb = 0xf27fa5u; break;
        case 21u: packedRgb = 0x4c4c4cu; break;
        case 22u: packedRgb = 0x999999u; break;
        case 23u: packedRgb = 0x4c7f99u; break;
        case 24u: packedRgb = 0x7f3fb2u; break;
        case 25u: packedRgb = 0x334cb2u; break;
        case 26u: packedRgb = 0x664c33u; break;
        case 27u: packedRgb = 0x667f33u; break;
        case 28u: packedRgb = 0x993333u; break;
        case 29u: packedRgb = 0x191919u; break;
        case 30u: packedRgb = 0xfaee4du; break;
        case 31u: packedRgb = 0x5cdbd5u; break;
        case 32u: packedRgb = 0x4a80ffu; break;
        case 33u: packedRgb = 0x00d93au; break;
        case 34u: packedRgb = 0x815631u; break;
        case 35u: packedRgb = 0x700200u; break;
        case 36u: packedRgb = 0xd1b1a1u; break;
        case 37u: packedRgb = 0x9f5224u; break;
        case 38u: packedRgb = 0x95576cu; break;
        case 39u: packedRgb = 0x706c8au; break;
        case 40u: packedRgb = 0xba8524u; break;
        case 41u: packedRgb = 0x677535u; break;
        case 42u: packedRgb = 0xa04d4eu; break;
        case 43u: packedRgb = 0x392923u; break;
        case 44u: packedRgb = 0x876b62u; break;
        case 45u: packedRgb = 0x575c5cu; break;
        case 46u: packedRgb = 0x7a4958u; break;
        case 47u: packedRgb = 0x4c3e5cu; break;
        case 48u: packedRgb = 0x4c3223u; break;
        case 49u: packedRgb = 0x4c522au; break;
        case 50u: packedRgb = 0x8e3c2eu; break;
        case 51u: packedRgb = 0x251610u; break;
        case 52u: packedRgb = 0xbd3031u; break;
        case 53u: packedRgb = 0x943f61u; break;
        case 54u: packedRgb = 0x5c191du; break;
        case 55u: packedRgb = 0x167e86u; break;
        case 56u: packedRgb = 0x3a8e8cu; break;
        case 57u: packedRgb = 0x562c3eu; break;
        case 58u: packedRgb = 0x14b485u; break;
        case 59u: packedRgb = 0x646464u; break;
        case 60u: packedRgb = 0xd8af93u; break;
        case 61u: packedRgb = 0x7fa796u; break;
        default: return vec3(0);
    }
    uvec3 rgb = uvec3(packedRgb >> 16u, (packedRgb >> 8u) & 255u, packedRgb & 255u);
    uint shade = uvec4(180u, 220u, 255u, 135u)[pixel & 3u];
    return vec3((rgb * shade) / 255u);
}
#endif
