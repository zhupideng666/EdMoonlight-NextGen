#version 330

// EdMoonlight GlowESP glow pass (1.8 ShaderUtil "glow"): gaussian blur of the outline alpha along `direction`.
// 1.8 uploaded weights[i] = gauss(i + 1, radius / 2) for i < radius (rest 0); computed here instead.
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define texelSize P[0].xy
#define direction P[0].zw
#define radius P[1].x
#define exposure P[1].y
#define color P[2].xyz

in vec2 texCoord;
out vec4 fragColor;

float weight(float i) {
    if (i >= floor(radius)) {
        return 0.0;
    }
    float sigma = radius / 2.0;
    float x = i + 1.0;
    return 1.0 / sqrt(2.0 * 3.141592653589793 * sigma * sigma) * exp(-(x * x) / (2.0 * sigma * sigma));
}

void main() {
    vec2 offset = direction * texelSize;
    float innerAlpha = texture(InSampler, texCoord).a * weight(0.0);
    for (float r = 1.0; r <= radius; r++) {
        innerAlpha += texture(InSampler, texCoord + offset * r).a * weight(r);
        innerAlpha += texture(InSampler, texCoord - offset * r).a * weight(r);
    }
    fragColor = vec4(color, mix(innerAlpha, 1.0 - exp(-innerAlpha * exposure), step(0.0, direction.y)));
}
