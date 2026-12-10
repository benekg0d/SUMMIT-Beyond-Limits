#version 330 core

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in vec4 aAnim;   // x = waga, y = rodzaj animacji, z = faza, w = parametr (amplituda/dlugosc)
layout(location = 3) in float aMat;   // 0 = obiekt, 1 = snieg, 2 = lod

uniform mat4 uProjection;
uniform mat4 uView;
uniform vec3 uEye;     // pozycja kamery - do mgly
uniform float uWindAnim;   // 1 = animacja wiatru wlaczona (opcje jakosci)
uniform vec4 uWind;    // xy = kierunek, DOKAD wieje (znormalizowany, x/z), z = sila 0..1.3, w = czas [s]

out vec3 vColor;
out float vDist;
out float vHeight;
out vec3 vWorld;
out float vMat;

void main() {
    vec3 p = aPos;
    float w = aAnim.x;
    float kind = aAnim.y;
    float ph = aAnim.z;
    float ex = aAnim.w;

    if (kind > 0.5 && uWindAnim > 0.5) {
        vec2 wd = uWind.xy;
        float ws = uWind.z;
        float t = uWind.w;
        vec2 side = vec2(-wd.y, wd.x);
        // podmuchy "wedruja" z wiatrem przez swiat
        float gust = 0.65 + 0.35 * sin(t * 1.3 + ph * 2.0 + dot(aPos.xz, wd) * 0.15);
        float s = ws * gust;

        if (kind < 1.5) {
            // chorągiewka zwisajaca z liny: dolna krawedz odlatuje z wiatrem i trzepocze
            float flutter = sin(t * (6.0 + 10.0 * ws) + ph + w * 5.0 + aPos.x * 0.7);
            p.xz += wd * (w * ex * (0.12 + 0.85 * s)) + side * (flutter * w * ex * 0.12 * (0.3 + s));
            p.y += w * ex * 0.30 * s + flutter * w * ex * 0.05 * s;
        } else if (kind < 2.5) {
            // choragiew na maszcie (zbudowana wzdluz +X): obraca sie w strone wiatru, w ciszy zwisa
            float len = ex * w;
            vec2 pivot = vec2(aPos.x - len, aPos.z);
            float droop = (1.0 - min(s, 1.0)) * 0.95;
            float flutter = sin(t * (7.0 + 9.0 * ws) + ph - w * 7.0) * w * ex * 0.10 * (0.25 + s);
            p.xz = pivot + wd * (len * cos(droop)) + side * flutter;
            p.y = aPos.y - len * sin(droop) + flutter * 0.5;
        } else if (kind < 3.5) {
            // lina / most: ugina sie z wiatrem, faluje
            float sway = 0.5 + 0.5 * sin(t * 1.7 + ph + aPos.x * 0.3 + aPos.z * 0.3);
            p.xz += wd * (w * ex * s * (0.5 + 0.5 * sway));
            p.y += sin(t * 2.3 + ph + dot(aPos.xz, vec2(0.4, 0.3))) * w * 0.06 * (0.3 + s);
        } else {
            // drzewo: koronie wygina wiatr, gwaltowniej w podmuchach
            p.xz += wd * (w * ex * s * (0.6 + 0.4 * sin(t * 1.4 + ph)));
            p.xz += side * (sin(t * 2.1 + ph * 1.3) * w * ex * 0.15 * s);
        }
    }

    gl_Position = uProjection * uView * vec4(p, 1.0);
    vColor = aColor;
    vDist = distance(p, uEye);
    vHeight = p.y;
    vWorld = p;
    vMat = aMat;
}
