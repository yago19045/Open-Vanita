#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) noperspective out vec2 vertexEdge;

void main() {
    // Already projected and expanded in physical pixels by LineExtrusion.
    gl_Position = vec4(Position, 1.0);
    vertexColor = Color;
    vertexEdge = UV0;
}
