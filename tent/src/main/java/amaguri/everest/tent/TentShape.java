package amaguri.everest.tent;

import java.util.ArrayList;
import java.util.List;

/**
 * テントの形（Minecraft に依存しない部品）。中心の柱を (0,0) とし、du=東、dv=南、dy=床からの高さ。
 * 外形は 5×5（四隅を欠いたドーム）、中の空間は 3×3×2、屋根は 3×3 を 1 段上に載せる。
 * 入口は door 方向の壁の真ん中（高さ 2 マス）。
 */
public final class TentShape {
	public enum Kind {
		/** 側面の黄色い生地 */
		WALL,
		/** 屋根のオレンジの生地 */
		ROOF
	}

	public record Cell(int du, int dy, int dv, Kind kind) {}

	public static final int HALF = 2;
	/** 中の空間の高さ（マス） */
	public static final int INNER_HEIGHT = 2;

	private TentShape() {}

	public static boolean isRing(int du, int dv) {
		int m = Math.max(Math.abs(du), Math.abs(dv));
		boolean corner = Math.abs(du) == HALF && Math.abs(dv) == HALF;
		return m == HALF && !corner;
	}

	public static boolean isInterior(int du, int dv) {
		return Math.abs(du) <= 1 && Math.abs(dv) <= 1;
	}

	public static boolean isDoor(int du, int dv, int doorDx, int doorDz) {
		return du == HALF * doorDx && dv == HALF * doorDz;
	}

	/** 張るブロック（入口の穴は含まない）。 */
	public static List<Cell> shell(int doorDx, int doorDz) {
		List<Cell> out = new ArrayList<>();
		for (int dv = -HALF; dv <= HALF; dv++) {
			for (int du = -HALF; du <= HALF; du++) {
				if (isRing(du, dv)) {
					boolean door = isDoor(du, dv, doorDx, doorDz);
					for (int dy = 0; dy < INNER_HEIGHT; dy++) {
						if (!door) {
							out.add(new Cell(du, dy, dv, Kind.WALL));
						}
					}
				}
				if (isInterior(du, dv)) {
					out.add(new Cell(du, INNER_HEIGHT, dv, Kind.ROOF));
				}
			}
		}
		return out;
	}

	/** 空気でなければならない中の空間と入口の穴（du, dy, dv）。 */
	public static List<int[]> hollow(int doorDx, int doorDz) {
		List<int[]> out = new ArrayList<>();
		for (int dv = -1; dv <= 1; dv++) {
			for (int du = -1; du <= 1; du++) {
				for (int dy = 0; dy < INNER_HEIGHT; dy++) {
					out.add(new int[] {du, dy, dv});
				}
			}
		}
		for (int dy = 0; dy < INNER_HEIGHT; dy++) {
			out.add(new int[] {HALF * doorDx, dy, HALF * doorDz});
		}
		return out;
	}

	/** 地面との隙間を埋める「すそ」を立てる柱（入口を除く外周）。(du, dv)。 */
	public static List<int[]> skirtColumns(int doorDx, int doorDz) {
		List<int[]> out = new ArrayList<>();
		for (int dv = -HALF; dv <= HALF; dv++) {
			for (int du = -HALF; du <= HALF; du++) {
				if (isRing(du, dv) && !isDoor(du, dv, doorDx, doorDz)) {
					out.add(new int[] {du, dv});
				}
			}
		}
		return out;
	}

	/** 入口の外側の柱（地面との段差を確かめる）。 */
	public static int[] doorColumn(int doorDx, int doorDz) {
		return new int[] {HALF * doorDx, HALF * doorDz};
	}
}
