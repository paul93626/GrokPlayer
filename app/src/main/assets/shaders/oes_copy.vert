#version 300 es
layout(location = 0) in vec2 aPos;
uniform mat4 uTexMatrix;
uniform int uRotation;
out vec2 vTex;

// Inverse of the clockwise display rotation, then the SurfaceTexture matrix.
vec2 undoDisplayRotation(vec2 uv, int rotation) {
    if (rotation == 90) {
        return vec2(1.0 - uv.y, uv.x);
    }
    if (rotation == 180) {
        return vec2(1.0 - uv.x, 1.0 - uv.y);
    }
    if (rotation == 270) {
        return vec2(uv.y, 1.0 - uv.x);
    }
    return uv;
}

void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vec2 uv = undoDisplayRotation(aPos * 0.5 + 0.5, uRotation);
    vTex = (uTexMatrix * vec4(uv, 0.0, 1.0)).xy;
}
