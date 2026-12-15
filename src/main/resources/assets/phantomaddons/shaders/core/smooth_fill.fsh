#version 330

// A rectangle drawn with exact edge coverage, so it keeps its true size at any scale: a 1-pixel line at
// 4.02 screen pixels per menu pixel covers 4.02 screen pixels everywhere, rather than 4 here and 5 there.
// texCoord0 runs 0..1 across the rectangle; the quad reaches a screen pixel or more past it on each side.
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0; // a white texture, bound because the textured GUI layout expects one

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec2 size = 1.0 / fwidth(texCoord0); // the rectangle's size, in screen pixels
    vec2 p = texCoord0 * size;           // this pixel's centre, in screen pixels from the rectangle's corner
    vec2 cover = clamp(p + 0.5, vec2(0.0), size) - clamp(p - 0.5, vec2(0.0), size);
    vec4 color = vertexColor * texture(Sampler0, vec2(0.5));
    color.a *= cover.x * cover.y;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
}
