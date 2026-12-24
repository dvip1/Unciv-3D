#version 330
#include "overlay.glsl"
in vec3 a_position;
in vec3 a_normal;
in vec2 a_uv;
in vec4 a_color;    // square root of linear rgb, wind sway
in vec4 i_position; // xyz, scale
in vec4 i_look;     // cos, sin, tint, fog
uniform mat4 u_viewProjection;
uniform vec3 u_offset;
uniform float u_time;
uniform float u_wind;
uniform int u_clearings;       // Units nearby, which trees make room for. Negative for everything else.
uniform vec2 u_clearing[32]; // x and z
out vec3 v_position;
out vec3 v_normal;
out vec4 v_color;
out vec2 v_uv;
out float v_tint;
out float v_fog;
vec3 turn(vec3 v) { return vec3(v.x * i_look.x - v.z * i_look.y, v.y, v.x * i_look.y + v.z * i_look.x); }
void main() {
    float scale = i_position.w;
    for (int i = 0; i < u_clearings; i++) scale *= smoothstep(0.36, 0.50, distance(u_clearing[i], i_position.xz + u_offset.xz));
    // Borders have to stay visible in forests
    if (u_clearings >= 0) scale *= smoothstep(0.09, 0.25, borderDistance(vec2(i_position.x + u_offset.x, -i_position.z)));
    vec3 position = turn(a_position) * scale + i_position.xyz + u_offset;
    float phase = u_time * 1.1 + i_position.x * 1.7 + i_position.z * 1.3;
    position.xz += vec2(sin(phase), cos(phase * 0.8)) * a_color.a * u_wind * 0.012;
    v_position = position;
    v_normal = turn(a_normal);
    v_color = vec4(a_color.rgb * a_color.rgb, a_color.a);
    v_uv = a_uv;
    v_tint = i_look.z;
    v_fog = i_look.w;
    gl_Position = u_viewProjection * vec4(position, 1.0);
}
