package amaguri.everest.tent;

import java.util.ArrayList;
import java.util.List;

/**
 * テントの形（Minecraft に依存しない部品）。中心の柱を (0,0) とし、du=東、dv=南、dy=床からの高さ。
 * 外形 5×5（外周 16 マス × 高さ 2 ＋ 屋根 3×3）、中の空間 3×3×2（立てる）。入口は door 方向の外周の真ん中（高さ 2 マス）。
 * 見た目はドーム: 各マスは「部品（Part）」と「向き（facing: 0=東 1=南 2=西 3=北）」を持ち、
 * 専用ブロックのモデル（tent/tools/make_assets.py）が斜めの板と段で丸く見せる。当たり判定は今までどおり 1 マスの箱。
 */
public final class TentShape {
	public enum Kind {
		/** 側面の黄色い生地（ブロック tent_wall） */
		WALL,
		/** 屋根のオレンジのフライ（ブロック tent_roof） */
		ROOF
	}

	/**
	 * 部品。モデルは「東の辺」（角は「南東の角」）向きで作ってあり、facing の分だけ回す。
	 * DOOR_A は入口が南隣（東の辺で +z 側）、DOOR_B は北隣（-z 側）にある辺の部品。
	 */
	public enum Part {
		SIDE(Kind.WALL), SIDE_DOOR_A(Kind.WALL), SIDE_DOOR_B(Kind.WALL),
		SIDE_UPPER(Kind.WALL), SIDE_UPPER_DOOR_A(Kind.WALL), SIDE_UPPER_DOOR_B(Kind.WALL),
		CORNER(Kind.WALL), CORNER_UPPER(Kind.WALL),
		SKIRT(Kind.WALL), SKIRT_CORNER(Kind.WALL),
		TOP(Kind.ROOF), TOP_EDGE(Kind.ROOF), TOP_DOOR(Kind.ROOF), TOP_CORNER(Kind.ROOF);

		public final Kind kind;

		Part(Kind kind) {
			this.kind = kind;
		}
	}

	/** facing: 0=東 1=南 2=西 3=北（モデルの y 回転 = facing×90）。 */
	public record Cell(int du, int dy, int dv, Kind kind, Part part, int facing) {}

	public static final int HALF = 2;
	/** 中の空間の高さ（マス） */
	public static final int INNER_HEIGHT = 2;

	private TentShape() {}

	/** 外周（四隅を含む 16 マス）。 */
	public static boolean isRing(int du, int dv) {
		return Math.max(Math.abs(du), Math.abs(dv)) == HALF;
	}

	public static boolean isCorner(int du, int dv) {
		return Math.abs(du) == HALF && Math.abs(dv) == HALF;
	}

	public static boolean isInterior(int du, int dv) {
		return Math.abs(du) <= 1 && Math.abs(dv) <= 1;
	}

	public static boolean isDoor(int du, int dv, int doorDx, int doorDz) {
		return du == HALF * doorDx && dv == HALF * doorDz;
	}

	/** 向き番号 → (dx, dz)。0=東 1=南 2=西 3=北。 */
	public static int[] dir(int facing) {
		return switch (facing & 3) {
			case 0 -> new int[] {1, 0};
			case 1 -> new int[] {0, 1};
			case 2 -> new int[] {-1, 0};
			default -> new int[] {0, -1};
		};
	}

	/** (dx, dz) → 向き番号。 */
	public static int facingOf(int dx, int dz) {
		if (dx > 0) {
			return 0;
		}
		if (dz > 0) {
			return 1;
		}
		if (dx < 0) {
			return 2;
		}
		return 3;
	}

	/** 実際の (du, dv) を、facing の分だけ逆に回した「東向きの型」の座標へ。 */
	static int[] toCanonical(int du, int dv, int facing) {
		int u = du;
		int v = dv;
		for (int i = 0; i < (facing & 3); i++) {
			// 東→南 の回転 (x,z)→(-z,x) の逆: (x,z)→(z,-x)
			int t = u;
			u = v;
			v = -t;
		}
		return new int[] {u, v};
	}

	/** 外周の辺のマスの外向き（角は「その角が facing と facing+1 の間」になる向き）。 */
	static int ringFacing(int du, int dv) {
		if (isCorner(du, dv)) {
			// 南東=東(0) 南西=南(1) 北西=西(2) 北東=北(3)
			if (du > 0 && dv > 0) {
				return 0;
			}
			if (du < 0 && dv > 0) {
				return 1;
			}
			if (du < 0) {
				return 2;
			}
			return 3;
		}
		if (du == HALF) {
			return 0;
		}
		if (dv == HALF) {
			return 1;
		}
		if (du == -HALF) {
			return 2;
		}
		return 3;
	}

	/** 外周のマスの部品（upper=上の段）。入口の隣の辺は入口側に縁取りが付く部品。 */
	static Part ringPart(int du, int dv, int doorDx, int doorDz, boolean upper) {
		if (isCorner(du, dv)) {
			return upper ? Part.CORNER_UPPER : Part.CORNER;
		}
		int f = ringFacing(du, dv);
		int[] c = toCanonical(du, dv, f);
		int[] d = toCanonical(HALF * doorDx, HALF * doorDz, f);
		if (d[0] == HALF && Math.abs(d[1] - c[1]) == 1) {
			boolean a = d[1] > c[1];
			if (upper) {
				return a ? Part.SIDE_UPPER_DOOR_A : Part.SIDE_UPPER_DOOR_B;
			}
			return a ? Part.SIDE_DOOR_A : Part.SIDE_DOOR_B;
		}
		return upper ? Part.SIDE_UPPER : Part.SIDE;
	}

	/** 屋根（dy=INNER_HEIGHT の 3×3）の部品と向き。 */
	static Cell roofCell(int du, int dv, int doorDx, int doorDz) {
		int dy = INNER_HEIGHT;
		if (du == 0 && dv == 0) {
			return new Cell(du, dy, dv, Kind.ROOF, Part.TOP, 0);
		}
		if (du != 0 && dv != 0) {
			int f = du > 0 ? (dv > 0 ? 0 : 3) : (dv > 0 ? 1 : 2);
			return new Cell(du, dy, dv, Kind.ROOF, Part.TOP_CORNER, f);
		}
		int f = facingOf(du, dv);
		boolean door = du == doorDx && dv == doorDz;
		return new Cell(du, dy, dv, Kind.ROOF, door ? Part.TOP_DOOR : Part.TOP_EDGE, f);
	}

	/** 張るブロック（入口の穴は含まない）。外周 16 マス × 2 段（入口の 2 マスを除く）＋屋根 3×3 = 39。 */
	public static List<Cell> shell(int doorDx, int doorDz) {
		List<Cell> out = new ArrayList<>();
		for (int dv = -HALF; dv <= HALF; dv++) {
			for (int du = -HALF; du <= HALF; du++) {
				if (isRing(du, dv) && !isDoor(du, dv, doorDx, doorDz)) {
					int f = ringFacing(du, dv);
					for (int dy = 0; dy < INNER_HEIGHT; dy++) {
						out.add(new Cell(du, dy, dv, Kind.WALL, ringPart(du, dv, doorDx, doorDz, dy > 0), f));
					}
				}
				if (isInterior(du, dv)) {
					out.add(roofCell(du, dv, doorDx, doorDz));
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

	/** 地面との隙間を埋める「すそ」を立てる柱（入口を除く外周 15 本）。(du, dv)。 */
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

	/** すその柱 (du, dv) に置く部品（dy は使わないので -1）。 */
	public static Cell skirtCell(int du, int dv) {
		Part p = isCorner(du, dv) ? Part.SKIRT_CORNER : Part.SKIRT;
		return new Cell(du, -1, dv, Kind.WALL, p, ringFacing(du, dv));
	}

	/** 入口の外側の柱（地面との段差を確かめる）。 */
	public static int[] doorColumn(int doorDx, int doorDz) {
		return new int[] {HALF * doorDx, HALF * doorDz};
	}
}
