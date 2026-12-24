#include "common.glsl"
#include "overlay.glsl"
in vec3 v_position;
in vec3 v_normal;
in vec4 v_color; // linear rgb, wind sway which only foliage has
in vec2 v_uv;
in float v_tint;
in float v_fog;
uniform sampler2D u_props;
uniform float u_multisampled;
out vec4 o_color;
void main() {
    vec4 surface = texture(u_props, v_uv);
    // Thin leaves average out in smaller mip levels, which would make trees go bald with distance
    vec2 texels = v_uv * vec2(textureSize(u_props, 0));
    vec2 dx = dFdx(texels), dy = dFdy(texels);
    float level = clamp(0.5 * log2(max(dot(dx, dx), dot(dy, dy))), 0.0, 5.0);
    float alpha = surface.a * (1.0 + 0.22 * level);
    alpha = clamp((alpha - 0.5) / max(fwidth(alpha), 0.02) + 0.5, 0.0, 1.0);
    if (alpha < mix(0.5, 0.05, u_multisampled)) discard;

    float leaf = smoothstep(0.02, 0.10, v_color.a);
    vec3 normal = normalize(v_normal);
    vec3 albedo = v_color.rgb * pow(surface.rgb, vec3(2.2)) * 2.2;
    albedo *= mix(vec3(1.0), mix(vec3(0.72, 0.82, 0.78), vec3(1.28, 1.12, 0.92), v_tint), leaf);
    float facing = dot(normal, u_sunDirection);
    float direct = mix(max(facing, 0.0), max(facing * 0.75 + 0.25, 0.0), leaf);
    float lit = sunlight(v_position, normal);
    vec3 color = albedo * (u_sunColor * direct * mix(lit, max(lit, 0.12), leaf) + ambient(normal));
    // Only a hint of what's on the ground, so one can tell what belongs to a forest tile
    vec2 p = vec2(v_position.x, -v_position.z);
    color = drawOverlay(fogOfWar(color, v_fog), p, vec2(0.02), 0.5);
    o_color = vec4(finish(color, v_position), alpha);
}
