#version 450
// The destination alpha test's setup pass: where the target's alpha bit (the
// top bit of its alpha, 0x80 and up) equals DATM, the pixel survives and the
// stencil is set; the draw that follows is tested against it.

layout(set = 0, binding = 0) uniform sampler2D target;

layout(push_constant) uniform Params {
    layout(offset = 16) uint datm;
} p;

// (Kuon patch.) The depth written as it is (there is no depth test, so nowhere): Mali's drivers before r40 and Adreno
// 5xx's before 512.384 write the stencil of a pixel discarded where no depth is written (PPSSPP's Vulkan driver bugs).
layout(depth_unchanged) out float gl_FragDepth;

void main() {
    float alpha = texelFetch(target, ivec2(gl_FragCoord.xy), 0).a * 255.0;
    uint bit = alpha >= 127.5 ? 1u : 0u;
    if (bit != p.datm) discard;
    gl_FragDepth = gl_FragCoord.z;
}
