package amaguri.everest.pack;

/**
 * リュック画面のスロット配置（画面の左上を (0,0) とした px）。メニュー（スロット位置）と画面の両方がここを見る。
 * W13 が見た目を作り替えるときは、ここの数字と BackpackScreen だけを変えればよい。
 */
public final class BackpackLayout {
	private BackpackLayout() {}

	public static final int IMAGE_W = 176;
	public static final int IMAGE_H = 92;

	/** リュック 6 マス: 横一列。 */
	public static int packX(int i) {
		return 8 + i * 18;
	}

	public static int packY(int i) {
		return 24;
	}

	/** 手 2 マス（ホットバーの 0 と 1）。 */
	public static int handX(int i) {
		return 8 + i * 18;
	}

	public static int handY(int i) {
		return 62;
	}

	public static final int TITLE_X = 8;
	public static final int TITLE_Y = 8;
	public static final int HANDS_LABEL_X = 8;
	public static final int HANDS_LABEL_Y = 50;
}
