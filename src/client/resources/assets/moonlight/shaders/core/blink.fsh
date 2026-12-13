#version 330

// EdMoonlight Blink (眨眼): the eyelids sweep in from top and bottom and meet in the middle
// for a fraction of a second. The lid is only a partial dim (not a hard blackout) so the
// world stays readable while Myopia's blur is reliefed during the blink — you glimpse a
// sharper frame, and the floaters are still drawn on top afterwards.

uniform sampler2D InSampler;

layout(std140) uniform EdParams {
    vec4 P[4];
};

#define Amount P[0].x   // 0 = eyes open, 1 = fully closed

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 src = texture(InSampler, texCoord);
    float a = clamp(Amount, 0.0, 1.0);
    if (a <= 0.001) {
        fragColor = src;
        return;
    }

    // top and bottom lids close toward the centre line
    float top = a * 0.56;
    float bot = 1.0 - a * 0.56;
    float dTop = 1.0 - smoothstep(top - 0.08, top, texCoord.y);
    float dBot = smoothstep(bot, bot + 0.08, texCoord.y);
    float cover = clamp(max(dTop, dBot), 0.0, 1.0);

    vec3 lid = vec3(0.013, 0.009, 0.011);
    // a faint warm glow through the eyelid skin near the edge
    float warm = smoothstep(0.18, 0.0, cover) * 0.10;
    vec3 lidCol = lid + vec3(warm, warm * 0.45, warm * 0.35);

    // partial dim so a blink never fully hides the frame (and the floaters on top)
    vec3 outc = mix(src.rgb, lidCol, cover * 0.58);
    // thin wet sheen where the lids meet
    float sheen = cover * (1.0 - cover) * 4.0;
    outc += vec3(0.05, 0.045, 0.045) * sheen * a;

    fragColor = vec4(outc, src.a);
}
