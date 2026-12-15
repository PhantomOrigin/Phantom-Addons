#version 330

// Smooth fill, 26.1/26.2 shader format (26.3 uses smooth_fill_rp). Vanilla's position_tex_color,
// unchanged: the work is in the fragment shader.
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
}
