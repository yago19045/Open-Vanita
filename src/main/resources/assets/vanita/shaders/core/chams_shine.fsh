#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;
uniform sampler2D ShineSampler;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec2 shineCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    // No cut, like chams_fill; Sampler0 is read only to stay in the program.
    if (texture(Sampler0, texCoord0).a < -1.0) {
        discard;
    }
    // Vanilla's glint: colour = texel x Shine colour x Strength (the vertex alpha), blended with (SRC_COLOR, ONE),
    // which adds colour x colour. Written here already squared, for the (ONE, ONE) blend.
    vec3 glint = texture(ShineSampler, shineCoord).rgb * vertexColor.rgb * vertexColor.a;
    fragColor = vec4(glint * glint, 0.0);
}
