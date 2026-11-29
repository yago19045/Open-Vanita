#version 330
#extension GL_ARB_separate_shader_objects : require

// Vanilla 26.3 lightmap.fsh for Ambience Gamma. 26.3's lightmap has no AmbientLightFactor any more (the
// dimension's ambient light is AmbientColor) and applies boss darkening and Darkness unconditionally, so the one
// Vanita input is AmbientFloor: the ambient and block light are mixed towards white by it, which puts a floor of
// light under every block and sky level the way 1.21.11's raised AmbientLightFactor did (AmbientColor was white
// there). At AmbientFloor 0 this is exactly vanilla's shader. AmbientFloor sits at offset 24, std140 padding before
// BlockLightTint (a vec3 aligned to 32), so every vanilla offset and the buffer size are unchanged.
layout(std140) uniform LightmapInfo {
    float SkyFactor;
    float BlockFactor;
    float NightVisionFactor;
    float DarknessScale;
    float BossOverlayWorldDarkeningFactor;
    float BrightnessFactor;
    float AmbientFloor;
    vec3 BlockLightTint;
    vec3 SkyLightColor;
    vec3 AmbientColor;
    vec3 NightVisionColor;
} lightmapInfo;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float get_brightness(float level) {
    return level / (4.0 - 3.0 * level);
}

vec3 notGamma(vec3 color) {
    float maxComponent = max(max(color.x, color.y), color.z);
    float maxInverted = 1.0f - maxComponent;
    float maxScaled = 1.0f - maxInverted * maxInverted * maxInverted * maxInverted;
    return color * (maxScaled / maxComponent);
}

float parabolicMixFactor(float level) {
    return (2.0 * level - 1.0) * (2.0 * level - 1.0);
}

void main() {
    float block_level = floor(texCoord.x * 16) / 15;
    float sky_level = floor(texCoord.y * 16) / 15;

    float block_brightness = get_brightness(block_level) * lightmapInfo.BlockFactor;
    float sky_brightness = get_brightness(sky_level) * lightmapInfo.SkyFactor;

    vec3 nightVisionColor = lightmapInfo.NightVisionColor * lightmapInfo.NightVisionFactor;
    vec3 color = max(lightmapInfo.AmbientColor, nightVisionColor);

    vec3 BlockLightColor = mix(lightmapInfo.BlockLightTint, vec3(1.0), 0.9 * parabolicMixFactor(block_level));
    color += BlockLightColor * block_brightness;

    // Gamma's floor: ambient and block light towards white, before the sky light goes on top.
    color = mix(color, vec3(1.0), lightmapInfo.AmbientFloor);

    color += lightmapInfo.SkyLightColor * sky_brightness;

    color = mix(color, color * vec3(0.7, 0.6, 0.6), lightmapInfo.BossOverlayWorldDarkeningFactor);

    color = color - vec3(lightmapInfo.DarknessScale);

    color = clamp(color, 0.0, 1.0);
    vec3 notGamma = notGamma(color);
    color = mix(color, notGamma, lightmapInfo.BrightnessFactor);

    fragColor = vec4(color, 1.0);
}
