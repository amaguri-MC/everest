import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk;
import amaguri.greatwall.wall.WallPlan;

import java.util.HashMap;
import java.util.TreeMap;

/** 実データの全数検査: 模擬歩行・浮き・チャンク境界・速さ。 */
public final class WallCheck {
	static final double W = 0.3, HT = 1.8, E = 1e-6;
	static World w;

	static boolean hit(double x, double y, double z) {
		int x0 = fl(2 * (x - W) + E), x1 = fl(2 * (x + W) - E), z0 = fl(2 * (z - W) + E), z1 = fl(2 * (z + W) - E);
		for (int i = x0; i <= x1; i++) for (int j = z0; j <= z1; j++) for (int k = fl(2 * y + E); k <= fl(2 * (y + HT) - E); k++) if (w.solid2(i, k, j)) return true;
		return false;
	}

	static int fl(double v) {
		return (int) Math.floor(v);
	}

	static double px, py, pz;

	/** 水平に動く。塞がれたら 0.5 まで足を上げる（ジャンプ無し）。 */
	static void move(double dx, double dz) {
		double bx = px, bz = pz, by = py, bd = -1;
		for (double up = 0; up <= 0.5; up += 0.5) {
			if (up > 0 && hit(px, py + up, pz)) break;
			double y = py + up, x = px, z = pz;
			boolean xf = Math.abs(dx) >= Math.abs(dz);
			if (xf && !hit(x + dx, y, z)) x += dx;
			if (!hit(x, y, z + dz)) z += dz;
			if (!xf && !hit(x + dx, y, z)) x += dx;
			double d = Math.hypot(x - px, z - pz);
			if (d > bd + 1e-9) {
				bd = d;
				bx = x;
				bz = z;
				by = y;
			}
		}
		px = bx;
		pz = bz;
		py = by;
	}

	public static void main(String[] a) {
		long t0 = System.nanoTime();
		w = new World();
		GwRoute r = w.plan_route();
		System.out.printf("計画を作る: %.0f ms%n", (System.nanoTime() - t0) / 1e6);
		int bad = 0;
		for (int dir = 1; dir >= -1; dir -= 2) for (double off : new double[]{-1, 0, 1}) bad += walk(r, dir, off);
		System.out.println("歩行の失敗 " + bad);
		double lo = 0, hi = 0;
		for (int i = 0; i < r.n; i++) {
			lo = Math.min(lo, w.plan.deck(i) - r.deck[i]);
			hi = Math.max(hi, w.plan.deck(i) - r.deck[i]);
		}
		System.out.printf("route.deck との差 %.1f〜%.1f%n", lo, hi);
		solid(r);
		speed(r);
	}

	static int walk(GwRoute r, int dir, double off) {
		int n = r.n, i = dir > 0 ? 1 : n - 2, bad = 0, still = 0;
		double maxDrop = 0, maxDev = 0;
		long ticks = 0;
		TreeMap<Integer, String> where = new TreeMap<>();
		double[] p = pt(r, i, off);
		px = p[0];
		pz = p[1];
		py = Math.floor(r.deck[i]) + 8;
		while (!hit(px, py - 0.5, pz)) py -= 0.5;
		py = Math.rint(py * 2) / 2;
		while (dir > 0 ? i < n - 2 : i > 1) {
			double[] q = pt(r, i, off);
			double dx = q[0] - px, dz = q[1] - pz, d = Math.hypot(dx, dz);
			if (d < 0.5) {
				i += dir;
				still = 0;
				continue;
			}
			double v = Math.min(0.2158, d);
			move(dx / d * v, dz / d * v);
			double y = py;
			while (!hit(px, py - 0.5, pz)) py -= 0.5;
			py = Math.rint(py * 2) / 2;
			double drop = y - py;
			if (drop > 1 + E) {
				bad++;
				where.put(i, "落下" + drop);
			}
			maxDrop = Math.max(maxDrop, drop);
			maxDev = Math.max(maxDev, d);
			ticks++;
			if (++still > 40) {
				bad++;
				where.put(i, String.format("詰まり %.2f,%.2f,%.2f → %.2f,%.2f", px, py, pz, q[0], q[1]));
				i += 6 * dir;
				i = Math.max(1, Math.min(n - 2, i));
				p = pt(r, i, off);
				px = p[0];
				pz = p[1];
				py = Math.floor(r.deck[i]) + 8;
				while (hit(px, py, pz)) py += 0.5;
				while (!hit(px, py - 0.5, pz)) py -= 0.5;
				py = Math.rint(py * 2) / 2;
				still = 0;
			}
		}
		System.out.printf("%s 横%+.0f: %d tick (%.0f 分) 最大の下り段 %.1f 失敗 %d %s%n", dir > 0 ? "東→西" : "西→東", off, ticks, ticks / 1200.0, maxDrop, bad,
				where.toString().substring(0, Math.min(600, where.toString().length())));
		return bad;
	}

	static double[] pt(GwRoute r, int i, double off) {
		int a = Math.max(0, i - 2), b = Math.min(r.n - 1, i + 2);
		double x = r.x[b] - r.x[a], z = r.z[b] - r.z[a], l = Math.hypot(x, z);
		return new double[]{r.x[i] - z / l * off, r.z[i] + x / l * off};
	}

	/** 壁の列は地面から連続。中心±1.5 は床があり頭上3が空く。 */
	static void solid(GwRoute r) {
		int gaps = 0, holes = 0, head = 0, cols = 0, poke = 0, highest = 0;
		String ex = "";
		HashMap<Long, Boolean> seen = new HashMap<>();
		for (int s = 0; s < r.n; s++) {
			for (int k = -7; k <= 7; k++) {
				double[] p = pt(r, s, k);
				int x = fl(p[0]), z = fl(p[1]);
				if (seen.put((long) x << 32 ^ z & 0xFFFFFFFFL, true) != null) continue;
				cols++;
				int g = w.surface(x, z), y = g + 1;
				GwRoute.Hit h = r.nearest(x + 0.5, z + 0.5, 12);
				double f = w.plan.deck(h.s());
				while (w.at(x, y, z) > 0 && !Blk.mat(w.at(x, y, z)).soft()) y++;
				// 壁の範囲(床)は途中に空気が無い
				if (h.dist() <= 2.5) {
					boolean tower = false;
					if (y < f - 4) {
						holes++;
						ex += " 穴" + s;
					}
				}
				if (h.dist() <= 1.5) {
					if (Math.abs(y - f) > 1.3 && g < f) {
						holes++;
						ex += " 高さ" + s + ":" + y + "/" + f;
					}
					if (g + 1 > f + 0.8) poke++;
					for (int q = 0; q < 3; q++) if (w.at(x, y + q, z) != 0) {
						head++;
						if (ex.length() < 800) ex += " 頭上" + s + ":" + Blk.mat(w.at(x, y + q, z));
					}
				}
				highest = Math.max(highest, y);
			}
		}
		System.out.println("列 " + cols + " 床の穴 " + holes + " 頭上の邪魔 " + head + " 床より高い地面 " + poke + " 最高 " + highest + ex.substring(0, Math.min(900, ex.length())));
		System.out.println("看板 " + w.plan.signCount() + "/" + r.towers.size());
		floating(r);
		same(r);
	}

	/** 壁の全部の列で空気の上に載ったブロックを探し、地面まで6方向でつながらない物を数える。 */
	static void floating(GwRoute r) {
		java.util.HashSet<Long> done = new java.util.HashSet<>();
		int over = 0, lone = 0;
		StringBuilder ex = new StringBuilder();
		for (int s = 0; s < r.n; s++) for (int k = -30; k <= 30; k++) {
			double[] p = pt(r, s, k);
			int x = fl(p[0]), z = fl(p[1]);
			boolean tw = w.plan.inTower(x, z);
			if (Math.abs(k) > 11 && !tw || !done.add((long) x << 32 ^ z & 0xFFFFFFFFL)) continue;
			int g = w.surface(x, z);
			for (int y = g + 1; y < g + 90; y++) {
				if (!hard(x, y, z) || hard(x, y - 1, z)) continue;
				if (!tw) over++;
				if (!grounded(x, y, z)) {
					lone++;
					if (lone < 12) ex.append(String.format(" s=%d(%d,%d,%d %s)", s, x, y, z, Blk.mat(w.at(x, y, z))));
				}
			}
		}
		System.out.println("塔以外の張り出し(石樋) " + over + " 地面とつながらない浮き " + lone + ex);
	}

	static boolean hard(int x, int y, int z) {
		int b = w.at(x, y, z);
		return b == World.GROUND || b > 0 && !Blk.mat(b).soft();
	}

	static boolean grounded(int x, int y, int z) {
		java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
		java.util.HashSet<Long> seen = new java.util.HashSet<>();
		q.add(new int[]{x, y, z});
		while (!q.isEmpty() && seen.size() < 6000) {
			int[] c = q.pollLast();
			if (w.at(c[0], c[1], c[2]) == World.GROUND) return true;
			for (int d = 0; d < 6; d++) {
				int a = c[0] + (d < 4 ? Blk.DX[d] : 0), b = c[1] + (d == 4 ? 1 : d == 5 ? -1 : 0), e = c[2] + (d < 4 ? Blk.DZ[d] : 0);
				if (hard(a, b, e) && seen.add((a - x + 512L) << 40 | (long) (b - y + 512) << 20 | e - z + 512)) q.add(new int[]{a, b, e});
			}
		}
		return seen.size() >= 6000;
	}

	/** 別の計画を別スレッド・逆順で計算しても同じか。 */
	static void same(GwRoute r) {
		WallPlan p2 = new WallPlan(r, w.grid);
		long[] ck = java.util.stream.IntStream.range(0, r.n).mapToLong(s -> (long) (fl(r.x[s]) >> 4) << 32 ^ (fl(r.z[s]) >> 4) & 0xFFFFFFFFL).distinct().toArray();
		long bad = java.util.stream.LongStream.of(ck).parallel().filter(k -> sum(p2, (int) (k >> 32), (int) k) != sum(w.plan, (int) (k >> 32), (int) k)).count();
		System.out.println("チャンク " + ck.length + " 別計算との食い違い " + bad);
	}

	static long sum(WallPlan p, int cx, int cz) {
		long[] h = {7};
		p.chunk(cx, cz, (x, y, z, b) -> h[0] = h[0] * 1000003 + (x * 31L + y) * 961 + z * 17L + b);
		return h[0];
	}

	static void speed(GwRoute r) {
		long worst = 0, sum = 0;
		int n = 0;
		long[] c = new long[1];
		for (int round = 0; round < 2; round++) {
			worst = sum = n = 0;
			for (int s = 0; s < r.n; s += 9) {
				long t = System.nanoTime();
				w.plan.chunk(fl(r.x[s]) >> 4, fl(r.z[s]) >> 4, (x, y, z, b) -> c[0] += b);
				t = System.nanoTime() - t;
				worst = Math.max(worst, t);
				sum += t;
				n++;
			}
		}
		System.out.printf("チャンク1枚 平均 %.2f ms 最悪 %.2f ms%n", sum / 1e6 / n, worst / 1e6);
	}
}
