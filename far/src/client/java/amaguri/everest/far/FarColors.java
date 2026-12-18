package amaguri.everest.far;

/** 遠景の色（分類の色・太陽の陰影・空気遠近）。Minecraft に依存しない。preview と同じ式。 */
public final class FarColors {
	private FarColors() {}

	/** 分類ごとの基本色（マイクラのブロックの平均色に寄せる）。0 岩 1 雪 2 氷河氷 3 モレーン 4 イエローバンド。 */
	static final int[] BASE = {
			0x67676B, // 岩: 石・安山岩・凝灰岩の平均より少し暗い灰
			0xE9F1F8, // 雪: 雪ブロック（白っぽい青白）
			0xA9C8EE, // 氷河氷: 氷塊の淡い水色
			0x847C72, // モレーン: 砂利・丸石の灰茶
			0xBE9F5E, // イエローバンド: 黄色のテラコッタと砂岩の間の黄土
	};
	/** 空気遠近で混ぜる空の色（#78a7ff 寄りの薄い青）。 */
	public static final int HAZE = 0xA8C6FF;

	/** 太陽の方向（X=東, Y=上, Z=南）。南西の高い位置。BC から見た山の西面・南面が明るくなる。 */
	static final float SUN_X = -0.42f, SUN_Y = 0.78f, SUN_Z = 0.46f;
	static final float AMBIENT = 0.50f;
	/** イエローバンド（岩のうちこの標高帯、export_mod.py と同じ）。 */
	static final int YB_MIN = 7400, YB_MAX = 7600;

	static int effectiveClass(int cls, int elev) {
		if (cls == 0 && elev >= YB_MIN && elev <= YB_MAX) return 4;
		return cls >= 0 && cls < BASE.length ? cls : 0;
	}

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

	/** 分類と陰影を焼き込んだ RGB。h は座標ハッシュ（ブロックっぽいわずかなムラ）。 */
	static int baked(int cls, float shade, int h) {
		int c = BASE[cls];
		float jitter = 1f + ((h & 0xff) / 255f - 0.5f) * 0.06f;
		float k = shade * jitter;
		return rgb(((c >> 16) & 0xff) * k, ((c >> 8) & 0xff) * k, (c & 0xff) * k);
	}

	/** 空気遠近の混ぜ具合。d はカメラからの距離、r は描画距離の境目。遠いほど淡く、境目はバニラの霧になじませる。 */
	static float haze(float d, float r) {
		float t = Math.min(0.72f, 1f - (float) Math.exp(-d / 30000f));
		float edge = 1f - (d - r) / (2f * r + 96f);
		if (edge > 0f) t = Math.max(t, 0.55f * Math.min(1f, edge));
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
