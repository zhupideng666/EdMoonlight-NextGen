#version 330

// EdMoonlight Dreamcore bloom: 13-tap downsample (one mip level). P[0].x = 1 on the first level: soft-knee bright pass.
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define First P[0].x
#define Threshold P[0].y
#define Base P[0].z

in vec2 texCoord;
out vec4 fragColor;

vec3 s(vec2 o) {
    return texture(InSampler, texCoord + o).rgb;
}

vec3 bright(vec3 c) {
    float l = max(c.r, max(c.g, c.b));
    float knee = 0.25;
    float soft = clamp(l - Threshold + knee, 0.0, 2.0 * knee);
    soft = soft * soft / (4.0 * knee + 1e-4);
    float k = max(soft, l - Threshold) / max(l, 1e-4);
    return c * (clamp(k, 0.0, 1.0) + Base);
}

void main() {
    vec2 t = 1.0 / vec2(textureSize(InSampler, 0));
    vec3 a = s(t * vec2(-2, -2)), b = s(t * vec2(0, -2)), c = s(t * vec2(2, -2));
    vec3 d = s(t * vec2(-2, 0)), e = s(vec2(0)), f = s(t * vec2(2, 0));
    vec3 g = s(t * vec2(-2, 2)), h = s(t * vec2(0, 2)), i = s(t * vec2(2, 2));
    vec3 j = s(t * vec2(-1, -1)), k = s(t * vec2(1, -1)), l = s(t * vec2(-1, 1)), m = s(t * vec2(1, 1));
    vec3 col = e * 0.125 + (a + c + g + i) * 0.03125 + (b + d + f + h) * 0.0625 + (j + k + l + m) * 0.125;
    if (First > 0.5) col = bright(col);
    fragColor = vec4(col, 1.0);
}
