#version 330

// 1.8 PostProcessing shadow, vertical pass (direction = (0, offset)); pixels covered by the silhouette are left empty:
// Gaussian (sigma = radius) of the silhouette alpha over +-radius steps.
uniform sampler2D InSampler;
uniform sampler2D MaskSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

float gauss(float x, float sigma) {
    return exp(-(x * x) / (2.0 * sigma * sigma)) / sqrt(2.0 * 3.14159265358979 * sigma * sigma);
}

void main() {
    if (texture(MaskSampler, texCoord).a != 0.0) {
        fragColor = vec4(0.0);
        return;
    }
    float radius = P[0].x;
    vec2 offset = P[0].yz * P[1].xy;
    float blr = texture(InSampler, texCoord).a * gauss(0.0, radius);
    for (float f = 1.0; f <= radius; f++) {
        float w = gauss(f, radius);
        blr += texture(InSampler, texCoord + f * offset).a * w;
        blr += texture(InSampler, texCoord - f * offset).a * w;
    }
    fragColor = vec4(0.0, 0.0, 0.0, blr);
}
