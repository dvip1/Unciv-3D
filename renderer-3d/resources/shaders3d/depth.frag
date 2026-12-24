#version 330
// Packs like gdx-gltf's depth shader, so its PBR materials can read the same shadow maps
out vec4 o_color;
void main() {
    float depth = gl_FragCoord.z;
    vec4 color = vec4(depth, fract(depth * 255.0), fract(depth * 65025.0), fract(depth * 16581375.0));
    o_color = color - color.yzww * vec4(1.0 / 255.0, 1.0 / 255.0, 1.0 / 255.0, 0.0);
}
