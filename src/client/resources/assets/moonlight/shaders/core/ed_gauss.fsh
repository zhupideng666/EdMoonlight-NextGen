#version 330

// 1.8 KawaseBlur "gaussianBlur" program: separable Gaussian (sigma = radius / 2) over +-radius taps,
// tap step = direction (the 1.8 "Blur Compression") in pixels.
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

float gauss(float x, float sigma) {
    return exp(-(x * x) / (2.0 * sigma * sigma)) / sqrt(2.0 * 3.14159265358979 * sigma * sigma);
}

void main() {
    float radius = P[0].x;
    vec2 offset = P[0].yz * P[1].xy;
    float sigma = radius / 2.0;
    vec3 blr = texture(InSampler, texCoord).rgb * gauss(0.0, sigma);
    for (float f = 1.0; f <= radius; f++) {
        float w = gauss(f, sigma);
        blr += texture(InSampler, texCoord + f * offset).rgb * w;
        blr += texture(InSampler, texCoord - f * offset).rgb * w;
    }
    fragColor = vec4(blr, 1.0);
}
