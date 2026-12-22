package amaguri.greatwall.wall;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk.Form;
import amaguri.greatwall.wall.Blk.Mat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** 長城の壁と塔。列 (x,z) ごとに、地面の上から順のブロックを座標だけから決める。Minecraft に依存しない・不変。 */
public final class WallPlan {
	/** 置くブロックの受け取り口。block は {@link Blk}（0 = 空気にする）。 */
	public interface Sink {
		void set(int x, int y, int z, int block);
	}

	/** 番号の看板。 */
	public record Sign(int x, int y, int z, String text) {}

	private static final class Holder {
		static final WallPlan PLAN = new WallPlan(GwData.route(), GwData.grid());
	}

	/** 実データの計画。最初の1回だけ高さを計算する（約1秒）。 */
	public static WallPlan get() {
		return Holder.PLAN;
	}

	static final double FLOOR = 2.5, EARTH_FLOOR = 2.1, REACH = 11;
	private static final int M = 2, SIZE = 16 + 2 * M;
	final GwRoute route;
	final GwData.Grid grid;
	final WallProfile prof;
	final List<Tower> towers = new ArrayList<>();
	private final java.util.Map<String, Integer> landmarks = new java.util.LinkedHashMap<>();
	private final HashMap<Long, List<Tower>> byChunk = new HashMap<>();

	public WallPlan(GwRoute route, GwData.Grid grid) {
		this.route = route;
		this.grid = grid;
		List<Landmark> marks = Landmark.choose(route);
		List<WallProfile.Flat> flats = new ArrayList<>();
		for (GwRoute.Tower t : route.towers) flats.add(flat(t.s(), t.dx(), t.dz(), 7));
		for (Landmark l : marks) flats.add(flat(l.s(), l.dx(route), l.dz(route), l.half() + 1));
		flats.sort((a, b) -> Integer.compare(a.s(), b.s()));
		prof = new WallProfile(route, grid, flats);
		for (GwRoute.Tower t : route.towers) add(TowerBuilder.build(this, t));
		for (Landmark l : marks) {
			add(l.build(this));
			landmarks.put(l.id(), l.s());
		}
	}

	/** 塔の敷地（一辺 2*half）を道が出るまで平らにする。東側は看板の分だけ長く。 */
	private WallProfile.Flat flat(int s, double tx, double tz, double half) {
		double[] u = TowerBuilder.snap(tx, tz);
		double dx = u[0], dz = u[1];
		int[] e = new int[2];
		for (int k = 0; k < 2; k++) {
			for (int i = 1; i < 20; i++) {
				int q = route.clamp(k == 0 ? s - i : s + i);
				double x = route.x[q] - route.x[s], z = route.z[q] - route.z[s];
				if (Math.max(Math.abs(x * dx + z * dz), Math.abs(z * dx - x * dz)) <= half) e[k] = i;
			}
		}
		return new WallProfile.Flat(s, s - e[0] - 4, s + e[1] + 2);
	}

	private void add(Tower t) {
		towers.add(t);
		for (int a = t.x0 >> 4; a <= t.x0 + t.w - 1 >> 4; a++) {
			for (int b = t.z0 >> 4; b <= t.z0 + t.w - 1 >> 4; b++) byChunk.computeIfAbsent(key(a, b), k -> new ArrayList<>()).add(t);
		}
	}

	private static long key(int a, int b) {
		return (long) a << 32 ^ b & 0xFFFFFFFFL;
	}

	/** 足が乗る面のおよその高さ（s = 歩いた距離）。 */
	public double deck(double s) {
		return WallProfile.lerp(prof.deck, s);
	}

	/** 塔・名所の敷地か。 */
	public boolean inTower(int x, int z) {
		for (Tower t : byChunk.getOrDefault(key(x >> 4, z >> 4), List.of())) if (t.covers(x, z)) return true;
		return false;
	}

	/** 塔か壁がこの列にあるか（草木をよける用）。 */
	public boolean covers(int x, int z) {
		return inTower(x, z) || route.nearest(x + 0.5, z + 0.5, 5) != null;
	}

	public List<Sign> signsIn(int cx, int cz) {
		List<Sign> r = new ArrayList<>();
		for (Tower t : byChunk.getOrDefault(key(cx, cz), List.of())) {
			if (t.sign != null && t.sign.x >> 4 == cx && t.sign.z >> 4 == cz) r.add(t.sign);
		}
		return r;
	}

	/** 名所の目印: 区間id → 距離 s。 */
	public java.util.Map<String, Integer> landmarks() {
		return java.util.Collections.unmodifiableMap(landmarks);
	}

	public int signCount() {
		return (int) towers.stream().filter(t -> t.sign != null).count();
	}

	/** 作業用の1列。 */
	static final class Col {
		static final int H = 512;
		final int[] b = new int[H];
		int x, z, base, top; // base〜top-1 が有効

		void start(int x, int z, int base) {
			this.x = x;
			this.z = z;
			this.base = base;
			top = base;
		}

		void set(int y, int block) {
			if (y < base || y >= base + H) return;
			while (top <= y) b[top++ - base] = -1;
			b[y - base] = block;
		}

		/** 下端を y まで下げる。 */
		void dig(int y) {
			int d = base - y;
			System.arraycopy(b, 0, b, d, top - base);
			java.util.Arrays.fill(b, 0, d, -1);
			base = y;
		}

		int at(int y) {
			return y < base || y >= top ? -1 : b[y - base];
		}
	}

	/** チャンク1枚分。地面ブロックは変えない（塔の部屋の中だけ、食い込んだ地面をどける）。 */
	public void chunk(int cx, int cz, Sink out) {
		int x0 = cx << 4, z0 = cz << 4;
		List<Tower> ts = byChunk.getOrDefault(key(cx, cz), List.of());
		boolean near = route.near(x0, z0, x0 + 15, z0 + 15, (int) REACH);
		if (!near && ts.isEmpty()) return;
		GwRoute.Hit[] hit = new GwRoute.Hit[SIZE * SIZE];
		double[] f = new double[SIZE * SIZE], g = new double[SIZE * SIZE], gx = new double[SIZE * SIZE], gz = new double[SIZE * SIZE];
		if (near) {
			for (int k = 0; k < SIZE * SIZE; k++) {
				double px = x0 - M + k % SIZE + 0.5, pz = z0 - M + k / SIZE + 0.5;
				hit[k] = route.nearest(px, pz, REACH + 3);
				f[k] = hit[k] == null || hit[k].dist() > REACH + 3 ? Double.NaN : prof.field(px, pz, hit[k]);
			}
			for (int j = 1; j < SIZE - 1; j++) {
				for (int i = 1; i < SIZE - 1; i++) {
					int k = j * SIZE + i;
					gx[k] = nz(f[k + 1] - f[k - 1]) / 2;
					gz[k] = nz(f[k + SIZE] - f[k - SIZE]) / 2;
					g[k] = Math.max(Math.abs(gx[k]), Math.abs(gz[k]));
				}
			}
		}
		Col c = new Col();
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				int x = x0 + lx, z = z0 + lz, k = (lz + M) * SIZE + lx + M;
				c.start(x, z, grid.surfaceY(x, z) + 1);
				if (hit[k] != null && hit[k].dist() <= REACH) {
					double steep = 0;
					for (int d = 0; d < 9; d++) steep = Math.max(steep, g[k + (d / 3 - 1) * SIZE + d % 3 - 1]);
					wall(c, hit[k], f[k], gx[k], gz[k], steep + 0.02);
				}
				for (Tower t : ts) t.put(c, this);
				finish(c, out);
			}
		}
	}

	private static double nz(double v) {
		return Double.isNaN(v) ? 0 : v;
	}

	private static void finish(Col c, Sink out) {
		for (int y = c.base; y < c.top; y++) {
			int b = c.b[y - c.base];
			if (b >= 0) out.set(c.x, y, c.z, b);
		}
	}

	boolean tan(double s) {
		return route.segmentAt(s).region().equals("gobi");
	}

	private void wall(Col c, GwRoute.Hit h, double f, double gx, double gz, double steep) {
		int si = route.clamp((int) Math.floor(h.s())), style = route.style[si];
		double ruin = route.ruin(si);
		int shape = WallProfile.shape(f, gx, gz, steep);
		if (style == GwRoute.EARTH) earth(c, h, f, shape, ruin);
		else brick(c, h, f, shape, style == GwRoute.BRICK ? Math.min(ruin, 0.3) * 0.4 : Math.max(0.25, ruin), si);
	}

	/** 床の列: 地面から上面まで隙間なく。 */
	private static void deck(Col c, int shape, Mat full, Mat cut, Mat under) {
		int h2 = shape >> 3, dir = shape & 7, top = h2 >> 1; // top: 満ブロックで埋まる高さ
		if (dir > 0) top--;
		for (int y = c.base; y < top; y++) c.set(y, Blk.full(y == top - 1 && dir == 0 && (h2 & 1) == 0 ? full : under));
		if (dir > 0) c.set(top, Blk.of(cut, Form.STAIR, dir - 1));
		else if ((h2 & 1) == 1) c.set(top, Blk.of(cut, Form.SLAB_BOTTOM, 0));
	}

	private void brick(Col c, GwRoute.Hit h, double f, int shape, double ruin, int si) {
		int x = c.x, z = c.z;
		double r = h.dist(), s = h.s();
		boolean tan = tan(s), outer = h.u() >= 0;
		double band = Math.abs(prof.tx[si]) + Math.abs(prof.tz[si]), edge = FLOOR + band;
		double hs = deck(s) - WallProfile.lerp(prof.foot, s);
		int unit = (int) Math.floor(s / 8);
		int cut = (int) Math.floor(WallProfile.lerp(prof.foot, unit * 8 + 4) + Math.min(3, 0.35 * hs)); // 切り石の上端（8ブロックごとに水平）
		// 崩れ: 道に沿ったゆっくりした波。左右別
		double wave = WallMat.noise(s / 9, outer ? 0 : 50, 0, 5), fine = WallMat.noise(s / 2.5, outer ? 0 : 50, r / 2, 6);
		double gone = WallMat.clamp((1.25 * ruin - 0.8 * wave - 0.35 * fine) * 2.2);
		double slump = ruin < 0.35 ? 0 : WallMat.clamp((ruin - 0.05 - WallMat.noise(s / 14, outer ? 9 : 70, 0, 7)) * 2.6);
		if (r <= FLOOR) {
			int drop = r > 2.05 ? (int) (slump * 2.2 * (0.5 + fine)) : 0;
			if (drop == 0) {
				deck(c, shape, WallMat.floor(x, z, ruin, tan, true), WallMat.floor(x, z, ruin, tan, false), tan ? Mat.MUD_BRICKS : Mat.STONE_BRICKS);
				if ((shape & 7) == 0 && (shape >> 3 & 1) == 0 && ruin > 0.35 && r > 1.5) weeds(c, shape >> 4, ruin);
			} else {
				int top = (shape >> 4) - drop;
				for (int y = c.base; y < top; y++) c.set(y, Blk.full(y < top - 2 ? Mat.STONE_BRICKS : WallMat.rubble(x, y, z, tan)));
				weeds(c, top, ruin);
			}
			return;
		}
		int fl = (int) Math.floor(f + 0.5);
		if (r <= edge) {
			int top, line = -1; // line: 狭間の単位ごとに水平な、床の高さの石の帯
			boolean cap = false;
			int ku = (int) Math.floor(s / 4);
			if (outer) {
				boolean gap = s - ku * 4 < 1.35;
				double mid = steepUnit(s) ? Math.floor(s / 2) * 2 + 1 : ku * 4 + 2;
				line = (int) Math.floor(deck(mid) + 0.5) - 1;
				top = Math.max(line + (gap ? 2 : 3), fl + 1);
			} else {
				top = Math.max((int) Math.floor(deck(Math.floor(s / 2) * 2 + 1) + 0.5), fl) + 1;
				cap = true;
			}
			if (gone > 0) {
				int cutBy = (int) Math.round(gone * (top - fl + 0.4) + (GwData.rand(x, 3, z) - 0.5) * 0.9);
				if (cutBy > 0) {
					top = Math.max(fl, top - cutBy);
					cap = false;
				}
			}
			int drop = (int) Math.round(slump * (2.5 + 2.5 * fine));
			if (drop > 0 && gone > 0.6) {
				top = fl - drop;
				cap = false;
			}
			for (int y = c.base; y < top; y++) {
				Mat m;
				if (y <= cut) m = WallMat.cutStone(x, y, z, ruin, tan);
				else if (y == line && ruin < 0.3) m = tan ? Mat.SANDSTONE : Mat.POLISHED_ANDESITE; // 床の高さの帯
				else if (drop > 0 && y >= top - 2) m = WallMat.rubble(x, y, z, tan);
				else m = WallMat.brick(x, y, z, ruin, tan);
				c.set(y, Blk.full(m));
			}
			if (cap) c.set(top, Blk.of(tan ? Mat.SANDSTONE : Mat.STONE_BRICKS, Form.SLAB_BOTTOM, 0));
			else if (drop > 0) weeds(c, top, ruin);
			return;
		}
		// 裾の段: 下ほど広い
		double out = r - edge;
		int in = inward(h, si);
		int step = -999;
		if (out <= 1.0 && hs >= 5) step = (int) Math.floor(f - Math.max(3, 0.5 * hs));
		else if (out > 1.0 && out <= 2.0 && hs >= 10) step = (int) Math.floor(f - 0.78 * hs);
		if (step > c.base - 1) {
			for (int y = c.base; y < step; y++) c.set(y, Blk.full(y <= cut ? WallMat.cutStone(x, y, z, ruin, tan) : WallMat.brick(x, y, z, ruin, tan)));
			c.set(step, Blk.of(tan ? Mat.MUD_BRICKS : Mat.STONE_BRICKS, Form.STAIR, in));
		}
		// 水抜きの石樋（内側）
		if (!outer && ruin < 0.3 && out <= 1.0 && Math.floorMod((int) Math.floor(s), 24) == 11 && c.top < fl - 2 && touches(x + Blk.DX[in], z + Blk.DZ[in], edge)) {
			c.set(fl - 1, Blk.of(tan ? Mat.SANDSTONE : Mat.POLISHED_ANDESITE, Form.STAIR_TOP, in));
		}
		// 石くず
		if (ruin >= 0.25) {
			double t = 1 - out / (2.2 + 3 * slump);
			double hgt = t <= 0 ? 0 : slump * 0.55 * Math.min(8, hs) * t + ruin * 0.9 * t - 0.6 + 1.3 * GwData.rand(x, 9, z) * t;
			int n = (int) Math.floor(hgt);
			n = Math.min(n, fl - 2 - c.base);
			for (int y = c.base; y < c.base + n; y++) if (c.at(y) < 0) c.set(y, Blk.full(WallMat.rubble(x, y, z, tan)));
			if (n > 0 && c.top == c.base + n && hgt - Math.floor(hgt) > 0.5) c.set(c.base + n, Blk.of(tan ? Mat.MUD_BRICKS : Mat.COBBLESTONE, Form.SLAB_BOTTOM, 0));
		}
	}

	/** この列まで壁があるか（石樋の付け根）。 */
	private boolean touches(int x, int z, double edge) {
		GwRoute.Hit h = route.nearest(x + 0.5, z + 0.5, REACH);
		return h != null && h.dist() <= edge && h.dist() > FLOOR && !inTower(x, z);
	}

	private boolean steepUnit(double s) {
		double k = Math.floor(s / 4) * 4;
		return Math.abs(deck(k + 4) - deck(k)) > 1.5;
	}

	/** 壁の内側を向く方角。 */
	private int inward(GwRoute.Hit h, int si) {
		double nx = -prof.tz[si] * -Math.signum(h.u()), nz = prof.tx[si] * -Math.signum(h.u());
		return Math.abs(nx) >= Math.abs(nz) ? (nx > 0 ? Blk.E : Blk.W) : (nz > 0 ? Blk.S : Blk.N);
	}

	/** 崩れた壁の草。土がある所だけ。 */
	private static void weeds(Col c, int top, double ruin) {
		double q = GwData.rand(c.x, 21, c.z);
		int b = c.at(top - 1);
		if (b < 0 || !Blk.isFull(b)) return;
		if (q < 0.5 * ruin) {
			c.set(top - 1, Blk.full(Mat.GRASS_BLOCK));
			c.set(top, Blk.full(q < 0.1 * ruin ? Mat.BUSH : Mat.SHORT_GRASS));
		}
	}

	private void earth(Col c, GwRoute.Hit h, double f, int shape, double ruin) {
		int x = c.x, z = c.z;
		double r = h.dist(), s = h.s();
		boolean outer = h.u() >= 0;
		if (r <= EARTH_FLOOR) {
			int top = shape >> 4;
			deck(c, shape, WallMat.earthFloor(x, z, true), WallMat.earthFloor(x, z, false), Mat.PACKED_MUD);
			for (int y = c.base; y < c.top - 1; y++) if (c.at(y) == Blk.full(Mat.PACKED_MUD)) c.set(y, Blk.full(WallMat.earth(x, y, z)));
			if (r > 1.5 && (shape & 15) == 0 && GwData.rand(x, 22, z) < 0.05) {
				c.set(top - 1, Blk.full(Mat.COARSE_DIRT));
				c.set(top, Blk.full(Mat.SHORT_DRY_GRASS));
			}
			return;
		}
		double wave = WallMat.noise(s / 10, outer ? 0 : 50, 0, 8), fine = WallMat.noise(x / 5.0, 0, z / 5.0, 9);
		double slump = WallMat.clamp((0.15 + ruin - wave) * 1.8), t = r - EARTH_FLOOR;
		double top;
		if (t <= 1.5) { // 縁: 残っている所は低い土の胸壁、崩れた所は丸い肩
			double keep = WallMat.clamp((wave - 0.25 - 0.75 * ruin) * 4 + 0.3 * (fine - 0.5));
			top = keep > 0.35 ? f + (outer ? 2.1 : 0.9) * keep + 0.5 * (fine - 0.5) : f - 0.4 * t - slump * 1.6 * t + 0.4 * (fine - 0.5);
			if (keep <= 0.35) top = Math.min(top, f);
		} else {
			top = f - 0.5 - (t - 1.5) * (3.6 - 2.4 * slump) - slump * 2.0 - fine * 0.9;
		}
		stack(c, top);
	}

	/** 高さ top（0.5 刻み）まで版築で埋める。 */
	static void stack(Col c, double top) {
		int h2 = (int) Math.floor(top * 2 + 0.5), y1 = h2 >> 1;
		for (int y = c.base; y < y1; y++) c.set(y, Blk.full(WallMat.earth(c.x, y, c.z)));
		if ((h2 & 1) == 1 && y1 >= c.base) c.set(y1, Blk.of(WallMat.earth(c.x, y1, c.z), Form.SLAB_BOTTOM, 0));
	}
}
