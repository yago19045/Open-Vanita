#version 330
#extension GL_ARB_separate_shader_objects : require

// Skybox's shader at a lower resolution, stretched over the main target; the sky is opaque.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = vec4(texture(InSampler, texCoord).rgb, 1.0);
}
