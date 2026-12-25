#version 330
in vec2 a_position; // corners from -1 to 1
in vec4 i_place;    // xyz, size
in vec4 i_color;    // linear rgb, opacity
in vec4 i_shape;    // direction with length for what is stretched, else a turn, the age from 0 to 1 and heat; kind, see EffectLayer
uniform mat4 u_viewProjection;
uniform vec3 u_cameraPosition;
uniform vec3 u_right;
uniform vec3 u_up;
out vec2 v_corner;
out vec4 v_tone;
out vec3 v_position;
flat out int v_kind;
flat out float v_seed;
flat out vec2 v_state;
void main() {
    v_kind = int(i_shape.w + 0.5);
    vec3 position = i_place.xyz;
    if (v_kind == 2 || v_kind == 6) {
        // A streak, always showing its broad side
        vec3 side = normalize(cross(i_shape.xyz, u_cameraPosition - position));
        position += a_position.x * i_shape.xyz + a_position.y * side * i_place.w;
    } else if (v_kind == 3) {
        float c = cos(i_shape.x), s = sin(i_shape.x);
        vec2 corner = vec2(a_position.x * c - a_position.y * s, a_position.x * s + a_position.y * c);
        position += vec3(corner.x, 0.0, corner.y) * i_place.w;
    } else if (v_kind == 5) {
        float side = sign(i_shape.z);
        vec2 ahead = vec2(i_shape.x, i_shape.z - side * 10.0);
        vec3 forward = vec3(ahead.x, 0.0, -ahead.y);
        vec3 out_ = vec3(-ahead.y, 0.0, -ahead.x) * side;
        float along = a_position.x * 0.5 + 0.5;
        position += (out_ * along * sqrt(max(1.0 - i_shape.y * i_shape.y, 0.05)) + vec3(0.0, i_shape.y, 0.0) * along + forward * a_position.y * 0.5) * i_place.w;
    } else position += (a_position.x * u_right + a_position.y * u_up) * i_place.w;
    v_corner = a_position;
    v_tone = i_color;
    v_position = position;
    v_seed = i_shape.x;
    v_state = v_kind == 0 ? i_shape.yz : vec2(0.0);
    gl_Position = u_viewProjection * vec4(position, 1.0);
}
