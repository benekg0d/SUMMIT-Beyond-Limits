#version 330 core

in vec3 vColor;
in float vDist;
in float vHeight;
in vec3 vWorld;
in float vMat;

uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uIceDetail;  // mnoznik zasiegu wzoru lodu; 0 = wylaczony
uniform vec3 uTint;       // jasnosc/barwa swiatla zaleznie od pogody

out vec4 FragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i), b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0)), d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm3(vec2 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 3; i++) { s += a * vnoise(p); p *= 2.03; a *= 0.5; }
    return s;
}

void main() {
    vec3 col = vColor;

    // proceduralna "tekstura" sniegu i lodu - tylko z bliska (z daleka zaniknie, zeby nie migotala)
    float detail = uIceDetail > 0.01 ? 1.0 - smoothstep(55.0 * uIceDetail, 150.0 * uIceDetail, vDist) : 0.0;
    if (detail > 0.001) {
        if (vMat > 1.5) {
            // lod: zmienna glebia bledkitu, zylki pekniec, drobne blyski
            vec2 q = vWorld.xz * 0.55 + vec2(vWorld.y * 0.21, -vWorld.y * 0.13);
            float n = fbm3(q);
            col *= mix(vec3(0.94, 0.98, 1.03), vec3(0.74, 0.88, 1.06), smoothstep(0.35, 0.70, n));
            vec2 q2 = vec2(q.x * 0.55 + q.y * 1.7, q.y * 0.55 - q.x * 0.35) * 1.6;
            float veins = 1.0 - smoothstep(0.0, 0.04, abs(fbm3(q2) - 0.5));
            col = mix(col, col * vec3(0.60, 0.78, 1.0), veins * 0.55 * detail);
            float glint = step(0.985, vnoise(vWorld.xz * 7.0 + vWorld.y * 3.0));
            col += vec3(0.16, 0.18, 0.2) * glint * detail;
        } else if (vMat > 0.5) {
            // snieg: delikatne zroznicowanie jasnosci i pojedyncze iskierki
            float n = vnoise(vWorld.xz * 1.3 + vWorld.y * 0.4);
            col *= 1.0 + (n - 0.5) * 0.07 * detail;
            float spark = step(0.992, vnoise(vWorld.xz * 9.0 + vWorld.y * 4.0));
            col += vec3(0.08) * spark * detail;
        }
    }

    // mgla gestsza nisko (doliny), rzadsza wysoko - szczyty widac z daleka
    float fog = smoothstep(uFogStart, uFogEnd, vDist);
    float lowHaze = clamp(1.0 - vHeight / 160.0, 0.0, 1.0);
    fog = clamp(fog * (0.85 + 0.15 * lowHaze), 0.0, 1.0);
    FragColor = vec4(mix(col * uTint, uFogColor, fog), 1.0);
}
