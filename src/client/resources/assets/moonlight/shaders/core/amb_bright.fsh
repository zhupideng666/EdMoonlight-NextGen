#version 330

// EdMoonlight Ambience: bloom bright pass + first downsample (13-tap, keeps fireflies down). Only highlights pass
// (soft knee above P[0].x), so the picture as a whole is not washed out: sun glints on puddles, the sun, lamps.
uniform sampler2D InSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

vec3 tap(vec2 uv) {
    vec3 c = texture(InSampler, uv).rgb;
    float l = max(c.r, max(c.g, c.b));
    float th = P[0].x, knee = 0.15;
    float soft = clamp(l - th + knee, 0.0, 2.0 * knee);
    soft = soft * soft / (4.0 * knee + 1e-4);
    float w = max(soft, l - th) / max(l, 1e-4);
    return c * w;
}

void main() {
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    vec3 c = tap(texCoord) * 0.25;
    c += (tap(texCoord + px * vec2(-1, -1)) + tap(texCoord + px * vec2(1, -1)) + tap(texCoord + px * vec2(-1, 1)) + tap(texCoord + px * vec2(1, 1))) * 0.125;
    c += (tap(texCoord + px * vec2(-2, 0)) + tap(texCoord + px * vec2(2, 0)) + tap(texCoord + px * vec2(0, -2)) + tap(texCoord + px * vec2(0, 2))) * 0.0625;
    fragColor = vec4(c, 1.0);
}
