#version 330

// EdMoonlight Ambience, final (into the main target, after puddles / mist / Dreamcore fog, before the hand):
// - aerial perspective: far terrain slowly takes on the sky colour and loses contrast, warmer towards the sun;
//   nothing changes in the first ~24 blocks, so what is around the player stays as it is
// - bloom of highlights only (see amb_bright)
// - rain mood: while it rains the world gets a little greyer and darker
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D BloomSampler;
layout(std140) uniform EdParams {
    vec4 P[16];
};
// P[0..3] inverse(projection * viewRotation)
#define SkyColor P[4].rgb
#define Aerial P[4].w
#define SunDir P[5].xyz
#define Daylight P[5].w
#define SunTint P[6].rgb
#define Bloom P[6].w
#define Rain P[7].x
#define RainMood P[7].y
#define ZeroToOne P[7].z
#define Start P[7].w

in vec2 texCoord;
out vec4 fragColor;

// inputs are bound with nearest filtering (depth): bilinear by hand for the half-resolution bloom
vec3 bloomAt(vec2 uv) {
    ivec2 size = textureSize(BloomSampler, 0);
    vec2 q = uv * vec2(size) - 0.5;
    ivec2 i = ivec2(floor(q));
    vec2 f = q - vec2(i);
    ivec2 hi = size - 1;
    vec3 a = texelFetch(BloomSampler, clamp(i, ivec2(0), hi), 0).rgb;
    vec3 b = texelFetch(BloomSampler, clamp(i + ivec2(1, 0), ivec2(0), hi), 0).rgb;
    vec3 c = texelFetch(BloomSampler, clamp(i + ivec2(0, 1), ivec2(0), hi), 0).rgb;
    vec3 d = texelFetch(BloomSampler, clamp(i + ivec2(1, 1), ivec2(0), hi), 0).rgb;
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    vec3 c = texture(InSampler, texCoord).rgb;
    float d = texture(DepthSampler, texCoord).r;

    if (d > 0.0 && Aerial > 0.0) {
        mat4 inv = mat4(P[0], P[1], P[2], P[3]);
        float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
        vec4 v = inv * vec4(texCoord * 2.0 - 1.0, z, 1.0);
        vec3 rel = v.xyz / v.w;
        float dist = length(rel);
        vec3 dir = rel / max(dist, 1e-4);
        float k = Aerial * (0.0022 + Rain * 0.004);
        float a = 1.0 - exp(-max(dist - Start, 0.0) * k);
        float toSun = pow(max(dot(dir, SunDir), 0.0), 6.0) * Daylight;
        vec3 tint = mix(SkyColor, SunTint, toSun * 0.6);
        c = mix(c, tint, clamp(a, 0.0, 0.6));
    }

    c += bloomAt(texCoord) * Bloom;

    if (Rain > 0.01 && RainMood > 0.0) {
        float r = Rain * RainMood;
        float l = dot(c, vec3(0.299, 0.587, 0.114));
        c = mix(c, vec3(l) * vec3(0.96, 0.99, 1.03), 0.18 * r) * (1.0 - 0.08 * r);
    }
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
