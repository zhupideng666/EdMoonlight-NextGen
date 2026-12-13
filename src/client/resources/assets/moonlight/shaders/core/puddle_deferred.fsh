#version 330

// EdMoonlight NeonPuddles (realistic rain puddles), deferred: runs after the level (before the hand) over the
// whole screen. Every pixel whose reconstructed surface faces up and is the sky-exposed top of its column
// (heightmap) can hold water, at any distance. Water depth: near the player the shallow-water simulation
// (puddle_surge / puddle_water: water collects in hollows, feet push it aside); further out a procedural field
// biased towards hollows of the heightmap. Shading: wet ground darkens, water is a dark Fresnel mirror with
// screen-space reflections (sky colour when the reflected ray leaves the screen), raindrop ripples and sun glint.
#moj_import <moonlight:puddle_noise.glsl>

uniform sampler2D SceneSampler;
// the same scene, bound with linear filtering: reflections and refraction read between pixels
uniform sampler2D SceneLinear;
uniform sampler2D DepthSampler;
uniform sampler2D WaterSampler;
uniform sampler2D HeightSampler;
layout(std140) uniform EdParams {
    vec4 P[24];
};
// P[0..3] inverse(projection * viewRotation), P[4..7] projection * viewRotation
#define CamGrid P[8].xz          // camera xz relative to the simulation grid origin (blocks)
#define GridN P[8].w
#define MapRefY P[9].x           // heightmap reference height relative to the camera
#define MapOrigin P[9].yz        // world xz of heightmap texel 0 minus the camera xz
#define MapSize P[9].w
#define GridOrigin P[10].xy      // simulation grid origin, wrapped to the noise period
#define Cells P[10].z
#define SimRadius P[10].w
#define Threshold P[11].x
#define Wetness P[11].y
#define Rain P[11].z
#define Time P[11].w
#define SkyColor P[12].rgb
#define ZeroToOne P[12].w
#define FogColor P[13].rgb
#define FlipY P[13].w
#define SunDir P[14].xyz
#define Daylight P[14].w
#define MaxDist P[15].x
#define Reflections P[15].y
#define Ripples P[15].z
#define WetGround P[15].w
#define FogStart P[16].x
#define FogEnd P[16].y
#define Debug int(P[16].z + 0.5)
#define WaterSurf P[16].w        // 1 = open water (heightmap b = 100) is a mirror too
#define Mirror P[17].x           // 0 = physical Fresnel only .. 1 = strong mirror

in vec2 texCoord;
out vec4 fragColor;

const float PERIOD = 4096.0;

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

// ---- heightmap: rg = top of the column (16 bit fixed, +128 blocks), b = water may collect there ----
vec2 mapAt(ivec2 c) {
    int s = int(MapSize);
    if (c.x < 0 || c.y < 0 || c.x >= s || c.y >= s) return vec2(-1000.0, 0.0);
    vec4 t = floor(texelFetch(HeightSampler, c, 0) * 255.0 + 0.5);
    return vec2((t.r * 256.0 + t.g) / 256.0 - 128.0 + MapRefY, t.b / 255.0);
}

// ---- simulation depth (inputs are bound with nearest filtering, so it is filtered by hand) ----
// Cubic B-spline over 4x4 cells: depth and its slope are smooth across cell borders. Plain bilinear has a constant
// slope inside each cell, so the surface normal taken from it jumped at every quarter block and the reflection broke
// into facets. Returns x = depth (blocks), yz = slope of the water surface (blocks per block). The surface is the
// depth minus the settled depth (w): a puddle at rest is level even though it is deeper in the middle.
vec3 simDepth(vec2 gridLocal) {
    vec2 q = gridLocal * Cells - 0.5;
    vec2 i0 = floor(q);
    vec2 f = q - i0;
    vec2 f2 = f * f, f3 = f2 * f;
    vec2 w0 = (1.0 - 3.0 * f + 3.0 * f2 - f3) / 6.0;
    vec2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
    vec2 w2 = (1.0 + 3.0 * f + 3.0 * f2 - 3.0 * f3) / 6.0;
    vec2 w3 = f3 / 6.0;
    vec2 d0 = (-1.0 + 2.0 * f - f2) * 0.5;
    vec2 d1 = (-4.0 * f + 3.0 * f2) * 0.5;
    vec2 d2 = (1.0 + 2.0 * f - 3.0 * f2) * 0.5;
    vec2 d3 = f2 * 0.5;
    vec4 wx = vec4(w0.x, w1.x, w2.x, w3.x), wz = vec4(w0.y, w1.y, w2.y, w3.y);
    vec4 dx = vec4(d0.x, d1.x, d2.x, d3.x), dz = vec4(d0.y, d1.y, d2.y, d3.y);
    ivec2 base = ivec2(i0) - 1;
    ivec2 hi = ivec2(int(GridN) - 1);
    vec3 r = vec3(0.0);
    for (int z = 0; z < 4; z++) {
        vec4 row, surf;
        for (int x = 0; x < 4; x++) {
            vec4 t = texelFetch(WaterSampler, clamp(base + ivec2(x, z), ivec2(0), hi), 0);
            row[x] = t.x;
            surf[x] = t.x > 0.0 ? t.x - t.w : 0.0;
        }
        r.x += wz[z] * dot(wx, row);
        r.y += wz[z] * dot(dx, surf);
        r.z += dz[z] * dot(wx, surf);
    }
    r.yz *= Cells;
    return r;
}

// ---- raindrop ripples: expanding rings from random drops, one per cell and cycle ----
vec2 ripple(vec2 p, float t) {
    vec2 g = vec2(0.0);
    vec2 cell = floor(p);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 c = ivec2(cell) + ivec2(x, y);
            float h = hash2(c);
            float h2 = hash2(c + ivec2(71, 13));
            vec2 o = vec2(c) + vec2(h, h2);
            float ph = fract(t * (0.9 + h * 0.5) + h2);
            float r = ph * 1.1;
            vec2 dv = p - o;
            float dist = length(dv);
            float w = dist - r;
            float env = (1.0 - ph) * (1.0 - ph) * smoothstep(0.25, 0.0, abs(w));
            g += (dist > 1e-4 ? dv / dist : vec2(0.0)) * cos(w * 25.0) * env;
        }
    }
    return g;
}

vec3 skyAlong(vec3 dir) {
    float up = clamp(dir.y, 0.0, 1.0);
    return mix(FogColor, SkyColor, smoothstep(0.0, 0.35, up));
}

/** Distance from the camera of what the depth buffer holds at uv (sky = very far). Depth is read with texelFetch:
 *  nearest filtering, without the half-texel rounding of texture() deciding which side of an edge we land on. */
float sceneDistAt(vec2 uv) {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 px = clamp(ivec2(uv * vec2(size)), ivec2(0), size - 1);
    float d = texelFetch(DepthSampler, px, 0).r;
    return d > 0.0 ? length(viewPos((vec2(px) + 0.5) / vec2(size), d)) : 1e9;
}

/**
 * Screen-space reflection; rgb = colour, a = weight of the hit (0 = nothing found).
 * The ray is projected once and marched across the screen in steps of about two pixels (perspective-correct
 * interpolation of the camera-relative position), so a thin pillar is never stepped over. The first step that ends
 * behind the depth buffer, by no more than the distance the ray covered in that step plus a margin, is refined by
 * bisection to the crossing, and the colour is read with linear filtering. The old march in world space took steps
 * of 1/12 of the distance (2.5 blocks at 30 blocks) with a random per-pixel start, so neighbouring pixels hit or
 * missed the same edge and the reflection came out blocky and speckled.
 */
vec4 trace(vec3 origin, vec3 dir) {
    mat4 vp = mat4(P[4], P[5], P[6], P[7]);
    float len = 96.0;
    vec3 endP = origin + dir * len;
    vec4 c0 = vp * vec4(origin, 1.0);
    vec4 c1 = vp * vec4(endP, 1.0);
    if (c0.w <= 0.05) return vec4(0.0);
    if (c1.w < 0.05) {
        // the ray runs behind the camera: stop it at the near plane
        len *= (c0.w - 0.05) / (c0.w - c1.w);
        endP = origin + dir * len;
        c1 = vp * vec4(endP, 1.0);
    }
    float k0 = 1.0 / c0.w, k1 = 1.0 / c1.w;
    vec2 s0 = toUv(c0.xy * k0), s1 = toUv(c1.xy * k1);
    vec2 ds = s1 - s0;
    // clip the screen segment to the screen
    float tMax = 1.0;
    if (ds.x > 1e-6) tMax = min(tMax, (1.0 - s0.x) / ds.x); else if (ds.x < -1e-6) tMax = min(tMax, -s0.x / ds.x);
    if (ds.y > 1e-6) tMax = min(tMax, (1.0 - s0.y) / ds.y); else if (ds.y < -1e-6) tMax = min(tMax, -s0.y / ds.y);
    vec2 res = vec2(textureSize(DepthSampler, 0));
    float pixels = length(ds * res) * tMax;
    if (pixels < 1.0) return vec4(0.0);
    const int MAX_STEPS = 128;
    float stride = max(2.0, pixels / float(MAX_STEPS));
    int steps = int(min(float(MAX_STEPS), ceil(pixels / stride)));
    float dtS = tMax * stride / pixels;
    // interleaved gradient noise, only shifts the samples within one stride (a pixel or two)
    float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    vec3 a0 = origin * k0, a1 = endP * k1;
    float prevS = 0.0, prevRay = length(origin);
    for (int i = 1; i <= MAX_STEPS; i++) {
        if (i > steps) break;
        float s = min(tMax, (float(i) - 1.0 + jit) * dtS + dtS * 0.5);
        vec3 q = mix(a0, a1, s) / mix(k0, k1, s);
        float ray = length(q);
        float scene = sceneDistAt(mix(s0, s1, s));
        float behind = ray - scene;
        if (behind > 0.0 && behind < abs(ray - prevRay) * 1.5 + 0.15 + ray * 0.01) {
            float lo = prevS, hi = s;
            for (int k = 0; k < 8; k++) {
                float mid = (lo + hi) * 0.5;
                vec3 qm = mix(a0, a1, mid) / mix(k0, k1, mid);
                if (sceneDistAt(mix(s0, s1, mid)) < length(qm)) hi = mid; else lo = mid;
            }
            vec2 uv = mix(s0, s1, hi);
            vec2 edge = smoothstep(vec2(0.0), vec2(0.06), uv) * smoothstep(vec2(0.0), vec2(0.06), 1.0 - uv);
            // reflections of things far along the ray fade into the sky colour rather than ending in a hard edge
            float far = 1.0 - smoothstep(len * 0.7, len, length(mix(a0, a1, hi) / mix(k0, k1, hi) - origin));
            return vec4(texture(SceneLinear, uv).rgb, edge.x * edge.y * far);
        }
        prevS = s;
        prevRay = ray;
    }
    return vec4(0.0);
}

/** Everything seen along the reflected ray: sky colour, the sky on screen in that direction (sun, clouds, aurora),
 *  then screen-space hits on terrain in front of it. */
vec3 reflection(vec3 rel, vec3 nGeo, vec3 R) {
    vec3 refl = skyAlong(R);
    if (Reflections < 0.5) return refl;
    mat4 vp = mat4(P[4], P[5], P[6], P[7]);
    vec4 sc = vp * vec4(R * 4096.0, 1.0);
    if (sc.w > 0.0) {
        vec2 suv = toUv(sc.xy / sc.w);
        if (all(greaterThan(suv, vec2(0.0))) && all(lessThan(suv, vec2(1.0))) && texture(DepthSampler, suv).r <= 0.0) {
            vec2 e = smoothstep(vec2(0.0), vec2(0.1), suv) * smoothstep(vec2(0.0), vec2(0.1), 1.0 - suv);
            refl = mix(refl, texture(SceneLinear, suv).rgb, e.x * e.y);
        }
    }
    vec4 hit = trace(rel + nGeo * 0.02, R);
    return mix(refl, hit.rgb, hit.a);
}

/** Fresnel of water (Schlick, n = 1.33), lifted towards a mirror by the Mirror setting. */
float fresnel(float ndv, float lift) {
    float F = 0.02 + 0.98 * pow(1.0 - ndv, 5.0);
    return mix(F, 1.0, lift);
}

float sceneFog(float dist) {
    return clamp((dist - FogStart) / max(1.0, FogEnd - FogStart), 0.0, 1.0);
}

void main() {
    vec3 scene = texture(SceneSampler, texCoord).rgb;
    float d = texture(DepthSampler, texCoord).r;
    if (d <= 0.0 || (Wetness <= 0.001 && WaterSurf < 0.5)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec3 rel = viewPos(texCoord, d);
    float dist = length(rel);
    if (dist > max(MaxDist, WaterSurf > 0.5 ? FogEnd : 0.0)) {
        fragColor = vec4(scene, 1.0);
        return;
    }

    // surface normal from the depth of the neighbouring pixels (smaller difference on each axis)
    vec2 px = 1.0 / vec2(textureSize(DepthSampler, 0));
    vec3 r1 = viewPos(texCoord + vec2(px.x, 0.0), texture(DepthSampler, texCoord + vec2(px.x, 0.0)).r);
    vec3 l1 = viewPos(texCoord - vec2(px.x, 0.0), texture(DepthSampler, texCoord - vec2(px.x, 0.0)).r);
    vec3 u1 = viewPos(texCoord + vec2(0.0, px.y), texture(DepthSampler, texCoord + vec2(0.0, px.y)).r);
    vec3 d1 = viewPos(texCoord - vec2(0.0, px.y), texture(DepthSampler, texCoord - vec2(0.0, px.y)).r);
    vec3 dx = length(r1 - rel) < length(rel - l1) ? r1 - rel : rel - l1;
    vec3 dy = length(u1 - rel) < length(rel - d1) ? u1 - rel : rel - d1;
    vec3 nGeo = normalize(cross(dy, dx));
    if (dot(nGeo, rel) > 0.0) nGeo = -nGeo;
    if (Debug == 1) { fragColor = vec4(nGeo * 0.5 + 0.5, 1.0); return; }
    if (Debug == 2) {
        vec2 tt = mapAt(ivec2(floor(rel.xz - MapOrigin)));
        fragColor = vec4(clamp(rel.y - tt.x + 0.5, 0.0, 1.0), tt.y, fract(tt.x), 1.0);
        return;
    }
    // only the sky-exposed top of a column (slabs, paths, farmland: up to a block below the heightmap top)
    vec2 mapC = rel.xz - MapOrigin;
    ivec2 mc = ivec2(floor(mapC));
    vec2 top = mapAt(mc);
    bool waterCol = top.y > 0.3 && top.y < 0.5;
    // flowing water slopes (corner heights are averaged with the neighbours): it may tilt more than a puddle
    if (nGeo.y < (waterCol && WaterSurf > 0.5 ? 0.7 : 0.92)) {
        fragColor = vec4(scene, 1.0);
        return;
    }
    vec2 w = GridOrigin + CamGrid + rel.xz;        // wrapped world xz for noise
    // ---- open water: a mirror. top.x is the column's own fluid surface (source ~0.89, flowing water 1/8 lower per
    // block); the drawn surface averages corner heights with the neighbours, so allow a little over 1/8 either way ----
    if (WaterSurf > 0.5 && waterCol && rel.y <= top.x + 0.16 && rel.y > top.x - 0.3) {
        vec3 V = normalize(-rel);
        float near = 1.0 - smoothstep(24.0, 64.0, dist);
        // follow the drawn surface: flat on lakes, tilted where the water runs downhill
        vec3 n = nGeo.y > 0.995 ? vec3(0.0, 1.0, 0.0) : nGeo;
        // slow swell + fine wind ripples (both fade out with distance, where they would only shimmer)
        vec2 sw = vec2(vnoise2(w * 0.35 + vec2(Time * 0.18, 0.0)), vnoise2(w * 0.35 + vec2(7.3, -Time * 0.15))) - 0.5;
        vec2 fn = vec2(vnoise2(w * 2.2 + Time * 0.6), vnoise2(w * 2.2 - Time * 0.55 + 13.1)) - 0.5;
        n.xz += sw * 0.05 + fn * 0.035 * near;
        float rippleFade = 1.0 - smoothstep(12.0, 40.0, dist);
        if (Ripples > 0.5 && Rain > 0.01 && rippleFade > 0.0) {
            vec2 g = ripple(w * 2.6, Time * 1.3) + ripple(w * 2.6 + 17.3, Time * 1.3 + 0.5) * 0.7;
            n.xz += g * 0.2 * Rain * rippleFade;
        }
        n = normalize(n);
        vec3 R = reflect(-V, n);
        if (R.y < 0.02) R = normalize(vec3(R.x, 0.02, R.z));
        float F = fresnel(max(dot(n, V), 0.0), Mirror * 0.3);
        vec3 refl = reflection(rel, nGeo.y > 0.995 ? vec3(0.0, 1.0, 0.0) : nGeo, R);
        float sun = pow(max(dot(R, SunDir), 0.0), 900.0) * Daylight * 5.0;
        // the vanilla water (its colour, what lies below) stays underneath; it gets a little darker where it mirrors
        vec3 outc = mix(scene * (1.0 - 0.25 * Mirror), refl, F) + vec3(1.0, 0.96, 0.88) * sun;
        outc = mix(outc, scene, sceneFog(dist));
        fragColor = vec4(clamp(outc, 0.0, 1.0), 1.0);
        return;
    }
    if (Wetness <= 0.001 || dist > MaxDist || top.y < 0.5 || rel.y > top.x + 0.03 || rel.y < top.x - 1.02) {
        fragColor = vec4(scene, 1.0);
        return;
    }

    vec2 local = CamGrid + rel.xz;                 // relative to the simulation grid origin
    // far: procedural depth, deeper in hollows of the heightmap
    // (only columns that hold ground count: water, leaves and the outside of the map are not a rim of a hollow)
    vec2 h0 = mapAt(mc + ivec2(2, 0)), h1 = mapAt(mc + ivec2(-2, 0)), h2 = mapAt(mc + ivec2(0, 2)), h3 = mapAt(mc + ivec2(0, -2));
    vec4 ok = step(vec4(0.5), vec4(h0.y, h1.y, h2.y, h3.y));
    float nOk = dot(ok, vec4(1.0));
    float hollow = nOk > 0.0 ? clamp(dot(ok, vec4(h0.x, h1.x, h2.x, h3.x)) / nOk - top.x, -1.0, 1.0) : 0.0;
    float th = Threshold + (1.0 - Wetness) * 0.25;
    float farDepth = puddleDepth(puddleField(w), hollow, th, Wetness);
    // near: the simulation (fades into the procedural field towards its edge)
    float nearW = 1.0 - smoothstep(SimRadius * 0.7, SimRadius * 0.95, length(local - vec2(SimRadius + 0.5)));
    // inside the simulated area its depth is used as it is: where feet pushed the water away or it ran off into a
    // hollow the ground is dry (falling back to the procedural field there refilled every footprint at once)
    vec3 s = nearW > 0.0 ? simDepth(local) : vec3(0.0);
    float depth = mix(farDepth, s.x, nearW);

    if (Debug == 3) { fragColor = vec4(clamp(depth * 20.0, 0.0, 1.0), clamp(farDepth * 20.0, 0.0, 1.0), nearW, 1.0); return; }
    float fade = 1.0 - smoothstep(MaxDist * 0.75, MaxDist, dist);
    float water = smoothstep(0.01, 0.018, depth) * fade;
    // a narrow damp rim around each puddle (and generally damp ground while it rains). Far out the negative part of the
    // procedural depth is the rim; the simulation has no negative depth, but its B-spline spreads a little past the
    // water, which gives the rim there.
    float rimFar = smoothstep(-0.006, 0.012, farDepth);
    float rimNear = smoothstep(0.0004, 0.008, s.x);
    float wet = max(mix(rimFar, rimNear, nearW), Rain * 0.45) * Wetness * fade * WetGround;

    // ground: wet surfaces get darker and a little more saturated
    float lum = dot(scene, vec3(0.299, 0.587, 0.114));
    vec3 ground = mix(scene, mix(vec3(lum), scene, 1.12) * 0.74, wet * 0.8);

    vec3 V = normalize(-rel);
    vec3 n = vec3(0.0, 1.0, 0.0);
    if (water > 0.0) {
        // simulated surface (wakes, ripples from feet)
        if (nearW > 0.0) {
            n.xz -= s.yz * 5.0 * nearW;
        }
        // rain drops, fading with distance (they would only alias)
        float rippleFade = 1.0 - smoothstep(12.0, 40.0, dist);
        if (Ripples > 0.5 && Rain > 0.01 && rippleFade > 0.0) {
            vec2 g = ripple(w * 2.6, Time * 1.3) + ripple(w * 2.6 + 17.3, Time * 1.3 + 0.5) * 0.7;
            n.xz += g * 0.22 * Rain * rippleFade;
        }
        // breeze
        n.xz += (vec2(vnoise2(w * 1.7 + Time * 0.35), vnoise2(w * 1.7 - Time * 0.3 + 9.0)) - 0.5) * 0.03;
        n = normalize(n);
    }

    vec3 R = reflect(-V, n);
    float ndv = max(dot(n, V), 0.0);
    // puddles: a still film over dark wet ground reads as a mirror, so lift the Fresnel more than for open water
    float F = fresnel(ndv, Mirror * 0.55);
    vec3 refl = water > 0.01 ? reflection(rel, nGeo, R) : skyAlong(R);
    // shallow water: the ground shows through, darker, slightly displaced by the ripples
    vec2 refrUv = texCoord + n.xz * 0.006;
    vec3 under = mix(ground, texture(SceneLinear, refrUv).rgb * 0.6, 0.5) * mix(0.55, 0.35, Mirror);
    float sun = pow(max(dot(R, SunDir), 0.0), 600.0) * Daylight * 4.0;
    vec3 waterColor = mix(under, refl, F) + vec3(1.0, 0.96, 0.88) * sun;

    // wet ground also reflects a little (blurred: sky only)
    vec3 groundCol = mix(ground, skyAlong(reflect(-V, nGeo)), wet * (0.02 + 0.98 * pow(1.0 - ndv, 5.0)) * 0.35);
    vec3 outc = mix(groundCol, waterColor, water);
    // keep the vanilla distance fog on top of what we added
    float fog = sceneFog(dist);
    outc = mix(outc, scene, fog);
    fragColor = vec4(clamp(outc, 0.0, 1.0), 1.0);
}
