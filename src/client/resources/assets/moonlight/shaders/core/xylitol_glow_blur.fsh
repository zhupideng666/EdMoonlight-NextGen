#version 330

uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

// EdMoonlight: ported from 1.8 moonlight/shader/xylitol/glow.frag (weights[i] = gauss(i + 1, radius / 2), i < radius)
#define texelSize P[0].xy
#define direction P[0].zw
#define radius P[1].x
#define exposure P[1].y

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
    vec4 innerColor = texture(InSampler, texCoord);
    innerColor.rgb *= innerColor.a;
    innerColor *= weight(0.0);
    for (float r = 1.0; r <= radius; r++) {
        vec4 colorCurrent1 = texture(InSampler, texCoord + offset * r);
        vec4 colorCurrent2 = texture(InSampler, texCoord - offset * r);
        colorCurrent1.rgb *= colorCurrent1.a;
        colorCurrent2.rgb *= colorCurrent2.a;
        innerColor += (colorCurrent1 + colorCurrent2) * weight(r);
    }

    // Keep RGB finite when the blur kernel samples only transparent pixels.
    vec3 unpremultiplied = innerColor.a > 0.00001 ? innerColor.rgb / innerColor.a : vec3(0.0);
    fragColor = vec4(unpremultiplied, mix(innerColor.a, 1.0 - exp(-innerColor.a * exposure), step(0.0, direction.y)));
}
