// TAB nickname shadows. ASCII and frame glyphs may live on different atlases.
// Reconstruct the local background in GUI pixels, independently of GUI scale.
float tabColumn(int index, int x, int row) {
    uint packedLight = TabColumns[TabOffsets[index] + x];
    return float((packedLight >> (4 * clamp(row, 0, 7))) & 15u) / 15.0;
}

float tabStatic(int id, int span, int x, int y) {
    int index = id - 17;
    int columns = FrameWidths[id - 1];
    if (id < 27) {
        float u = clamp(float(x) / float(span - 1), 0.0, 1.0) * float(columns - 1);
        int a = int(floor(u));
        return mix(tabColumn(index, a, y), tabColumn(index, min(a + 1, columns - 1), y),
                   smoothstep(0.0, 1.0, fract(u)));
    }
    int column;
    if (id == 29 && FlagWidths.x > 0) {
        int stepSize = FlagWidths.x;
        int transition = FlagWidths.y;
        int fixedSize = transition + FlagWidths.z;
        int repeats = (max(0, span - fixedSize) + stepSize - 1) / stepSize;
        int width = fixedSize + repeats * stepSize;
        x += (width - span) / 2;
        int left = (repeats + 1) / 2 * stepSize;
        int tail = width - FlagWidths.z;
        int local = x - left;
        column = x < left ? x % stepSize
            : local < transition ? stepSize + local
            : x < tail ? stepSize + transition + (local - transition) % stepSize
            : 2 * stepSize + transition + x - tail;
    } else {
        int period = max(1, columns / (id == 28 ? 4 : 2));
        x += ((period - span % period) % period) / 2;
        uint phase = uint((x / period + span) & 31);
        uint variant = (0x69b4d2c9u >> phase) & 1u;
        if (id == 28) variant |= ((0xbae69894u >> phase) & 1u) << 1u;
        column = int(variant) * period + x % period;
    }
    return tabColumn(index, clamp(column, 0, columns - 1), y);
}

float tabLight(int id, int span, ivec2 pixel, float ticks) {
    // Transparent pixels depend on the sky behind TAB. Use a stable slate
    // estimate, so looking around never makes the lettering pulse.
    const vec3 slate = vec3(49.0, 64.0, 78.0) / 255.0;
    if (id < 17) return 0.22;
    if (id <= 31) return tabStatic(id, span, pixel.x, pixel.y);
    if ((AnimatedParts[id - 32] & 2) == 0) return 0.22;
    vec2 p = vec2(pixel) + vec2(0.0, 7.0);
    if (id == 35) {
        float travel = mod(ticks + float(span) - p.x - 0.5, 24000.0);
        float lane = 20.0 - mod(travel, 20.0);
        uint hash = uint(floor(travel / 20.0)) * 0x9e3779b9u;
        hash = (hash ^ (hash >> 16u)) * 0x7feb352du;
        int item = int(hash % uint(max(1, ReelCount)));
        ivec2 cell = clamp(ivec2((vec2(lane, p.y + 0.5) - 3.0) * (3.0 / 14.0)), ivec2(0), ivec2(2));
        float icon = float((TabIcons[item] >> (3 * (cell.x + 3 * cell.y))) & 7u) / 7.0;
        return mix(0.09, icon * 0.72, smoothstep(2.0, 5.0, min(lane, 20.0 - lane)));
    }
    vec4 background;
    if (id == 32) background = flurry(p, ticks);
    else if (id == 34) background = fireTrail(p, float(span), ticks);
    else {
        float phase = (p.x + 0.5) / float(span) * max(1.0, round(float(span) / 28.0))
                      + (p.y + 0.5) / 28.0 - ticks / 16.0;
        background = vec4(spectrum(phase), 0.39);
    }
    vec3 rgb = mix(slate, background.rgb, background.a);
    return sqrt(dot(rgb * rgb, vec3(0.2126, 0.7152, 0.0722))) * 0.95;
}

float tabRisk(float ink, float light, float detail) {
    float paper = light * light;
    float ratio = (max(ink, paper) + .05) / (min(ink, paper) + .05);
    return 1.0 - smoothstep(1.7 + detail, 4.1 + 3.2 * detail, ratio);
}

vec4 tabContour(ivec4 tag, ivec2 pixel, float ticks) {
    int id = tag.a - 160;
    int data = ((tag.r & 3) << 16) | (tag.g << 8) | tag.b;
    int team = data & 15;
    int span = data >> 11;
    pixel.x += 2 + ((data >> 4) & 127);
    // Relative luminance in vanilla formatting order. The contour keeps a
    // little chroma even at maximum contrast. No change to the letter fill.
    const float ink[16] = float[16](0.0, .029, .287, .317, .085, .114, .500, .402,
                                    .091, .156, .741, .807, .278, .284, .935, 1.0);
    const vec3 rim[16] = vec3[16](
        vec3(170,214,238), vec3(175,216,255), vec3(8,28,21), vec3(5,25,42),
        vec3(255,208,169), vec3(255,206,251), vec3(52,23,11), vec3(22,28,45),
        vec3(205,224,242), vec3(247,235,184), vec3(10,42,38), vec3(13,40,69),
        vec3(48,12,53), vec3(53,12,37), vec3(55,31,20), vec3(27,34,60));
    float l = tabLight(id, span, pixel, ticks);
    float v = ink[team];
    // At a stripe boundary a single high-contrast pixel does not make
    // the stroke readable. Feather the response over the rows it touches.
    float strength;
    if (id >= 17 && id <= 31) {
        float above = tabStatic(id, span, pixel.x, pixel.y - 1);
        float below = tabStatic(id, span, pixel.x, pixel.y + 1);
        float detail = smoothstep(.08, .42, max(abs(above - l), abs(below - l)));
        float nearby = max(tabRisk(v, above, detail), tabRisk(v, below, detail));
        strength = max(tabRisk(v, l, detail), .62 * nearby);
    } else {
        strength = tabRisk(v, l, id == 35 || id == 33 ? .76 : id >= 32 ? .36 : 0.0);
    }
    return vec4(rim[team] / 255.0, strength);
}
