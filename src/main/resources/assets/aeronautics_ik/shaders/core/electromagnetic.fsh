#version 150

uniform float GameTime;

in vec3 worldPos;
in vec4 vertexColor;  // rgb = tint, a = intensity multiplier

out vec4 fragColor;

// --- Procedural noise ---
float hash(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 74.17);
    return fract(p.x * p.y);
}
float valueNoise(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i+vec2(1,0)), f.x),
               mix(hash(i+vec2(0,1)), hash(i+vec2(1,1)), f.x), f.y);
}
float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) { v += a * valueNoise(p); p = p * 2.1 + vec2(1.7, 9.2); a *= 0.5; }
    return v;
}

void main() {
    float t = GameTime * 0.001;

    // Use world position as noise UV — tiles naturally, gives consistent look
    vec2 uv = worldPos.xz * 0.5;

    float n1 = fbm(uv * 3.5 + vec2( t * 1.1,  t * 0.6));
    float n2 = fbm(uv * 7.0 + vec2(-t * 0.8,  t * 1.3) + n1 * 0.5);
    float field = n1 * 0.55 + n2 * 0.45;

    // Base electromagnetic color (cyan → white at highlights)
    float highlight = smoothstep(0.55, 1.0, field);
    vec3 emColor = mix(vec3(0.05, 0.45, 1.0), vec3(0.20, 0.90, 1.0), n2);
    emColor      = mix(emColor, vec3(1.0), highlight * 0.8);

    // Apply vertex tint (white for base, cyan/magenta for ghosts)
    emColor = mix(emColor, vertexColor.rgb, 0.5);

    // Pulse animation
    float pulse = 0.80 + 0.20 * sin(GameTime * 0.003 + n1 * 6.28318);

    // vertexColor.a = intensity. Balanced: visible on dark textures but not blown out.
    float intensity = vertexColor.a;
    float alpha = (0.30 + field * 0.35) * pulse * (0.45 + intensity * 0.55);

    fragColor = vec4(emColor, alpha);
}
