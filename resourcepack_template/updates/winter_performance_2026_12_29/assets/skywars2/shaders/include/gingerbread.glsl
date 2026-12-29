// The projection carrier arrives in its own outline row, independent of Sodium terrain shaders.
uniform sampler2D PryanikSampler;
uniform sampler2D MountainsSampler;
uniform sampler2D CrustSampler;

vec3 pastrySky(vec3 ray) {
    // Fold a small strip at the back over the opposite edge. Both sides
    // converge to the same samples and the longitude disappears at the poles.
    float u=atan(ray.x,ray.z)*0.15915494309+0.5;
    float v=acos(clamp(ray.y,-1.0,1.0))*0.31830988618;
    float polar=smoothstep(0.0,0.038,min(v,1.0-v));
    float seam=0.055;
    vec2 uv=vec2(u*(1.0-seam),clamp(v,0.001,0.999));
    vec3 sky=texture(MountainsSampler,uv+vec2(seam,0)).rgb;
    if(uv.x>1.0-2.0*seam) {
        float wrap=uv.x-(1.0-2.0*seam);
        sky=mix(sky,texture(MountainsSampler,vec2(wrap,v)).rgb,smoothstep(0.0,seam,wrap));
    }
    return mix(texture(MountainsSampler,vec2(.5,uv.y)).rgb,sky,polar);
}

vec3 glazedOrb(vec3 sky,vec3 ray,float angle,float radius,float opacity) {
    vec3 axis=vec3(-sin(angle),cos(angle),0);
    float facing=dot(ray,axis);
    if(facing<=0.9)return sky;
    vec2 uv=vec2(ray.z,dot(ray,vec3(cos(angle),sin(angle),0)))/(2.0*radius*facing)+0.5;
    if(any(lessThan(uv,vec2(0)))||any(greaterThan(uv,vec2(1))))return sky;
    vec4 texel=texture(PryanikSampler,uv);
    return mix(sky,texel.rgb,opacity*texel.a);
}

vec3 gingerbreadScene(vec3 scene,vec3 parameters,vec3 ray,bool surface,vec3 relative) {
    float tick=-parameters.x-1.0;
    float fade=smoothstep(0.0,24.0,tick);
    if(!surface){
        vec3 sky;
        if(tick>=170.0){
            vec3 panorama=ray;
            if(tick>=607.0){
                float spin=(tick-607.0)*.145;
                panorama.xz=mat2(cos(spin),sin(spin),-sin(spin),cos(spin))*ray.xz;
            }
            sky=pastrySky(panorama);
        }else sky=mix(scene,mix(vec3(.085,.044,.094),vec3(.39,.20,.13),
                    1.0-smoothstep(0.0,.62,abs(ray.y))),fade);
        if(tick<=24.0)return sky;
        float appear=smoothstep(24.0,42.0,tick);
        sky=glazedOrb(sky,ray,radians(parameters.y),.33,appear);
        return glazedOrb(sky,ray,radians(parameters.z),.27,appear);
    }
    vec3 world=relative-CameraOffset+vec3(CameraBlockPos);
    // Project the same pixel-art material in world space onto all three face
    // orientations. Keep the existing lighting and avoid smearing at UV seams.
    vec3 normal=abs(cross(dFdx(relative),dFdy(relative)));
    vec3 face=normal.x>max(normal.y,normal.z)?vec3(1,0,0):
              normal.y>normal.z?vec3(0,1,0):vec3(0,0,1);
    // Block faces sit on the voxel grid. Keep off-grid model faces, e.g.
    // walking players and the gingerbread displays, in their authored colours.
    float alignment=dot(normal,face)/max(length(normal),1e-10);
    // Preserve the hanging pictures (1/16 from their backing) and the
    // foreground item grid while still coating full blocks behind them.
    if(tick>=1067.0 && length(relative)<4.0)return scene;
    float plane=dot(world,face)*(tick>=1067.0?1.0:16.0);
    float gridError=abs(plane-round(plane));
    if(tick>=1067.0 && gridError>.015)return scene;
    if(alignment<.994 || gridError>min(.28,.035+length(relative)*.001))return scene;
    vec3 black=scene*(1.0-fade);
    if(tick<89.0)return black;
    vec2 uv=face.y>.5?world.xz:vec2(face.x>.5?world.z:world.x,-world.y);
    vec3 crust=texture(CrustSampler,fract(uv)).rgb;
    float light=dot(scene,vec3(.2126,.7152,.0722));
    vec3 baked=crust*(.51+.65*sqrt(max(light,0.0)))*dot(face,vec3(.87,1.12,.96));
    // Last block finishes at 89 + 53 + 10 ticks.
    if(tick>=152.0)return baked;
    vec3 cell=floor(world-ray*.006);
    float seed=fract(dot(mod(cell,vec3(251)),vec3(.1031,.2697,.7391)));
    float start=89.0+53.0*seed;
    return mix(black,baked,smoothstep(start,start+10.0,tick));
}
