#version 330

// PostProcessing shadow: upsample the blurred alpha (bilinear) and leave out the pixels the shapes cover, fading across
// their anti-aliased edge. P[0].xy = full-res uv -> low-res uv scale. A +-0.5/255 dither hides 8-bit banding in the falloff.
uniform sampler2D InSampler;
uniform sampler2D MaskSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

void main() {
    float uncovered = 1.0 - texture(MaskSampler, texCoord).a;
    float a = texture(InSampler, texCoord * P[0].xy).a * uncovered;
    if (a <= 0.0) {
        fragColor = vec4(0.0);
        return;
    }
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    fragColor = vec4(0.0, 0.0, 0.0, clamp(a + noise / 255.0, 0.0, 1.0));
}
