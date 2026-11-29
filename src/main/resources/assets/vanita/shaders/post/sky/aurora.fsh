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


mat2 mm2(in float a){ float c = cos(a), s = sin(a); return mat2(c, s, -s, c); }
const mat2 M2 = mat2(0.95534, 0.29552, -0.29552, 0.95534);

float tri(in float x){ return clamp(abs(fract(x) - 0.5), 0.01, 0.49); }
vec2 tri2(in vec2 p){ return vec2(tri(p.x) + tri(p.y), tri(p.y + tri(p.x))); }

float hash21(in vec2 n){ return fract(sin(dot(n, vec2(12.9898, 4.1414))) * 43758.5453); }

float triNoise2d(in vec2 p, float spd)
{
    float z = 1.8;
    float z2 = 2.5;
    float rz = 0.0;

    p *= mm2(p.x * 0.06);

    vec2 bp = p;
    for (int ii = 0; ii < 5; ++ii)
    {
        vec2 dg = tri2(bp * 1.85) * 0.75;
        dg *= mm2(u_Time * spd);
        p -= dg / z2;

        bp *= 1.3;
        z2 *= 0.45;
        z *= 0.42;
        p *= 1.21 + (rz - 1.0) * 0.02;

        rz += tri(p.x + tri(p.y)) * z;
        p = -M2 * p;
    }
    return clamp(1.0 / pow(rz * 29.0, 1.3), 0.0, 0.55);
}

vec3 nmzHash33(vec3 q)
{
    uvec3 p = uvec3(ivec3(q));
    p = p * uvec3(374761393u, 1103515245u, 668265263u) + p.zxy + p.yzx;
    p = p.yzx * (p.zxy ^ (p >> 3u));
    return vec3(p ^ (p >> 16u)) * (1.0 / vec3(4294967295.0)); // 0xffffffff -> 4294967295
}

vec3 stars(in vec3 p)
{
    vec3 c = vec3(0.0);
    float res = u_Resolution.x * 1.0;

    for (int ii = 0; ii < 4; ++ii)
    {
        vec3 q = fract(p * (0.15 * res)) - 0.5;
        vec3 id = floor(p * (0.15 * res));
        vec2 rn = nmzHash33(id).xy;
        float c2 = 1.0 - smoothstep(0.0, 0.6, length(q));
        c2 *= step(rn.x, 0.0005 + float(ii * ii) * 0.001);
        c += c2 * (mix(vec3(1.0, 0.49, 0.1), vec3(0.75, 0.9, 1.0), rn.y) * 0.1 + 0.9);
        p *= 1.3;
    }
    return c * c * 0.8;
}

vec3 bg(in vec3 rd)
{
    float sd = dot(normalize(vec3(-0.5, -0.6, 0.9)), rd) * 0.5 + 0.5;
    sd = pow(sd, 5.0);
    vec3 col = mix(vec3(0.05, 0.1, 0.2), vec3(0.1, 0.05, 0.2), sd);
    return col * 0.63;
}

vec4 aurora(vec3 ro, vec3 rd, vec2 fragCoord)
{
    vec4 col = vec4(0.0);
    vec4 avgCol = vec4(0.0);

    for (int ii = 0; ii < 50; ++ii)
    {
        float i = float(ii);
        float of = 0.006 * hash21(fragCoord) * smoothstep(0.0, 15.0, i);
        float pt = ((0.8 + pow(i, 1.4) * 0.002) - ro.y) / (rd.y * 2.0 + 0.4);
        pt -= of;
        vec3 bpos = ro + pt * rd;
        vec2 p = bpos.zx;
        float rzt = triNoise2d(p, 0.06);
        vec4 col2 = vec4(0.0, 0.0, 0.0, rzt);
        col2.rgb = (sin(vec3(1.0) - vec3(2.15, -0.5, 1.2) + i * 0.043) * 0.5 + 0.5) * rzt;
        avgCol = mix(avgCol, col2, 0.5);
        col += avgCol * exp2(-i * 0.065 - 2.5) * smoothstep(0.0, 5.0, i);
    }

    col *= clamp(rd.y * 15.0 + 0.4, 0.0, 1.0);
    return col * 1.8;
}

void main()
{
    vec2 fragCoord = FRAG;
    vec2 q = fragCoord / u_Resolution;
    vec2 p = q - 0.5;
    p.x *= u_Resolution.x / u_Resolution.y;
    p *= u_Scale; // optional scale

    vec3 ro = vec3(0.0, 0.0, -6.7);
    vec3 rd = normalize(vec3(p, 1.3));

    vec2 mo = u_Mouse / max(u_Resolution, vec2(1.0)) - 0.5;
    if (all(lessThan(abs(u_Mouse), vec2(1e-6)))) {
        mo = vec2(-0.1, 0.1);
    }
    mo.x *= u_Resolution.x / u_Resolution.y;
    rd.yz *= mm2(mo.y);
    rd.xz *= mm2(mo.x + sin(u_Time * 0.05) * 0.2);

    vec3 col = vec3(0.0);
    vec3 brd = rd;
    float fade = smoothstep(0.0, 0.01, abs(brd.y)) * 0.1 + 0.9;

    col = bg(rd) * fade;

    if (rd.y > 0.0)
    {
        vec4 aur = smoothstep(0.0, 1.5, aurora(ro, rd, fragCoord)) * fade;
        col += stars(rd);
        col = col * (1.0 - aur.a) + aur.rgb;
    }
    else
    {
        rd.y = abs(rd.y);
        col = bg(rd) * fade * 0.6;
        vec4 aur = smoothstep(0.0, 2.5, aurora(ro, rd, fragCoord));
        col += stars(rd) * 0.1;
        col = col * (1.0 - aur.a) + aur.rgb;
        vec3 pos = ro + ((0.5 - ro.y) / rd.y) * rd;
        float nz2 = triNoise2d(pos.xz * vec2(0.5, 0.7), 0.0);
        col += mix(vec3(0.2, 0.25, 0.5) * 0.08, vec3(0.3, 0.3, 0.5) * 0.7, nz2 * 0.4);
    }

    vec3 outRGB = col * u_Color.rgb;
    color = vec4(clamp(outRGB, 0.0, 1.0), clamp(u_Color.a, 0.0, 1.0));
}
