#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D GlowSampler;

layout(std140) uniform EspConfig {
    vec4 FillColor;
    vec4 OutlineColor;
    vec2 ScreenSize;
    float Time;
    float LineWidth;
    int Mode;
    int Flags;
    int Decorator;
    float DecoratorRadius;
    float DecoratorAlpha;
    float GlowWeight;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// Both inputs are premultiplied; the glow shows only where the sharp layer leaves room.
void main() {
    vec4 base = texture(InSampler, texCoord);
    vec4 glow = texture(GlowSampler, texCoord);
    fragColor = clamp(base + glow * GlowWeight * (1.0 - base.a), 0.0, 1.0);
}
