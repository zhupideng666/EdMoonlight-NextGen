#version 330

// EdMoonlight GlowESP glow: separable, normalised gaussian blur of the silhouette mask (sigma = radius / 2,
// 3 sigma of taps, two texels per bilinear fetch). The first pass (finalPass = 0) stores the blurred alpha,
// dithered so the faint tail does not band in the 8-bit target. The second pass blurs the other axis, maps the
// coverage through 1 - exp(-a * exposure) and cuts the silhouettes out, so the glow stays outside the body.
uniform sampler2D InSampler;
uniform sampler2D MaskSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define texelSize P[0].xy
#define direction P[0].zw
#define radius P[1].x
#define exposure P[1].y
#define finalPass P[1].z
#define color P[2].xyz

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    float sigma = max(radius * 0.5, 0.5);
    int taps = int(ceil(sigma * 3.0));
    float k = -0.5 / (sigma * sigma);
    vec2 stepUv = direction * texelSize;

    float sum = texture(InSampler, texCoord).a;
    float total = 1.0;
    for (int i = 1; i <= taps; i += 2) {
        float w1 = exp(float(i * i) * k);
        float w2 = i + 1 <= taps ? exp(float((i + 1) * (i + 1)) * k) : 0.0;
        float w = w1 + w2;
        vec2 o = stepUv * (float(i) + w2 / w);
        sum += (texture(InSampler, texCoord + o).a + texture(InSampler, texCoord - o).a) * w;
        total += 2.0 * w;
    }
    float a = sum / total;

    if (finalPass < 0.5) {
        fragColor = vec4(1.0, 1.0, 1.0, clamp(a + (hash(gl_FragCoord.xy) - 0.5) / 255.0, 0.0, 1.0));
        return;
    }
    float inside = texture(MaskSampler, texCoord).a;
    float glow = (1.0 - exp(-a * exposure * 2.0)) * (1.0 - inside);
    fragColor = vec4(color, glow);
}
