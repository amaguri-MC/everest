package amaguri.greatwall.far;

/** 遠景の色（分類の色・太陽の陰影・空気遠近）。Minecraft に依存しない。preview と同じ式。 */
public final class FarColors {
	private FarColors() {}

	/** 種類ごとの基本色（地形の表面ブロックの平均色に寄せる）。0 草 1 岩 2 黄土 3 砂 4 水底 5 枯れ草 6 水面。 */
	static final int[] BASE = {
			0x5F7A40, // 草: くすんだ緑
			0x7C7B76, // 岩: 石・安山岩・凝灰岩の灰
			0xA18463, // 黄土: 締まった土・砂岩・荒い土の平均
			0xCBB88A, // 砂
			0xA39A80, // 水底（干上がった所）
			0x938650, // 枯れ草
			0x3F6E9E, // 水面
	};
	/** 空気遠近で混ぜる空の色（霧の色 #c0d8ff 寄りの薄い青）。 */
	public static final int HAZE = 0xB0C8FA;

	/** 太陽の方向（X=東, Y=上, Z=南）。南西の高い位置。 */
	static final float SUN_X = -0.42f, SUN_Y = 0.78f, SUN_Z = 0.46f;
	static final float AMBIENT = 0.50f;

	/** 法線 (nx,ny,nz)（正規化済み）での陰影。平地が約 1.0。 */
	static float shade(float nx, float ny, float nz) {
		float len = (float) Math.sqrt(SUN_X * SUN_X + SUN_Y * SUN_Y + SUN_Z * SUN_Z);
		float d = (nx * SUN_X + ny * SUN_Y + nz * SUN_Z) / len;
		float flat = SUN_Y / len;
		float s = AMBIENT + (1f - AMBIENT) * Math.max(0f, d);
		float sFlat = AMBIENT + (1f - AMBIENT) * flat;
		// 真上を向いた面がちょうど 1.0 になるように。急な日向は少し明るく。
		return s / sFlat;
	}

	/** 色に陰影を焼き込んだ RGB。h は座標ハッシュ（ブロックっぽいわずかなムラ）。 */
	static int baked(int c, float shade, int h) {
		float jitter = 1f + ((h & 0xff) / 255f - 0.5f) * 0.06f;
		float k = shade * jitter;
		return rgb(((c >> 16) & 0xff) * k, ((c >> 8) & 0xff) * k, (c & 0xff) * k);
	}

	/** 空気遠近の混ぜ具合。d はカメラからの距離、r は描画距離の境目。遠いほど淡く、境目は近くの地形とほぼ同じ濃さ。 */
	static float haze(float d, float r) {
		float t = Math.min(0.80f, 1f - (float) Math.exp(-d / 16000f));
		float edge = 1f - (d - r) / (2f * r + 96f);
		if (edge > 0f) t = Math.max(t, 0.06f * Math.min(1f, edge));
		return t;
	}

	/** 色 c を空の色へ t だけ混ぜ、明るさ day を掛けた ARGB（不透明）。 */
	static int finalArgb(int c, float t, float day) {
		float r = ((c >> 16) & 0xff), g = ((c >> 8) & 0xff), b = (c & 0xff);
		float hr = (HAZE >> 16) & 0xff, hg = (HAZE >> 8) & 0xff, hb = HAZE & 0xff;
		r = (r + (hr - r) * t) * day;
		g = (g + (hg - g) * t) * day;
		b = (b + (hb - b) * t) * day;
		return 0xFF000000 | rgb(r, g, b);
	}

	static int rgb(float r, float g, float b) {
		int ir = Math.max(0, Math.min(255, Math.round(r)));
		int ig = Math.max(0, Math.min(255, Math.round(g)));
		int ib = Math.max(0, Math.min(255, Math.round(b)));
		return (ir << 16) | (ig << 8) | ib;
	}

	static int hash(int x, int z) {
		int h = x * 0x27d4eb2d ^ z * 0x9e3779b1;
		h ^= h >>> 15;
		h *= 0x85ebca6b;
		h ^= h >>> 13;
		return h & 0x7fffffff;
	}
}
