#version 330

// EdMoonlight DreamMist: scene * transmittance + in-scattered light (premultiplied, upsampled from half res).
uniform sampler2D InSampler;
uniform sampler2D MistSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};
#define Opacity P[0].x

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 c = texture(InSampler, texCoord).rgb;
    vec4 m = texture(MistSampler, texCoord);
    if (P[0].y > 4.5) { fragColor = vec4(P[0].y > 5.5 ? m.rgb : vec3(1.0 - m.a), 1.0); return; }
    if (P[0].y > 0.5) { fragColor = vec4(m.rgb, 1.0); return; }
    float tr = mix(1.0, m.a, Opacity);
    vec3 outc = c * tr + m.rgb * Opacity;
    // soft shoulder so dense sunlit mist glows instead of clipping
    vec3 over = max(outc - 0.8, 0.0);
    outc = min(outc, vec3(0.8)) + 0.2 * (1.0 - exp(-over * 5.0));
    fragColor = vec4(clamp(outc, 0.0, 1.0), 1.0);
}
