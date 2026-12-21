package amaguri.everest.pack;

/**
 * リュック画面のスロット配置（画面の左上を (0,0) とした px）。メニュー（スロット位置）と画面の両方がここを見る。
 * W13 が見た目を作り替えるときは、ここの数字と BackpackScreen だけを変えればよい。
 */
public final class BackpackLayout {
	private BackpackLayout() {}

	// W13: バニラのディスペンサー画面と同じ並べ方（176 幅の灰色パネル、中央に 3 列）。
	public static final int IMAGE_W = 176;
	public static final int IMAGE_H = 96;

	/** リュック 6 マス: 3 列 × 2 段、中央寄せ（スロットの品物の位置。枠はその 1px 外）。 */
	public static int packX(int i) {
		return 62 + (i % 3) * 18;
	}

	public static int packY(int i) {
		return 18 + (i / 3) * 18;
	}

	/** 手 2 マス（ホットバーの 0 と 1）: 中央に 2 つ。 */
	public static int handX(int i) {
		return 71 + i * 18;
	}

	public static int handY(int i) {
		return 72;
	}

	/** 見出しは中央寄せ（x は画面側で文字幅から決める）。 */
	public static final int TITLE_X = 8;
	public static final int TITLE_Y = 6;
	public static final int HANDS_LABEL_X = 8;
	public static final int HANDS_LABEL_Y = 61;
}
