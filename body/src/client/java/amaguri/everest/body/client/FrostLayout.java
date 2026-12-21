package amaguri.everest.body.client;

/**
 * 画面の端の凍りの絵（矩形の並び）を作る。Minecraft に依存しない純粋な計算で、
 * 同じ手順を body/tools/make_art.py も持っていて、見本画像 preview_frost.png を作る。
 * 返す int[] は 5 個ずつ: x0, y0, x1, y1, ARGB。
 */
public final class FrostLayout {
	private FrostLayout() {}

	/** 決定的な乱数（見た目が毎フレーム変わらないように）。 */
	private static final class Lcg {
		long s;

		Lcg(long seed) {
			s = seed;
		}

		/** 0 以上 1 未満。 */
		double next() {
			s = (s * 1103515245L + 12345L) & 0x7fffffffL;
			return s / 2147483648.0;
		}
	}

	private static int argb(double alpha, int r, int g, int b) {
		int a = (int) Math.round(Math.max(0.0, Math.min(1.0, alpha)) * 255.0);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	public static int[] build(int w, int h, float strength) {
		if (strength <= 0f || w <= 0 || h <= 0) {
			return new int[0];
		}
		int bs = Math.max(3, Math.round(h / 135f));
		int depthSteps = Math.max(4, Math.round((0.08f + 0.20f * strength) * Math.min(w, h) / bs));
		int[] out = new int[(4 * depthSteps + 3000) * 5];
		int n = 0;
		// 外側ほど濃い、段になった霜の帯
		for (int k = 0; k < depthSteps; k++) {
			double f = 1.0 - (double) k / depthSteps;
			double a = Math.min(1.0, strength * 1.0 * Math.pow(f, 1.5));
			// 外側は青みの濃い氷、内側へ向かって白く
			double m = (double) k / depthSteps;
			int c = argb(a, (int) (150 + 72 * m), (int) (195 + 45 * m), (int) (232 + 23 * m));
			int x0 = k * bs;
			int x1 = w - k * bs;
			int y0 = k * bs;
			int y1 = h - k * bs;
			if (x1 - x0 <= 2 * bs || y1 - y0 <= 2 * bs) {
				break;
			}
			n = put(out, n, x0, y0, x1, y0 + bs, c);
			n = put(out, n, x0, y1 - bs, x1, y1, c);
			n = put(out, n, x0, y0 + bs, x0 + bs, y1 - bs, c);
			n = put(out, n, x1 - bs, y0 + bs, x1, y1 - bs, c);
		}
		// 結晶（1 マスの点と、十字の小さな雪の結晶）
		Lcg r = new Lcg(20261221L);
		int count = (int) (40 + 230 * strength);
		int depthPx = depthSteps * bs;
		for (int i = 0; i < count; i++) {
			int side = (int) (r.next() * 4);
			double along = r.next();
			double corner = r.next();
			double u = Math.pow(corner, 1.5) * 0.5;
			double t = along < 0.5 ? u : 1.0 - u;
			double depth = Math.pow(r.next(), 2.0);
			boolean plus = r.next() < 0.25;
			double aMul = 0.45 + 0.5 * (1.0 - depth);
			int c = argb(aMul * strength, 244, 251, 255);
			int px;
			int py;
			int d = (int) (depth * depthPx) / bs * bs;
			if (side == 0) {
				px = (int) (t * w) / bs * bs;
				py = d;
			} else if (side == 1) {
				px = (int) (t * w) / bs * bs;
				py = h - bs - d;
			} else if (side == 2) {
				px = d;
				py = (int) (t * h) / bs * bs;
			} else {
				px = w - bs - d;
				py = (int) (t * h) / bs * bs;
			}
			n = put(out, n, px, py, px + bs, py + bs, c);
			if (plus) {
				n = put(out, n, px - bs, py, px, py + bs, c);
				n = put(out, n, px + bs, py, px + 2 * bs, py + bs, c);
				n = put(out, n, px, py - bs, px + bs, py, c);
				n = put(out, n, px, py + bs, px + bs, py + 2 * bs, c);
			}
		}
		int[] trimmed = new int[n];
		System.arraycopy(out, 0, trimmed, 0, n);
		return trimmed;
	}

	private static int put(int[] a, int n, int x0, int y0, int x1, int y1, int argb) {
		if (n + 5 > a.length) {
			return n;
		}
		a[n] = x0;
		a[n + 1] = y0;
		a[n + 2] = x1;
		a[n + 3] = y1;
		a[n + 4] = argb;
		return n + 5;
	}
}
