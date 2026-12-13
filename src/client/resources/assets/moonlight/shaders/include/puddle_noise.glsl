// EdMoonlight NeonPuddles: the puddle field shared by the simulation (puddle_shift / puddle_water) and the deferred
// pass, so simulated puddles near the player and procedural ones further out sit in the same places with the same
// depth. No uniforms here: every shader imports this next to its own parameter block. Inputs are world xz wrapped to
// the 4096 noise period.

float hash2(ivec2 c) {
    uint x = uint(c.x), z = uint(c.y);
    uint h = x * 374761393u + z * 668265263u;
    h = (h ^ (h >> 13)) * 1274126177u;
    h ^= h >> 16;
    return float(h & 0xFFFFFFu) / 16777215.0;
}

float vnoise2(vec2 p) {
    vec2 f0 = floor(p);
    ivec2 i = ivec2(f0);
    vec2 f = p - f0;
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = hash2(i), b = hash2(i + ivec2(1, 0)), c = hash2(i + ivec2(0, 1)), d = hash2(i + ivec2(1, 1));
    return a + (b - a) * u.x + (c - a) * u.y + (a - b - c + d) * u.x * u.y;
}

// small puddles a block or two across (1 / 0.5 = 2 block lattice), loosely grouped by a broad octave
float puddleField(vec2 w) {
    float n1 = vnoise2(w * 0.5);
    float n2 = vnoise2(w * 1.3 + vec2(31.7, -17.3));
    float group = vnoise2(w * 0.07 + vec2(-5.1, 8.9));
    return (n1 * 0.62 + n2 * 0.38) * 0.8 + group * 0.2;
}

/** How much deeper puddles get in a hollow: hollow = mean height two blocks around minus the height here (-1..1). */
const float PUDDLE_HOLLOW_BIAS = 0.12;

/**
 * Settled puddle depth (blocks) for a field value f, a threshold th (already raised while the ground is drying) and
 * the wetness 0..1. Negative values (down to -0.05) are dry ground near a puddle and only drive the wet rim.
 */
float puddleDepth(float f, float hollow, float th, float wetness) {
    return clamp((f + hollow * PUDDLE_HOLLOW_BIAS - th) * 0.8, -0.05, 0.08) * wetness;
}
