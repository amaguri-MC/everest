package amaguri.greatwall.plants;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * 草木の配置計算（Minecraft に依存しない）。座標だけで決まる。
 * 木は原点ごとに丸ごと組み立ててから、頼まれた範囲の分だけを出すので、チャンク境界で食い違わない。
 */
public final class PlantPlan {
	public enum Mat {
		OAK_LOG, BIRCH_LOG, PINE_LOG, DEAD_LOG,
		OAK_LEAVES, BIRCH_LEAVES, DARK_LEAVES, PINE_LEAVES, AZALEA_LEAVES, FLOWER_LEAVES,
		DRY_ROOTS,
		// ここから下は地面に置く小物（支えの確認が要る）
		SHORT_GRASS, TALL_GRASS, FERN, LARGE_FERN, BUSH, FIREFLY_BUSH,
		SHORT_DRY_GRASS, TALL_DRY_GRASS, DEAD_BUSH,
		DANDELION, POPPY, OXEYE, CORNFLOWER, AZURE_BLUET, ALLIUM, WILDFLOWERS, LEAF_LITTER;

		public boolean log() {
			return ordinal() <= DEAD_LOG.ordinal();
		}

		public boolean leaves() {
			return ordinal() >= OAK_LEAVES.ordinal() && ordinal() <= FLOWER_LEAVES.ordinal();
		}

		public boolean ground() {
			return ordinal() >= SHORT_GRASS.ordinal();
		}

		public boolean tall() {
			return this == TALL_GRASS || this == LARGE_FERN;
		}
	}

	/** data: 原木は軸(0=y,1=x,2=z)、二段草は 1=上半分、落ち葉・花は 向き(0-3) + 4*(枚数-1)。 */
	public interface Out {
		void put(int x, int y, int z, Mat mat, int data);
	}

	public static final int YAN = 0, LOESS_R = 1, ARID = 2, STEPPE = 3, GOBI = 4;
	/** 原点からの木の広がりの上限。 */
	private static final int REACH = 6;
	private static final int TREE_CELL = 4, SHRUB_CELL = 3;
	/** 壁(道の中心)から草木を置かない距離。崩れた壁の裾は低木だけ近くまで。 */
	public static final double CLEAR = 8, RUIN_CLEAR = 4, TOWER_CLEAR = 9;

	private PlantPlan() {}

	// ---- 地域（256 ブロックの粗い格子） ----

	private static final class Regions {
		static final int C = 256;
		static final int X0, Z0, W, H;
		static final byte[] MAP;

		static {
			GwData.Grid g = GwData.grid();
			GwRoute r = GwData.route();
			X0 = g.x0;
			Z0 = g.z0;
			W = (g.x1 - g.x0) / C + 1;
			H = (g.z1 - g.z0) / C + 1;
			MAP = new byte[W * H];
			for (int j = 0; j < H; j++) {
				for (int i = 0; i < W; i++) {
					double px = X0 + (i + 0.5) * C, pz = Z0 + (j + 0.5) * C, best = Double.MAX_VALUE;
					int at = 0;
					for (int s = 0; s < r.n; s += 32) {
						double dx = r.x[s] - px, dz = r.z[s] - pz, d = dx * dx + dz * dz;
						if (d < best) {
							best = d;
							at = s;
						}
					}
					MAP[j * W + i] = (byte) code(r.segmentAt(at).region());
				}
			}
		}

		private static int code(String s) {
			return switch (s) {
				case "loess" -> LOESS_R;
				case "arid" -> ARID;
				case "steppe" -> STEPPE;
				case "gobi" -> GOBI;
				default -> YAN;
			};
		}
	}

	public static int region(int x, int z) {
		// 境目はノイズで揺らす
		double px = x + (noise(x, z, 190, 11) - 0.5) * 420, pz = z + (noise(x, z, 190, 12) - 0.5) * 420;
		int i = Math.max(0, Math.min(Regions.W - 1, (int) Math.floor((px - Regions.X0) / Regions.C)));
		int j = Math.max(0, Math.min(Regions.H - 1, (int) Math.floor((pz - Regions.Z0) / Regions.C)));
		return Regions.MAP[j * Regions.W + i];
	}

	// ---- ノイズ・地形 ----

	private static double noise(double x, double z, double scale, int seed) {
		double fx = x / scale, fz = z / scale;
		int i = (int) Math.floor(fx), j = (int) Math.floor(fz);
		double a = fx - i, b = fz - j;
		a = a * a * (3 - 2 * a);
		b = b * b * (3 - 2 * b);
		double p = GwData.rand(i, seed, j), q = GwData.rand(i + 1, seed, j), r = GwData.rand(i, seed, j + 1), s = GwData.rand(i + 1, seed, j + 1);
		return (p + (q - p) * a) * (1 - b) + (r + (s - r) * a) * b;
	}

	private static double smooth(double lo, double hi, double v) {
		double t = Math.max(0, Math.min(1, (v - lo) / (hi - lo)));
		return t * t * (3 - 2 * t);
	}

	/** 傾斜（度）。 */
	public static double slope(int x, int z) {
		GwData.Grid g = GwData.grid();
		double dx = (g.height(x + 3.5, z + 0.5) - g.height(x - 2.5, z + 0.5)) / 6;
		double dz = (g.height(x + 0.5, z + 3.5) - g.height(x + 0.5, z - 2.5)) / 6;
		return Math.toDegrees(Math.atan(Math.sqrt(dx * dx + dz * dz)));
	}

	/** 周りより高い(+)=尾根、低い(-)=谷。 */
	private static double relief(int x, int z) {
		GwData.Grid g = GwData.grid();
		double sum = 0;
		for (int k = 0; k < 8; k++) sum += g.height(x + 48 * Math.cos(k * Math.PI / 4), z + 48 * Math.sin(k * Math.PI / 4));
		return g.height(x + 0.5, z + 0.5) - sum / 8;
	}

	public static boolean wet(int x, int z) {
		GwData.Grid g = GwData.grid();
		return g.waterY(x, z) > g.surfaceY(x, z) || g.cls(x, z) == GwData.SEABED;
	}

	/** 列に置けるもの: 0=何も置かない, 1=低木のみ(崩れた壁の裾), 2=何でも。 */
	public static int allow(int x, int z) {
		GwData.Grid g = GwData.grid();
		if (!g.inside(x, z) || g.border(x, z)) return 0;
		// 水の中と水際(2ブロック)
		for (int dz = -2; dz <= 2; dz++) {
			for (int dx = -2; dx <= 2; dx++) {
				if (Math.abs(dx) + Math.abs(dz) <= 2 && wet(x + dx, z + dz)) return 0;
			}
		}
		// 塔・門楼・烽火台(道から離れた所まで広い)。枝が掛からないよう4ブロック余裕を見る
		amaguri.greatwall.wall.WallPlan wall = amaguri.greatwall.wall.WallPlan.get();
		for (int dz = -4; dz <= 4; dz += 4) for (int dx = -4; dx <= 4; dx += 4) if (wall.inTower(x + dx, z + dz)) return 0;
		GwRoute r = GwData.route();
		// 縁をぎざぎざにして、刈り込んだ帯に見えないようにする
		double j = noise(x, z, 5, 21) * 2.5;
		GwRoute.Hit h = r.nearest(x + 0.5, z + 0.5, CLEAR + 3);
		if (h == null) return 2;
		for (GwRoute.Tower t : r.towers) {
			if (Math.abs(t.s() - h.s()) < 40) {
				double dx = t.x() - (x + 0.5), dz = t.z() - (z + 0.5);
				if (dx * dx + dz * dz <= TOWER_CLEAR * TOWER_CLEAR) return 0;
			}
		}
		if (h.dist() > CLEAR + j) return 2;
		if (r.ruin((int) Math.round(h.s())) > 0.4 && h.dist() > RUIN_CLEAR + j * 0.5) return 1;
		return 0;
	}

	// ---- 組み立て ----

	private static final class Rng {
		private final int x, z, salt;
		private int i;

		Rng(int x, int z, int salt) {
			this.x = x;
			this.z = z;
			this.salt = salt;
		}

		double next() {
			return GwData.rand(x, salt * 1009 + i++, z);
		}

		int range(int lo, int hi) {
			return lo + (int) (next() * (hi - lo + 1));
		}
	}

	private record Block(int x, int y, int z, Mat mat, int data) {}

	private static long key(int x, int y, int z) {
		return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y + 64);
	}

	/** 1回の問い合わせぶんの作業場（共有しない）。 */
	private static final class Work {
		final int x0, z0, x1, z1;
		final HashMap<Long, Block> blocks = new HashMap<>();
		private final HashMap<Long, Integer> allows = new HashMap<>();

		Work(int x0, int z0, int x1, int z1) {
			this.x0 = x0;
			this.z0 = z0;
			this.x1 = x1;
			this.z1 = z1;
		}

		int allow(int x, int z) {
			return allows.computeIfAbsent(((long) x << 32) ^ (z & 0xFFFFFFFFL), k -> PlantPlan.allow(x, z));
		}

		/** 範囲内だけ記録。原木 > 葉 > 小物。 */
		void add(Block b) {
			if (b.x < x0 || b.x > x1 || b.z < z0 || b.z > z1) return;
			long k = key(b.x, b.y, b.z);
			Block old = blocks.get(k);
			if (old == null || rank(b.mat) > rank(old.mat)) blocks.put(k, b);
		}

		private static int rank(Mat m) {
			return m.log() ? 3 : m.ground() ? 1 : 2;
		}
	}

	/** 組み立て中の1本の木。 */
	private static final class Tree {
		final int x, y, z;
		final Rng r;
		final HashMap<Long, Block> parts = new HashMap<>();
		final List<Block> order = new ArrayList<>();

		Tree(int x, int y, int z, Rng r) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.r = r;
		}

		void add(int dx, int dy, int dz, Mat m, int data) {
			Block b = new Block(x + dx, y + dy, z + dz, m, data);
			Block old = parts.get(key(b.x, b.y, b.z));
			if (old != null && (old.mat.log() || !m.log())) return;
			parts.put(key(b.x, b.y, b.z), b);
			order.add(b);
		}

		/** 葉のかたまり。縁を欠けさせて丸くしすぎない。 */
		void clump(int cx, int cy, int cz, double rx, double ry, double rz, Mat m) {
			for (int dy = -(int) ry - 1; dy <= (int) ry + 1; dy++) {
				for (int dz = -(int) rz - 1; dz <= (int) rz + 1; dz++) {
					for (int dx = -(int) rx - 1; dx <= (int) rx + 1; dx++) {
						// 下側は平らに削る
						double vy = dy < 0 ? dy / (ry * 0.65) : dy / ry;
						double d = dx * dx / (rx * rx) + vy * vy + dz * dz / (rz * rz);
						if (d < 0.55 || d < 1.25 && r.next() < 0.6) add(cx + dx, cy + dy, cz + dz, m, 0);
					}
				}
			}
		}

		/** (dx,dz) の向きへ len 歩の枝。面でつながるように横→上の順に伸ばす。先端の相対位置を返す。 */
		int[] branch(int fromY, int dx, int dz, int len, int rise, Mat log) {
			int cx = 0, cy = fromY, cz = 0;
			for (int i = 0; i < len; i++) {
				cx += dx;
				cz += dz;
				add(cx, cy, cz, log, dx != 0 ? 1 : 2);
				if (i < rise) add(cx, ++cy, cz, log, 0);
			}
			return new int[] {cx, cy, cz};
		}

		/** 地形・壁・水に当たる部分を除き、幹の根元につながる物だけを出す。葉が残らなければ捨てる。 */
		void emit(Work w, boolean needLeaves) {
			GwData.Grid g = GwData.grid();
			HashMap<Long, Block> ok = new HashMap<>();
			int leaves = 0;
			for (Block b : parts.values()) {
				if (b.y <= g.surfaceY(b.x, b.z) || w.allow(b.x, b.z) < 2) continue;
				ok.put(key(b.x, b.y, b.z), b);
				if (b.mat.leaves()) leaves++;
			}
			Block base = ok.get(key(x, y, z));
			if (base == null) return;
			HashSet<Long> seen = new HashSet<>();
			ArrayList<Block> queue = new ArrayList<>();
			queue.add(base);
			seen.add(key(x, y, z));
			for (int i = 0; i < queue.size(); i++) {
				Block b = queue.get(i);
				int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
				for (int[] d : n) {
					long k = key(b.x + d[0], b.y + d[1], b.z + d[2]);
					Block c = ok.get(k);
					if (c != null && seen.add(k)) queue.add(c);
				}
			}
			if (needLeaves) {
				int kept = 0, total = 0;
				for (Block b : queue) if (b.mat.leaves()) kept++;
				for (Block b : parts.values()) if (b.mat.leaves()) total++;
				if (kept * 2 < total) return;
			}
			for (Block b : queue) w.add(b);
		}
	}

	private static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

	/** 若い広葉樹（高さ5〜8）。幹から2〜3本の枝、枝先ごとに葉のかたまり。 */
	static void broadleaf(Tree t, int h, Mat log, Mat leaf) {
		Rng r = t.r;
		int top = h - 2;
		for (int y = 0; y <= top; y++) t.add(0, y, 0, log, 0);
		// 低い所に葉の無い短い枝を出すことがある
		if (h >= 7 && r.next() < 0.4) {
			int[] d = DIRS[r.range(0, 3)];
			t.add(d[0], 2, d[1], log, d[0] != 0 ? 1 : 2);
		}
		int d0 = r.range(0, 3), n = h >= 7 ? 3 : 2;
		for (int k = 0; k < n; k++) {
			int[] d = DIRS[(d0 + (k == 2 ? 1 : k * 2)) % 4];
			int from = Math.max(2, top - 1 - (k == 2 ? 1 : k));
			int[] e = t.branch(from, d[0], d[1], h >= 7 ? 2 : 1, 1, log);
			t.clump(e[0], e[1] + 1, e[2], 1.3 + r.next() * 0.6, 1.0 + r.next() * 0.4, 1.3 + r.next() * 0.6, leaf);
		}
		int ox = r.range(-1, 1) / (h >= 6 ? 1 : 2), oz = r.range(-1, 1) / (h >= 6 ? 1 : 2);
		if (ox != 0) t.add(ox, top, 0, log, 1);
		t.clump(ox, top + 1, oz, 1.5 + r.next() * (h - 4) * 0.2, 1.3, 1.5 + r.next() * (h - 4) * 0.2, leaf);
	}

	/** 油松ふう（高さ5〜8）。平たい頭と、横に張る葉の段。段の間は幹が見える。 */
	static void pine(Tree t, int h) {
		Rng r = t.r;
		int top = h - 2;
		for (int y = 0; y <= top; y++) t.add(0, y, 0, Mat.PINE_LOG, 0);
		// 平たい頭（少し片寄せる）
		int ox = r.range(-1, 1), oz = r.range(-1, 1);
		pad(t, ox, top, oz, h >= 7 ? 1.9 : 1.4, Mat.PINE_LEAVES);
		pad(t, 0, top, 0, 1.0, Mat.PINE_LEAVES);
		t.add(0, top + 1, 0, Mat.PINE_LEAVES, 0);
		pad(t, ox / 2, top + 1, oz / 2, 1.0, Mat.PINE_LEAVES);
		int d0 = r.range(0, 3), tier = 0;
		for (int y = top - 2; y >= 2; y -= 2, tier++) {
			for (int k = 0; k < 2; k++) {
				if (k == 1 && r.next() < 0.45) continue;
				int[] d = DIRS[(d0 + tier + k * 2) % 4];
				int[] e = t.branch(y, d[0], d[1], h >= 7 ? 2 : 1, 0, Mat.PINE_LOG);
				pad(t, e[0], y, e[2], 1.1 + r.next() * 0.5, Mat.PINE_LEAVES);
				t.add(e[0], y + 1, e[2], Mat.PINE_LEAVES, 0);
			}
		}
		if (h == 5) pad(t, 0, 2, 0, 1.0, Mat.PINE_LEAVES);
	}

	private static void pad(Tree t, int cx, int y, int cz, double rad, Mat m) {
		for (int dz = -2; dz <= 2; dz++) {
			for (int dx = -2; dx <= 2; dx++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d <= rad - 0.4 || d <= rad + 0.3 && t.r.next() < 0.6) t.add(cx + dx, y, cz + dz, m, 0);
			}
		}
	}

	/** 幼木（高さ3〜4）。 */
	static void sapling(Tree t, Mat log, Mat leaf) {
		int top = t.r.range(1, 2);
		for (int y = 0; y <= top; y++) t.add(0, y, 0, log, 0);
		t.add(0, top + 1, 0, leaf, 0);
		t.add(0, top + 2, 0, leaf, 0);
		for (int[] d : DIRS) {
			if (t.r.next() < 0.85) t.add(d[0], top + 1, d[1], leaf, 0);
			if (t.r.next() < 0.5) t.add(d[0], top, d[1], leaf, 0);
		}
	}

	/** 枯れ木。 */
	static void dead(Tree t) {
		Rng r = t.r;
		int h = r.range(2, 4);
		for (int y = 0; y < h; y++) t.add(0, y, 0, Mat.DEAD_LOG, 0);
		int d0 = r.range(0, 3);
		for (int k = 0, n = r.range(1, 2); k < n; k++) {
			int[] d = DIRS[(d0 + k * 2 + (k > 0 ? r.range(0, 1) : 0)) % 4];
			t.branch(Math.max(1, h - 1 - k), d[0], d[1], r.range(1, 2), 1, Mat.DEAD_LOG);
		}
	}

	private static void tree(Work w, int cx, int cz) {
		Rng r = new Rng(cx, cz, 1);
		int x = cx * TREE_CELL + r.range(0, TREE_CELL - 1), z = cz * TREE_CELL + r.range(0, TREE_CELL - 1);
		double roll = r.next();
		int region = region(x, z);
		double patch = smooth(0.34, 0.66, noise(x, z, 90, 1) * 0.68 + noise(x, z, 27, 2) * 0.32);
		double most = region == YAN ? 0.85 : region == LOESS_R ? 0.2 : region == GOBI ? 0.004 : 0.02;
		if (roll >= most) return;
		GwData.Grid g = GwData.grid();
		if (w.allow(x, z) < 2) return;
		int cls = g.cls(x, z);
		if (cls == GwData.ROCK || slope(x, z) > 40) return;
		double relief = relief(x, z), valley = smooth(1, 9, -relief), ridge = smooth(2, 12, relief);
		double p;
		switch (region) {
			case YAN -> p = (0.3 * patch + 0.55 * valley * (0.4 + 0.6 * patch)) * (1 - 0.88 * ridge) * (cls == GwData.DRY || cls == GwData.SAND ? 0.3 : 1);
			case LOESS_R -> p = 0.2 * valley * patch + 0.004;
			case GOBI -> p = 0.003 * patch;
			default -> p = 0.02 * patch;
		}
		if (roll >= p) return;
		Tree t = new Tree(x, g.surfaceY(x, z) + 1, z, r);
		if (region == ARID || region == STEPPE || region == GOBI) {
			dead(t);
			t.emit(w, false);
			return;
		}
		double kind = r.next(), size = r.next();
		// 松は尾根寄り、白樺は谷寄り（まとまって生える）
		double pines = noise(x, z, 55, 3) + ridge * 0.3;
		int h = size < 0.25 ? 5 : size < 0.55 ? 6 : size < 0.85 ? 7 : 8;
		if (ridge > 0.5) h = Math.min(h, 6);
		if (region == LOESS_R) h = Math.min(h, 6);
		if (size < 0.14) sapling(t, Mat.OAK_LOG, Mat.OAK_LEAVES);
		else if (pines > 0.62 && kind < 0.85) pine(t, h);
		else if (valley > 0.3 && noise(x, z, 40, 4) > 0.68 && kind < 0.6) broadleaf(t, h, Mat.BIRCH_LOG, Mat.BIRCH_LEAVES);
		else broadleaf(t, h, Mat.OAK_LOG, kind < 0.16 ? Mat.DARK_LEAVES : Mat.OAK_LEAVES);
		t.emit(w, true);
	}

	/** 低木。どの列もその列の地面の上に置くので浮かない。 */
	private static void shrub(Work w, int cx, int cz) {
		Rng r = new Rng(cx, cz, 2);
		int x = cx * SHRUB_CELL + r.range(0, SHRUB_CELL - 1), z = cz * SHRUB_CELL + r.range(0, SHRUB_CELL - 1);
		double roll = r.next();
		if (roll >= 0.6) return;
		GwData.Grid g = GwData.grid();
		if (w.allow(x, z) < 1) return;
		int region = region(x, z), cls = g.cls(x, z);
		double patch = smooth(0.36, 0.72, noise(x, z, 60, 5) * 0.65 + noise(x, z, 17, 6) * 0.35);
		if (region == GOBI || region == ARID || region == STEPPE) {
			// 枯れた茂み（タマリスクなど）
			if (roll < (region == GOBI ? 0.006 : 0.012) * patch) {
				ground(w, x, z, Mat.DRY_ROOTS);
				if (r.next() < 0.5) ground(w, x + r.range(-1, 1), z, Mat.DRY_ROOTS);
			}
			return;
		}
		boolean steep = cls == GwData.ROCK || slope(x, z) > 40;
		double p;
		if (region == LOESS_R) p = 0.07 * patch + 0.004;
		else {
			double relief = relief(x, z);
			p = 0.04 + 0.36 * patch + 0.16 * smooth(2, 12, relief) * patch;
			if (steep) p *= cls == GwData.ROCK ? 0.35 : 0.6;
		}
		if (roll >= p) return;
		double k = r.next();
		Mat m = k < 0.55 ? Mat.OAK_LEAVES : k < 0.82 ? Mat.AZALEA_LEAVES : k < 0.97 ? Mat.DARK_LEAVES : Mat.FLOWER_LEAVES;
		int size = r.range(1, 3), d0 = r.range(0, 3);
		ground(w, x, z, m);
		for (int i = 1; i < size; i++) {
			int[] d = DIRS[(d0 + i) % 4];
			ground(w, x + d[0], z + d[1], m);
		}
		if (size >= 2 && r.next() < 0.3 && w.allow(x, z) >= 1) w.add(new Block(x, g.surfaceY(x, z) + 2, z, m, 0));
	}

	private static void ground(Work w, int x, int z, Mat m) {
		if (w.allow(x, z) < 1) return;
		w.add(new Block(x, GwData.grid().surfaceY(x, z) + 1, z, m, 0));
	}

	/** 草・花・落ち葉（1列ぶん）。 */
	private static void flora(Work w, int x, int z) {
		GwData.Grid g = GwData.grid();
		double roll = GwData.rand(x, 3001, z);
		if (roll >= 0.6 || w.allow(x, z) < 2) return;
		int cls = g.cls(x, z), y = g.surfaceY(x, z) + 1;
		if (cls == GwData.ROCK || w.blocks.containsKey(key(x, y, z)) || slope(x, z) > 40) return;
		int region = region(x, z);
		double patch = smooth(0.32, 0.7, noise(x, z, 34, 7) * 0.6 + noise(x, z, 9, 8) * 0.4);
		double k = GwData.rand(x, 3002, z);
		boolean dry = cls == GwData.DRY || cls == GwData.LOESS || cls == GwData.SAND;
		Mat m = null;
		int data = 0;
		if (region == GOBI) {
			if (roll < 0.004 * patch) m = k < 0.4 ? Mat.DEAD_BUSH : Mat.SHORT_DRY_GRASS;
		} else if (region == ARID || region == STEPPE) {
			if (roll < (region == STEPPE ? 0.22 : 0.11) * patch) m = k < 0.68 ? Mat.SHORT_DRY_GRASS : k < 0.96 ? Mat.TALL_DRY_GRASS : Mat.DEAD_BUSH;
		} else if (region == LOESS_R || dry) {
			if (roll < 0.2 * patch) m = k < 0.45 ? Mat.SHORT_DRY_GRASS : k < 0.72 ? Mat.TALL_DRY_GRASS : k < 0.9 ? Mat.SHORT_GRASS : k < 0.93 ? Mat.DEAD_BUSH : Mat.BUSH;
		} else {
			// 木の下は落ち葉とシダ
			boolean shade = false;
			for (int h = 2; h <= 9 && !shade; h++) {
				Block b = w.blocks.get(key(x, y + h, z));
				shade = b != null && b.mat.leaves() && b.mat != Mat.PINE_LEAVES;
			}
			double meadow = noise(x, z, 14, 9);
			if (shade && roll < 0.4) {
				m = k < 0.72 ? Mat.LEAF_LITTER : k < 0.92 ? Mat.FERN : Mat.LARGE_FERN;
				if (m == Mat.LEAF_LITTER) data = GwData.hash(x, 3003, z) % 16;
			} else if (roll < 0.04 + 0.42 * patch) {
				if (meadow > 0.74 && k < 0.14) {
					double c = noise(x, z, 23, 10);
					m = c < 0.3 ? Mat.OXEYE : c < 0.45 ? Mat.DANDELION : c < 0.55 ? Mat.AZURE_BLUET : c < 0.66 ? Mat.CORNFLOWER : c < 0.72 ? Mat.ALLIUM : Mat.WILDFLOWERS;
					if (m == Mat.WILDFLOWERS) data = GwData.hash(x, 3003, z) % 16;
				} else m = k < 0.74 ? Mat.SHORT_GRASS : k < 0.83 ? Mat.TALL_GRASS : k < 0.93 ? Mat.FERN : k < 0.995 ? Mat.BUSH : Mat.FIREFLY_BUSH;
			}
		}
		if (m == null) return;
		if (m.tall()) {
			if (w.blocks.containsKey(key(x, y + 1, z))) return;
			w.add(new Block(x, y + 1, z, m, 1));
		}
		w.add(new Block(x, y, z, m, data));
	}

	/** 範囲 [x0,x1]×[z0,z1]（両端含む）に入る草木を出す。 */
	public static void plan(int x0, int z0, int x1, int z1, Out out) {
		Work w = new Work(x0, z0, x1, z1);
		for (int cz = Math.floorDiv(z0 - REACH, TREE_CELL); cz <= Math.floorDiv(z1 + REACH, TREE_CELL); cz++) {
			for (int cx = Math.floorDiv(x0 - REACH, TREE_CELL); cx <= Math.floorDiv(x1 + REACH, TREE_CELL); cx++) tree(w, cx, cz);
		}
		for (int cz = Math.floorDiv(z0 - 2, SHRUB_CELL); cz <= Math.floorDiv(z1 + 2, SHRUB_CELL); cz++) {
			for (int cx = Math.floorDiv(x0 - 2, SHRUB_CELL); cx <= Math.floorDiv(x1 + 2, SHRUB_CELL); cx++) shrub(w, cx, cz);
		}
		for (int z = z0; z <= z1; z++) {
			for (int x = x0; x <= x1; x++) flora(w, x, z);
		}
		for (Block b : w.blocks.values()) out.put(b.x, b.y, b.z, b.mat, b.data);
	}

	/** 確認用: 木を1本だけ（地形なし）。kind: 0広葉 1松 2幼木 3枯れ木 4白樺。 */
	public static void sample(int kind, int h, int seed, Out out) {
		Tree t = new Tree(0, 0, 0, new Rng(seed, seed * 31, 1));
		switch (kind) {
			case 0 -> broadleaf(t, h, Mat.OAK_LOG, Mat.OAK_LEAVES);
			case 1 -> pine(t, h);
			case 2 -> sapling(t, Mat.OAK_LOG, Mat.OAK_LEAVES);
			case 3 -> dead(t);
			default -> broadleaf(t, h, Mat.BIRCH_LOG, Mat.BIRCH_LEAVES);
		}
		for (Block b : t.parts.values()) out.put(b.x, b.y, b.z, b.mat, b.data);
	}
}
