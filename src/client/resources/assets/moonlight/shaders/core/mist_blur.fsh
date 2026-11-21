#version 330

// EdMoonlight DreamMist: separable gaussian that keeps alpha (transmittance). P[0].xy = texel step.
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 px = P[0].xy / vec2(textureSize(InSampler, 0));
    vec4 sum = texture(InSampler, texCoord) * 0.2270270270;
    sum += texture(InSampler, texCoord + px * 1.3846153846) * 0.3162162162;
    sum += texture(InSampler, texCoord - px * 1.3846153846) * 0.3162162162;
    sum += texture(InSampler, texCoord + px * 3.2307692308) * 0.0702702703;
    sum += texture(InSampler, texCoord - px * 3.2307692308) * 0.0702702703;
    fragColor = sum;
}
