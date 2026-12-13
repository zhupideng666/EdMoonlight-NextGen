#version 330

// EdMoonlight Dreamcore: aerial fog from the world depth buffer (runs after the level, before the hand).
// Exponential height fog: thick near the ground, thin above it, so looking down from a tower still shows the world
// and the sky keeps colour overhead. Toward the sun the fog turns warm and glows (forward scattering).
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[16];
};
// P[0..3] = inverse(projection * viewRotation): NDC -> camera-relative world
#define FogColor P[4].rgb
#define Density P[4].a
#define Start P[5].x
#define SkyFog P[5].y
#define ZeroToOne P[5].z
#define MaxFog P[5].w
#define SunDir P[6].xyz
#define Falloff P[6].w
#define SunColor P[7].rgb
#define CamH P[7].w          // camera height above the fog base
#define Glow P[8].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    vec3 c = texture(InSampler, texCoord).rgb;
    float d = texture(DepthSampler, texCoord).r;
    vec2 ndc = texCoord * 2.0 - 1.0;
    vec4 farP = inv * vec4(ndc, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
    vec3 dir = normalize(farP.xyz / farP.w);

    float mu = max(dot(dir, SunDir), 0.0);
    float sunAmt = pow(mu, 6.0) * 0.55 + pow(mu, 48.0) * 0.6;
    vec3 fogCol = mix(FogColor, SunColor, clamp(sunAmt * Glow, 0.0, 1.0));

    float fog;
    if (d <= 0.0) {
        // sky: the horizon melts into the haze, overhead keeps its colour
        float horizon = 1.0 - smoothstep(-0.05, 0.55, dir.y);
        fog = SkyFog * mix(0.25, 1.0, horizon);
        fog = max(fog, clamp(sunAmt * Glow * 0.8, 0.0, 1.0) * SkyFog);
    } else {
        float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
        vec4 v = inv * vec4(ndc, z, 1.0);
        vec3 rel = v.xyz / v.w;
        float dist = length(rel);
        float x = max(0.0, dist - Start) * Density;
        float base = 1.0 - exp(-x * x);
        // optical depth of exp(-h / falloff) along the ray, relative to the fog base height
        float k = 1.0 / max(Falloff, 0.5);
        float h0 = CamH;
        float dy = rel.y;
        float hFactor;
        if (abs(dy) < 0.01) {
            hFactor = exp(-max(h0, 0.0) * k);
        } else {
            float e0 = exp(-max(h0, 0.0) * k), e1 = exp(-max(h0 + dy, 0.0) * k);
            hFactor = (e0 - e1) / (k * dy);
            hFactor = clamp(abs(hFactor), 0.0, 1.0);
        }
        fog = base * mix(0.35, 1.0, hFactor);
        fog = min(fog, MaxFog);
    }
    // bright pixels melt in first (light leaking through the haze)
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    fog = clamp(fog * (0.9 + 0.2 * l), 0.0, 1.0);
    fragColor = vec4(mix(c, fogCol, fog), 1.0);
}
