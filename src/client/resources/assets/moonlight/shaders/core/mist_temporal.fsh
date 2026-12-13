#version 330

// EdMoonlight DreamMist: temporal accumulation of the half-resolution march (replaces the old gaussian blur, which
// smeared the mist into a flat haze). Each pixel is reprojected into the previous frame with the scene depth, the
// history is clamped to the current 3x3 neighbourhood (no ghost trails) and blended in, so the per-frame jitter
// averages out while edges, wisps and shafts stay sharp.
uniform sampler2D CurSampler;
uniform sampler2D HistSampler;
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[16];
};
// P[0..3] = inverse(projection * viewRotation) of this frame
// P[4..7] = projection * viewRotation of the previous frame
#define CamDelta P[8].xyz    // camera position now - previous frame
#define Blend P[8].w         // 0 = no history
#define ZeroToOne P[9].x
#define MaxDist P[9].y

in vec2 texCoord;
out vec4 fragColor;

// inputs are bound with nearest filtering (depth formats are not always linearly filterable): bilinear by hand
vec4 history(vec2 uv, ivec2 size) {
    vec2 q = uv * vec2(size) - 0.5;
    ivec2 i = ivec2(floor(q));
    vec2 f = q - vec2(i);
    ivec2 hi = size - 1;
    vec4 a = texelFetch(HistSampler, clamp(i, ivec2(0), hi), 0);
    vec4 b = texelFetch(HistSampler, clamp(i + ivec2(1, 0), ivec2(0), hi), 0);
    vec4 c = texelFetch(HistSampler, clamp(i + ivec2(0, 1), ivec2(0), hi), 0);
    vec4 d = texelFetch(HistSampler, clamp(i + ivec2(1, 1), ivec2(0), hi), 0);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    ivec2 size = textureSize(CurSampler, 0);
    ivec2 px = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
    vec4 cur = texelFetch(CurSampler, px, 0);
    if (Blend <= 0.0) {
        fragColor = cur;
        return;
    }
    vec4 mn = cur, mx = cur;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            if (x == 0 && y == 0) continue;
            vec4 c = texelFetch(CurSampler, clamp(px + ivec2(x, y), ivec2(0), size - 1), 0);
            mn = min(mn, c);
            mx = max(mx, c);
        }
    }

    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    mat4 prev = mat4(P[4], P[5], P[6], P[7]);
    vec2 ndc = texCoord * 2.0 - 1.0;
    bool flip = P[9].z > 0.5;   // Vulkan: texCoord.y is top-down, NDC y is up
    if (flip) ndc.y = -ndc.y;
    float d = texture(DepthSampler, texCoord).r;
    vec3 rel;
    if (d > 0.0) {
        float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
        vec4 v = inv * vec4(ndc, z, 1.0);
        rel = v.xyz / v.w;
        float len = length(rel);
        // most of the visible mist is near; far geometry would over-shift it
        if (len > 28.0) rel *= 28.0 / len;
    } else {
        vec4 far = inv * vec4(ndc, ZeroToOne > 0.5 ? 0.0001 : -0.9998, 1.0);
        rel = normalize(far.xyz / far.w) * min(28.0, MaxDist);
    }
    vec4 clip = prev * vec4(rel + CamDelta, 1.0);
    if (clip.w <= 1e-4) {
        fragColor = cur;
        return;
    }
    vec2 pndc = clip.xy / clip.w;
    if (flip) pndc.y = -pndc.y;
    vec2 puv = pndc * 0.5 + 0.5;
    if (any(lessThan(puv, vec2(0.0))) || any(greaterThan(puv, vec2(1.0)))) {
        fragColor = cur;
        return;
    }
    vec4 hist = clamp(history(puv, size), mn, mx);
    fragColor = mix(cur, hist, Blend);
}
