#version 330

// 光の筋: 太陽の画面位置へ向けた放射状のぼかし（縮小バッファ）。太陽が山の陰・画面外なら弱まる。
uniform sampler2D InSampler;
uniform sampler2D ParamsSampler;

in vec2 texCoord;
out vec4 fragColor;

const int SAMPLES = 32;

float param(int i) {
    vec4 t = texelFetch(ParamsSampler, ivec2(i, 0), 0);
    return (floor(t.r * 255.0 + 0.5) * 256.0 + floor(t.g * 255.0 + 0.5)) / 65535.0;
}

void main() {
    float strength = param(3);
    if (strength < 0.001) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 sun = vec2(param(1), param(2)) * 3.0 - 1.0;
    // 太陽そのものが見えているか（太陽の位置のまわり 5 点の明るさ）
    vec2 sc = clamp(sun, vec2(0.0), vec2(1.0));
    vec3 s = texture(InSampler, sc).rgb
           + texture(InSampler, sc + vec2( 0.012, 0.0)).rgb
           + texture(InSampler, sc + vec2(-0.012, 0.0)).rgb
           + texture(InSampler, sc + vec2(0.0,  0.02)).rgb
           + texture(InSampler, sc + vec2(0.0, -0.02)).rgb;
    float vis = smoothstep(0.03, 0.35, dot(s * 0.2, vec3(0.2126, 0.7152, 0.0722)));
    if (vis < 0.001) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 delta = (sun - texCoord) * (0.9 / float(SAMPLES));
    vec2 uv = texCoord;
    float w = 1.0;
    vec3 acc = vec3(0.0);
    for (int i = 0; i < SAMPLES; i++) {
        acc += texture(InSampler, uv).rgb * w;
        w *= 0.955;
        uv += delta;
    }
    fragColor = vec4(acc * (1.0 / float(SAMPLES)) * 2.2 * strength * vis, 1.0);
}
