#version 330
in vec3 a_position;
in vec3 a_normal;
in vec2 a_uv;
in vec4 a_color;    // square root of linear rgb, what this belongs to: see code() in make_units.py
in vec4 i_position; // xyz, scale
in vec4 i_look;     // cos, sin, phase of steps, their size
in vec4 i_first;    // linear rgb of the nation, how red to flash
in vec4 i_second;   // linear rgb of the nation, brightness
in vec4 i_action;   // attack from 0 to 1 with the blow at 0.5 or below -1 for one after the other, fall from 0 to 1 and on into the ground, something random
uniform mat4 u_viewProjection;
uniform vec3 u_offset;
uniform vec3 u_pivot;  // of the arm, see UnitMotion
uniform int u_attack;  // which way it moves
uniform int u_body;    // what the whole does
uniform float u_idle;  // seconds
out vec3 v_position;
out vec3 v_normal;
out vec4 v_color;
out vec2 v_uv;
out float v_tint;
out float v_fog;
const float LEG = 0.150; // Length of legs
const int ARM = 5, ARMS = 6, BARREL = 7, THROWER = 8, FLAG = 9, ROTOR = 10;
const int SLASH = 1, THRUST = 2, DRAW = 3, GUN = 4, COUCH = 5, SLING = 6, SWING = 7;
const int PERSON = 0, RIDER = 1, VEHICLE = 2, SHIP = 3;
vec3 turn(vec3 v) { return vec3(v.x * i_look.x - v.z * i_look.y, v.y, v.x * i_look.y + v.z * i_look.x); }
// Forward and down for positive angles
vec3 pitch(vec3 v, float a) { float c = cos(a), s = sin(a); return vec3(v.x, v.y * c - v.z * s, v.y * s + v.z * c); }
vec3 roll(vec3 v, float a) { float c = cos(a), s = sin(a); return vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z); }
float after(float t, float decay) { return t < 0.5 ? 0.0 : smoothstep(0.5, 0.53, t) * exp((0.5 - t) * decay); }
void main() {
    int code = int(a_color.a * 127.5 + 0.25);
    int team = code & 3;
    int limb = code >> 2;
    vec3 position = a_position;
    vec3 normal = a_normal;
    float t = i_action.x < 0.0 ? fract(u_idle * 0.55 - i_action.x) : i_action.x;
    float seed = i_action.z * 6.283;
    float calm = 1.0 - i_look.w;

    if (limb > 0 && limb < ARM) position.z += sin(i_look.z) * i_look.w * max(LEG - position.y, 0.0) * ((limb & 1) == 1 ? 0.7 : -0.7);
    if (limb == ARM || limb == ARMS || limb == THROWER) {
        float angle = 0.0;
        float forward = 0.0;
        if (u_attack == SLASH) angle = -1.15 * smoothstep(0.0, 0.36, t) + 2.35 * smoothstep(0.38, 0.52, t) - 1.2 * smoothstep(0.62, 1.0, t);
        else if (u_attack == THRUST) {
            angle = 1.2 * (smoothstep(0.0, 0.3, t) - smoothstep(0.7, 1.0, t));
            forward = -0.05 * smoothstep(0.15, 0.38, t) + 0.15 * smoothstep(0.40, 0.5, t) - 0.10 * smoothstep(0.55, 0.9, t);
        } else if (u_attack == COUCH) forward = 0.07 * (smoothstep(0.3, 0.5, t) - smoothstep(0.55, 0.9, t));
        else if (u_attack == DRAW && limb == ARM) forward = -0.055 * smoothstep(0.05, 0.42, t) * (1.0 - smoothstep(0.49, 0.52, t));
        else if (u_attack == GUN) {
            angle = 0.12 * (smoothstep(0.05, 0.3, t) - smoothstep(0.7, 1.0, t)) - 0.22 * after(t, 14.0);
            forward = -0.03 * after(t, 14.0);
        } else if (u_attack == SLING) angle = 1.35 * smoothstep(0.42, 0.52, t) - 1.35 * smoothstep(0.65, 1.0, t);
        else if (u_attack == SWING) angle = -0.75 * smoothstep(0.0, 0.35, t) + 1.5 * smoothstep(0.38, 0.54, t) - 0.75 * smoothstep(0.65, 1.0, t);
        if (limb != THROWER) angle += 0.035 * sin(u_idle * 1.7 + seed) * calm;
        position = pitch(position - u_pivot, angle) + u_pivot;
        position.z += forward;
        normal = pitch(normal, angle);
    }
    if (limb == BARREL) position.z -= 0.045 * after(t, 7.0);
    if (limb == FLAG) position.x += 0.011 * sin(position.z * 38.0 + u_idle * 6.0 + seed);
    if (limb == ROTOR) {
        float spin = u_idle * 16.0 + i_look.z + seed;
        float c = cos(spin), s = sin(spin);
        position.xz = vec2(position.x * c - position.z * s, position.x * s + position.z * c);
    }

    float fall = min(i_action.y, 1.0);
    fall *= fall * (2.0 - fall); // slow at first
    if (u_body == PERSON) {
        position.x += 0.012 * position.y / 0.3 * sin(u_idle * 0.9 + seed) * calm;
        position = pitch(position, -1.5 * fall);
        normal = pitch(normal, -1.5 * fall);
        position.y += 0.025 * fall;
    } else if (u_body == RIDER) {
        // Head and neck
        position.y += 0.012 * smoothstep(0.07, 0.17, position.z) * sin(u_idle * 1.2 + seed) * calm;
        position = roll(position, 1.45 * fall);
        normal = roll(normal, 1.45 * fall);
        position.y += 0.05 * fall;
    } else if (u_body == VEHICLE) {
        position = roll(position, 0.22 * fall);
        position.y -= 0.03 * fall;
    } else {
        float heel = 0.030 * sin(u_idle * 0.9 + seed) + 0.6 * fall;
        float nod = 0.018 * sin(u_idle * 1.15 + seed * 1.7) - 0.25 * fall;
        position = pitch(roll(position, heel), nod);
        normal = pitch(roll(normal, heel), nod);
        position.y += 0.005 * sin(u_idle * 1.0 + seed * 2.3) - 0.10 * fall;
    }
    position.y -= max(i_action.y - 1.0, 0.0) * (u_body == PERSON ? 0.10 : 0.30);
    if (u_body < VEHICLE) position.y += abs(cos(i_look.z)) * i_look.w * 0.007;

    position = turn(position) * i_position.w + i_position.xyz + u_offset;
    v_position = position;
    v_normal = turn(normal);
    vec3 color = a_color.rgb * a_color.rgb;
    if (team == 1) color *= i_first.rgb;
    if (team == 2) color *= i_second.rgb;
    v_color = vec4(mix(color * i_second.a, vec3(0.9, 0.03, 0.02), i_first.a), 0.0);
    v_uv = a_uv;
    v_tint = 0.5;
    v_fog = 0.0;
    gl_Position = u_viewProjection * vec4(position, 1.0);
}
