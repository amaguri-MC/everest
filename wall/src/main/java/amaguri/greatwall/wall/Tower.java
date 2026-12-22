package amaguri.greatwall.wall;

import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk.Form;
import amaguri.greatwall.wall.Blk.Mat;

import java.util.Arrays;

/** 塔1つ分のブロック。作った後は変えない。局所座標: a=進む向き, v=右(外側)が正。 */
final class Tower {
	static final int NONE = Integer.MIN_VALUE;
	/** 上の階の高さ。 */
	static final int UP = 40;

	final double cx, cz, dx, dz;
	/** 1ブロック厚の壁が隙間なくつながる幅。 */
	final double cs;
	final int floor, x0, z0, w;
	final double ruin;
	final int kind; // 0 レンガ 1 黄土色のレンガ 2 版築
	private final int[] cells; // [列][y-(floor-1)]  -1=触らない
	private final int[] mass; // 地面からこの高さの手前まで詰める
	final double[] near; // 列ごとの道までの距離
	WallPlan.Sign sign;
	int style;

	Tower(WallPlan plan, double cx, double cz, double dx, double dz, int floor, int reach, double ruin, int kind) {
		this.cx = cx;
		this.cz = cz;
		this.dx = dx;
		this.dz = dz;
		this.floor = floor;
		this.ruin = ruin;
		this.kind = kind;
		cs = Math.abs(dx) + Math.abs(dz);
		int r = (int) Math.ceil(reach * 1.4143);
		x0 = (int) Math.floor(cx) - r;
		z0 = (int) Math.floor(cz) - r;
		w = 2 * r + 1;
		cells = new int[w * w * UP];
		Arrays.fill(cells, -1);
		mass = new int[w * w];
		Arrays.fill(mass, NONE);
		near = new double[w * w];
		for (int i = 0; i < w * w; i++) {
			GwRoute.Hit h = plan.route.nearest(x0 + i % w + 0.5, z0 + i / w + 0.5, 12);
			near[i] = h == null ? 99 : h.dist();
		}
	}

	double a(int i) {
		return (x0 + i % w + 0.5 - cx) * dx + (z0 + i / w + 0.5 - cz) * dz;
	}

	double v(int i) {
		return -(x0 + i % w + 0.5 - cx) * dz + (z0 + i / w + 0.5 - cz) * dx;
	}

	int x(int i) {
		return x0 + i % w;
	}

	int z(int i) {
		return z0 + i / w;
	}

	int size() {
		return w * w;
	}

	void mass(int i, int top) {
		mass[i] = Math.max(mass[i], top);
	}

	int massOf(int i) {
		return mass[i];
	}

	void set(int i, int y, int b) {
		int k = y - floor + 1;
		if (k >= 0 && k < UP) cells[i * UP + k] = b;
	}

	int get(int i, int y) {
		int k = y - floor + 1;
		return k < 0 || k >= UP ? -1 : cells[i * UP + k];
	}

	/** レンガ（崩れ具合・産地に応じた材質）。 */
	void brick(int i, int y) {
		set(i, y, Blk.full(WallMat.brick(x(i), y, z(i), ruin, kind == 1)));
	}

	void full(int i, int y, Mat m) {
		set(i, y, Blk.full(m));
	}

	/** 高さ top（0.5 刻み）まで m を積む。 */
	void pile(int i, int y0, double top, Mat m) {
		int h2 = (int) Math.floor(top * 2 + 0.5);
		for (int y = y0; y < h2 >> 1; y++) set(i, y, Blk.full(m));
		if ((h2 & 1) == 1 && h2 >> 1 >= y0) set(i, h2 >> 1, Blk.of(m, Form.SLAB_BOTTOM, 0));
	}

	Mat accent() {
		return kind == 1 ? Mat.SANDSTONE : Mat.POLISHED_ANDESITE;
	}

	/** 東西南北の隣の列。外なら -1。 */
	int side(int i, int d) {
		int x = i % w + Blk.DX[d], z = i / w + Blk.DZ[d];
		return x < 0 || z < 0 || x >= w || z >= w ? -1 : z * w + x;
	}

	boolean solid(int i, int y) {
		int b = get(i, y);
		return b > 0 && !Blk.mat(b).soft();
	}

	/** 下から支えの無いかたまりを消す。支えを失ったはしごも消す。 */
	void settle() {
		boolean[] ok = new boolean[cells.length];
		int[] q = new int[cells.length];
		int t = 0;
		for (int i = 0; i < size(); i++) {
			for (int k = 0; k < 2; k++) {
				if (mass[i] >= floor + k && (k == 0 || solid(i, floor))) {
					ok[i * UP + k] = true;
					q[t++] = i * UP + k;
				}
			}
		}
		for (int h = 0; h < t; h++) {
			int i = q[h] / UP, y = q[h] % UP + floor - 1;
			for (int d = 0; d < 6; d++) {
				int j = d < 4 ? side(i, d) : i, yy = d == 4 ? y + 1 : d == 5 ? y - 1 : y, k = yy - floor + 1;
				if (j < 0 || k < 0 || k >= UP || ok[j * UP + k] || !solid(j, yy)) continue;
				ok[j * UP + k] = true;
				q[t++] = j * UP + k;
			}
		}
		for (int i = 0; i < size(); i++) {
			for (int k = 1; k < UP; k++) if (cells[i * UP + k] > 0 && !ok[i * UP + k] && !Blk.mat(cells[i * UP + k]).soft()) cells[i * UP + k] = Blk.AIR;
		}
		for (int i = 0; i < size(); i++) {
			for (int y = floor; y < floor + UP - 1; y++) {
				int b = get(i, y);
				if (b <= 0 || Blk.mat(b) != Mat.LADDER) continue;
				int back = side(i, Blk.dir(b) ^ 1);
				if (back < 0 || !solid(back, y)) set(i, y, Blk.AIR);
			}
		}
	}

	boolean covers(int x, int z) {
		int i = x - x0, j = z - z0;
		if (i < 0 || j < 0 || i >= w || j >= w) return false;
		int k = j * w + i;
		return mass[k] != NONE || cells[k * UP + 1] != -1;
	}

	void put(WallPlan.Col c, WallPlan p) {
		int lx = c.x - x0, lz = c.z - z0;
		if (lx < 0 || lz < 0 || lx >= w || lz >= w) return;
		int i = lz * w + lx, m = mass[i];
		if (m != NONE) {
			int cut = c.base + 2;
			for (int y = c.base; y < m; y++) {
				if (kind == 2) c.set(y, Blk.full(WallMat.earth(c.x, y, c.z)));
				else c.set(y, Blk.full(y < Math.min(cut, floor - 3) ? WallMat.cutStone(c.x, y, c.z, ruin, kind == 1) : WallMat.brick(c.x, y, c.z, ruin, kind == 1)));
			}
		}
		for (int k = 0; k < UP; k++) {
			int b = cells[i * UP + k], y = floor - 1 + k;
			if (b < 0) continue;
			if (y < c.base) c.dig(y); // 部屋に食い込んだ地面だけどける
			c.set(y, b);
		}
	}
}
