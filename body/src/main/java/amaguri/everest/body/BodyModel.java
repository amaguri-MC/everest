package amaguri.everest.body;

/**
 * 体温の数式だけを集めた部品（Minecraft に依存しない。javac 単体で自己テストできる）。
 * 体温は 0〜100。標高は「ブロック y + 6820」のメートル。
 */
public final class BodyModel {
	public static final double MAX = 100.0;
	public static final int Y_OFFSET = 6820;

	/** 満タンから 0 になるまでの分数（標高の帯ごと）。 */
	public static double minutesToEmpty(int elevation) {
		if (elevation < 6000) return 20.0;
		if (elevation < 7000) return 14.0;
		if (elevation < 8000) return 11.0;
		return 8.0;
	}

	/** 1 分あたりに減る体温。吹雪中は 2 倍。 */
	public static double lossPerMinute(int elevation, boolean blizzard) {
		double r = MAX / minutesToEmpty(elevation);
		return blizzard ? r * 2.0 : r;
	}

	/** テントの中で 1 分あたりに回復する体温。 */
	public static final double SHELTER_RECOVERY_PER_MINUTE = 20.0;

	/** 屋外のスープで戻る体温と体力。テントの中ではどちらも満タン。 */
	public static final double SOUP_GAIN = 30.0;
	public static final float SOUP_HEALTH_GAIN = 6.0F;
	public static final int WARM_TICKS = 60 * 20;
	public static final int COOK_TICKS = 5 * 20;
	public static final int COOK_TICKS_BLIZZARD_OUTDOORS = 10 * 20;
	public static final double BLIZZARD_MIN_ELEVATION = 6500.0;

	public static int cookTicks(boolean blizzard, boolean sheltered) {
		return blizzard && !sheltered ? COOK_TICKS_BLIZZARD_OUTDOORS : COOK_TICKS;
	}

	public static double clamp(double t) {
		if (Double.isNaN(t)) return MAX;
		if (t < 1e-9) return 0;
		return Math.min(t, MAX);
	}

	/** 体温の結果（新しい体温と、残りのぽかぽか tick）。 */
	public record Result(double temp, int warmTicks) {}

	/**
	 * ticks 分だけ時間を進める。
	 * sheltered なら冷えず回復、ぽかぽか中は冷えない（ぽかぽかは時間で減る）。
	 */
	public static Result step(double temp, int warmTicks, int ticks, int elevation, boolean blizzard, boolean sheltered) {
		double minutes = ticks / 1200.0;
		if (sheltered) {
			return new Result(clamp(temp + SHELTER_RECOVERY_PER_MINUTE * minutes), Math.max(0, warmTicks - ticks));
		}
		int warmUsed = Math.min(warmTicks, ticks);
		int coldTicks = ticks - warmUsed;
		double t = temp - lossPerMinute(elevation, blizzard) * (coldTicks / 1200.0);
		return new Result(clamp(t), warmTicks - warmUsed);
	}

	/** スープを飲んだ結果。 */
	public static Result drink(double temp, boolean sheltered) {
		return new Result(sheltered ? MAX : clamp(temp + SOUP_GAIN), WARM_TICKS);
	}

	/** スープを飲んだあとの体力。 */
	public static float soupHealth(float health, float max, boolean sheltered) {
		return sheltered ? max : Math.min(max, health + SOUP_HEALTH_GAIN);
	}

	/** 移動速度の減り（0.30 なら −30%）。 */
	public static double slowFraction(double temp) {
		if (temp <= 0.0) return 0.85;
		if (temp <= 10.0) return 0.60;
		if (temp <= 25.0) return 0.30;
		return 0.0;
	}

	/**
	 * ジャンプの減り。1 段（1 ブロック）の登りが残る範囲に抑える
	 * （地形の段差が 1 まで残るので、これ以上弱くすると進めなくなる）。
	 */
	public static double jumpSlowFraction(double temp) {
		return temp <= 0.0 ? 0.08 : 0.0;
	}

	/** 画面の端の凍り具合 0〜1（50 以下で出始め、0 で 1）。 */
	public static float frostStrength(double temp) {
		if (temp > 50.0) return 0f;
		return (float) (0.25 + 0.75 * (1.0 - Math.max(0.0, temp) / 50.0));
	}

	public static int elevationOfY(double y) {
		return (int) Math.floor(y) + Y_OFFSET;
	}
}
