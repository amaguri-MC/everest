package amaguri.greatwall.hud;

import amaguri.greatwall.core.GwRoute;

/** 歩いた距離と区間の追跡（Minecraft に依存しない）。1tick に1回 {@link #update} を呼ぶ。 */
public final class WalkTracker {
	/** 道からこれより離れたら値を止める。 */
	public static final double OFF = 40;
	/** 前回の値の前後、この範囲を先に探す（ヘアピンの隣の道へ飛ばない）。 */
	static final int WINDOW = 40;
	/** 近くの道からこれより離れ、別の場所の道の上(ON)にいるなら、そちらへ移る（近道・テレポート）。 */
	static final double STRAY = 16, ON = 4;
	/** 区間の境目を行き来しても名前が出直さない幅。 */
	static final int MARGIN = 8;

	private final GwRoute route;
	private double s = -1;
	private boolean off;
	private GwRoute.Segment segment;

	public WalkTracker(GwRoute route) {
		this.route = route;
	}

	/** 位置を反映する。区間が変わったら true（最初の区間も）。 */
	public boolean update(double x, double z) {
		double found = -1;
		if (s >= 0) {
			int c = (int) s;
			double best = OFF, at = -1;
			for (int i = Math.max(0, c - WINDOW); i < Math.min(route.total(), c + WINDOW); i++) {
				double ex = route.x[i + 1] - route.x[i], ez = route.z[i + 1] - route.z[i], l = ex * ex + ez * ez;
				double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - route.x[i]) * ex + (z - route.z[i]) * ez) / l));
				double d = Math.hypot(x - route.x[i] - ex * t, z - route.z[i] - ez * t);
				if (d < best) {
					best = d;
					at = i + t;
				}
			}
			found = at;
			if (at < 0 || best > STRAY) {
				GwRoute.Hit h = route.nearest(x, z, at < 0 ? OFF : ON);
				if (h != null) found = h.s();
			}
		} else {
			GwRoute.Hit h = route.nearest(x, z, OFF);
			if (h != null) found = h.s();
		}
		off = found < 0;
		if (off) return false;
		s = found;
		GwRoute.Segment now = route.segmentAt(s);
		if (segment != null && (now == segment || (s >= segment.s0() - MARGIN && s < segment.s1() + MARGIN))) return false;
		segment = now;
		return true;
	}

	/** 歩いた距離。まだ道に近づいていなければ負。 */
	public double distance() {
		return s;
	}

	/** 道から離れている（値は最後のまま）。 */
	public boolean off() {
		return off;
	}

	/** いまの区間。無ければ null。 */
	public GwRoute.Segment segment() {
		return segment;
	}
}
