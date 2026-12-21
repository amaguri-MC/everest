#version 330

// 光の筋の元: 空（奥行きが一番奥）の明るい所だけ。太陽の近くほど強く。山や雲より手前の物はここで遮られる。
uniform sampler2D InSampler;
uniform sampler2D MainDepthSampler;
uniform sampler2D ParamsSampler;

in vec2 texCoord;
out vec4 fragColor;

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
    float aspect = param(9) / max(param(8), 1e-4);
    // 遠景（far/）は奥行きの上限の 0.92 倍までに縮めて描くので、空（クリア値 1.0）と区別できる
    float depth = texture(MainDepthSampler, texCoord).r;
    float sky = step(0.9999995, depth);
    vec3 c = texture(InSampler, texCoord).rgb;
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float bright = smoothstep(0.55, 1.0, lum);
    float dist = length((texCoord - sun) * vec2(aspect, 1.0));
    float near = 0.25 + 0.75 * exp(-dist * 4.0);
    fragColor = vec4(c * sky * bright * near, 1.0);
}
