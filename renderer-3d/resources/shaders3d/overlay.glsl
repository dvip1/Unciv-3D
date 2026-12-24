// Borders and highlights, painted onto whatever is drawn. See OverlayGrid for the format.
uniform sampler2D u_overlay;
uniform ivec4 u_overlayGrid; // first column, first row, columns, rows
uniform int u_overlayWrap;   // columns after which the map repeats, or 0

const vec2 EDGES[6] = vec2[6](vec2(0.8660254, 0.5), vec2(0.8660254, -0.5), vec2(0.0, -1.0), vec2(-0.8660254, -0.5), vec2(-0.8660254, 0.5), vec2(0.0, 1.0));

// To the nearest of the edges in mask. Edges end at corners, which makes lines continue around them into the next tile.
float edgesDistance(vec2 local, int mask) {
    float nearest = 9.0;
    for (int i = 0; i < 6; i++) if ((mask & (1 << i)) != 0) {
        vec2 n = EDGES[i];
        nearest = min(nearest, length(vec2(max(abs(dot(local, vec2(-n.y, n.x))) - 0.5, 0.0), 0.8660254 - dot(local, n))));
    }
    return nearest;
}

float band(float d, float from, float to, float aa) {
    return smoothstep(from - aa * 0.5, from + aa * 0.5, d) * (1.0 - smoothstep(to - aa * 0.5, to + aa * 0.5, d));
}

vec3 paint(vec3 stored) { return pow(stored, vec3(2.2)); }

// local: position relative to the tile's center. The result is negative where there is nothing.
ivec2 overlayCell(vec2 p, out vec2 local) {
    float s = p.y / 0.8660254;
    float d = p.x / 1.5;
    vec3 cube = vec3((s - d) / 2.0, -(s + d) / 2.0, 0.0);
    cube.z = -cube.x - cube.y;
    vec3 r = round(cube);
    vec3 e = abs(r - cube);
    if (e.x > e.y && e.x > e.z) r.x = -r.y - r.z;
    else if (e.y > e.z) r.y = -r.x - r.z;
    ivec2 hex = ivec2(r.x, -r.y);
    local = p - vec2(1.5 * float(hex.y - hex.x), 0.8660254 * float(hex.x + hex.y));

    int column = hex.y - hex.x;
    if (u_overlayWrap > 0) {
        int half_ = u_overlayWrap / 2;
        column -= int(floor(float(column + half_) / float(u_overlayWrap))) * u_overlayWrap;
    }
    ivec2 cell = ivec2(column, (hex.x + hex.y) >> 1) - u_overlayGrid.xy;
    if (any(lessThan(cell, ivec2(0))) || any(greaterThanEqual(cell, u_overlayGrid.zw))) return ivec2(-1);
    return ivec2(cell.x, cell.y * 4);
}

int borderEdges(vec2 p, out vec2 local) {
    ivec2 cell = overlayCell(p, local);
    return cell.x < 0 ? 0 : int(texelFetch(u_overlay, cell, 0).a * 255.0 + 0.5) & 63;
}

// To the nearest border, on either side of it. Large if there is none close by.
float borderDistance(vec2 p) {
    if (u_overlayGrid.z == 0) return 9.0;
    vec2 local, unused;
    int edges = borderEdges(p, local);
    float result = edges == 0 ? 9.0 : edgesDistance(local, edges);
    int nearest = 0;
    for (int i = 1; i < 6; i++) if (dot(local, EDGES[i]) > dot(local, EDGES[nearest])) nearest = i;
    float toEdge = 0.8660254 - dot(local, EDGES[nearest]);
    if (toEdge < 0.3 && (borderEdges(p + EDGES[nearest] * (toEdge + 0.1), unused) & (1 << ((nearest + 3) % 6))) != 0) result = min(result, toEdge);
    return result;
}

// p: map plane position, pixel: size of a pixel there
vec3 drawOverlay(vec3 color, vec2 p, vec2 pixel, float strength) {
    if (u_overlayGrid.z == 0 || strength <= 0.0) return color;
    vec2 local;
    ivec2 cell = overlayCell(p, local);
    if (cell.x < 0) return color;
    vec4 outer = texelFetch(u_overlay, cell, 0);
    // Most tiles have nothing on them, thus need no more than this
    int content = int(outer.a * 255.0 + 0.5);
    if (content == 0) return color;
    float aa = max(pixel.x, pixel.y);
    // Lines must not get lost from far away
    float wide = max(1.0, aa / 0.018);

    int edges = content & 63;
    if (edges != 0) {
        vec3 inner = paint(texelFetch(u_overlay, cell + ivec2(0, 1), 0).rgb);
        float distance_ = edgesDistance(local, edges);
        float fade = clamp(1.0 - distance_ / 0.50, 0.0, 1.0);
        color = mix(color, paint(outer.rgb), fade * sqrt(fade) * 0.85 * strength);
        float line = 0.050 * wide;
        color = mix(color, color * 0.35, band(distance_, line, line + 0.022 * wide, aa) * strength);
        color = mix(color, inner, (1.0 - smoothstep(line - aa * 0.5, line + aa * 0.5, distance_)) * strength);
    }
    if ((content & 64) != 0) {
        vec4 area = texelFetch(u_overlay, cell + ivec2(0, 2), 0);
        int areaEdges = int(area.a * 255.0 + 0.5);
        vec3 tint = paint(area.rgb);
        color = mix(color, tint, 0.09 * strength);
        if (areaEdges != 0) {
            float distance_ = edgesDistance(local, areaEdges);
            float fade = clamp(1.0 - distance_ / 0.35, 0.0, 1.0);
            color = mix(color, tint, fade * fade * 0.38 * strength);
            // Dark on both sides, for being visible on snow and sand
            float from = 0.055 * wide, to = 0.095 * wide;
            color = mix(color, color * 0.35, band(distance_, from - 0.02 * wide, to + 0.02 * wide, aa) * 0.8 * strength);
            color = mix(color, tint * 1.1, band(distance_, from, to, aa) * strength);
        }
    }
    if (content >= 128) {
        vec4 marker = texelFetch(u_overlay, cell + ivec2(0, 3), 0);
        vec3 tint = paint(marker.rgb);
        float distance_ = edgesDistance(local, 63);
        float fade = clamp(1.0 - distance_ / 0.5, 0.0, 1.0);
        color = mix(color, tint, marker.a * (0.45 + 0.55 * fade) * strength);
        float from = 0.115, to = from + 0.045 * wide;
        color = mix(color, color * 0.35, band(distance_, from - 0.02 * wide, to + 0.02 * wide, aa) * 0.8 * strength);
        color = mix(color, tint * 1.1, band(distance_, from, to, aa) * strength);
    }
    return color;
}
