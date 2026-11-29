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


// by OwnedMe

layout(location = 0) out vec4 color;


#define repeat(i, n) for(int i = 0; i < n; i++)

void main(void)
{
    vec2 uv = (FRAG / u_Resolution.xy - 0.5) * u_Scale;
    uv.y *= u_Resolution.y / u_Resolution.x;

    float mul = u_Resolution.x / u_Resolution.y;
    vec3 dir = vec3(uv * mul, 1.0);

    float a1 = 1.0;
    float a2 = u_Time * 20.0 + 0.5;

    mat2 rot1 = mat2(cos(a1), sin(a1), -sin(a1), cos(a1));
    mat2 rot2 = rot1;

    dir.xz *= rot1;
    dir.xy *= rot2;

    vec3 from = vec3(0.0, 0.0, 0.0);
    from += vec3(0.0025 * u_Time, 0.03 * u_Time, -2.0);
    from.xz *= rot1;
    from.xy *= rot2;

    float s = 0.1, fade = 0.07;
    vec3 v = vec3(0.4);

    repeat(r, 10) {
        vec3 p = from + s * dir * 1.5;
        p = abs(vec3(0.750) - mod(p, vec3(0.750 * 2.0)));

        p.x += float(r * r) * 0.01;
        p.y += float(r) * 0.02;

        float pa, a = pa = 0.0;
        repeat(i, 12) {
            p = abs(p) / dot(p, p) - 0.340;
            a += abs(length(p) - pa * 0.2);
            pa = length(p);
        }

        a *= a * a * 2.0;
        v += vec3(s * s, s, s * s) * a * 0.0017 * fade;
        fade *= 0.960;
        s += 0.110;
    }

    v = mix(vec3(length(v)), v, 0.8);

    float luminance = dot(v, vec3(0.299, 0.587, 0.114));
    color = vec4(v * u_Color.rgb * 0.01, luminance * u_Color.a);
}
