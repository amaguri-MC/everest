package amaguri.greatwall.wall;

import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk.Form;
import amaguri.greatwall.wall.Blk.Mat;

import java.util.ArrayList;
import java.util.List;

/** 名所の目印: 山海関の門楼、嘉峪関の楼、鎮北台。番号の塔の列とは別。 */
record Landmark(String id, int s, int half) {
	/** 名所の区間の中で、番号の塔から離れたレンガの壁の所を選ぶ。 */
	static List<Landmark> choose(GwRoute r) {
		List<Landmark> l = new ArrayList<>();
		for (GwRoute.Segment g : r.segments) {
			int half = switch (g.id()) {
				case "shanhai_gate", "jiayu_fort" -> 9;
				case "zhenbeitai" -> 6;
				default -> 0;
			};
			if (half == 0) continue;
			int best = -1;
			double bs = -1e9;
			for (int s = g.s0() + 14; s < g.s1() - 14; s++) {
				if (r.style[s] != GwRoute.BRICK) continue;
				double d = 1e9, bend = 0;
				for (GwRoute.Tower t : r.towers) d = Math.min(d, Math.abs(t.s() - s));
				if (d < half + 14) continue;
				for (int k = -half - 2; k <= half + 2; k++) {
					double ax = r.x[s + 3] - r.x[s - 3], az = r.z[s + 3] - r.z[s - 3], q = Math.hypot(ax, az);
					bend = Math.max(bend, Math.abs((r.x[s + k] - r.x[s]) * az - (r.z[s + k] - r.z[s]) * ax) / q);
				}
				double sc = -Math.abs(s - (g.s0() + g.s1()) / 2.0) / 100 - 6 * bend;
				if (sc > bs) {
					bs = sc;
					best = s;
				}
			}
			if (best >= 0) l.add(new Landmark(g.id(), best, half));
		}
		return l;
	}

	double dx(GwRoute r) {
		return (r.x[s + 3] - r.x[s - 3]) / Math.hypot(r.x[s + 3] - r.x[s - 3], r.z[s + 3] - r.z[s - 3]);
	}

	double dz(GwRoute r) {
		return (r.z[s + 3] - r.z[s - 3]) / Math.hypot(r.x[s + 3] - r.x[s - 3], r.z[s + 3] - r.z[s - 3]);
	}

	Tower build(WallPlan p) {
		GwRoute r = p.route;
		double[] u = TowerBuilder.snap(dx(r), dz(r));
		int y = (int) Math.rint(p.prof.deck[s]);
		Tower w = new Tower(p, r.x[s], r.z[s], u[0], u[1], y, id.equals("zhenbeitai") ? 27 : 12, 0, id.equals("jiayu_fort") ? 1 : 0);
		w.style = 10;
		switch (id) {
			case "shanhai_gate" -> gate(w, p);
			case "jiayu_fort" -> hall(w, p);
			default -> steps(w);
		}
		w.settle();
		return w;
	}

	/** 門の台: 壁を広げた台と狭間。下に南北に抜けるアーチの門。 */
	private static void base(Tower w, WallPlan p, double ha, double hv) {
		int f = w.floor;
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), v = w.v(i), e = Math.min(ha - Math.abs(a), hv - Math.abs(v)), r = w.near[i];
			if (e < -1.05) continue;
			if (e < 0) {
				w.mass(i, f - 4);
				if (r > 3.8) w.set(i, f - 1, Blk.of(w.accent(), Form.SLAB_TOP, 0));
				continue;
			}
			w.mass(i, f);
			w.full(i, f - 1, WallMat.floor(w.x(i), w.z(i), 0, w.kind == 1, true));
			for (int y = f; y < f + 5; y++) w.set(i, y, Blk.AIR);
			if (e < w.cs && r > 2.4) TowerBuilder.merlon(w, i, a, v, ha, hv, f);
		}
	}

	/** 寄棟の瓦屋根。inner より内側には置かない（下の階の軒）。隅は少し反る。 */
	private static void roof(Tower w, double ha, double hv, double y, double slope, double inA, double inV, double max) {
		for (int i = 0; i < w.size(); i++) {
			double a = Math.abs(w.a(i)), v = Math.abs(w.v(i)), e = Math.min(ha - a, hv - v);
			if (e < 0 || a < inA && v < inV) continue;
			double up = Math.min(max, e * slope) + (ha - a < 1.6 && hv - v < 1.6 ? 0.5 : 0);
			w.pile(i, (int) Math.floor(y), y + 0.5 + up, Mat.DEEPSLATE_TILES);
		}
	}

	/** 1階分の壁。open=道を通す, pillars=赤い柱の間を木の壁にする。 */
	private static void storey(Tower w, double ha, double hv, int y, int h, boolean way, boolean pillars) {
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), v = w.v(i), e = Math.min(ha - Math.abs(a), hv - Math.abs(v)), r = w.near[i];
			if (e < 0) continue;
			boolean ring = e < w.cs, flank = hv - Math.abs(v) <= ha - Math.abs(a);
			double along = flank ? a : v, half = flank ? ha : hv, k = (along + half) / 2.6;
			boolean post = half - Math.abs(along) < 1.2 || k - Math.floor(k) < 0.4;
			for (int j = 0; j < h; j++) {
				if (!ring || way && (r < 2.0 && j < 3 || r < 1.1 && j < 4)) w.set(i, y + j, Blk.AIR);
				else if (j == h - 1) w.full(i, y + j, pillars ? Mat.GREEN_TERRACOTTA : Mat.RED_TERRACOTTA);
				else if (pillars) w.full(i, y + j, post ? Mat.RED_TERRACOTTA : j == 0 ? Mat.MUD_BRICKS : Mat.DARK_OAK_PLANKS);
				else if (!post && j >= 1 && j <= 2) w.full(i, y + j, Mat.RED_TERRACOTTA);
				else w.brick(i, y + j);
			}
			if (!ring) w.full(i, y + h - 1, Mat.SPRUCE_PLANKS);
		}
	}

	/** 山海関「天下第一関」: レンガの箭楼。二層、赤い矢窓、重なる軒。 */
	private static void gate(Tower w, WallPlan p) {
		int f = w.floor;
		base(w, p, 9, 7.5);
		storey(w, 6.3, 4.4, f, 5, true, false);
		roof(w, 7.7, 5.8, f + 5, 0.5, 5.6, 3.7, 1.0);
		storey(w, 5.7, 3.8, f + 5, 5, false, false);
		roof(w, 7.3, 5.4, f + 10, 0.75, 0, 0, 4);
	}

	/** 嘉峪関の楼: 赤い柱の三層の楼。上ほど小さい。 */
	private static void hall(Tower w, WallPlan p) {
		int f = w.floor;
		base(w, p, 9, 7.5);
		storey(w, 6.4, 5.0, f, 5, true, true);
		roof(w, 7.8, 6.4, f + 5, 0.5, 5.3, 3.9, 1.0);
		storey(w, 5.4, 4.0, f + 5, 4, false, true);
		roof(w, 6.8, 5.4, f + 9, 0.5, 4.3, 2.9, 1.0);
		storey(w, 4.4, 3.0, f + 9, 4, false, true);
		roof(w, 5.9, 4.5, f + 13, 0.8, 0, 0, 4);
	}

	/** 鎮北台: 壁の外側に立つ四段の台。上ほど小さい。 */
	private static void steps(Tower w) {
		double[] half = {11, 8.3, 5.8, 3.4};
		int[] top = {4, 10, 15, 19};
		for (int i = 0; i < w.size(); i++) {
			double a = w.a(i), v = w.v(i) - 15, m = Math.max(Math.abs(a), Math.abs(v));
			if (w.near[i] < 4.2 || m > half[0] + 1) continue;
			w.mass(i, m > half[0] ? w.floor - 1 : w.floor);
			if (m > half[0]) continue;
			for (int k = 0; k < 4; k++) {
				if (m > half[k]) break;
				boolean ring = half[k] - m < w.cs;
				for (int y = k == 0 ? w.floor - 1 : w.floor + top[k - 1]; y < w.floor + top[k]; y++) w.brick(i, y);
				w.full(i, w.floor + top[k] - 1, ring ? Mat.POLISHED_ANDESITE : Mat.STONE_BRICKS);
				if (ring) TowerBuilder.merlon(w, i, a, v, half[k], half[k], w.floor + top[k]);
			}
		}
	}
}
