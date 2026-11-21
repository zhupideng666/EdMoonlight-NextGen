#version 330

// EdMoonlight Dreamcore: soft overexposed pastel grade.
// soft focus (Orton glow) -> warm halation bloom -> filmic exposure curve (lifted toe, long shoulder)
// -> split tone (cool shadows, warm highlights) -> pastel saturation -> milky haze -> white vignette
// -> chromatic fringe / bokeh / grain.
uniform sampler2D InSampler;
uniform sampler2D BloomSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define Exposure P[0].x
#define Bloom P[0].y
#define Haze P[0].z
#define Saturation P[0].w
#define Tint P[1].rgb
#define TintAmount P[1].a
#define Vignette P[2].x
#define Chroma P[2].y
#define Grain P[2].z
#define Time P[2].w
#define Bokeh P[3].x
#define Aspect P[3].y
#define SoftFocus P[3].z
#define Haze2 P[4].rgb
#define Shadow P[5].rgb

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

vec3 sampleScene(vec2 uv) {
    if (Chroma <= 0.0) {
        return texture(InSampler, uv).rgb;
    }
    vec2 d = (uv - 0.5) * Chroma * 0.012;
    return vec3(texture(InSampler, uv + d).r, texture(InSampler, uv).g, texture(InSampler, uv - d).b);
}

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec2 uv = texCoord;
    vec3 c = sampleScene(uv);
    vec3 glow = texture(BloomSampler, uv).rgb;

    vec2 v = (uv - 0.5) * vec2(Aspect, 1.0);
    float r = length(v) / length(vec2(Aspect, 1.0) * 0.5);

    // soft focus: screen the wide glow over the image, stronger toward the edges (dreamy, centre stays readable)
    float sf = SoftFocus * (0.55 + 0.45 * smoothstep(0.2, 1.0, r));
    c = 1.0 - (1.0 - c) * (1.0 - clamp(glow * sf, 0.0, 1.0));

    // halation: highlights bleed a warm tinted glow
    vec3 halo = glow * mix(vec3(1.0), vec3(1.0, 0.86, 0.80) * 1.1, 0.5) * Tint;
    c += halo * Bloom * 0.45;

    // filmic exposure: lift, then a smooth shoulder that never clips into a flat white
    // Reinhard shoulder normalised so white stays white; mid grey 0.5 -> ~0.6 at the default exposure
    c *= 1.0 + Exposure;
    c = clamp(c * (1.0 + c / 2.25) / (1.0 + c), 0.0, 1.0) * 1.2;

    // split tone + lifted blacks into the shadow colour
    float l = luma(c);
    vec3 shadowTone = mix(c, max(c, Shadow * 0.5), Haze * 0.8);
    c = mix(shadowTone, c, smoothstep(0.0, 0.55, l));
    c = mix(c, c * Tint + (1.0 - c) * Tint * 0.25, TintAmount * smoothstep(0.25, 1.0, l));

    // pastel: keep mid-tone colour, drain the extremes
    l = luma(c);
    float satMask = 1.0 - 0.35 * abs(l - 0.55) * 2.0;
    c = mix(vec3(l), c, Saturation * satMask);

    // milky haze
    c = mix(c, Haze2, Haze * 0.12);

    // white vignette: edges dissolve into light
    float vig = smoothstep(0.5, 1.1, r) * Vignette;
    c = mix(c, Haze2 * 0.75 + 0.25, vig);

    // floating bokeh discs (screen space, slow drift)
    if (Bokeh > 0.0) {
        vec3 acc = vec3(0.0);
        for (int i = 0; i < 14; i++) {
            float fi = float(i);
            vec2 seed = vec2(fi * 7.31, fi * 3.17);
            vec2 base = vec2(hash(seed), hash(seed + 1.7));
            vec2 drift = vec2(sin(Time * (0.05 + 0.04 * hash(seed + 3.1)) + fi), Time * (0.012 + 0.02 * hash(seed + 5.3)));
            vec2 pos = fract(base + drift * vec2(0.08, 1.0));
            float size = 0.04 + 0.09 * hash(seed + 9.1);
            vec2 dv = (uv - pos) * vec2(Aspect, 1.0);
            float d = length(dv) / size;
            float disc = smoothstep(1.0, 0.82, d) * (0.55 + 0.45 * smoothstep(0.6, 0.95, d));
            float tw = 0.6 + 0.4 * sin(Time * 0.7 + fi * 2.3);
            vec3 hue = 0.75 + 0.25 * cos(6.2831 * (hash(seed + 11.0) + vec3(0.0, 0.33, 0.67)));
            acc += disc * tw * hue;
        }
        c = 1.0 - (1.0 - c) * (1.0 - clamp(acc * Bokeh * 0.22, 0.0, 1.0));
    }

    // film grain (luma weighted, less in highlights)
    float g = hash(uv * vec2(1920.0, 1080.0) + fract(Time * 13.7) * 100.0) - 0.5;
    c += g * Grain * 0.08 * (1.0 - l * 0.6);

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
