#include "common.glsl"
#include "overlay.glsl"
in vec3 v_position;
in float v_depth;
in float v_river;
in vec4 v_state; // unexplored, fog, sea, still water
in vec2 v_flow;  // direction rivers run in, map plane
uniform float u_time;
uniform float u_detail;
uniform vec3 u_shallowColor;
uniform vec3 u_deepColor;
uniform float u_foam;
uniform float u_waves;
uniform float u_clarity;
uniform float u_reflection;
uniform sampler2D u_scene;      // everything below and around the water
uniform sampler2D u_sceneDepth;
uniform vec2 u_planes;          // camera near, far
out vec4 o_color;

float eyeDepth(float depth) {
    return 2.0 * u_planes.x * u_planes.y / (u_planes.y + u_planes.x - (depth * 2.0 - 1.0) * (u_planes.y - u_planes.x));
}

// Blurred by a mip bias: water has no use for the noise's roughest octave
vec2 wave(vec2 p, vec2 drift) { return noiseSlope(texture(u_noise, p + drift * u_time, 1.6)); }

// Ripples carried along by the current. Two copies take turns, so neither gets stretched for long.
vec2 current(vec2 p, vec2 flow) {
    float phase = u_time * 0.22 + texture(u_noise, p * 0.11).g;
    float a = fract(phase), b = fract(phase + 0.5);
    vec2 stretch = vec2(0.85);
    vec2 first = noiseSlope(texture(u_noise, (p - flow * a * 0.55) * stretch, 1.0));
    vec2 second = noiseSlope(texture(u_noise, (p - flow * b * 0.55) * stretch + 0.37, 1.0));
    return mix(first, second, abs(1.0 - 2.0 * a));
}

vec3 sky(vec3 direction) {
    float up = max(direction.y, 0.02);
    vec3 color = mix(vec3(0.62, 0.70, 0.78), vec3(0.20, 0.36, 0.60), pow(up, 0.55));
    float cloud = texture(u_noise, direction.xz / (up + 0.35) * 0.16 + v_position.xz * 0.006 + u_time * 0.0004).r;
    return mix(color, vec3(0.86, 0.87, 0.88), smoothstep(0.40, 0.80, cloud) * 0.45);
}

void main() {
    vec2 p = vec2(v_position.x, -v_position.z);
    vec2 pixel = fwidth(p);
    float sea = smoothstep(0.03, 0.22, v_state.z);
    float river = 1.0 - smoothstep(0.095, 0.095 + 0.02 + fwidth(v_river), v_river);
    float shore = smoothstep(-0.005, 0.012, v_depth);
    float alpha = max(shore * sea, river * smoothstep(-0.03, 0.01, v_depth));
    if (alpha < 0.01) discard;
    // Depth test by hand. Four samples around the pixel soften edges, matching the already smoothed scene.
    vec2 size = vec2(textureSize(u_scene, 0));
    vec2 screen = gl_FragCoord.xy / size;
    float visible = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 corner = vec2(i & 1, i >> 1) - 0.5;
        visible += step(gl_FragCoord.z - 1e-5, texture(u_sceneDepth, screen + corner * 1.02 / size).r) * 0.25;
    }
    alpha *= visible;
    if (alpha < 0.01) discard;

    // Swell, waves and ripples. Shallows are calmer, rivers only have what the current carries.
    float open = smoothstep(0.02, 0.45, v_depth) * sea;
    vec2 swell = wave(p * 0.050, vec2(0.0045, 0.0030)) + wave(p * 0.083, vec2(-0.0032, 0.0052));
    vec2 chop = wave(p * 0.21, vec2(0.010, -0.007)) + wave(p * 0.34, vec2(-0.012, -0.009));
    vec2 ripple = wave(p * 0.90, vec2(0.022, 0.016)) + wave(p * 1.45, vec2(-0.026, 0.019));
    vec2 slope = swell * 0.45 * open + chop * mix(0.30, 0.50, open) * mix(0.6, 1.0, u_detail) + ripple * mix(0.40, 0.34, open) * u_detail;
    slope = mix(current(p, v_flow) * 0.8 * mix(0.5, 1.0, u_detail), slope, smoothstep(0.15, 0.6, sea));
    slope *= u_waves;
    vec3 normal = normalize(vec3(-slope.x, 1.0, slope.y));

    vec3 toCamera = u_cameraPosition - v_position;
    vec3 view = normalize(toCamera);

    // What lies below, bent by the surface - unless that would pick up something standing in front of the water
    float surface = eyeDepth(gl_FragCoord.z);
    float straight = eyeDepth(texture(u_sceneDepth, screen).r) - surface;
    vec2 bent = screen + slope * vec2(1.0, size.x / size.y) * 0.12 * clamp(straight, 0.0, 0.5) * (6.0 / surface);
    float path = eyeDepth(texture(u_sceneDepth, bent).r) - surface;
    if (path < 0.0) { bent = screen; path = straight; }
    path = max(path, 0.0) * length(toCamera) / surface;
    vec3 below = texture(u_scene, bent).rgb;

    // Red disappears first, then green
    vec3 transmitted = exp(-path * vec3(4.6, 1.75, 1.25) * mix(0.5, 1.6, river * (1.0 - sea)) / max(u_clarity, 0.01));
    float lit = sunlight(v_position, vec3(0.0, 1.0, 0.0));
    vec3 light = u_sunColor * max(dot(normal, u_sunDirection), 0.0) * lit + ambient(normal);
    float deep = smoothstep(0.10, 0.75, v_depth + (texture(u_noise, p * 0.05).r - 0.5) * 0.25);
    vec3 body = mix(u_shallowColor, u_deepColor, deep * (1.0 - river * (1.0 - sea)));
    body = mix(body, u_shallowColor * vec3(0.75, 0.80, 0.80), river * (1.0 - sea));
    float fog = v_state.y / max(1.0 - v_state.x, 0.05);
    vec3 color = below * transmitted + finish(fogOfWar(body * light, fog), v_position) * (1.0 - transmitted);

    // The sky, stronger than physics has it: seen from this high up there would be hardly any
    float facing = max(dot(normal, view), 0.0);
    float fresnel = clamp((0.035 + 0.965 * pow(1.0 - facing, 4.0)) * u_reflection, 0.0, 1.0) * (1.0 - 0.6 * v_state.w);
    vec3 mirrored = reflect(-view, normalize(vec3(-slope.x, 1.0, slope.y)));
    vec3 reflected = sky(mirrored) * mix(0.75, 1.0, lit);
    // Sun glints on wave crests, dim enough not to sparkle
    vec3 halfway = normalize(view + u_sunDirection);
    vec3 crest = normalize(vec3(-slope.x * 1.5, 1.0, slope.y * 1.5));
    float towardsSun = max(dot(crest, halfway), 0.0);
    float glint = (pow(towardsSun, 40.0) * 0.012 + pow(towardsSun, 700.0) * 0.08) * lit * open;
    color = mix(color, finish(fogOfWar(reflected, fog), v_position), fresnel);
    color += finish(fogOfWar(u_sunColor * glint, fog), v_position) * 0.6;

    // Waves rolling in: crests travel towards shallower water and break up into foam
    float ragged = texture(u_noise, p * 0.55 + u_time * 0.004).g - 0.5;
    float lace = texture(u_noise, p * 1.7 - vec2(u_time * 0.011, u_time * 0.006)).r;
    float travel = v_depth * 46.0 + u_time * 0.85 + ragged * 5.0 + texture(u_noise, p * 0.12).r * 9.0;
    float roller = pow(0.5 + 0.5 * sin(travel), 7.0) * smoothstep(0.17, 0.05, v_depth);
    float edge = smoothstep(0.022, 0.004, v_depth + ragged * 0.03 + 0.006 * sin(u_time * 0.55 + p.x * 1.1 + p.y * 0.7));
    float foam = max(edge, roller * 0.85) * smoothstep(0.36, 0.60, lace + 0.12 * edge) * sea;
    foam += 0.16 * smoothstep(0.62, 0.74, lace) * river * (1.0 - sea) * smoothstep(0.055, 0.10, v_river);
    // Whitecaps far out, coming and going with the swell
    float crestline = texture(u_noise, p * vec2(1.1, 3.1) + vec2(u_time * 0.012, -u_time * 0.020)).r;
    float gust = texture(u_noise, p * 0.09 - u_time * 0.0035).g;
    foam += 0.25 * smoothstep(0.66, 0.84, crestline) * smoothstep(0.30, 0.65, v_depth) * sea * smoothstep(0.46, 0.64, gust) * smoothstep(0.25, 0.8, u_detail);
    foam = clamp(foam * u_foam, 0.0, 0.9) * (1.0 - smoothstep(0.05, 0.4, v_state.w));
    color = mix(color, finish(fogOfWar(vec3(0.72, 0.75, 0.74) * (light * 0.5 + 0.1), fog), v_position), foam);

    color = drawOverlay(color, p, pixel, 1.0);
    alpha *= 1.0 - smoothstep(0.40, 0.5, v_state.x);
    o_color = vec4(color * alpha, alpha);
}
