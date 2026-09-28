#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
uniform samplerExternalOES uTex;
in vec2 vTex;
layout(location = 0) out vec4 oColor;

void main() {
    oColor = texture(uTex, vTex);
}
