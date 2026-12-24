#version 330
in vec2 v_uv;
uniform sampler2D u_scene;
uniform sampler2D u_water; // premultiplied, and whatever is in the air above
uniform float u_exposure;
out vec4 o_color;

// Khronos PBR Neutral: leaves everything below ~0.76 untouched, compresses only highlights
vec3 neutral(vec3 color) {
    const float startCompression = 0.8 - 0.04;
    const float desaturation = 0.15;
    float x = min(color.r, min(color.g, color.b));
    float offset = x < 0.08 ? x - 6.25 * x * x : 0.04;
    color -= offset;
    float peak = max(color.r, max(color.g, color.b));
    if (peak < startCompression) return color;
    float d = 1.0 - startCompression;
    float newPeak = 1.0 - d * d / (peak + d - startCompression);
    color *= newPeak / peak;
    float g = 1.0 - 1.0 / (desaturation * (peak - newPeak) + 1.0);
    return mix(color, vec3(newPeak), g);
}

void main() {
    vec4 water = texture(u_water, v_uv);
    vec3 c = texture(u_scene, v_uv).rgb * (1.0 - water.a) + water.rgb;
    c = clamp(neutral(c * u_exposure), 0.0, 1.0);
    c = mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
    // Breaks up banding in smooth areas
    float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    o_color = vec4(c + dither / 255.0, 1.0);
}
