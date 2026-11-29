#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D GlowSampler;

layout(std140) uniform ChamsBloom {
    float Factor;
    float Overlap;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// InSampler is the sharp Chams layer, GlowSampler its blur; both premultiplied. Overlap 1 keeps the whole
// glow over the chams themselves, 0 keeps it only around them. Added onto the main target (ONE, ONE).
void main() {
    vec4 layer = texture(InSampler, texCoord);
    vec4 glow = texture(GlowSampler, texCoord);
    fragColor = glow * Factor * (1.0 - (1.0 - Overlap) * layer.a);
}
