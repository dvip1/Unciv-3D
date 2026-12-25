#version 330
// Shared by all scene shaders. Colors are linear.
uniform vec3 u_sunDirection; // towards the sun
uniform vec3 u_sunColor;
uniform vec3 u_skyColor;
uniform vec3 u_groundColor;
uniform vec3 u_cameraPosition;
uniform float u_saturation;
uniform vec4 u_haze; // rgb, density
uniform float u_hazeStart;
uniform mat4 u_shadowMatrix[2];
uniform vec2 u_shadowTexel; // world size of a shadow texel per cascade
uniform float u_shadowStrength;
uniform float u_shadowBias;
uniform sampler2DShadow u_shadowNear;
uniform sampler2DShadow u_shadowFar;
uniform vec3 u_clouds; // how far they have drifted in the map plane, strength of their shadows
uniform sampler2D u_noise; // r, g: independent fbm; b, a: slope of r

vec2 noiseSlope(vec4 noise) { return (noise.ba - 0.5) * 5.0; }

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

float pcf(sampler2DShadow map, vec3 uv) {
    vec2 texel = 1.0 / vec2(textureSize(map, 0));
    float sum = 0.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++)
        sum += texture(map, vec3(uv.xy + vec2(x, y) * texel * 1.2, uv.z));
    return sum / 9.0;
}

float edgeFade(vec3 uv) {
    vec2 d = min(uv.xy, 1.0 - uv.xy);
    return smoothstep(0.01, 0.06, min(d.x, d.y));
}

float sunlight(vec3 position, vec3 normal) {
    float slope = 1.0 - clamp(dot(normal, u_sunDirection), 0.0, 1.0);
    vec3 nearUv = (u_shadowMatrix[0] * vec4(position + normal * u_shadowTexel.x * (1.0 + 2.0 * slope), 1.0)).xyz * 0.5 + 0.5;
    vec3 farUv = (u_shadowMatrix[1] * vec4(position + normal * u_shadowTexel.y * (1.0 + 2.0 * slope), 1.0)).xyz * 0.5 + 0.5;
    nearUv.z -= u_shadowBias;
    farUv.z -= u_shadowBias;
    float nearWeight = edgeFade(nearUv);
    float lit = 1.0;
    if (nearWeight < 1.0) lit = mix(1.0, pcf(u_shadowFar, farUv), edgeFade(farUv));
    if (nearWeight > 0.0) lit = mix(lit, pcf(u_shadowNear, nearUv), nearWeight);
    // Soft shadows of clouds one never gets to see. They follow the sun up from the ground, so mountains have them in the right place.
    vec2 above = position.xz - u_sunDirection.xz / u_sunDirection.y * position.y;
    float cloud = texture(u_noise, vec2(above.x, -above.y) * 0.011 - u_clouds.xy, 1.0).g;
    return mix(1.0, lit, u_shadowStrength) * (1.0 - u_clouds.z * smoothstep(0.50, 0.68, cloud));
}

vec3 ambient(vec3 normal) { return mix(u_groundColor, u_skyColor, normal.y * 0.5 + 0.5); }

// Explored tiles outside of sight: calmer and greyer, but still readable
vec3 fogOfWar(vec3 color, float fog) {
    vec3 muted = mix(vec3(luma(color)), color, 0.28) * vec3(0.50, 0.50, 0.53);
    return mix(color, muted, smoothstep(0.25, 0.75, fog));
}

uniform sampler2D u_climate; // warm, humid, cold, see ClimateGrid
uniform vec4 u_climateArea;  // map plane position of its corner, 1 / its size
vec3 climate = vec3(-1.0);

// Warm light in deserts, crisp and cool in the snow, vapor between the trees of jungles
vec3 regional(vec3 color, vec3 position) {
    if (climate.x < 0.0) climate = textureLod(u_climate, (vec2(position.x, -position.z) - u_climateArea.xy) * u_climateArea.zw, 0.0).rgb;
    color *= mix(vec3(1.0), vec3(1.09, 1.01, 0.88), climate.r);
    if (climate.b > 0.01) {
        // Deeper, bluer shadows. White stays as it is, or drifts would lose their shape.
        color *= mix(vec3(1.0), mix(vec3(0.74, 0.84, 1.02), vec3(0.96, 0.985, 1.01), smoothstep(0.05, 0.55, luma(color))), climate.b);
    }
    if (climate.g > 0.01) {
        float drift = textureLod(u_noise, vec2(position.x, -position.z) * 0.037 + u_clouds.xy * 5.0, 1.0).g;
        float vapor = climate.g * (0.08 + 0.36 * smoothstep(0.38, 0.72, drift)) * exp(-max(position.y - 0.15, 0.0) * 1.6);
        color = mix(color, vec3(0.34, 0.41, 0.36), vapor);
    }
    return color;
}

vec3 finish(vec3 color, vec3 position) {
    color = regional(color, position);
    color = max(mix(vec3(luma(color)), color, u_saturation), 0.0);
    float distance = max(length(u_cameraPosition - position) - u_hazeStart, 0.0);
    return mix(color, u_haze.rgb, 1.0 - exp(-distance * u_haze.a));
}
