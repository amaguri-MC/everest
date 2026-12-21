package amaguri.everest.ui;

/**
 * 画面の数字・色の決め方（Minecraft に依存しない純粋な計算。javac 単体で自己テストできる）。
 * 文字色はバニラの ChatFormatting と同じ RGB を使う。
 */
public final class UiModel {
	private UiModel() {}

	// バニラの文字色（ChatFormatting）。26.2 の ChatFormatting には色を返すメソッドが無いので値で持つ。
	public static final int WHITE = 0xFFFFFFFF;
	public static final int GRAY = 0xFFAAAAAA;
	public static final int YELLOW = 0xFFFFFF55;
	public static final int GOLD = 0xFFFFAA00;
	public static final int AQUA = 0xFF55FFFF;
	public static final int BLUE = 0xFF5555FF;
	public static final int RED = 0xFFFF5555;
	/** バニラのコンテナ名の色（影なし）。 */
	public static final int CONTAINER_LABEL = 0xFF404040;

	/** 体温バーの長さ（px）。ボスバーのスプライト 182px の半分。 */
	public static final int BAR_W = 91;

	/** 体温 0〜100 → バーの塗り px（0〜BAR_W）。 */
	public static int barFill(double temp) {
		double t = Math.max(0.0, Math.min(100.0, temp)) / 100.0;
		return (int) Math.round(t * BAR_W);
	}

	/** 体温バーの色（白いボスバーのスプライトに掛ける ARGB）。50 以上: 黄→赤、50 未満: 水色→青。 */
	public static int barTint(double temp) {
		double t = Math.max(0.0, Math.min(100.0, temp));
		if (t >= 50.0) {
			double k = (t - 50.0) / 50.0; // 0=黄, 1=赤
			return rgb(255, lerp(230, 70, k), lerp(60, 40, k));
		}
		double k = t / 50.0; // 0=青, 1=水色
		return rgb(lerp(40, 110, k), lerp(70, 215, k), 255);
	}

	/** 体温の数字の色（バニラの文字色から）。 */
	public static int numberColor(double temp) {
		if (temp > 50.0) return YELLOW;
		if (temp > 25.0) return AQUA;
		return BLUE;
	}

	/** 体温の横に出す一言の種類。0=なし 1=ぽかぽか 2=足が重い 3=からだが動かない。 */
	public static int status(double temp, int warmTicks) {
		if (warmTicks > 0) return 1;
		if (temp <= 10.0) return 3;
		if (temp <= 25.0) return 2;
		return 0;
	}

	/** tick → "m:ss"。 */
	public static String mmss(int ticks) {
		int s = (Math.max(0, ticks) + 19) / 20;
		return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
	}

	/** 霜のオーバーレイの濃さ（0〜1）。W10 の BodyModel.frostStrength と同じ値を受け取り、そのまま不透明度にする。 */
	public static int overlayAlpha(float strength) {
		float s = Math.max(0f, Math.min(1f, strength));
		return Math.round(s * 255f);
	}

	/** 体温の数字（表示用の整数）。 */
	public static int shown(double temp) {
		return (int) Math.ceil(Math.max(0.0, Math.min(100.0, temp)) - 1e-9);
	}

	private static int lerp(int a, int b, double k) {
		return (int) Math.round(a + (b - a) * k);
	}

	private static int rgb(int r, int g, int b) {
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}
}
