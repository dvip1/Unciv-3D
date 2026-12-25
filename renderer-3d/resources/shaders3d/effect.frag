#include "common.glsl"
in vec2 v_corner;
in vec4 v_tone;
in vec3 v_position;
flat in int v_kind;
flat in float v_seed;
flat in vec2 v_state; // age from 0 to 1, heat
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
        // Billows: noise eats into a disc, first at its edge and later everywhere
        vec2 at = v_corner * 0.15 + v_seed * vec2(1.7, 3.1);
        float noise = texture(u_noise, at).r;
        float fine = texture(u_noise, at * 2.7 + v_state.x * vec2(0.03, -0.09)).r;
        float density = 1.0 - r + (noise - 0.5) * 0.9 + (fine - 0.5) * 0.45;
        if (v_kind == 0) {
            alpha *= smoothstep(0.0, 0.48, density - 0.42 * v_state.x * v_state.x) * smoothstep(1.0, 0.8, r);
            normal = normalize(u_right * v_corner.x + u_up * (v_corner.y + 0.35) + vec3(0.0, 0.25, 0.0));
            // Lumps are lighter on the side of the sun
            vec2 sun = vec2(dot(u_sunDirection, u_right), dot(u_sunDirection, u_up));
            float relief = fine - texture(u_noise, (at + sun * 0.035) * 2.7 + v_state.x * vec2(0.03, -0.09)).r;
            direct = clamp(0.42 + 0.42 * dot(normal, u_sunDirection) + relief * 1.1, 0.08, 1.2);
        } else alpha *= smoothstep(0.0, 0.65, density);
    } else if (v_kind == 1) {
        if (r > 1.0) discard;
        normal = normalize(u_right * v_corner.x + u_up * v_corner.y + cross(u_right, u_up) * sqrt(1.0 - r * r));
        direct = max(dot(normal, u_sunDirection), 0.0);
    }
    if (v_kind == 5) {
        // Swept back towards the tip, and half of a body with a tail
        float along = v_corner.x * 0.5 + 0.5;
        float middle = 0.20 + 0.35 * along - 1.05 * along * along;
        float wing = smoothstep(0.02, -0.02, abs(v_corner.y - middle) - 0.34 * (1.0 - along * 0.85));
        float body = smoothstep(0.02, -0.02, along - 0.10 * (1.0 - v_corner.y * v_corner.y));
        alpha *= max(wing, body);
        direct = 0.75;
    }
    if (alpha < 0.004) discard;
    if (v_kind == 4) {
        // Fire shines by itself, in uneven tongues
        float tongue = texture(u_noise, v_corner / max(r, 0.01) * 0.11 + v_seed * vec2(1.3, 2.9)).r;
        alpha *= smoothstep(1.0, 0.2, r / clamp(0.55 + (tongue - 0.5) * 2.2, 0.3, 1.0));
        o_color = vec4(finish(color, v_position) * alpha, alpha);
        return;
    }
    if (v_kind == 6) {
        o_color = vec4(finish(color, v_position) * alpha, alpha);
        return;
    }
    color *= u_sunColor * max(direct, 0.0) + ambient(normal);
    if (v_state.y > 0.0) {
        // What still burns inside of a cloud of smoke
        float glow = v_state.y * smoothstep(0.55, 0.0, v_state.x) * smoothstep(0.25 + 1.3 * v_state.x, 0.75 + 1.3 * v_state.x, 1.25 - r * 0.8 + (texture(u_noise, v_corner * 0.31 + v_seed).r - 0.5) * 1.3);
        color = mix(color, mix(vec3(0.85, 0.15, 0.015), vec3(1.7, 0.80, 0.17), glow * glow), glow);
    }
    o_color = vec4(finish(color, v_position) * alpha, alpha);
}
