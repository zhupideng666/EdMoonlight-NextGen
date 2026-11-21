#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// EdMoonlight NeonPuddles: camera-relative block-top quads; the fragment shader evaluates the liquid.
layout(std140) uniform PuddleParams {
    vec4 P[4];
    vec4 Lut[64];
};

in vec3 Position;
in vec4 Color;

out vec2 localXZ;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // P[3].xy = camera position relative to the grid origin
    localXZ = Position.xz + P[3].xy;
    vertexColor = Color;
}
