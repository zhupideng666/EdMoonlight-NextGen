#version 330

// ReGlass port (MIT, ReStudio By RedxAx): horizontal pass of a bounded distance field.
// Output .r = horizontal distance (in pixels) to the shape edge / range, 1 if no edge in range; .g = mask coverage.
// The mask is sampled with linear filtering (half-resolution field over a full-resolution mask), and the edge is
// placed where the anti-aliased coverage crosses 0.5, so the field is sub-pixel accurate and rounded corners stay smooth.
// P[0] = (texelX, texelY, range, 0)
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

float coverageAt(vec2 uv) {
    if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) return 0.0;
    return texture(InSampler, uv).a;
}

void main() {
    vec2 texelSize = P[0].xy;
    float range = P[0].z;
    vec2 uv = texCoord;
    float a0 = coverageAt(uv);
    if (a0 < 0.5) {
        fragColor = vec4(0.0, a0, 0.0, 1.0);
        return;
    }
    float d = range;
    float prevR = a0;
    float prevL = a0;
    bool doneR = false;
    bool doneL = false;
    for (float i = 1.0; i <= 64.0; i += 1.0) {
        if (i > range + 1.0 || i - 1.0 >= d) break;
        vec2 o = vec2(i * texelSize.x, 0.0);
        if (!doneR) {
            float a = coverageAt(uv + o);
            if (a < 0.5) {
                d = min(d, i - 1.0 + (prevR - 0.5) / max(prevR - a, 1e-4));
                doneR = true;
            } else {
                prevR = a;
            }
        }
        if (!doneL) {
            float a = coverageAt(uv - o);
            if (a < 0.5) {
                d = min(d, i - 1.0 + (prevL - 0.5) / max(prevL - a, 1e-4));
                doneL = true;
            } else {
                prevL = a;
            }
        }
        if (doneR && doneL) break;
    }
    // > 0 marks "inside" for the vertical pass (the target is 8-bit: keep at least one step above zero)
    fragColor = vec4(clamp(d / range, 1.0 / 255.0, 1.0), a0, 0.0, 1.0);
}
