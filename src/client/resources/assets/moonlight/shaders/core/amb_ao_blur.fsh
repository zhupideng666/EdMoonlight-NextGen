#version 330

// EdMoonlight Ambience: separable depth-aware blur of the half-resolution AO (does not bleed across edges).
// P[0].xy = direction in AO texels, P[0].z = ZeroToOne, P[0].w = FlipY; P[1..4] inverse(projection * viewRotation).
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[8];
};

in vec2 texCoord;
out vec4 fragColor;

float viewDist(vec2 uv) {
    float d = texture(DepthSampler, uv).r;
    if (d <= 0.0) return 1e4;
    mat4 inv = mat4(P[1], P[2], P[3], P[4]);
    vec2 n = uv * 2.0 - 1.0;
    if (P[0].w > 0.5) n.y = -n.y;
    float z = P[0].z > 0.5 ? d : d * 2.0 - 1.0;
    vec4 v = inv * vec4(n, z, 1.0);
    return length(v.xyz / v.w);
}

void main() {
    vec2 px = P[0].xy / vec2(textureSize(InSampler, 0));
    float c = viewDist(texCoord);
    float sum = 0.0, wsum = 0.0;
    for (int i = -3; i <= 3; i++) {
        vec2 uv = texCoord + px * float(i);
        float a = texture(InSampler, uv).r;
        float dd = viewDist(uv);
        float w = exp(-float(i * i) / 8.0) * exp(-abs(dd - c) / max(0.05, c * 0.04));
        sum += a * w;
        wsum += w;
    }
    float ao = sum / max(wsum, 1e-4);
    fragColor = vec4(ao, ao, ao, 1.0);
}
