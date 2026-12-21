package amaguri.everest.fx;

/**
 * 画面加工（post effect）に渡す値の計算と、パラメータ用テクスチャ（16×1）への詰め方。Minecraft に依存しない。
 *
 * <p>post effect の uniform は JSON に書いた固定値しか渡せないので、毎フレーム変わる値（太陽の画面位置・吹雪・昼夜・
 * 奥行きの上限など）は 16×1 の小さなテクスチャに入れてシェーダーで texelFetch で読む。
 * 1 画素に 1 つの値: 0〜1 を 16bit にして R=上位 8bit, G=下位 8bit（B は 0、A は 255）。
 */
public final class FxParams {
	private FxParams() {}

	/** テクスチャの幅（画素数）。シェーダーの番号と合わせる。 */
	public static final int WIDTH = 16;

	// 画素の番号（fsh の P_* と同じ）
	public static final int P_MASTER = 0;   // 効きの強さ 0〜1（0 なら素通し）
	public static final int P_SUN_U = 1;    // 太陽の画面位置 u（-1〜2 を 0〜1 に）
	public static final int P_SUN_V = 2;    // 太陽の画面位置 v（同上）
	public static final int P_RAYS = 3;     // ゴッドレイの強さ 0〜1
	public static final int P_BLIZZARD = 4; // 吹雪の強さ 0〜1
	public static final int P_DAY = 5;      // 昼の明るさ 0.2〜1（far/ と同じ式）
	public static final int P_DEPTH_FAR = 6; // 投影の奥行き上限（ブロック）/ 65535
	public static final int P_INNER_R = 7;  // 近景の描画距離の境目（ブロック）/ 65535（far/ の innerR と同じ）
	public static final int P_M00 = 8;      // 投影行列 m00 / 8
	public static final int P_M11 = 9;      // 投影行列 m11 / 8
	public static final int P_SUN_LOW = 10; // 太陽の低さ 0（真上）〜1（地平線）: 光の色を暖かくする

	/** 0〜1 の値を 16bit の ARGB 画素（R=上位, G=下位, B=0, A=255）にする。範囲外は丸める。 */
	public static int encode(float v) {
		if (!(v >= 0f)) v = 0f; // NaN も 0
		if (v > 1f) v = 1f;
		int q = Math.round(v * 65535f);
		return 0xFF000000 | ((q >> 8) & 0xFF) << 16 | (q & 0xFF) << 8;
	}

	/** {@link #encode} の逆（テスト用）。 */
	public static float decode(int argb) {
		int hi = (argb >> 16) & 0xFF, lo = (argb >> 8) & 0xFF;
		return (hi * 256 + lo) / 65535f;
	}

	/** 画面位置（NDC の -1〜1 を u=0〜1 にしたもの、範囲 -1〜2）を 0〜1 に詰める。 */
	public static float packScreen(float u) {
		return (u + 1f) / 3f;
	}

	/** 昼の明るさ（far/ の FarTerrain と同じ式）。skyDarken: 0=昼〜11=夜。 */
	public static float day(int skyDarken) {
		return 1f - 0.8f * Math.min(11, Math.max(0, skyDarken)) / 11f;
	}

	/**
	 * 空の描画に使われた太陽の角度（SkyRenderState.sunAngle）を「度」にそろえる。
	 * 26.2 でこの値が度かラジアンかは javap では分からないので、時計（0=日の出, 6000=正午）から期待される角度に近い方を選ぶ。
	 *
	 * @param raw   SkyRenderState.sunAngle
	 * @param clock Level.getDefaultClockTime()（tick）
	 */
	public static float sunAngleDegrees(float raw, long clock) {
		float asDeg = raw;
		float asRad = (float) Math.toDegrees(raw);
		if (Math.abs(raw) > 6.3f) return asDeg; // 2π より大きいならラジアンではない
		float expected = (float) (Math.floorMod(clock, 24000L) / 24000.0 * 360.0 - 90.0);
		return angleDiff(asDeg, expected) <= angleDiff(asRad, expected) ? asDeg : asRad;
	}

	/** 2 つの角度（度）の差の絶対値（0〜180）。 */
	static float angleDiff(float a, float b) {
		float d = (float) Math.floorMod((long) Math.round((a - b) * 1000.0), 360_000L) / 1000f;
		return d > 180f ? 360f - d : d;
	}

	/**
	 * 太陽の向き（ワールド、X=東 Y=上 Z=南）。バニラの空: Y 軸 -90° 回してから X 軸に角度 a 回した (0,1,0)
	 * = (-sin a, cos a, 0)。a=0 で真上、-90° で東の地平線、+90° で西の地平線。
	 */
	public static float[] sunDirection(float angleDeg) {
		double a = Math.toRadians(angleDeg);
		return new float[] {(float) -Math.sin(a), (float) Math.cos(a), 0f};
	}

	/** 太陽の低さ 0（真上）〜1（地平線より下）。 */
	public static float sunLow(float dirY) {
		return clamp01(1f - dirY);
	}

	/**
	 * ゴッドレイの強さ。太陽が地平線より上・画面の中（端で弱める）・吹雪でない・昼のとき。
	 *
	 * @param clipW 投影後の w（0 以下は後ろ）
	 * @param ndcX  画面上の x（-1〜1 が画面内）
	 * @param ndcY  画面上の y
	 */
	public static float rays(float dirY, float clipW, float ndcX, float ndcY, float blizzard, float day) {
		if (clipW <= 0f) return 0f;
		float up = smoothstep(-0.02f, 0.10f, dirY);
		float edge = Math.max(Math.abs(ndcX), Math.abs(ndcY));
		float onScreen = 1f - smoothstep(0.95f, 1.35f, edge);
		float noStorm = 1f - smoothstep(0.05f, 0.5f, blizzard);
		float light = smoothstep(0.4f, 0.9f, day);
		return clamp01(up * onScreen * noStorm * light);
	}

	static float smoothstep(float e0, float e1, float x) {
		float t = clamp01((x - e0) / (e1 - e0));
		return t * t * (3f - 2f * t);
	}

	static float clamp01(float v) {
		return v < 0f ? 0f : (v > 1f ? 1f : v);
	}
}
