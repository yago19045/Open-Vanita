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

// Volcanic Nebula By: Aphrodite & Dxchx


layout(location = 0) out vec4 fragColor;

// ---------------------------
// Constants
// ---------------------------
#define ITER 17
#define VOLSTEPS 25
#define ZOOM 0.8
#define TILE 0.85
#define SPEED 0.01

#define BRIGHTNESS 0.0012
#define DARKMATTER 0.3
#define DISTFADING 0.72
#define STEPSIZE 0.1

// ---------------------------
// Stable pseudo-random function
// ---------------------------
float hash21(vec2 p){
    p = fract(p*vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// ---------------------------
// Static stars
// ---------------------------
float star(vec2 uv, float density){
    float h = hash21(floor(uv * density));
    return step(0.995, h);
}

// ---------------------------
// Nebula color (dark red / crimson with subtle magenta veins)
// ---------------------------
vec3 nebulaColor(vec3 c, vec3 pos, float time){
    vec3 base = vec3(
        c.r*0.35 + 0.02,  // dark red dominates
        c.g*0.05 + 0.01,  // subtle pink/magenta highlights
        c.b*0.02          // minimal blue
    );

    // Dark magenta veins (subtle swirling motion)
    base.r += 0.015 * sin(time*0.8 + pos.x*4.0 + pos.z*3.0);
    base.g += 0.02  * cos(time*0.7 + pos.y*5.0 + pos.z*4.0);
    base.b += 0.005 * sin(time*0.6 + pos.x*3.5 + pos.y*3.0);

    // Additional faint magenta texture
    base += 0.02 * vec3(
        sin(pos.x*2.0 + time*0.5),
        0.0,
        sin(pos.z*2.5 + time*0.3)
    );

    return base;
}

// ---------------------------
// Main
// ---------------------------
void main() {
    vec2 uv = FRAG / u_Resolution.xy - 0.5;
    uv.y *= u_Resolution.y / u_Resolution.x;

    vec3 dir = normalize(vec3(uv * ZOOM, 1.0));
    float time = u_Time * SPEED + 0.25;

    // ---------------------------
    // Mouse rotation
    // ---------------------------
    float a1 = 0.5 + u_Mouse.x / u_Resolution.x * 2.0;
    float a2 = 0.8 + u_Mouse.y / u_Resolution.y * 2.0;
    float c1 = cos(a1), s1 = sin(a1);
    float c2 = cos(a2), s2 = sin(a2);

    float dx = dir.x * c1 + dir.z * s1;
    float dz = -dir.x * s1 + dir.z * c1;
    dir.x = dx; dir.z = dz;

    float dx2 = dir.x * c2 + dir.y * s2;
    float dy2 = -dir.x * s2 + dir.y * c2;
    dir.x = dx2; dir.y = dy2;

    // ---------------------------
    // Camera
    // ---------------------------
    vec3 from = vec3(1.0, 0.5, 0.5) + vec3(time*2.0, time, -2.0);

    float fx = from.x * c1 + from.z * s1;
    float fz = -from.x * s1 + from.z * c1;
    from.x = fx; from.z = fz;

    float fx2 = from.x * c2 + from.y * s2;
    float fy2 = -from.x * s2 + from.y * c2;
    from.x = fx2; from.y = fy2;

    // ---------------------------
    // Volumetric fractal nebula
    // ---------------------------
    vec3 col = vec3(0.0);
    float fade = 1.0;
    float s = 0.1;

    for (int r = 0; r < VOLSTEPS; r++){
        vec3 p = from + dir * s * 0.5;

        // Tiling fold
        p.x = abs(TILE - mod(p.x, TILE*2.0));
        p.y = abs(TILE - mod(p.y, TILE*2.0));
        p.z = abs(TILE - mod(p.z, TILE*2.0));

        // Subtle swirling motion
        p.x += 0.02 * sin(time + p.z*2.0);
        p.y += 0.02 * cos(time*1.2 + p.x*2.0);
        p.z += 0.02 * sin(time*0.7 + p.y*2.0);

        float a = 0.0;
        float pa = 0.0;

        for (int i = 0; i < ITER; i++){
            float l2 = dot(p,p);
            p = abs(p)/l2 - 0.53;
            a += abs(length(p) - pa);
            pa = length(p);
        }

        float dm = max(0.0, DARKMATTER - a*a*0.001);
        a = a*a*a;

        if (r > 6) fade *= 1.0 - dm;

        // Darker contribution for blood-red nebula
        col += vec3(s, s*s, s*s*s*s) * a * BRIGHTNESS * fade * 0.35;
        fade *= DISTFADING;
        s += STEPSIZE;
    }

    // ---------------------------
    // Apply nebula color with veins
    // ---------------------------
    col = nebulaColor(col, from, u_Time);

    // ---------------------------
    // Static stars (dark pink/red)
    // ---------------------------
    float st = star(FRAG, 20.0);
    col += vec3(0.6, 0.15, 0.25) * st * 0.015;

    // ---------------------------
    // Background color (black)
    // ---------------------------
    vec3 bg = vec3(0.0, 0.0, 0.0);
    col = mix(bg, col, 0.95);

    // ---------------------------
    // Final adjustments
    // ---------------------------
    col *= 0.025;
    col = pow(col, vec3(0.6));

    fragColor = vec4(col, 1.0);
}
