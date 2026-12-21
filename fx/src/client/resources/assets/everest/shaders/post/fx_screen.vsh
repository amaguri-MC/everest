#version 330

// 画面いっぱいの三角形（頂点バッファに頼らず gl_VertexID から作る）。
// 本体が 3 頂点で描いても、四角形（0,1,2 / 2,3,0）で描いても画面全体を覆う。
out vec2 texCoord;

void main() {
    vec2 uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    texCoord = uv;
}
