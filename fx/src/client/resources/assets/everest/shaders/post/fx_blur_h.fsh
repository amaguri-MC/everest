#version 330

// ブルームのぼかし（横）。9 タップのガウスを双一次の 5 回で。
uniform sampler2D InSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 dir = vec2(1.0, 0.0) * 1.6 / vec2(textureSize(InSampler, 0));
    vec3 c = texture(InSampler, texCoord).rgb * 0.2270270;
    c += texture(InSampler, texCoord + dir * 1.3846154).rgb * 0.3162162;
    c += texture(InSampler, texCoord - dir * 1.3846154).rgb * 0.3162162;
    c += texture(InSampler, texCoord + dir * 3.2307692).rgb * 0.0702703;
    c += texture(InSampler, texCoord - dir * 3.2307692).rgb * 0.0702703;
    fragColor = vec4(c, 1.0);
}
