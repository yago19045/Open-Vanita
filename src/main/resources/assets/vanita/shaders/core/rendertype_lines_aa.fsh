#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec4 vertexColor;
layout(location = 1) noperspective in vec2 vertexEdge;

layout(location = 0) out vec4 fragColor;

void main() {
    // Euclidean screen derivatives keep the feather exactly one pixel at any angle.
    // The quad includes half a pixel outside the stroke width; butt ends prevent overlap at joins.
    vec2 dx = dFdx(vertexEdge);
    vec2 dy = dFdy(vertexEdge);
    vec2 gradient = max(sqrt(dx * dx + dy * dy), vec2(0.000001));
    vec2 inside = (vec2(1.0) - abs(vertexEdge)) / gradient;
    float alpha = clamp(min(inside.x, inside.y), 0.0, 1.0);
    fragColor = vec4(vertexColor.rgb, vertexColor.a * alpha);
}
