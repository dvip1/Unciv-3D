#include "common.glsl"
in vec2 v_corner;
in vec4 v_tone;
in vec3 v_position;
flat in int v_kind;
flat in float v_seed;
uniform vec3 u_right;
uniform vec3 u_up;
uniform sampler2D u_sceneDepth;
uniform vec2 u_planes; // camera near, far
out vec4 o_color;
float eyeDepth(float depth) {
    return 2.0 * u_planes.x * u_planes.y / (u_planes.y + u_planes.x - (depth * 2.0 - 1.0) * (u_planes.y - u_planes.x));
}
void main() {
    float r = length(v_corner);
    // Depth test by hand, which lets clouds fade out where they touch something
    float space = eyeDepth(texelFetch(u_sceneDepth, ivec2(gl_FragCoord.xy), 0).r) - eyeDepth(gl_FragCoord.z);
    if (space < -0.004) discard;
    float alpha = v_tone.a;
    if (v_kind == 0) alpha *= smoothstep(0.0, 0.06, space);
    vec3 normal = vec3(0.0, 1.0, 0.0);
    vec3 color = v_tone.rgb;
    float direct = 0.6;
    if (v_kind == 0 || v_kind == 3) {
        // Billows: noise eats into a soft disc
        float noise = texture(u_noise, v_corner * 0.16 + v_seed * vec2(1.7, 3.1)).r;
        alpha *= smoothstep(1.0, 0.35, r + (noise - 0.5) * 0.9);
        if (v_kind == 0) {
            normal = normalize(u_right * v_corner.x + u_up * (v_corner.y + 0.35) + vec3(0.0, 0.25, 0.0));
            direct = 0.45 + 0.4 * dot(normal, u_sunDirection);
        }
    } else if (v_kind == 1) {
        if (r > 1.0) discard;
        normal = normalize(u_right * v_corner.x + u_up * v_corner.y + cross(u_right, u_up) * sqrt(1.0 - r * r));
        direct = max(dot(normal, u_sunDirection), 0.0);
    }
    if (alpha < 0.004) discard;
    if (v_kind == 4) {
        // Fire shines by itself
        alpha *= smoothstep(1.0, 0.2, r);
        o_color = vec4(finish(color, v_position) * alpha, alpha);
        return;
    }
    color *= u_sunColor * max(direct, 0.0) + ambient(normal);
    o_color = vec4(finish(color, v_position) * alpha, alpha);
}
