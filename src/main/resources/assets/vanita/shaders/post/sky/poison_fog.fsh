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

//                █████████████
//            ██████████████████████
//         ███████████████████████████
//        ████████████████████████████████
//       ███████████████████████████████████
//      ██████████       ██    ██████████████
//     ████████         ███        ████████████
//     ███████         █████          ██████████
//     ██████          ████████         █████████
//     ██████           █████████         ███████
//      █████            █████████         ███████
//       ██████           ████████          ██████
//                        ███████           ██████
//                   ██████████              █████
//                                           █████
//             ███████                       ████
//          █████████████                    ███
//        ██████████████████                ███
//       █████████████████████             ███
//      ██         ██████████████        ███
//                    ███████████████████
//                        █████████
//
// Poison Fog 1 Made By : Dxchx



layout(location = 0) out vec4 fragColor;

// --------------------------------------------------
// Orb
// --------------------------------------------------
float orb(vec3 p) {
    float t = u_Time * 4.0;
    return length(p - vec3(
        sin(sin(t*0.2) + t*0.4) * 6.0,
        1.0 + sin(sin(t*0.5) + t*0.2) * 4.0,
        12.0 + u_Time + cos(t*0.3) * 8.0
    ));
}

// --------------------------------------------------
// Main
// --------------------------------------------------
void main() {
    vec2 uv = FRAG / u_Resolution.xy;        // normalized coords
    vec2 p = uv * 2.0 - 1.0;                            // [-1,1] range
    p.x *= u_Resolution.x / u_Resolution.y;            // preserve aspect ratio

    vec3 col = vec3(0.0);                               // color accumulator
    float t = u_Time;

    // camera movement
    p += vec2(cos(t*0.1)*0.3, cos(t*0.3)*0.1);

    // ray
    float d = 0.0;
    float s = 0.0;
    float e = 0.0;

    for(int i=0; i<128; i++) {
        vec3 pos = vec3(p*d, d + t);
        e = orb(pos) - 0.1;

        float angle = 0.1*t + pos.z/8.0;
        mat2 rot = mat2(cos(angle), -sin(angle), sin(angle), cos(angle));
        pos.xy *= rot;

        s = 4.0 - abs(pos.y);

        // turbulence / noise
        float a = 0.8;
        for(int j=0; j<5; j++){
            pos += cos(0.7*t + pos.yzx) * 0.2;
            s -= abs(dot(sin(0.1*t + pos * a), vec3(0.6))) / a;
            a *= 1.3;
        }

        // dark purple + dark neon green accumulation
        col += vec3(0.03, 0.05, 0.04) / (s + e*3.0);

        d += 0.03 + 0.2 * abs(s);
    }

    // tonemap & gamma
    col = tanh(col * 1.2);          // slightly darker boost
    col = pow(col, vec3(0.7));      // gamma correction

    // subtle neon highlights
    col.r += 0.08 * sin(t*0.5);     // deep purple flicker
    col.g += 0.15 * cos(t*0.3);     // stronger neon green glow
    col.b += 0.03 * sin(t*0.7 + d*0.1); // very subtle blue

    fragColor = vec4(col, 1.0);
}
