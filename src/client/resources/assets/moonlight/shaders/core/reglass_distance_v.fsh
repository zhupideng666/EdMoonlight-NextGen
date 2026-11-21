#version 330

// ReGlass port (MIT, ReStudio By RedxAx): vertical pass, combines rows into a Euclidean distance (bounded by range).
// Input .r = horizontal edge distance / range (0 outside), .g = mask coverage. Where the column itself leaves the
// shape, the edge is placed where the coverage crosses 0.5 (sub-pixel), matching the horizontal pass.
// P[0] = (texelX, texelY, range, 0)
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 texelSize = P[0].xy;
    float range = P[0].z;
    vec2 uv = texCoord;
    vec2 c = texture(InSampler, uv).rg;
    float h0 = c.x * range;
    if (h0 <= 0.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float best = h0 * h0;
    float prevU = c.y;
    float prevD = c.y;
    bool doneU = false;
    bool doneD = false;
    for (float j = 1.0; j <= 64.0; j += 1.0) {
        if (j > range + 1.0 || (j - 1.0) * (j - 1.0) >= best) break;
        vec2 o = vec2(0.0, j * texelSize.y);
        if (!doneU) {
            vec2 up = uv + o;
            vec2 t = up.y > 1.0 ? vec2(0.0) : texture(InSampler, up).rg;
            if (t.x <= 0.0) {
                float e = j - 1.0 + clamp((prevU - 0.5) / max(prevU - t.y, 1e-4), 0.0, 1.0);
                best = min(best, e * e);
                doneU = true;
            } else {
                float h = t.x * range;
                best = min(best, h * h + j * j);
                prevU = t.y;
            }
        }
        if (!doneD) {
            vec2 dn = uv - o;
            vec2 t = dn.y < 0.0 ? vec2(0.0) : texture(InSampler, dn).rg;
            if (t.x <= 0.0) {
                float e = j - 1.0 + clamp((prevD - 0.5) / max(prevD - t.y, 1e-4), 0.0, 1.0);
                best = min(best, e * e);
                doneD = true;
            } else {
                float h = t.x * range;
                best = min(best, h * h + j * j);
                prevD = t.y;
            }
        }
        if (doneU && doneD) break;
    }
    fragColor = vec4(min(sqrt(best) / range, 1.0), 0.0, 0.0, 1.0);
}
