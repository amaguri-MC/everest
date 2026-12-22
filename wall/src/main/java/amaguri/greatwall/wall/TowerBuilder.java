package amaguri.greatwall.wall;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk.Form;
import amaguri.greatwall.wall.Blk.Mat;

/** 敵楼・烽火台の形。種類・大きさ・窓の数・崩れ方は番号から決まる。 */
final class TowerBuilder {
	private TowerBuilder() {}

	/** 道の片側に空ける幅。 */
	static final double WAY = 1.95;

	static Tower build(WallPlan p, GwRoute.Tower t) {
		int y = (int) Math.rint(p.prof.deck[t.s()]);
		double q = GwData.rand(t.no(), 1, 0);
		double[] u = snap(t.dx(), t.dz());
		Tower w;
		if (t.style() == GwRoute.EARTH) {
			w = new Tower(p, t.x(), t.z(), u[0], u[1], y, 13, t.ruin(), 2);
			w.style = 5 + (int) (q * 3);
			if (w.style == 5) beacon(w, t);
			else if (w.style == 6) earthPlatform(w, t);
			else earthFort(w, t);
		} else {
			boolean ruined = t.style() == GwRoute.RUIN;
			double ruin = ruined ? Math.max(0.25, t.ruin()) : t.ruin() * 0.3;
			w = new Tower(p, t.x(), t.z(), u[0], u[1], y, 8, ruin, p.tan(t.s()) ? 1 : 0);
			w.style = ruined ? (q < 0.7 ? 1 : 3) : t.no() % 4 == 3 ? 3 : t.no() % 4 == 1 ? 2 : 1;
			if (w.style == 3) platform(w, t);
			else hollow(w, t, w.style == 2);
			if (ruined) erode(w, t);
		}
		w.settle();
		sign(p, w, t);
		return w;
	}

	/** 東西南北に近い向き（14度以内）はそろえる。壁面の細かい段が消えて真っすぐ見える。 */
	static double[] snap(double dx, double dz) {
		if (Math.abs(dz) < 0.242) return new double[]{Math.signum(dx), 0};
		if (Math.abs(dx) < 0.242) return new double[]{0, Math.signum(dz)};
		return new double[]{dx, dz};
	}

	private static int seg(double v, double half, int n) {
		double c = (v + half) / (2 * half) * n; // n 個の窓を等間隔に
		return Math.abs(c - Math.floor(c) - 0.5) * 2 * half / n <= 0.62 ? (int) c : -1;
	}

	/** 中空の敵楼。壁の上に1階、前後にアーチの入口、左右に窓、屋上に狭間。house=屋上に瓦屋根の小屋。 */
	private static void hollow(Tower w, GwRoute.Tower t, boolean house) {
		double q = GwData.rand(t.no(), 2, 0);
		double ha = q < 0.35 ? 5.0 : q < 0.75 ? 5.5 : 6.0, hv = GwData.rand(t.no(), 3, 0) < 0.6 ? 5.5 : 5.0;
		int win = ha > 5.9 ? 4 : 3, f = w.floor, up = f + (GwData.rand(t.no(), 4, 0) < 0.3 ? 6 : 5), roof = up + 1;
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), v = w.v(i), e = Math.min(ha - Math.abs(a), hv - Math.abs(v)), r = w.near[i];
			if (e < -1.05) continue;
			if (e < 0) { // 外へ少し張り出す基壇と軒の帯
				w.mass(i, f - 4);
				w.set(i, up, Blk.of(w.accent(), Form.SLAB_TOP, 0));
				continue;
			}
			w.mass(i, f);
			w.full(i, f - 1, WallMat.floor(w.x(i), w.z(i), w.ruin, w.kind == 1, true));
			boolean ring = e < w.cs;
			for (int y = f; y < up; y++) {
				if (!ring) {
					w.set(i, y, Blk.AIR);
					continue;
				}
				boolean open = r < 2.0 && y < f + 3 || r < 1.1 && y < f + 4;
				boolean flank = hv - Math.abs(v) <= ha - Math.abs(a); // 左右の壁
				if (!open && y >= f + 1 && y <= f + 2 && e < w.cs) {
					if (flank) open = Math.abs(a) < ha - 1.3 && seg(a, ha - 0.8, win) >= 0;
					else open = Math.abs(Math.abs(v) - hv * 0.62) < 0.6 && r > 2.6;
				}
				if (open) w.set(i, y, Blk.AIR);
				else w.brick(i, y);
			}
			// 天井を支える柱
			if (!ring && r > 2.3 && Math.abs(Math.abs(a) - 2.1) < 0.6 && Math.abs(Math.abs(v) - 2.9) < 0.6) for (int y = f; y < up; y++) w.brick(i, y);
			w.full(i, up, ring ? w.accent() : WallMat.brick(w.x(i), up, w.z(i), w.ruin, w.kind == 1));
			for (int y = roof; y < roof + 3; y++) w.set(i, y, Blk.AIR);
			if (ring) merlon(w, i, a, v, ha, hv, roof);
		}
		if (house) house(w, 0, 0, 3.1, 2.2, roof, 3);
		ladder(w, f, up, house);
	}

	/** 屋上・床のふちの狭間。 */
	static void merlon(Tower w, int i, double a, double v, double ha, double hv, int y) {
		double along = hv - Math.abs(v) <= ha - Math.abs(a) ? a : v, half = hv - Math.abs(v) <= ha - Math.abs(a) ? ha : hv;
		double k = (along + half) / 3.0;
		w.brick(i, y);
		boolean corner = half - Math.abs(along) < 1.3;
		if (corner || k - Math.floor(k) > 0.36) w.brick(i, y + 1);
	}

	/** 瓦屋根の小屋。(ca,cv)=中心, 戸は道の側か a の両端。 */
	static void house(Tower w, double ca, double cv, double ha, double hv, int y, int h) {
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i) - ca, v = w.v(i) - cv, e = Math.min(ha - Math.abs(a), hv - Math.abs(v));
			if (Math.abs(a) > ha + 1 || Math.abs(v) > hv + 1.1) continue;
			if (e >= 0) {
				boolean ring = e < w.cs, end = ha - Math.abs(a) < hv - Math.abs(v);
				for (int k = 0; k < h; k++) {
					boolean door = cv == 0 ? end && Math.abs(v) < 0.8 && k < 2 : !end && v * cv < 0 && Math.abs(a) < 0.8 && k < 2;
					boolean window = !end && k == 1 && Math.abs(Math.abs(a) - 1.9) < 0.55 && !door;
					if (!ring || door) w.set(i, y + k, Blk.AIR);
					else if (window) w.full(i, y + k, Mat.DARK_OAK_PLANKS);
					else if (k == h - 1) w.full(i, y + k, Mat.RED_TERRACOTTA);
					else w.brick(i, y + k);
				}
			}
			double rise = (hv + 1.1 - Math.abs(v)) * 0.8 + 0.3;
			w.pile(i, y + h, y + h + rise, Mat.DEEPSLATE_TILES);
			if (e < -0.2 && Math.abs(v) > hv) w.set(i, y + h, Blk.of(Mat.DEEPSLATE_TILES, Form.SLAB_BOTTOM, 0));
		}
	}

	/** 屋上へのはしご。入口と窓を避けた隅の柱に付ける。 */
	private static void ladder(Tower w, int f, int up, boolean house) {
		int best = -1, dir = 0;
		double score = -1;
		for (int i = 0; i < w.size(); i++) {
			if (w.near[i] < WAY + 0.2 || w.get(i, f) != Blk.AIR || w.get(i, f + 1) != Blk.AIR || w.massOf(i) != f) continue;
			double a = Math.abs(w.a(i)), v = Math.abs(w.v(i));
			if (house && a < 4.2 && v < 3.4) continue;
			for (int d = 0; d < 4; d++) {
				int j = w.side(i, d);
				if (j < 0) continue;
				boolean ok = true;
				for (int y = f; y <= up; y++) ok &= w.solid(j, y);
				if (ok && a + v + (w.v(i) < 0 ? 0.3 : 0) > score) {
					score = a + v + (w.v(i) < 0 ? 0.3 : 0);
					best = i;
					dir = d ^ 1;
				}
			}
		}
		if (best >= 0) for (int y = f; y <= up; y++) w.set(best, y, Blk.of(Mat.LADDER, Form.LADDER, dir));
	}

	/** 屋根の無い広い台（戦台）。外側に瓦屋根の番小屋。 */
	private static void platform(Tower w, GwRoute.Tower t) {
		double ha = 5.5, hv = 6.3;
		int f = w.floor;
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), v = w.v(i), e = Math.min(ha - Math.abs(a), hv - Math.abs(v)), r = w.near[i];
			if (e < -1.05) continue;
			if (e < 0) {
				w.mass(i, f - 3);
				continue;
			}
			w.mass(i, f);
			w.full(i, f - 1, WallMat.floor(w.x(i), w.z(i), w.ruin, w.kind == 1, true));
			for (int y = f; y < f + 4; y++) w.set(i, y, Blk.AIR);
			if (e < w.cs && r > 2.4) merlon(w, i, a, v, ha, hv, f);
		}
		house(w, 0, 4.2, 3.3, 1.75, f, 3);
		for (int i = 0; i < w.size(); i++) if (w.near[i] < WAY && Math.abs(w.a(i)) < ha) for (int y = f; y < f + 4; y++) w.set(i, y, Blk.AIR); // 軒は道にかけない
	}

	/** 崩す: 一方の角ほど低く。天井は穴だらけになり、支えの無い所は落ちる。 */
	private static void erode(Tower w, GwRoute.Tower t) {
		double phi = GwData.rand(t.no(), 5, 0) * 2 * Math.PI, cp = Math.cos(phi), sp = Math.sin(phi);
		int f = w.floor;
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), v = w.v(i), n = WallMat.noise(a / 2.2, t.no(), v / 2.2, 11);
			double side = WallMat.clamp((a * cp + v * sp) / 13 + 0.5);
			double keep = 10.5 - w.ruin * (3 + 13 * side) + (n - 0.5) * 5 * (0.3 + w.ruin);
			if (keep < 0.6) keep = n > 0.5 ? 1 : 0;
			for (int y = f; y < f + Tower.UP - 1; y++) {
				int b = w.get(i, y);
				if (b <= 0) continue;
				if (y >= f + keep) w.set(i, y, Blk.AIR);
				else if (y == f + 5 && w.ruin > 0.35 && n > 1.1 - 0.75 * w.ruin) w.set(i, y, Blk.AIR);
			}
			// 床のすみに瓦礫と草
			if (w.massOf(i) == f && w.get(i, f) == Blk.AIR && w.near[i] > WAY + 0.3) {
				double q = GwData.rand(w.x(i), 31, w.z(i)) - 0.35 * side * w.ruin;
				if (q < 0.1) w.full(i, f, WallMat.rubble(w.x(i), f, w.z(i), w.kind == 1));
				else if (q < 0.2) w.set(i, f, Blk.of(Mat.COBBLESTONE, Form.SLAB_BOTTOM, 0));
				else if (q < 0.45 && w.ruin > 0.4) {
					w.full(i, f - 1, Mat.GRASS_BLOCK);
					w.full(i, f, Mat.SHORT_GRASS);
				}
			}
		}
	}

	private static double lump(Tower w, int i, int seed) {
		return WallMat.noise(w.x(i) / 3.0, 0, w.z(i) / 3.0, seed) - 0.5;
	}

	/** 道の外側に立つ烽火台。上が細い四角い土の山。 */
	private static void beacon(Tower w, GwRoute.Tower t) {
		double top = 8.5 - 4 * w.ruin, half = 4.4;
		for (int i = 0; i < w.size(); i++) {
			double a = Math.abs(w.a(i)), v = Math.abs(w.v(i) - 7.3), m = Math.max(a, v) + 0.18 * Math.min(a, v) * (0.4 + w.ruin);
			double n = lump(w, i, 12), h = (half - m) / 0.24 + n * (1.5 + 5 * w.ruin);
			if (m > half + 3) continue;
			double y = m < half ? Math.min(top + n * 2.5 * (0.3 + w.ruin), h) : -(m - half) / 0.22;
			if (w.near[i] < 2.7) continue;
			earthTo(w, i, w.floor + y);
		}
	}

	/** 高さ top（0.5 刻み）の土の列。 */
	private static void earthTo(Tower w, int i, double top) {
		int f = w.floor, y = (int) Math.floor(top);
		w.mass(i, Math.min(y, f));
		for (int k = f - 1; k < y; k++) w.full(i, k, WallMat.earth(w.x(i), k, w.z(i)));
		if (top - y >= 0.5 && y >= f) w.set(i, y, Blk.of(WallMat.earth(w.x(i), y, w.z(i)), Form.SLAB_BOTTOM, 0));
	}

	/** 壁が四角く広がった土の台。まわりに崩れ残りの低い土塁。 */
	private static void earthPlatform(Tower w, GwRoute.Tower t) {
		double half = 6.2;
		for (int i = 0; i < w.size(); i++) {
			double a = Math.abs(w.a(i)), v = Math.abs(w.v(i)), m = Math.max(a, v) + 0.12 * Math.min(a, v), n = lump(w, i, 13), r = w.near[i];
			if (m > half + 2.5) continue;
			if (m > half) {
				if (r > EDGE) earthTo(w, i, w.floor - (m - half) / 0.25 + n);
				continue;
			}
			double y = 0;
			if (half - m < 1.9 && r > EDGE) y = Math.max(0, (half - m < 1.3 ? 3.2 : 1.6) * (1 - 0.8 * w.ruin) + n * (2 + 4 * w.ruin));
			earthTo(w, i, w.floor + y);
			if (y == 0) w.full(i, w.floor - 1, WallMat.earthFloor(w.x(i), w.z(i), true));
		}
	}

	private static final double EDGE = 2.6;

	/** 道が切り通しで抜ける大きな土の墩台。 */
	private static void earthFort(Tower w, GwRoute.Tower t) {
		double half = 6.6, top = 7.5 - 3.5 * w.ruin;
		for (int i = 0; i < w.size(); i++) {
			double a = Math.abs(w.a(i)), v = Math.abs(w.v(i)), m = Math.max(a, v) + 0.15 * Math.min(a, v), n = lump(w, i, 14), r = w.near[i];
			if (m > half + 2.5) continue;
			if (m > half) {
				if (r > EDGE) earthTo(w, i, w.floor - (m - half) / 0.25);
				continue;
			}
			double y = Math.min(top + n * (1.5 + 4 * w.ruin), (half - m) / 0.22 + n * 2);
			y = r < 2.1 ? 0 : Math.max(0, Math.min(y, (r - 1.9) * 4.5)); // 切り通しの壁は少し開く
			earthTo(w, i, w.floor + y);
			if (y < 0.5) w.full(i, w.floor - 1, WallMat.earthFloor(w.x(i), w.z(i), true));
		}
	}

	/** 入口の手前、道の脇の床に番号の立て札。 */
	private static void sign(WallPlan p, Tower w, GwRoute.Tower t) {
		int best = -1;
		double bs = 1e9;
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), r = w.near[i];
			if (r < 1.75 || r > 2.1 || a > -2 || a < -10) continue;
			if (w.get(i, w.floor) != -1) continue; // 塔の外
			double s = p.route.nearest(w.x(i) + 0.5, w.z(i) + 0.5, 12).s(); // まわりも平らな所だけ（段差を作らない）
			if (Math.abs(p.deck(s - 3) - w.floor) > 0.01 || Math.abs(p.deck(s) - w.floor) > 0.01) continue;
			double q = Math.abs(a + 7) + (w.v(i) > 0 ? 0.4 : 0);
			if (q < bs) {
				bs = q;
				best = i;
			}
		}
		if (best < 0) return;
		int rot = Math.floorMod((int) Math.round(Math.atan2(w.dx, -w.dz) / (2 * Math.PI) * 16), 16); // 東から来る人の方を向く
		w.full(best, w.floor - 1, w.kind == 2 ? Mat.PACKED_MUD : w.kind == 1 ? Mat.SANDSTONE : Mat.POLISHED_ANDESITE);
		w.set(best, w.floor, Blk.of(Mat.SIGN, Form.SIGN, rot));
		w.sign = new WallPlan.Sign(w.x(best), w.floor, w.z(best), "第" + t.no() + "楼");
	}
}
