#version 300 es
precision highp float;
precision highp int;

uniform sampler2D uTex0;
uniform sampler2D uTex1;
uniform sampler2D uMv;
uniform float uT;
uniform int uPath;
uniform float uMeScale;

in vec2 vTex;
layout(location = 0) out vec4 oColor;

vec3 sampleFrame(sampler2D tex, vec2 pixel, vec2 size) {
    vec2 p = clamp(pixel, vec2(0.0), size - vec2(1.0));
    return texture(tex, (p + vec2(0.5)) / size).rgb;
}

float lumaOf(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec2 size = vec2(textureSize(uTex0, 0));
    // Texel-center mapping: at 1:1 every output pixel hits a source texel exactly
    // (the old `vTex * (size - 1)` drifted up to half a texel and blurred the edges).
    vec2 p = vTex * size - vec2(0.5);
    if (uPath == 0) {
        oColor = vec4(sampleFrame(uTex0, p, size), 1.0);
        return;
    }
    vec2 mv = vec2(0.0);
    if (uPath == 2 && uMeScale > 0.0) {
        ivec2 mvSize = textureSize(uMv, 0);
        if (mvSize.x > 0 && mvSize.y > 0) {
            ivec2 block = ivec2(p * uMeScale) / 8;
            block = clamp(block, ivec2(0), mvSize - ivec2(1));
            vec4 enc = texelFetch(uMv, block, 0);
            float dx = float(int(floor(enc.r * 255.0 + 0.5)) - 128);
            float dy = float(int(floor(enc.g * 255.0 + 0.5)) - 128);
            mv = vec2(dx, dy) / uMeScale;
        }
    }
    float t = clamp(uT, 0.0, 1.0);
    vec3 s0 = sampleFrame(uTex0, p - t * mv, size);
    vec3 s1 = sampleFrame(uTex1, p + (1.0 - t) * mv, size);
    if (uPath == 2 && abs(lumaOf(s0) - lumaOf(s1)) > (48.0 / 255.0)) {
        oColor = vec4(t < 0.5 ? s0 : s1, 1.0);
    } else {
        oColor = vec4(mix(s0, s1, t), 1.0);
    }
}
