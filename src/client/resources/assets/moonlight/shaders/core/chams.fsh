#version 330

#moj_import <minecraft:dynamictransforms.glsl>

in vec4 vertexColor;

out vec4 fragColor;

void main() {
    // 1.8: texture off, lightmap forced to full bright (240, 240)
    fragColor = vertexColor * ColorModulator;
}
