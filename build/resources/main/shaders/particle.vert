#version 330 core

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec4 aColor;
layout(location = 2) in float aSize;     // sredalica w jednostkach swiata

uniform mat4 uProjection;
uniform mat4 uView;
uniform float uProjScale;                // wysokosc ekranu w px * m11 / 2
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;

out vec4 vColor;

void main() {
    vec4 vp = uView * vec4(aPos, 1.0);
    gl_Position = uProjection * vp;
    float dist = length(vp.xyz);
    gl_PointSize = clamp(aSize * uProjScale / max(dist, 0.5), 1.0, 96.0);
    float fog = smoothstep(uFogStart, uFogEnd, dist);
    vColor = vec4(mix(aColor.rgb, uFogColor, fog * 0.6), aColor.a * (1.0 - fog));
}
