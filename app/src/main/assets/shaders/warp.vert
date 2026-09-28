#version 300 es
layout(location = 0) in vec2 aPos;
uniform vec4 uCrop;
out vec2 vTex;

void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vTex = mix(uCrop.xy, uCrop.zw, aPos * 0.5 + 0.5);
}
