#version 330

// 仕上げ: 空気遠近 → 色の調整 → ブルーム → 光の筋 → 画面の端を暗く。どれも控えめ。
uniform sampler2D InSampler;
uniform sampler2D MainDepthSampler;
uniform sampler2D BloomSampler;
uniform sampler2D RaysSampler;
uniform sampler2D ParamsSampler;

in vec2 texCoord;
out vec4 fragColor;

// far/ の FarColors.HAZE（#A8C6FF）と同じ空の色
const vec3 HAZE = vec3(168.0, 198.0, 255.0) / 255.0;
// 吹雪の白
const vec3 STORM = vec3(0.80, 0.84, 0.90);
const float NEAR = 0.05;

float param(int i) {
    vec4 t = texelFetch(ParamsSampler, ivec2(i, 0), 0);
    return (floor(t.r * 255.0 + 0.5) * 256.0 + floor(t.g * 255.0 + 0.5)) / 65535.0;
}

void main() {
    vec4 src = texture(InSampler, texCoord);
    float master = param(0);
    if (master < 0.001) {
        fragColor = src;
        return;
    }
    float rays = param(3);
    float storm = param(4);
    float day = param(5);
    float farZ = max(param(6) * 65535.0, 64.0);
    float innerR = max(param(7) * 65535.0, 16.0);
    float m00 = max(param(8) * 8.0, 1e-3);
    float m11 = max(param(9) * 8.0, 1e-3);
    float sunLow = param(10);

    vec3 col = src.rgb;
    float depth = texture(MainDepthSampler, texCoord).r;
    bool sky = depth >= 0.9999995;

    // ---- 空気遠近 ----
    vec3 haze = HAZE * day;
    if (!sky) {
        float zn = depth * 2.0 - 1.0;
        float ze = 2.0 * NEAR * farZ / (farZ + NEAR - zn * (farZ - NEAR));
        vec2 ndc = texCoord * 2.0 - 1.0;
        float dist = ze * length(vec3(ndc.x / m00, ndc.y / m11, 1.0));
        float t = 0.0;
        if (dist <= innerR * 1.02) {
            // 近景: 境目へ向けて空の色へ（バニラの霧と合わせて far/ の遠景の手前側 0.55 程度になじむ）。遠いほど淡い式は far/ と同じ
            float edge = smoothstep(0.30 * innerR, innerR, dist);
            t = max(min(0.72, 1.0 - exp(-dist / 30000.0)), 0.42 * edge * edge);
        }
        // 遠景（far/）は空気遠近を頂点色に焼き込み済みなので足さない
        // 吹雪: 近くから白くかすむ（遠景も隠す）
        float st = 1.0 - exp(-dist / 70.0);
        col = mix(col, haze, t * (1.0 - storm));
        col = mix(col, STORM * mix(0.35, 1.0, day), clamp(st * storm, 0.0, 0.97));
    } else {
        col = mix(col, STORM * mix(0.35, 1.0, day), 0.85 * storm);
    }

    // ---- 色の調整 ----
    float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
    if (sky) {
        // 空は深い青へ（太陽のまわりの明るい所は残す）
        float deep = 0.55 * (1.0 - smoothstep(0.80, 1.0, lum)) * (1.0 - storm);
        col = mix(col, col * vec3(0.80, 0.90, 1.06), deep);
    } else {
        // 暗部は少し青く、日なたは少し暖かく
        vec3 cool = vec3(0.95, 0.98, 1.05);
        vec3 warm = vec3(1.04, 1.01, 0.95);
        float hi = smoothstep(0.80, 1.0, lum); // 雪の明るい面は色を動かさない（白飛び・黄ばみ防止）
        col *= mix(mix(cool, warm, smoothstep(0.20, 0.70, lum)), vec3(1.0), hi);
    }
    // ゆるい S 字のトーンカーブ（少しだけコントラスト）と、わずかに彩度
    // ハイライト（雪の面）は曲げない
    vec3 s = clamp(col, 0.0, 1.0);
    vec3 hl = smoothstep(vec3(0.75), vec3(1.0), s);
    col = mix(col, s * s * (3.0 - 2.0 * s), 0.12 * (1.0 - hl));
    float l2 = dot(col, vec3(0.2126, 0.7152, 0.0722));
    col = mix(vec3(l2), col, 1.06);

    // ---- ブルーム（弱め）。スクリーン合成で白飛びさせない ----
    col = clamp(col, 0.0, 1.0);
    vec3 bloom = clamp(texture(BloomSampler, texCoord).rgb * 0.9 * (1.0 - 0.6 * storm), 0.0, 1.0);
    col = 1.0 - (1.0 - col) * (1.0 - bloom);

    // ---- 光の筋（低い太陽ほど暖かい色） ----
    if (rays > 0.001) {
        vec3 tint = mix(vec3(1.0, 0.95, 0.86), vec3(1.0, 0.80, 0.56), smoothstep(0.6, 1.0, sunLow));
        vec3 rr = clamp(texture(RaysSampler, texCoord).rgb * tint * 0.45, 0.0, 1.0);
        col = 1.0 - (1.0 - col) * (1.0 - rr);
    }

    // ---- 画面の端をわずかに暗く ----
    float r = length((texCoord - 0.5) * vec2(1.0, 0.85)) * 1.414;
    col *= 1.0 - 0.16 * smoothstep(0.45, 1.05, r);

    fragColor = vec4(mix(src.rgb, clamp(col, 0.0, 1.0), master), src.a);
}
