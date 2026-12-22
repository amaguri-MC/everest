package amaguri.greatwall.wall;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;

import java.util.List;

/**
 * 壁の上面の高さ。route.deck に沿わせつつ、ハーフと階段だけで必ず歩ける傾きに抑える（最初に1度だけ計算し、以後不変）。
 * 半ブロックずつ上がれる限界は |東西の傾き|+|南北の傾き| <= 1 なので、斜めの道ほど傾きを抑える。
 */
final class WallProfile {
	/** 塔の前後の平らな所（s = 塔の中心、from〜to）。 */
	record Flat(int s, int from, int to) {}

	private static final double MAX = 0.93;
	final GwRoute route;
	final double[] deck, foot;
	final double[] tx, tz;

	WallProfile(GwRoute r, GwData.Grid grid, List<Flat> flats) {
		route = r;
		int n = r.n;
		tx = new double[n];
		tz = new double[n];
		for (int i = 0; i < n; i++) {
			int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
			double x = r.x[b] - r.x[a], z = r.z[b] - r.z[a], l = Math.hypot(x, z);
			tx[i] = x / l;
			tz[i] = z / l;
		}
		double[] lim = new double[n], want = new double[n], need = new double[n];
		for (int i = 0; i < n; i++) {
			double turn = 0; // 前後4ブロックの曲がり。内側ほど急になる分を見込む
			for (int w = 1; w <= 4; w++) {
				int a = Math.max(0, i - w), b = Math.min(n - 1, i + w);
				turn = Math.max(turn, Math.acos(Math.max(-1, Math.min(1, tx[a] * tx[b] + tz[a] * tz[b]))) / (2 * w));
			}
			lim[i] = MAX / ((Math.abs(tx[i]) + Math.abs(tz[i])) * (1 + 3 * turn));
			double g = -1e9; // 床の列にある地面より下げない
			for (int v = -2; v <= 2; v++) {
				g = Math.max(g, grid.surfaceY((int) Math.floor(r.x[i] - tz[i] * v), (int) Math.floor(r.z[i] + tx[i] * v)) + 1);
			}
			need[i] = g + 0.6;
			want[i] = Math.max(r.deck[i], need[i]);
		}
		double[] l2 = lim.clone();
		for (int i = 1; i < n - 1; i++) lim[i] = Math.min(l2[i], Math.min(l2[i - 1], l2[i + 1]));
		for (Flat f : flats) for (int i = Math.max(0, f.from + 1); i <= Math.min(n - 1, f.to); i++) lim[i] = 0;
		double[] acc = new double[n];
		for (int i = 1; i < n; i++) acc[i] = acc[i - 1] + lim[i];
		double[] up = want.clone(), lo = want.clone();
		cone(up, lim, -1);
		cone(lo, lim, 1);
		double[] floor = need.clone();
		cone(floor, lim, 1);
		double[] d = new double[n];
		for (int i = 0; i < n; i++) d[i] = Math.max((up[i] + lo[i]) / 2, floor[i]);
		// 塔の床は整数。前の塔から届く範囲で一番近い整数を選び、間を円錐で挟む
		double[] cu = new double[n], cl = new double[n];
		java.util.Arrays.fill(cu, 1e9);
		java.util.Arrays.fill(cl, -1e9);
		double pt = 0;
		int ps = -1;
		for (Flat f : flats) {
			double t = Math.rint(d[f.s]);
			if (t < floor[f.s] - 0.6) t++;
			if (ps >= 0) t = Math.max(Math.ceil(pt - (acc[f.s] - acc[ps]) - 1e-9), Math.min(Math.floor(pt + (acc[f.s] - acc[ps]) + 1e-9), t));
			for (int i = Math.max(0, f.from); i <= Math.min(n - 1, f.to); i++) cu[i] = cl[i] = t;
			pt = t;
			ps = f.s;
		}
		cone(cu, lim, -1);
		cone(cl, lim, 1);
		for (int i = 0; i < n; i++) d[i] = Math.max(cl[i], Math.min(cu[i], d[i]));
		deck = d;
		foot = new double[n];
		double[] sum = new double[n + 1];
		for (int i = 0; i < n; i++) sum[i + 1] = sum[i] + r.ground[i];
		for (int i = 0; i < n; i++) {
			int a = Math.max(0, i - 5), b = Math.min(n, i + 6);
			foot[i] = (sum[b] - sum[a]) / (b - a);
		}
	}

	/** sign=1: 傾き lim 以下で a 以上の最小の線。-1: a 以下の最大の線。 */
	private static void cone(double[] a, double[] lim, int sign) {
		for (int i = 1; i < a.length; i++) a[i] = sign > 0 ? Math.max(a[i], a[i - 1] - lim[i]) : Math.min(a[i], a[i - 1] + lim[i]);
		for (int i = a.length - 2; i >= 0; i--) a[i] = sign > 0 ? Math.max(a[i], a[i + 1] - lim[i + 1]) : Math.min(a[i], a[i + 1] + lim[i + 1]);
	}

	static double lerp(double[] a, double s) {
		int i = Math.max(0, Math.min(a.length - 2, (int) Math.floor(s)));
		double t = Math.max(0, Math.min(1, s - i));
		return a[i] + (a[i + 1] - a[i]) * t;
	}

	/** 平面上の高さの場。最も近い点の前後を滑らかに平均するので、曲がり角でも飛ばない。 */
	double field(double px, double pz, GwRoute.Hit h) {
		int c = (int) Math.rint(h.s());
		double m = h.dist() * h.dist(), sw = 0, sv = 0;
		for (int i = Math.max(0, c - 12); i <= Math.min(route.n - 1, c + 12); i++) {
			double dx = route.x[i] - px, dz = route.z[i] - pz, w = 1 - (dx * dx + dz * dz - m) / 9;
			if (w <= 0) continue;
			w = Math.min(1, w);
			w *= w;
			sw += w;
			sv += w * deck[i];
		}
		return sw == 0 ? lerp(deck, h.s()) : sv / sw;
	}

	/**
	 * 床1列の形。戻り値 = 上面の高さの2倍 * 8 + (0=平ら, 1〜4=階段で高い側の向き+1)。
	 * 緩い所は 0.5 刻みの平らな面だけ、0.5 より急な所は「平ら・ハーフ・階段」を順に並べ、隣との段差を必ず 0.5 以下にする。
	 */
	static int shape(double f, double gx, double gz, double steep) {
		double d = Math.max(1, Math.min(2, 2 * steep)), m = 2 - d, u = 2 * f + m - 0.5;
		double k = Math.floor(u / 2), r = u - 2 * k;
		int base = (int) k * 2;
		if (r < m) return base << 3;
		if (r < 2 * m) return base + 1 << 3;
		int dir = Math.abs(gx) >= Math.abs(gz) ? (gx > 0 ? Blk.E : Blk.W) : (gz > 0 ? Blk.S : Blk.N);
		return base + 2 << 3 | dir + 1;
	}
}
