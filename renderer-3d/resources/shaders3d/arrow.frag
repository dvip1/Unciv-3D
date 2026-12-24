#version 330
in vec3 v_along;
in vec3 v_color;
uniform float u_opacity;
uniform float u_soft; // edges by partial alpha, else cut off
out vec4 o_color;
const float HEAD = 0.34;
void main() {
    float across = abs(v_along.y);
    float left = v_along.z - v_along.x;
    float width = left > HEAD ? 0.042 : left * 0.15 / HEAD;
    // Distance into the shape, also from its ends
    float inside = min(width - across, left > HEAD ? v_along.x : 1.0);
    if (left <= HEAD) inside = min(inside * 0.9, HEAD - left);
    if (left > HEAD) inside = max(inside, min(0.15 - across, HEAD - left));
    float aa = fwidth(v_along.x) + fwidth(across);
    float alpha = smoothstep(-0.5 * aa, 0.5 * aa, inside);
    if (alpha < mix(0.5, 0.05, u_soft)) discard;
    vec3 color = pow(v_color, vec3(2.2));
    color = mix(color * 0.12, color, smoothstep(0.016 - 0.5 * aa, 0.016 + 0.5 * aa, inside));
    o_color = vec4(color, alpha * u_opacity);
}
