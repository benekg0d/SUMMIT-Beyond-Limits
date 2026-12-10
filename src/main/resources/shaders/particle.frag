#version 330 core

in vec4 vColor;

uniform float uSoft;       // 1 = miekki okragly punkt, 0 = linia (smuga)

out vec4 FragColor;

void main() {
    float a = 1.0;
    if (uSoft > 0.5) {
        vec2 c = gl_PointCoord * 2.0 - 1.0;
        float d = dot(c, c);
        if (d > 1.0) discard;
        a = 1.0 - d;
        a *= a;
    }
    FragColor = vec4(vColor.rgb, vColor.a * a);
}
