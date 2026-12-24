#version 330
in vec3 a_position;
in vec3 a_normal;
in vec4 a_biomes;
in vec4 a_features;
in vec4 a_state;
in float a_river;
uniform mat4 u_viewProjection;
uniform vec3 u_offset;
out vec3 v_position;
out vec3 v_normal;
out vec4 v_biomes;
out vec4 v_features;
out vec4 v_state;
out float v_river;
void main() {
    v_position = a_position + u_offset;
    v_normal = a_normal;
    v_biomes = a_biomes;
    v_features = a_features;
    v_state = a_state;
    v_river = a_river;
    gl_Position = u_viewProjection * vec4(v_position, 1.0);
}
