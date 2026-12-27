// The frame moves in its own pixel grid, independent of GUI scale or world distance.
// The nickname is a separate, later glyph run and is never sampled or recoloured.
const vec3 IceRamp[6] = vec3[6](
    vec3(21,53,121), vec3(18,103,172), vec3(23,183,223),
    vec3(103,245,255), vec3(179,252,255), vec3(249,255,255));
const vec3 Spectrum[6] = vec3[6](
    vec3(255,88,136), vec3(255,173,87), vec3(255,233,104),
    vec3(96,241,170), vec3(73,202,255), vec3(173,130,255));
const vec3 HeatRamp[6] = vec3[6](
    vec3(142,23,84), vec3(228,49,37), vec3(255,117,27),
    vec3(255,187,36), vec3(255,243,113), vec3(255,253,225));

vec3 spectrum(float phase) {
    float hue = fract(phase) * 6.0;
    int i = int(hue) % 6;
    return mix(Spectrum[i], Spectrum[(i+1)%6], smoothstep(0.0,1.0,fract(hue))) / 255.0;
}

vec4 windCone(vec2 p, float ticks) {
    // Two flared, curved wakes. Each ribbon rotates around the horizontal
    // axis. Project Y and use depth to light the part facing the camera.
    if (p.x>22.0) return vec4(0.0);
    float y = p.y - 9.5;
    float shade = -1.0;
    for (int i=0; i<2; ++i) {
        float u = p.x - float(i)*8.0;
        if (u < 0.0) continue;
        float s=u/(i==0?22.0:14.0);
        float angle=ticks*0.31415927 - s*6.2831853 + float(i)*2.1;
        vec2 axis = vec2(sin(angle),cos(angle));
        // Ease around a rounded tip, then curl the tail back towards the rail.
        float r=(i==0?7.0:4.2)*sqrt(1.0-(1.0-s)*(1.0-s));
        float lift=sin(3.141593*s);
        float bend=lift*(1.55*sin(6.2831853*s)+1.2*axis.x);
        float side = y < 0.0 ? -1.0 : 1.0;
        float edge=abs(abs(y)-r-side*bend);
        if (edge<1.2) shade=max(shade,edge>0.8 ? 1.0 : floor(3.25+1.74*side*axis.y));
        if (i==1 && abs(y-r*axis.x)<0.74) shade=max(shade,axis.y>0.0?5.0:0.0);
    }
    if (p.x>=20.0 && abs(y)>=6.0 && abs(y)<8.0) shade=max(shade,3.0);
    vec2 spark = abs(p-vec2(3.0,4.0));
    if (spark.x+spark.y <= step(0.45,sin(ticks*0.628319))) shade=5.0;
    if (shade<0.0) return vec4(0.0);
    return vec4(IceRamp[int(min(shade,5.0))]/255.0,1.0);
}

vec4 legendCap(vec4 texel, vec2 uv, int id, float ticks) {
    float width=id<6?32.0:24.0;
    vec2 p = floor(uv*vec2(width,20.0));
    bool right = (id&1)!=0;
    if (right) p.x=width-1.0-p.x;
    if (id<6) return windCone(p,ticks+(right?5.0:0.0));
    if (p.x>14.0) return vec4(0.0);
    if (texel.a<0.1) return texel;
    if (id<8) {
        // Keep the cloud highlights white while the coloured arc races by.
        if ((p.y<6.0 || p.y>=14.0) && min(texel.r,min(texel.g,texel.b))<0.6 && p.x>=7.0) {
            float arc=(p.x-14.0)-max(0.0,6.5-abs(p.y-9.5));
            texel.rgb=spectrum(((right?-arc:arc)+p.y)/28.0-ticks/16.0);
        } else if (p.y<6.0 || p.y>=14.0) {
            texel.rgb=mix(texel.rgb,vec3(1.0),step(0.0,sin(p.x+ticks*0.785398)));
        }
        return texel;
    }
    // A six-tone ignition pulse propagates out from each explosion.
    float d=length(p-vec2(7.0,9.5));
    float ring=mod(ticks+(right?7.0:0.0),15.0);
    if (abs(d-ring)<1.3) texel.rgb=HeatRamp[d<6.0?5:4]/255.0;
    else if (d>7.5 && ring<5.0) texel.rgb=HeatRamp[1]/255.0;
    return texel;
}

vec4 flurry(vec2 p, float t) {
    float rail=abs(p.y-9.5);
    float lane=p.y<10.0 ? 0.0 : 1.0;
    float x=mod(p.x-floor(t*(lane==0.0?1.0:0.75))+lane*13.0+12.0,24.0)-12.0;
    float y=rail-6.5;
    vec2 a=abs(vec2(x,y));
    if (max(a.x,a.y)<=2.0 && (a.x==0.0 || a.y==0.0 || a.x==a.y)) {
        return vec4(IceRamp[(a.x+a.y<=1.0)?5:3]/255.0,1.0);
    }
    if (rail==6.5 || rail==7.5) {
        int c=rail==7.5?2:4;
        return vec4(IceRamp[c]/255.0,1.0);
    }
    if (rail<6.5 && mod(p.x+p.y*7.0-floor(t*0.5),31.0)<1.0)
        return vec4(IceRamp[4]/255.0,0.55);
    return vec4(0.0);
}

bool letterPixel(ivec2 cell, bool isV) {
    if (cell.x<0 || cell.x>6 || cell.y<0 || cell.y>8) return false;
    if (isV) return abs(cell.x-3)==3-cell.y/3 || abs(cell.x-3)==(2-cell.y/3);
    return cell.y<2 || cell.y>6 || abs(cell.x+cell.y-7)<=1;
}

vec4 fireTrail(vec2 p,float width,float t) {
    float rail=abs(p.y-9.5);
    if (rail>7.5) return vec4(0.0);
    if (rail>=6.5) {
        int c=rail>7.0?1:3;
        if (mod(p.x-floor(t*2.0)+p.y,16.0)<3.0) ++c;
        return vec4(HeatRamp[c]/255.0,1.0);
    }
    vec3 base=vec3(0.33,0.045,0.08);
    float opacity=0.36;
    // Each event lives for twelve ticks, with a different row, span and hue.
    for (int i=3;i>=0;--i) {
        float n=mod(floor(t/3.0)-float(i),80.0);
        float y=4.0+mod(n*7.0+floor(n/4.0)*3.0,12.0);
        if (p.y!=y) continue;
        float fade=1.0-(mod(t,3.0)+3.0*float(i))/12.0;
        float start=fract(n*0.618034)*width*0.52;
        float span=width*(0.42+0.48*fract(n*0.414214));
        if (p.x>=start && p.x<start+span) {
            base=mix(base,HeatRamp[mod(n,2.0)<1.0?2:4]/255.0,fade);
            opacity+=0.56*fade;
        }
    }
    // Z and V are ten ticks apart. Each takes twenty ticks from entry to exit.
    float x=floor(mod(t,20.0)*(width+7.0)/20.0)-7.0;
    float v=floor(mod(t+10.0,20.0)*(width+7.0)/20.0)-7.0;
    bool mark=letterPixel(ivec2(p-vec2(x,6.0)),false) != letterPixel(ivec2(p-vec2(v,6.0)),true);
    if (mark) return vec4(1.0-base,0.65);
    return vec4(base,opacity);
}

vec4 animatedFrame(vec4 texel, vec3 surface, float ticks) {
    int key=int(round(surface.z));
    if (key<256) return legendCap(texel,surface.xy,key,ticks);
    float width=float(key&255);
    vec2 p=floor(surface.xy*vec2(width,20.0));
    if (key<512) return flurry(p,ticks);
    if (key>=768) return fireTrail(p,width,ticks);
    float rail=abs(p.y-9.5);
    if (rail>7.5) return vec4(0.0);
    float phase=surface.x*max(1.0,round(width/28.0))+surface.y*(20.0/28.0)-ticks/16.0;
    vec3 rgb=spectrum(phase);
    if (rail>=6.5) return vec4(rail>7.0?rgb:mix(rgb,vec3(1.0),0.28),1.0);
    return vec4(rgb,0.39);
}
