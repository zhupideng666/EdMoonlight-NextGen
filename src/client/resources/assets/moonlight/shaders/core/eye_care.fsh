#version 330

uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[2];
};
#define Strength P[0].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 source = texture(InSampler, texCoord);
    vec3 c = source.rgb;

    float blueExcess = max(c.b - max(c.r, c.g), 0.0);
    float blueMask = smoothstep(0.02, 0.28, blueExcess);
    float highlightMask = smoothstep(0.12, 0.72, c.b);
    float reduction = Strength * blueMask * highlightMask;
    float removedBlue = min(c.b * reduction, blueExcess * 0.8);

    // Return the lost luminance through red only. Keeping 20% of the blue excess prevents
    // blue surfaces from crossing into green, while neutral colours remain untouched.
    float compensation = min(removedBlue * 0.0722 / 0.2126, 1.0 - c.r);
    c = vec3(c.r + compensation, c.g, c.b - removedBlue);
    fragColor = vec4(clamp(c, 0.0, 1.0), source.a);
}
