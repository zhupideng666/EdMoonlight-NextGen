// EdMoonlight 2D shape evaluation, shared by shape.fsh and shape_tex.fsh.
//   shapeA = (halfWidth, halfHeight, cornerRadius, outlineWidth)
//   shapeB = (softness, mode, arcStart, arcEnd)       mode: 0 fill, 1 outline, 2 shadow/glow, 3 arc ring, 4 plain quad
//   clipRect = (x0, y0, x1, y1) in GUI coordinates, x1 <= x0 disables clipping
//   extra = (clipRadius, unused, unused, unused)

const float PI = 3.14159265358979;

float sdRoundBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float coverage(float d, float aa) {
    return clamp(0.5 - d / aa, 0.0, 1.0);
}

float shapeAlpha(vec2 p, vec4 a, vec4 b) {
    vec2 halfSize = a.xy;
    float radius = min(a.z, min(halfSize.x, halfSize.y));
    float mode = b.y;
    if (mode > 3.5) {
        return 1.0;
    }
    float d = sdRoundBox(p, halfSize, radius);
    float aa = max(length(vec2(dFdx(d), dFdy(d))), 1e-4);
    if (mode < 0.5) {
        return coverage(d, aa);
    }
    if (mode < 1.5) {
        float w = a.w;
        return coverage(abs(d + w * 0.5) - w * 0.5, aa);
    }
    if (mode < 2.5) {
        // soft shadow / glow: smooth falloff over `softness` pixels outside the shape
        float s = max(b.x, 1.0);
        float t = clamp(d / s, 0.0, 1.0);
        float k = 1.0 - smoothstep(0.0, 1.0, t);
        return k * k;
    }
    // arc ring: outer radius = halfSize.x, thickness = a.w, angles in radians clockwise from 12 o'clock
    float dist = length(p);
    float ring = abs(dist - (halfSize.x - a.w * 0.5)) - a.w * 0.5;
    float raa = max(length(vec2(dFdx(ring), dFdy(ring))), 1e-4);
    float ang = atan(p.x, -p.y);
    if (ang < 0.0) ang += 2.0 * PI;
    float start = b.z;
    float end = b.w;
    float inside = (end - start >= 2.0 * PI - 1e-4) ? 1.0 : step(start, ang) * step(ang, end);
    return coverage(ring, raa) * inside;
}

float clipAlpha(vec2 guiPos, vec4 clipRect, float clipRadius) {
    if (clipRect.z <= clipRect.x) {
        return 1.0;
    }
    vec2 center = (clipRect.xy + clipRect.zw) * 0.5;
    vec2 halfSize = (clipRect.zw - clipRect.xy) * 0.5;
    float d = sdRoundBox(guiPos - center, halfSize, min(clipRadius, min(halfSize.x, halfSize.y)));
    float aa = max(length(vec2(dFdx(d), dFdy(d))), 1e-4);
    return coverage(d, aa);
}
