#version 300 es
precision highp float;
uniform sampler2D uTex;
uniform vec2 uSrcTexel;
uniform vec2 uFootprint;
in vec2 vTex;
layout(location = 0) out vec4 oColor;

void main() {
    vec2 stepUv = uFootprint * uSrcTexel * 0.25;
    vec3 acc = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        for (int i = 0; i < 4; i++) {
            vec2 o = (vec2(float(i) + 0.5, float(j) + 0.5) - vec2(2.0)) * stepUv;
            acc += texture(uTex, vTex + o).rgb;
        }
    }
    float y = dot(acc * (1.0 / 16.0), vec3(0.2126, 0.7152, 0.0722));
    oColor = vec4(y, y, y, 1.0);
}
