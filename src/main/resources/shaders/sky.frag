#version 330 core

in vec2 vNdc;

uniform vec3 uRight;
uniform vec3 uUp;
uniform vec3 uForward;
uniform float uTanHalf;
uniform float uAspect;

uniform vec3 uHorizon;
uniform vec3 uZenith;
uniform vec3 uSunDir;
uniform float uSunStrength;
uniform float uCloud;      // 0..1 pokrycie chmur
uniform float uTime;
uniform vec2 uWind;        // przesuniecie chmur

out vec4 FragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i), b = hash(i + vec2(1, 0)), c = hash(i + vec2(0, 1)), d = hash(i + vec2(1, 1));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) { s += a * vnoise(p); p *= 2.03; a *= 0.5; }
    return s;
}

void main() {
    vec3 dir = normalize(uForward + uRight * (vNdc.x * uTanHalf * uAspect) + uUp * (vNdc.y * uTanHalf));

    float t = clamp(dir.y, 0.0, 1.0);
    vec3 col = mix(uHorizon, uZenith, pow(t, 0.5));
    if (dir.y < 0.0) col = uHorizon;

    // slonce
    float sd = max(dot(dir, normalize(uSunDir)), 0.0);
    float sun = pow(sd, 900.0) * 6.0 + pow(sd, 40.0) * 0.35 + pow(sd, 6.0) * 0.12;
    col += vec3(1.0, 0.93, 0.78) * sun * uSunStrength;

    // chmury - warstwa rzutowana na plaszczyzne
    if (dir.y > 0.01 && uCloud > 0.02) {
        vec2 uv = dir.xz / (dir.y + 0.18) * 0.9 + uWind;
        float n = fbm(uv * 1.3 + vec2(uTime * 0.004, 0.0));
        float thresh = 1.0 - uCloud * 0.85;
        float d = smoothstep(thresh - 0.05, thresh + 0.28, n);
        d *= smoothstep(0.0, 0.18, dir.y);
        vec3 bright = mix(vec3(1.0), vec3(0.62, 0.65, 0.70), uCloud);
        vec3 shade = bright * (0.78 + 0.22 * vnoise(uv * 4.0));
        col = mix(col, shade, clamp(d * (0.55 + 0.45 * uCloud), 0.0, 1.0));
    }

    FragColor = vec4(col, 1.0);
}
