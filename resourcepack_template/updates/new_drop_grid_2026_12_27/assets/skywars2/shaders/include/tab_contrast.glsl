// The glyph atlas may differ from the frame atlas. TabCells holds the actual
// centre artwork, including transparent cells and the one-pixel outer margin.
vec4 tabRGBA(uint v) {
    return vec4(uvec4(v, v >> 8u, v >> 16u, v >> 24u) & 255u) / 255.0;
}

vec4 tabCell(int index, int x, int row, int width) {
    ivec4 map = TabLayout[index];
    int pos = row * width + x;
    uint code = (TabCells[map.y + pos / map.w] >> ((pos % map.w) * map.z)) & ((1u << map.z) - 1u);
    return tabRGBA(TabPalette[map.x + int(code)]);
}

vec4 tabStatic(int id, int span, vec2 at) {
    int index = id - 17;
    int columns = FrameWidths[id - 1];
    if (id < 27) {
        float u = clamp(at.x / float(span), 0.0, 1.0) * float(columns - 1);
        int a = int(floor(u));
        int row = int(floor(at.y + 1.0));
        vec4 first = tabCell(index, a, row, columns);
        if (a == columns - 1) return first;
        vec4 last = tabCell(index, a + 1, row, columns);
        float weight = smoothstep(0.0, 1.0, fract(u));
        float alpha = mix(first.a, last.a, weight);
        return vec4(mix(first.rgb * first.a, last.rgb * last.a, weight) / max(alpha, 0.00001), alpha);
    }
    int column;
    int scale = id == 31 ? Frame31Scale : 1;
    int x = int(floor(at.x));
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
    // The font renderer insets the top and bottom UVs by .01 texel.
    // At 4x resolution a pixel centre can land exactly between atlas rows.
    float inset = scale > 1 ? 0.02 * (0.5 - (at.y + 6.0) / 20.0) : 0.0;
    int row = clamp(int(floor((at.y + 1.0) * float(scale) + inset)), 0, 10 * scale - 1);
    int sub = min(scale - 1, int(floor(fract(at.x) * float(scale) + 0.0005)));
    return tabCell(index, clamp(column, 0, columns - 1) * scale + sub, row, columns * scale);
}

vec4 tabSlot(vec2 xy, float width, float t) {
    float x = xy.x - width;
    float y = floor(xy.y);
    float travel = mod(t - x, 24000.0);
    float lane = 20.0 - mod(travel, 20.0);
    float shine = 1.0 - smoothstep(0.0,6.0,abs(mod(x+y*0.65-t*1.6+20.0,40.0)-20.0));
    vec3 base = vec3(0.135,0.041,0.135) + vec3(0.14,0.075,0.01)*shine;
    if (lane < 1.0) base += vec3(0.32,0.17,0.028);
    vec2 q = (vec2(lane,xy.y)-vec2(3.0))*16.0/14.0-0.5;
    if (q.x >= -0.5 && q.x < 15.5) {
        uint hash = uint(floor(travel / 20.0)) * 0x9e3779b9u;
        hash = (hash ^ (hash >> 16u)) * 0x7feb352du;
        int item = int(hash % uint(max(1, ReelCount)));
        // A transparent reel tile exposes the exact animated background.
        // Keep the original ink when the item colour is unknown.
        ivec2 cell = clamp(ivec2(floor((q+0.5)/4.0)), ivec2(0), ivec2(3));
        uint mask = TabOccupied[item >> 1] >> ((item & 1) * 16);
        if ((mask & (1u << (cell.y*4 + cell.x))) != 0u) return vec4(0.0);
    }
    float flash = 1.0-smoothstep(0.0,4.0,abs(mod(t,20.0)-11.0));
    float glint = casinoStar(vec2(mod(x-1.6*t+20.0,40.0)-20.0,y-3.0),3.0);
    glint = max(glint,casinoStar(vec2(mod(x+1.6*t+8.0,40.0)-20.0,y-16.0),2.5));
    glint = max(glint,flash*max(0.0,1.0-0.16*abs(x))*max(0.0,1.0-abs(xy.y-10.0)*0.13));
    return vec4(mix(base,vec3(1.0,0.96,0.64),glint),0.94);
}

vec4 tabFramePixel(int id, int span, vec2 at, float ticks) {
    if (id < 17 || at.x < 0.0 || at.x >= float(span) || at.y < -1.0 || at.y >= 9.0) return vec4(0.0);
    if (id <= 31) return tabStatic(id, span, at);
    if ((AnimatedParts[id - 32] & 2) == 0) return vec4(0.0);
    vec2 xy = at + vec2(0.0, 7.0);
    if (id == 35) return tabSlot(xy, float(span), ticks);
    if (id == 32) return flurry(floor(xy), ticks);
    if (id == 34) return fireTrail(floor(xy), float(span), ticks);
    float phase = xy.x / float(span) * max(1.0, round(float(span) / 28.0))
                  + xy.y / 28.0 - ticks / 16.0;
    float rail = abs(floor(xy.y) - 9.5);
    vec3 rgb = spectrum(phase);
    if (rail >= 6.5) return vec4(rail > 7.0 ? rgb : mix(rgb, vec3(1.0), 0.28), 1.0);
    return vec4(rgb, 0.39);
}

vec3 tabInk(ivec4 tag, vec2 pixel, float ticks) {
    int id = tag.a - 160;
    int data = ((tag.r & 3) << 16) | (tag.g << 8) | tag.b;
    int team = data & 15;
    int span = data >> 11;
    pixel.x += float(2 + ((data >> 4) & 127));
    vec4 paint = tabFramePixel(id, span, pixel, ticks);
    const vec3 ink[16] = vec3[16](
        vec3(0,0,0), vec3(0,0,170), vec3(0,170,0), vec3(0,170,170),
        vec3(170,0,0), vec3(170,0,170), vec3(255,170,0), vec3(170,170,170),
        vec3(85,85,85), vec3(85,85,255), vec3(85,255,85), vec3(85,255,255),
        vec3(255,85,85), vec3(255,85,255), vec3(255,255,85), vec3(255,255,255));
    vec3 glyph = ink[team] / 255.0;
    // The GUI shader cannot read the scene behind translucent frames.
    // A conservative TAB tint keeps dark blue readable in the open rails.
    vec3 background = mix(vec3(49,64,78)/255.0, paint.rgb, paint.a);
    const vec3 weights = vec3(0.2126, 0.7152, 0.0722);
    float paper = dot(background, weights);
    float value = dot(glyph, weights);
    float gap = mix(0.36, 0.51, paint.a);
    if (abs(value - paper) >= gap) return glyph;
    // Stay on the same side of the local luminance where possible. At
    // nearly black or white extrema the opposite side has more headroom.
    bool lift = paper < 0.42 || (paper < 0.58 && value > paper);
    float target = clamp(paper + (lift ? gap : -gap), 0.0, 1.0);
    float amount = lift ? (target - value) / max(1.0 - value, 0.001)
                        : (value - target) / max(value, 0.001);
    return mix(glyph, vec3(lift ? 1.0 : 0.0), clamp(amount, 0.0, 1.0));
}
