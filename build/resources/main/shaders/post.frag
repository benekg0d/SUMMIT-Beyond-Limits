#version 330 core

in vec2 vUv;

uniform sampler2D uScene;
uniform float uAspect;
uniform float uTime;

uniform float uVignette;    // 0..1  ciemne rogi (zmeczenie, niedotlenienie)
uniform float uAberration;  // aberracja chromatyczna
uniform float uDesat;       // 0..1  utrata kolorow
uniform float uFrost;       // 0..1  szron na krawedziach
uniform float uBlur;        // 0..1  rozmycie (zawroty glowy)
uniform float uFade;        // 0..1  zaciemnienie do czerni
uniform float uGrain;       // ziarno filmowe
uniform float uWhite;       // 0..1  bialy zamiec
uniform float uCold;        // 0..1  chlodna tonacja
uniform float uPulse;       // puls (oddech/serce) dla winiety

out vec4 FragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

float fbm(vec2 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) { s += a * vnoise(p); p *= 2.1; a *= 0.5; }
    return s;
}

void main() {
    vec2 uv = vUv;
    vec2 c = uv - 0.5;
    vec2 cc = vec2(c.x * uAspect, c.y);
    float d = length(cc);

    // szron zniekstalca obraz przy krawedziach
    float frostMask = smoothstep(0.30, 0.78, d) * uFrost;
    float fn = fbm(cc * 14.0);
    uv += (fn - 0.5) * 0.02 * frostMask;

    // rozmycie (proste, kolowe) - silniejsze na brzegach
    float blurAmt = uBlur * (0.35 + smoothstep(0.1, 0.7, d));
    vec3 col;
    if (blurAmt > 0.01) {
        float r = blurAmt * 0.006;
        col = texture(uScene, uv).rgb * 0.2;
        for (int i = 0; i < 8; i++) {
            float a = float(i) * 0.785398;
            col += texture(uScene, uv + vec2(cos(a) / uAspect, sin(a)) * r).rgb * 0.1;
        }
    } else if (uAberration > 0.0001) {
        vec2 off = c * uAberration;
        col = vec3(texture(uScene, uv - off).r, texture(uScene, uv).g, texture(uScene, uv + off).b);
    } else {
        col = texture(uScene, uv).rgb;
    }
    if (blurAmt > 0.01 && uAberration > 0.0001) {
        vec2 off = c * uAberration;
        col.r = mix(col.r, texture(uScene, uv - off).r, 0.6);
        col.b = mix(col.b, texture(uScene, uv + off).b, 0.6);
    }

    // lekka krzywa filmowa + nasycenie
    col = mix(col, col * col * (3.0 - 2.0 * col), 0.18);
    float lum = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(lum), col, 1.08 - uDesat * 1.08);

    // chlodna tonacja
    col = mix(col, col * vec3(0.86, 0.95, 1.12), uCold * 0.6);

    // zamiec - rozjasnienie/zbielenie
    col = mix(col, vec3(0.86, 0.9, 0.95), uWhite * 0.55);

    // szron
    float frostAmt = clamp(frostMask * (0.35 + fn * 1.6) * 1.5, 0.0, 0.92);
    col = mix(col, vec3(0.82, 0.92, 1.0), frostAmt);

    // winieta
    float vig = smoothstep(0.30 + 0.35 * (1.0 - uVignette), 0.95, d);
    vig = clamp(vig * (0.35 + uVignette * 1.0) + uPulse * smoothstep(0.35, 0.9, d) * 0.4, 0.0, 1.0);
    col *= 1.0 - vig * 0.85;

    // ziarno
    float g = hash(uv * vec2(1280.0, 720.0) + fract(uTime) * 91.7) - 0.5;
    col += g * uGrain;

    col *= 1.0 - uFade;
    FragColor = vec4(col, 1.0);
}
