#version 330
in vec2 a_position;
in float a_depth;
in float a_river;
in vec4 a_state;
in vec4 a_flow;
uniform mat4 u_viewProjection;
uniform vec3 u_offset;
out vec3 v_position;
out float v_depth;
out float v_river;
out vec4 v_state;
out vec2 v_flow;
void main() {
    v_position = vec3(a_position.x, 0.0, a_position.y) + u_offset;
    v_depth = a_depth;
    v_river = a_river;
    v_state = a_state;
    v_flow = a_flow.xy * 2.0 - 1.0;
    gl_Position = u_viewProjection * vec4(v_position, 1.0);
}
