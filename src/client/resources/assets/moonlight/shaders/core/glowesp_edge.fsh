#version 330

// EdMoonlight GlowESP inner line: a crisp, anti-aliased ring of `width` pixels hugging the silhouettes from the
// outside, drawn on top of the soft glow (outer glow + solid line).
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define texelSize P[0].xy
#define width P[0].z
#define color P[1].xyz
#define opacity P[1].w

in vec2 texCoord;
out vec4 fragColor;

void main() {
    if (texture(InSampler, texCoord).a > 0.0) {
        discard;
    }
    int reach = int(ceil(width)) + 1;
    float best = 1e4;
    for (int y = -reach; y <= reach; y++) {
        for (int x = -reach; x <= reach; x++) {
            vec2 o = vec2(float(x), float(y));
            float d = dot(o, o);
            if (d < best && texture(InSampler, texCoord + o * texelSize).a > 0.0) {
                best = d;
            }
        }
    }
    // pixel centres: the nearest silhouette pixel is `dist` away, its edge half a pixel closer
    float coverage = clamp(width + 0.5 - (sqrt(best) - 0.5), 0.0, 1.0);
    if (coverage <= 0.0) {
        discard;
    }
    fragColor = vec4(color, coverage * opacity);
}
