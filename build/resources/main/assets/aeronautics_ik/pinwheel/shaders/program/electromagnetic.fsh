#version 150

uniform float GameTime;
uniform float Intensity;
uniform vec3  TintColor;   // per-pass tint: white = base, cyan = ghost1, magenta = ghost2

in vec3 blockLocalPos;

out vec4 fragColor;

// ── Procedural noise ──────────────────────────────────────────────────────────

float hash(vec2 p) {
    p = fract(p * vec2(127.1, 311.7));
    p += dot(p, p + 74.17);
    return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i),               hash(i + vec2(1,0)), f.x),
        mix(hash(i + vec2(0,1)),   hash(i + vec2(1,1)), f.x),
        f.y);
}

float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * valueNoise(p);
        p  = p * 2.1 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

// ── Face-aligned UV ───────────────────────────────────────────────────────────

vec2 faceUV(vec3 p) {
    vec3 d = abs(p - 0.5);
    if (d.x >= d.y && d.x >= d.z) return p.yz;
    if (d.y >= d.z)                return p.xz;
    return p.xy;
}

void main() {
    float t  = GameTime * 0.001;
    vec2  uv = faceUV(blockLocalPos);

    // Two noise layers for the energy-field pattern
    float n1 = fbm(uv * 3.5 + vec2( t * 1.1,  t * 0.6));
    float n2 = fbm(uv * 7.0 + vec2(-t * 0.8,  t * 1.3) + n1 * 0.5);
    float field = n1 * 0.55 + n2 * 0.45;

    // Base electromagnetic color (deep blue → cyan → white at highlights)
    float highlight = smoothstep(0.55, 1.0, field);
    vec3 emColor = mix(vec3(0.05, 0.45, 1.00), vec3(0.20, 0.90, 1.00), n2);
    emColor      = mix(emColor, vec3(1.0), highlight * 0.8);

    // Apply per-pass tint (white = neutral, cyan/magenta for ghost passes)
    // Default TintColor is (1,1,1) if not set
    vec3 tint = (dot(TintColor, TintColor) < 0.01) ? vec3(1.0) : TintColor;
    emColor = mix(emColor, tint, 0.55);

    // Edge glow — brightest at face borders
    float edgeDist = min(min(blockLocalPos.x, 1.0 - blockLocalPos.x),
                    min(min(blockLocalPos.y, 1.0 - blockLocalPos.y),
                        min(blockLocalPos.z, 1.0 - blockLocalPos.z)));
    float edgeGlow = smoothstep(0.12, 0.0, edgeDist);

    // Pulse
    float pulse = 0.78 + 0.22 * sin(GameTime * 0.003 + n1 * 6.28318);

    // Alpha: always-on base + speed-driven boost
    float alpha  = (0.25 + field * 0.30 + edgeGlow * 0.45) * pulse;
    alpha       += Intensity * (field * 0.40 + edgeGlow * 0.30);

    fragColor = vec4(emColor * alpha, alpha);
}
