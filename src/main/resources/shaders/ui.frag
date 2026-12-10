#version 330 core

in vec2 vUv;
in vec4 vColor;

uniform sampler2D uTex;

out vec4 FragColor;

void main() {
    FragColor = texture(uTex, vUv) * vColor;
}
