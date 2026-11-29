#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;

// How much of this screen pixel the glyph covers, averaged across the pixel's own footprint on the atlas, so it holds
// at any position, scale and rotation. Vanilla's text shader differs in two ways that both cost the edges: it drops
// coverage under 0.1, and it also multiplies the colour by coverage, which the blend then applies a second time.
void main() {
    vec2 dx = dFdx(texCoord0) * 0.25;
    vec2 dy = dFdy(texCoord0) * 0.25;
    float coverage = (texture(Sampler0, texCoord0 - dx - dy).r
            + texture(Sampler0, texCoord0 + dx - dy).r
            + texture(Sampler0, texCoord0 - dx + dy).r
            + texture(Sampler0, texCoord0 + dx + dy).r) * 0.25;

    vec4 color = vertexColor * ColorModulator;
    color.a *= coverage;
    if (color.a <= 0.0) {
        discard;
    }
    fragColor = color;
}
