#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform EspBlur {
    vec2 TexelStep;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// 9-tap separable gaussian; the weights sum to 1.
const float WEIGHTS[5] = float[](0.227027, 0.1945946, 0.1216216, 0.054054, 0.016216);

void main() {
    vec4 sum = texture(InSampler, texCoord) * WEIGHTS[0];
    for (int i = 1; i < 5; i++) {
        vec2 offset = TexelStep * float(i);
        sum += texture(InSampler, texCoord + offset) * WEIGHTS[i];
        sum += texture(InSampler, texCoord - offset) * WEIGHTS[i];
    }
    fragColor = sum;
}
