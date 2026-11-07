#version 330

// ReGlass port (MIT, ReStudio By RedxAx): vertical pass, combines rows into a Euclidean distance (bounded by range).
// P[0] = (texelX, texelY, range, 0)
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texelSize = P[0].xy;
    float range = P[0].z;
    vec2 uv = texCoord;
    float h0 = texture(InSampler, uv).r * range;
    if (h0 <= 0.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float best = h0 * h0;
    for (float j = 1.0; j <= 64.0; j += 1.0) {
        if (j > range || j * j >= best) break;
        vec2 o = vec2(0.0, j * texelSize.y);
        vec2 up = uv + o;
        vec2 dn = uv - o;
        float hu = (up.y > 1.0) ? 0.0 : texture(InSampler, up).r * range;
        float hd = (dn.y < 0.0) ? 0.0 : texture(InSampler, dn).r * range;
        float h = min(hu, hd);
        best = min(best, h * h + j * j);
    }
    fragColor = vec4(min(sqrt(best) / range, 1.0), 0.0, 0.0, 1.0);
}
