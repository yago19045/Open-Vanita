#version 330
#extension GL_ARB_separate_shader_objects : require

// Converted from a Mio sky shader: its plain uniforms are one block, and the old names are macros over it.
layout(std140) uniform SkyConfig {
    vec4 SkyColor;  // rgba tint
    vec4 SkyView;   // xy: resolution of the target, zw: the parallax "mouse"
    vec4 SkyTime;   // x: seconds, y: scale, zw: the camera's turn in pixels
};
#define u_Color SkyColor
#define u_Resolution SkyView.xy
#define u_Mouse SkyView.zw
#define u_Time SkyTime.x
#define u_Scale SkyTime.y
// The pixel as seen from a fixed place in the world: SkyTime.zw is how far the camera has turned, in pixels.
#define FRAG (texCoord * SkyView.xy + SkyTime.zw)

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 color;
#define NUM_OCTAVES 6
mat3 rotX(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat3(
        1, 0, 0,
        0, c, -s,
        0, s, c
    );
}
mat3 rotY(float a) {
    float c = cos(a);
    float s = sin(a);
    return mat3(
        c, 0, -s,
        0, 1, 0,
        s, 0, c
    );
}
float random(vec2 pos) {
    return fract(sin(dot(pos.xy, vec2(13.9898, 78.233))) * 43758.5453123);
}
float noise(vec2 pos) {
    vec2 i = floor(pos);
    vec2 f = fract(pos);
    float a = random(i + vec2(0.0, 0.0));
    float b = random(i + vec2(1.0, 0.0));
    float c = random(i + vec2(0.0, 1.0));
    float d = random(i + vec2(1.0, 1.0));
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
}
float fbm(vec2 pos) {
    float v = 0.0;
    float a = 0.5;
    vec2 shift = vec2(100.0);
    mat2 rot = mat2(cos(0.5), sin(0.5), -sin(0.5), cos(0.5));
    for (int i = 0; i < NUM_OCTAVES; i++) {
        float dir = mod(float(i), 2.0) > 0.5 ? 1.0 : -1.0;
        v += a * noise(pos - 0.05 * dir * u_Time);
        pos = rot * pos * 2.0 + shift;
        a *= 0.5;
    }
    return v;
}
void main() {
    vec2 uv = (FRAG / u_Resolution.xy + u_Mouse) * u_Scale;
    vec2 p = (uv * 3.0 - 1.0) - vec2(12.0, 0.0);
    float time2 = 1.0;
    vec2 q = vec2(0.0);
    q.x = fbm(p + 0.00 * time2);
    q.y = fbm(p + vec2(1.0));
    vec2 r = vec2(0.0);
    r.x = fbm(p + 1.0 * q + vec2(1.7, 1.2) + 0.15 * time2);
    r.y = fbm(p + 1.0 * q + vec2(8.3, 2.8) + 0.126 * time2);
    float f = fbm(p + r);
    vec3 cloudColor = mix(
        vec3(1.0, 1.0, 2.0),
        vec3(1.0, 1.0, 1.0),
        clamp((f * f) * 5.5, 1.2, 15.5)
    );
    cloudColor = mix(
        cloudColor,
        vec3(1.0, 1.0, 1.0),
        clamp(length(q), 2.0, 2.0)
    );
    cloudColor = mix(
        cloudColor,
        vec3(0.3, 0.2, 1.0),
        clamp(length(r.x), 0.0, 5.0)
    );
    cloudColor = (f * f * f * 1.0 + 0.5 * 1.7 * 0.0 + 0.9 * f) * cloudColor;
    color = vec4(cloudColor * u_Color.rgb, 1.0);
}
