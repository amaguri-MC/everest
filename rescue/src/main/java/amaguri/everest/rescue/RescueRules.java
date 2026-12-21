package amaguri.everest.rescue;

/** 倒れる・手当ての数値と判定（Minecraft に依存しない）。数値はここだけで変える。 */
public final class RescueRules {
	private RescueRules() {}

	/** 応急キットの手当て時間（3 秒）。 */
	public static final int TREAT_TICKS = 3 * 20;
	/** 復活したときの体力（ハート 3 つ）。 */
	public static final float REVIVE_HEALTH = 6.0F;
	/** 倒れている間の体力（0 にするとバニラの死亡扱いになる）。 */
	public static final float DOWNED_HEALTH = 1.0F;
	/** 手当てを始めた場所からこれより動いたら中止（ブロック）。 */
	public static final double MOVE_TOLERANCE = 0.35;
	/** 仲間を手当てできる距離（ブロック）。 */
	public static final double TREAT_RANGE = 4.0;
	/** 復活直後の無敵 tick。 */
	public static final int REVIVE_GRACE_TICKS = 40;

	/**
	 * 倒れた本人が自分で手当てできるか。ソロ（サーバーに 1 人）か、全滅（生きている人が 0 人）のとき。
	 */
	public static boolean canSelfTreat(boolean downed, int players, int alive) {
		return downed && (players <= 1 || alive == 0);
	}

	/** マルチで全滅した状態か（全員へ知らせる条件）。 */
	public static boolean isWipe(int players, int alive, int downed) {
		return players > 1 && alive == 0 && downed > 0;
	}

	/** 手当ての進み具合の表示（10 マス）。 */
	public static String progressBar(int percent) {
		int n = Math.max(0, Math.min(10, percent / 10));
		return "■".repeat(n) + "□".repeat(10 - n);
	}
}
