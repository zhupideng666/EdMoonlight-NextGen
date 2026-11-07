#version 330

// ReGlass port (MIT, ReStudio By RedxAx): horizontal pass of a bounded distance field.
// Output .r = horizontal distance (in pixels) to the nearest outside pixel / range, 1 if none in range.
// P[0] = (texelX, texelY, range, 0)
uniform sampler2D InSampler;
layout(std140) uniform EdParams { vec4 P[8]; };

in vec2 texCoord;
out vec4 fragColor;

float inside(vec2 uv) {
    if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) return 0.0;
    return step(0.5, texture(InSampler, uv).a);
}

void main() {
    vec2 texelSize = P[0].xy;
    float range = P[0].z;
    vec2 uv = texCoord;
    if (inside(uv) < 0.5) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float d = range;
    for (float i = 1.0; i <= 64.0; i += 1.0) {
        if (i > range) break;
        vec2 o = vec2(i * texelSize.x, 0.0);
        if (inside(uv + o) < 0.5 || inside(uv - o) < 0.5) {
            d = i;
            break;
        }
    }
    fragColor = vec4(d / range, 0.0, 0.0, 1.0);
}
