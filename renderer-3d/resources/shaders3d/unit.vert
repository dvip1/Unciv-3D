#version 330
in vec3 a_position;
in vec3 a_normal;
in vec2 a_uv;
in vec4 a_color;    // square root of linear rgb, what this belongs to: see code() in make_units.py
in vec4 i_position; // xyz, scale
in vec4 i_look;     // cos, sin, phase of steps, their size
in vec4 i_first;    // linear rgb of the nation, how red to flash
in vec4 i_second;   // linear rgb of the nation, brightness
uniform mat4 u_viewProjection;
uniform vec3 u_offset;
out vec3 v_position;
out vec3 v_normal;
out vec4 v_color;
out vec2 v_uv;
out float v_tint;
out float v_fog;
const float LEG = 0.150; // Length of legs
vec3 turn(vec3 v) { return vec3(v.x * i_look.x - v.z * i_look.y, v.y, v.x * i_look.y + v.z * i_look.x); }
void main() {
    int code = int(a_color.a * 127.5 + 0.25);
    int team = code & 3;
    int limb = code >> 2;
    vec3 position = a_position;
    if (limb > 0) position.z += sin(i_look.z) * i_look.w * max(LEG - position.y, 0.0) * ((limb & 1) == 1 ? 0.7 : -0.7);
    position.y += abs(cos(i_look.z)) * i_look.w * 0.007;
    position = turn(position) * i_position.w + i_position.xyz + u_offset;
    v_position = position;
    v_normal = turn(a_normal);
    vec3 color = a_color.rgb * a_color.rgb;
    if (team == 1) color *= i_first.rgb;
    if (team == 2) color *= i_second.rgb;
    v_color = vec4(mix(color * i_second.a, vec3(0.9, 0.03, 0.02), i_first.a), 0.0);
    v_uv = a_uv;
    v_tint = 0.5;
    v_fog = 0.0;
    gl_Position = u_viewProjection * vec4(position, 1.0);
}
