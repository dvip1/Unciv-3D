#include "common.glsl"
#include "overlay.glsl"
in vec3 v_position;
in vec3 v_normal;
in vec4 v_biomes;   // grass, plains, desert, tundra
in vec4 v_features; // snow, mountain, woods, unexplored
in vec4 v_state;    // fog, sea, jungle, hill
in float v_river;
uniform float u_detail; // micro detail strength, faded out by zoom
uniform float u_roughness;
uniform float u_time;
uniform sampler2DArray u_groundDetail; // color relative to its average, halved
uniform sampler2DArray u_groundRelief; // normal xy, height
uniform float u_gridOpacity;
uniform vec3 u_selected; // map plane position + strength
out vec4 o_color;

const float SQRT3 = 1.7320508;

// Vector from the center of the containing hex, in the map plane
vec2 hexLocal(vec2 p) {
    float s = p.y / (SQRT3 / 2.0);
    float d = p.x / 1.5;
    vec3 cube = vec3((s - d) / 2.0, -(s + d) / 2.0, 0.0);
    cube.z = -cube.x - cube.y;
    vec3 r = round(cube);
    vec3 e = abs(r - cube);
    if (e.x > e.y && e.x > e.z) r.x = -r.y - r.z;
    else if (e.y > e.z) r.y = -r.x - r.z;
    vec2 hex = vec2(r.x, -r.y);
    return p - vec2(1.5 * (hex.y - hex.x), SQRT3 / 2.0 * (hex.x + hex.y));
}

float hexEdgeDistance(vec2 local) {
    vec2 a = abs(local);
    return SQRT3 / 2.0 - max(a.y, a.x * SQRT3 / 2.0 + a.y * 0.5);
}

vec3 parchment(vec2 p) {
    float broad = texture(u_noise, p * 0.021).r;
    float fibre = texture(u_noise, p * vec2(0.32, 0.19)).g;
    vec3 c = mix(vec3(0.43, 0.335, 0.205), vec3(0.56, 0.455, 0.30), smoothstep(0.25, 0.75, broad));
    return c * (0.95 + 0.10 * fibre);
}

// Layers of the ground texture arrays; 0 to 4 are the biomes
const float ROCK = 5.0;
const float WOODLAND = 6.0;
const float SAND = 7.0;

struct Ground { vec3 tint; vec2 slope; float height; };

// Two sizes of the same scan: the fine one for close-ups, the coarse one still shows from far away and hides repetition
Ground ground(float layer, vec2 uv, vec2 dx, vec2 dy) {
    const mat2 turned = mat2(0.80, 0.60, -0.60, 0.80) * 0.31;
    vec3 coarse = textureGrad(u_groundDetail, vec3(turned * uv, layer), turned * dx, turned * dy).rgb * 2.0;
    // From far away the fine one averages out to nothing, so it need not be read
    float near = smoothstep(0.05, 0.30, u_detail);
    if (near == 0.0) return Ground(mix(vec3(1.0), coarse, 0.75), vec2(0.0), 0.5);
    vec3 fine = mix(vec3(1.0), textureGrad(u_groundDetail, vec3(uv, layer), dx, dy).rgb * 2.0, near);
    vec3 relief = textureGrad(u_groundRelief, vec3(uv, layer), dx, dy).rgb;
    return Ground(fine * mix(vec3(1.0), coarse, 0.75), (relief.rg * 2.0 - 1.0) * near, mix(0.5, relief.b, near));
}

void main() {
    vec2 p = vec2(v_position.x, -v_position.z);
    vec4 n0 = texture(u_noise, p * 0.043);
    vec4 n1 = texture(u_noise, p * 0.23 + 0.37);
    vec4 n2 = texture(u_noise, p * 0.95 + 0.71);
    float unexplored = v_features.w;

    if (unexplored > 0.97) { // nothing but map paper, which covers much of the screen early in a game
        o_color = vec4(finish(drawOverlay(parchment(p), p, fwidth(p), 1.0), v_position), 1.0);
        return;
    }
    vec2 uv = p * 0.75;
    // Taken here, as derivatives are undefined inside of branches
    vec2 dx = dFdx(uv), dy = dFdy(uv);
    vec3 dFdxPosition = dFdx(v_position), dFdyPosition = dFdy(v_position);
    float macro = smoothstep(0.25, 0.75, n0.r);
    float mottled = smoothstep(0.3, 0.7, mix(n1.g, n2.g, 0.35 * u_detail));
    vec3 palette[5] = vec3[5](
        mix(vec3(0.085, 0.140, 0.030), vec3(0.150, 0.190, 0.052), macro) * mix(0.84, 1.12, mottled),
        mix(vec3(0.255, 0.205, 0.080), vec3(0.330, 0.255, 0.110), macro) * mix(0.86, 1.10, mottled),
        mix(vec3(0.480, 0.355, 0.190), vec3(0.570, 0.435, 0.250), macro) * mix(0.93, 1.05, mottled),
        mix(vec3(0.185, 0.175, 0.110), vec3(0.265, 0.240, 0.170), macro) * mix(0.84, 1.12, mottled),
        mix(vec3(0.640, 0.670, 0.700), vec3(0.740, 0.755, 0.770), mottled));

    // Biomes meet along noise and the scans' own relief, like terrain rather than like gradients
    float w[5] = float[5](v_biomes.x, v_biomes.y, v_biomes.z, v_biomes.w, v_features.x);
    float total = 1e-4;
    vec3 albedo = vec3(0.0);
    vec2 slope = vec2(0.0);
    for (int i = 0; i < 5; i++) {
        if (w[i] < 0.06) continue; // would be cubed into nothing
        Ground g = ground(float(i), uv, dx, dy);
        float n = (i == 1 || i == 3) ? n1.g : n1.r;
        float weight = max(w[i] + ((n - 0.5) * 1.7 + (g.height - 0.5) * 0.9) * w[i] * (1.0 - w[i]), 0.0);
        weight *= weight * weight;
        albedo += palette[i] * g.tint * weight;
        slope += g.slope * weight;
        total += weight;
    }
    albedo /= total;
    slope /= total;

    // Woodland floor, darker under the trees
    float woods = smoothstep(0.35, 0.8, v_features.z + (n1.r - 0.5) * 0.3);
    if (woods > 0.01) {
        Ground g = ground(WOODLAND, uv, dx, dy);
        vec3 litter = mix(vec3(0.075, 0.082, 0.034), vec3(0.040, 0.062, 0.022), v_state.z) * g.tint;
        litter = mix(litter, albedo * 0.6, smoothstep(0.1, 0.5, v_features.x + v_biomes.z));
        albedo = mix(albedo, litter, woods * 0.85);
        slope = mix(slope, g.slope, woods);
    }

    vec3 normal = normalize(v_normal);
    float steep = 1.0 - normal.y;

    // Rock where steep, snow on the highest and flattest parts of mountains
    float rockiness = smoothstep(0.16, 0.40, steep + (n1.r - 0.5) * 0.22) * smoothstep(0.03, 0.3, v_features.y + v_state.w * 0.11);
    rockiness = max(rockiness, smoothstep(0.55, 0.9, v_features.y + (n1.g - 0.5) * 0.3) * 0.8);
    if (rockiness > 0.01) {
        // Projected from above or from the side it faces, or cliffs would be streaks
        bool east = abs(normal.x) > abs(normal.z);
        vec3 sx = dFdxPosition * 0.62, sy = dFdyPosition * 0.62;
        vec2 side = (east ? p.yx : p.xy) * 0.62;
        side.y = v_position.y * 0.62;
        vec2 sideDx = vec2(east ? -sx.z : sx.x, sx.y), sideDy = vec2(east ? -sy.z : sy.x, sy.y);
        float above = smoothstep(0.62, 0.80, normal.y + (n1.g - 0.5) * 0.2);
        Ground g = Ground(vec3(0.0), vec2(0.0), 0.0);
        if (above > 0.0) {
            Ground top = ground(ROCK, p * 0.62, vec2(sx.x, -sx.z), vec2(sy.x, -sy.z));
            g.tint += top.tint * above; g.slope += top.slope * above;
        }
        if (above < 1.0) {
            Ground wall = ground(ROCK, side, sideDx, sideDy);
            g.tint += wall.tint * (1.0 - above); g.slope += wall.slope * (1.0 - above);
        }
        vec3 rock = mix(vec3(0.155, 0.138, 0.120), vec3(0.295, 0.268, 0.235), smoothstep(0.3, 0.7, n1.g * 0.6 + n2.r * 0.4)) * g.tint;
        rock = mix(rock, rock * vec3(1.25, 1.02, 0.78), smoothstep(0.1, 0.6, v_biomes.z));
        albedo = mix(albedo, rock, rockiness);
        slope = mix(slope, g.slope * 1.5, rockiness);
    }
    float snowLine = 0.95 - 0.45 * smoothstep(0.1, 0.6, v_biomes.w + v_features.x) + 0.7 * smoothstep(0.1, 0.6, v_biomes.z);
    float cap = smoothstep(snowLine, snowLine + 0.22, v_position.y + (n1.r - 0.5) * 0.35) * smoothstep(0.62, 0.38, steep);
    cap *= smoothstep(0.2, 0.5, v_features.y);
    if (cap > 0.01) {
        Ground g = ground(4.0, uv * 1.3, dx * 1.3, dy * 1.3);
        // Wind packs it into the hollows, leaving streaks of rock
        cap = smoothstep(0.25, 0.75, cap + (n2.g - 0.5) * 0.9 * (1.0 - cap));
        vec3 packed_ = palette[4] * g.tint * mix(vec3(0.80, 0.87, 0.97), vec3(1.0), smoothstep(0.35, 0.65, n1.r));
        albedo = mix(albedo, packed_, cap);
        slope = mix(slope, g.slope * 0.8 - noiseSlope(n2) * 0.25, cap);
    }

    // Beaches, river banks and the sea bed
    float sea = v_state.y;
    float beach = smoothstep(0.095, 0.05, v_position.y + (n1.r - 0.5) * 0.035) * smoothstep(0.12, 0.3, sea);
    float bank = smoothstep(0.24, 0.13, v_river + (n1.g - 0.5) * 0.06) * (1.0 - smoothstep(0.2, 0.5, sea));
    if (beach > 0.01) {
        Ground g = ground(SAND, uv, dx, dy);
        vec3 sand = mix(vec3(0.44, 0.345, 0.205), vec3(0.53, 0.430, 0.275), mottled) * g.tint;
        // Weed and stones further out
        float patches = smoothstep(0.50, 0.66, n0.g * 0.55 + n1.r * 0.45) * smoothstep(-0.05, -0.22, v_position.y);
        sand = mix(sand, vec3(0.095, 0.125, 0.070) * g.tint, patches * 0.75);
        // The strip the waves reach stays dark
        float reach = 0.030 + 0.007 * sin(u_time * 0.55 + p.x * 1.1 + p.y * 0.7) + (n1.g - 0.5) * 0.02;
        sand *= mix(1.0, 0.60, smoothstep(reach + 0.007, reach - 0.007, v_position.y));
        albedo = mix(albedo, sand, beach);
        slope = mix(slope, g.slope, beach);
    }
    albedo = mix(albedo, albedo * 0.42 + vec3(0.062, 0.050, 0.030), bank * 0.85);

    // What is missing from the biomes, see ChunkMesher
    float fallout = 2.0 * (1.0 - dot(v_biomes, vec4(1.0)) - v_features.x - sea - unexplored);
    if (fallout > 0.1) {
        float ashen = smoothstep(0.25, 0.75, fallout + (n1.r - 0.5) * 0.9 + (n2.g - 0.5) * 0.3);
        Ground g = ground(ROCK, uv * 1.4, dx * 1.4, dy * 1.4);
        vec3 ash = mix(vec3(0.080, 0.074, 0.066), vec3(0.150, 0.138, 0.118), mottled);
        ash = mix(ash, vec3(0.185, 0.200, 0.060), smoothstep(0.52, 0.68, n1.g * 0.7 + n2.r * 0.3) * 0.75);
        albedo = mix(albedo, ash * mix(vec3(1.0), g.tint, 0.7), ashen * 0.92);
        slope = mix(slope, g.slope * 0.7, ashen);
    }

    float roughGround = mix(0.75, 1.0, max(rockiness, 0.4 * v_state.w)) * mix(0.55, 1.0, u_detail) * (1.0 - smoothstep(0.1, 0.5, unexplored));
    slope = slope * 0.75 - noiseSlope(n1) * 0.35;
    normal = normalize(normal + vec3(slope.x, 0.0, -slope.y) * roughGround);

    float ndl = max(dot(normal, u_sunDirection), 0.0);
    float lit = sunlight(v_position, normalize(v_normal));
    vec3 view = normalize(u_cameraPosition - v_position);
    vec3 halfway = normalize(view + u_sunDirection);
    // Deliberately weak: natural ground must never look wet
    float shine = pow(max(dot(normal, halfway), 0.0), mix(24.0, 4.0, u_roughness)) * 0.05 * (1.0 - u_roughness);
    vec3 color = albedo * (u_sunColor * ndl * lit + ambient(normal)) + u_sunColor * shine * lit * ndl;
    // Light focused by the waves onto shallow ground
    if (v_position.y < 0.0 && sea > 0.1) {
        vec2 q = p * 1.15;
        float a = texture(u_noise, q + vec2(u_time * 0.013, u_time * 0.008), 2.0).r;
        float b = texture(u_noise, q * 1.27 - vec2(u_time * 0.010, u_time * 0.014), 2.0).g;
        float web = 1.0 - smoothstep(0.0, 0.16, abs(a - b));
        color += albedo * u_sunColor * lit * web * web * 0.38 * smoothstep(0.0, -0.05, v_position.y) * smoothstep(-0.45, -0.12, v_position.y);
    }
    color = fogOfWar(color, v_state.x / max(1.0 - unexplored, 0.05));

    // Unexplored: drawn map paper, unlit so no shape can be read from it
    float edge = unexplored + (n1.r - 0.5) * 0.30 * (1.0 - unexplored) * smoothstep(0.0, 0.2, unexplored);
    float paper = smoothstep(0.30, 0.46, edge);
    float ink = smoothstep(0.20, 0.36, edge) * (1.0 - smoothstep(0.38, 0.56, edge));
    vec3 sheet = parchment(p) * mix(vec3(1.0), vec3(0.66, 0.56, 0.44), ink);
    color = mix(color, sheet, paper);

    vec2 local = hexLocal(p);
    float edgeDistance = hexEdgeDistance(local);
    float aa = fwidth(p.x) + fwidth(p.y);
    float line = 1.0 - smoothstep(0.012, 0.012 + aa * 1.3, edgeDistance);
    color = mix(color, color * 0.25, line * u_gridOpacity * (1.0 - paper) * step(-0.02, v_position.y));
    if (u_selected.z > 0.0 && distance(p - local, u_selected.xy) < 0.1) {
        float ring = smoothstep(0.035, 0.035 + aa, edgeDistance) * (1.0 - smoothstep(0.085, 0.085 + aa, edgeDistance));
        color = mix(color, vec3(0.90, 0.82, 0.58), ring * u_selected.z);
    }
    // Below deeper water it is on the surface instead
    color = drawOverlay(color, p, fwidth(p), smoothstep(-0.07, -0.03, v_position.y));
    o_color = vec4(finish(color, v_position), 1.0);
}
