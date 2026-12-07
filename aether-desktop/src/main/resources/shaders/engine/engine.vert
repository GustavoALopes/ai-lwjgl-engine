#version 410 core

layout(location = 0) in vec3 p;
layout(location = 1) in vec2 uv;
layout(location = 2) in vec3 normal;
layout(location = 3) in ivec4 jointIds;
layout(location = 4) in vec4 jointWeights;
uniform int importedModel;
uniform int skinned;
layout(std140) uniform SkinPalette {
    mat4 joints[128];
};

uniform mat4 mvp;
uniform mat4 model;

out vec2 vUv;
out vec3 w;
out vec3 n;

void main() {
    vUv = uv;
    mat4 skin = mat4(1.0);
    if (skinned == 1) {
        skin = joints[jointIds.x] * jointWeights.x + joints[jointIds.y] * jointWeights.y
             + joints[jointIds.z] * jointWeights.z + joints[jointIds.w] * jointWeights.w;
    }
    vec4 position = skin * vec4(p, 1.0);
    w = (model * position).xyz;
    n = importedModel == 1 ? normalize(transpose(inverse(mat3(model * skin))) * normal)
                           : normalize(mat3(model) * normalize(p));
    gl_Position = mvp * position;
}
