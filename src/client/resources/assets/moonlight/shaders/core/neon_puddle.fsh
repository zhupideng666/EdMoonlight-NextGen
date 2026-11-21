#version 330

// EdMoonlight NeonPuddles: the liquid field per pixel (was per vertex on the CPU: up to 25 quads per block top).
// Same noise, threshold, rim, caustics, foot stir, distance fade and palette as NeonPuddles.java; the CPU still
// evaluates field() for bubbles/splashes, so both use the identical integer hash.
// Vertex colour: r = presence fade of the column, g = layer (0 surface, 0.5 / 1.0 haze layers 1 / 2).
layout(std140) uniform PuddleParams {
    vec4 P[4];
    vec4 Lut[64];
};
#define GridOrigin P[0].xy   // integer world xz the local coordinates are relative to
#define Time P[0].z
#define Threshold P[0].w
#define PlayerLocal P[1].xy
#define Radius P[1].z
#define Brightness P[1].w
#define Caustics P[2].x

in vec2 localXZ;
in vec4 vertexColor;

out vec4 fragColor;

float hash(ivec2 c) {
    uint x = uint(c.x), z = uint(c.y);
    uint h = x * 374761393u + z * 668265263u;
    h = (h ^ (h >> 13)) * 1274126177u;
    h ^= h >> 16;
    return float(h & 0xFFFFFFu) / 16777215.0;
}

float vnoise(vec2 p) {
    vec2 f0 = floor(p);
    ivec2 i = ivec2(f0);
    vec2 f = p - f0;
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i), b = hash(i + ivec2(1, 0)), c = hash(i + ivec2(0, 1)), d = hash(i + ivec2(1, 1));
    return a + (b - a) * u.x + (c - a) * u.y + (a - b - c + d) * u.x * u.y;
}

float field(vec2 w, float t) {
    float n1 = vnoise(vec2(w.x * 0.16 + t * 0.07, w.y * 0.16 - t * 0.05));
    float n2 = vnoise(vec2(w.x * 0.41 - t * 0.12 + 31.7, w.y * 0.41 + t * 0.09 - 17.3));
    return n1 * 0.68 + n2 * 0.32;
}

void main() {
    vec2 rel = localXZ - PlayerLocal;
    float d = length(rel);
    if (d > Radius) discard;
    vec2 w = GridOrigin + localXZ;
    float t = Time;
    float th = Threshold;
    float f = field(w, t);
    float body = smoothstep(th - 0.03, th + 0.07, f);
    if (body <= 0.0) discard;
    float e = f - th - 0.02;
    float rim = exp(-e * e / 0.0012);
    float a = body * 0.42 + rim * 0.5;
    float white = rim * 0.35;
    if (Caustics > 0.5) {
        float c = vnoise(vec2(w.x * 1.15 + t * 0.55, w.y * 1.15 - t * 0.4));
        float spark = smoothstep(0.72, 0.9, c) * body;
        a += spark * 0.35;
        white += spark * 0.55;
    }
    if (d < 2.5) a += (1.0 - d / 2.5) * 0.25 * body;
    float fadeStart = Radius * 0.65;
    float distFade = d > fadeStart ? max(0.0, 1.0 - (d - fadeStart) / (Radius - fadeStart)) : 1.0;
    a = min(1.0, a) * distFade * Brightness;

    float off = vnoise(vec2(w.x * 0.06 + 5.3, w.y * 0.06 - 2.1)) * 1.6 + f * 0.6;
    vec3 base = Lut[int((off - floor(off)) * 63.0)].rgb;
    vec3 col = mix(base, vec3(1.0), min(0.8, white));

    float layer = vertexColor.g * 2.0;
    float layerMul = layer < 0.5 ? 1.0 : 0.16 / layer;
    a *= vertexColor.r * layerMul;
    if (a < 0.002) discard;
    fragColor = vec4(col, a);
}
