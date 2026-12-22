#ifndef LBC_CUNNY_SUN_ART
#define LBC_CUNNY_SUN_ART
float lbc_sun_hash(float p){return fract(sin(p*127.1+311.7)*43758.5453);}
float lbc_sun_turbulence(vec3 p,float t){
    float v=0.0,a=0.55;
    for(int i=0;i<4;i++){
        v+=a*sin(p.x+sin(p.y+t))*sin(p.y+sin(p.z-t*0.7))*sin(p.z+sin(p.x+t*0.4));
        p=p*2.03+vec3(3.1,1.7,2.4);a*=0.5;
    }
    return v;
}
// Analytic sphere with an angular particle field. Each ray begins on the
// surface limb, travels outward, and decelerates exponentially; its tail shrinks.
vec4 lbc_sun_art(vec3 center,vec3 ray,float time,float radius,mat3 viewToWorld,out float hit){
    if(length(center)<100.0){hit=0.0;return vec4(1);}
    float along=dot(center,ray);
    if(along<=0.0)discard;
    vec3 closest=ray*along-center;
    float b=length(cross(ray,center))/radius;
    if(b>1.8)discard;
    hit=along;
    if(b<=1.0){
        hit=along-radius*sqrt(max(0.0,1.0-b*b));
        // The intersection is in view space; plasma must stay on the world surface.
        vec3 n=normalize(viewToWorld*(ray*hit-center));
        float noise=lbc_sun_turbulence(n*15.0,time*3.0);
        float edge=pow(b,8.0);
        vec3 hot=mix(vec3(1.0,0.93,0.58),vec3(1.0),smoothstep(-0.45,0.35,noise));
        hot=mix(hot,vec3(1.0,0.66,0.08),edge*0.52);
        return vec4(hot,1.0);
    }
    // The limb field also uses world axes, so camera pitch cannot spin streaks.
    vec3 axis=normalize(viewToWorld*center);
    vec3 worldClosest=viewToWorld*closest;
    vec3 right=normalize(cross(axis,abs(axis.y)<0.98?vec3(0,1,0):vec3(1,0,0)));
    vec3 up=cross(right,axis);
    float angle=atan(dot(worldClosest,up),dot(worldClosest,right));
    float cell=(angle/6.283185307+0.5)*384.0;
    float id=floor(cell), seed=lbc_sun_hash(id);
    float age=fract(time*(1.3+seed*0.8)+seed*31.0);
    float travel=0.62*(1.0-exp(-age*5.0));
    float tail=0.17*exp(-age*4.0)+0.006;
    float radial=exp(-pow((b-1.0-travel)/tail,2.0)*3.0);
    float width=exp(-pow((fract(cell)-0.25-seed*0.5)/0.12,2.0));
    float streak=radial*width*(1.0-age);
    float glow=0.60*exp(-(b-1.0)*17.0)+0.14*exp(-(b-1.0)*5.0);
    float alpha=clamp(glow+streak,0.0,0.95);
    if(alpha<0.003)discard;
    return vec4(mix(vec3(1.0,0.43,0.015),vec3(1.0,0.95,0.52),clamp(streak*2.0,0.0,1.0)),alpha);
}
#endif
