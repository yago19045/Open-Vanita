#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;

layout(location = 0) out vec4 fragColor;

void main() {
    // As in Mio, every quad of the model is filled whole: the skin cuts no holes. Sampler0 is still read (a test
    // that never passes) so the sampler of the entity layout stays in the program.
    if (texture(Sampler0, texCoord0).a < -1.0) {
        discard;
    }
    fragColor = vertexColor;
}
