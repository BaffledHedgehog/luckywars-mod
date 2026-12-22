// Exact reserved tint + three consecutive texel signature. No ordinary item classifier.
bool lbc_chess_vertex(sampler2D atlas,vec2 uv,vec4 tint,out vec4 data,out float skew) {
    if(any(notEqual(ivec3(round(tint.rgb*255.0)),ivec3(253,19,247)))) return false;
    ivec2 at=ivec2(uv*vec2(textureSize(atlas,0)));
    data=texelFetch(atlas,at,0);
    ivec4 d=ivec4(round(data*255.0));
    uvec4 bits=uvec4(round(texelFetch(atlas,at+ivec2(3,0),0)*255.0));
    bits.w=uint(round(texelFetch(atlas,at+ivec2(4,0),0).r*255.0));
    skew=uintBitsToFloat(bits.x | (bits.y<<8u) | (bits.z<<16u) | (bits.w<<24u));
    if(d.a!=255 || (d.b!=41 && d.b!=42) || (d.g!=17 && d.g!=67 && d.g!=127 && d.g!=193)) return false;
    return all(equal(ivec4(round(texelFetch(atlas,at+ivec2(1,0),0)*255.0)),ivec4(93,27,211,255))) &&
           all(equal(ivec4(round(texelFetch(atlas,at+ivec2(2,0),0)*255.0)),ivec4(19,241,71,255)));
}
vec2 lbc_chess_corner(float g,float skew) {
    int c=int(round(g*255.0));
    vec2 p=c==17?vec2(0,1):c==67?vec2(0,0):c==127?vec2(1,0):vec2(1,1);
    return vec2(p.x-skew*p.y,p.y);
}
