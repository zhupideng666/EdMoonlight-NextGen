// EdMoonlight NeonPuddles: shared parameters of the shallow-water passes (virtual pipe model, Mei et al. 2007).
// Grid: N x N cells, CELLS cells per block; cell (0,0) starts at world block GridOrigin. Heights are in blocks,
// fluxes in "depth per second" (cell area normalised to 1). Every pass reads and writes with texelFetch on
// gl_FragCoord, so the row order is the same on OpenGL and Vulkan.
// Import puddle_noise.glsl before this file. The float layout must match NeonPuddles.simulate().
layout(std140) uniform EdParams {
    vec4 P[16];
};
#define N int(P[0].x)
#define CELLS int(P[0].y)
#define Dt P[0].z
#define Time P[0].w
#define GridOrigin P[1].xy
#define Shift P[1].zw
#define Gravity P[2].x
#define Damping P[2].y
#define Evaporation P[2].z
#define SpringRate P[2].w
#define PuddleThreshold P[3].x   // field threshold, already raised while the ground is still drying
#define Wetness P[3].y
#define Splash P[3].z
#define SpringChance P[3].w
// P[4..11]: players, xy = position in cell units, zw = velocity in cells per second
#define PlayerCount int(P[12].x)
#define RainRate P[12].y         // blocks per second added everywhere while it rains
#define Refill P[12].z           // blocks per second a puddle fills back up towards its settled depth
#define Rain P[12].w
#define ShiftIsWater P[13].x     // puddle_shift: 1 = water state (seed new cells), 0 = surge state (zero them)
#define RainHeadroom P[13].y     // how far rain may raise a puddle above its settled depth

bool inGrid(ivec2 c) {
    return c.x >= 0 && c.y >= 0 && c.x < N && c.y < N;
}

/**
 * Terrain of the block under cell c: x = top height (relative), y = 1 when there is a surface water may sit on.
 * Stored as RGBA8 (rg = 16-bit fixed point height + 128 blocks, 1/256 block steps; b = valid).
 */
vec2 terrain(sampler2D tex, ivec2 c) {
    if (!inGrid(c)) return vec2(0.0);
    vec4 t = texelFetch(tex, c / CELLS, 0);
    float h = (floor(t.r * 255.0 + 0.5) * 256.0 + floor(t.g * 255.0 + 0.5)) / 256.0 - 128.0;
    return vec2(h, step(0.5, t.b));
}

/** World position (blocks, wrapped) of the centre of cell c. */
vec2 cellWorld(ivec2 c) {
    return GridOrigin + (vec2(c) + 0.5) / float(CELLS);
}

/** Settled puddle depth of cell c (same field and hollow bias as the procedural puddles further out). */
float puddleTarget(sampler2D tex, ivec2 c) {
    vec2 t = terrain(tex, c);
    if (t.y < 0.5) return 0.0;
    int o = 2 * CELLS;
    float sum = 0.0, n = 0.0;
    vec2 a = terrain(tex, c + ivec2(o, 0)), b = terrain(tex, c - ivec2(o, 0));
    vec2 e = terrain(tex, c + ivec2(0, o)), f = terrain(tex, c - ivec2(0, o));
    sum += a.x * a.y + b.x * b.y + e.x * e.y + f.x * f.y;
    n += a.y + b.y + e.y + f.y;
    float hollow = n > 0.0 ? clamp(sum / n - t.x, -1.0, 1.0) : 0.0;
    return max(0.0, puddleDepth(puddleField(cellWorld(c)), hollow, PuddleThreshold, Wetness));
}
