#version 330
#extension GL_ARB_separate_shader_objects : require

// Can't moj_import here (the 26.3 shader compiler rejects it), so the uniform blocks are copied from the vanilla gui shaders.
// Smooth fill, 26.3 shader format: see smooth_fill.fsh.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 size = 1.0 / fwidth(texCoord0);
    vec2 p = texCoord0 * size;
    vec2 cover = clamp(p + 0.5, vec2(0.0), size) - clamp(p - 0.5, vec2(0.0), size);
    vec4 color = vertexColor * texture(Sampler0, vec2(0.5));
    color.a *= cover.x * cover.y;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
}
