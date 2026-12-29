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

// Hand-drawn rows, one hex digit per font pixel. 0..5 index IceRamp,
// f is empty. The two-pixel rails meet the sloped lip on the right.
const uvec3 iceFunnel[20]=uvec3[20](
    uvec3(0xffffffffu,0xffffffffu,0xffffffffu),
    uvec3(0xffffffffu,0xff2332ffu,0xffffffffu),
    uvec3(0xffffffffu,0xf3444432u,0x222222ffu),
    uvec3(0xffffffffu,0x35432134u,0x444444ffu),
    uvec3(0xffffffffu,0x25410013u,0xffffffffu),
    uvec3(0xffffff23u,0x13410001u,0x3fffffffu),
    uvec3(0xfffff354u,0x13410000u,0x13ffffffu),
    uvec3(0xfffff344u,0x12431000u,0x013fffffu),
    uvec3(0xfffff354u,0x12341000u,0x013fffffu),
    uvec3(0xffff1354u,0x12342100u,0x0013ffffu),
    uvec3(0xfff24235u,0x12144210u,0x0013ffffu),
    uvec3(0xfff35134u,0x42113431u,0x0013ffffu),
    uvec3(0xfff34213u,0x44321234u,0x2113ffffu),
    uvec3(0xfff12431u,0x23443213u,0x4432ffffu),
    uvec3(0xffff1234u,0x21123443u,0x2332ffffu),
    uvec3(0xfffff243u,0xff112344u,0x45532fffu),
    uvec3(0xffff243fu,0xfffff112u,0x234444ffu),
    uvec3(0xfff243ffu,0xffffffffu,0xf12222ffu),
    uvec3(0xf3442fffu,0xffffffffu,0xffffffffu),
    uvec3(0x2321ffffu,0xffffffffu,0xffffffffu)
);

// Rotate the ice around the slanted opening. Continue the same flow down
// the visible face of successive coils with a phase lag towards the tip.
// This independent six-tick rotation never displaces a silhouette pixel.
int spinningIce(int ink, float x, float row, float spin) {
    float dy=row-8.5;
    float dx=x-14.2-0.44*dy;
    vec2 normal=vec2(dx/3.5,dy/7.0);
    float radius=length(normal);
    if (dx>=-4.9 && radius<1.38 && x<20.0) {
        normal/=max(0.15,radius);
    } else if (dx<0.0) {
        float v=clamp((row-18.5+0.91*x)/max(1.0,0.68*x),-1.0,1.0);
        normal=vec2(-sqrt(max(0.0,1.0-v*v)),v);
        spin+=0.72*(11.0-x);
    } else return ink;
    float light=dot(normal,vec2(cos(spin),-sin(spin)));
    int shift=light>0.955?2:(light>0.65?1:(light< -0.65?-1:0));
    return clamp(ink+shift,0,5);
}

vec4 windCone(vec2 p, float ticks, bool mirrored, float along) {
    float x=p.x, y=p.y-9.5, r=abs(y);
    float turn=mod(ticks,8.0)/8.0;
    float angle=turn*6.283185307;
    int shade=-1;
    if (x<=22.0) {
        if (x>=17.0 && (r==6.5 || r==7.5)) shade=r==7.5?2:4;
        // The narrow end sweeps vertically in whole pixels, leaving
        // the lip and both joins stationary. Rotate the far end 180 degrees.
        // The last two columns travel together to keep the pointed tip
        // connected. Lift it inwards to make room for a two-pixel swing.
        float distanceFromTip=max(0.0,x-1.0);
        float sway=max(0.0,min(1.0+0.14*distanceFromTip,(11.0-x)*0.43));
        float lift=max(0.0,1.0-distanceFromTip*0.25);
        float direction=mirrored?-1.0:1.0;
        int column=int(x);
        int row=int(mirrored?19.0-p.y:p.y)-int(round(sin(0.3*distanceFromTip-direction*angle)*sway-lift));
        if (column<22 && row>=0 && row<20) {
            uint word=iceFunnel[row][column>>3];
            int ink=int((word>>((7-(column&7))*4))&15u);
            if (ink<6) {
                float spin=direction*mod(ticks,6.0)*(6.283185307/6.0);
                shade=spinningIce(ink,x,float(row),spin);
            }
        }
    }
    float alpha=shade>=0?1.0:0.0;
    if (x>=15.0) {
        // Keep both trajectories continuous through the depth crossover.
        // Project perpendicular to the local slope before covering the edge.
        float u=x-15.0;
        // One longitudinal phase carries both wakes from left to right.
        float phase=mod(ticks,24.0)*(6.283185307/24.0)-along*0.18;
        float root=max(0.0,1.0-u/15.0);
        float amplitude=7.6*(1.0-root*root);
        float s=sin(phase), z=cos(phase);
        float slope=(15.2/15.0)*root*s+(mirrored?0.18:-0.18)*amplitude*z;
        float trail=1.0-smoothstep(24.0,44.0,x);
        vec2 d=(y+vec2(-1.0,1.0)*amplitude*s)*inversesqrt(1.0+slope*slope);
        vec2 light=smoothstep(-0.75,0.75,vec2(z,-z));
        vec2 width=(0.86+0.31*light)*mix(0.45,1.0,trail)*mix(0.65,1.0,smoothstep(0.0,2.0,u));
        vec2 cover=1.0-smoothstep(width-0.62,width+0.62,abs(d));
        int arm=cover.x*(1.0+light.x)>=cover.y*(1.0+light.y)?0:1;
        float dim=smoothstep(20.0,25.0,x)*(1.0-smoothstep(4.5,6.5,abs(y)));
        // Eight coverage levels leave the faintest visible edge above text's
        // 0.1 alpha discard while preserving the original six ice colours.
        float strength=round(8.0*max(cover.x,cover.y)*trail*(1.0-0.76*dim))*0.125;
        if (strength>0.0) {
            int color=int(round(1.0+3.0*light[arm]));
            if (d[arm]<0.35*width[arm]) color++;
            if (shade<0 || strength>=0.5) shade=color;
            alpha=max(alpha,strength);
        }
    }
    if (shade<0) return vec4(0.0);
    return vec4(IceRamp[shade]/255.0,alpha);
}

vec4 legendCap(vec4 texel, vec2 uv, int id, float ticks) {
    float width=id<6?32.0:24.0;
    vec2 p = floor(uv*vec2(width,20.0));
    bool right = (id&1)!=0;
    if (right) p.x=width-1.0-p.x;
    if (id<6) {
        if (AnimatedParts[0]!=7) return windCone(p,ticks,right,p.x-15.0);
        vec2 point=abs(p-vec2(3.0,right?16.0:3.0));
        float halo=step(0.56,cos((ticks+(right?8.0:0.0))*0.31415927));
        return point.x+point.y<=halo?vec4(IceRamp[5]/255.0,1.0):vec4(0.0);
    }
    if (p.x>14.0) return vec4(0.0);
    if (id<8) {
        // The middle completes an integer number of colour cycles. Both
        // ends can continue that phase into the bend without knowing its length.
        if (texel.a<0.1) {
            float rail=abs(p.y-9.5);
            // The mirrored cap starts one texel beyond the middle's right edge.
            if (p.x>=(right?15.0:14.0) || p.x<7.0 || rail>=6.5) return vec4(0.0);
            float along=right?14.5-p.x:p.x-13.5;
            float bend=1.0-smoothstep(7.0,14.0,p.x);
            float alpha=0.39*smoothstep(6.0,9.0,p.x);
            float hue=(along+p.y+0.5+sign(along)*bend*(6.5-rail))/28.0;
            return vec4(spectrum(hue-ticks/16.0),alpha);
        }
        // Keep the cloud highlights white while the coloured arc races by.
        if ((p.y<6.0 || p.y>=14.0) && min(texel.r,min(texel.g,texel.b))<0.6 && p.x>=7.0) {
            float arc=(p.x-14.0)-max(0.0,6.5-abs(p.y-9.5));
            texel.rgb=spectrum(((right?-arc:arc)+p.y)/28.0-ticks/16.0);
        } else if (p.y<6.0 || p.y>=14.0) {
            texel.rgb=mix(texel.rgb,vec3(1.0),step(0.0,sin(p.x+ticks*0.785398)));
        }
        return texel;
    }
    if (texel.a<0.1) return texel;
    // A six-tone ignition pulse propagates out from each explosion.
    float d=length(p-vec2(7.0,9.5));
    float ring=mod(ticks+(right?7.0:0.0),15.0);
    if (abs(d-ring)<1.3) texel.rgb=HeatRamp[d<6.0?5:4]/255.0;
    else if (d>7.5 && ring<5.0) texel.rgb=HeatRamp[1]/255.0;
    return texel;
}

vec4 flurry(vec2 p, float t) {
    float rail=abs(p.y-9.5);
    // Keep the ice clear of the letters. Only fine snow crosses the name.
    if (rail<4.5) {
        if ((int(p.x)+int(p.y)*7+12000-int(t*0.5))%30==0)
            return vec4(IceRamp[4]/255.0,0.55);
        return vec4(0.0);
    }
    float lane=p.y<10.0?0.0:1.0;
    float y=rail-6.5;
    int shade=y==0.0?4:(y==1.0?2:-1);

    // Every other shard grows outwards. Offset the lower row and alternate
    // the lean on each successive pair, keeping a single bright ice facet.
    int u=int(p.x)+int(lane)*6+2;
    int cell=(u>>3)&3;
    float lean=(cell==0||cell==3)?1.0:-1.0;
    float dx=float((u&7)-4);
    float depth=(cell&1)==0?-y:y-1.0;
    float side=dx-lean*depth;
    if (depth>=0.0 && abs(side)<=2.0-depth)
        shade=side==0.0?4:(side<0.0?1:2);

    // A diagonal white glint runs over the rails and blooms briefly at
    // each facet. Keep its phase fixed across all pixels of the same star.
    float sweep=p.x+lane*24.0-1.6*t;
    float band=abs(mod(sweep+y+24.0,48.0)-24.0);
    if (shade>=0 && band<3.0) shade=band<1.0?5:min(shade+1,5);
    vec2 ray=abs(vec2(dx-lean,depth-1.0));
    if (ray.x==0.0 || ray.y==0.0) {
        float facet=(cell&1)==0?-1.0:2.0;
        float pulse=abs(mod(sweep-dx+lean+facet+24.0,48.0)-24.0);
        if (ray.x+ray.y<2.6-0.55*pulse) shade=5;
    }
    if (shade<0) return vec4(0.0);
    return vec4(IceRamp[shade]/255.0,1.0);
}


// The two ends use the very same flake positions as the middle, even
// when the name is shorter than one snowflake interval.
vec4 vortexStrip(vec2 p, float width, float ticks) {
    float reach=min(p.x,width-1.0-p.x);
    vec4 ink=reach>=0.0?flurry(p,ticks):vec4(0.0);
    if (AnimatedParts[0]==7) {
        float left=p.x+22.0, right=width+22.0-p.x;
        bool mirrored=right<left;
        float x=min(left,right);
        if (x<44.0) {
            vec4 gust=windCone(vec2(x,p.y),ticks,mirrored,left-15.0);
            if (gust.a>=0.1) {
                if (ink.a==1.0) ink.rgb=mix(ink.rgb,gust.rgb,gust.a);
                else ink=gust;
            }
        }
    }
    // At either tip both tracks occupy the same half of the glyph.
    for (int track=0;track<2;++track) {
        bool top=track==0;
        if (reach>=-6.0 && top!=(p.y<10.0)) continue;
        int shift=int(ticks*(top?1.0:0.75));
        int dx=(int(p.x)+24000-shift+(top?0:13)+12)%24-12;
        if (abs(dx)<=2) {
            float center=p.x-float(dx);
            float distanceFromEnd=min(center+22.0,width+22.0-center);
            float lane=0.5+round(6.0*smoothstep(1.0,17.0,distanceFromEnd));
            float bend=round(9.0*(1.0-smoothstep(0.0,14.0,distanceFromEnd)));
            float axis=9.5+(center<0.5*width?bend:-bend);
            vec2 a=abs(vec2(float(dx),p.y-axis+(top?lane:-lane)));
            float size=distanceFromEnd<12.0?0.0:(distanceFromEnd<18.0?1.0:2.0);
            if (max(a.x,a.y)<=size && (a.x==0.0 || a.y==0.0 || (size>1.0 && a.x==a.y)))
                ink=vec4(IceRamp[(a.x+a.y<=1.0)?5:3]/255.0,1.0);
        }
    }
    return ink;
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

// One revolution per second. Measure distance from the payout gate so even
// a 1-letter nickname gets a flash exactly when the centre of a slot exits.
vec3 casinoLamp(int index, float ticks) {
    const vec3 lights[3] = vec3[3](vec3(1.0,0.07,0.21), vec3(0.10,0.51,1.0), vec3(0.08,1.0,0.52));
    float glow = 0.5 + 0.5*cos(6.2831853*(ticks/12.0 - float(index)/3.0));
    return lights[index%3]*(0.61+0.55*glow) + vec3(0.42*glow*glow);
}

float casinoStar(vec2 d, float r) {
    d=abs(d);
    return (1.0-smoothstep(0.25,1.0,min(d.x,d.y))) *
           (1.0-smoothstep(0.15,r+0.2,max(d.x,d.y)));
}

// The lever pivots out of the cabinet. Reuse the four-pixel red knob from
// the inventory sprite, moving it independently of the fixed axle.
// Muted bronze shared by the cabinet, moving handle and outside of both rails.
const vec3 CASINO_OUTLINE = vec3(93.0, 57.0, 54.0) / 255.0;
vec4 casinoInk(vec4 c) {
    if (c.a > 0.5 && c.r < 0.20 && c.g < 0.12 && c.b < 0.20) c.rgb = CASINO_OUTLINE;
    return c;
}

vec4 casinoLever(vec2 xy, float t, sampler2D atlas, ivec2 origin) {
    float phase=mod(t*1.5,20.0);
    float stroke=smoothstep(3.0,10.0,phase)-smoothstep(11.0,19.0,phase);
    vec2 knob=vec2(2.0,6.0+10.5*stroke);
    vec2 ax=vec2(2.0,12.0);
    vec4 c=vec4(0.0);
    if (xy.y>=min(knob.y,ax.y) && xy.y<=max(knob.y,ax.y)) {
        c=vec4(CASINO_OUTLINE,1.0);
        if (xy.x>=1.0 && xy.x<3.0)
            c.rgb=xy.x<2.0 ? vec3(1.0,0.85,0.24) : vec3(0.73,0.31,0.07);
    }
    if (xy.y>=11.0 && xy.y<14.0 && xy.x>=1.0) {
        c=vec4(CASINO_OUTLINE,1.0);
        if (floor(xy.y)==12.0 && xy.x>=2.0) c.rgb=vec3(0.96,0.62,0.11);
    }
    ivec2 d=ivec2(floor(xy-knob+2.0));
    if (d.y>=0 && d.y<4) {
        vec4 cap=texelFetch(atlas,origin+ivec2(0,5)+d,0);
        if (cap.a>0.5) {
            if (cap.r>0.5) cap.rgb+=vec3(0.18,0.12,0.04)*stroke;
            if (d==ivec2(1,1)) cap.rgb=vec3(1.0,0.60,0.57);
            return casinoInk(cap);
        }
    }
    return c;
}

// Orthographic cube_all, pitched 30 degrees like the inventory model.
// In block space, the nearest outward plane determines the visible face
// and its UVs. Keep both side faces' question marks upright at every yaw.
vec4 luckyCubeSample(sampler2D atlas, ivec2 origin, vec2 pixel, mat3 camera) {
    vec3 ray=camera[2];
    vec3 point=camera[0]*pixel.x+camera[1]*pixel.y;
    vec3 side=mix(vec3(-1.0),vec3(1.0),greaterThanEqual(ray,vec3(0.0)));
    vec3 dist=(vec3(1.0)-side*point)/max(abs(ray),vec3(0.00001));
    vec3 hit=point+ray*min(dist.y,min(dist.x,dist.z));
    if (any(greaterThan(abs(hit),vec3(1.0001)))) return vec4(0.0);
    vec2 face;
    float shade;
    if (dist.y<=min(dist.x,dist.z)) {
        face=hit.xz;
        shade=1.08;
    } else if (dist.x<dist.z) {
        face=vec2(-side.x*hit.z,-hit.y);
        shade=0.82-0.18*camera[0].x*side.x;
    } else {
        face=vec2(side.z*hit.x,-hit.y);
        shade=0.82-0.18*camera[0].z*side.z;
    }
    ivec2 texel=clamp(ivec2((face+1.0)*8.0),ivec2(0),ivec2(15));
    vec4 c=texelFetch(atlas,origin+ivec2(0,2)+texel,0);
    return vec4(c.rgb*shade*c.a,c.a);
}

mat3 casinoCamera(float t) {
    float yaw=0.78539816+mod(t,80.0)*0.078539816;
    float s=sin(yaw), c=cos(yaw);
    return mat3(vec3(c,0,-s),vec3(0.5*s,-0.8660254,0.5*c),
                vec3(0.8660254*s,0.5,0.8660254*c));
}

vec4 casinoBlock(vec2 xy, float t, sampler2D atlas, ivec2 origin) {
    mat3 camera=casinoCamera(t);
    vec2 d=(xy-vec2(8.15,10.0))/5.35;
    // Sample within each screen pixel to stabilise the silhouette as it turns.
    vec2 aa=clamp(fwidth(d)*0.25,vec2(0.0),vec2(0.05));
    vec4 cube=0.25*(luckyCubeSample(atlas,origin,d+aa,camera)
                   +luckyCubeSample(atlas,origin,d-aa,camera)
                   +luckyCubeSample(atlas,origin,d+vec2(aa.x,-aa.y),camera)
                   +luckyCubeSample(atlas,origin,d+vec2(-aa.x,aa.y),camera));
    cube.rgb/=max(cube.a,0.0001);
    vec2 p=floor(xy);
    float flash=1.0-smoothstep(0.0,3.8,abs(mod(t,20.0)-11.0));
    float glint=casinoStar(p-vec2(1,10),6.0*flash)*flash;
    glint=max(glint,casinoStar(p-vec2(12,3),2.6*flash)*flash);
    cube.rgb+=vec3(0.22,0.16,0.07)*flash;
    return mix(cube,vec4(1.0,0.98,0.73,1.0),glint);
}

vec4 casinoCap(vec4 ink, vec2 local, bool payout, float t, sampler2D atlas, vec2 uv) {
    vec2 size=vec2(payout?16.0:20.0,20.0);
    vec2 xy=local*size;
    ivec2 origin=ivec2(round(uv*256.0-xy));
    if (payout) return casinoBlock(xy,t,atlas,origin);
    if (xy.x<4.0 && xy.y<18.5) return casinoLever(xy,t,atlas,origin);
    ink=casinoInk(ink);
    vec2 p=floor(xy);
    float sweep=mod(p.x+0.48*p.y-1.6*t+20.0,40.0)-20.0;
    float shine=1.0-smoothstep(0.0,3.8,abs(sweep));
    if (p.y==3.0 && p.x>=8.0 && p.x<=14.0 && mod(p.x,2.0)==0.0)
        return vec4(casinoLamp(int(p.x-8.0)/2,t),1.0);
    float neon=0.5+0.5*sin(t*0.62831853);
    if (ink.r>0.58 && ink.g<0.29) ink.rgb+=vec3(0.22,0.12,0.11)*neon;
    if (ink.g>0.38) ink.rgb+=shine*vec3(0.34,0.42,0.45);
    float s=casinoStar(p-vec2(12,1),2.6*neon);
    return mix(ink,vec4(1.0,1.0,0.83,1.0),s*neon);
}

// Each glyph contains a square bank of 16px icons. Clamp within the cell
// before reading so adjacent icons or unrelated font glyphs cannot bleed in.
vec4 reelSample(sampler2D atlas, ivec2 origin, ivec2 p) {
    vec4 c=texelFetch(atlas,origin+clamp(p,ivec2(0),ivec2(15)),0);
    c.rgb*=c.a;
    return c;
}

vec4 slotReel(sampler2D atlas, vec2 uv, vec2 local, float width, float t, int count) {
    bool payout=(AnimatedParts[3] & 4)!=0;
    vec2 xy=local*vec2(width+(payout ? 8.0 : 0.0),20.0);
    vec2 p=floor(xy);
    float edge=min(p.y,19.0-p.y);
    float x=xy.x-width;
    // Curve both rails into the payout. Mask the moving silhouette even
    // when the font renderer batches the cube and reel on different atlases.
    if (x>0.0) {
        edge-=floor(0.10*x*x);
        if (edge<0.0) return vec4(0.0);
        mat3 camera=casinoCamera(t);
        vec2 d=(vec2(x,xy.y)-vec2(8.15,10.0))/5.35;
        vec3 point=camera[0]*d.x+camera[1]*d.y;
        vec3 ray=camera[2];
        vec3 side=mix(vec3(-1.0),vec3(1.0),greaterThanEqual(ray,vec3(0.0)));
        vec3 dist=(vec3(1.0)-side*point)/max(abs(ray),vec3(0.00001));
        vec3 hit=point+ray*min(dist.y,min(dist.x,dist.z));
        if (all(lessThanEqual(abs(hit),vec3(1.0001)))) return vec4(0.0);
    }
    float shine=1.0-smoothstep(0.0,6.0,abs(mod(x+p.y*0.65-t*1.6+20.0,40.0)-20.0));
    float flash=1.0-smoothstep(0.0,4.0,abs(mod(t,20.0)-11.0));
    if (edge<3.0) {
        float lane=step(10.0,p.y);
        float pos=floor(x)+270.0+lane*4.0;
        if (edge==0.0) return vec4(CASINO_OUTLINE,1.0);
        vec3 gold=edge==1.0 ? vec3(1.0,0.82,0.22) : vec3(0.91,0.48,0.05);
        gold+=shine*vec3(0.34,0.46,0.8);
        float bulb=mod(pos,9.0);
        if (bulb<3.0 && (edge==1.0 || bulb==1.0)) {
            gold=casinoLamp(int(pos/9.0),t)*(edge==1.0?1.0:0.64);
            if (edge==1.0 && bulb==1.0) gold=mix(gold,vec3(1.0),0.56);
        }
        return vec4(gold,1.0);
    }
    // Keep fractional time throughout the scroll. Blend only near texel
    // boundaries to keep the pixel-art silhouette crisp at high GUI scales.
    float distanceToGate=t-x;
    if (distanceToGate<0.0) distanceToGate+=24000.0;
    float lane=20.0-mod(distanceToGate,20.0);
    uint slot=uint(floor(distanceToGate/20.0))%1200u;
    uint hash=slot*0x9e3779b9u;
    hash=(hash^(hash>>16u))*0x7feb352du;
    int item=int(hash%uint(count));
    vec3 base=vec3(0.135,0.041,0.135)+vec3(0.14,0.075,0.01)*shine;
    if (lane<1.0) base+=vec3(0.32,0.17,0.028);
    vec2 q=(vec2(lane,xy.y)-vec2(3.0))*16.0/14.0-0.5;
    if (q.x>=-0.5 && q.x<15.5) {
        int cols=int(ceil(sqrt(float(count))));
        ivec2 origin=ivec2(round(uv*256.0-local*float(cols*16)));
        origin+=ivec2(item%cols,item/cols)*16;
        ivec2 a=ivec2(floor(q));
        vec2 f=smoothstep(vec2(0.17),vec2(0.83),fract(q));
        vec4 icon=mix(mix(reelSample(atlas,origin,a),reelSample(atlas,origin,a+ivec2(1,0)),f.x),
                      mix(reelSample(atlas,origin,a+ivec2(0,1)),reelSample(atlas,origin,a+ivec2(1,1)),f.x),f.y);
        float light=mix(0.62,0.92,smoothstep(3.0,6.0,abs(xy.y-10.0)));
        base=base*(1.0-icon.a*light)+icon.rgb*light;
    }
    float glint=casinoStar(vec2(mod(x-1.6*t+20.0,40.0)-20.0,p.y-3.0),3.0);
    glint=max(glint,casinoStar(vec2(mod(x+1.6*t+8.0,40.0)-20.0,p.y-16.0),2.5));
    glint=max(glint,flash*max(0.0,1.0-0.16*abs(x))*max(0.0,1.0-abs(xy.y-10.0)*0.13));
    return vec4(mix(base,vec3(1.0,0.96,0.64),glint),0.94);
}

vec4 animatedFrame(vec4 texel, vec3 surface, float ticks, sampler2D atlas, vec2 uv) {
    int key=int(round(surface.z));
    if (key==10 || key==11) return casinoCap(texel,surface.xy,key==11,ticks,atlas,uv);
    if (key<256) return legendCap(texel,surface.xy,key,ticks);
    float width=float(key&255);
    if (key>1024) return slotReel(atlas,uv,surface.xy,width,ticks,(key>>8)-4);
    vec2 p=floor(surface.xy*vec2(width,20.0));
    if (key<512) {
        if (AnimatedParts[0]==7) p.x=floor(surface.x*(width+45.0))-22.0;
        return vortexStrip(p,width,ticks);
    }
    if (key>=768) return fireTrail(p,width,ticks);
    float rail=abs(p.y-9.5);
    if (rail>7.5) return vec4(0.0);
    float phase=surface.x*max(1.0,round(width/28.0))+surface.y*(20.0/28.0)-ticks/16.0;
    vec3 rgb=spectrum(phase);
    if (rail>=6.5) return vec4(rail>7.0?rgb:mix(rgb,vec3(1.0),0.28),1.0);
    return vec4(rgb,0.39);
}
