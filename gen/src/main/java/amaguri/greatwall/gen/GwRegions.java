package amaguri.greatwall.gen;

import amaguri.greatwall.core.GwRoute;

import java.util.List;

/** 場所→地域。粗い格子に「最も近い道の距離 s」を一度だけ作る。Minecraft に依存しない・不変。 */
public final class GwRegions {
	/** biomes の並び順。 */
	public static final List<String> REGIONS = List.of("yan", "loess", "arid", "steppe", "gobi");
	private static final int CELL = 64, STEP = 48;

	private final GwRoute route;
	private final int x0, z0, w, h;
	private final float[] near;

	public GwRegions(GwRoute route, int xMin, int zMin, int xMax, int zMax) {
		this.route = route;
		x0 = xMin;
		z0 = zMin;
		w = (xMax - xMin) / CELL + 1;
		h = (zMax - zMin) / CELL + 1;
		near = new float[w * h];
		int m = route.total() / STEP + 1;
		float[] px = new float[m], pz = new float[m];
		for (int k = 0; k < m; k++) {
			px[k] = route.x[k * STEP];
			pz[k] = route.z[k * STEP];
		}
		for (int j = 0; j < h; j++) {
			float cz = z0 + j * CELL + CELL / 2f;
			for (int i = 0; i < w; i++) {
				float cx = x0 + i * CELL + CELL / 2f, best = Float.MAX_VALUE;
				int bk = 0;
				for (int k = 0; k < m; k++) {
					float dx = px[k] - cx, dz = pz[k] - cz, d = dx * dx + dz * dz;
					if (d < best) {
						best = d;
						bk = k;
					}
				}
				near[j * w + i] = bk * STEP;
			}
		}
	}

	/** REGIONS の添字。 */
	public int at(int x, int z) {
		// 格子の角と地域の境目が直線にならないようにノイズで揺らす
		int wx = x + (int) ((GwColumn.noise(x, 21, z, 96) - 0.5) * 120 + (GwColumn.noise(x, 22, z, 17) - 0.5) * 24);
		int wz = z + (int) ((GwColumn.noise(x, 23, z, 96) - 0.5) * 120 + (GwColumn.noise(x, 24, z, 17) - 0.5) * 24);
		int i = Math.max(0, Math.min(w - 1, Math.floorDiv(wx - x0, CELL)));
		int j = Math.max(0, Math.min(h - 1, Math.floorDiv(wz - z0, CELL)));
		double s = near[j * w + i];
		int n = 0;
		while (n < route.segments.size() - 1 && s >= route.segments.get(n).s1()) n++;
		GwRoute.Segment g = route.segments.get(n);
		if (!g.part()) {
			// 移動区間は進んだ割合で前の地域から次の地域へ
			double t = (s - g.s0()) / Math.max(1, g.s1() - g.s0()) + (GwColumn.noise(x, 25, z, 48) - 0.5) * 0.3;
			GwRoute.Segment o = route.segments.get(Math.max(0, Math.min(route.segments.size() - 1, t > 0.5 ? n + 1 : n - 1)));
			g = o;
		}
		return Math.max(0, REGIONS.indexOf(g.region()));
	}
}
