#ifndef LBC_CUNNY_SUN_DATA
#define LBC_CUNNY_SUN_DATA
// Coordinate-coded sprite: handles atlas boundaries, including exact UV=1 corners.
bool lbc_sun_sprite(sampler2D atlas,vec2 uv) {
    ivec2 size=textureSize(atlas,0), edge=ivec2(floor(uv*vec2(size)));
    for(int i=0;i<4;i++) {
        ivec2 p=edge-ivec2(i&1,i>>1);
        if(any(lessThan(p,ivec2(0)))||any(greaterThanEqual(p,size)))continue;
        ivec4 c=ivec4(round(texelFetch(atlas,p,0)*255.0));
        if(c.r!=197||c.a!=128||c.g<64||c.g>79||c.b<96||c.b>111)continue;
        ivec2 o=p-ivec2(c.g-64,c.b-96);
        if(any(lessThan(o,ivec2(0)))||any(greaterThanEqual(o+15,size)))continue;
        if(all(equal(ivec4(round(texelFetch(atlas,o,0)*255.0)),ivec4(197,64,96,128)))&&
           all(equal(ivec4(round(texelFetch(atlas,o+ivec2(15,0),0)*255.0)),ivec4(197,79,96,128)))&&
           all(equal(ivec4(round(texelFetch(atlas,o+ivec2(0,15),0)*255.0)),ivec4(197,64,111,128)))&&
           all(equal(ivec4(round(texelFetch(atlas,o+15,0)*255.0)),ivec4(197,79,111,128))))return true;
    }
    return false;
}
vec2 lbc_sun_corner() {
    int c=gl_VertexIndex&3;
    // CCW in clip space: native translucent item/OIT pipelines cull backfaces.
    return vec2((c==1||c==2)?1:0,(c==2||c==3)?1:0);
}
#endif
