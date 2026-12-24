#version 330
in vec3 a_position;
in vec3 a_along; // distance from the start, from the center line, and total length
in vec4 a_color;
uniform mat4 u_viewProjection;
uniform vec3 u_offset;
out vec3 v_along;
out vec3 v_color;
void main() {
    v_along = a_along;
    v_color = a_color.rgb;
    gl_Position = u_viewProjection * vec4(a_position + u_offset, 1.0);
}
