#version 330

// EdMoonlight Ambience: screen-space ambient occlusion at half resolution. Inner corners, block seams, the ground
// under overhangs and around things standing on it get darker. Positions are camera-relative world space
// (reconstructed from the depth buffer), samples lie in the hemisphere around the surface normal, radius in blocks.
// Output r = visibility (1 = open), later blurred depth-aware and multiplied into the scene.
uniform sampler2D DepthSampler;
layout(std140) uniform EdParams {
    vec4 P[16];
};
// P[0..3] inverse(projection * viewRotation), P[4..7] projection * viewRotation
#define Radius P[8].x
#define ZeroToOne P[8].y
#define FlipY P[8].z
#define Frame P[8].w
#define MaxDist P[9].x

in vec2 texCoord;
out vec4 fragColor;

vec2 toNdc(vec2 uv) {
    vec2 n = uv * 2.0 - 1.0;
    if (FlipY > 0.5) n.y = -n.y;
    return n;
}

vec2 toUv(vec2 ndc) {
    if (FlipY > 0.5) ndc.y = -ndc.y;
    return ndc * 0.5 + 0.5;
}

vec3 viewPos(vec2 uv, float d) {
    mat4 inv = mat4(P[0], P[1], P[2], P[3]);
    float z = ZeroToOne > 0.5 ? d : d * 2.0 - 1.0;
    vec4 v = inv * vec4(toNdc(uv), z, 1.0);
    return v.xyz / v.w;
}

void main() {
    float d = texture(DepthSampler, texCoord).r;
    if (d <= 0.0) {
        fragColor = vec4(1.0);
        return;
    }
    vec3 p = viewPos(texCoord, d);
    float dist = length(p);
    if (dist > MaxDist) {
        fragColor = vec4(1.0);
        return;
    }
    vec2 px = 1.0 / vec2(textureSize(DepthSampler, 0));
    vec3 r1 = viewPos(texCoord + vec2(px.x, 0.0), texture(DepthSampler, texCoord + vec2(px.x, 0.0)).r);
    vec3 l1 = viewPos(texCoord - vec2(px.x, 0.0), texture(DepthSampler, texCoord - vec2(px.x, 0.0)).r);
    vec3 u1 = viewPos(texCoord + vec2(0.0, px.y), texture(DepthSampler, texCoord + vec2(0.0, px.y)).r);
    vec3 d1 = viewPos(texCoord - vec2(0.0, px.y), texture(DepthSampler, texCoord - vec2(0.0, px.y)).r);
    vec3 dx = length(r1 - p) < length(p - l1) ? r1 - p : p - l1;
    vec3 dy = length(u1 - p) < length(p - d1) ? u1 - p : p - d1;
    vec3 n = normalize(cross(dy, dx));
    if (dot(n, p) > 0.0) n = -n;

    // tangent frame rotated per pixel (interleaved gradient noise) so 12 samples look like many after the blur
    vec2 fc = gl_FragCoord.xy + Frame * vec2(5.588238, 3.17);
    float ign = fract(52.9829189 * fract(dot(fc, vec2(0.06711056, 0.00583715))));
    float ang = ign * 6.2831853;
    vec3 t = normalize(abs(n.y) < 0.99 ? cross(n, vec3(0.0, 1.0, 0.0)) : cross(n, vec3(1.0, 0.0, 0.0)));
    vec3 b = cross(n, t);
    float ca = cos(ang), sa = sin(ang);
    vec3 tr = t * ca + b * sa, br = -t * sa + b * ca;

    mat4 vp = mat4(P[4], P[5], P[6], P[7]);
    float occ = 0.0;
    const int N = 12;
    for (int i = 0; i < N; i++) {
        float fi = float(i);
        // golden-angle spiral over the hemisphere, more samples close to the surface point
        float r = (fi + 0.5) / float(N);
        float phi = fi * 2.3999632;
        float z = sqrt(1.0 - r);
        vec3 dir = tr * (cos(phi) * sqrt(r)) + br * (sin(phi) * sqrt(r)) + n * z;
        float len = Radius * mix(0.15, 1.0, r * r);
        vec3 s = p + n * 0.03 + dir * len;
        vec4 c = vp * vec4(s, 1.0);
        if (c.w <= 0.05) continue;
        vec2 uv = toUv(c.xy / c.w);
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) continue;
        float sd = texture(DepthSampler, uv).r;
        if (sd <= 0.0) continue;
        vec3 q = viewPos(uv, sd);
        float behind = length(s) - length(q);
        if (behind > 0.02) {
            // ignore occluders far in front of the sample (silhouettes of nearer objects)
            occ += smoothstep(Radius * 2.0, Radius * 0.5, behind);
        }
    }
    float ao = 1.0 - occ / float(N);
    ao = mix(ao, 1.0, smoothstep(MaxDist * 0.6, MaxDist, dist));
    fragColor = vec4(ao, ao, ao, 1.0);
}
