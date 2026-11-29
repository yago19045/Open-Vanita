#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D ImageSampler;

layout(std140) uniform EspConfig {
    vec4 FillColor;
    vec4 OutlineColor;
    vec2 ScreenSize;
    float Time;
    float LineWidth;
    int Mode;
    int Flags;
    int Decorator;
    float DecoratorRadius;
    float DecoratorAlpha;
    float GlowWeight;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

const int FLAG_INNER = 1;
const int FLAG_SMOOTH = 2;
const int FLAG_IMAGE = 4;

const vec2 DIRECTIONS[8] = vec2[](
    vec2(1.0, 0.0), vec2(-1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, -1.0),
    vec2(0.70710678, 0.70710678), vec2(-0.70710678, 0.70710678),
    vec2(0.70710678, -0.70710678), vec2(-0.70710678, -0.70710678)
);

// The silhouette is the alpha of the entity outline target; the colour vanilla wrote is ignored.
bool inside(ivec2 pixel) {
    ivec2 size = textureSize(InSampler, 0);
    if (pixel.x < 0 || pixel.y < 0 || pixel.x >= size.x || pixel.y >= size.y) {
        return false;
    }
    return texelFetch(InSampler, pixel, 0).a > 0.0;
}

// Distance to the nearest silhouette pixel along 8 directions, up to `steps` texels; 1e6 when there is none.
float edgeDistance(ivec2 pixel, int steps) {
    float best = 1e6;
    for (int d = 0; d < 8; d++) {
        for (int s = 1; s <= steps; s++) {
            ivec2 offset = ivec2(round(DIRECTIONS[d] * float(s)));
            if (inside(pixel + offset)) {
                best = min(best, length(vec2(offset)));
                break;
            }
        }
    }
    return best;
}

// The rays land on texel centres, so `steps` is not how far they reach: the diagonals stop at
// round(0.7071 * steps) texels on each axis, which lands on either side of the axial reach
// depending on steps (1.41 < 2 at steps 2, 4.24 > 4 at steps 4, 5.66 < 6 at steps 6), so the
// reach is whichever of the two is further.
float maxReach(int steps) {
    return max(float(steps), length(round(DIRECTIONS[4] * float(steps))));
}

const int MODE_RAINBOW = 1;
const int MODE_GRADIENT = 2;
const int MODE_CUSTOM = 4;

// Blue #3C64FF -> cyan #3CDCDC -> green #64DC50 -> yellow #F0E646.
const vec3 GRADIENT[4] = vec3[](
    vec3(60.0, 100.0, 255.0) / 255.0,
    vec3(60.0, 220.0, 220.0) / 255.0,
    vec3(100.0, 220.0, 80.0) / 255.0,
    vec3(240.0, 230.0, 70.0) / 255.0
);

// Position along the screen diagonal, sliding once per 4 s cycle.
float animatedPhase() {
    vec2 uv = gl_FragCoord.xy / ScreenSize;
    return fract((uv.x + uv.y) * 0.5 + Time / 4.0);
}

// 0 -> 1 -> 0, so the palette repeats mirrored instead of jumping.
float mirrored(float phase) {
    return 1.0 - abs(2.0 * phase - 1.0);
}

// Saturation 1, value 1.
vec3 hueToRgb(float hue) {
    return clamp(abs(mod(hue * 6.0 + vec3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
}

vec3 gradient(float t) {
    float scaled = clamp(t, 0.0, 1.0) * 3.0;
    int i = min(int(scaled), 2);
    return mix(GRADIENT[i], GRADIENT[i + 1], scaled - float(i));
}

// Rainbow, Gradient and Custom replace the colour; the alpha always stays Fill's or Outline's.
vec3 modeColor(vec3 base) {
    if (Mode == MODE_RAINBOW) return hueToRgb(animatedPhase());
    if (Mode == MODE_GRADIENT) return gradient(mirrored(animatedPhase()));
    if (Mode == MODE_CUSTOM) return mix(FillColor.rgb, OutlineColor.rgb, mirrored(animatedPhase()));
    return base;
}

const int DECORATOR_NONE = 0;
const int DECORATOR_DOTS = 1;
const int DECORATOR_GRID = 2;

// 1 on the pattern, 0 off it; dots get a half-pixel soft edge. Screen space, in pixels.
float decoratorPattern(vec2 pixel) {
    float radius = DecoratorRadius;
    if (Decorator == DECORATOR_DOTS) {
        float cell = radius * 3.0;
        vec2 center = (floor(pixel / cell) + 0.5) * cell;
        return clamp(radius + 0.5 - distance(pixel, center), 0.0, 1.0);
    }
    if (Decorator == DECORATOR_GRID) {
        vec2 cell = mod(pixel, radius * 2.0);
        return (cell.x < 1.0 || cell.y < 1.0) ? 1.0 : 0.0;
    }
    return 0.0;
}

vec4 fillColor(vec2 pixel) {
    vec4 base = vec4(modeColor(FillColor.rgb), FillColor.a);
    // 1 without an image, so the pattern keeps its own opacity there.
    float imageAlpha = 1.0;
    if ((Flags & FLAG_IMAGE) != 0) {
        // Stretched over the whole screen; image rows start at the top, the screen's at the bottom.
        vec4 image = texture(ImageSampler, vec2(texCoord.x, 1.0 - texCoord.y));
        base = vec4(image.rgb, image.a * FillColor.a);
        imageAlpha = image.a;
    }
    if (Decorator == DECORATOR_NONE) return base;
    float pattern = decoratorPattern(pixel);
    // On the pattern the opacity is Alpha, cut by the image's own alpha so dots and grid lines do
    // not land as opaque black over a transparent PNG; off it the fill fades to Fill.a * (1 - Alpha).
    return vec4(base.rgb, mix(base.a * (1.0 - DecoratorAlpha), DecoratorAlpha * imageAlpha, pattern));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color;
    if (inside(pixel)) {
        color = (Flags & FLAG_INNER) != 0 ? fillColor(gl_FragCoord.xy) : vec4(0.0);
    } else {
        bool soft = (Flags & FLAG_SMOOTH) != 0;
        // Smooth probes one ring further, so the ramp has reachable distances past the nominal
        // width to fade across. A flat +1.0 bias put the ramp's zero exactly on the next texel
        // ring at whole LineWidths, which made Smooth inert at 2.0 and 3.0.
        int steps = int(ceil(LineWidth)) + (soft ? 1 : 0);
        float d = edgeDistance(pixel, steps);
        float coverage;
        if (soft) {
            // Opaque out to LineWidth, then linear to nothing at the furthest reachable distance.
            // maxReach >= ceil(LineWidth) + 1 > LineWidth, so the divisor is never zero.
            float reach = maxReach(steps);
            coverage = clamp((reach - d) / (reach - LineWidth), 0.0, 1.0);
        } else {
            coverage = d <= max(LineWidth, 1.0) ? 1.0 : 0.0;
        }
        color = vec4(modeColor(OutlineColor.rgb), OutlineColor.a * coverage);
    }
    // Premultiplied: every ESP pipeline blends with ONE, ONE_MINUS_SRC_ALPHA.
    fragColor = vec4(color.rgb * color.a, color.a);
}
