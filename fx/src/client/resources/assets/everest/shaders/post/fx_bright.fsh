#version 330

// ブルームの元: 明るい所（雪・太陽・空）だけを縮小バッファへ取り出す。
uniform sampler2D InSampler;
uniform sampler2D ParamsSampler;

in vec2 texCoord;
out vec4 fragColor;

float param(int i) {
    vec4 t = texelFetch(ParamsSampler, ivec2(i, 0), 0);
    return (floor(t.r * 255.0 + 0.5) * 256.0 + floor(t.g * 255.0 + 0.5)) / 65535.0;
}

void main() {
    float master = param(0);
    float day = param(5);
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    // 4 回の双一次サンプルで 4x4 画素の平均（縮小のちらつきを抑える）
    vec3 c = texture(InSampler, texCoord + px * vec2(-1.0, -1.0)).rgb
           + texture(InSampler, texCoord + px * vec2( 1.0, -1.0)).rgb
           + texture(InSampler, texCoord + px * vec2(-1.0,  1.0)).rgb
           + texture(InSampler, texCoord + px * vec2( 1.0,  1.0)).rgb;
    c *= 0.25;
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    // しきい値を超えた分だけ（雪の面が一様に白飛びしないように）
    float k = max(lum - 0.80, 0.0) / max(lum, 1e-3);
    fragColor = vec4(c * k * master * mix(0.35, 1.0, day), 1.0);
}
